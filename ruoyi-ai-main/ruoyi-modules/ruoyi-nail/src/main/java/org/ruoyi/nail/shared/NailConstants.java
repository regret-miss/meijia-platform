package org.ruoyi.nail.shared;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class NailConstants {

    public static final String FEATURE_CATALOG = "nail.catalog";
    public static final String FEATURE_BOOKING = "nail.booking";
    public static final String FEATURE_RECEPTION = "nail.reception";
    public static final String FEATURE_TOUCH = "nail.touch";
    public static final String FEATURE_CREATION = "nail.creation";
    public static final String FEATURE_DASHBOARD = "nail.dashboard";

    public static final String REQUEST_ID_HEADER = "X-Request-Id";
}
