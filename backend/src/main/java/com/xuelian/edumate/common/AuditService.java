package com.xuelian.edumate.common;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Service;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.time.LocalDateTime;

/** 审计日志（管理员端可检索，保留 180 天）。 */
@Service
public class AuditService {

    private final Sql sql;

    public AuditService(Sql sql) {
        this.sql = sql;
    }

    public void log(String action, String target, String detail) {
        CurrentUser.User user = CurrentUser.get();
        String ip = clientIp();
        sql.update("""
                INSERT INTO audit_log(user_id, username, role, action, target, detail, ip, created_at)
                VALUES (?,?,?,?,?,?,?,?)
                """,
                user == null ? null : user.id(),
                user == null ? "anonymous" : user.username(),
                user == null ? null : user.role(),
                action,
                target,
                truncate(detail),
                ip,
                LocalDateTime.now());
    }

    private static String clientIp() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs) {
            HttpServletRequest request = attrs.getRequest();
            String forwarded = request.getHeader("X-Forwarded-For");
            if (forwarded != null && !forwarded.isBlank()) {
                return forwarded.split(",")[0].trim();
            }
            return request.getRemoteAddr();
        }
        return "system";
    }

    private static String truncate(String text) {
        if (text == null) {
            return null;
        }
        return text.length() > 950 ? text.substring(0, 950) + "..." : text;
    }
}