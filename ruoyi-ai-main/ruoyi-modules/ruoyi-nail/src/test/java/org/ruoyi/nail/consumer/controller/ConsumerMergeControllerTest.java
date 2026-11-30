package org.ruoyi.nail.consumer.controller;

import cn.dev33.satoken.interceptor.SaInterceptor;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.ruoyi.nail.consumer.merge.ConsumerMergeRequestService;
import org.ruoyi.nail.consumer.merge.ConsumerMergeVerificationService;
import org.ruoyi.nail.consumer.security.*;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@Tag("dev")
class ConsumerMergeControllerTest {
    private final ConsumerSessions sessions = mock(ConsumerSessions.class);
    private final ConsumerMergeVerificationService verification = mock(ConsumerMergeVerificationService.class);
    private final ConsumerMergeRequestService requests = mock(ConsumerMergeRequestService.class);
    private final ConsumerDataCipher cipher = mock(ConsumerDataCipher.class);
    private final ConsumerPrincipal principal = new ConsumerPrincipal(7L, "tenant-a", "h5");

    @SuppressWarnings("unchecked")
    private MockMvc mvc() {
        ObjectProvider<ConsumerSessions> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(sessions);
        class Registry extends InterceptorRegistry { HandlerInterceptor interceptor() { return (HandlerInterceptor) getInterceptors().get(0); } }
        var registry = new Registry(); new ConsumerWebConfiguration(provider).addInterceptors(registry);
        return MockMvcBuilders.standaloneSetup(new ConsumerMergeController(verification, requests, cipher))
            .addInterceptors(registry.interceptor(), new SaInterceptor(handler -> { throw new AssertionError("Merge route reached admin guard"); }))
            .setControllerAdvice(new ConsumerExceptionHandler(), new ConsumerResponseAdvice()).build();
    }

    @Test void adminTokenCannotReachProofOrMergeSubmission() throws Exception {
        when(sessions.current()).thenThrow(new NailBusinessException(NailErrorCode.CONSUMER_VERIFICATION_FAILED));
        mvc().perform(post("/open/nail/me/identity-merges/proofs/sms/send").header("Authorization", "Bearer admin-token")
            .header("X-Request-Id", "merge-http-request01").contentType(MediaType.APPLICATION_JSON).content("{\"phone\":\"13800000001\"}"))
            .andExpect(jsonPath("$.code").value(400));
        verifyNoInteractions(verification, requests);
    }

    @Test void submissionUsesSessionOwnerAndOnlyTwoOpaqueProofs() throws Exception {
        when(sessions.current()).thenReturn(principal);
        String target = "a".repeat(43), source = "b".repeat(43);
        mvc().perform(post("/open/nail/me/identity-merges").header("X-Request-Id", "merge-http-request01")
            .contentType(MediaType.APPLICATION_JSON).content("{\"targetProof\":\"" + target + "\",\"sourceProof\":\"" + source + "\",\"consumerId\":999}"))
            .andExpect(header().string("Cache-Control", "no-store")).andExpect(jsonPath("$.requestId").value("merge-http-request01"));
        verify(requests).open(principal, target, source, "merge-http-request01");
    }

    @Test void invalidProofDoesNotEchoItsValueOrReachTheService() throws Exception {
        when(sessions.current()).thenReturn(principal);
        var response = mvc().perform(post("/open/nail/me/identity-merges").header("X-Request-Id", "merge-http-request01")
            .contentType(MediaType.APPLICATION_JSON).content("{\"targetProof\":\"private-invalid-proof\",\"sourceProof\":\"bad\"}"))
            .andExpect(jsonPath("$.code").value(400)).andReturn().getResponse().getContentAsString();
        assertFalse(response.contains("private-invalid-proof")); verifyNoInteractions(requests);
    }

    @Test void readCannotOverrideOwnerWithQueryParameterAndMissingWriteTraceIsRejected() throws Exception {
        when(sessions.current()).thenReturn(principal);
        mvc().perform(get("/open/nail/me/identity-merges/17").param("consumerId", "999")).andExpect(jsonPath("$.code").value(200));
        verify(requests).get(principal, 17L);
        mvc().perform(post("/open/nail/me/identity-merges/17/cancel").contentType(MediaType.APPLICATION_JSON).content("{\"version\":0}"))
            .andExpect(jsonPath("$.code").value(400));
        verify(requests, never()).cancel(any(), anyLong(), anyInt(), anyString());
    }
}
