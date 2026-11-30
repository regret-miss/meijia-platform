package org.ruoyi.nail.dashboard.dto;

import com.fasterxml.jackson.annotation.JsonFormat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Date;

/**
 * 交易域经营指标（F12：设计生成、转化、派单、制作、质检、资金与售后）。
 *
 * <p>每个指标都同时给出分子/分母或样本数，页面与复盘只引用这些原始计数，避免"漂亮的比率"无法回溯。
 *
 * <p><b>时间口径</b>：这些表由 {@code NOW(3)} 写入，所以区间过滤直接把日期交给 MySQL 比较
 * （左闭右开），不做 Java 侧时区换算——否则同一份数据在服务端时区与数据库时区不一致时会被整体平移。
 *
 * <p><b>准时发货率口径</b>：以区间内已发货的订单为单位（V056 保证一单一运单），
 * 分子是 {@code shipped_time <= promised_ship_time} 的订单，分母只含<b>有承诺发货时间</b>的订单；
 * {@code promised_ship_time} 在支付成功时按当期履约 SLA 快照写入订单（或管理端人工覆盖，带原因并审计）。
 * 没有承诺时间的订单既不算准时也不算超时，单独计入 {@code uncoveredOrderCount}——
 * 把它们并进分母会把"没承诺"粉饰成"很准时"。
 */
public record DashboardTradeMetricsVo(
    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd") LocalDate startDate,
    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd") LocalDate endDate,
    String timeZone, Date generatedAt,
    DesignGenerationVo designGeneration,
    DashboardRateVo designConfirmation,
    DashboardRateVo paymentConversion,
    DurationItemVo assignmentAcceptance,
    DurationItemVo productionCycle,
    DashboardRateVo qualityFirstPass,
    RefundVo refunds,
    DashboardRateVo afterSale,
    OnTimeShipmentVo onTimeShipment) {

    /** 设计生成：口径是"每次模型调用"（nail_design_ai_call），成本为估算值，不是供应商结算金额。 */
    public record DesignGenerationVo(long invocationCount, long succeededCount, BigDecimal successRate,
                                     BigDecimal averageDurationMs, long estimatedCostCent) {
    }

    /** 时长指标：样本数为参与平均的完成态记录数，避免只有 1 单时把均值当成常态。 */
    public record DurationItemVo(long sampleCount, BigDecimal averageSeconds) {
    }

    /**
     * 退款：{@code refundRate} 是**同口径**比率——分子只统计"对应收款发生在区间内"的已结算退款，
     * 所以它衡量的是"本期收到的钱退掉了多少"，恒不超过 100%。
     * {@code settledRefundAmountCent} 是现金流口径（区间内渠道确认的退款，可能属于往期订单），
     * 两者会错期，页面上必须分开显示，不能互相替代。
     */
    public record RefundVo(long paidAmountCent, long settledRefundAmountCent, long attributedRefundAmountCent,
                           BigDecimal refundRate) {
    }

    /**
     * 准时发货率。{@code onTimeRate} 的分母只含 {@code coveredOrderCount}（有承诺时间的已发货订单），
     * {@code uncoveredOrderCount} 是同期已发货但没有承诺时间的订单数；两个计数相加 = 区间内已发货订单数。
     */
    public record OnTimeShipmentVo(long coveredOrderCount, long onTimeOrderCount, long uncoveredOrderCount,
                                   BigDecimal onTimeRate) {
    }
}