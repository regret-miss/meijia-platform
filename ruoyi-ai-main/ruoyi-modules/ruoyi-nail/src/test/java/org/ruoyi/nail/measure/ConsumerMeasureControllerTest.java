package org.ruoyi.nail.measure;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.ruoyi.nail.consumer.controller.ConsumerResponseAdvice;
import org.ruoyi.nail.consumer.security.ConsumerPrincipal;
import org.ruoyi.nail.consumer.security.ConsumerSessions;
import org.ruoyi.nail.consumer.security.ConsumerWebConfiguration;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.ruoyi.nail.shared.exception.NailExceptionHandler;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * 测量接口的 HTTP 契约（§5.3）：路由、消费者信封、Owner 的来源、以及"校验不过就不碰域层"。
 *
 * <p>错误形状说明：`ConsumerExceptionHandler` 只 advice `org.ruoyi.nail.consumer.controller` 包，
 * 测量控制器不在其内，因此**校验类的 400 走平台全局处理器**（`GlobalExceptionHandler`），
 * 只有 `NailBusinessException` 走本模块的 `NailExceptionHandler`。测试按真实链路装配，
 * 不硬造一个不存在的信封——所以这里断言"域层未被触碰"而不是断言某个码值。
 */
@Tag("dev")
class ConsumerMeasureControllerTest {
    private final MeasureService service = mock(MeasureService.class);
    private final ConsumerPrincipal principal = new ConsumerPrincipal(7L, "tenant-a", "h5", 3L);
    private final ObjectProvider<ConsumerSessions> sessions = provider();

    @SuppressWarnings("unchecked")
    private ObjectProvider<ConsumerSessions> provider() {
        ObjectProvider<ConsumerSessions> provider = mock(ObjectProvider.class);
        var facade = mock(ConsumerSessions.class);
        when(facade.current()).thenReturn(principal); // current() 走 sa-token，这里直接给定会话
        when(provider.getObject()).thenReturn(facade);
        return provider;
    }

    private MockMvc mvc() {
        return MockMvcBuilders.standaloneSetup(new ConsumerMeasureController(service, sessions))
                .setControllerAdvice(new NailExceptionHandler(), new ConsumerResponseAdvice()).build();
    }

    @Test
    void validationFailuresNeverReachTheDomain() throws Exception {
        // 缺 photoId
        mvc().perform(post("/open/nail/tryon/measure").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                            {"mode":"MANUAL","calibration":{"x1":10,"y1":10,"x2":110,"y2":10,"knownMm":85.6}}
                            """)
                        .header("X-Request-Id", "measure-http-000001")
                        .requestAttr(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE, principal))
                .andExpect(status().is4xxClientError());

        // 参照物长度填到 500mm（超出 1~300 合理区间）
        mvc().perform(post("/open/nail/tryon/measure").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                            {"photoId":9002,"mode":"MANUAL","calibration":{"x1":10,"y1":10,"x2":110,"y2":10,"knownMm":500}}
                            """)
                        .header("X-Request-Id", "measure-http-000002")
                        .requestAttr(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE, principal))
                .andExpect(status().is4xxClientError());

        // 确认时给了 11 个甲（上限 10）
        String tooMany = "{\"taskId\":\"t-9\",\"sizes\":["
                + "{\"finger\":\"LEFT_THUMB\",\"widthMm\":12,\"lengthMm\":18},".repeat(10)
                + "{\"finger\":\"LEFT_THUMB\",\"widthMm\":12,\"lengthMm\":18}]}";
        mvc().perform(post("/open/nail/tryon/measure/confirm").contentType(MediaType.APPLICATION_JSON).content(tooMany)
                        .header("X-Request-Id", "measure-http-000003")
                        .requestAttr(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE, principal))
                .andExpect(status().is4xxClientError());

        verifyNoInteractions(service);
    }

    @Test
    void createDelegatesWithTheOwnerBuiltFromTheConsumerPrincipal() throws Exception {
        when(service.create(any(), anyString(), any())).thenReturn(new MeasureTypes.TaskView("t-1", 9002L,
                MeasureTypes.Mode.MANUAL, MeasureTypes.Status.QUEUED, 0, null, null, null, false, "正在测量…", null));
        mvc().perform(post("/open/nail/tryon/measure").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                            {"photoId":9002,"mode":"MANUAL","calibration":{"x1":10,"y1":10,"x2":110,"y2":10,"knownMm":85.6}}
                            """)
                        .header("X-Request-Id", "measure-http-000004")
                        .requestAttr(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE, principal)
                        .requestAttr(ConsumerWebConfiguration.REQUEST_ID_ATTRIBUTE, "measure-http-000004"))
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.taskId").value("t-1"))
                // 消费者信封：message 字段（R.msg 被适配）+ requestId + no-store
                .andExpect(jsonPath("$.requestId").value("measure-http-000004"))
                .andExpect(header().string("X-Request-Id", "measure-http-000004"))
                .andExpect(header().string("Cache-Control", "no-store"));

        var owner = ArgumentCaptor.forClass(MeasureTypes.Owner.class);
        verify(service).create(owner.capture(), eq("measure-http-000004"), any());
        // 越权防护的前提：租户/消费者/会话纪元全部取自会话，请求体里的任何身份字段都不参与
        Assertions.assertEquals("tenant-a", owner.getValue().tenantId());
        Assertions.assertEquals(7L, owner.getValue().consumerId());
        Assertions.assertEquals(3L, owner.getValue().sessionEpoch());
    }

    @Test
    void domainRejectionKeepsTheNailErrorCodeOnTheConsumerEnvelope() throws Exception {
        when(service.create(any(), anyString(), any()))
                .thenThrow(new NailBusinessException(NailErrorCode.HAND_PROFILE_INPUT_INVALID));
        mvc().perform(post("/open/nail/tryon/measure").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                            {"photoId":9002,"mode":"MANUAL","calibration":{"x1":10,"y1":10,"x2":110,"y2":10,"knownMm":85.6}}
                            """)
                        .header("X-Request-Id", "measure-http-000005")
                        .requestAttr(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE, principal)
                        .requestAttr(ConsumerWebConfiguration.REQUEST_ID_ATTRIBUTE, "measure-http-000005"))
                .andExpect(jsonPath("$.code").value(NailErrorCode.HAND_PROFILE_INPUT_INVALID.getResponseCode()))
                .andExpect(jsonPath("$.data.errorCode").value(NailErrorCode.HAND_PROFILE_INPUT_INVALID.getCode()))
                .andExpect(jsonPath("$.requestId").value("measure-http-000005"));
    }

    @Test
    void pollingReadsOneTaskByIdForTheSessionOwner() throws Exception {
        when(service.get(any(), eq("t-9"))).thenReturn(new MeasureTypes.TaskView("t-9", 9002L,
                MeasureTypes.Mode.MANUAL, MeasureTypes.Status.DONE, 100, "{\"nails\":[]}", null, null, false, "测量完成", null));
        mvc().perform(get("/open/nail/tryon/measure/t-9")
                        .requestAttr(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE, principal))
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.status").value("DONE"));
        verify(service).get(any(), eq("t-9"));
    }
}