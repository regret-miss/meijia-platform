package org.ruoyi.nail.aftersale.rule;

import lombok.Data;

import java.util.Date;

/**
 * 租户级售后规则（V065）。{@code rulesVersion} 会冻结写入 {@code nail_after_sale.rules_version}，
 * 所以它一旦创建就不可改（改了会把历史售后单的追溯版本重新贴标）。
 *
 * <p>参与校验的规则：申请窗口（{@code applyWindowDays}）、期望金额比例上限（{@code maxRefundRatioBp}）、
 * 举证要求（{@code evidenceRequired}，打开后申请必须带至少一件证据）与自动通过阈值
 * （{@code autoApproveAmountCent}，&gt; 0 且申请金额不超过阈值时自动审核通过，0=关闭）。
 * 后两项默认关闭：无生效行时一律回退 V1（不要求举证、不自动通过），存量租户行为不变。
 */
@Data
public class NailAfterSaleRule {
    private Long id;
    private String tenantId;
    private String rulesVersion;
    private Integer applyWindowDays;
    private Integer evidenceRequired;
    private Integer maxRefundRatioBp;
    private Long autoApproveAmountCent;
    private Integer enabled;
    private Date effectiveFrom;
    private String remark;
    private Long createBy;
    private Long updateBy;
    private Date createTime;
    private Date updateTime;
}