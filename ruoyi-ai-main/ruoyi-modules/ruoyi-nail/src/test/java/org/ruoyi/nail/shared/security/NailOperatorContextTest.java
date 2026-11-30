package org.ruoyi.nail.shared.security;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.ruoyi.common.mybatis.core.domain.BaseEntity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * 显式操作人绑定的作用域语义：绑定优先于登录上下文、可嵌套、作用域结束后不残留。
 * 跨线程传播（调用线程 → 接待工具池线程）由 {@code ReceptionToolRegistryTest} 覆盖。
 */
@Tag("dev")
class NailOperatorContextTest {

    @Test
    void explicitBindingWinsInsideTheScopeAndDoesNotLeakAfterwards() {
        assertEquals(4242L, NailOperatorContext.call(4242L, NailOperatorContext::currentUserId));
        // 作用域结束后退回登录上下文的解析结果：单测没有 Sa-Token 上下文，因此是 null
        assertNull(NailOperatorContext.currentUserId());
    }

    @Test
    void nestedScopesRestoreTheOuterOperatorInsteadOfClearing() {
        Long outerAfterInner = NailOperatorContext.call(11L, () -> {
            assertEquals(22L, NailOperatorContext.call(22L, NailOperatorContext::currentUserId));
            return NailOperatorContext.currentUserId();
        });

        assertEquals(11L, outerAfterInner);
        assertNull(NailOperatorContext.currentUserId());
    }

    @Test
    void nullBindingKeepsTheExistingResolutionInsteadOfFakingAnOperator() {
        assertNull(NailOperatorContext.call(null, NailOperatorContext::currentUserId));
    }

    /** 写路径审计补全：有操作人写 create_by/update_by，没有操作人时不覆盖框架的"无用户"语义。 */
    @Test
    void stampOperatorWritesBothAuditFieldsOnlyWhenAnOperatorExists() {
        BaseEntity stamped = new BaseEntity();
        NailOperatorContext.stampOperator(stamped, 7L);
        assertEquals(7L, stamped.getCreateBy());
        assertEquals(7L, stamped.getUpdateBy());

        BaseEntity anonymous = new BaseEntity();
        NailOperatorContext.stampOperator(anonymous, null);
        assertNull(anonymous.getCreateBy());
        assertNull(anonymous.getUpdateBy());
    }
}