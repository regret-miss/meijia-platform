package org.ruoyi.nail.dashboard.dto;

/**
 * 待办块：都是"当前时点尚未消解的存量"，不随 overview 的日期区间变化。
 *
 * <p>{@code overdueUnshippedCount} 是逾期未发货的订单数（口径与 SQL 一起维护，见
 * {@code NailDashboardMapper#selectTodo}）：已收款（payment_status 属于 PAID/PART_REFUNDED）、
 * 没有运单、承诺发货时点已过（{@code promised_ship_time < 同一请求传入的 now}，不用库内时钟）、且订单未取消。
 * 没有承诺时间的订单不计入——它们无法判定是否逾期。
 */
public record DashboardTodoVo(long openHandoffCount, long receptionBacklogCount,
                              long failedTouchTaskCount, long failedCreationTaskCount,
                              long failedKnowledgeIndexCount, long overdueUnshippedCount) {
}