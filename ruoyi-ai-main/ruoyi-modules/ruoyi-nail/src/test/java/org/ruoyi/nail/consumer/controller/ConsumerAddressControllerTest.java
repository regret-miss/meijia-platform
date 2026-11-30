package org.ruoyi.nail.consumer.controller;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.ruoyi.nail.consumer.security.ConsumerPrincipal;
import org.ruoyi.nail.consumer.security.ConsumerWebConfiguration;
import org.ruoyi.nail.consumer.service.ConsumerAddressService;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@Tag("dev")
class ConsumerAddressControllerTest {
    private final ConsumerAddressService service = mock(ConsumerAddressService.class);
    private final ConsumerPrincipal principal = new ConsumerPrincipal(7L, "tenant-a", "h5");
    private MockMvc mvc() {
        return MockMvcBuilders.standaloneSetup(new ConsumerAddressController(service))
            .setControllerAdvice(new ConsumerExceptionHandler(), new ConsumerResponseAdvice()).build();
    }

    @Test void nestedAddressValidationRejectsInvalidFieldsBeforeAnyMutation() throws Exception {
        String invalid = """
            {"details":{"recipient":"私密姓名","phone":"invalid-private-phone","province":"湖南","city":"长沙",
             "district":"岳麓","street":"私密住址","postalCode":"123"},"isDefault":true}
            """;
        var result = mvc().perform(post("/open/nail/addresses").contentType(MediaType.APPLICATION_JSON).content(invalid)
            .header("X-Request-Id", "address-http-000001")
            .requestAttr(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE, principal))
            .andExpect(jsonPath("$.code").value(400)).andExpect(jsonPath("$.data.errorCode").value("CONSUMER_INPUT_INVALID"))
            .andReturn();
        assertFalse(result.getResponse().getContentAsString().contains("private-phone"));
        assertNotNull(result.getResponse().getHeader("X-Request-Id"));
        verifyNoInteractions(service);
    }

    @Test void fullAddressReadUsesTheExactAuditTraceAndTokenOwner() throws Exception {
        mvc().perform(get("/open/nail/addresses/12").param("consumerId", "99")
            .requestAttr(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE, principal)
            .requestAttr(ConsumerWebConfiguration.REQUEST_ID_ATTRIBUTE, "address-http-000002"))
            .andExpect(jsonPath("$.requestId").value("address-http-000002"));
        verify(service).detail(principal, 12L, "address-http-000002");
    }

    @Test void unknownFailuresNeverEchoDatabaseOrProviderPayloads() throws Exception {
        when(service.list(7L)).thenThrow(new IllegalStateException("password=secret; street=private-address"));
        var result = mvc().perform(get("/open/nail/addresses")
            .requestAttr(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE, principal))
            .andExpect(jsonPath("$.code").value(500)).andExpect(jsonPath("$.data.errorCode").value("CONSUMER_INTERNAL_ERROR"))
            .andReturn();
        assertFalse(result.getResponse().getContentAsString().contains("secret"));
        assertFalse(result.getResponse().getContentAsString().contains("private-address"));
    }
}
