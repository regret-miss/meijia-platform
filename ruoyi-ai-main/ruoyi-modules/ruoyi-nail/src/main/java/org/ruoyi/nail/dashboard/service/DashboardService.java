package org.ruoyi.nail.dashboard.service;

import lombok.RequiredArgsConstructor;
import org.ruoyi.nail.dashboard.config.DashboardProperties;
import org.ruoyi.nail.dashboard.dto.DashboardAppointmentVo;
import org.ruoyi.nail.dashboard.dto.DashboardOverviewVo;
import org.ruoyi.nail.dashboard.dto.DashboardQuery;
import org.ruoyi.nail.dashboard.dto.DashboardRateVo;
import org.ruoyi.nail.dashboard.dto.DashboardSpendVo;
import org.ruoyi.nail.dashboard.dto.DashboardTodoVo;
import org.ruoyi.nail.dashboard.dto.DashboardTradeMetricsVo;
import org.ruoyi.nail.dashboard.mapper.NailDashboardMapper;
import org.ruoyi.nail.shared.NailConstants;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.ruoyi.nail.shared.security.TenantFeatureGuard;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Date;

@Service
@RequiredArgsConstructor
public class DashboardService {
    private static final int RATE_SCALE = 4;
    private static final int MONEY_SCALE = 2;

    private final NailDashboardMapper dashboardMapper;
    private final TenantFeatureGuard featureGuard;
    private final DashboardProperties properties;

    @Transactional(readOnly = true)
    public DashboardOverviewVo overview(DashboardQuery query) {
        String tenantId = featureGuard.requireFeature(NailConstants.FEATURE_DASHBOARD);
        DateRange range = dateRange(query);
        NailDashboardMapper.ReceptionRow reception = dashboardMapper.selectReception(tenantId,
            range.startTime(), range.endTime());
        NailDashboardMapper.ConversionRow conversion = dashboardMapper.selectConversion(tenantId,
            range.startTime(), range.endTime());
        NailDashboardMapper.AppointmentRow appointments = dashboardMapper.selectAppointments(tenantId,
            range.startTime(), range.endTime());
        NailDashboardMapper.RetentionRow retention = dashboardMapper.selectRetention(tenantId,
            range.startTime(), range.endTime());
        NailDashboardMapper.SpendRow spend = dashboardMapper.selectSpend(tenantId,
            range.startTime(), range.endTime());
        NailDashboardMapper.CreationRow creation = dashboardMapper.selectCreation(tenantId,
            range.startTime(), range.endTime());
        // 待办块里的"逾期未发货"要与请求同一时点判定：now 由 Java 取一次，既用于比较也作为响应时间戳，
        // 不在 SQL 里用库内时钟（库与会话时区不一致时边界会整体平移）。
        Date now = new Date();
        NailDashboardMapper.TodoRow todo = dashboardMapper.selectTodo(tenantId, now);

        return new DashboardOverviewVo(range.startDate(), range.endDate(), properties.getZoneId().getId(),
            now, reception.getConsultationCount(), reception.getRespondedConversationCount(),
            decimal(reception.getAverageResponseSeconds()),
            rate(reception.getAiRespondedWithin30SecondsCount(), reception.getConsultationCount()),
            rate(conversion.getBookedConsultationCustomerCount(), conversion.getConsultationCustomerCount()),
            new DashboardAppointmentVo(appointments.getAppointmentCount(), appointments.getPendingOrBookedCount(),
                appointments.getCheckedInCount(), appointments.getNoShowCount(), appointments.getCancelledCount()),
            rate(retention.getWecomNewCustomerCount(), retention.getNewArrivalCount()),
            new DashboardSpendVo(spend.getAmountCent(), spend.getCustomerCount(), spend.getTransactionCount(),
                average(spend.getAmountCent(), spend.getCustomerCount())),
            rate(creation.getAdoptedResultCount(), creation.getReviewableResultCount()),
            new DashboardTodoVo(todo.getOpenHandoffCount(), todo.getReceptionBacklogCount(),
                todo.getFailedTouchTaskCount(), todo.getFailedCreationTaskCount(),
                todo.getFailedKnowledgeIndexCount(), todo.getOverdueUnshippedCount()));
    }

