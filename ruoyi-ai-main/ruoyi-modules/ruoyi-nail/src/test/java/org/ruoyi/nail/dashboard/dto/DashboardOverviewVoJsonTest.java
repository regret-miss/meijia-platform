package org.ruoyi.nail.dashboard.dto;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Date;

import static org.junit.jupiter.api.Assertions.assertEquals;

@Tag("dev")
class DashboardOverviewVoJsonTest {

    @Test
    void serializesDashboardDatesAsIsoStrings() throws Exception {
        DashboardRateVo zeroRate = new DashboardRateVo(0, 0, BigDecimal.ZERO);
        DashboardOverviewVo overview = new DashboardOverviewVo(
            LocalDate.of(2026, 8, 1), LocalDate.of(2026, 8, 31), "Asia/Shanghai", new Date(0),
            0, 0, BigDecimal.ZERO, zeroRate, zeroRate,
            new DashboardAppointmentVo(0, 0, 0, 0, 0), zeroRate,
            new DashboardSpendVo(0, 0, 0, BigDecimal.ZERO), zeroRate,
            new DashboardTodoVo(0, 0, 0, 0, 0, 0));

        ObjectMapper mapper = new ObjectMapper().registerModule(new JavaTimeModule());
        String json = mapper.writeValueAsString(overview);

        assertEquals("2026-08-01", mapper.readTree(json).get("startDate").asText());
        assertEquals("2026-08-31", mapper.readTree(json).get("endDate").asText());
    }
}
