package org.ruoyi.nail.consumer.privacy;

import java.util.List;
import java.util.Map;

/** Each consumer-data domain owns its export and retention rules; no cross-domain SQL in the worker. */
public interface ConsumerDataContributor {
    String domain();
    Object exportData(Long consumerId);
    List<String> deletionBlockers(Long consumerId);
    /** Idempotent database erasure. External object erasure must be finished before blockers become empty. */
    Map<String, Integer> erase(Long consumerId);
}
