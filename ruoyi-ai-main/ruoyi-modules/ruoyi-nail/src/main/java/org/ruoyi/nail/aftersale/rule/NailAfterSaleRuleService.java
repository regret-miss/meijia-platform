package org.ruoyi.nail.aftersale.rule;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.ruoyi.common.mybatis.core.page.PageQuery;
import org.ruoyi.common.mybatis.core.page.TableDataInfo;
import org.ruoyi.nail.shared.NailPageQueries;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import java.util.Date;
import java.util.regex.Pattern;

/**
 * 售后规则配置与申请闸门（V065）。
 *
 * <p><b>无生效行 = 既有行为</b>：没有启用且已生效的规则时回退 {@link #FALLBACK_RULES_VERSION}（V1），
 * 即"申请窗口不限制、期望金额比例不限制"，这正是本特性落地前的硬编码行为。
 *
 * <p><b>申请闸门校验三条</b>：申请窗口、期望金额比例上限、举证要求——前两条能从订单自身的数据
 * 解释清楚（支付时间、订单金额），举证要求只看"申请有没有带证据"。自动通过金额不在这里判定资金：
 * 它只决定申请落库后要不要把领域状态推进到"审核通过"，退款仍走既有 Saga 与人工路径。
 *
 * <p><b>两条规则默认关闭</b>：无生效行时 {@code evidenceRequired=false}、{@code autoApproveAmountCent=0}，
 * 存量租户行为不变；是否打开由运营在租户侧配置。
 */
@Service
public class NailAfterSaleRuleService {

    /** 无生效规则时的兜底版本号，与 V057 建表默认值一致。 */
    public static final String FALLBACK_RULES_VERSION = "V1";
    private static final Pattern VERSION = Pattern.compile("[A-Za-z0-9_.-]{1,16}");
    private static final int MAX_WINDOW_DAYS = 365;
    private static final int MAX_RATIO_BP = 10000;
    private static final int MAX_REMARK = 200;
    private static final long WINDOW_MILLIS_PER_DAY = 86_400_000L;
    /** 列表接口改造前的默认条数：pageSize 缺省时回落，避免 PageQuery 默认的"查全部"。 */
    private static final int DEFAULT_PAGE_SIZE = 50;

    private final NailAfterSaleRuleMapper rules;

    public NailAfterSaleRuleService(NailAfterSaleRuleMapper rules) {
        this.rules = rules;
    }

    public record Command(String rulesVersion, Integer applyWindowDays, Boolean evidenceRequired, Integer maxRefundRatioBp,
        Long autoApproveAmountCent, Boolean enabled, Date effectiveFrom, String remark) {}

    /**
     * 申请闸门结果：要冻结到售后单上的规则版本，以及自动通过阈值（0=关闭）。
     * 版本号不可改、阈值可改，所以"版本号 + 当时的阈值 + 当时的申请金额"合起来才是这次申请的规则快照。
     */
    public record Gate(String rulesVersion, long autoApproveAmountCent) {
        /** 无生效行 = V1 兜底：不要求举证、不自动通过。 */
        private static Gate fallback() {
            return new Gate(FALLBACK_RULES_VERSION, 0L);
        }
    }

    /**
     * 消费者可见的规则预览：只给买家必须知道的两项——申请窗口天数（0=不限制）与是否需要提供证据。
     *
     * <p><b>刻意不暴露自动通过金额阈值</b>：阈值一旦公开，消费者可以把申请金额压到阈值以内来绕过人工审核，
     * 等于把"哪些单会被自动通过"变成可套利的公开信息。阈值只对运营可见（管理端 {@code /nail/aftersale-rules}）。
     */
    public record ConsumerRulePreview(int applyWindowDays, boolean evidenceRequired) {}

    public NailAfterSaleRule effective(String tenantId) {
        return rules.findEffective(tenantId);
    }

    public TableDataInfo<NailAfterSaleRule> list(String tenantId, PageQuery pageQuery) {
        Page<NailAfterSaleRule> page = rules.selectPage(
            NailPageQueries.withDefaultSize(pageQuery, DEFAULT_PAGE_SIZE).build(), tenantId);
        return TableDataInfo.build(page);
    }

