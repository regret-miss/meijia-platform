package org.ruoyi.nail.consumer.controller;

import org.ruoyi.common.core.domain.R;
import org.ruoyi.nail.consumer.security.ConsumerWebConfiguration;
import org.ruoyi.nail.shared.exception.NailErrorDetail;
import org.springframework.core.MethodParameter;
import org.springframework.http.MediaType;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.http.server.ServletServerHttpRequest;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyAdvice;
import java.util.UUID;

/** Consumer wire contract adapts the existing R envelope without changing admin or provider callback responses. */
@RestControllerAdvice
public class ConsumerResponseAdvice implements ResponseBodyAdvice<Object> {
    @Override public boolean supports(MethodParameter returnType, Class<? extends HttpMessageConverter<?>> converterType) {
        return R.class.isAssignableFrom(returnType.getParameterType());
    }

    @Override public Object beforeBodyWrite(Object body, MethodParameter returnType, MediaType contentType,
        Class<? extends HttpMessageConverter<?>> converterType, ServerHttpRequest request, ServerHttpResponse response) {
        if (!(body instanceof R<?> result) || !(request instanceof ServletServerHttpRequest servlet)) return body;
        var http = servlet.getServletRequest();
        String path = http.getRequestURI().substring(http.getContextPath().length());
        if (!path.startsWith("/open/nail/")) return body;
        Object trace = http.getAttribute(ConsumerWebConfiguration.REQUEST_ID_ATTRIBUTE);
        String requestId = trace instanceof String value ? value : UUID.randomUUID().toString();
        http.setAttribute(ConsumerWebConfiguration.REQUEST_ID_ATTRIBUTE, requestId);
        response.getHeaders().set("X-Request-Id", requestId);
        response.getHeaders().setCacheControl("no-store");
        Object data = result.getData() instanceof NailErrorDetail error ? new NailErrorDetail(error.errorCode(), requestId) : result.getData();
        return new Envelope(result.getCode(), result.getMsg(), requestId, data);
    }

    public record Envelope(int code, String message, String requestId, Object data) { }
}
