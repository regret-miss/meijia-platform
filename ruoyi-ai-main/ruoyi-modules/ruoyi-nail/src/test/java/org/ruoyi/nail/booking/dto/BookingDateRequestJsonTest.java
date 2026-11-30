package org.ruoyi.nail.booking.dto;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.text.SimpleDateFormat;

import static org.junit.jupiter.api.Assertions.assertEquals;

@Tag("dev")
class BookingDateRequestJsonTest {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final SimpleDateFormat dateFormat = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");

    @Test
    void parsesScheduleSlotDateTimeFromFrontendFormat() throws Exception {
        CreateScheduleSlotRequest request = objectMapper.readValue("""
            {"technicianId":1,"startTime":"2030-01-02 10:00:00","endTime":"2030-01-02 11:00:00","capacity":1}
            """, CreateScheduleSlotRequest.class);

        assertEquals("2030-01-02 10:00:00", dateFormat.format(request.getStartTime()));
        assertEquals("2030-01-02 11:00:00", dateFormat.format(request.getEndTime()));
    }

    @Test
    void parsesWaitlistDateTimeFromFrontendFormat() throws Exception {
        CreateWaitlistRequest request = objectMapper.readValue("""
            {"customerId":1,"serviceVariantId":1,"preferredStartTime":"2030-01-02 10:00:00",\
             "preferredEndTime":"2030-01-02 12:00:00","expireTime":"2030-01-02 09:00:00"}
            """, CreateWaitlistRequest.class);

        assertEquals("2030-01-02 10:00:00", dateFormat.format(request.getPreferredStartTime()));
        assertEquals("2030-01-02 12:00:00", dateFormat.format(request.getPreferredEndTime()));
        assertEquals("2030-01-02 09:00:00", dateFormat.format(request.getExpireTime()));
    }
}
