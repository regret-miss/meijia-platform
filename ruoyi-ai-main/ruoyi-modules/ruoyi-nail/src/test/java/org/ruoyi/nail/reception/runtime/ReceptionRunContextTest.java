package org.ruoyi.nail.reception.runtime;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * run 的时间预算：deadline 到期即报耗尽，工具/模型调用前据此拒绝发起下游调用。
 */
@Tag("dev")
class ReceptionRunContextTest {

    @Test
    void remainingShrinksAndExpiresWhenDeadlinePasses() throws Exception {
        ReceptionRunContext context = new ReceptionRunContext("t1", "req-0001", 3, 3, Duration.ofMillis(80));

        assertFalse(context.deadlineExhausted());
        assertTrue(context.remaining().toMillis() > 0);

        Thread.sleep(120);

        assertTrue(context.deadlineExhausted());
        assertTrue(context.remaining().isNegative());
    }

    @Test
    void zeroDeadlineIsExhaustedOnConstruction() {
        ReceptionRunContext context = new ReceptionRunContext("t1", "req-0001", 3, 3, Duration.ZERO);

        assertTrue(context.deadlineExhausted());
    }
}