package org.ruoyi.nail.consumer.merge;

import org.ruoyi.nail.consumer.mapper.ConsumerMergeMapper;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import lombok.RequiredArgsConstructor;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.ruoyi.nail.shared.request.NailRequestIds;
import org.springframework.transaction.annotation.Transactional;
import java.util.function.Supplier;

/** Dedicated merge command ledger; command receipt and domain writes always commit together. */
@RequiredArgsConstructor
public class ConsumerMergeCommands {
    public enum Actor { CONSUMER, STAFF, WORKER }
    public record Command(Actor type, Long actorId, String tenantId, String requestId, String operation, String hash, String reason) { }
    private final ConsumerMergeMapper mapper;

    public Long replay(Command command) {
        validate(command);
        var existing = mapper.action(command.type().name(), command.actorId(), command.requestId());
        return existing == null ? null : result(command, existing);
    }

    @Transactional(rollbackFor = Exception.class)
    public Long execute(Command command, Supplier<Long> work) {
        validate(command);
        mapper.reserve(IdWorker.getId(), command.type().name(), command.actorId(), command.tenantId(), command.requestId(), command.operation(), command.hash(), command.reason());
        var row = mapper.lockAction(command.type().name(), command.actorId(), command.requestId());
        Long existing = result(command, row);
        if (existing != null) return existing;
        Long id = work.get();
        if (id == null || mapper.finish(command.type().name(), command.actorId(), command.requestId(), id) != 1) {
            throw new IllegalStateException("Merge command lost receipt lock");
        }
        return id;
    }

    private Long result(Command command, ConsumerMergeMapper.Action row) {
        if (!command.tenantId().equals(row.tenantId()) || !command.operation().equals(row.operation()) || !command.hash().equals(row.payloadHash())) {
            throw new NailBusinessException(NailErrorCode.REQUEST_ID_CONFLICT);
        }
        return row.resourceId();
    }

    private void validate(Command command) {
        NailRequestIds.requireValid(command.requestId());
        if (command.type() == null || command.actorId() == null || command.actorId() <= 0 || command.tenantId() == null
            || !command.tenantId().matches("[A-Za-z0-9_-]{1,20}") || command.hash() == null || !command.hash().matches("[a-f0-9]{64}")) {
            throw new NailBusinessException(NailErrorCode.CONSUMER_MERGE_INVALID);
        }
    }
}