    /**
     * 申请闸门：读当期生效规则 → 校验窗口与金额比例 → 校验举证要求 → 返回本次申请的规则快照。
     * 任何一条不满足都直接抛业务异常，售后单不会落库。
     *
     * <p>窗口从<b>首次支付成功时间</b>起算，而不是订单创建时间：只有付款的订单才有售后资格，
     * 用支付时间才能与"可退款"这件事对齐。支付时间缺失时不做窗口判断——无法归因时按 V1 行为放行，
     * 由人工判定，而不是把消费者挡在门外。
     *
     * <p>举证放在窗口与比例之后，是为了不打乱既有拒绝语义与错误码；要求举证而申请没带证据时按
     * {@code AFTERSALE_INPUT_INVALID}（422，"售后参数不符合要求"）拒绝，证据文件本身的字段校验留在入口。
     */
    public Gate gate(String tenantId, Date paidTime, long expectedAmount, long orderTotalAmount, int evidenceCount) {
        NailAfterSaleRule rule = rules.findEffective(tenantId);
        if (rule == null) return Gate.fallback();
        if (rule.getApplyWindowDays() != null && rule.getApplyWindowDays() > 0 && paidTime != null) {
            long deadline = paidTime.getTime() + rule.getApplyWindowDays() * WINDOW_MILLIS_PER_DAY;
            if (System.currentTimeMillis() > deadline) {
                throw new NailBusinessException(NailErrorCode.AFTERSALE_WINDOW_EXPIRED,
                    "已超过 " + rule.getApplyWindowDays() + " 天申请窗口（规则版本 " + rule.getRulesVersion() + "）");
            }
        }
        if (rule.getMaxRefundRatioBp() != null && rule.getMaxRefundRatioBp() < MAX_RATIO_BP
            && expectedAmount > 0) {
            // 整数比较避免浮点误差：expected/total > bp/10000 ⇔ expected*10000 > total*bp。
            if (expectedAmount * 10_000L > orderTotalAmount * rule.getMaxRefundRatioBp()) {
                throw new NailBusinessException(NailErrorCode.AFTERSALE_AMOUNT_EXCEEDS_LIMIT,
                    "期望退款金额超过规则上限 " + (rule.getMaxRefundRatioBp() / 100.0) + "%（规则版本 "
                        + rule.getRulesVersion() + "）");
            }
        }
        if (flagOn(rule.getEvidenceRequired()) && evidenceCount < 1) {
            throw new NailBusinessException(NailErrorCode.AFTERSALE_INPUT_INVALID,
                "当前售后规则要求提供至少一件证据（规则版本 " + rule.getRulesVersion() + "）");
        }
        return new Gate(rule.getRulesVersion(),
            rule.getAutoApproveAmountCent() == null ? 0L : rule.getAutoApproveAmountCent());
    }

    /**
     * 消费者侧规则预览；无生效行时按 V1 兜底返回"不限制窗口、不要求举证"，与申请闸门的判定一致。
     */
    public ConsumerRulePreview consumerPreview(String tenantId) {
        NailAfterSaleRule rule = rules.findEffective(tenantId);
        if (rule == null) {
            return new ConsumerRulePreview(0, false);
        }
        return new ConsumerRulePreview(rule.getApplyWindowDays() == null ? 0 : rule.getApplyWindowDays(),
            flagOn(rule.getEvidenceRequired()));
    }

    public NailAfterSaleRule create(String tenantId, Long operatorId, Command command) {
        NailAfterSaleRule rule = new NailAfterSaleRule();
        rule.setId(IdWorker.getId());
        rule.setTenantId(tenantId);
        rule.setRulesVersion(requireVersion(command.rulesVersion()));
        rule.setApplyWindowDays(windowDays(command.applyWindowDays()));
        // 举证要求默认关闭：机制已生效，是否要求举证由运营在租户侧显式开启，避免存量租户被静默改变行为。
        rule.setEvidenceRequired(bool(command.evidenceRequired(), false) ? 1 : 0);
        rule.setMaxRefundRatioBp(refundRatioBp(command.maxRefundRatioBp()));
        rule.setAutoApproveAmountCent(autoApproveCent(command.autoApproveAmountCent()));
        rule.setEnabled(bool(command.enabled(), true) ? 1 : 0);
        rule.setEffectiveFrom(command.effectiveFrom());
        rule.setRemark(optionalText(command.remark()));
        rule.setCreateBy(operatorId);
        rule.setUpdateBy(operatorId);
        try {
            rules.insert(rule);
        } catch (DuplicateKeyException conflict) {
            throw new NailBusinessException(NailErrorCode.AFTERSALE_RULE_INVALID,
                "规则版本号已存在：" + rule.getRulesVersion());
        }
        return rules.find(tenantId, rule.getId());
    }

