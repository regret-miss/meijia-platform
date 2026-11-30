package org.ruoyi.nail.reception.mapper;

import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Date;

import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("dev")
class ReceptionDeliverySafetyMapperTest {
    @Test
    void completionAndFailureRequireTheCurrentLeaseOwner() throws Exception {
        String completed = updateSql("markProcessed", String.class, Long.class, String.class, Date.class);
        String failed = updateSql("markFailed", String.class, Long.class, String.class, String.class,
            Date.class, Date.class);

        assertTrue(completed.contains("processing_owner = #{owner}"));
        assertTrue(failed.contains("processing_owner = #{owner}"));
        assertTrue(completed.contains("processed_status = 'PROCESSING'"));
        assertTrue(failed.contains("processed_status = 'PROCESSING'"));
    }

    @Test
    void exhaustedExpiredLeasesHaveAnExplicitDeadLetterExit() throws Exception {
        String sql = updateSql("deadLetterExhaustedLeases", Date.class);

        assertTrue(sql.contains("attempt_count >= max_attempts"));
        assertTrue(sql.contains("lease_expires_time < #{now}"));
        assertTrue(sql.contains("processed_status = 'DEAD_LETTER'"));
    }

    @Test
    void earlierInboundMessagesBlockLaterOnesByTimeThenPersistentId() throws Exception {
        Method method = NailChannelMessageMapper.class.getMethod("countEarlierUnprocessed", String.class,
            String.class, String.class, Date.class, Long.class);
        String sql = String.join(" ", method.getAnnotation(Select.class).value());

        assertTrue(sql.contains("received_time < #{receivedTime}"));
        assertTrue(sql.contains("received_time = #{receivedTime} AND id < #{messageId}"));
        assertTrue(sql.contains("NOT IN ('PROCESSED','DEAD_LETTER')"));
    }

    private static String updateSql(String methodName, Class<?>... parameterTypes) throws Exception {
        Method method = NailChannelMessageMapper.class.getMethod(methodName, parameterTypes);
        return String.join(" ", method.getAnnotation(Update.class).value());
    }
}
