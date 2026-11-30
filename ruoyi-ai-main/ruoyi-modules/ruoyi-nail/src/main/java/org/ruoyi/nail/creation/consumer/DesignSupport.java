package org.ruoyi.nail.creation.consumer;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import org.ruoyi.nail.consumer.mapper.ConsumerIdentityMapper;
import org.ruoyi.nail.consumer.security.ConsumerPrincipal;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/** Design validation and canonical command serialization, independent of the sizing implementation. */
@RequiredArgsConstructor
public class DesignSupport {
    private final ConsumerIdentityMapper identities;
    private final Validator validator;
    private final ObjectMapper json;

    public void owner(ConsumerPrincipal owner) {
        if (owner == null || owner.consumerId() == null) missing();
        tenant(owner.tenantId());
        owner.requireAccount(identities.lockConsumer(owner.consumerId()));
        if (identities.hasMembership(owner.consumerId(), owner.tenantId()) != 1) missing();
    }

    public void validate(Object value) {
        if (value == null || !validator.validate(value).isEmpty()) invalid();
    }

    public String encode(Object value) {
        try { return json.writeValueAsString(value); }
        catch (JsonProcessingException e) { throw new IllegalStateException("Cannot serialize design snapshot", e); }
    }

    public String hash(Object value) { return digest(encode(value)); }

    public <T> T decode(String value, Class<T> type) {
        try { return json.readValue(value, type); }
        catch (JsonProcessingException e) {
            throw new NailBusinessException(NailErrorCode.CREATION_RESULT_INTEGRITY_FAILED);
        }
    }

    public static String digest(String value) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8))); }
        catch (NoSuchAlgorithmException e) { throw new IllegalStateException("SHA-256 unavailable", e); }
    }

    public static void tenant(String tenant) {
        if (tenant == null || !tenant.matches("[A-Za-z0-9_-]{1,20}")) invalid();
    }
    public static void invalid() { throw new NailBusinessException(NailErrorCode.CREATION_INPUT_INVALID); }
    public static void missing() { throw new NailBusinessException(NailErrorCode.CREATION_TASK_NOT_FOUND); }
    public static void conflict() { throw new NailBusinessException(NailErrorCode.CREATION_RESULT_STATE_INVALID); }
}
