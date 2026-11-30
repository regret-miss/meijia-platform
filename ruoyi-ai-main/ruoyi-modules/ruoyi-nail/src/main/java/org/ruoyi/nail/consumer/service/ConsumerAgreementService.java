package org.ruoyi.nail.consumer.service;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import lombok.RequiredArgsConstructor;
import org.ruoyi.nail.consumer.domain.AgreementType;
import org.ruoyi.nail.consumer.domain.ConsumerAgreement;
import org.ruoyi.nail.consumer.mapper.ConsumerConsentMapper;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.transaction.annotation.Transactional;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;

@RequiredArgsConstructor
public class ConsumerAgreementService {
    private final ConsumerConsentMapper mapper;

    public List<ConsumerAgreement> current() {
        return Arrays.stream(AgreementType.values()).map(mapper::current).filter(Objects::nonNull).toList();
    }

    public List<ConsumerAgreement> history(AgreementType type) { return mapper.history(type); }

    @Transactional(rollbackFor = Exception.class)
    public ConsumerAgreement publish(AgreementType type, String version, String title, String content, Long operatorId) {
        ConsumerAgreement agreement = new ConsumerAgreement();
        agreement.setId(IdWorker.getId());
        agreement.setAgreementType(type);
        agreement.setVersion(version);
        agreement.setTitle(title);
        agreement.setContent(content);
        agreement.setPublishedBy(Objects.requireNonNull(operatorId));
        agreement.setEffectiveFrom(LocalDateTime.now(ZoneOffset.UTC));
        try {
            agreement.setContentHash(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content.getBytes(StandardCharsets.UTF_8))));
            mapper.publish(agreement);
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        } catch (DuplicateKeyException duplicate) {
            throw new NailBusinessException(NailErrorCode.CONSUMER_AGREEMENT_STALE, "该协议版本已经发布，不可覆盖原文");
        }
        return agreement;
    }
}
