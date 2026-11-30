package org.ruoyi.nail.creation.provider;

import java.util.function.Supplier;

/** Runs at each model invocation, including fallbacks, before any billable network request. */
@FunctionalInterface
public interface GenerationModelCall {
    GeneratedImage invoke(String provider, String model, Supplier<GeneratedImage> call);
    GenerationModelCall DIRECT = (provider, model, call) -> call.get();
}
