package org.ruoyi.nail.shared.security;

import org.springframework.stereotype.Component;

@Component
public class NailOperatorProvider {

    /**
     * 当前操作人 id：显式绑定优先、其次登录上下文。
     * 解析规则与线程间传播见 {@link NailOperatorContext}。
     */
    public Long currentUserId() {
        return NailOperatorContext.currentUserId();
    }
}