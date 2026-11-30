package org.ruoyi.nail.customer.dto;

import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class ContactQuery {
    @Size(max = 128)
    private String keyword;
    @Size(max = 32)
    private String channelCode;
    @Size(max = 24)
    private String status;
    private Long customerId;
}
