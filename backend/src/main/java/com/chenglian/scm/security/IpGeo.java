package com.chenglian.scm.security;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.Charset;
import java.time.Duration;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * IP 归属地（省市 + 运营商）。查询在后台单线程里做，绝不拖慢业务请求：
 * regionOf() 命中缓存就直接返回，否则返回 null 并排队查询，查到后回填日志表里该 IP 的记录。
 * 先查库里同 IP 的历史结果，再依次试 pconline（国内 IP 准）和 ip-api（国外 IP）。
 * 注意：IP 归属地只能精确到城市级别，不是门牌地址，VPN / 代理下也可能不是真实位置。
 */
@Slf4j
@Component
public class IpGeo {

    public static final String LAN = "内网/本机";
    private static final String UNKNOWN = "未知";

    private record Entry(String region, long expire) {}

    private final JdbcTemplate jdbc;
    private final ObjectMapper om = new ObjectMapper();
    private final Map<String, Entry> cache = new ConcurrentHashMap<>();
    private final Set<String> pending = ConcurrentHashMap.newKeySet();
    private final ExecutorService pool = new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS, new LinkedBlockingQueue<>(200),
            r -> { Thread t = new Thread(r, "ip-geo"); t.setDaemon(true); return t; }, new ThreadPoolExecutor.AbortPolicy());
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();

    public IpGeo(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    /** 缓存里有就返回；没有返回 null 并在后台查询（查到后会回填日志表）。 */
    public String regionOf(String ip) {
        if (ip == null || ip.isBlank()) return null;
        if (ClientIp.isPrivate(ip)) return LAN;
        Entry e = cache.get(ip);
        if (e != null && e.expire() > System.currentTimeMillis()) return UNKNOWN.equals(e.region()) ? null : e.region();
        if (pending.add(ip)) {
            try { pool.execute(() -> resolve(ip)); }
            catch (RejectedExecutionException full) { pending.remove(ip); }   // 队列满了，下次请求再排
        }
        return null;
    }

    private void resolve(String ip) {
        try {
            String r = fromDb(ip);
            if (r == null) r = fromPconline(ip);
            if (r == null) r = fromIpApi(ip);
            if (cache.size() > 5000) cache.clear();
            if (r == null) {
                cache.put(ip, new Entry(UNKNOWN, System.currentTimeMillis() + 10 * 60_000L));   // 失败 10 分钟后再试
                return;
            }
            cache.put(ip, new Entry(r, System.currentTimeMillis() + 7 * 24 * 3600_000L));
            backfill(ip, r);
        } catch (Exception ex) {
            log.debug("IP 归属地查询失败 {}: {}", ip, ex.getMessage());
        } finally {
            pending.remove(ip);
        }
    }

    private String fromDb(String ip) {
        try {
            var l = jdbc.queryForList("SELECT ip_region FROM sys_op_log WHERE ip=? AND ip_region IS NOT NULL LIMIT 1", String.class, ip);
            if (!l.isEmpty()) return l.get(0);
            l = jdbc.queryForList("SELECT ip_region FROM sys_login_log WHERE ip=? AND ip_region IS NOT NULL LIMIT 1", String.class, ip);
            return l.isEmpty() ? null : l.get(0);
        } catch (Exception e) { return null; }
    }

    private static final Pattern ADDR = Pattern.compile("\"addr\"\\s*:\\s*\"([^\"]*)\"");

    private String fromPconline(String ip) {
        if (ip.contains(":")) return null;   // 该接口只支持 IPv4
        try {
            HttpResponse<byte[]> r = http.send(HttpRequest.newBuilder(URI.create("https://whois.pconline.com.cn/ipJson.jsp?json=true&ip=" + ip))
                    .timeout(Duration.ofSeconds(4)).GET().build(), HttpResponse.BodyHandlers.ofByteArray());
            Matcher m = ADDR.matcher(new String(r.body(), Charset.forName("GBK")));
            if (m.find()) {
                String s = m.group(1).replaceAll("\\s+", " ").trim();
                if (!s.isEmpty() && !s.contains("未知") && !s.contains("局域网")) return s;
            }
        } catch (Exception ignored) { /* 换下一个接口 */ }
        return null;
    }

    private String fromIpApi(String ip) {
        try {
            HttpResponse<String> r = http.send(HttpRequest.newBuilder(URI.create("http://ip-api.com/json/" + ip + "?lang=zh-CN&fields=status,country,regionName,city,isp"))
                    .timeout(Duration.ofSeconds(4)).GET().build(), HttpResponse.BodyHandlers.ofString());
            JsonNode n = om.readTree(r.body());
            if (!"success".equals(n.path("status").asText())) return null;
            String s = (n.path("country").asText("") + n.path("regionName").asText("") + n.path("city").asText("")
                    + " " + n.path("isp").asText("")).replaceAll("\\s+", " ").trim();
            return s.isEmpty() ? null : s;
        } catch (Exception e) { return null; }
    }

    private void backfill(String ip, String region) {
        for (String t : new String[]{"sys_op_log", "sys_login_log"}) {
            try { jdbc.update("UPDATE " + t + " SET ip_region=? WHERE ip=? AND ip_region IS NULL", region, ip); }
            catch (Exception ignored) { /* 表或列不存在时忽略 */ }
        }
    }
}
