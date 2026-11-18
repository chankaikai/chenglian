package com.chenglian.scm.message;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.chenglian.scm.common.BizException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/** 站内信：所有通知、提醒都走这里，不依赖手机短信 */
@Service
@RequiredArgsConstructor
public class MessageService {

    private final SysMessageMapper mapper;

    public static final Map<String, String> DOC_NAME = Map.ofEntries(
            Map.entry("DEMAND", "采购需求"), Map.entry("ORDER", "采购订单"), Map.entry("SHIPMENT", "发货单"),
            Map.entry("ACCEPT", "验收单"), Map.entry("RETURN", "退换货单"), Map.entry("STATEMENT", "对账单"), Map.entry("COUNT", "盘点单"),
            Map.entry("EXCEPTION", "异常单"), Map.entry("SUPPLIER", "供应商档案"));

    public static String docName(String type) {
        return DOC_NAME.getOrDefault(type, "单据");
    }

    public void send(String username, String level, String title, String content, String docType, Long docId, String docNo) {
        if (username == null || username.isBlank()) {
            return;
        }
        SysMessage m = new SysMessage();
        m.setUsername(username);
        m.setLevel(level);
        m.setTitle(title);
        m.setContent(content);
        m.setDocType(docType);
        m.setDocId(docId);
        m.setDocNo(docNo);
        m.setReadFlag(0);
        m.setCreatedAt(LocalDateTime.now());
        mapper.insert(m);
    }

    /** 通知某角色下的所有人，exclude 里的账号（如发起人）不通知 */
    public int sendToRole(String roleCode, Set<String> exclude, String level, String title, String content, String docType, Long docId, String docNo) {
        Set<String> targets = new LinkedHashSet<>(mapper.usernamesOfRole(roleCode));
        if (exclude != null) {
            targets.removeAll(exclude);
        }
        targets.forEach(u -> send(u, level, title, content, docType, docId, docNo));
        return targets.size();
    }

    public Page<SysMessage> page(String username, long current, long size, boolean unreadOnly) {
        LambdaQueryWrapper<SysMessage> w = new LambdaQueryWrapper<SysMessage>().eq(SysMessage::getUsername, username)
                .orderByDesc(SysMessage::getId);
        if (unreadOnly) {
            w.eq(SysMessage::getReadFlag, 0);
        }
        return mapper.selectPage(new Page<>(current, Math.min(size, 100)), w);
    }

    public long unread(String username) {
        return mapper.selectCount(new LambdaQueryWrapper<SysMessage>().eq(SysMessage::getUsername, username).eq(SysMessage::getReadFlag, 0));
    }

    public void read(String username, Long id) {
        SysMessage m = mapper.selectById(id);
        if (m == null || !m.getUsername().equals(username)) {
            throw new BizException(404, "消息不存在");
        }
        m.setReadFlag(1);
        mapper.updateById(m);
    }

    public void readAll(String username) {
        mapper.update(null, new LambdaUpdateWrapper<SysMessage>().eq(SysMessage::getUsername, username)
                .eq(SysMessage::getReadFlag, 0).set(SysMessage::getReadFlag, 1));
    }

    public void clearRead(String username) {
        mapper.delete(new LambdaQueryWrapper<SysMessage>().eq(SysMessage::getUsername, username).eq(SysMessage::getReadFlag, 1));
    }
}
