package org.ruoyi.nail.reception.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import org.hibernate.validator.constraints.time.DurationMin;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Data
@Validated
@ConfigurationProperties(prefix = "nail.reception")
public class ReceptionProperties {
    private boolean enabled = true;
    private boolean mockEnabled = false;
    private boolean rulesOnly = true;
    private boolean ragEnabled = true;
    private boolean modelEnabled = false;
    private boolean autoAppointmentEnabled = false;
    /** 阶段 A 引入：意图层结构化分类器开关，默认关闭。开启后，未命中关键词的消息会先调一次模型补漏。 */
    private boolean intentModelEnabled = false;
    @Min(100)
    @Max(5000)
    private int intentModelMaxOutputChars = 400;
    @Min(500)
    @Max(10000)
    private int intentModelTimeoutMs = 1500;
    /** 阶段 C 引入：Agent 工具循环开关，默认关闭。开启后，未命中关键词的消息走模型自主工具调用路径。 */
    private boolean agentLoopEnabled = false;
    /** 预算闭环确认：只有显式置 true 才允许 agentLoopEnabled=true 启动，防止误开无护栏的循环。 */
    private boolean agentLoopBudgetConfirmed = false;
    /** 阶段 C：单次 Agent 工具循环最大步数（含初始调用），默认 3。 */
    @Min(1)
    @Max(10)
    private int agentLoopMaxSteps = 3;
    /** 阶段 B 引入：上下文最大轮数（用户要求 ≥30）。默认 30，可配 10~100。 */
    @Min(10)
    @Max(100)
    private int contextMaxTurns = 30;
    /** 阶段 B 引入：上下文 token 估算上限。超过则丢弃最早轮次。默认 6000。 */
    @Min(500)
    @Max(32000)
    private int contextMaxTokens = 6000;
    /** 阶段 F 引入：主动外呼总开关，默认关闭（防止误触发）。 */
    private boolean outreachEnabled = false;
    /** 阶段 F：沉默多少天视为"待唤醒"。默认 7。 */
    @Min(1)
    @Max(90)
    private int outreachSilenceDays = 7;
    /** 阶段 F：单次扫描批次上限。默认 100。 */
    @Min(10)
    @Max(1000)
    private int outreachScanBatchSize = 100;
    /** 阶段 F：扫描间隔（毫秒），可在 yml 覆盖。默认 30 分钟。 */
    private long outreachScanIntervalMs = 1800000L;
    /** 阶段 F：首次扫描延迟（毫秒）。默认 10 分钟（避开启动高峰）。 */
    private long outreachInitialDelayMs = 600000L;
    /** 沉睡唤醒频率窗口（天）：同一客户在该窗口内至多被唤醒一次。默认 7。 */
    @Min(1)
    @Max(90)
    private int outreachFrequencyDays = 7;
    @NotNull
    private Duration appointmentDraftTtl = Duration.ofMinutes(30);
    @Min(1)
    @Max(100)
    private int autoDegradeModelFailures = 5;
    @NotNull
    private Duration autoDegradeWindow = Duration.ofMinutes(5);
    @NotNull
    private Duration tenantModeCacheTtl = Duration.ofSeconds(30);
    @NotNull
    private Duration privacyExportTtl = Duration.ofHours(24);
    @NotNull
    private Duration rawPayloadRetention = Duration.ofDays(7);
    @NotNull
    private Duration messageContentRetention = Duration.ofDays(90);
    @NotNull
    private Duration handoffContentRetention = Duration.ofDays(90);
    @NotNull
    private Duration runAuditRetention = Duration.ofDays(180);
    @NotNull
    private Duration feedbackContentRetention = Duration.ofDays(180);
    @Min(1)
    @Max(100)
    private int autoDegradeQualityFailures = 3;
    @NotNull
    private Duration autoDegradeQualityWindow = Duration.ofMinutes(30);
    @Min(1)
    @Max(10000)
    private int retentionBatchSize = 500;
    @Min(1)
    @Max(1000)
    private int recoveryBatchSize = 200;
    @Min(1)
    @Max(10)
    private int maxAttempts = 3;
    @NotNull
    private Duration processingTimeout = Duration.ofMinutes(5);
    @NotNull
    private Duration lockAcquireTimeout = Duration.ofSeconds(3);
    @NotNull
    private Duration handoffFirstResponseSla = Duration.ofMinutes(5);
    private Long handoffEscalationAssigneeId;
    @NotNull
    private Duration modelTimeout = Duration.ofSeconds(20);
    @Min(1)
    @Max(100)
    private int workerThreads = 4;
    @Min(1)
    @Max(10000)
    private int queueCapacity = 500;
    @Min(1)
    @Max(50)
    private int knowledgeWorkerThreads = 2;
    @Min(1)
    @Max(10000)
    private int knowledgeQueueCapacity = 200;
    @Min(1)
    @Max(50)
    private int modelWorkerThreads = 4;
    @Min(0)
    @Max(1000)
    private int modelQueueCapacity = 20;
    @Min(1)
    @Max(20)
    private int circuitFailureThreshold = 3;
    @NotNull
    private Duration circuitOpenDuration = Duration.ofMinutes(1);
    @Min(100)
    @Max(8000)
    private int maxModelOutputChars = 1200;
    @Min(1)
    @Max(100)
    private int maxConcurrentRunsPerTenant = 10;
    @Min(1)
    @Max(10000)
    private int maxQueuedMessagesPerTenant = 100;
    @Min(1)
    @Max(20)
    private int maxToolCalls = 3;
    /** 显式模型调用预算覆盖：0 表示由 agentLoopMaxSteps + 1 派生（初始调用 + 每轮工具回访各一次）。
     *  <p>命名独立于历史 maxModelCalls（旧语义为固定上限 1）：复用旧键会让存量环境变量静默改变语义。</p> */
    @Min(0)
    @Max(20)
    private int modelCallBudget = 0;
    /** Agent 工具循环中允许的连续工具失败次数：超过即终止循环（防止错误回喂后被模型反复重试）。 */
    @Min(1)
    @Max(10)
    private int agentLoopMaxConsecutiveToolErrors = 3;
    /** 工具单次调用超时（全局默认）。超时视为工具失败：路由路径转人工，循环路径计入连续错误计数。 */
    @NotNull
    private Duration toolTimeout = Duration.ofSeconds(5);
    /** 敏感词表（命中即转人工）：可运维调整，默认覆盖投诉/退款/售后与社政类高频词。 */
    @NotNull
    private List<String> sensitiveKeywords = defaultSensitiveKeywords();
    /** 按工具名（= ReceptionCapability 名）的显式超时：每个已注册工具都必须有一项，
     *  否则 {@code ReceptionModuleConfiguration} 启动期直接失败——不允许依赖隐式默认值。
     *  检索/价目查询等只读工具给更紧的默认，防止慢 Redis/DB 拖垮 agent 循环。 */
    @NotNull
    private Map<String, Duration> toolTimeouts = defaultToolTimeouts();
    /** 单次 run 的绝对 deadline：从 {@code ReceptionRunContext} 创建开始计时，
     *  模型等待与工具调用都不得超过该时刻（不足时按剩余预算收紧），耗尽即走既有降级/转人工路径。
     *  正数下限用 {@link DurationMin}（jakarta {@code @Min} 不支持 Duration 类型）。 */
    @NotNull
    @DurationMin(millis = 1)
    private Duration runDeadline = Duration.ofSeconds(30);
    /** 限流器租户状态空闲淘汰 TTL：无排队且无活跃任务的租户状态超时后从内存移除。 */
    @NotNull
    private Duration limiterStateIdleTtl = Duration.ofMinutes(30);
    /** 熔断器租户状态空闲淘汰 TTL：健康（未熔断、无失败计数）且超时未访问的状态从内存移除。 */
    @NotNull
    private Duration circuitStateIdleTtl = Duration.ofMinutes(30);
    /** 租户并发超限时单条消息的最大延迟重投次数；超过后显式丢弃（兜底恢复任务仍可重放）。 */
    @Min(1)
    @Max(50)
    private int limiterRetryMaxAttempts = 10;
    @Min(1)
    @Max(10)
    private int ragTopK = 5;
    private double ragMinScore = 0.65D;
    /** RAG 证据缓存开关：相同问题命中缓存时跳过向量检索与知识库查询。 */
    private boolean ragCacheEnabled = true;
    /** RAG 证据缓存 TTL：知识变更会主动失效，TTL 仅作兜底（容忍 5 分钟级过期漂移）。 */
    @NotNull
    private Duration ragCacheTtl = Duration.ofMinutes(5);
    /** 语义缓存开关：精确键未命中时按问题向量做语义近似命中（本地 embedding 模型下开销极小）。 */
    private boolean ragCacheSemanticEnabled = true;
    /** 语义缓存命中门槛（余弦相似度）：低于此值按未命中处理。 */
    private double ragCacheMinScore = 0.92D;
    /** 语义缓存每租户最大条数：载荷含问题向量，需有界（超限按最旧淘汰）。 */
    @Min(10)
    @Max(2000)
    private int ragCacheMaxEntries = 200;
    /** 回归评测总开关（默认关闭，需显式开启才会执行定时重放，避免烧 token）。 */
    private boolean evalEnabled = false;
    @Min(1)
    @Max(200)
    private int evalBatchSize = 50;
    /** 回归评测中"实际回复 vs 期望回复"的相似度达标线（字符 bigram Dice 系数）。 */
    private double evalReplySimilarityThreshold = 0.60D;
    private String storeAddress = "";
    private String businessHours = "";
    private String modelName = "";
    private String embeddingModel = "";
    @Valid
    private Redis redis = new Redis();
    @Valid
    private Map<String, MockRoute> mockRoutes = new HashMap<>();
    /** 企业微信（微信客服）渠道总开关；灰度期默认关闭，仅显式配置后启用。 */
    private boolean wecomEnabled = false;
    /** 微信客服主动发消息的会话窗口：客户最后一次来信后该时长内可外呼，超时企微会拒绝 send_msg。 */
    @NotNull
    private Duration wecomSessionWindow = Duration.ofHours(48);
    @Valid
    private Map<String, WecomRoute> wecomRoutes = new HashMap<>();
    /** 微信公众号（服务号客服消息）渠道总开关；默认关闭，配置后启用。 */
    private boolean wechatMpEnabled = false;
    /** 微信公众号网页/引导关注链接（可选，用于前端展示公众号二维码或跳转）。 */
    private String wechatMpFollowUrl = "";
    /** 微信公众号名称（可选，用于前端展示）。 */
    private String wechatMpAccountName = "LUMI NAIL 湖湘非遗穿戴甲";
    /** 微信客服（企业微信 KF）H5/小程序拉起链接（extInfo.url），配置后小程序可一键拉起原生微信客服。 */
    private String wecomCustomerServiceUrl = "";
    /** 微信客服（企业微信 KF）企业 ID（corpId），配合 wecomCustomerServiceUrl 使用。 */
    private String wecomCorpId = "";
    @Valid
    private Map<String, WechatMpRoute> wechatMpRoutes = new HashMap<>();

