package org.ruoyi.nail.shared.exception;

import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.ruoyi.common.core.domain.R;
import org.ruoyi.nail.shared.NailConstants;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@Slf4j
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
@RestControllerAdvice(basePackages = "org.ruoyi.nail")
public class NailExceptionHandler {

    @ExceptionHandler(NailBusinessException.class)
    public R<NailErrorDetail> handleNailBusinessException(NailBusinessException exception,
                                                           HttpServletRequest request) {
        NailErrorCode error = exception.getErrorCode();
        String requestId = request.getHeader(NailConstants.REQUEST_ID_HEADER);
        log.warn("Nail operation rejected, errorCode={}, requestId={}", error.getCode(), requestId);
        R<NailErrorDetail> response = R.fail(error.getResponseCode(), exception.getMessage());
        response.setData(new NailErrorDetail(error.getCode(), requestId));
        return response;
    }
}
