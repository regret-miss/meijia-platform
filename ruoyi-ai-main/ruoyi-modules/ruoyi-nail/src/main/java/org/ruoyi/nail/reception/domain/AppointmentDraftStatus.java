package org.ruoyi.nail.reception.domain;

public final class AppointmentDraftStatus {
    public static final String NEW = "NEW";
    public static final String SERVICE_IDENTIFIED = "SERVICE_IDENTIFIED";
    public static final String SLOT_SELECTED = "SLOT_SELECTED";
    public static final String WAIT_CONFIRM = "WAIT_CONFIRM";
    public static final String BOOKED = "BOOKED";
    public static final String ABANDONED = "ABANDONED";

    private AppointmentDraftStatus() {
    }
}
