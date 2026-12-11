package com.xuelian.edumate.meta;

import com.xuelian.edumate.common.BizException;
import com.xuelian.edumate.common.CurrentUser;
import com.xuelian.edumate.common.ErrorCodes;
import com.xuelian.edumate.common.Sql;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class MetaService {

    private final Sql sql;

    public MetaService(Sql sql) {
        this.sql = sql;
    }

    public List<Map<String, Object>> courses() {
        return sql.rows("""
                SELECT c.id, c.code, c.name, c.term, c.description, c.status,
                       (SELECT COUNT(*) FROM clazz x WHERE x.course_id = c.id) AS class_count,
                       (SELECT COUNT(*) FROM knowledge_point k WHERE k.course_id = c.id) AS kp_count,
                       (SELECT COUNT(*) FROM exercise e WHERE e.course_id = c.id AND e.status = 'PUBLISHED') AS exercise_count
                FROM course c
                ORDER BY c.id
                """);
    }

    public List<Map<String, Object>> classes() {
        CurrentUser.User user = CurrentUser.require();
        String sqlText = """
                SELECT c.id, c.code, c.name, c.grade, c.course_id, co.name AS course_name,
                       (SELECT COUNT(*) FROM student s WHERE s.class_id = c.id AND s.status = 'ACTIVE') AS student_count
                FROM clazz c JOIN course co ON co.id = c.course_id
                """;
        return switch (user.role()) {
            case "STUDENT" -> sql.rows(sqlText + " WHERE c.id = (SELECT class_id FROM student WHERE user_id = ?) ORDER BY c.id", user.id());
            case "TEACHER" -> sql.rows(sqlText + """
                     WHERE c.id IN (SELECT class_id FROM class_teacher WHERE teacher_id = (SELECT id FROM teacher WHERE user_id = ?))
                     ORDER BY c.id
                    """, user.id());
            default -> sql.rows(sqlText + " ORDER BY c.id");
        };
    }

    public List<Map<String, Object>> knowledgePoints(Long courseId, Long studentId) {
        // courseId 为空（前端尚未确定课程）时返回全部知识点，避免 400
        boolean all = courseId == null || courseId <= 0;
        List<Map<String, Object>> rows = all
                ? sql.rows("SELECT * FROM knowledge_point ORDER BY course_id, id")
                : sql.rows("SELECT * FROM knowledge_point WHERE course_id = ? ORDER BY id", courseId);
        Map<Long, Integer> exerciseCounts = new LinkedHashMap<>();
        List<Map<String, Object>> exercises = all
                ? sql.rows("SELECT kp_ids FROM exercise WHERE status = 'PUBLISHED'")
                : sql.rows("SELECT kp_ids FROM exercise WHERE course_id = ? AND status = 'PUBLISHED'", courseId);
        for (Map<String, Object> ex : exercises) {
            for (Long kpId : parseIds(String.valueOf(ex.get("kpIds")))) {
                exerciseCounts.merge(kpId, 1, Integer::sum);
            }
        }
        Map<Long, Double> mastery = new LinkedHashMap<>();
        if (studentId != null) {
            sql.rows("SELECT kp_id, score FROM mastery WHERE student_id = ?", studentId)
                    .forEach(r -> mastery.put(Sql.asLong(r.get("kpId"), 0), Sql.asDouble(r.get("score"), 0)));
        }
        List<Map<String, Object>> result = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            Map<String, Object> item = new LinkedHashMap<>(row);
            item.put("prevIds", parseIds(String.valueOf(row.getOrDefault("prevIds", ""))));
            long id = Sql.asLong(row.get("id"), 0);
            item.put("exerciseCount", exerciseCounts.getOrDefault(id, 0));
            item.put("mastery", mastery.get(id));
            item.put("masteryLevel", masteryLevel(mastery.get(id)));
            result.add(item);
        }
        return result;
    }

    public Map<String, Object> enums() {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("roles", List.of(Map.of("value", "STUDENT", "label", "学生"),
                Map.of("value", "TEACHER", "label", "教师"),
                Map.of("value", "ADMIN", "label", "管理员")));
        data.put("questionTypes", List.of(
                Map.of("value", "SINGLE", "label", "单选题"),
                Map.of("value", "MULTIPLE", "label", "多选题"),
                Map.of("value", "FILL", "label", "填空题"),
                Map.of("value", "JUDGE", "label", "判断题")));
        data.put("errorTags", List.of(
                Map.of("value", "CONCEPT", "label", "概念不清"),
                Map.of("value", "CALCULATION", "label", "计算失误"),
                Map.of("value", "CARELESS", "label", "审题粗心"),
                Map.of("value", "METHOD", "label", "方法不当"),
                Map.of("value", "UNKNOWN", "label", "未标注")));
        data.put("warningLevels", List.of(
                Map.of("value", "HIGH", "label", "高"),
                Map.of("value", "MEDIUM", "label", "中"),
                Map.of("value", "LOW", "label", "低")));
        data.put("warningStatuses", List.of(
                Map.of("value", "PENDING", "label", "待处理"),
                Map.of("value", "FOLLOWING", "label", "已关注"),
                Map.of("value", "CONTACTED", "label", "已联系"),
                Map.of("value", "RESOLVED", "label", "已解除")));
        data.put("strategies", List.of(
                Map.of("value", "CF", "label", "协同过滤"),
                Map.of("value", "CONTENT", "label", "内容相似"),
                Map.of("value", "POPULAR", "label", "班级热门"),
                Map.of("value", "WEAK", "label", "薄弱优先")));
        data.put("difficultyLevels", List.of(
                Map.of("value", 0.3, "label", "基础"),
                Map.of("value", 0.6, "label", "提升"),
                Map.of("value", 0.85, "label", "拓展")));
        return data;
    }

    /** 当前登录用户可访问的班级 ID 列表（管理端返回全部）。 */
    public List<Long> classIdsOf(long userId) {
        CurrentUser.User user = CurrentUser.get();
        if (user == null) {
            return List.of();
        }
        return switch (user.role()) {
            case "ADMIN" -> sql.rows("SELECT id FROM clazz").stream()
                    .map(r -> Sql.asLong(r.get("id"), 0)).toList();
            case "TEACHER" -> {
                Map<String, Object> t = sql.row("SELECT id FROM teacher WHERE user_id = ?", userId);
                if (t == null) {
                    yield List.of();
                }
                long teacherId = Sql.asLong(t.get("id"), 0);
                yield sql.rows("""
                        SELECT id FROM clazz WHERE teacher_id = ?
                        UNION SELECT class_id FROM class_teacher WHERE teacher_id = ?
                        """, teacherId, teacherId).stream().map(r -> Sql.asLong(r.get("id"), 0)).toList();
            }
            case "STUDENT" -> sql.rows("""
                    SELECT s.class_id FROM student s WHERE s.user_id = ?
                    """, userId).stream().map(r -> Sql.asLong(r.get("classId"), 0)).toList();
            default -> List.of();
        };
    }

    public String masteryLevel(Double score) {
        if (score == null) {
            return "UNKNOWN";
        }
        if (score < 0.4) {
            return "WEAK";
        }
        return score < 0.6 ? "LEARNING" : "MASTERED";
    }

    public static List<Long> parseIds(String ids) {
        List<Long> result = new ArrayList<>();
        if (ids == null || ids.isBlank()) {
            return result;
        }
        for (String part : ids.replace("[", "").replace("]", "").split(",|;")) {
            String trimmed = part.trim();
            if (!trimmed.isEmpty()) {
                try {
                    result.add(Long.parseLong(trimmed));
                } catch (NumberFormatException ignored) {
                    // 忽略脏数据
                }
            }
        }
        return result;
    }

    public Map<String, Object> studentOfUser(long userId) {
        Map<String, Object> st = sql.row("""
                SELECT s.*, c.name AS class_name, c.id AS class_id, co.id AS course_id, co.name AS course_name
                FROM student s LEFT JOIN clazz c ON c.id = s.class_id LEFT JOIN course co ON co.id = c.course_id
                WHERE s.user_id = ?
                """, userId);
        if (st == null) {
            throw BizException.forbidden("当前账号未关联学生信息");
        }
        return st;
    }

    public Map<String, Object> teacherOfUser(long userId) {
        Map<String, Object> t = sql.row("SELECT * FROM teacher WHERE user_id = ?", userId);
        if (t == null) {
            throw BizException.forbidden("当前账号未关联教师信息");
        }
        return t;
    }

    public Map<String, Object> exerciseBrief(long exerciseId) {
        Map<String, Object> ex = sql.row("""
                SELECT e.*, c.name AS course_name FROM exercise e JOIN course c ON c.id = e.course_id WHERE e.id = ?
                """, exerciseId);
        if (ex == null) {
            throw BizException.notFound(ErrorCodes.EXERCISE_NOT_FOUND, "题目不存在");
        }
        ex.put("kpIds", parseIds(String.valueOf(ex.get("kpIds"))));
        return ex;
    }
}