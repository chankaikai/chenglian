package com.chenglian.scm.cache;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 带过期时间的计数/键值存储。优先放在 Redis（后端重启、多实例都不丢），
 * Redis 不可用时自动退回进程内存，保证登录与验证功能不因缓存故障而中断。
 */
@Component
public class KvStore {
    private static final Logger log = LoggerFactory.getLogger(KvStore.class);
    private static final String P = "scm:";

    private record Mem(String v, long exp) {}

    private final StringRedisTemplate redis;
    private final Map<String, Mem> mem = new ConcurrentHashMap<>();
    private volatile long downUntil;

    public KvStore(StringRedisTemplate redis) { this.redis = redis; }

    private boolean up() { return System.currentTimeMillis() >= downUntil; }

    private void fail(Exception e) {
        downUntil = System.currentTimeMillis() + 15_000;
        log.warn("Redis 不可用，15 秒内改用进程内存：{}", e.getMessage());
    }

    public boolean redisUp() {
        try { return "PONG".equalsIgnoreCase(redis.execute((org.springframework.data.redis.core.RedisCallback<String>) c -> c.ping())); }
        catch (Exception e) { return false; }
    }

    public String get(String key) {
        if (up()) {
            try { return redis.opsForValue().get(P + key); } catch (Exception e) { fail(e); }
        }
        Mem m = mem.get(key);
        if (m == null || m.exp < System.currentTimeMillis()) { mem.remove(key); return null; }
        return m.v;
    }

    public void set(String key, String value, Duration ttl) {
        if (up()) {
            try { redis.opsForValue().set(P + key, value, ttl); return; } catch (Exception e) { fail(e); }
        }
        mem.put(key, new Mem(value, System.currentTimeMillis() + ttl.toMillis()));
    }

    /** 自增并（首次）设置过期时间，返回自增后的值。 */
    public long incr(String key, Duration ttl) {
        if (up()) {
            try {
                Long n = redis.opsForValue().increment(P + key);
                if (n != null && n == 1L) redis.expire(P + key, ttl);
                return n == null ? 1 : n;
            } catch (Exception e) { fail(e); }
        }
        long now = System.currentTimeMillis();
        Mem m = mem.compute(key, (k, o) -> o == null || o.exp < now ? new Mem("1", now + ttl.toMillis()) : new Mem(String.valueOf(Long.parseLong(o.v) + 1), o.exp));
        return Long.parseLong(m.v);
    }

    public void del(String key) {
        mem.remove(key);
        if (up()) {
            try { redis.delete(P + key); } catch (Exception e) { fail(e); }
        }
    }
}
