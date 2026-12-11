package com.xuelian.edumate.dashboard;

import com.xuelian.edumate.analysis.MasteryService;
import com.xuelian.edumate.common.BizException;
import com.xuelian.edumate.common.CurrentUser;
import com.xuelian.edumate.common.PageResult;
import com.xuelian.edumate.common.Sql;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 学情预警（FR-T-04）：规则触发、去重、状态流转、通知与导出。 */
@Service
public class WarningService {

    private final Sql sql;

    public WarningService(Sql sql) {
        this.sql = sql;
    }

    public Map<String, Object> rule(long classId) {
        Map<String, Object> row = sql.row("SELECT * FROM warning_rule WHERE class_id = ?", classId);
        if (row == null) {
            row = new LinkedHashMap<>();
            row.put("classId", classId);
            row.put("masteryThreshold", 0.4);
            row.put("missingHomeworkCount", 2);
            row.put("updatedAt", null);
        }
        return row;
    }

    public Map<String, Object> saveRule(long classId, double masteryThreshold, int missingHomeworkCount) {
        if (masteryThreshold <= 0 || masteryThreshold >= 1) {
            throw BizException.badRequest("E-WARN-001", "掌握度阈值需在 0-1 之间");
        }
        if (missingHomeworkCount < 0 || missingHomeworkCount > 20) {
            throw BizException.badRequest("E-WARN-002", "未交作业次数阈值需在 0-20 之间");
        }
        Map<String, Object> existing = sql.row("SELECT id FROM warning_rule WHERE class_id = ?", classId);
        if (existing == null) {
            sql.update("INSERT INTO warning_rule(class_id, mastery_threshold, missing_homework_count, updated_at) VALUES (?,?,?,?)",
                    classId, masteryThreshold, missingHomeworkCount, LocalDateTime.now());
        } else {
            sql.update("UPDATE warning_rule SET mastery_threshold = ?, missing_homework_count = ?, updated_at = ? WHERE class_id = ?",
                    masteryThreshold, missingHomeworkCount, LocalDateTime.now(), classId);
        }
        return rule(classId);
    }

    @Transactional
    public Map<String, Object> generate(List<Long> classIds) {
        int created = 0;
        int scanned = 0;
        for (Long classId : classIds) {
            Map<String, Object> rule = rule(classId);
            double threshold = Sql.asDouble(rule.get("masteryThreshold"), 0.4);
            int missingThreshold = (int) Sql.asLong(rule.get("missingHomeworkCount"), 2);
            for (Map<String, Object> student : sql.rows("""
                    SELECT s.id, s.user_id FROM student s WHERE s.class_id = ?
                    """, classId)) {
                scanned++;
                long studentId = Sql.asLong(student.get("id"), 0);
                Map<String, Object> avgRow = sql.row("""
                        SELECT AVG(m.score) AS avg_score FROM mastery m JOIN knowledge_point k ON k.id = m.kp_id
                        WHERE m.student_id = ? AND k.course_id = (SELECT course_id FROM clazz WHERE id = ?)
                        """, studentId, classId);
                Double avg = avgRow == null || avgRow.get("avgScore") == null ? null : Sql.asDouble(avgRow.get("avgScore"), 0);
                long missing = sql.count("""
                        SELECT COUNT(*) FROM assignment a
                        WHERE a.class_id = ? AND a.due_at < ?
                          AND NOT EXISTS (SELECT 1 FROM submission s WHERE s.assignment_id = a.id
                                          AND s.student_id = ? AND s.status IN ('SUBMITTED','GRADED'))
                        """, classId, LocalDateTime.now(), studentId);
                String reason = null;
                String level = null;
                if (avg != null && avg < 0.3) {
                    level = "HIGH";
                    reason = "平均掌握度 " + fmt(avg) + "，低于 0.30，存在明显掉队风险";
                } else if (avg != null && avg < threshold) {
                    level = "MEDIUM";
                    reason = "平均掌握度 " + fmt(avg) + "，低于预警阈值 " + fmt(threshold);
                }
                if (missing >= Math.max(1, missingThreshold)) {
                    level = level == null ? "LOW" : level;
                    String missingReason = "已连续 " + missing + " 次作业未提交";
                    reason = reason == null ? missingReason : reason + "；" + missingReason;
                }
                if (reason == null) {
                    continue;
                }
                Map<String, Object> open = sql.row("""
                        SELECT id FROM academic_warning WHERE student_id = ? AND status <> 'RESOLVED'
                        ORDER BY created_at DESC LIMIT 1
                        """, studentId);
                if (open != null) {
                    continue;
                }
                long warningId = sql.insert("""
                        INSERT INTO academic_warning(student_id, class_id, level, reason, status, created_at)
                        VALUES (?,?,?,?, 'PENDING', ?)
                        """, studentId, classId, level, reason, LocalDateTime.now());
                created++;
                sql.insert("""
                        INSERT INTO notification(user_id, title, content, type, read_flag, created_at)
                        VALUES (?,?,?, 'WARNING', 0, ?)
                        """, Sql.asLong(student.get("userId"), 0), "学情预警提醒",
                        "系统检测到你的学习状态需要关注：" + reason + "。建议前往学习路径完成巩固练习。",
                        LocalDateTime.now());
                if (warningId <= 0) {
                    created--;
                }
            }
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("scanned", scanned);
        data.put("created", created);
        return data;
    }

    public PageResult list(List<Long> classIds, Long classId, String level, String status, int page, int size) {
        List<Long> scope = classId != null ? List.of(classId) : classIds;
        if (scope.isEmpty()) {
            return PageResult.empty(page, size);
        }
        StringBuilder where = new StringBuilder(" WHERE s.class_id IN (")
                .append(String.join(",", scope.stream().map(x -> "?").toList())).append(')');
        List<Object> args = new ArrayList<>(scope);
        if (level != null && !level.isBlank()) {
            where.append(" AND w.level = ?");
            args.add(level);
        }
        if (status != null && !status.isBlank()) {
            where.append(" AND w.status = ?");
            args.add(status);
        }
        return sql.page("""
                SELECT w.id, w.student_id, s.student_no, u.name AS student_name, w.class_id, c.name AS class_name,
                       w.level, w.reason, w.status, w.handled_at, w.note, w.created_at
                FROM academic_warning w JOIN student s ON s.id = w.student_id JOIN app_user u ON u.id = s.user_id
                JOIN clazz c ON c.id = w.class_id
                """ + where + " ORDER BY w.created_at DESC, w.id DESC",
                "SELECT COUNT(*) FROM academic_warning w JOIN student s ON s.id = w.student_id" + where,
                page, size, args.toArray());
    }

    public Map<String, Object> stats(List<Long> classIds) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("pending", 0);
        data.put("high", 0);
        data.put("medium", 0);
        data.put("low", 0);
        if (classIds.isEmpty()) {
            return data;
        }
        String in = String.join(",", classIds.stream().map(x -> "?").toList());
        for (Map<String, Object> row : sql.rows(
                "SELECT level, COUNT(*) AS cnt FROM academic_warning WHERE status = 'PENDING' AND class_id IN (" + in + ") GROUP BY level",
                classIds.toArray())) {
            data.put("pending", (int) Sql.asLong(data.get("pending"), 0) + (int) Sql.asLong(row.get("cnt"), 0));
            switch (String.valueOf(row.get("level"))) {
                case "HIGH" -> data.put("high", Sql.asLong(row.get("cnt"), 0));
                case "MEDIUM" -> data.put("medium", Sql.asLong(row.get("cnt"), 0));
                default -> data.put("low", Sql.asLong(row.get("cnt"), 0));
            }
        }
        return data;
    }

