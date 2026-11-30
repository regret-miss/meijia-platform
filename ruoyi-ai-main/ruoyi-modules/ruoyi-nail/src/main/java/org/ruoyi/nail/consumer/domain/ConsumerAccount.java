package org.ruoyi.nail.consumer.domain;

import lombok.Data;

@Data
public class ConsumerAccount {
    private Long id;
    private String displayName;
    private String status;
    private int version;
    private long sessionEpoch;
}
