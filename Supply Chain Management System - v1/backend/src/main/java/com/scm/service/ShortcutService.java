package com.scm.service;

import java.util.*;
import java.util.regex.Pattern;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 工作台“我的快捷方式”：每个用户自己的一组入口，保存在服务器上，换浏览器也在。 */
@Service
public class ShortcutService {
  static final int MAX = 12;
  private static final Pattern PATH = Pattern.compile("^/[a-z0-9\\-/]{1,60}$"), COLOR = Pattern.compile("^#[0-9a-fA-F]{6}$");
  private final JdbcTemplate db;
  public ShortcutService(JdbcTemplate db) { this.db = db; }

  public List<Map<String, Object>> list(long userId) {
    return db.queryForList("SELECT id,label,path,color FROM user_shortcut WHERE user_id=? ORDER BY sort_no,id", userId);
  }

  @Transactional
  public List<Map<String, Object>> replace(long userId, List<Map<String, Object>> items) {
    if (items == null) items = List.of();
    if (items.size() > MAX) throw new IllegalArgumentException("快捷方式最多 " + MAX + " 个");
    for (Map<String, Object> m : items) {
      String label = String.valueOf(m.getOrDefault("label", "")).strip(), path = String.valueOf(m.getOrDefault("path", "")).strip();
      if (label.isEmpty() || label.length() > 12) throw new IllegalArgumentException("快捷方式名称为 1 到 12 个字");
      if (!PATH.matcher(path).matches()) throw new IllegalArgumentException("快捷方式只能指向系统内的页面");
      Object color = m.get("color");
      if (color != null && !String.valueOf(color).isBlank() && !COLOR.matcher(String.valueOf(color)).matches()) throw new IllegalArgumentException("颜色格式不正确");
    }
    db.update("DELETE FROM user_shortcut WHERE user_id=?", userId);
    int i = 0;
    for (Map<String, Object> m : items) {
      Object color = m.get("color");
      db.update("INSERT INTO user_shortcut(user_id,label,path,color,sort_no) VALUES(?,?,?,?,?)", userId, String.valueOf(m.get("label")).strip(), String.valueOf(m.get("path")).strip(), color == null || String.valueOf(color).isBlank() ? null : String.valueOf(color), i++);
    }
    return list(userId);
  }
}
