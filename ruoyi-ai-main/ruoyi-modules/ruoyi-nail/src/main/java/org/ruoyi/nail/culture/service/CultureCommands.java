package org.ruoyi.nail.culture.service;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.ruoyi.nail.culture.mapper.CultureMapper;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.ruoyi.nail.shared.request.NailRequestIds;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.function.Supplier;

/** Shared culture command receipt. The business service owns the surrounding transaction. */
public final class CultureCommands {
    private final CultureMapper mapper;
    private final ObjectMapper json;

    public CultureCommands(CultureMapper mapper, ObjectMapper json) {
        this.mapper = mapper;
        this.json = json;
    }

    public Long execute(String tenant, Long actor, String requestId, String operation,
                        String payloadHash, String reason, Supplier<Long> work) {
        requireTenant(tenant);
        NailRequestIds.requireValid(requestId);
        if (actor == null || actor <= 0) throw new NailBusinessException(NailErrorCode.CULTURE_INPUT_INVALID);
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("Culture commands require a business transaction");
        }
        mapper.reserve(IdWorker.getId(), tenant, requestId, operation, payloadHash, actor, reason);
        var action = mapper.lockAction(tenant, requestId);
        if (!operation.equals(action.getOperation()) || !payloadHash.equals(action.getPayloadHash())) {
            throw new NailBusinessException(NailErrorCode.REQUEST_ID_CONFLICT);
        }
        if (action.getResourceId() != null) return action.getResourceId();
        Long id = work.get();
        if (mapper.finishAction(tenant, action.getId(), id) != 1) throw new IllegalStateException("Culture action lost lock");
        return id;
    }

    public String hash(Object value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(json.writeValueAsString(value).getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException | JsonProcessingException failure) {
            throw new IllegalStateException("Culture fingerprint failed");
        }
    }

    public static void requireTenant(String tenant) {
        if (tenant == null || !tenant.matches("[A-Za-z0-9_-]{1,20}")) {
            throw new NailBusinessException(NailErrorCode.CULTURE_INPUT_INVALID);
        }
    }
}
