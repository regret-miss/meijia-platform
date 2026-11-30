package org.ruoyi.nail.notification.service;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.ruoyi.common.mybatis.core.page.PageQuery;
import org.ruoyi.common.mybatis.core.page.TableDataInfo;
import org.ruoyi.nail.notification.domain.NailNotificationTemplate;
import org.ruoyi.nail.notification.mapper.NailNotificationTemplateMapper;
import org.ruoyi.nail.shared.NailPageQueries;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 通知文案解析与配置维护（V065）。
 *
 * <p><b>解析顺序</b>：启用中的 DB 模板 → 调用方的代码兜底常量。缺行、停用、行被删除都回退，
 * 所以线上行为只有在运营显式建模板后才会改变；{@code template_code} 不在代码常量表里的事件
 * 类型，一旦建了启用模板就会被派发（这是运营的显式选择，不是配置疏漏）。
 *
 * <p><b>占位符</b>：{@code ${key}}，key 取自 outbox payload 与内置变量（orderNo/orderId/eventType）。
 * 未知占位符<b>原样保留</b>——静默清空会让"文案少了订单号"这种事故没人发现。
 */
@Service
public class NotificationTemplateService {

    public static final Set<String> BIZ_TYPES = Set.of("ORDER", "AFTERSALE", "DESIGN", "SYSTEM");
    private static final Pattern TEMPLATE_CODE = Pattern.compile("[A-Z0-9_]{3,40}");
    private static final Pattern PLACEHOLDER = Pattern.compile("\\$\\{([A-Za-z0-9_]{1,40})}");
    private static final int MAX_TITLE = 100;
    private static final int MAX_BODY = 500;
    private static final int MAX_REMARK = 200;
    /** 列表接口改造前的默认条数：pageSize 缺省时回落，避免 PageQuery 默认的"查全部"。 */
    private static final int DEFAULT_PAGE_SIZE = 100;

    private final NailNotificationTemplateMapper templates;
    private final ObjectMapper json;

    public NotificationTemplateService(NailNotificationTemplateMapper templates, ObjectMapper json) {
        this.templates = templates;
        this.json = json;
    }

    public record Command(String templateCode, String bizType, String title, String body, Boolean enabled,
        String remark) {}

    /** 派发用：启用模板或 null（由调用方回退代码常量）。 */
    public NailNotificationTemplate resolve(String tenantId, String templateCode) {
        if (tenantId == null || templateCode == null) return null;
        return templates.findEnabled(tenantId, templateCode);
    }

    /**
     * 占位符替换。替换值用 {@code Matcher.quoteReplacement} 转义，避免文案里的 {@code $} / {@code \}
     * 被当成正则反向引用（异常文案与金额里都可能出现这些字符）。
     */
    public String apply(String content, Map<String, String> variables) {
        if (content == null || content.isEmpty()) return content;
        Matcher matcher = PLACEHOLDER.matcher(content);
        StringBuilder result = new StringBuilder();
        while (matcher.find()) {
            String value = variables == null ? null : variables.get(matcher.group(1));
            matcher.appendReplacement(result,
                Matcher.quoteReplacement(value == null ? matcher.group(0) : value));
        }
        matcher.appendTail(result);
        return result.toString();
    }

    /**
     * 组装占位符变量：内置变量优先，payload 里的同名字段不覆盖内置值（内置值来自订单行本身，
     * 比事件负载更可信）。payload 不是对象或解析失败时忽略它，不让派发因为脏负载卡住。
     */
    public Map<String, String> variables(String payloadJson, String eventType, Long orderId, String orderNo) {
        Map<String, String> variables = new LinkedHashMap<>();
        if (payloadJson != null && !payloadJson.isBlank()) {
            try {
                Map<String, Object> payload = json.readValue(payloadJson, new TypeReference<>() {});
                payload.forEach((key, value) -> {
                    if (key != null && value != null) variables.put(key, String.valueOf(value));
                });
            } catch (Exception ignored) {
                // 脏负载只影响文案变量，不影响通知是否送达：变量缺失时占位符原样保留。
            }
        }
        variables.put("eventType", eventType == null ? "" : eventType);
        variables.put("orderId", orderId == null ? "" : String.valueOf(orderId));
        variables.put("orderNo", orderNo == null ? "" : orderNo);
        return variables;
    }

