package org.ruoyi.nail.fulfillment.sla;

import lombok.Data;

import java.util.Date;

/**
 * 租户级履约承诺（V065）：{@code promiseDays} 是"从支付成功起算的承诺发货天数"。
 * 支付成功时按当期生效行写成订单上的 {@code promised_ship_time} 快照，之后不重算——
 * 改了本期规则不会回头改写已付款订单的承诺，这是"准时发货率"能追溯的前提。
 */
@Data
public class NailFulfillmentSla {
    private Long id;
    private String tenantId;
    private Integer promiseDays;
    private Integer enabled;
    private Date effectiveFrom;
    private String remark;
    private Long createBy;
    private Long updateBy;
    private Date createTime;
    private Date updateTime;
}