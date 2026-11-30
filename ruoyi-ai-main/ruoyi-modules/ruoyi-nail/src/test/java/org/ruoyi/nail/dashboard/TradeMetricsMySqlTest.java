package org.ruoyi.nail.dashboard;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.SqlSession;
import org.apache.ibatis.session.SqlSessionFactoryBuilder;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.ruoyi.nail.dashboard.config.DashboardProperties;
import org.ruoyi.nail.dashboard.dto.DashboardQuery;
import org.ruoyi.nail.dashboard.dto.DashboardTradeMetricsVo;
import org.ruoyi.nail.dashboard.mapper.NailDashboardMapper;
import org.ruoyi.nail.dashboard.service.DashboardService;
import org.ruoyi.nail.shared.NailConstants;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.ruoyi.nail.shared.security.TenantFeatureGuard;
import org.ruoyi.nail.testsupport.IsolatedMySqlDatabase;
import org.springframework.core.io.FileSystemResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 交易域看板指标跑在真实迁移上（V047–V058），断言的是"分子/分母/均值"这些原始计数，
 * 而不是比率本身——比率算错很容易被漂亮的数字掩盖，计数对不上才是真问题。
 *
 * <p>区间口径按数据库时间比较（左闭右开），因此"D0 全天"之外的记录必须被排除，
 * 这正是本测试用 2026-09-01 / 2026-09-03 两组数据验证的点。
 */
@Tag("dev")
@EnabledIfSystemProperty(named = "nail.test.mysql", matches = "true")
class TradeMetricsMySqlTest {

    private static final String TENANT = "tenant-a";
    private static final LocalDate DAY = LocalDate.of(2026, 9, 1);
    private static final LocalDateTime IN_RANGE = DAY.atTime(10, 0);
    private static final LocalDateTime OUT_OF_RANGE = DAY.plusDays(2).atTime(10, 0);

    private static IsolatedMySqlDatabase database;
    private static JdbcTemplate jdbc;
    private static SqlSession session;
    private static NailDashboardMapper mapper;

    @BeforeAll
    static void start() {
        database = IsolatedMySqlDatabase.start();
        try {
            jdbc = new JdbcTemplate(database.dataSource());
            var migrations = List.of("V001__nail_p0_schema.sql", "V002__creation_single_monolith.sql",
                "V008__creation_result_review_adoption.sql", "V031__consumer_identity_and_consent.sql",
                "V032__culture_licensing.sql", "V045__culture_content.sql", "V046__hand_profile_versioning.sql",
                "V047__consumer_design_sessions.sql", "V048__design_versions_and_reviews.sql",
                "V049__design_generation_attempts.sql", "V050__creation_result_audit_department.sql",
                "V051__design_ai_budget_and_handoff.sql", "V052__trade_order_snapshots.sql",
                "V053__payment_wechat_mock.sql", "V054__artisan_assignment.sql", "V056__fulfillment_logistics.sql",
                "V057__after_sale.sql", "V058__notification_outbox.sql", "V062__refund_saga.sql",
                "V065__configurable_notification_aftersale_and_promise.sql");
            var populator = new ResourceDatabasePopulator();
            migrations.forEach(path -> populator.addScript(new FileSystemResource("../../docs/script/sql/nail/" + path)));
            populator.execute(database.dataSource());
            jdbc.execute("CREATE TABLE sys_tenant (tenant_id VARCHAR(20) PRIMARY KEY, status CHAR(1), del_flag CHAR(1), expire_time DATETIME NULL)");
            jdbc.update("INSERT INTO sys_tenant VALUES ('tenant-a','0','0',NULL), ('tenant-b','0','0',NULL)");

            var configuration = new MybatisConfiguration();
            configuration.setMapUnderscoreToCamelCase(true);
            configuration.addMapper(NailDashboardMapper.class);
            configuration.setEnvironment(new Environment("trade-metrics-test", new JdbcTransactionFactory(),
                database.dataSource()));
            session = new SqlSessionFactoryBuilder().build(configuration).openSession(true);
            mapper = session.getMapper(NailDashboardMapper.class);
            // 只读用例：事实数据一次性播好，两个用例看到的都是同一份可回溯的样本。
            seed(TENANT);
        } catch (RuntimeException failure) {
            database.close();
            throw failure;
        }
    }

