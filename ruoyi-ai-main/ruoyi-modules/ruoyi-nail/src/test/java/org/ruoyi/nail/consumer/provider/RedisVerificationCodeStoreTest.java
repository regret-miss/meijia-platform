package org.ruoyi.nail.consumer.provider;

import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.redisson.Redisson;
import org.redisson.api.RedissonClient;
import org.redisson.client.codec.StringCodec;
import org.redisson.config.Config;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.stream.IntStream;
import static org.junit.jupiter.api.Assertions.*;

/** Run against an isolated Redis: -Dnail.test.redis=redis://127.0.0.1:16389 */
@Tag("dev")
@EnabledIfSystemProperty(named = "nail.test.redis", matches = "redis://127\\.0\\.0\\.1:[0-9]+")
class RedisVerificationCodeStoreTest {
    private RedissonClient redis;
    private RedisVerificationCodeStore store;
    private String key;

    @BeforeEach void connect() {
        Config config = new Config();
        config.useSingleServer().setAddress(System.getProperty("nail.test.redis"))
            .setConnectionMinimumIdleSize(1).setConnectionPoolSize(4);
        redis = Redisson.create(config);
        store = new RedisVerificationCodeStore(redis);
        key = "nail:consumer:test:" + UUID.randomUUID();
    }

    @AfterEach void close() { store.delete(key); redis.shutdown(); }

    @Test void concurrentCorrectSubmissionsHaveExactlyOneWinner() throws Exception {
        store.put(key, "correct-hash");
        var executor = Executors.newFixedThreadPool(8);
        try {
            var tasks = IntStream.range(0, 20).<java.util.concurrent.Callable<Boolean>>mapToObj(i -> () -> store.consume(key, "correct-hash")).toList();
            int wins = 0;
            for (var result : executor.invokeAll(tasks)) if (result.get()) wins++;
            assertEquals(1, wins);
            assertFalse(store.consume(key, "correct-hash"));
        } finally { executor.shutdownNow(); }
    }

    @Test void fiveWrongAttemptsInvalidateEvenTheCorrectCode() {
        store.put(key, "correct-hash");
        for (int i = 0; i < 5; i++) assertFalse(store.consume(key, "wrong"));
        assertFalse(store.consume(key, "correct-hash"));
        assertFalse(redis.getBucket(key, StringCodec.INSTANCE).isExists());
    }

    @Test void challengeExpiresAndSendCooldownRejectsAnotherScene() {
        store.put(key, "hash");
        long ttl = redis.getBucket(key, StringCodec.INSTANCE).remainTimeToLive();
        assertTrue(ttl > 290_000 && ttl <= 300_000);
        String identity = UUID.randomUUID().toString();
        store.checkSendRate(identity, identity);
        assertThrows(NailBusinessException.class, () -> store.checkSendRate(identity, identity));
        // Delete only this test's exact rate keys, never flush the Redis database.
        for (String type : new String[]{"ip:", "hour:", "minute:"}) {
            redis.getBucket("nail:consumer:sms:rate:" + type + identity, StringCodec.INSTANCE).delete();
        }
    }
}
