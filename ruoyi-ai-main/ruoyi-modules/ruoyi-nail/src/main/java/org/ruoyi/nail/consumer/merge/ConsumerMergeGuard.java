package org.ruoyi.nail.consumer.merge;

import java.util.List;

/** Domain-owned conflicts, read while both account rows are locked. Writers must use those account locks. */
public interface ConsumerMergeGuard {
    String domain();
    List<String> blockers(Long target, Long source);
}