    @AfterAll
    static void stop() {
        if (session != null) session.close();
        if (database != null) database.close();
    }

    /** 每个测试用自己的租户名，避免相邻用例互相污染（本类只读，无需清理数据）。 */
    private static DashboardService service(String tenantId) {
        TenantFeatureGuard guard = mock(TenantFeatureGuard.class);
        when(guard.requireFeature(eq(NailConstants.FEATURE_DASHBOARD))).thenReturn(tenantId);
        return new DashboardService(mapper, guard, new DashboardProperties());
    }

    private static DashboardQuery range(LocalDate start, LocalDate end) {
        DashboardQuery query = new DashboardQuery();
        query.setStartDate(start);
        query.setEndDate(end);
        return query;
    }

    private static void seed(String tenantId) {
        seedDesignChain(tenantId);
        seedTradeChain(tenantId);
    }

    /** 设计链：手部版本 → 创作任务/结果 → 会话 → 生成尝试 → 模型调用。 */
    private static void seedDesignChain(String tenantId) {
        jdbc.update("INSERT INTO nail_consumer (id, display_name) VALUES (10, 'owner')");
        jdbc.update("INSERT INTO nail_hand_profile (id, tenant_id, consumer_id, status) VALUES (20, ?, 10, 'CONFIRMED')",
            tenantId);
        jdbc.update("INSERT INTO nail_hand_measurement (id, tenant_id, profile_id, source, recorded_by) VALUES (30, ?, 20, 'KIT', 10)",
            tenantId);
        jdbc.update("INSERT INTO nail_hand_calibration VALUES (40, ?, 20, 30, 'PASS', 'ok', 100)", tenantId);
        jdbc.update("""
            INSERT INTO nail_hand_profile_version (id, tenant_id, profile_id, version_number, measurement_id,
            calibration_id, snapshot_json, snapshot_hash, confirmed_time)
            VALUES (50, ?, 20, 1, 30, 40, '{}', 'hash-hand', CURRENT_TIMESTAMP(3))
            """, tenantId);
        // 生成本用例的会话与任务：id 按租户区分，便于同库内跑多租户断言。
        long base = ids(tenantId);
        jdbc.update("""
            INSERT INTO nail_creation_task (id, tenant_id, request_id, request_hash, task_type, status,
            provider_code, prompt_raw, prompt_compiled, prompt_template_version, aspect_ratio, resolution,
            output_count, creative_mode, operator_id)
            VALUES (?, ?, ?, ?, 'TEXT_TO_IMAGE', 'SUCCEEDED', 'mock', 'p', 'p', 'v1', '1:1', '2K', 2,
            'DESIGN_BOARD', 10)
            """, base, tenantId, "req-" + base, "a".repeat(64));
        // uk_creation_result_sort(tenant_id, task_id, sort) 要求同任务内 sort 唯一。
        jdbc.update("""
            INSERT INTO nail_creation_result (id, tenant_id, task_id, object_key, sha256, mime_type, sort)
            VALUES (?, ?, ?, 'private/design/a.png', ?, 'image/png', 0)
            """, base + 1, tenantId, base, "b".repeat(64));
        jdbc.update("""
            INSERT INTO nail_creation_result (id, tenant_id, task_id, object_key, sha256, mime_type, sort)
            VALUES (?, ?, ?, 'private/design/b.png', ?, 'image/png', 1)
            """, base + 2, tenantId, base, "c".repeat(64));
        jdbc.update("""
            INSERT INTO nail_consumer_design_session (id, tenant_id, consumer_id, hand_profile_version_id,
            prompt_text, input_snapshot, input_hash, status, task_id)
            VALUES (?, ?, 10, 50, '湘绣花卉', '{}', ?, 'RUNNING', ?)
            """, base + 10, tenantId, "d".repeat(64), base);
        jdbc.update("""
            INSERT INTO nail_design_attempt (task_id, tenant_id, session_id, attempt_number, site_key,
            hand_profile_version_id, input_snapshot, input_hash, reason)
            VALUES (?, ?, ?, 1, 'h5', 50, '{}', ?, 'Initial submission')
            """, base, tenantId, base + 10, "d".repeat(64));
        // 两次区间内调用（1 成功 1 失败）+ 一次区间外调用；耗时均值应只统计区间内的两次。
        // uk_design_ai_call 以 (task, output_index, recovery_number, provider, model) 唯一，故各自使用不同 output_index。
        aiCall(tenantId, base + 100, base, base + 10, 0, "SUCCEEDED", 2000, 10, IN_RANGE);
        aiCall(tenantId, base + 101, base, base + 10, 1, "FAILED", 8000, 20, IN_RANGE.plusHours(1));
        aiCall(tenantId, base + 102, base, base + 10, 2, "SUCCEEDED", 3000, 5, OUT_OF_RANGE);
        // 设计版本：一个已确认、一个待审（区间内），再加一个区间外版本。
        designVersion(tenantId, base + 1, base, base + 10, true, IN_RANGE.plusHours(2));
        designVersion(tenantId, base + 2, base, base + 10, false, IN_RANGE.plusHours(3));
        long outsideId = base + 3;
        jdbc.update("""
            INSERT INTO nail_creation_result (id, tenant_id, task_id, object_key, sha256, mime_type, sort)
            VALUES (?, ?, ?, 'private/design/c.png', ?, 'image/png', 2)
            """, outsideId, tenantId, base, "e".repeat(64));
        designVersion(tenantId, outsideId, base, base + 10, true, OUT_OF_RANGE);
    }

