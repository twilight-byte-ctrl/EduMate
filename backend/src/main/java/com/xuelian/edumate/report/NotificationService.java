package com.xuelian.edumate.report;

import com.xuelian.edumate.common.BizException;
import com.xuelian.edumate.common.PageResult;
import com.xuelian.edumate.common.Sql;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 学习提醒（FR-S-06）。 */
@Service
public class NotificationService {

    private final Sql sql;

    public NotificationService(Sql sql) {
        this.sql = sql;
    }

    public Map<String, Object> list(long userId, String type, int page, int size) {
        int p = Math.max(1, page);
        int s = Math.min(100, Math.max(1, size));
        String where = " WHERE user_id = ?";
        java.util.List<Object> args = new java.util.ArrayList<>();
        args.add(userId);
        if (type != null && !type.isBlank()) {
            where += " AND type = ?";
            args.add(type);
        }
        java.util.List<Object> pageArgs = new java.util.ArrayList<>(args);
        pageArgs.add(s);
        pageArgs.add((p - 1) * s);
        List<Map<String, Object>> items = sql.rows("SELECT * FROM notification" + where
                + " ORDER BY read_flag, id DESC LIMIT ? OFFSET ?", pageArgs.toArray());
        long total = sql.count("SELECT COUNT(*) FROM notification" + where, args.toArray());
        long unread = sql.count("SELECT COUNT(*) FROM notification WHERE user_id = ? AND read_flag = 0", userId);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("items", items);
        data.put("total", total);
        data.put("page", p);
        data.put("size", s);
        data.put("unread", unread);
        return data;
    }

    public Map<String, Object> markRead(long userId, long id) {
        int updated = sql.update("UPDATE notification SET read_flag = 1 WHERE id = ? AND user_id = ?", id, userId);
        if (updated == 0) {
            throw BizException.notFound("E-NOTIFY-001", "提醒不存在");
        }
        return Map.of("id", id, "read", true);
    }

    public Map<String, Object> markAllRead(long userId) {
        int updated = sql.update("UPDATE notification SET read_flag = 1 WHERE user_id = ? AND read_flag = 0", userId);
        return Map.of("updated", updated);
    }

    public long create(long userId, String title, String content, String type) {
        return sql.insert("""
                INSERT INTO notification(user_id, title, content, type, read_flag, created_at)
                VALUES (?,?,?,?,0,?)
                """, userId, title, content, type == null ? "REMIND" : type, LocalDateTime.now());
    }
}