    @Data
    public static class WechatMpRoute {
        private String tenantId = "";
        /** 公众号 AppID（必填）。 */
        private String appId = "";
        /** 公众号 AppSecret（用于调用客服消息接口发送异步回复）。 */
        private String appSecret = "";
        /** 公众号后台服务器配置的令牌 Token（必填）。 */
        private String token = "";
        /** 消息加解密密钥 EncodingAesKey（安全模式下必填，明文模式下可为空）。 */
        private String encodingAesKey = "";
    }

    @Data
    public static class MockRoute {
        private String tenantId = "";
        private String signature = "";
        private boolean sendFailure;
        @Min(0)
        @Max(30000)
        private long sendDelayMs;
    }

    @Data
    public static class WecomRoute {
        private String tenantId = "";
        private String corpId = "";
        /** 回调验签 Token（企微后台「接收消息」配置）。 */
        private String token = "";
        /** 回调消息加解密 EncodingAesKey（43 位字符）。 */
        private String encodingAesKey = "";
        /** 微信客服应用 Secret，用于 gettoken。 */
        private String kfSecret = "";
        /** 可选：微信客服账号 open_kfid；为空时使用应用默认账号。 */
        private String openKfId = "";
    }

    @Data
    public static class Redis {
        private boolean enabled;
        private String url = "redis://localhost:6379";
        private String indexName = "nail_kb_idx";
        private String prefix = "nail:embedding:";
        @Min(1)
        @Max(8192)
        private int dimension = 1024;
    }

