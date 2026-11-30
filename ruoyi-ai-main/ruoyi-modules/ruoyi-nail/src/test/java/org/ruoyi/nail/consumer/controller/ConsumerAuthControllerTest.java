package org.ruoyi.nail.consumer.controller;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.ruoyi.nail.consumer.security.ConsumerDataCipher;
import org.ruoyi.nail.consumer.service.ConsumerAuthenticationService;
import org.ruoyi.nail.consumer.service.ConsumerIdentityService;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@Tag("dev")
class ConsumerAuthControllerTest {
    private final ConsumerAuthenticationService authentication = mock(ConsumerAuthenticationService.class);
    private final ConsumerIdentityService identities = mock(ConsumerIdentityService.class);
    private final ConsumerDataCipher cipher = mock(ConsumerDataCipher.class);
    private final ConsumerAuthController controller = new ConsumerAuthController(authentication, identities, cipher);
    private static final String BODY = "{\"siteKey\":\"h5\",\"phone\":\"13800000001\"}";

    private MockMvc mvc() {
        return MockMvcBuilders.standaloneSetup(controller)
            .setControllerAdvice(new ConsumerExceptionHandler(), new ConsumerResponseAdvice()).build();
    }

    /** 真实通道（SMS4J）不得把验证码写进响应；字段缺失本身就是契约。 */
    @Test void realChannelNeverExposesAnEchoedCode() throws Exception {
        when(authentication.sendLoginCode(eq("h5"), eq("13800000001"), any())).thenReturn(null);
        mvc().perform(post("/open/nail/auth/sms/send").contentType(MediaType.APPLICATION_JSON).content(BODY)
            .header("X-Request-Id", "auth-http-000001"))
            .andExpect(jsonPath("$.code").value(200))
            .andExpect(jsonPath("$.data.devCode").doesNotExist());
    }

    @Test void devEchoChannelReturnsTheCodeToTheCaller() throws Exception {
        when(authentication.sendLoginCode(eq("h5"), eq("13800000001"), any())).thenReturn("123456");
        mvc().perform(post("/open/nail/auth/sms/send").contentType(MediaType.APPLICATION_JSON).content(BODY)
            .header("X-Request-Id", "auth-http-000002"))
            .andExpect(jsonPath("$.code").value(200))
            .andExpect(jsonPath("$.data.devCode").value("123456"));
    }

    @Test void malformedPhoneIsRejectedBeforeRequestingACode() throws Exception {
        mvc().perform(post("/open/nail/auth/sms/send").contentType(MediaType.APPLICATION_JSON)
            .content("{\"siteKey\":\"h5\",\"phone\":\"12345\"}")
            .header("X-Request-Id", "auth-http-000003"))
            .andExpect(jsonPath("$.code").value(400))
            .andExpect(jsonPath("$.data.errorCode").value("CONSUMER_INPUT_INVALID"));
        verifyNoInteractions(authentication);
    }
}