package com.xuelian.edumate.analysis;

import com.xuelian.edumate.common.ErrorCodes;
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

/** 学生画像（FR-S-01）：基础信息、指标、趋势、知识点分组、错因聚合。 */
@Service
public class ProfileService {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("MM-dd");
    private static final Map<String, String> TAG_LABELS = Map.of(
            "CONCEPT", "概念不清", "CALCULATION", "计算失误", "CARELESS", "审题粗心",
            "METHOD", "方法不当", "UNKNOWN", "未标注");

    private final Sql sql;
    private final MetaService meta;
    private final MasteryService mastery;

    public ProfileService(Sql sql, MetaService meta, MasteryService mastery) {
        this.sql = sql;
        this.meta = meta;
        this.mastery = mastery;
    }

    public Map<String, Object> profile(long studentId) {
        Map<String, Object> student = sql.row("""
                SELECT s.id, s.student_no, s.class_id, c.grade, u.name, c.name AS class_name, c.course_id,
                       co.name AS course_name
                FROM student s JOIN app_user u ON u.id = s.user_id
                LEFT JOIN clazz c ON c.id = s.class_id LEFT JOIN course co ON co.id = c.course_id
                WHERE s.id = ?
                """, studentId);
        if (student == null) {
            throw BizException.notFound(ErrorCodes.PROF_INVALID, "学生不存在");
        }
        long courseId = Sql.asLong(student.get("courseId"), 0);
        long classId = Sql.asLong(student.get("classId"), 0);

        List<Map<String, Object>> kps = meta.knowledgePoints(courseId, studentId);
        Map<Long, Map<String, Object>> masteryRows = mastery.masteryOf(studentId);

        List<Map<String, Object>> answers = sql.rows("""
                SELECT a.*, e.kp_ids, e.title AS exercise_title, e.type AS exercise_type
                FROM answer_record a JOIN exercise e ON e.id = a.exercise_id
                WHERE a.student_id = ? AND a.valid_flag = 1
                ORDER BY a.submitted_at
                """, studentId);

        // 错题与错因按知识点归集
        Map<Long, Integer> errorCount = new LinkedHashMap<>();
        Map<Long, Map<String, Integer>> tagCountByKp = new LinkedHashMap<>();
        Map<Long, LocalDateTime> lastAt = new LinkedHashMap<>();
        Map<String, Integer> tags = new LinkedHashMap<>();
        int totalAnswers = 0;
        int correctCount = 0;
        long studySeconds = 0;
        java.util.Set<LocalDate> days = new java.util.HashSet<>();
        Map<LocalDate, int[]> daily = new LinkedHashMap<>();
        for (Map<String, Object> a : answers) {
            totalAnswers++;
            boolean correct = Sql.asLong(a.get("isCorrect"), 0) == 1;
            if (correct) {
                correctCount++;
            }
            studySeconds += Sql.asLong(a.get("durationSec"), 0);
            LocalDateTime at = (LocalDateTime) a.get("submittedAt");
            if (at != null) {
                days.add(at.toLocalDate());
                int[] d = daily.computeIfAbsent(at.toLocalDate(), k -> new int[2]);
                d[0]++;
                if (correct) {
                    d[1]++;
                }
            }
            if (correct) {
                continue;
            }
            String tag = String.valueOf(a.getOrDefault("errorTag", "UNKNOWN"));
            tags.merge("UNKNOWN".equals(tag) ? "UNKNOWN" : tag, 1, Integer::sum);
            for (Long kpId : MetaService.parseIds(String.valueOf(a.get("kpIds")))) {
                errorCount.merge(kpId, 1, Integer::sum);
                tagCountByKp.computeIfAbsent(kpId, k -> new LinkedHashMap<>()).merge(tag, 1, Integer::sum);
                if (at != null) {
                    lastAt.merge(kpId, at, (x, y) -> x.isAfter(y) ? x : y);
                }
            }
        }

        // 知识点分组
        List<Map<String, Object>> groups = new ArrayList<>();
        List<Double> scored = new ArrayList<>();
        for (Map<String, Object> kp : kps) {
            long kpId = Sql.asLong(kp.get("id"), 0);
            Map<String, Object> m = masteryRows.get(kpId);
            Double score = m == null ? null : Sql.asDouble(m.get("score"), 0);
            int attempts = m == null ? 0 : (int) Sql.asLong(m.get("attempts"), 0);
            int correct = m == null ? 0 : (int) Sql.asLong(m.get("correctCount"), 0);
            Map<String, Object> group = new LinkedHashMap<>();
            group.put("kpId", kpId);
            group.put("code", kp.get("code"));
            group.put("name", kp.get("name"));
            group.put("score", score == null ? null : MasteryService.round(score));
            group.put("status", status(score));
            group.put("attempts", attempts);
            group.put("correct", correct);
            group.put("accuracy", attempts == 0 ? null : Math.round(correct * 1000.0 / attempts) / 1000.0);
            group.put("lastAt", lastAt.get(kpId));
            List<Map<String, Object>> kpTags = new ArrayList<>();
            Map<String, Integer> tc = tagCountByKp.getOrDefault(kpId, Map.of());
            tc.entrySet().stream().sorted(Map.Entry.<String, Integer>comparingByValue().reversed()).forEach(e -> {
                Map<String, Object> t = new LinkedHashMap<>();
                t.put("tag", e.getKey());
                t.put("label", TAG_LABELS.getOrDefault(e.getKey(), e.getKey()));
                t.put("count", e.getValue());
                kpTags.add(t);
            });
            group.put("errorTags", kpTags);
            groups.add(group);
            if (score != null) {
                scored.add(score);
            }
        }

        Map<String, Object> summary = new LinkedHashMap<>();
        double avg = scored.stream().mapToDouble(Double::doubleValue).average().orElse(0);
        summary.put("avgMastery", MasteryService.round(avg));
        summary.put("evaluatedKp", scored.size());
        summary.put("totalKp", kps.size());
        summary.put("correctRate", totalAnswers == 0 ? 0 : Math.round(correctCount * 1000.0 / totalAnswers) / 1000.0);
        summary.put("totalAnswers", totalAnswers);
        summary.put("studyMinutes", Math.round(studySeconds / 60.0));
        summary.put("studyDays", days.size());
        summary.put("weakCount", scored.stream().filter(s -> s < 0.4).count());
        summary.put("rank", rank(studentId, classId, courseId));
        summary.put("classSize", sql.count("SELECT COUNT(*) FROM student WHERE class_id = ?", classId));
        summary.put("warning", warningLevel(avg));

        // 14 天趋势（掌握度为累计正确率的贝叶斯平滑，与知识点递推口径近似）
        List<Map<String, Object>> trend = new ArrayList<>();
        LocalDate today = LocalDate.now();
        for (int i = 13; i >= 0; i--) {
            LocalDate day = today.minusDays(i);
            int[] d = daily.getOrDefault(day, new int[0]);
            long upTo = answers.stream().filter(a -> a.get("submittedAt") != null
                    && !((LocalDateTime) a.get("submittedAt")).toLocalDate().isAfter(day)).count();
            long upCorrect = answers.stream().filter(a -> a.get("submittedAt") != null
                    && !((LocalDateTime) a.get("submittedAt")).toLocalDate().isAfter(day)
                    && Sql.asLong(a.get("isCorrect"), 0) == 1).count();
            Map<String, Object> point = new LinkedHashMap<>();
            point.put("date", DAY.format(day));
            point.put("mastery", MasteryService.round((0.5 * 5 + upCorrect) / (5 + upTo)));
            point.put("answers", d.length == 0 ? 0 : d[0]);
            trend.add(point);
        }

        List<Map<String, Object>> errorTags = new ArrayList<>();
        int tagTotal = tags.values().stream().mapToInt(Integer::intValue).sum();
        tags.entrySet().stream().sorted(Map.Entry.<String, Integer>comparingByValue().reversed()).forEach(e -> {
            Map<String, Object> t = new LinkedHashMap<>();
            t.put("tag", e.getKey());
            t.put("label", TAG_LABELS.getOrDefault(e.getKey(), e.getKey()));
            t.put("count", e.getValue());
            t.put("share", tagTotal == 0 ? 0 : Math.round(e.getValue() * 1000.0 / tagTotal) / 1000.0);
            errorTags.add(t);
        });

        Map<String, Object> data = new LinkedHashMap<>();
        Map<String, Object> identity = new LinkedHashMap<>();
        identity.put("studentId", studentId);
        identity.put("studentNo", student.get("studentNo"));
        identity.put("name", student.get("name"));
        identity.put("className", student.get("className"));
        identity.put("courseName", student.get("courseName"));
        identity.put("grade", student.get("grade"));
        data.put("student", identity);
        data.put("summary", summary);
        data.put("trend", trend);
        data.put("groups", groups);
        data.put("errorTags", errorTags);
        return data;
    }

