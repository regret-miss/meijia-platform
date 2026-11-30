package org.ruoyi.nail.customer.domain;

import java.util.Map;
import java.util.Set;

public final class ChannelContactStatus {
    public static final String CONTACT = "CONTACT";
    public static final String LEAD = "LEAD";
    public static final String CUSTOMER = "CUSTOMER";
    public static final String SUPPLIER = "SUPPLIER";
    public static final String INTERNAL = "INTERNAL";
    public static final String BLOCKED = "BLOCKED";

    private static final Set<String> ALL = Set.of(CONTACT, LEAD, CUSTOMER, SUPPLIER, INTERNAL, BLOCKED);
    private static final Set<String> CUSTOMER_ELIGIBLE = Set.of(LEAD, CUSTOMER, "ACTIVE");
    private static final Map<String, Set<String>> TRANSITIONS = Map.of(
        CONTACT, Set.of(LEAD, SUPPLIER, INTERNAL, BLOCKED),
        LEAD, Set.of(CONTACT, CUSTOMER, SUPPLIER, INTERNAL, BLOCKED),
        CUSTOMER, Set.of(LEAD, BLOCKED),
        SUPPLIER, Set.of(CONTACT),
        INTERNAL, Set.of(CONTACT),
        BLOCKED, Set.of(CONTACT));

    private ChannelContactStatus() {
    }

    public static boolean canOwnCustomerProfile(String status) {
        return CUSTOMER_ELIGIBLE.contains(status);
    }

    public static boolean isValid(String status) {
        return ALL.contains(status);
    }

    public static boolean canTransition(String from, String to) {
        return TRANSITIONS.getOrDefault(from, Set.of()).contains(to);
    }
}
