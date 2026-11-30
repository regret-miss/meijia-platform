package org.ruoyi.nail.shared.storage;

/**
 * 私有对象存储的读写接缝。
 *
 * <p>抽出这层不是为了抽象而抽象：{@code OssFactory.instance()} 是静态单例，测试里没有可替换点，
 * 于是附件存储的 {@code put/read} 长期只有"纯逻辑"覆盖（前缀、数量、归属），真实读写字节这条
 * 路径从来没被验证过。有了接缝，测试可以注入内存实现，跑完整的"上传→按序读回"链路。
 *
 * <p>与 culture 域已有的 {@code CulturePrivateStorage} 是同一思路，未合并是因为那个接口带 delete 语义，
 * 而附件对象只增不删（回收属于另一个待办）。
 */
public interface PrivateObjectStore {

    /** 写入私有对象；实现必须拒绝非私有桶配置，避免把敏感对象放到公开读的桶里。 */
    void put(String key, byte[] bytes, String mediaType);

    /**
     * 读取私有对象，超过 {@code maxBytes} 直接失败。
     * 超限意味着对象被篡改或读路径被放大攻击（写入侧本来就有上限），所以按状态异常处理，不是客户端输入错误。
     */
    byte[] read(String key, int maxBytes);
}