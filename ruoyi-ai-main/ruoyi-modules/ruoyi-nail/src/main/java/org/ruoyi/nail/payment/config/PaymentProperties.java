package org.ruoyi.nail.payment.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

@Data
@ConfigurationProperties(prefix = "nail.payment")
public class PaymentProperties {

    /** Channel used for NEW prepay traffic (MOCK / WECHAT); existing payment orders keep theirs. */
    private String activeProvider = "MOCK";

    /**
     * 本地联调开关：允许消费者在 H5 里直接触发一次 MOCK 成功回调，走完"下单→支付成功"。
     * 还必须同时满足 activeProvider=MOCK 才生效；生产配置必须保持 false。
     */
    private boolean mockCheckoutEnabled;

    /** Shared secret of the mock provider signature scheme; the WECHAT provider will use platform certs instead. */
    private String mockSecret = "dev-mock-secret-2026";

    /**
     * 生产逃生开关：prod profile 下 activeProvider=MOCK 默认拒绝启动，仅本地用 prod profile 联调时
     * 才允许显式置 true；生产部署必须保持 false。
     */
    private boolean allowMockInProd;

    /** Master switch for the payment reconciliation job (sweep + daily bill compare). */
    private boolean reconcileEnabled = true;

    /** How many unsettled payment orders the sweep queries per run. */
    private int querySweepBatchSize = 20;

    /** Master switch for the refund recovery scheduler (stuck APPLYING refunds). */
    private boolean refundRecoveryEnabled = true;

    /** How many APPLYING refunds the recovery sweep processes per run. */
    private int refundRecoveryBatchSize = 20;

    /** Terminal budget: a refund failing this many recovery attempts is failed for human intake. */
    private int refundMaxAttempts = 5;

    /** Base of the exponential recovery backoff, in seconds (60 → 60s/2m/4m/... capped at 1h). */
    private long refundBackoffBaseSeconds = 60;
}
