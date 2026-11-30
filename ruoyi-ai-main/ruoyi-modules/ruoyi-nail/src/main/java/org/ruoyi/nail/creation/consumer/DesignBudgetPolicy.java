package org.ruoyi.nail.creation.consumer;

import lombok.RequiredArgsConstructor;
import org.ruoyi.nail.creation.domain.CreationTask;
import org.ruoyi.nail.creation.provider.GeneratedImage;
import org.ruoyi.nail.creation.service.CreationInvocationPolicy;
import java.util.function.Supplier;

@RequiredArgsConstructor
public class DesignBudgetPolicy implements CreationInvocationPolicy {
    private final DesignBudgetService budget;

    public static class HumanDesignRequired extends RuntimeException {
        public HumanDesignRequired() { super("自动生成已暂停，请由人工设计服务处理"); }
    }

    @Override public GeneratedImage invoke(CreationTask task,int output,String provider,String model,Supplier<GeneratedImage> call) {
        var admission = budget.reserve(task,output,provider,model);
        if (!admission.allowed()) throw new HumanDesignRequired();
        if (!admission.consumerTask()) return call.get();
        long start = System.nanoTime();
        GeneratedImage image;
        try { image = call.get(); }
        catch (RuntimeException failure) {
            try { budget.finish(admission.callId(),false,(System.nanoTime()-start)/1_000_000); }
            catch (RuntimeException persistence) { failure.addSuppressed(persistence); }
            throw failure;
        }
        // If completion persistence fails, IN_FLIGHT evidence prevents automatic duplicate paid generation.
        budget.finish(admission.callId(),true,(System.nanoTime()-start)/1_000_000);
        return image;
    }
}
