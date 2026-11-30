package org.ruoyi.nail.customer.domain;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class ContactOperationType {
    public static final String STATUS_CHANGE = "STATUS_CHANGE";
    public static final String MERGE_IDENTITY = "MERGE_IDENTITY";
    public static final String UNBIND_IDENTITY = "UNBIND_IDENTITY";
    public static final String ROLLBACK = "ROLLBACK";
}
