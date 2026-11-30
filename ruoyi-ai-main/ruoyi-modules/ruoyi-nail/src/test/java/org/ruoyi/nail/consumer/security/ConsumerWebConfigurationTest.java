package org.ruoyi.nail.consumer.security;

import cn.dev33.satoken.annotation.SaIgnore;
import cn.dev33.satoken.interceptor.SaInterceptor;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.ruoyi.common.core.domain.R;
import org.ruoyi.nail.consumer.controller.ConsumerResponseAdvice;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.ruoyi.nail.shared.exception.NailExceptionHandler;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import static org.mockito.Mockito.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@Tag("dev")
class ConsumerWebConfigurationTest {
    private static final String REQUEST_ID = "test-request-00000001";

    @Test void anonymousSmsSendStillRequiresRequestId() throws Exception {
        var sessions = mock(ConsumerSessions.class);
        mvc(sessions).perform(post("/open/nail/auth/sms/send")).andExpect(jsonPath("$.code").value(400));
        mvc(sessions).perform(post("/open/nail/auth/sms/send").header("X-Request-Id", REQUEST_ID)).andExpect(content().string("sent"));
        verifyNoInteractions(sessions);
    }

    @Test void backgroundTokenDoesNotReplaceConsumerAuthentication() throws Exception {
        var sessions = mock(ConsumerSessions.class);
        when(sessions.current()).thenThrow(new NailBusinessException(NailErrorCode.CONSUMER_VERIFICATION_FAILED));
        mvc(sessions).perform(get("/open/nail/me").header("Authorization", "Bearer admin-token"))
            .andExpect(jsonPath("$.code").value(400));
        verify(sessions).current();
    }

    @Test void aGetToAnonymousPostPathIsNotWhitelisted() throws Exception {
        var sessions = mock(ConsumerSessions.class);
        when(sessions.current()).thenThrow(new NailBusinessException(NailErrorCode.CONSUMER_VERIFICATION_FAILED));
        mvc(sessions).perform(get("/open/nail/auth/sms/send")).andExpect(jsonPath("$.code").value(400));
    }

    @Test void disabledModuleFailsClosed() throws Exception {
        mvc(null).perform(get("/open/nail/me")).andExpect(jsonPath("$.code").value(503));
    }

    @Test void trustedPrincipalIsProvidedBySessionNotQueryParameters() throws Exception {
        var sessions = mock(ConsumerSessions.class);
        when(sessions.current()).thenReturn(new ConsumerPrincipal(7L, "tenant-a", "h5"));
        mvc(sessions).perform(get("/open/nail/me").param("consumerId", "8").param("tenantId", "tenant-b"))
            .andExpect(content().string("7:tenant-a"));
    }

    @Test void consumerEnvelopeCarriesTheSameTraceAsTheResponseHeader() throws Exception {
        var sessions = mock(ConsumerSessions.class);
        var result = mvc(sessions).perform(get("/open/nail/agreements/current").header("X-Request-Id", REQUEST_ID))
            .andExpect(jsonPath("$.code").value(200)).andExpect(jsonPath("$.message").exists())
            .andExpect(jsonPath("$.msg").doesNotExist()).andExpect(jsonPath("$.requestId").value(REQUEST_ID))
            .andExpect(jsonPath("$.data").value("agreement"))
            .andExpect(header().string("X-Request-Id", REQUEST_ID)).andExpect(header().string("Cache-Control", "no-store"))
            .andReturn();
        assertEquals(REQUEST_ID, result.getRequest().getAttribute(ConsumerWebConfiguration.REQUEST_ID_ATTRIBUTE));
        verifyNoInteractions(sessions);
    }

    @Test void generatedReadTraceAndEarlyErrorsBothHaveCorrelatedEnvelopes() throws Exception {
        var sessions = mock(ConsumerSessions.class);
        var read = mvc(sessions).perform(get("/open/nail/agreements/current")).andReturn();
        String trace = read.getResponse().getHeader("X-Request-Id");
        assertNotNull(trace);
        assertTrue(read.getResponse().getContentAsString().contains(trace));
        var error = mvc(sessions).perform(post("/open/nail/auth/sms/send"))
            .andExpect(jsonPath("$.code").value(400)).andExpect(jsonPath("$.message").exists()).andReturn();
        String errorTrace = error.getResponse().getHeader("X-Request-Id");
        assertNotNull(errorTrace);
        assertTrue(error.getResponse().getContentAsString().contains(errorTrace));
    }

    @Test void privacyReceiptExceptionDoesNotOpenOwnerDataDownloads() throws Exception {
        var sessions = mock(ConsumerSessions.class);
        when(sessions.current()).thenThrow(new NailBusinessException(NailErrorCode.CONSUMER_VERIFICATION_FAILED));
        mvc(sessions).perform(get("/open/nail/privacy/receipts/123")).andExpect(jsonPath("$.code").value(200));
        verifyNoInteractions(sessions);
        mvc(sessions).perform(get("/open/nail/privacy/requests/123/download").header("X-Nail-Privacy-Receipt", "receipt-token"))
            .andExpect(jsonPath("$.code").value(400));
        verify(sessions).current();
    }

    @Test void adminResponseContractIsPreserved() throws Exception {
        MockMvcBuilders.standaloneSetup(new Endpoints()).setControllerAdvice(new ConsumerResponseAdvice()).build()
            .perform(get("/nail/test-admin")).andExpect(jsonPath("$.msg").exists())
            .andExpect(jsonPath("$.message").doesNotExist()).andExpect(jsonPath("$.requestId").doesNotExist());
    }

    @SuppressWarnings("unchecked")
    private MockMvc mvc(ConsumerSessions sessions) {
        ObjectProvider<ConsumerSessions> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(sessions);
        class Registry extends InterceptorRegistry {
            HandlerInterceptor interceptor() { return (HandlerInterceptor) getInterceptors().get(0); }
        }
        var registry = new Registry();
        new ConsumerWebConfiguration(provider).addInterceptors(registry);
        return MockMvcBuilders.standaloneSetup(new Endpoints()).addInterceptors(registry.interceptor())
            .addInterceptors(new SaInterceptor(handler -> { throw new AssertionError("Consumer route reached admin login guard"); }))
            .setControllerAdvice(new NailExceptionHandler(), new ConsumerResponseAdvice()).build();
    }

    @RestController
    @SaIgnore
    static class Endpoints {
        @GetMapping("/open/nail/agreements/current") public R<String> agreement() { return R.ok("ok", "agreement"); }
        @GetMapping("/open/nail/privacy/receipts/{id}") public R<String> receipt() { return R.ok("status"); }
        @GetMapping("/open/nail/privacy/requests/{id}/download") public byte[] download() { throw new AssertionError("Unauthenticated download"); }
        @GetMapping("/nail/test-admin") public R<String> admin() { return R.ok("admin"); }
        @RequestMapping("/open/nail/auth/sms/send") public String send() { return "sent"; }
        @GetMapping("/open/nail/me") public String me(
            @RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal principal) {
            return principal.consumerId() + ":" + principal.tenantId();
        }
    }
}
