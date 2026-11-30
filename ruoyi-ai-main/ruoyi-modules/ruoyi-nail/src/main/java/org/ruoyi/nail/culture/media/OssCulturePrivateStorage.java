package org.ruoyi.nail.culture.media;

import org.ruoyi.common.oss.core.OssClient;
import org.ruoyi.common.oss.enums.AccessPolicyType;
import org.ruoyi.common.oss.factory.OssFactory;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.springframework.stereotype.Component;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;

@Component
public class OssCulturePrivateStorage implements CulturePrivateStorage {
    private OssClient client() {
        var client = OssFactory.instance();
        if (client.getAccessPolicy() != AccessPolicyType.PRIVATE) throw unavailable();
        return client;
    }

    @Override public void put(String key, byte[] bytes, String mimeType) {
        try { client().upload(new ByteArrayInputStream(bytes), key, (long) bytes.length, mimeType); }
        catch (RuntimeException failure) { throw unavailable(); }
    }

    @Override public byte[] read(String key, int maximumBytes) {
        // Guard both the reported size and actual streamed bytes.
        var output = new ByteArrayOutputStream() {
            @Override public synchronized void write(byte[] bytes, int offset, int length) {
                if ((long) count + length > maximumBytes) throw unavailable();
                super.write(bytes, offset, length);
            }
            @Override public synchronized void write(int value) {
                if (count >= maximumBytes) throw unavailable();
                super.write(value);
            }
        };
        try {
            client().download(key, output, length -> { if (length > maximumBytes) throw unavailable(); });
            return output.toByteArray();
        } catch (RuntimeException failure) { throw unavailable(); }
    }

    @Override public void delete(String key) {
        try { client().delete(key); } catch (RuntimeException failure) { throw unavailable(); }
    }
    private static NailBusinessException unavailable() {
        return new NailBusinessException(NailErrorCode.CULTURE_STORAGE_UNAVAILABLE);
    }
}