    /**
     * 工具超时解析：按工具名的显式配置优先，未命中回落全局默认。
     */
    public Duration resolveToolTimeout(String toolName) {
        Duration explicit = toolTimeouts.get(toolName);
        return explicit == null ? toolTimeout : explicit;
    }

    private static Map<String, Duration> defaultToolTimeouts() {
        Map<String, Duration> defaults = new HashMap<>();
        defaults.put("QUERY_KNOWLEDGE", Duration.ofSeconds(3));
        defaults.put("QUERY_PRICE", Duration.ofSeconds(2));
        defaults.put("QUERY_SCHEDULE", Duration.ofSeconds(2));
        defaults.put("QUERY_STORE_INFO", Duration.ofSeconds(2));
        defaults.put("QUERY_ORDER", Duration.ofSeconds(3));
        defaults.put("QUERY_HAND_PROFILE", Duration.ofSeconds(2));
        // 预约创建要抢时段锁并写预约/候补，给比只读查询更宽的预算
        defaults.put("CREATE_APPOINTMENT", Duration.ofSeconds(5));
        return defaults;
    }

    private static List<String> defaultSensitiveKeywords() {
        return List.of("投诉", "退款", "退钱", "欺诈", "过敏", "受伤", "流血", "报警",
            "破损", "瑕疵", "掉钻", "开胶", "翘边", "快递丢了",
            "敷衍", "差评", "曝光", "举报", "12315", "消协", "工商");
    }
}
