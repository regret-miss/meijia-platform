package org.ruoyi.nail.handprofile;

import org.ruoyi.common.oss.factory.OssFactory;
import org.springframework.stereotype.Component;
import java.io.ByteArrayInputStream;

@Component
public class OssHandProfileStorage implements HandProfileStorage {
    private void requirePrivate() {
        if (OssFactory.instance().getAccessPolicy() != org.ruoyi.common.oss.enums.AccessPolicyType.PRIVATE)
            throw new IllegalStateException("Hand photos require private object storage");
    }
    public void put(String key, byte[] bytes, String mimeType) { requirePrivate(); OssFactory.instance().upload(new ByteArrayInputStream(bytes), key, (long) bytes.length, mimeType); }
    public byte[] read(String key, int maximumBytes) {
        requirePrivate();
        var output=new java.io.ByteArrayOutputStream(){
            @Override public synchronized void write(byte[] b,int off,int len){if((long)count+len>maximumBytes)throw new IllegalStateException("Hand photo exceeds limit");super.write(b,off,len);}
            @Override public synchronized void write(int b){if(count>=maximumBytes)throw new IllegalStateException("Hand photo exceeds limit");super.write(b);}
        };
        OssFactory.instance().download(key,output,length->{if(length>maximumBytes)throw new IllegalStateException("Hand photo exceeds limit");});
        return output.toByteArray();
    }
    public void delete(String key) { requirePrivate(); OssFactory.instance().delete(key); }
}
