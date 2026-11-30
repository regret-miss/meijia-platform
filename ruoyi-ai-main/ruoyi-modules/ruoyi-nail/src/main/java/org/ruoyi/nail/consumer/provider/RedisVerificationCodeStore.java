package org.ruoyi.nail.consumer.provider;

import lombok.RequiredArgsConstructor;
import org.redisson.api.RScript;
import org.redisson.api.RedissonClient;
import org.redisson.client.codec.StringCodec;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import java.util.List;

@RequiredArgsConstructor
public class RedisVerificationCodeStore implements VerificationCodeStore {
    static final String RATE_SCRIPT = """
        local count = redis.call('INCR', KEYS[1])
        if count == 1 then redis.call('EXPIRE', KEYS[1], ARGV[1]) end
        return count
        """;
    static final String PUT_SCRIPT = """
        redis.call('HSET', KEYS[1], 'hash', ARGV[1], 'tries', 0)
        redis.call('EXPIRE', KEYS[1], 300)
        return 1
        """;
    static final String CONSUME_SCRIPT = """
        local expected = redis.call('HGET', KEYS[1], 'hash')
        if not expected then return 0 end
        if expected == ARGV[1] then redis.call('DEL', KEYS[1]); return 1 end
        local tries = redis.call('HINCRBY', KEYS[1], 'tries', 1)
        if tries >= 5 then redis.call('DEL', KEYS[1]) end
        return 0
        """;
    private final RedissonClient redis;

    @Override public void checkSendRate(String phoneHash, String networkHash) {
        rate("ip:" + networkHash, 3600, 30);
        rate("hour:" + phoneHash, 3600, 5);
        rate("minute:" + phoneHash, 60, 1);
    }

    private void rate(String key, int seconds, int limit) {
        if (eval(RATE_SCRIPT, "nail:consumer:sms:rate:" + key, Integer.toString(seconds)) > limit) {
            throw new NailBusinessException(NailErrorCode.CONSUMER_RATE_LIMITED);
        }
    }

    @Override public void put(String key, String hash) { eval(PUT_SCRIPT, key, hash); }
    @Override public boolean consume(String key, String hash) { return eval(CONSUME_SCRIPT, key, hash) == 1; }
    @Override public void delete(String key) { redis.getBucket(key, StringCodec.INSTANCE).delete(); }

    private long eval(String script, String key, String argument) {
        Number result = redis.getScript(StringCodec.INSTANCE).eval(RScript.Mode.READ_WRITE, script,
            RScript.ReturnType.INTEGER, List.of(key), argument);
        return result.longValue();
    }
}
