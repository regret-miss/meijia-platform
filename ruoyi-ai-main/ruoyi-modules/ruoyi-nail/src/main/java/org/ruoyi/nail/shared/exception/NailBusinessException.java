package org.ruoyi.nail.shared.exception;

import lombok.Getter;

@Getter
public class NailBusinessException extends RuntimeException {

    private final NailErrorCode errorCode;

    public NailBusinessException(NailErrorCode errorCode) {
        this(errorCode, errorCode.getDefaultMessage());
    }

    public NailBusinessException(NailErrorCode errorCode, String message) {
        super(message);
        this.errorCode = errorCode;
    }
}
