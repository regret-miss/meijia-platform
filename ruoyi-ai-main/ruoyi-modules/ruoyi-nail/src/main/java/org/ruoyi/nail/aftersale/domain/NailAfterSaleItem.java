package org.ruoyi.nail.aftersale.domain;

import lombok.Data;

/** Per-line claim quantities and amounts. */
@Data
public class NailAfterSaleItem {
    private Long id;
    private String tenantId;
    private Long afterSaleId;
    private Long orderItemId;
    private Integer quantity;
    private Long amount;
}
