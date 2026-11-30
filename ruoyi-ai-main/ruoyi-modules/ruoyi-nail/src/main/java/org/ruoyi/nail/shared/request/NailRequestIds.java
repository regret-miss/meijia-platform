package org.ruoyi.nail.shared.request;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;

import java.util.regex.Pattern;

@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class NailRequestIds {

    private static final Pattern VALID_REQUEST_ID = Pattern.compile("[A-Za-z0-9_-]{16,64}");

    public static String requireValid(String requestId) {
        if (requestId == null || !VALID_REQUEST_ID.matcher(requestId).matches()) {
            throw new NailBusinessException(NailErrorCode.REQUEST_ID_INVALID);
        }
        return requestId;
    }

    /** Read-only sensitive access still receives a trace ID when the client does not supply one. */
    public static String forRead(String requestId) {
        return requestId == null ? java.util.UUID.randomUUID().toString() : requireValid(requestId);
    }
}
