package org.ruoyi.nail.booking.service;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.ruoyi.nail.booking.dto.CheckinAppointmentRequest;
import org.ruoyi.nail.booking.dto.CreateAppointmentRequest;
import org.ruoyi.nail.booking.dto.CreateScheduleSlotRequest;
import org.ruoyi.nail.booking.dto.CreateWaitlistRequest;
import org.ruoyi.nail.customer.dto.CreateManualCustomerRequest;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class BookingRequestHasher {

    public static String schedule(CreateScheduleSlotRequest request) {
        return hash(value(request.getTechnicianId()), value(request.getStartTime()), value(request.getEndTime()),
            value(request.getCapacity()));
    }

    public static String appointment(CreateAppointmentRequest request) {
        return hash(value(request.getCustomerId()), value(request.getTechnicianId()), value(request.getSlotId()),
            value(request.getServiceVariantId()), text(request.getRemark()));
    }

    public static String transition(Long appointmentId, String operation, String reason) {
        return hash(value(appointmentId), operation, text(reason));
    }

    public static String checkin(Long appointmentId, CheckinAppointmentRequest request, int effectiveRefillDays) {
        return hash(value(appointmentId), value(request.getAmountCent()), value(effectiveRefillDays),
            text(request.getRemark()));
    }

    public static String manualCustomer(CreateManualCustomerRequest request) {
        return hash(text(request.getName()), text(request.getPhoneMasked()));
    }

    public static String waitlist(CreateWaitlistRequest request, java.util.Date effectiveExpiry) {
        return hash(value(request.getCustomerId()), value(request.getServiceVariantId()),
            value(request.getPreferredStartTime()), value(request.getPreferredEndTime()), value(effectiveExpiry));
    }

    private static String hash(String... values) {
        try {
            String canonical = String.join("\n", values);
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(canonical.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 is unavailable", impossible);
        }
    }

    private static String value(Object value) {
        if (value instanceof java.util.Date date) {
            return Long.toString(date.getTime());
        }
        return value == null ? "" : value.toString();
    }

    private static String text(String value) {
        return value == null ? "" : value.trim();
    }
}
