package com.xuelian.edumate.report;

import com.xuelian.edumate.common.Sql;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 学习周报（FR-S-05）：近 7 日学习行为、掌握度变化与建议。 */
@Service
public class ReportService {

    private final Sql sql;

    public ReportService(Sql sql) {
        this.sql = sql;
    }

    public Map<String, Object> weekly(long studentId) {
        return report(studentId, 7);
    }

    public Map<String, Object> monthly(long studentId) {
        return report(studentId, 30);
    }

    public Map<String, Object> report(long studentId, int days) {
        Map<String, Object> student = sql.row("""
                SELECT s.id, s.name, s.class_id, s.student_no, c.name AS class_name, c.course_id, co.name AS course_name
                FROM student s LEFT JOIN clazz c ON c.id = s.class_id LEFT JOIN course co ON co.id = c.course_id
                WHERE s.id = ?
                """, studentId);
        List<Map<String, Object>> answers = sql.rows("""
                SELECT a.is_correct, a.submitted_at FROM answer_record a
                WHERE a.student_id = ? AND a.valid_flag = 1 AND a.submitted_at >= ?
                """, studentId, java.time.LocalDateTime.now().minusDays(days));
        int total = answers.size();
        int correct = (int) answers.stream().filter(r -> Sql.asLong(r.get("isCorrect"), 0) == 1).count();
        long studySec = sql.count("SELECT COALESCE(SUM(duration_sec),0) FROM learning_activity WHERE student_id = ? AND occurred_at >= ?",
                studentId, java.time.LocalDateTime.now().minusDays(days));
        List<Map<String, Object>> activityDays = sql.rows("""
                SELECT DISTINCT CAST(occurred_at AS DATE) AS active_date FROM learning_activity
                WHERE student_id = ? AND occurred_at >= ?
                """, studentId, java.time.LocalDateTime.now().minusDays(days));

        Map<String, int[]> byDay = new LinkedHashMap<>();
        for (Map<String, Object> row : answers) {
            String day = String.valueOf(row.get("submittedAt")).substring(0, 10);
            int[] bucket = byDay.computeIfAbsent(day, k -> new int[2]);
            bucket[0]++;
            if (Sql.asLong(row.get("isCorrect"), 0) == 1) {
                bucket[1]++;
            }
        }
        List<Map<String, Object>> daily = new ArrayList<>();
        for (Map.Entry<String, int[]> e : byDay.entrySet()) {
            daily.add(Map.of("date", e.getKey(), "answers", e.getValue()[0], "correct", e.getValue()[1],
                    "accuracy", e.getValue()[0] == 0 ? 0 : Math.round(e.getValue()[1] * 1000.0 / e.getValue()[0]) / 1000.0));
        }

        List<Map<String, Object>> weak = sql.rows("""
                SELECT m.kp_id, k.name AS kp_name, m.score, m.attempts, m.correct_count
                FROM mastery m JOIN knowledge_point k ON k.id = m.kp_id
                WHERE m.student_id = ? ORDER BY m.score ASC LIMIT 3
                """, studentId);
        List<Map<String, Object>> weakList = new ArrayList<>();
        for (Map<String, Object> w : weak) {
            weakList.add(Map.of("kpId", w.get("kpId"), "kpName", w.get("kpName"), "score", w.get("score"),
                    "attempts", w.get("attempts"), "correct", w.get("correctCount")));
        }

        Double avg = sql.scalar("""
                SELECT AVG(m.score) FROM mastery m JOIN knowledge_point k ON k.id = m.kp_id
                WHERE m.student_id = ? AND k.course_id = ?
                """, Double.class, studentId, student == null ? 0 : student.get("courseId"));
        Double classAvg = sql.scalar("""
                SELECT AVG(m.score) FROM mastery m JOIN student s ON s.id = m.student_id
                JOIN knowledge_point k ON k.id = m.kp_id
                WHERE s.class_id = ? AND k.course_id = ?
                """, Double.class, student == null ? 0 : student.get("classId"), student == null ? 0 : student.get("courseId"));

        List<String> suggestions = new ArrayList<>();
        if (total < 10) {
            suggestions.add("本周练习量偏少，建议每天完成至少 5 道练习以形成稳定反馈。");
        }
        if (total > 0 && correct * 1.0 / total < 0.6) {
            suggestions.add("本周正确率偏低，建议先复习错题本中的高频错因，再挑战新题。");
        }
        if (!weakList.isEmpty()) {
            suggestions.add("优先巩固薄弱知识点“" + weakList.get(0).get("kpName") + "”，可用今日学习路径按顺序完成。");
        }
        if (suggestions.isEmpty()) {
            suggestions.add("本周学习节奏良好，保持当前练习频率，并尝试提升题目难度。");
        }

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("answers", total);
        summary.put("correct", correct);
        summary.put("correctRate", total == 0 ? 0 : Math.round(correct * 1000.0 / total) / 1000.0);
        summary.put("studyMinutes", Math.round(studySec / 60.0));
        summary.put("activeDays", activityDays.size());
        summary.put("avgMastery", avg == null ? null : Math.round(avg * 1000) / 1000.0);
        summary.put("classAvgMastery", classAvg == null ? null : Math.round(classAvg * 1000) / 1000.0);

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("student", student);
        data.put("range", Map.of("from", java.time.LocalDate.now().minusDays(days - 1L).toString(),
                "to", java.time.LocalDate.now().toString(), "days", days));
        data.put("summary", summary);
        data.put("daily", daily);
        data.put("weakKps", weakList);
        data.put("suggestions", suggestions);
        return data;
    }
}