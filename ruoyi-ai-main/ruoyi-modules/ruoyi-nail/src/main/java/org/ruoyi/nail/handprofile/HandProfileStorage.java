package org.ruoyi.nail.handprofile;

public interface HandProfileStorage {
    void put(String key, byte[] bytes, String mimeType);
    byte[] read(String key, int maximumBytes);
    void delete(String key);
}