    private static void aiCall(String tenantId, long id, long taskId, long sessionId, int outputIndex, String state,
        long durationMs, int costCent, LocalDateTime startTime) {
        jdbc.update("""
            INSERT INTO nail_design_ai_call (id, tenant_id, session_id, task_id, output_index, recovery_number,
            provider_code, model_code, budget_day, estimated_cost_cent, daily_limit_cent, state, duration_ms,
            start_time, finish_time)
            VALUES (?, ?, ?, ?, ?, 0, 'mock', 'mock-nail-v1', ?, ?, 1000, ?, ?, ?, ?)
            """, id, tenantId, sessionId, taskId, outputIndex, startTime.toLocalDate(), costCent, state, durationMs,
            startTime, startTime.plusSeconds(durationMs / 1000));
    }

    private static void designVersion(String tenantId, long id, long taskId, long sessionId, boolean confirmed,
        LocalDateTime createTime) {
        jdbc.update("""
            INSERT INTO nail_design_version (id, tenant_id, session_id, task_id, culture_review, craft_review,
            confirmed_time, result_snapshot, snapshot_hash, lock_version, create_time)
            VALUES (?, ?, ?, ?, ?, ?, ?, '{}', ?, 0, ?)
            """, id, tenantId, sessionId, taskId, confirmed ? "APPROVE" : "PENDING",
            confirmed ? "APPROVE" : "PENDING", confirmed ? createTime : null, "f".repeat(64), createTime);
    }

