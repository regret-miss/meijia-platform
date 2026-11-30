package org.ruoyi.nail.testsupport;

import org.ruoyi.nail.shared.storage.PrivateObjectStore;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 内存版私有对象存储：让附件类测试可以跑完整的"上传→按序读回"，而不是只测前缀与数量校验。
 * 读写语义与生产实现保持一致（同样按上限截断），否则测试证据会失真。
 */
public final class InMemoryPrivateObjectStore implements PrivateObjectStore {

    private final Map<String, byte[]> objects = new ConcurrentHashMap<>();
    private final Map<String, String> mediaTypes = new ConcurrentHashMap<>();

    @Override
    public void put(String key, byte[] bytes, String mediaType) {
        objects.put(key, bytes.clone());
        mediaTypes.put(key, mediaType);
    }

    @Override
    public byte[] read(String key, int maxBytes) {
        byte[] stored = objects.get(key);
        if (stored == null) {
            throw new IllegalStateException("Object not found: " + key);
        }
        if (stored.length > maxBytes) {
            throw new IllegalStateException("Private object exceeds the configured read limit");
        }
        return stored.clone();
    }

    public boolean contains(String key) {
        return objects.containsKey(key);
    }

    public String mediaType(String key) {
        return mediaTypes.get(key);
    }

    public int size() {
        return objects.size();
    }

    /** 用例之间清理，避免上一个用例写入的对象影响下一个用例的"对象数"断言。 */
    public void clear() {
        objects.clear();
        mediaTypes.clear();
    }
}