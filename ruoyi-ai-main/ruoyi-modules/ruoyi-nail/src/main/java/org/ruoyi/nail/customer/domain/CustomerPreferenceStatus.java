package org.ruoyi.nail.customer.domain;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class CustomerPreferenceStatus {
    public static final String CONFIRMED = "CONFIRMED";
    public static final String REVOKED = "REVOKED";
}