    /** 交易链：订单 → 支付/流水 → 派单 → 制作/质检 → 发货 → 退款 → 售后。 */
    private static void seedTradeChain(String tenantId) {
        long base = ids(tenantId);
        // 4 个区间内订单（2 个已收款）+ 1 个区间外订单。
        order(tenantId, base + 200, "PAID", IN_RANGE);
        order(tenantId, base + 201, "UNPAID", IN_RANGE);
        order(tenantId, base + 202, "REFUNDED", IN_RANGE);
        order(tenantId, base + 203, "PAYING", IN_RANGE);
        order(tenantId, base + 204, "PAID", OUT_OF_RANGE);
        // 往期收款 + 本期才结算的退款：现金口径比率会被它推高到 100% 以上，同口径比率不会。
        order(tenantId, base + 205, "REFUNDED", DAY.minusDays(10).atTime(9, 0));
        transaction(tenantId, base + 300, base + 200, 10000, IN_RANGE.minusHours(1));
        transaction(tenantId, base + 301, base + 202, 20000, IN_RANGE.minusMinutes(30));
        transaction(tenantId, base + 302, base + 205, 100000, DAY.minusDays(10).atTime(9, 0));
        // 退款：一笔区间内已结算、一笔受理中、一笔区间外已结算、一笔往期订单在本期结算。
        refund(tenantId, base + 400, base + 200, base + 300, 2000, "SUCCESS", IN_RANGE.plusHours(2));
        refund(tenantId, base + 401, base + 200, base + 300, 500, "APPLYING", null);
        refund(tenantId, base + 402, base + 202, base + 301, 999, "SUCCESS", OUT_OF_RANGE);
        refund(tenantId, base + 403, base + 205, base + 302, 40000, "SUCCESS", IN_RANGE.plusHours(3));
        // 派单：两次 30s/60s 的接单 + 一次未响应。
        jdbc.update("""
            INSERT INTO nail_artisan (id, tenant_id, user_id, display_name, status, create_request_id)
            VALUES (?, ?, ?, '技师', 'ACTIVE', ?)
            """, base + 500, tenantId, 7001L, "ar-" + base);
        assignment(tenantId, base + 501, base + 200, base + 500, "ACCEPTED", IN_RANGE, IN_RANGE.plusSeconds(30));
        assignment(tenantId, base + 502, base + 201, base + 500, "ACCEPTED", IN_RANGE, IN_RANGE.plusMinutes(1));
        assignment(tenantId, base + 503, base + 203, base + 500, "OFFERED", IN_RANGE, null);
        // 质检：任务 1 首轮通过（含一条重放行），任务 2 首轮不合格后返工，任务 3 全在区间外。
        productionTask(tenantId, base + 600, base + 200, base + 501, base + 500, 1);
        productionTask(tenantId, base + 601, base + 202, base + 501, base + 500, 1);
        productionTask(tenantId, base + 602, base + 203, base + 503, base + 500, 1);
        inspection(tenantId, base + 700, base + 200, base + 600, 1, "PASS", IN_RANGE.plusHours(4));
        inspection(tenantId, base + 701, base + 200, base + 600, 1, "PASS", IN_RANGE.plusHours(4));
        inspection(tenantId, base + 702, base + 202, base + 601, 1, "FAIL", IN_RANGE.plusHours(5));
        inspection(tenantId, base + 703, base + 202, base + 601, 2, "PASS", IN_RANGE.plusHours(6));
        inspection(tenantId, base + 704, base + 203, base + 602, 1, "PASS", OUT_OF_RANGE);
        // 发货：两单先付后发（12h / 6h），再加一单"未付款就发货"的异常样本（必须被排除）。
        shipment(tenantId, base + 800, base + 200, IN_RANGE.plusHours(12));
        shipment(tenantId, base + 801, base + 202, IN_RANGE.plusHours(6));
        shipment(tenantId, base + 802, base + 203, IN_RANGE.plusHours(3));
        // 承诺发货时间：订单 200 准时（12h < 24h）、订单 202 超时（6h > 1h）、订单 203 无承诺（不计入分母）。
        promise(tenantId, base + 200, IN_RANGE.plusHours(24));
        promise(tenantId, base + 202, IN_RANGE.plusHours(1));
        // 售后：同一订单两次申请（去重后算一单）+ 一笔区间外。
        afterSale(tenantId, base + 900, base + 200, IN_RANGE.plusHours(5));
        afterSale(tenantId, base + 901, base + 200, IN_RANGE.plusHours(6));
        afterSale(tenantId, base + 902, base + 202, OUT_OF_RANGE);
    }

