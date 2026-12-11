package com.xuelian.edumate.dashboard;

import com.xuelian.edumate.analysis.MasteryService;
import com.xuelian.edumate.analysis.ProfileService;
import com.xuelian.edumate.common.BizException;
import com.xuelian.edumate.common.Sql;
import com.xuelian.edumate.meta.MetaService;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 教师工作台（FR-T-02/03）：班级掌握度概览、分布、薄弱知识点、知识点下钻、学生明细。 */
@Service
public class DashboardService {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("MM-dd");

    private final Sql sql;
    private final MetaService meta;
    private final ProfileService profileService;

    public DashboardService(Sql sql, MetaService meta, ProfileService profileService) {
        this.sql = sql;
        this.meta = meta;
        this.profileService = profileService;
    }

    public Map<String, Object> dashboard(long classId) {
        Map<String, Object> clazz = sql.row("""
                SELECT c.id, c.name, c.code, c.course_id, co.name AS course_name FROM clazz c
                JOIN course co ON co.id = c.course_id WHERE c.id = ?
                """, classId);
        if (clazz == null) {
            throw BizException.notFound("E-DASH-001", "班级不存在");
        }
        long courseId = Sql.asLong(clazz.get("courseId"), 0);
        long studentCount = sql.count("SELECT COUNT(*) FROM student WHERE class_id = ?", classId);
        Integer evaluated = (int) sql.count("""
                SELECT COUNT(DISTINCT m.student_id) FROM mastery m JOIN student s ON s.id = m.student_id
                WHERE s.class_id = ?
                """, classId);
        List<Map<String, Object>> masteryRows = sql.rows("""
                SELECT m.score FROM mastery m JOIN student s ON s.id = m.student_id
                JOIN knowledge_point k ON k.id = m.kp_id WHERE s.class_id = ? AND k.course_id = ?
                """, classId, courseId);
        double avg = masteryRows.stream().mapToDouble(r -> Sql.asDouble(r.get("score"), 0)).average().orElse(0);
        List<Double> scores = new ArrayList<>(masteryRows.stream().map(r -> Sql.asDouble(r.get("score"), 0)).toList());
        scores.sort(Double::compareTo);
        double median = scores.isEmpty() ? 0 : scores.size() % 2 == 1 ? scores.get(scores.size() / 2)
                : (scores.get(scores.size() / 2 - 1) + scores.get(scores.size() / 2)) / 2;
        long weekAnswers = sql.count("""
                SELECT COUNT(*) FROM answer_record a JOIN student s ON s.id = a.student_id
                WHERE s.class_id = ? AND a.submitted_at >= ?
                """, classId, LocalDateTime.now().minusDays(7));
        long activeStudents = sql.count("""
                SELECT COUNT(DISTINCT a.student_id) FROM answer_record a JOIN student s ON s.id = a.student_id
                WHERE s.class_id = ? AND a.submitted_at >= ?
                """, classId, LocalDateTime.now().minusDays(7));

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("studentCount", studentCount);
        summary.put("evaluatedCount", evaluated);
        summary.put("avgMastery", MasteryService.round(avg));
        summary.put("medianMastery", MasteryService.round(median));
        summary.put("activeRate", studentCount == 0 ? 0 : Math.round(activeStudents * 1000.0 / studentCount) / 1000.0);
        summary.put("weekAnswers", weekAnswers);
        summary.put("dataSufficient", studentCount > 0 && evaluated >= 1 && avg > 0);
        Object lastEtl = sql.scalar("SELECT MAX(created_at) FROM data_quality", Object.class);
        summary.put("lastEtlAt", lastEtl instanceof java.sql.Timestamp ts ? ts.toLocalDateTime() : lastEtl);

        Map<String, Object> data = new LinkedHashMap<>();
        Map<String, Object> classView = new LinkedHashMap<>();
        classView.put("classId", classId);
        classView.put("className", clazz.get("name"));
        classView.put("courseName", clazz.get("courseName"));
        data.put("class", classView);
        data.put("summary", summary);
        data.put("distribution", distribution(scores));
        data.put("weakKps", weakKps(classId, courseId, 5));
        data.put("trend", trend(classId, 14));
        data.put("dataQuality", sql.row("SELECT * FROM data_quality ORDER BY created_at DESC LIMIT 1"));
        return data;
    }

    private List<Map<String, Object>> distribution(List<Double> scores) {
        String[] labels = {"0-0.2", "0.2-0.4", "0.4-0.6", "0.6-0.8", "0.8-0.9", "0.9-1.0"};
        int[] buckets = new int[labels.length];
        for (double score : scores) {
            int idx = score < 0.2 ? 0 : score < 0.4 ? 1 : score < 0.6 ? 2 : score < 0.8 ? 3 : score < 0.9 ? 4 : 5;
            buckets[idx]++;
        }
        List<Map<String, Object>> result = new ArrayList<>();
        for (int i = 0; i < labels.length; i++) {
            result.add(Map.of("bucket", labels[i], "count", buckets[i]));
        }
        return result;
    }

