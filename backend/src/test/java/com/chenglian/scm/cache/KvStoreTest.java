package com.chenglian.scm.cache;

import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** KvStore：Redis 正常时走 Redis；Redis 出错时退回进程内存，业务不中断 */
class KvStoreTest {

    private static StringRedisTemplate brokenRedis() {
        StringRedisTemplate t = mock(StringRedisTemplate.class);
        when(t.opsForValue()).thenThrow(new RuntimeException("connection refused"));
        return t;
    }

    @Test
    void fallsBackToMemoryWhenRedisIsDown() {
        KvStore kv = new KvStore(brokenRedis());
        assertEquals(1, kv.incr("fail:a", Duration.ofMinutes(1)));
        assertEquals(2, kv.incr("fail:a", Duration.ofMinutes(1)));
        assertEquals(1, kv.incr("fail:b", Duration.ofMinutes(1)), "不同键互不影响");
        kv.set("lock:a", "1", Duration.ofMinutes(1));
        assertEquals("1", kv.get("lock:a"));
        kv.del("lock:a");
        assertNull(kv.get("lock:a"));
    }

    @Test
    void memoryEntriesExpire() throws Exception {
        KvStore kv = new KvStore(brokenRedis());
        kv.set("k", "v", Duration.ofMillis(40));
        assertEquals("v", kv.get("k"));
        Thread.sleep(80);
        assertNull(kv.get("k"));
        assertEquals(1, kv.incr("c", Duration.ofMillis(40)));
        Thread.sleep(80);
        assertEquals(1, kv.incr("c", Duration.ofMillis(40)), "过期后重新计数");
    }

    @Test
    @SuppressWarnings("unchecked")
    void usesRedisWhenAvailableAndSetsTtlOnFirstIncrement() {
        StringRedisTemplate t = mock(StringRedisTemplate.class);
        ValueOperations<String, String> ops = mock(ValueOperations.class);
        when(t.opsForValue()).thenReturn(ops);
        when(ops.increment("scm:x")).thenReturn(1L, 2L);
        KvStore kv = new KvStore(t);
        assertEquals(1, kv.incr("x", Duration.ofMinutes(10)));
        assertEquals(2, kv.incr("x", Duration.ofMinutes(10)));
        verify(t, times(1)).expire("scm:x", Duration.ofMinutes(10));   // 只有第一次设置过期时间
        kv.set("y", "1", Duration.ofSeconds(5));
        verify(ops).set("scm:y", "1", Duration.ofSeconds(5));
        when(ops.get("scm:y")).thenReturn("1");
        assertEquals("1", kv.get("y"));
    }
}