    public Map<String, Object> updateStatus(List<Long> classIds, long warningId, String status, String note) {
        if (!List.of("PENDING", "FOLLOWING", "CONTACTED", "RESOLVED").contains(status)) {
            throw BizException.badRequest("E-WARN-003", "预警状态非法");
        }
        Map<String, Object> row = sql.row("SELECT * FROM academic_warning WHERE id = ?", warningId);
        if (row == null) {
            throw BizException.notFound("E-WARN-004", "预警记录不存在");
        }
        if (!classIds.contains(Sql.asLong(row.get("classId"), 0))) {
            throw BizException.forbidden("无权处理该班级预警");
        }
        CurrentUser.User user = CurrentUser.require();
        sql.update("""
                UPDATE academic_warning SET status = ?, handled_by = ?, handled_at = ?, note = ? WHERE id = ?
                """, status, user.id(), LocalDateTime.now(), note == null ? "" : note, warningId);
        return Map.of("success", true, "status", status);
    }

    public List<Map<String, Object>> exportRows(List<Long> classIds, Long classId, String status) {
        if (classIds.isEmpty()) {
            return List.of();
        }
        List<Long> scope = classId != null ? List.of(classId) : classIds;
        String in = String.join(",", scope.stream().map(x -> "?").toList());
        List<Object> args = new ArrayList<>(scope);
        String where = " WHERE s.class_id IN (" + in + ")";
        if (status != null && !status.isBlank()) {
            where += " AND w.status = ?";
            args.add(status);
        }
        List<Map<String, Object>> rows = new ArrayList<>(sql.rows("""
                SELECT w.id, s.student_no, u.name AS student_name, c.name AS class_name, w.level, w.reason,
                       w.status, w.created_at
                FROM academic_warning w JOIN student s ON s.id = w.student_id JOIN app_user u ON u.id = s.user_id
                JOIN clazz c ON c.id = w.class_id
                """ + where + " ORDER BY w.created_at DESC", args.toArray()));
        rows.forEach(r -> r.put("level", switch (String.valueOf(r.get("level"))) {
            case "HIGH" -> "高";
            case "MEDIUM" -> "中";
            default -> "低";
        }));
        return rows;
    }

    private String fmt(double v) {
        return String.format("%.2f", v);
    }
}