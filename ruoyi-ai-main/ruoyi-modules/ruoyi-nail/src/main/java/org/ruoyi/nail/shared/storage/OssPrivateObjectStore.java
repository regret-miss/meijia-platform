package org.ruoyi.nail.shared.storage;

import org.ruoyi.common.oss.core.OssClient;
import org.ruoyi.common.oss.enums.AccessPolicyType;
import org.ruoyi.common.oss.factory.OssFactory;
import org.springframework.stereotype.Component;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;

/** 生产实现：只写私有 OSS，读回时按上限截断，避免把超大对象读进内存。 */
@Component
public class OssPrivateObjectStore implements PrivateObjectStore {

    @Override
    public void put(String key, byte[] bytes, String mediaType) {
        requirePrivate().upload(new ByteArrayInputStream(bytes), key, (long) bytes.length, mediaType);
    }

    @Override
    public byte[] read(String key, int maxBytes) {
        ByteArrayOutputStream output = new ByteArrayOutputStream() {
            @Override public synchronized void write(byte[] b, int off, int len) {
                if ((long) count + len > maxBytes) throw tooLarge();
                super.write(b, off, len);
            }
            @Override public synchronized void write(int b) {
                if (count >= maxBytes) throw tooLarge();
                super.write(b);
            }
        };
        requirePrivate().download(key, output, length -> {
            if (length > maxBytes) throw tooLarge();
        });
        return output.toByteArray();
    }

    private static IllegalStateException tooLarge() {
        return new IllegalStateException("Private object exceeds the configured read limit");
    }

    private OssClient requirePrivate() {
        if (OssFactory.instance().getAccessPolicy() != AccessPolicyType.PRIVATE) {
            throw new IllegalStateException("Private object storage is required");
        }
        return OssFactory.instance();
    }
}