    public NailAfterSaleRule update(String tenantId, Long operatorId, Long id, Command command) {
        NailAfterSaleRule existing = rules.find(tenantId, id);
        if (existing == null) {
            throw new NailBusinessException(NailErrorCode.AFTERSALE_RULE_NOT_FOUND);
        }
        if (command.rulesVersion() != null && !command.rulesVersion().equals(existing.getRulesVersion())) {
            // 历史售后单已冻结该字符串，改它等于把旧单重新贴上新版本号。
            throw new NailBusinessException(NailErrorCode.AFTERSALE_RULE_INVALID, "规则版本号不可修改");
        }
        NailAfterSaleRule changed = new NailAfterSaleRule();
        changed.setId(id);
        changed.setApplyWindowDays(command.applyWindowDays() == null ? existing.getApplyWindowDays()
            : windowDays(command.applyWindowDays()));
        // 省略即保持原值：null 在上一分支就返回既有值，能走到这里的开关一定非空，
        // 所以这里不再有 fallback（create 的默认值只在新建时生效，与 update 无关）。
        changed.setEvidenceRequired(command.evidenceRequired() == null ? existing.getEvidenceRequired()
            : (command.evidenceRequired() ? 1 : 0));
        changed.setMaxRefundRatioBp(command.maxRefundRatioBp() == null ? existing.getMaxRefundRatioBp()
            : refundRatioBp(command.maxRefundRatioBp()));
        changed.setAutoApproveAmountCent(command.autoApproveAmountCent() == null ? existing.getAutoApproveAmountCent()
            : autoApproveCent(command.autoApproveAmountCent()));
        // 同上：null 分支已返回既有值，非空分支直接取显式开关，不存在不可达的 fallback。
        changed.setEnabled(command.enabled() == null ? existing.getEnabled() : (command.enabled() ? 1 : 0));
        changed.setEffectiveFrom(command.effectiveFrom() == null ? existing.getEffectiveFrom() : command.effectiveFrom());
        changed.setRemark(command.remark() == null ? existing.getRemark() : optionalText(command.remark()));
        changed.setUpdateBy(operatorId);
        rules.updateContent(tenantId, changed);
        return rules.find(tenantId, id);
    }

    public void delete(String tenantId, Long id) {
        if (rules.delete(tenantId, id) != 1) {
            throw new NailBusinessException(NailErrorCode.AFTERSALE_RULE_NOT_FOUND);
        }
    }

    private static String requireVersion(String version) {
        if (version == null || !VERSION.matcher(version).matches()) {
            throw new NailBusinessException(NailErrorCode.AFTERSALE_RULE_INVALID,
                "规则版本号只能是 1-16 位字母、数字、下划线、点或横线");
        }
        return version;
    }

    private static int windowDays(Integer days) {
        int value = days == null ? 15 : days;
        if (value < 0 || value > MAX_WINDOW_DAYS) {
            throw new NailBusinessException(NailErrorCode.AFTERSALE_RULE_INVALID,
                "申请窗口天数只能是 0-" + MAX_WINDOW_DAYS + "（0 表示不限制）");
        }
        return value;
    }

    private static int refundRatioBp(Integer bp) {
        int value = bp == null ? MAX_RATIO_BP : bp;
        if (value < 0 || value > MAX_RATIO_BP) {
            throw new NailBusinessException(NailErrorCode.AFTERSALE_RULE_INVALID,
                "退款比例上限只能是 0-10000 万分比");
        }
        return value;
    }

    private static long autoApproveCent(Long cent) {
        long value = cent == null ? 0L : cent;
        if (value < 0) {
            throw new NailBusinessException(NailErrorCode.AFTERSALE_RULE_INVALID, "自动通过金额不能为负");
        }
        return value;
    }

    private static boolean bool(Boolean value, boolean fallback) {
        return value == null ? fallback : value;
    }

    /** TINYINT(1) 开关列：只有明确的 1 视为打开，NULL 与 0 都是关闭。 */
    private static boolean flagOn(Integer flag) {
        return flag != null && flag == 1;
    }

    private static String optionalText(String value) {
        if (value == null) return null;
        if (value.length() > MAX_REMARK) {
            throw new NailBusinessException(NailErrorCode.AFTERSALE_RULE_INVALID,
                "备注不超过 " + MAX_REMARK + " 字");
        }
        return value.isBlank() ? null : value;
    }
}