    public TableDataInfo<NailNotificationTemplate> list(String tenantId, String templateCode, Boolean enabled,
        PageQuery pageQuery) {
        Page<NailNotificationTemplate> page = templates.selectPage(
            NailPageQueries.withDefaultSize(pageQuery, DEFAULT_PAGE_SIZE).build(), tenantId, templateCode,
            enabled == null ? null : (enabled ? 1 : 0));
        return TableDataInfo.build(page);
    }

    public NailNotificationTemplate create(String tenantId, Long operatorId, Command command) {
        String code = requireCode(command.templateCode());
        NailNotificationTemplate template = new NailNotificationTemplate();
        template.setId(IdWorker.getId());
        template.setTenantId(tenantId);
        template.setTemplateCode(code);
        template.setBizType(requireBizType(command.bizType()));
        template.setTitle(requireText(command.title(), MAX_TITLE, "标题"));
        template.setBody(requireText(command.body(), MAX_BODY, "正文"));
        template.setVersion(1);
        template.setEnabled(command.enabled() == null || command.enabled() ? 1 : 0);
        template.setRemark(optionalText(command.remark(), MAX_REMARK, "备注"));
        template.setCreateBy(operatorId);
        template.setUpdateBy(operatorId);
        try {
            templates.insert(template);
        } catch (DuplicateKeyException conflict) {
            throw new NailBusinessException(NailErrorCode.NOTIFICATION_TEMPLATE_INVALID,
                "该事件类型已存在模板：" + code);
        }
        return templates.find(tenantId, template.getId());
    }

    public NailNotificationTemplate update(String tenantId, Long operatorId, Long id, Command command) {
        NailNotificationTemplate existing = templates.find(tenantId, id);
        if (existing == null) {
            throw new NailBusinessException(NailErrorCode.NOTIFICATION_TEMPLATE_INVALID, "模板不存在");
        }
        NailNotificationTemplate changed = new NailNotificationTemplate();
        changed.setId(id);
        // 事件类型是既有通知的追溯键（nail_notification.template_code），不允许改；改了会让历史通知对不上文案。
        changed.setBizType(requireBizType(command.bizType() == null ? existing.getBizType() : command.bizType()));
        changed.setTitle(command.title() == null ? existing.getTitle() : requireText(command.title(), MAX_TITLE, "标题"));
        changed.setBody(command.body() == null ? existing.getBody() : requireText(command.body(), MAX_BODY, "正文"));
        changed.setEnabled(command.enabled() == null ? existing.getEnabled() : (command.enabled() ? 1 : 0));
        changed.setRemark(command.remark() == null ? existing.getRemark()
            : optionalText(command.remark(), MAX_REMARK, "备注"));
        changed.setUpdateBy(operatorId);
        templates.updateContent(tenantId, changed);
        return templates.find(tenantId, id);
    }

    public void delete(String tenantId, Long id) {
        if (templates.delete(tenantId, id) != 1) {
            throw new NailBusinessException(NailErrorCode.NOTIFICATION_TEMPLATE_INVALID, "模板不存在");
        }
    }

    private static String requireCode(String code) {
        if (code == null || !TEMPLATE_CODE.matcher(code).matches()) {
            throw new NailBusinessException(NailErrorCode.NOTIFICATION_TEMPLATE_INVALID,
                "事件类型只能是 3-40 位大写字母、数字或下划线");
        }
        return code;
    }

    private static String requireBizType(String bizType) {
        if (bizType == null || !BIZ_TYPES.contains(bizType)) {
            throw new NailBusinessException(NailErrorCode.NOTIFICATION_TEMPLATE_INVALID,
                "业务类型只能是 " + BIZ_TYPES);
        }
        return bizType;
    }

    private static String requireText(String value, int max, String label) {
        if (value == null || value.isBlank() || value.length() > max) {
            throw new NailBusinessException(NailErrorCode.NOTIFICATION_TEMPLATE_INVALID,
                label + "不能为空且不超过 " + max + " 字");
        }
        return value;
    }

    private static String optionalText(String value, int max, String label) {
        if (value == null) return null;
        if (value.length() > max) {
            throw new NailBusinessException(NailErrorCode.NOTIFICATION_TEMPLATE_INVALID,
                label + "不超过 " + max + " 字");
        }
        return value.isBlank() ? null : value;
    }
}