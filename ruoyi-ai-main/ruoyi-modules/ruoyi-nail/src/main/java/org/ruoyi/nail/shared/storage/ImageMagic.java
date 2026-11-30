package org.ruoyi.nail.shared.storage;

/**
 * 图片魔数识别。
 *
 * <p>客户端声明的 Content-Type 不能作为存储依据，两个原因：一是它本来就可伪造；二是
 * uni.uploadFile 在部分端会把 multipart part 的 Content-Type 固定成 application/octet-stream，
 * 只信声明值会把正常图片挡在门外。因此媒体类型一律由字节内容判定，声明值仅用于发现
 * "声明成另一种图片、内容却不是"的异常请求。
 */
public final class ImageMagic {

    public static final String JPEG = "image/jpeg";
    public static final String PNG = "image/png";

    private ImageMagic() {
    }

    /** 由字节内容判定媒体类型；不是 JPEG/PNG（含空数组、被截断的头部）时返回 null。 */
    public static String detect(byte[] bytes) {
        if (bytes == null) return null;
        if (bytes.length >= 3
            && (bytes[0] & 0xff) == 0xff && (bytes[1] & 0xff) == 0xd8 && (bytes[2] & 0xff) == 0xff) {
            return JPEG;
        }
        if (bytes.length >= 8
            && (bytes[0] & 0xff) == 0x89 && (bytes[1] & 0xff) == 0x50 && (bytes[2] & 0xff) == 0x4e
            && (bytes[3] & 0xff) == 0x47 && (bytes[4] & 0xff) == 0x0d && (bytes[5] & 0xff) == 0x0a
            && (bytes[6] & 0xff) == 0x1a && (bytes[7] & 0xff) == 0x0a) {
            return PNG;
        }
        return null;
    }

    /** 声明了另一种 image/* 类型说明客户端与内容不一致；非 image/* 的声明（如 octet-stream）视为未声明。 */
    public static boolean contradicts(String detected, String declaredContentType) {
        return declaredContentType != null && declaredContentType.regionMatches(true, 0, "image/", 0, 6)
            && !declaredContentType.equalsIgnoreCase(detected);
    }

    /** 由媒体类型推导对象键后缀。 */
    public static String extension(String mediaType) {
        return PNG.equals(mediaType) ? "png" : "jpg";
    }
}