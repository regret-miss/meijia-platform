package org.ruoyi.nail.customer.domain;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

import java.util.Set;

@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class CustomerPreferenceSource {
    public static final String CUSTOMER_EXPLICIT = "CUSTOMER_EXPLICIT";
    public static final String STAFF_ENTERED = "STAFF_ENTERED";

    private static final Set<String> ALL = Set.of(CUSTOMER_EXPLICIT, STAFF_ENTERED);

    public static boolean isValid(String source) {
        return ALL.contains(source);
    }
}