    private static void order(String tenantId, long id, String paymentStatus, LocalDateTime createTime) {
        jdbc.update("""
            INSERT INTO nail_order (id, tenant_id, consumer_id, order_no, short_no, payment_status, item_amount,
            total_amount, price_snapshot, create_request_id, create_time)
            VALUES (?, ?, 10, ?, ?, ?, 10000, 10000, '{}', ?, ?)
            """, id, tenantId, "NO" + id, Long.toString(id, 36).toUpperCase(), paymentStatus, "create-" + id, createTime);
    }

    private static void transaction(String tenantId, long id, long orderId, long amountCent, LocalDateTime paidTime) {
        long paymentOrderId = id + 10_000;
        jdbc.update("""
            INSERT INTO nail_payment_order (id, tenant_id, order_id, consumer_id, amount, provider, status,
            pay_request_id, expire_time, paid_time)
            VALUES (?, ?, ?, 10, ?, 'MOCK', 'PAID', ?, ?, ?)
            """, paymentOrderId, tenantId, orderId, amountCent, "pay-" + id, paidTime.plusHours(2), paidTime);
        jdbc.update("""
            INSERT INTO nail_payment_transaction (id, tenant_id, payment_order_id, order_id, provider,
            provider_txn_id, amount, refunded_amount, status, notify_id, paid_time)
            VALUES (?, ?, ?, ?, 'MOCK', ?, ?, 0, 'SUCCESS', ?, ?)
            """, id, tenantId, paymentOrderId, orderId, "TXN" + id, amountCent, "NTF" + id, paidTime);
    }

    private static void refund(String tenantId, long id, long orderId, long transactionId, long amountCent,
        String status, LocalDateTime settledTime) {
        jdbc.update("""
            INSERT INTO nail_refund_order (id, tenant_id, order_id, transaction_id, refund_no, amount, status,
            reason, refund_request_id, applied_time, settled_time)
            VALUES (?, ?, ?, ?, ?, ?, ?, '测试退款', ?, ?, ?)
            """, id, tenantId, orderId, transactionId, ("RF" + id + "0".repeat(32)).substring(0, 32), amountCent,
            status, "refund-" + id, IN_RANGE, settledTime);
    }

    private static void assignment(String tenantId, long id, long orderId, long artisanId, String status,
        LocalDateTime offeredTime, LocalDateTime respondTime) {
        jdbc.update("""
            INSERT INTO nail_order_assignment (id, tenant_id, order_id, artisan_id, attempt, status,
            offer_request_id, offered_time, deadline_time, respond_time)
            VALUES (?, ?, ?, ?, 1, ?, ?, ?, ?, ?)
            """, id, tenantId, orderId, artisanId, status, "offer-" + id, offeredTime, offeredTime.plusHours(1),
            respondTime);
    }

    private static void productionTask(String tenantId, long id, long orderId, long assignmentId, long artisanId,
        int round) {
        jdbc.update("""
            INSERT INTO nail_production_task (id, tenant_id, order_id, assignment_id, artisan_id, round, status,
            started_time)
            VALUES (?, ?, ?, ?, ?, ?, 'PRODUCING', ?)
            """, id, tenantId, orderId, assignmentId, artisanId, round, IN_RANGE.plusHours(3));
    }

    private static void inspection(String tenantId, long id, long orderId, long taskId, int round, String result,
        LocalDateTime createTime) {
        jdbc.update("""
            INSERT INTO nail_quality_inspection (id, tenant_id, order_id, task_id, round, template_version, result,
            inspector_id, request_id, create_time)
            VALUES (?, ?, ?, ?, ?, 'V1', ?, 7001, ?, ?)
            """, id, tenantId, orderId, taskId, round, result, "qc-" + id, createTime);
    }

    private static void shipment(String tenantId, long id, long orderId, LocalDateTime shippedTime) {
        jdbc.update("""
            INSERT INTO nail_shipment (id, tenant_id, order_id, carrier_code, tracking_no, status, ship_request_id,
            shipped_time, operator_id)
            VALUES (?, ?, ?, 'SF', ?, 'SHIPPED', ?, ?, 7001)
            """, id, tenantId, orderId, "TRK" + id, "ship-" + id, shippedTime);
    }