    /**
     * 交易域指标（F12）。与 {@link #overview} 共用租户特性校验与区间上限，
     * 但区间以 LocalDate 直接下发数据库比较，避免 Java 侧时区换算把交易数据整体平移。
     */
    @Transactional(readOnly = true)
    public DashboardTradeMetricsVo tradeMetrics(DashboardQuery query) {
        String tenantId = featureGuard.requireFeature(NailConstants.FEATURE_DASHBOARD);
        LocalDateRange range = localRange(query);
        LocalDate start = range.startDate();
        LocalDate endExclusive = range.endDate().plusDays(1);

        NailDashboardMapper.TradeDesignRow design = dashboardMapper.selectTradeDesignGeneration(tenantId, start,
            endExclusive);
        NailDashboardMapper.TradeRatioRow confirmation = dashboardMapper.selectTradeDesignConfirmation(tenantId,
            start, endExclusive);
        NailDashboardMapper.TradeRatioRow conversion = dashboardMapper.selectTradePaymentConversion(tenantId, start,
            endExclusive);
        NailDashboardMapper.TradeDurationRow assignment = dashboardMapper.selectTradeAssignmentAcceptance(tenantId,
            start, endExclusive);
        NailDashboardMapper.TradeDurationRow production = dashboardMapper.selectTradeProductionCycle(tenantId,
            start, endExclusive);
        NailDashboardMapper.TradeRatioRow quality = dashboardMapper.selectTradeQualityFirstPass(tenantId, start,
            endExclusive);
        long paidCent = amount(dashboardMapper.selectTradePaidAmountCent(tenantId, start, endExclusive));
        long settledRefundCent = amount(dashboardMapper.selectTradeSettledRefundAmountCent(tenantId, start,
            endExclusive));
        long attributedRefundCent = amount(dashboardMapper.selectTradeAttributedRefundAmountCent(tenantId, start,
            endExclusive));
        NailDashboardMapper.TradeRatioRow afterSale = dashboardMapper.selectTradeAfterSale(tenantId, start,
            endExclusive);
        NailDashboardMapper.TradeOnTimeRow onTime = dashboardMapper.selectTradeOnTimeShipment(tenantId, start,
            endExclusive);

        return new DashboardTradeMetricsVo(range.startDate(), range.endDate(), properties.getZoneId().getId(),
            new Date(),
            new DashboardTradeMetricsVo.DesignGenerationVo(design.getInvocationCount(), design.getSucceededCount(),
                rate(design.getSucceededCount(), design.getInvocationCount()).rate(),
                decimal(design.getAverageDurationMs()), design.getEstimatedCostCent()),
            rate(confirmation.getMatchedCount(), confirmation.getTotalCount()),
            rate(conversion.getMatchedCount(), conversion.getTotalCount()),
            new DashboardTradeMetricsVo.DurationItemVo(assignment.getSampleCount(),
                decimal(assignment.getAverageSeconds())),
            new DashboardTradeMetricsVo.DurationItemVo(production.getSampleCount(),
                decimal(production.getAverageSeconds())),
            rate(quality.getMatchedCount(), quality.getTotalCount()),
            new DashboardTradeMetricsVo.RefundVo(paidCent, settledRefundCent, attributedRefundCent,
                rate(attributedRefundCent, paidCent).rate()),
            rate(afterSale.getMatchedCount(), afterSale.getTotalCount()),
            new DashboardTradeMetricsVo.OnTimeShipmentVo(onTime.getTotalCount(), onTime.getMatchedCount(),
                onTime.getUncoveredCount(), rate(onTime.getMatchedCount(), onTime.getTotalCount()).rate()));
    }

    private LocalDateRange localRange(DashboardQuery query) {
        LocalDate today = LocalDate.now(properties.getZoneId());
        LocalDate start = query == null ? null : query.getStartDate();
        LocalDate end = query == null ? null : query.getEndDate();
        if (start == null && end == null) {
            start = today;
            end = today;
        } else if (start == null || end == null) {
            throw invalidRange("开始日期和结束日期必须同时提供");
        }
        long days = ChronoUnit.DAYS.between(start, end) + 1;
        if (days <= 0) {
            throw invalidRange("开始日期不能晚于结束日期");
        }
        if (days > properties.getMaxRangeDays()) {
            throw invalidRange("查询区间不能超过" + properties.getMaxRangeDays() + "天");
        }
        return new LocalDateRange(start, end);
    }

    private static long amount(Long value) {
        return value == null ? 0L : value;
    }

    private DateRange dateRange(DashboardQuery query) {
        // 校验只在 localRange 里实现一次，避免两套区间口径（含时区换算）日后漂移。
        LocalDateRange range = localRange(query);
        Date startTime = Date.from(range.startDate().atStartOfDay(properties.getZoneId()).toInstant());
        Date endTime = Date.from(range.endDate().plusDays(1).atStartOfDay(properties.getZoneId()).toInstant());
        return new DateRange(range.startDate(), range.endDate(), startTime, endTime);
    }

    private static DashboardRateVo rate(long numerator, long denominator) {
        BigDecimal value = denominator == 0 ? BigDecimal.ZERO
            : BigDecimal.valueOf(numerator).divide(BigDecimal.valueOf(denominator), RATE_SCALE,
                RoundingMode.HALF_UP);
        return new DashboardRateVo(numerator, denominator, value);
    }

    private static BigDecimal average(long total, long count) {
        return count == 0 ? BigDecimal.ZERO
            : BigDecimal.valueOf(total).divide(BigDecimal.valueOf(count), MONEY_SCALE, RoundingMode.HALF_UP);
    }

    private static BigDecimal decimal(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    private static NailBusinessException invalidRange(String message) {
        return new NailBusinessException(NailErrorCode.DASHBOARD_RANGE_INVALID, message);
    }

    private record DateRange(LocalDate startDate, LocalDate endDate, Date startTime, Date endTime) {
    }

    /** 交易域指标用的区间（LocalDate 直接下发数据库比较，不做时区换算）。 */
    private record LocalDateRange(LocalDate startDate, LocalDate endDate) {
    }
}
