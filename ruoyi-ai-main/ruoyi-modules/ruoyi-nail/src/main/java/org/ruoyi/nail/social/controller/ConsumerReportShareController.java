package org.ruoyi.nail.social.controller;

import cn.dev33.satoken.annotation.SaIgnore;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.ruoyi.common.core.domain.R;
import org.ruoyi.nail.consumer.security.ConsumerPrincipal;
import org.ruoyi.nail.consumer.security.ConsumerWebConfiguration;
import org.ruoyi.nail.social.mapper.ConsumerSocialMapper;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.*;

@SaIgnore
@RestController
@RequestMapping("/open/nail/report")
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "nail.consumer", name = "enabled", havingValue = "true")
public class ConsumerReportShareController {
    private static final String CODE_CHARS = "abcdefghjkmnpqrstuvwxyz23456789";
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final DateTimeFormatter MD_FMT = DateTimeFormatter.ofPattern("MM/dd");
    private static final DateTimeFormatter YMD_DOT_FMT = DateTimeFormatter.ofPattern("yyyy.MM.dd");

    private static final List<StyleCluster> STYLE_CLUSTERS = List.of(
        new StyleCluster("heritage", "雅韵", "东方雅韵", List.of("非遗", "湘绣", "缠枝", "刺绣", "水墨", "国风", "东方")),
        new StyleCluster("clear", "清透", "清透治愈", List.of("猫眼", "玻璃珠", "青提", "冰透", "极光", "海盐", "清透", "果冻")),
        new StyleCluster("cool", "甜酷", "甜酷前卫", List.of("苗银", "银", "辣妹", "星轨", "蝴蝶", "暗黑", "金属", "千禧")),
        new StyleCluster("gentle", "温柔", "温柔通勤", List.of("法式", "腮红", "蜜桃", "裸粉", "通勤", "短方圆", "温柔", "奶白")),
        new StyleCluster("couture", "高定", "高定氛围", List.of("婚甲", "山茶", "芭蕾", "金箔", "碎钻", "琥珀", "玳瑁", "高定", "杏仁甲"))
    );

    private static final List<String> KEYWORD_TOKENS = List.of(
        "湘绣", "缠枝", "苗银", "非遗", "猫眼", "极光", "冰透", "清透",
        "杏仁甲", "短方圆", "芭蕾甲", "水滴甲", "长椭圆", "法式", "腮红",
        "琥珀", "金箔", "碎钻", "蝴蝶", "手工", "高定"
    );

    private final ConsumerSocialMapper mapper;
    private final ObjectMapper objectMapper;