    /** 承诺发货时间由支付成功时的 SLA 快照写入，这里直接落库模拟该快照。 */
    private static void promise(String tenantId, long orderId, LocalDateTime promisedShipTime) {
        jdbc.update("""
            UPDATE nail_order SET promised_ship_time = ?, promised_ship_source = 'SLA'
            WHERE tenant_id = ? AND id = ?
            """, promisedShipTime, tenantId, orderId);
    }

    private static void afterSale(String tenantId, long id, long orderId, LocalDateTime createTime) {
        jdbc.update("""
            INSERT INTO nail_after_sale (id, tenant_id, order_id, consumer_id, type, status, reason, expected_amount,
            rules_version, apply_request_id, create_time)
            VALUES (?, ?, ?, 10, 'PART_REFUND', 'APPLIED', '颜色不符', 1000, 'V1', ?, ?)
            """, id, tenantId, orderId, "as-" + id, createTime);
    }

    /** 每个租户一组互不冲突的 id 段，使同一库内可同时断言租户隔离。 */
    private static long ids(String tenantId) {
        return TENANT.equals(tenantId) ? 1_000_000L : 9_000_000L;
    }

    @Test
    void metricsCountOnlyInRangeFactsAndExposeTheirCounts() {
        DashboardTradeMetricsVo metrics = service(TENANT).tradeMetrics(range(DAY, DAY));

        assertEquals(DAY, metrics.startDate());
        assertEquals(DAY, metrics.endDate());
        assertEquals(2, metrics.designGeneration().invocationCount());
        assertEquals(1, metrics.designGeneration().succeededCount());
        assertEquals(new BigDecimal("0.5000"), metrics.designGeneration().successRate());
        // 区间内两次调用：(2000 + 8000) / 2，区间外的 3000ms 不参与。
        assertEquals(0, new BigDecimal("5000").compareTo(metrics.designGeneration().averageDurationMs()));
        assertEquals(30, metrics.designGeneration().estimatedCostCent());

        assertEquals(1, metrics.designConfirmation().numerator());
        assertEquals(2, metrics.designConfirmation().denominator());
        assertEquals(new BigDecimal("0.5000"), metrics.designConfirmation().rate());

        assertEquals(2, metrics.paymentConversion().numerator());
        assertEquals(4, metrics.paymentConversion().denominator());

        assertEquals(2, metrics.assignmentAcceptance().sampleCount());
        assertEquals(0, new BigDecimal("45").compareTo(metrics.assignmentAcceptance().averageSeconds()));

        // 订单 200：09:00 支付 → 22:00 发货 = 46800s；订单 202：09:30 → 16:00 = 23400s；
        // 未付款就发货的订单 203 不进入样本。
        assertEquals(2, metrics.productionCycle().sampleCount());
        assertEquals(0, new BigDecimal("35100").compareTo(metrics.productionCycle().averageSeconds()));

        // 任务 1 首轮通过（重放行按任务去重），任务 2 首轮不合格，任务 3 在区间外。
        assertEquals(1, metrics.qualityFirstPass().numerator());
        assertEquals(2, metrics.qualityFirstPass().denominator());

        // 实收 30000 分（订单 200/202）。现金口径：本期结算退款 2000 + 往期的 40000 = 42000，已超过本期实收，
        // 所以比率必须用同口径分子（归属本期收款的已退金额 = 2000 + 999）。
        assertEquals(30000, metrics.refunds().paidAmountCent());
        assertEquals(42000, metrics.refunds().settledRefundAmountCent());
        assertEquals(2999, metrics.refunds().attributedRefundAmountCent());
        assertEquals(new BigDecimal("0.1000"), metrics.refunds().refundRate());

        assertEquals(1, metrics.afterSale().numerator());
        assertEquals(2, metrics.afterSale().denominator());

        // 准时发货率：三单已发货，只有 200/202 有承诺时间 → 分母 2；200 准时、202 超时 → 分子 1；
        // 203 无承诺时间，单独计入 uncovered，绝不混进分母。
        assertEquals(2, metrics.onTimeShipment().coveredOrderCount());
        assertEquals(1, metrics.onTimeShipment().onTimeOrderCount());
        assertEquals(1, metrics.onTimeShipment().uncoveredOrderCount());
        assertEquals(new BigDecimal("0.5000"), metrics.onTimeShipment().onTimeRate());
    }

