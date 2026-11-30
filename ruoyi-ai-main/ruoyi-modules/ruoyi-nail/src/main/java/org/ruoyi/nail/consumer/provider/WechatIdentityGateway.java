package org.ruoyi.nail.consumer.provider;

import org.ruoyi.nail.consumer.config.ConsumerProperties;
import org.ruoyi.nail.consumer.domain.VerifiedIdentity;
import java.util.List;

public interface WechatIdentityGateway {
    List<VerifiedIdentity> exchange(ConsumerProperties.Site site, String code);
}