    /**
     * 实时聚合当前消费者的真实美甲报告（严格基于 MySQL 真实行为数据，随浏览/收藏/AI生图/下单/发帖实时变化）。
     */
    @GetMapping("/summary")
    public R<ReportSummaryView> summary(
        @RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal principal,
        @RequestParam(defaultValue = "month") String period) {
        String p = switch (period == null ? "month" : period.toLowerCase(Locale.ROOT)) {
            case "day", "week", "month", "year" -> period.toLowerCase(Locale.ROOT);
            default -> "month";
        };
        String tenantId = principal.tenantId();
        long consumerId = principal.consumerId();

        var profileExt = mapper.findProfileExt(consumerId);
        String displayName = mapper.findDisplayName(consumerId);
        LocalDateTime createTime = mapper.findConsumerCreateTime(consumerId);
        var history = mapper.listHistory(tenantId, consumerId, null);
        var favorites = mapper.listFavorites(tenantId, consumerId, "PRODUCT");
        var artworks = mapper.listMyAiArtworks(tenantId, consumerId);
        var orders = mapper.listReportOrders(tenantId, consumerId);
        var posts = mapper.listReportPosts(tenantId, consumerId);
        var scores = mapper.listConsumerActivityScores(tenantId);

        LocalDateTime now = LocalDateTime.now();
        LocalDate today = now.toLocalDate();

        // 1. 时间窗口与分桶配置
        LocalDateTime windowStart;
        int bucketCount;
        List<String> dateTicks;
        String periodTitle;
        String periodExploreLabel;
        switch (p) {
            case "day" -> {
                windowStart = today.atStartOfDay();
                bucketCount = 6;
                dateTicks = List.of("04:00", "10:00", "16:00", "此刻");
                periodTitle = "今日已试";
                periodExploreLabel = "今日探索";
            }
            case "week" -> {
                windowStart = today.minusDays(6).atStartOfDay();
                bucketCount = 7;
                dateTicks = List.of(
                    today.minusDays(6).format(MD_FMT),
                    today.minusDays(4).format(MD_FMT),
                    today.minusDays(2).format(MD_FMT),
                    today.format(MD_FMT)
                );
                periodTitle = "本周已试";
                periodExploreLabel = "本周探索";
            }
            case "year" -> {
                windowStart = today.minusMonths(11).withDayOfMonth(1).atStartOfDay();
                bucketCount = 12;
                dateTicks = List.of(
                    String.format("%02d月", today.minusMonths(9).getMonthValue()),
                    String.format("%02d月", today.minusMonths(6).getMonthValue()),
                    String.format("%02d月", today.minusMonths(3).getMonthValue()),
                    String.format("%02d月", today.getMonthValue())
                );
                periodTitle = "今年已试";
                periodExploreLabel = "今年探索";
            }
            default -> {
                windowStart = today.minusDays(29).atStartOfDay();
                bucketCount = 8;
                dateTicks = List.of(
                    today.minusDays(21).format(MD_FMT),
                    today.minusDays(14).format(MD_FMT),
                    today.minusDays(7).format(MD_FMT),
                    today.format(MD_FMT)
                );
                periodTitle = "本月已试";
                periodExploreLabel = "本月探索";
            }
        }

        // 2. 统计时间窗口内真实探索数 & 真实趋势分桶曲线
        int[] buckets = new int[bucketCount];
        Set<String> windowDistinctStyles = new HashSet<>();
        int windowAiCount = 0;
        int totalDoneAi = 0;
        Set<LocalDate> activeDates = new HashSet<>();

        long totalWindowSeconds = Math.max(1L, Duration.between(windowStart, now).getSeconds());

        for (var h : history) {
            LocalDateTime ts = h.getLastViewedAt();
            int vc = h.getViewCount() == null ? 1 : Math.max(1, h.getViewCount());
            if (ts != null) {
                activeDates.add(ts.toLocalDate());
                if (!ts.isBefore(windowStart)) {
                    windowDistinctStyles.add("P:" + h.getProductId());
                    int b = bucketIndex(ts, windowStart, totalWindowSeconds, bucketCount, p, today);
                    buckets[b] += vc;
                }
            }
        }
        for (var f : favorites) {
            LocalDateTime ts = f.getCreateTime();
            if (ts != null) {
                activeDates.add(ts.toLocalDate());
                if (!ts.isBefore(windowStart)) {
                    windowDistinctStyles.add("P:" + f.getTargetId());
                    int b = bucketIndex(ts, windowStart, totalWindowSeconds, bucketCount, p, today);
                    buckets[b] += 2;
                }
            }
        }
        for (var a : artworks) {
            if ("DONE".equalsIgnoreCase(a.getStatus())) {
                totalDoneAi++;
            }
            LocalDateTime ts = a.getCreateTime();
            if (ts != null) {
                activeDates.add(ts.toLocalDate());
                if (!ts.isBefore(windowStart) && "DONE".equalsIgnoreCase(a.getStatus())) {
                    windowAiCount++;
                    windowDistinctStyles.add("AI:" + a.getId());
                    int b = bucketIndex(ts, windowStart, totalWindowSeconds, bucketCount, p, today);
                    buckets[b] += 3;
                }
            }
        }
        for (var o : orders) {
            LocalDateTime ts = o.getCreateTime();
            if (ts != null) {
                activeDates.add(ts.toLocalDate());
                if (!ts.isBefore(windowStart)) {
                    windowDistinctStyles.add("O:" + o.getId());
                    int b = bucketIndex(ts, windowStart, totalWindowSeconds, bucketCount, p, today);
                    buckets[b] += 4;
                }
            }
        }
        for (var post : posts) {
            LocalDateTime ts = post.getCreateTime();
            if (ts != null) {
                activeDates.add(ts.toLocalDate());
                if (!ts.isBefore(windowStart)) {
                    int b = bucketIndex(ts, windowStart, totalWindowSeconds, bucketCount, p, today);
                    buckets[b] += 2;
                }
            }
        }

        List<Integer> series = new ArrayList<>(bucketCount);
        for (int v : buckets) series.add(v);

        int triedCount = windowDistinctStyles.size();

        // 3. 真实全站达人排行（基于真实数据库所有活跃消费者活跃分）
        long myScore = 0L;
        for (var sc : scores) {
            if (Objects.equals(sc.getConsumerId(), consumerId)) {
                myScore = sc.getScore() == null ? 0L : sc.getScore();
                break;
            }
        }
        int higherCount = 0;
        for (var sc : scores) {
            if (!Objects.equals(sc.getConsumerId(), consumerId)) {
                long s = sc.getScore() == null ? 0L : sc.getScore();
                if (s > myScore) higherCount++;
            }
        }
        int rank = higherCount + 1;

        // 4. 真实美甲记忆天数（注册至今真实天数）& 连续探索天数（真实连续活跃日期）
        int memoryDays = createTime == null
            ? 1
            : (int) Math.max(1L, ChronoUnit.DAYS.between(createTime.toLocalDate(), today) + 1L);

        int streakDays = 0;
        LocalDate cursor = activeDates.contains(today) ? today : today.minusDays(1);
        while (activeDates.contains(cursor)) {
            streakDays++;
            cursor = cursor.minusDays(1);
        }

        // 5. 真实 Top 本命榜单（只汇总用户真实浏览/收藏/AI 作品，零伪造“月光海盐”）
        Map<String, TopItemAgg> aggMap = new LinkedHashMap<>();
        for (var h : history) {
            String key = "P:" + h.getProductId();
            int vc = h.getViewCount() == null ? 1 : Math.max(1, h.getViewCount());
            String cleanTitle = cleanTitle(h.getTitle(), "定制穿戴甲");
            String sub = (h.getShapeLabel() != null && !h.getShapeLabel().isBlank()) ? h.getShapeLabel() : "浏览足迹";
            var agg = aggMap.computeIfAbsent(key, k -> new TopItemAgg(String.valueOf(h.getProductId()), "product", cleanTitle, sub, h.getCoverUrl()));
            agg.views += vc;
            agg.score += vc * 2;
            if (agg.cover == null || agg.cover.isBlank()) agg.cover = h.getCoverUrl();
        }
        for (var f : favorites) {
            String key = "P:" + f.getTargetId();
            String cleanTitle = cleanTitle(f.getTitle(), "收藏穿戴甲");
            var agg = aggMap.computeIfAbsent(key, k -> new TopItemAgg(String.valueOf(f.getTargetId()), "product", cleanTitle, "红心收藏", f.getCoverUrl()));
            agg.favored = true;
            agg.sub = "红心收藏";
            agg.views = Math.max(1, agg.views);
            agg.score += 5;
            if (agg.cover == null || agg.cover.isBlank()) agg.cover = f.getCoverUrl();
        }
        for (var a : artworks) {
            if (!"DONE".equalsIgnoreCase(a.getStatus())) continue;
            String key = "AI:" + a.getId();
            String title = cleanTitle(a.getPrompt(), "AI 定制作品");
            if (title.length() > 14) title = title.substring(0, 14);
            var agg = new TopItemAgg("", "ai", title, "AI 定制", a.getResultImageUrl());
            agg.views = 1;
            agg.score = 4;
            aggMap.put(key, agg);
        }

        List<TopItemView> topItems = aggMap.values().stream()
            .sorted((a, b) -> Integer.compare(b.score, a.score) != 0
                ? Integer.compare(b.score, a.score)
                : Integer.compare(b.views, a.views))
            .limit(3)
            .map(a -> new TopItemView(a.productId, a.kind, a.title, a.sub, a.cover == null ? "" : a.cover, a.views))
            .toList();

        // 6. 真实文本聚类：美学心情 + 风格关键词 + 探索色系/风格数
        List<String> corpus = new ArrayList<>();
        for (var h : history) {
            int vc = h.getViewCount() == null ? 1 : Math.max(1, h.getViewCount());
            String text = (h.getTitle() == null ? "" : h.getTitle()) + " " + (h.getShapeLabel() == null ? "" : h.getShapeLabel());
            for (int i = 0; i < Math.min(vc, 5); i++) corpus.add(text);
        }
        for (var f : favorites) {
            String text = (f.getTitle() == null ? "" : f.getTitle()) + " " + (f.getSubtitle() == null ? "" : f.getSubtitle());
            corpus.add(text);
            corpus.add(text); // 收藏权重 ×2
        }
        for (var a : artworks) {
            if ("DONE".equalsIgnoreCase(a.getStatus())) {
                corpus.add((a.getPrompt() == null ? "" : a.getPrompt()) + " " + (a.getShape() == null ? "" : a.getShape()));
            }
        }
        for (var post : posts) {
            corpus.add((post.getTitle() == null ? "" : post.getTitle()) + " " + (post.getTopicTag() == null ? "" : post.getTopicTag()));
        }
        String preferredShape = (profileExt != null && profileExt.getPreferredShape() != null && !profileExt.getPreferredShape().isBlank())
            ? profileExt.getPreferredShape() : "杏仁甲";
        if (!corpus.isEmpty()) {
            corpus.add(preferredShape);
        }

        Map<StyleCluster, Integer> clusterHits = new LinkedHashMap<>();
        int totalClusterHits = 0;
        for (var c : STYLE_CLUSTERS) {
            int hits = 0;
            for (String text : corpus) {
                for (String kw : c.keywords()) {
                    if (text.contains(kw)) {
                        hits++;
                        break;
                    }
                }
            }
            if (hits > 0) {
                clusterHits.put(c, hits);
                totalClusterHits += hits;
            }
        }

        String moodLabel;
        String moodDesc;
        int moodPercent;
        if (clusterHits.isEmpty()) {
            moodLabel = "待探索";
            moodDesc = "灵感初启";
            moodPercent = 0;
        } else {
            var topClusterEntry = clusterHits.entrySet().stream()
                .max(Map.Entry.comparingByValue())
                .orElseThrow();
            moodLabel = topClusterEntry.getKey().shortLabel();
            moodDesc = topClusterEntry.getKey().desc();
            moodPercent = Math.max(50, Math.min(99, (int) Math.round(topClusterEntry.getValue() * 100.0 / Math.max(1, totalClusterHits))));
        }

        // 关键词真实频次统计
        Map<String, Integer> kwFreq = new LinkedHashMap<>();
        for (String token : KEYWORD_TOKENS) {
            int cnt = 0;
            for (String text : corpus) {
                if (text.contains(token)) cnt++;
            }
            if (cnt > 0) kwFreq.put(token, cnt);
        }
        String keyword = preferredShape.replace("甲", "");
        int keywordCount = 0;
        if (!kwFreq.isEmpty()) {
            var topKw = kwFreq.entrySet().stream().max(Map.Entry.comparingByValue()).orElseThrow();
            keyword = topKw.getKey();
            keywordCount = topKw.getValue();
        }

        int styleTypeCount = clusterHits.size();
        int favCount = favorites.size();
        int historyCount = history.size();
        int orderCount = orders.size();
        int totalInteractions = historyCount + favCount + totalDoneAi + orderCount;

        int diversityScore = totalInteractions == 0
            ? 0
            : Math.min(100,
                styleTypeCount * 20
                + Math.min(20, favCount * 6)
                + Math.min(20, totalDoneAi * 6)
                + Math.min(15, historyCount * 4)
                + Math.min(15, orderCount * 6));

        int aestheticAge = totalInteractions == 0 ? 22 : Math.max(18, 25 - Math.min(7, styleTypeCount + totalDoneAi + orderCount));
        String ageDelta = triedCount > 0 ? String.format("+%.1f", Math.min(2.0, triedCount * 0.2)) : "0.0";

        // 7. 真实美学时刻（优先最新红心收藏，其次最新浏览）
        MomentView moment = null;
        if (!favorites.isEmpty()) {
            var f0 = favorites.get(0);
            String mDate = f0.getCreateTime() == null ? today.format(YMD_DOT_FMT) : f0.getCreateTime().format(YMD_DOT_FMT);
            moment = new MomentView(
                "美学时刻 · 红心收藏",
                favCount + "款心动",
                String.valueOf(f0.getTargetId()),
                cleanTitle(f0.getTitle(), "收藏穿戴甲"),
                f0.getCoverUrl() == null ? "" : f0.getCoverUrl(),
                "你已为" + favCount + "款高定穿戴甲点下红心，喜欢从此有了去处",
                mDate
            );
        } else if (!history.isEmpty()) {
            var h0 = history.get(0);
            String mDate = h0.getLastViewedAt() == null ? today.format(YMD_DOT_FMT) : h0.getLastViewedAt().format(YMD_DOT_FMT);
            int vc = h0.getViewCount() == null ? 1 : Math.max(1, h0.getViewCount());
            moment = new MomentView(
                "美学时刻 · 最近心动",
                "浏览 " + vc + " 次",
                String.valueOf(h0.getProductId()),
                cleanTitle(h0.getTitle(), "定制穿戴甲"),
                h0.getCoverUrl() == null ? "" : h0.getCoverUrl(),
                "你已探索过 " + historyCount + " 款手工穿戴甲，点亮红心即可沉淀收藏时刻",
                mDate
            );
        }

        return R.ok(new ReportSummaryView(
            p,
            periodTitle,
            periodExploreLabel,
            today.format(MD_FMT),
            today.format(YMD_DOT_FMT),
            displayName == null || displayName.isBlank() ? "LUMI 体验官" : displayName,
            profileExt == null || profileExt.getAvatarUrl() == null ? "" : profileExt.getAvatarUrl(),
            preferredShape,
            triedCount,
            "+" + triedCount,
            windowAiCount,
            totalDoneAi,
            favCount,
            historyCount,
            orderCount,
            rank,
            scores.size(),
            streakDays,
            memoryDays,
            moodPercent,
            moodLabel,
            moodDesc,
            aestheticAge,
            ageDelta,
            diversityScore,
            styleTypeCount,
            keyword,
            keywordCount,
            series,
            dateTicks,
            topItems,
            moment
        ));
    }

