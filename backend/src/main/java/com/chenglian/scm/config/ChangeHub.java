package com.chenglian.scm.config;

import org.springframework.stereotype.Component;

/**
 * 数据变更广播：任何成功的写操作都会让版本号 +1，在线页面通过长轮询立刻得知并刷新（秒级）。
 * 另外单独记一个「业务版本号」：聊天、邮件、在线办公等不改业务单据的写操作只推进总版本号，
 * 业务列表页只看业务版本号，这样别人发一条消息不会让所有人的单据列表都重新加载。
 */
@Component
public class ChangeHub {

    private long version = 0;
    private long biz = 0;

    public synchronized void bump(boolean business) {
        version++;
        if (business) biz++;
        notifyAll();
    }

    public void bump() { bump(true); }

    public synchronized long current() {
        return version;
    }

    public synchronized long business() {
        return biz;
    }

    /** 等到版本号超过 since 或超时（毫秒），返回当前版本号。 */
    public synchronized long await(long since, long timeoutMs) throws InterruptedException {
        long end = System.currentTimeMillis() + timeoutMs;
        while (version <= since) {
            long left = end - System.currentTimeMillis();
            if (left <= 0) break;
            wait(left);
        }
        return version;
    }
}
