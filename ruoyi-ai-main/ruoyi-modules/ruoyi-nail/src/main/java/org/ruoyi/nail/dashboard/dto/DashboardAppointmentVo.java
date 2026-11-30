package org.ruoyi.nail.dashboard.dto;

public record DashboardAppointmentVo(long appointmentCount, long pendingOrBookedCount,
                                     long checkedInCount, long noShowCount, long cancelledCount) {
}
