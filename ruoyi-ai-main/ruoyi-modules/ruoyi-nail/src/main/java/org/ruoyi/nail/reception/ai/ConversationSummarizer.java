package org.ruoyi.nail.reception.ai;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 会话确定性摘要器（阶段 B）。
 *
 * <p>设计要点：</p>
 * <ul>
 *   <li><b>不用模型</b>——纯确定性正则抽取，省 token，对齐 Codex harness 的"抽取式摘要优于生成式"经验</li>
 *   <li>从最近 N 轮消息里抽：服务类型、价位区间、日期/时间偏好、地点、技师偏好、客户偏好关键词</li>
 *   <li>输出形如"客户问过 X、提过 Y"，作为 L2 中程摘要喂给 ContextAssembler</li>
 * </ul>
 */
@Slf4j
@Component
public class ConversationSummarizer {

    private static final Pattern PRICE_PATTERN = Pattern.compile(
        "(?:¥|￥|人民币|RMB)\\s*(\\d{2,5})(?:\\s*[-~到至]\\s*(\\d{2,5}))?");
    private static final Pattern TIME_PATTERN = Pattern.compile(
        "(今天|明天|后天|大后天|今晚|明晚|周末|周六|周日|周[一二三四五六五]|下周|这周|本月|下个月|\\d{1,2}\\s*月\\s*\\d{1,2}\\s*[日号]?|\\d{1,2}\\s*[日号])");
    private static final Pattern TECHNICIAN_PATTERN = Pattern.compile(
        "(?:技师|美甲师|老师)\\s*([\\u4e00-\\u9fa5A-Za-z]{1,10})|([\\u4e00-\\u9fa5A-Za-z]{1,5})\\s*(?:技师|美甲师|老师)");

    /** 常见美甲服务关键词（用于"服务类型"槽位） */
    private static final List<String> SERVICE_KEYWORDS = List.of(
        "纯色", "法式", "渐变", "延长", "光疗", "甲片", "贴片", "水晶",
        "猫眼", "磁铁", "亮片", "闪粉", "蝴蝶", "圣诞", "新年",
        "短甲", "长甲", "方圆形", "尖形", "圆形", "杏仁"
    );

    /** 客户偏好关键词 */
    private static final List<String> PREFERENCE_KEYWORDS = List.of(
        "短指甲", "指甲短", "简约", "低调", "自然", "便宜", "平价",
        "好看", "气质", "可爱", "温柔", "高级", "耐看", "显白", "清新"
    );

    /**
     * 从历史轮次中抽取关键摘要。返回空字符串表示无可抽取信息。
     */
    public String summarize(List<ConversationContextLoader.ConversationTurn> turns) {
        if (turns == null || turns.isEmpty()) {
            return "";
        }
        Map<String, Object> facts = new HashMap<>();
        List<String> mentionedServices = new ArrayList<>();
        List<String> mentionedTimes = new ArrayList<>();
        List<String> mentionedTechnicians = new ArrayList<>();
        List<String> priceRanges = new ArrayList<>();
        List<String> preferences = new ArrayList<>();

        for (ConversationContextLoader.ConversationTurn turn : turns) {
            if (!"user".equalsIgnoreCase(turn.role())) {
                continue; // 只从客户发言里抽
            }
            String text = turn.content();
            for (String kw : SERVICE_KEYWORDS) {
                if (text.contains(kw) && !mentionedServices.contains(kw)) {
                    mentionedServices.add(kw);
                }
            }
            for (String kw : PREFERENCE_KEYWORDS) {
                if (text.contains(kw) && !preferences.contains(kw)) {
                    preferences.add(kw);
                }
            }
            Matcher pm = PRICE_PATTERN.matcher(text);
            while (pm.find()) {
                String range = pm.group(2) == null
                    ? "约" + pm.group(1) + "元"
                    : pm.group(1) + "~" + pm.group(2) + "元";
                if (!priceRanges.contains(range)) {
                    priceRanges.add(range);
                }
            }
            Matcher tm = TIME_PATTERN.matcher(text);
            while (tm.find()) {
                String t = tm.group();
                if (!mentionedTimes.contains(t)) {
                    mentionedTimes.add(t);
                }
            }
            Matcher tech = TECHNICIAN_PATTERN.matcher(text);
            while (tech.find()) {
                String name = tech.group(1) != null ? tech.group(1) : tech.group(2);
                if (name != null && !name.isBlank() && !mentionedTechnicians.contains(name)) {
                    mentionedTechnicians.add(name);
                }
            }
        }

        facts.put("services", mentionedServices);
        facts.put("times", mentionedTimes);
        facts.put("technicians", mentionedTechnicians);
        facts.put("priceRanges", priceRanges);
        facts.put("preferences", preferences);

        return render(facts, turns.size());
    }

    private static String render(Map<String, Object> facts, int turnCount) {
        StringBuilder sb = new StringBuilder();
        sb.append("基于此前 ").append(turnCount).append(" 轮对话的事实摘要：");
        boolean any = false;
        @SuppressWarnings("unchecked")
        List<String> services = (List<String>) facts.get("services");
        if (!services.isEmpty()) {
            sb.append("\n- 客户提到过的服务/款式：").append(String.join("、", services));
            any = true;
        }
        @SuppressWarnings("unchecked")
        List<String> times = (List<String>) facts.get("times");
        if (!times.isEmpty()) {
            sb.append("\n- 客户提到过的时间偏好：").append(String.join("、", times));
            any = true;
        }
        @SuppressWarnings("unchecked")
        List<String> techs = (List<String>) facts.get("technicians");
        if (!techs.isEmpty()) {
            sb.append("\n- 客户提到过的技师：").append(String.join("、", techs));
            any = true;
        }
        @SuppressWarnings("unchecked")
        List<String> prices = (List<String>) facts.get("priceRanges");
        if (!prices.isEmpty()) {
            sb.append("\n- 客户讨论过的价位：").append(String.join("、", prices));
            any = true;
        }
        @SuppressWarnings("unchecked")
        List<String> prefs = (List<String>) facts.get("preferences");
        if (!prefs.isEmpty()) {
            sb.append("\n- 客户表达过的偏好：").append(String.join("、", prefs));
            any = true;
        }
        if (!any) {
            return ""; // 没有任何抽取到的事实，不污染 prompt
        }
        return sb.toString();
    }
}