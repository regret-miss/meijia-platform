package org.ruoyi.nail.reception.ai;

public class ReceptionModelUnavailableException extends RuntimeException {
    private final ReceptionModelFailureCode failureCode;

    public ReceptionModelUnavailableException(String message) {
        this(ReceptionModelFailureCode.PROVIDER_ERROR, message);
    }

    public ReceptionModelUnavailableException(String message, Throwable cause) {
        this(ReceptionModelFailureCode.PROVIDER_ERROR, message, cause);
    }

    public ReceptionModelUnavailableException(ReceptionModelFailureCode failureCode, String message) {
        super(message);
        this.failureCode = failureCode;
    }

    public ReceptionModelUnavailableException(ReceptionModelFailureCode failureCode, String message,
                                              Throwable cause) {
        super(message, cause);
        this.failureCode = failureCode;
    }

    public ReceptionModelFailureCode getFailureCode() {
        return failureCode;
    }
}
