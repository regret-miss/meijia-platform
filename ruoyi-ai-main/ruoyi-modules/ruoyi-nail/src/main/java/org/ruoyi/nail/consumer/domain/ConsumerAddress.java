package org.ruoyi.nail.consumer.domain;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class ConsumerAddress {
    private Long id;
    private Long consumerId;
    private String tenantId;
    private String payloadCipher;
    private Boolean isDefault;
    private Integer version;
}
