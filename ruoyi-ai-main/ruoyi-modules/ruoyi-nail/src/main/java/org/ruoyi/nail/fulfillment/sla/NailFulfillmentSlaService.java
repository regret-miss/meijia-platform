package org.ruoyi.nail.fulfillment.sla;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.ruoyi.common.mybatis.core.page.PageQuery;
import org.ruoyi.common.mybatis.core.page.TableDataInfo;
import org.ruoyi.nail.shared.NailPageQueries;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.springframework.stereotype.Service;

import java.util.Date;

/**
 * 履约承诺配置（V065）。
 *
 * <p>无生效行 = 该租户不承诺发货时间，订单上的 {@code promised_ship_time} 保持为空。
 * 空值不是"准时"，而是"无法判断"：看板会把它单独计入 {@code uncoveredOrderCount}，
 * 不计入准时发货率分母，避免用"没承诺所以看起来都准时"来粉饰。
 */
@Service
public class NailFulfillmentSlaService {

    private static final int MAX_PROMISE_DAYS = 90;
    private static final int MAX_REMARK = 200;
    /** 列表接口改造前的默认条数：pageSize 缺省时回落，避免 PageQuery 默认的"查全部"。 */
    private static final int DEFAULT_PAGE_SIZE = 50;

    private final NailFulfillmentSlaMapper slas;

    public NailFulfillmentSlaService(NailFulfillmentSlaMapper slas) {
        this.slas = slas;
    }

    /** 全部字段可空：承诺天数必填（服务层校验），修改时未传即保持原值。 */
    public record Command(Integer promiseDays, Boolean enabled, Date effectiveFrom, String remark) {}

    public NailFulfillmentSla effective(String tenantId) {
        return slas.findEffective(tenantId);
    }

    public TableDataInfo<NailFulfillmentSla> list(String tenantId, PageQuery pageQuery) {
        Page<NailFulfillmentSla> page = slas.selectPage(
            NailPageQueries.withDefaultSize(pageQuery, DEFAULT_PAGE_SIZE).build(), tenantId);
        return TableDataInfo.build(page);
    }

    /**
     * 支付成功时按当期承诺算出的发货截止时间；该租户暂无生效承诺时返回 null。
     * {@code paidTime} 用支付成功那一刻，而不是订单创建时间——承诺是对"已付款订单"的承诺。
     */
    public Date promisedShipTime(String tenantId, Date paidTime) {
        NailFulfillmentSla sla = slas.findEffective(tenantId);
        if (sla == null || sla.getPromiseDays() == null) return null;
        return new Date(paidTime.getTime() + sla.getPromiseDays() * 86_400_000L);
    }

    public NailFulfillmentSla create(String tenantId, Long operatorId, Command command) {
        NailFulfillmentSla sla = new NailFulfillmentSla();
        sla.setId(IdWorker.getId());
        sla.setTenantId(tenantId);
        sla.setPromiseDays(promiseDays(command.promiseDays()));
        sla.setEnabled(command.enabled() == null || command.enabled() ? 1 : 0);
        sla.setEffectiveFrom(command.effectiveFrom());
        sla.setRemark(optionalText(command.remark()));
        sla.setCreateBy(operatorId);
        sla.setUpdateBy(operatorId);
        slas.insert(sla);
        return slas.find(tenantId, sla.getId());
    }

    public NailFulfillmentSla update(String tenantId, Long operatorId, Long id, Command command) {
        NailFulfillmentSla existing = slas.find(tenantId, id);
        if (existing == null) {
            throw new NailBusinessException(NailErrorCode.FULFILLMENT_SLA_NOT_FOUND);
        }
        NailFulfillmentSla changed = new NailFulfillmentSla();
        changed.setId(id);
        changed.setPromiseDays(command.promiseDays() == null ? existing.getPromiseDays()
            : promiseDays(command.promiseDays()));
        changed.setEnabled(command.enabled() == null ? existing.getEnabled() : (command.enabled() ? 1 : 0));
        changed.setEffectiveFrom(command.effectiveFrom() == null ? existing.getEffectiveFrom() : command.effectiveFrom());
        changed.setRemark(command.remark() == null ? existing.getRemark() : optionalText(command.remark()));
        changed.setUpdateBy(operatorId);
        slas.updateContent(tenantId, changed);
        return slas.find(tenantId, id);
    }

    public void delete(String tenantId, Long id) {
        if (slas.delete(tenantId, id) != 1) {
            throw new NailBusinessException(NailErrorCode.FULFILLMENT_SLA_NOT_FOUND);
        }
    }

    private static int promiseDays(Integer days) {
        if (days == null || days < 1 || days > MAX_PROMISE_DAYS) {
            throw new NailBusinessException(NailErrorCode.FULFILLMENT_SLA_INVALID,
                "承诺发货天数只能是 1-" + MAX_PROMISE_DAYS);
        }
        return days;
    }

    private static String optionalText(String value) {
        if (value == null) return null;
        if (value.length() > MAX_REMARK) {
            throw new NailBusinessException(NailErrorCode.FULFILLMENT_SLA_INVALID,
                "备注不超过 " + MAX_REMARK + " 字");
        }
        return value.isBlank() ? null : value;
    }
}