    public List<Map<String, Object>> weakKps(long classId, long courseId, int limit) {
        List<Map<String, Object>> kps = meta.knowledgePoints(courseId, null);
        List<Map<String, Object>> result = new ArrayList<>();
        for (Map<String, Object> kp : kps) {
            long kpId = Sql.asLong(kp.get("id"), 0);
            List<Map<String, Object>> rows = sql.rows("""
                    SELECT m.score FROM mastery m JOIN student s ON s.id = m.student_id
                    WHERE s.class_id = ? AND m.kp_id = ?
                    """, classId, kpId);
            if (rows.isEmpty()) {
                continue;
            }
            double avg = rows.stream().mapToDouble(r -> Sql.asDouble(r.get("score"), 0)).average().orElse(0);
            long unmastered = rows.stream().filter(r -> Sql.asDouble(r.get("score"), 0) < 0.6).count();
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("kpId", kpId);
            item.put("code", kp.get("code"));
            item.put("name", kp.get("name"));
            item.put("avgMastery", MasteryService.round(avg));
            item.put("evaluated", rows.size());
            item.put("unmasteredCount", unmastered);
            item.put("weakRatio", Math.round(unmastered * 1000.0 / rows.size()) / 1000.0);
            result.add(item);
        }
        result.sort(Comparator.comparingDouble((Map<String, Object> r) -> Sql.asDouble(r.get("avgMastery"), 0)));
        return result.subList(0, Math.min(limit, result.size()));
    }

    public List<Map<String, Object>> trend(long classId, int days) {
        List<Map<String, Object>> result = new ArrayList<>();
        for (int i = days - 1; i >= 0; i--) {
            LocalDate day = LocalDate.now().minusDays(i);
            Map<String, Object> row = sql.row("""
                    SELECT AVG(a.is_correct) AS rate, COUNT(*) AS answers
                    FROM answer_record a JOIN student s ON s.id = a.student_id
                    WHERE s.class_id = ? AND a.valid_flag = 1 AND CAST(a.submitted_at AS DATE) = ?
                    """, classId, day);
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("date", DAY.format(day));
            item.put("avgMastery", row == null || row.get("rate") == null ? null
                    : MasteryService.round(Sql.asDouble(row.get("rate"), 0)));
            item.put("answers", row == null ? 0 : Sql.asLong(row.get("answers"), 0));
            result.add(item);
        }
        return result;
    }

    public Map<String, Object> knowledgePoints(long classId) {
        Map<String, Object> clazz = sql.row("SELECT course_id FROM clazz WHERE id = ?", classId);
        long courseId = clazz == null ? 0 : Sql.asLong(clazz.get("courseId"), 0);
        List<Map<String, Object>> items = weakKps(classId, courseId, 100);
        return Map.of("items", items, "classId", classId);
    }

    public List<Map<String, Object>> students(long classId, Long kpId) {
        List<Map<String, Object>> rows = sql.rows("""
                SELECT s.id, s.student_no, u.name, u.id AS user_id,
                       (SELECT AVG(m.score) FROM mastery m JOIN knowledge_point k ON k.id = m.kp_id
                        WHERE m.student_id = s.id AND k.course_id = c.course_id) AS avg_mastery,
                       (SELECT MAX(a.submitted_at) FROM answer_record a WHERE a.student_id = s.id) AS last_active,
                       (SELECT COUNT(*) FROM answer_record a WHERE a.student_id = s.id) AS answers
                FROM student s JOIN app_user u ON u.id = s.user_id JOIN clazz c ON c.id = s.class_id
                WHERE s.class_id = ?
                """, classId);
        List<Map<String, Object>> result = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            long studentId = Sql.asLong(row.get("id"), 0);
            Double value = row.get("avgMastery") == null ? null : Sql.asDouble(row.get("avgMastery"), 0);
            if (kpId != null) {
                Map<String, Object> kp = sql.row("SELECT score FROM mastery WHERE student_id = ? AND kp_id = ?", studentId, kpId);
                value = kp == null ? null : Sql.asDouble(kp.get("score"), 0);
            }
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("studentId", studentId);
            item.put("studentNo", row.get("studentNo"));
            item.put("name", row.get("name"));
            item.put("avgMastery", value == null ? null : MasteryService.round(value));
            item.put("level", value == null ? "UNKNOWN" : value < 0.4 ? "HIGH" : value < 0.6 ? "MEDIUM" : "LOW");
            item.put("answers", row.get("answers"));
            item.put("lastActive", row.get("lastActive"));
            item.put("warning", latestWarning(studentId));
            result.add(item);
        }
        if (kpId != null) {
            result.sort(Comparator.comparingDouble((Map<String, Object> r) ->
                    r.get("avgMastery") == null ? 2 : Sql.asDouble(r.get("avgMastery"), 2)));
        } else {
            result.sort(Comparator.comparingDouble((Map<String, Object> r) ->
                    r.get("avgMastery") == null ? 2 : Sql.asDouble(r.get("avgMastery"), 2)));
        }
        return result;
    }

    private Map<String, Object> latestWarning(long studentId) {
        return sql.row("""
                SELECT id, level, reason, status, created_at FROM academic_warning
                WHERE student_id = ? AND status <> 'RESOLVED' ORDER BY created_at DESC LIMIT 1
                """, studentId);
    }

    public Map<String, Object> studentDetail(long classId, long studentId) {
        Map<String, Object> profile = profileService.profile(studentId);
        List<Map<String, Object>> answers = sql.rows("""
                SELECT a.id, a.exercise_id, a.is_correct, a.answer_text, a.submitted_at, a.error_tag,
                       e.title, e.type FROM answer_record a JOIN exercise e ON e.id = a.exercise_id
                WHERE a.student_id = ? AND a.valid_flag = 1 ORDER BY a.submitted_at DESC LIMIT 10
                """, studentId);
        List<Map<String, Object>> warnings = sql.rows("""
                SELECT * FROM academic_warning WHERE student_id = ? ORDER BY created_at DESC LIMIT 5
                """, studentId);
        Map<String, Object> data = new LinkedHashMap<>(profile);
        data.put("recentAnswers", answers);
        data.put("warnings", warnings);
        return data;
    }
}