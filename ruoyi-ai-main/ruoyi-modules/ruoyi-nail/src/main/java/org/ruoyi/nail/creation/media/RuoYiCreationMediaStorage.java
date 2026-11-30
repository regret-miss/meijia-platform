package org.ruoyi.nail.creation.media;

import org.ruoyi.common.oss.entity.UploadResult;
import org.ruoyi.common.oss.factory.OssFactory;
import org.ruoyi.nail.creation.provider.GeneratedImage;
import org.springframework.stereotype.Component;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.time.Duration;

@Component
public class RuoYiCreationMediaStorage implements CreationMediaStorage {

    @Override
    public StoredCreationMedia storeResult(String tenantId, Long taskId, Long resultId, GeneratedImage image) {
        String mime = image.mimeType();
        String extension = "image/png".equals(mime) ? ".png"
            : "image/jpeg".equals(mime) ? ".jpg"
            : "image/webp".equals(mime) ? ".webp"
            : ".bin";
        String key = "tenant/" + tenantId + "/creation/tasks/" + taskId
            + "/results/" + resultId + "/original" + extension;
        byte[] bytes = image.bytes();
        UploadResult upload = OssFactory.instance().upload(
            new ByteArrayInputStream(bytes), key, (long) bytes.length, image.mimeType());
        return new StoredCreationMedia(upload.getFilename(), "");
    }

    @Override
    public String resolvePreviewUrl(String objectKey) {
        return OssFactory.instance().getPrivateUrl(objectKey, Duration.ofMinutes(10));
    }

    @Override
    public byte[] readResult(String objectKey, long maxBytes) {
        if (maxBytes <= 0 || maxBytes > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("Invalid creation result read limit");
        }
        LimitedByteArrayOutputStream output = new LimitedByteArrayOutputStream((int) maxBytes);
        OssFactory.instance().download(objectKey, output, length -> {
            if (length != null && length > maxBytes) {
                throw new IllegalStateException("Creation result exceeds the adoption size limit");
            }
        });
        return output.toByteArray();
    }

    @Override
    public void delete(String objectKey) {
        OssFactory.instance().delete(objectKey);
    }

    private static final class LimitedByteArrayOutputStream extends ByteArrayOutputStream {
        private final int maxBytes;

        private LimitedByteArrayOutputStream(int maxBytes) {
            super(Math.min(maxBytes, 8192));
            this.maxBytes = maxBytes;
        }

        @Override
        public synchronized void write(int value) {
            ensureCapacityWithinLimit(1);
            super.write(value);
        }

        @Override
        public synchronized void write(byte[] bytes, int offset, int length) {
            ensureCapacityWithinLimit(length);
            super.write(bytes, offset, length);
        }

        private void ensureCapacityWithinLimit(int additionalBytes) {
            if (additionalBytes < 0 || count > maxBytes - additionalBytes) {
                throw new IllegalStateException("Creation result exceeds the adoption size limit");
            }
        }
    }
}
