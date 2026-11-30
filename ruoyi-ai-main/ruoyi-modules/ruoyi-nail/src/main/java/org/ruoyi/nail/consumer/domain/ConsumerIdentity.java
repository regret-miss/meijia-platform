package org.ruoyi.nail.consumer.domain;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class ConsumerIdentity {
    private Long id;
    private Long consumerId;
    private String identityType;
    private String appId;
    private String externalHash;
    private String externalCipher;
}