    @PostMapping("/share")
    public R<ShareCreatedView> createShare(
        @RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal principal,
        @Valid @RequestBody CreateShareRequest body) {
        String shareCode = generateCode(10);
        String period = body.period() == null || body.period().isBlank() ? "month" : body.period().trim();
        String snapshotJson;
        try {
            snapshotJson = objectMapper.writeValueAsString(body.snapshot());
        } catch (Exception e) {
            return R.fail("报告快照序列化失败");
        }
        var row = new ConsumerSocialMapper.ReportShareRow();
        row.setShareCode(shareCode);
        row.setTenantId(principal.tenantId());
        row.setConsumerId(principal.consumerId());
        row.setPeriod(period);
        row.setSnapshotJson(snapshotJson);
        mapper.insertReportShare(row);
        return R.ok(new ShareCreatedView(shareCode, period, "/pages/nail-report/nail-report?shareCode=" + shareCode));
    }

    @GetMapping("/share/{shareCode}")
    public R<ShareDetailView> getShare(@PathVariable String shareCode) {
        if (shareCode == null || !shareCode.matches("[a-zA-Z0-9_-]{4,32}")) {
            return R.fail("无效的分享码");
        }
        var row = mapper.findReportShare(shareCode);
        if (row == null) {
            return R.fail("美甲报告分享记录不存在或已过期");
        }
        mapper.incrementReportShareView(shareCode);
        Map<String, Object> snapshot;
        try {
            snapshot = objectMapper.readValue(row.getSnapshotJson(), new TypeReference<>() {});
        } catch (Exception e) {
            snapshot = Map.of();
        }
        int views = (row.getViewCount() == null ? 0 : row.getViewCount()) + 1;
        return R.ok(new ShareDetailView(
            row.getShareCode(),
            row.getPeriod(),
            snapshot,
            views,
            row.getCreateTime() == null ? "" : row.getCreateTime().toString()
        ));
    }

