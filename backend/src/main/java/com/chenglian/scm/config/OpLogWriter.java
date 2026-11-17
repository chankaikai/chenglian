package com.chenglian.scm.config;

import com.chenglian.scm.system.entity.SysOpLog;
import com.chenglian.scm.system.mapper.SysOpLogMapper;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * 操作日志异步落库：请求线程只把日志放进内存队列就返回，由后台线程批量写库，接口不再为写日志多等一次数据库。
 * 正常关闭服务时会把队列里剩下的写完；进程被强行杀死时，最后几秒（队列里未落库）的日志可能丢失。
 */
@Slf4j
@Component
public class OpLogWriter {

    private final SysOpLogMapper mapper;
    private final BlockingQueue<SysOpLog> queue = new ArrayBlockingQueue<>(10_000);
    private volatile boolean running = true;
    private Thread worker;

    public OpLogWriter(SysOpLogMapper mapper) { this.mapper = mapper; }

    public void add(SysOpLog l) {
        if (!queue.offer(l)) {
            try { mapper.insert(l); } catch (Exception ignored) { /* 队列满时退回同步写，仍失败就放弃 */ }
        }
    }

    @PostConstruct
    void start() {
        worker = new Thread(() -> {
            List<SysOpLog> batch = new ArrayList<>();
            while (running || !queue.isEmpty()) {
                try {
                    SysOpLog first = queue.poll(1, TimeUnit.SECONDS);
                    if (first == null) continue;
                    batch.add(first);
                    queue.drainTo(batch, 199);
                    for (SysOpLog l : batch) {
                        try { mapper.insert(l); } catch (Exception e) { log.debug("操作日志写入失败：{}", e.getMessage()); }
                    }
                    batch.clear();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
        }, "oplog-writer");
        worker.setDaemon(false);
        worker.start();
    }

    @PreDestroy
    void stop() throws InterruptedException {
        running = false;
        if (worker != null) worker.join(5000);
    }
}
