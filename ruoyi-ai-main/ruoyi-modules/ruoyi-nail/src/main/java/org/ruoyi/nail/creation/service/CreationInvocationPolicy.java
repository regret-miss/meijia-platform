package org.ruoyi.nail.creation.service;

import org.ruoyi.nail.creation.domain.CreationTask;
import org.ruoyi.nail.creation.provider.GeneratedImage;
import java.util.function.Supplier;

/** Optional domain policy invoked for every actual model request. Non-owned tasks pass through. */
public interface CreationInvocationPolicy {
    GeneratedImage invoke(CreationTask task, int output, String provider, String model, Supplier<GeneratedImage> call);
}
