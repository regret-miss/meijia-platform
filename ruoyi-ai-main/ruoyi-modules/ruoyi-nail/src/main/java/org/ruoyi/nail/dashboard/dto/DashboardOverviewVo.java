package org.ruoyi.nail.dashboard.dto;

import com.fasterxml.jackson.annotation.JsonFormat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Date;

public record DashboardOverviewVo(
                                  @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd")
                                  LocalDate startDate,
                                  @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd")
                                  LocalDate endDate,
                                  String timeZone, Date generatedAt,
                                  long consultationCount, long respondedConversationCount,
                                  BigDecimal averageResponseSeconds,
                                  DashboardRateVo aiResponseWithin30Seconds,
                                  DashboardRateVo consultationToAppointment,
                                  DashboardAppointmentVo appointments,
                                  DashboardRateVo customerRetention,
                                  DashboardSpendVo spending,
                                  DashboardRateVo creationAdoption,
                                  DashboardTodoVo todo) {
}