    public long rank(long studentId, long classId, long courseId) {
        List<Map<String, Object>> rows = sql.rows("""
                SELECT s.id AS student_id, AVG(m.score) AS avg_score
                FROM student s JOIN mastery m ON m.student_id = s.id
                JOIN knowledge_point k ON k.id = m.kp_id
                WHERE s.class_id = ? AND k.course_id = ?
                GROUP BY s.id
                """, classId, courseId);
        List<Map<String, Object>> sorted = new ArrayList<>(rows);
        sorted.sort(Comparator.comparingDouble((Map<String, Object> r) -> Sql.asDouble(r.get("avgScore"), 0)).reversed());
        for (int i = 0; i < sorted.size(); i++) {
            if (Sql.asLong(sorted.get(i).get("studentId"), 0) == studentId) {
                return i + 1;
            }
        }
        return sorted.size() + 1;
    }

    public static String status(Double score) {
        if (score == null) {
            return "UNASSESSED";
        }
        if (score < 0.4) {
            return "WEAK";
        }
        if (score < 0.6) {
            return "BASIC";
        }
        return score < 0.85 ? "PROFICIENT" : "MASTERED";
    }

    private String warningLevel(double avg) {
        if (avg <= 0) {
            return null;
        }
        return avg < 0.4 ? "HIGH" : "LOW";
    }

    public Map<String, Object> identity(long studentId) {
        return sql.row("""
                SELECT s.id AS student_id, s.student_no, u.name, c.name AS class_name
                FROM student s JOIN app_user u ON u.id = s.user_id LEFT JOIN clazz c ON c.id = s.class_id
                WHERE s.id = ?
                """, studentId);
    }
}