    @Test
    void otherTenantsSeeNothingAndRangesStayBounded() {
        DashboardService other = service("tenant-b");
        DashboardTradeMetricsVo empty = other.tradeMetrics(range(DAY, DAY));

        assertEquals(0, empty.designGeneration().invocationCount());
        assertEquals(0, empty.designConfirmation().denominator());
        assertEquals(0, empty.paymentConversion().denominator());
        assertEquals(0, empty.assignmentAcceptance().sampleCount());
        assertEquals(0, empty.productionCycle().sampleCount());
        assertEquals(0, empty.qualityFirstPass().denominator());
        assertEquals(0, empty.refunds().paidAmountCent());
        assertEquals(0, empty.afterSale().denominator());
        assertEquals(0, empty.onTimeShipment().coveredOrderCount());
        assertEquals(0, empty.onTimeShipment().uncoveredOrderCount());
        assertEquals(0, new BigDecimal("0.0000").compareTo(empty.onTimeShipment().onTimeRate()));

        // 区间是真实边界：没有事实的一天全为 0，而区间外那天的事实仍然存在（只是不落在统计区间内）。
        DashboardTradeMetricsVo emptyDay = service(TENANT).tradeMetrics(range(DAY.plusDays(1), DAY.plusDays(1)));
        assertEquals(0, emptyDay.paymentConversion().denominator());
        assertEquals(0, emptyDay.designConfirmation().denominator());
        assertEquals(0, emptyDay.designGeneration().invocationCount());
        assertEquals(0, emptyDay.refunds().paidAmountCent());

        DashboardTradeMetricsVo outsideDay = service(TENANT).tradeMetrics(range(OUT_OF_RANGE.toLocalDate(),
            OUT_OF_RANGE.toLocalDate()));
        assertEquals(1, outsideDay.designGeneration().invocationCount());
        assertEquals(1, outsideDay.designGeneration().succeededCount());
        assertEquals(1, outsideDay.designConfirmation().denominator());
        assertEquals(1, outsideDay.paymentConversion().denominator());
        // 区间外结算的那笔退款只算现金口径（它的收款发生在 DAY，归属口径不进这一天）。
        assertEquals(999, outsideDay.refunds().settledRefundAmountCent());
        assertEquals(0, outsideDay.refunds().attributedRefundAmountCent());
        // 分母为 0 时比率回落为 0（scale 与 0.0000 不同，用 compareTo 比较数值）。
        assertEquals(0, new BigDecimal("0.0000").compareTo(outsideDay.refunds().refundRate()));

        // 收款那一天的两个口径方向相反：现金口径为 0（当天没有结算退款），归属口径为 40%（当天收的钱后来退了 4 万）。
        DashboardTradeMetricsVo priorDay = service(TENANT).tradeMetrics(range(DAY.minusDays(10), DAY.minusDays(10)));
        assertEquals(100000, priorDay.refunds().paidAmountCent());
        assertEquals(0, priorDay.refunds().settledRefundAmountCent());
        assertEquals(40000, priorDay.refunds().attributedRefundAmountCent());
        assertEquals(new BigDecimal("0.4000"), priorDay.refunds().refundRate());

        NailBusinessException invalid = assertThrows(NailBusinessException.class,
            () -> service(TENANT).tradeMetrics(range(DAY, DAY.plusDays(90))));
        assertEquals(NailErrorCode.DASHBOARD_RANGE_INVALID, invalid.getErrorCode());
    }
}