package org.ruoyi.nail.consumer.controller;

import cn.dev33.satoken.exception.NotLoginException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import lombok.extern.slf4j.Slf4j;
import org.ruoyi.common.core.domain.R;
import org.ruoyi.nail.consumer.security.ConsumerWebConfiguration;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorDetail;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.BindException;
import org.springframework.web.bind.MissingRequestValueException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import java.util.UUID;

/** Consumer requests contain credentials and personal data: never log rejected values or exception payloads. */
@Slf4j
@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(basePackages = "org.ruoyi.nail.consumer.controller")
public class ConsumerExceptionHandler {
    @ExceptionHandler(NailBusinessException.class)
    public R<NailErrorDetail> business(NailBusinessException failure, HttpServletRequest request) {
        return failure(failure.getErrorCode().getResponseCode(), failure.getErrorCode().getCode(), failure.getMessage(), request);
    }

    @ExceptionHandler(NotLoginException.class)
    public R<NailErrorDetail> unauthenticated(HttpServletRequest request) {
        return failure(401, "CONSUMER_LOGIN_REQUIRED", "请重新登录", request);
    }

    @ExceptionHandler({BindException.class, ConstraintViolationException.class, HttpMessageNotReadableException.class,
        MissingRequestValueException.class, MethodArgumentTypeMismatchException.class, HandlerMethodValidationException.class})
    public R<NailErrorDetail> invalid(HttpServletRequest request) {
        return failure(400, "CONSUMER_INPUT_INVALID", "请检查必填项和输入格式", request);
    }

    @ExceptionHandler(Exception.class)
    public R<NailErrorDetail> unexpected(Exception exception, HttpServletRequest request) {
        String trace = trace(request);
        log.error("Consumer request failed, requestId={}, failureType={}", trace, exception.getClass().getSimpleName());
        return failure(500, "CONSUMER_INTERNAL_ERROR", "服务暂时不可用，请稍后重试", request);
    }

    private R<NailErrorDetail> failure(int code, String errorCode, String message, HttpServletRequest request) {
        var result = R.<NailErrorDetail>fail(code, message);
        result.setData(new NailErrorDetail(errorCode, trace(request)));
        return result;
    }

    private String trace(HttpServletRequest request) {
        Object value = request.getAttribute(ConsumerWebConfiguration.REQUEST_ID_ATTRIBUTE);
        if (value instanceof String trace) return trace;
        String trace = UUID.randomUUID().toString();
        request.setAttribute(ConsumerWebConfiguration.REQUEST_ID_ATTRIBUTE, trace);
        return trace;
    }
}
