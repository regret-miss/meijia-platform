package org.ruoyi.nail.consumer.merge;

import java.util.List;
import java.util.Comparator;
import java.util.HashSet;

public class ConsumerMergeGuards {
    private final List<ConsumerMergeGuard> guards;
    public ConsumerMergeGuards(List<ConsumerMergeGuard> guards, List<String> required) {
        var domains = new HashSet<String>();
        for (var guard : guards) if (!guard.domain().matches("[a-z][a-z0-9-]{0,39}") || !domains.add(guard.domain())) {
            throw new IllegalArgumentException("Invalid or duplicate merge domain guard");
        }
        if (!domains.containsAll(required)) throw new IllegalArgumentException("Missing required merge domain guard");
        this.guards = guards.stream().sorted(Comparator.comparing(ConsumerMergeGuard::domain)).toList();
    }
    public List<String> blockers(Long target, Long source) {
        var result = guards.stream().flatMap(guard -> guard.blockers(target, source).stream()).distinct().sorted().toList();
        if (result.stream().anyMatch(code -> !code.matches("[A-Z0-9_]{1,80}"))) throw new IllegalStateException("Invalid merge blocker code");
        return result;
    }
}