    private static int bucketIndex(LocalDateTime ts, LocalDateTime windowStart, long totalWindowSeconds,
                                   int bucketCount, String period, LocalDate today) {
        if ("week".equals(period)) {
            long days = ChronoUnit.DAYS.between(windowStart.toLocalDate(), ts.toLocalDate());
            return (int) Math.max(0, Math.min(bucketCount - 1, days));
        }
        if ("year".equals(period)) {
            long months = ChronoUnit.MONTHS.between(windowStart.toLocalDate().withDayOfMonth(1), ts.toLocalDate().withDayOfMonth(1));
            return (int) Math.max(0, Math.min(bucketCount - 1, months));
        }
        long sec = Math.max(0L, Duration.between(windowStart, ts).getSeconds());
        int idx = (int) ((sec * bucketCount) / Math.max(1L, totalWindowSeconds + 1L));
        return Math.max(0, Math.min(bucketCount - 1, idx));
    }

    private static String cleanTitle(String raw, String fallback) {
        if (raw == null) return fallback;
        String t = raw.trim();
        if (t.isEmpty() || t.matches("^\\?+$")) return fallback;
        int sep = t.indexOf(" · ");
        return sep > 0 ? t.substring(0, sep) : t;
    }

    private static String generateCode(int len) {
        StringBuilder sb = new StringBuilder(len);
        for (int i = 0; i < len; i++) {
            sb.append(CODE_CHARS.charAt(RANDOM.nextInt(CODE_CHARS.length())));
        }
        return sb.toString();
    }

