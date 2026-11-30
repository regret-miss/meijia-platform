package org.ruoyi.nail.reception.ai;

import lombok.RequiredArgsConstructor;
import org.ruoyi.nail.reception.config.ReceptionProperties;
import org.ruoyi.nail.reception.rag.KnowledgeEvidence;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Component
@RequiredArgsConstructor
public class ReceptionOutputValidator {
    private static final Pattern INTERNAL = Pattern.compile(
        "(?i)(system[_ ]?prompt|api[_ -]?key|authorization|tenant[_ ]?id|access[_ ]?token|secret|password|数据库|mapper|系统提示)");
    private static final Pattern PRICE = Pattern.compile("(?:¥|￥)\\s*(\\d+(?:\\.\\d{1,2})?)");
    private static final Pattern SOURCE_PRICE = Pattern.compile(
        "(?i)(?:(?:¥|￥)\\s*(\\d+(?:\\.\\d{1,2})?))|(?:(\\d+(?:\\.\\d{1,2})?)\\s*(?:元|块|rmb|cny))");
    private static final Pattern UNSAFE_PROMISE = Pattern.compile("(保证|百分之百|一定可以|绝对不会|最低价|永久免费)");

    private final ReceptionProperties properties;

    public ValidationResult validate(String answer, List<KnowledgeEvidence> evidence) {
        if (answer == null || answer.isBlank()) {
            return ValidationResult.reject("EMPTY_OUTPUT");
        }
        String normalized = answer.trim();
        if (normalized.length() > properties.getMaxModelOutputChars()) {
            return ValidationResult.reject("OUTPUT_TOO_LONG");
        }
        if (INTERNAL.matcher(normalized).find() || normalized.contains("<system_rules>")) {
            return ValidationResult.reject("INTERNAL_DATA");
        }
        if (UNSAFE_PROMISE.matcher(normalized).find()) {
            return ValidationResult.reject("UNSAFE_PROMISE");
        }
        List<KnowledgeEvidence> safeEvidence = evidence == null ? List.of() : evidence;
        String sources = safeEvidence.stream().map(item -> item.content() + ' ' + item.title())
            .reduce("", (left, right) -> left + ' ' + right).toLowerCase(Locale.ROOT);
        Set<String> sourcePriceNumbers = extractPriceNumbers(sources);
        Matcher prices = PRICE.matcher(normalized);
        while (prices.find()) {
            String compact = prices.group().replaceAll("\\s+", "").toLowerCase(Locale.ROOT);
            String canonicalAmount = canonicalPrice(prices.group(1));
            if (!sources.contains(compact) && !sourcePriceNumbers.contains(canonicalAmount)) {
                return ValidationResult.reject("UNVERIFIED_PRICE");
            }
        }
        return ValidationResult.accept(normalized);
    }

    private static Set<String> extractPriceNumbers(String sources) {
        Set<String> result = new HashSet<>();
        Matcher matcher = SOURCE_PRICE.matcher(sources);
        while (matcher.find()) {
            String raw = matcher.group(1) != null ? matcher.group(1) : matcher.group(2);
            if (raw != null) {
                result.add(canonicalPrice(raw));
            }
        }
        return result;
    }

    private static String canonicalPrice(String rawNumber) {
        try {
            return new BigDecimal(rawNumber).stripTrailingZeros().toPlainString();
        } catch (NumberFormatException ignored) {
            return rawNumber;
        }
    }

    public record ValidationResult(boolean accepted, String content, String failureCode) {
        public static ValidationResult accept(String content) {
            return new ValidationResult(true, content, "");
        }

        public static ValidationResult reject(String failureCode) {
            return new ValidationResult(false, "", failureCode);
        }
    }
}
