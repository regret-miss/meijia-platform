package org.ruoyi.nail.shared.security;

import org.ruoyi.common.mybatis.core.domain.BaseEntity;
import org.ruoyi.common.satoken.utils.LoginHelper;

import java.util.function.Supplier;

/**
 * 当前操作人的统一解析与显式绑定。
 *
 * <p>解析优先级：显式绑定（{@link #call}）优先，其次登录上下文。</p>
 *
 * <p><strong>为什么需要它</strong>：定时任务、接待工具池这类线程没有 HTTP/Sa-Token 上下文，
 * {@link LoginHelper#getUserId()} 在这些线程上返回 null（{@code StpUtil.getExtra} 取不到
 * token 扩展即吞异常返回 null）。若调用线程本来有操作人（例如店员在会话控制台"确认预约草稿"
 * 触发的流程），工作线程就会把 operator_id / owner_id / reviewer_id 这类显式操作人字段写成 null，
 * 审计里看不出是谁做的（框架自动填充的 create_by 不受本类影响，无登录线程上它会退化为 -1）。</p>
 *
 * <p><strong>清理语义</strong>：{@link #call} 在 finally 里恢复上一个值（而非直接清空），
 * 既能嵌套使用，也不会让池化线程把上一个任务的操作人泄漏给下一个任务。</p>
 */
public final class NailOperatorContext {

    private static final ThreadLocal<Long> EXPLICIT = new ThreadLocal<>();

    private NailOperatorContext() {
    }

    /**
     * 当前生效的操作人 id：显式绑定优先，其次登录上下文；
     * 两者都没有时返回 null，保持"无操作人"语义（下游按系统操作处理）。
     */
    public static Long currentUserId() {
        Long explicit = EXPLICIT.get();
        return explicit != null ? explicit : LoginHelper.getUserId();
    }

    /**
     * 写路径的审计补全：有操作人时显式把 create_by/update_by 落库。
     *
     * <p>框架的 {@code InjectionMetaObjectHandler} 只在有登录上下文时填真实用户，无登录线程
     * （接待工具池、定时任务）会退化成 {@code -1=无用户}；工具线程的操作人由 {@link #call} 显式绑定，
     * 需要在这里落到审计字段上，否则"店员确认预约"这类跨线程写入看不出是谁做的。</p>
     *
     * <p>操作人为 null 时不做任何改动——保留框架的"无用户"语义，而不是把字段写成 null。
     * 显式传入 id 而不是在方法内解析，是为了让调用方继续用自己注入的操作人来源（便于测试替身）。</p>
     */
    public static void stampOperator(BaseEntity entity, Long operatorId) {
        if (entity == null || operatorId == null) {
            return;
        }
        entity.setCreateBy(operatorId);
        entity.setUpdateBy(operatorId);
    }

    /**
     * 在显式操作人作用域内执行。{@code operatorId} 为 null 表示不绑定（沿用登录上下文的解析结果，
     * 不会把 null 覆盖成"有操作人"）。
     */
    public static <T> T call(Long operatorId, Supplier<T> action) {
        if (operatorId == null) {
            return action.get();
        }
        Long previous = EXPLICIT.get();
        EXPLICIT.set(operatorId);
        try {
            return action.get();
        } finally {
            if (previous == null) {
                EXPLICIT.remove();
            } else {
                EXPLICIT.set(previous);
            }
        }
    }
}