    private record StyleCluster(String key, String shortLabel, String desc, List<String> keywords) {}

    private static final class TopItemAgg {
        final String productId;
        final String kind;
        final String title;
        String sub;
        String cover;
        int views;
        int score;
        boolean favored;

        TopItemAgg(String productId, String kind, String title, String sub, String cover) {
            this.productId = productId;
            this.kind = kind;
            this.title = title;
            this.sub = sub;
            this.cover = cover;
        }
    }

    public record TopItemView(String productId, String kind, String title, String sub, String cover, int views) {}
    public record MomentView(String eyebrow, String headline, String productId, String title, String cover, String desc, String date) {}
    public record ReportSummaryView(
        String period, String periodTitle, String periodExploreLabel,
        String todayMD, String todayYMD,
        String nickname, String avatarUrl, String preferredShape,
        int triedCount, String exploreDelta, int periodAiCount, int totalAiCount,
        int favCount, int historyCount, int orderCount,
        int rank, int totalConsumers,
        int streakDays, int memoryDays,
        int moodPercent, String moodLabel, String moodDesc,
        int aestheticAge, String ageDelta,
        int diversityScore, int styleTypeCount,
        String keyword, int keywordCount,
        List<Integer> series, List<String> dateTicks,
        List<TopItemView> topItems, MomentView moment
    ) {}

    public record CreateShareRequest(String period, @NotNull Map<String, Object> snapshot) {}
    public record ShareCreatedView(String shareCode, String period, String sharePath) {}
    public record ShareDetailView(String shareCode, String period, Map<String, Object> snapshot, int viewCount, String createTime) {}
}
