package com.chenglian.scm.ops;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.atomic.LongAdder;

/** 接口调用统计（内存，进程重启后清零）：次数、失败（4xx/5xx）、平均/最大耗时，以及最近的慢请求 */
@Component
@RequiredArgsConstructor
public class ApiMetrics {

    private static class Stat {
        final LongAdder count = new LongAdder(), fail = new LongAdder(), error = new LongAdder(), totalMs = new LongAdder();
        volatile long maxMs;
    }

    private final OpsConfig config;
    private final Map<String, Stat> stats = new ConcurrentHashMap<>();
    private final ConcurrentLinkedDeque<Map<String, Object>> slow = new ConcurrentLinkedDeque<>();
    private final LocalDateTime since = LocalDateTime.now();

    static String normalize(String uri) {
        return uri.replaceAll("/\\d+(?=/|$)", "/{id}").replaceAll("/[0-9a-fA-F-]{32,36}(?=/|$)", "/{id}");
    }

    public void record(String method, String uri, int status, long ms) {
        String key = method + " " + normalize(uri);
        if (stats.size() > 800 && !stats.containsKey(key)) return;   // 防止异常路径撑爆内存
        Stat s = stats.computeIfAbsent(key, k -> new Stat());
        s.count.increment();
        s.totalMs.add(ms);
        if (status >= 400) s.fail.increment();
        if (status >= 500) s.error.increment();
        if (ms > s.maxMs) s.maxMs = ms;
        if (ms >= config.num("slow_ms", 1000)) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("at", LocalDateTime.now().toString().replace('T', ' ').substring(0, 19));
            m.put("api", key);
            m.put("ms", ms);
            m.put("status", status);
            slow.addFirst(m);
            while (slow.size() > 50) slow.pollLast();
        }
    }

    public Map<String, Object> snapshot() {
        List<Map<String, Object>> rows = new ArrayList<>();
        stats.forEach((k, s) -> {
            long c = s.count.sum();
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("api", k);
            m.put("count", c);
            m.put("fail", s.fail.sum());
            m.put("error", s.error.sum());
            m.put("avgMs", c == 0 ? 0 : s.totalMs.sum() / c);
            m.put("maxMs", s.maxMs);
            rows.add(m);
        });
        rows.sort((a, b) -> Long.compare((Long) b.get("count"), (Long) a.get("count")));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("since", since.toString().replace('T', ' ').substring(0, 19));
        out.put("slowMs", config.num("slow_ms", 1000));
        out.put("apis", rows.size() > 100 ? rows.subList(0, 100) : rows);
        out.put("slow", new ArrayList<>(slow));
        return out;
    }
}
