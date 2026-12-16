package com.xuelian.edumate.exercise;

import com.xuelian.edumate.analysis.MasteryService;
import com.xuelian.edumate.common.BizException;
import com.xuelian.edumate.common.Jsons;
import com.xuelian.edumate.common.Sql;
import com.xuelian.edumate.dashboard.WarningService;
import com.xuelian.edumate.meta.MetaService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 学生作业：查看、提交、教师批改（FR-S-06）。 */
@Service
public class AssignmentSubmissionService {

    private final Sql sql;
    private final AnswerService answerService;
    private final MasteryService mastery;
    private final WarningService warnings;

    public AssignmentSubmissionService(Sql sql, AnswerService answerService, MasteryService mastery,
                                       WarningService warnings) {
        this.sql = sql;
        this.answerService = answerService;
        this.mastery = mastery;
        this.warnings = warnings;
    }

    /** 学生所在行政班。 */
    private long classOf(long studentId) {
        return Sql.asLong(sql.scalar("SELECT class_id FROM student WHERE id = ?", Long.class, studentId), 0);
    }

    public Map<String, Object> list(long studentId, int page, int size) {
        long classId = classOf(studentId);
        int p = Math.max(1, page);
        int s = Math.max(1, Math.min(50, size));
        Map<String, Object> data = new LinkedHashMap<>();
        if (classId == 0) {
            data.put("items", List.of());
            data.put("total", 0);
            data.put("page", p);
            data.put("size", s);
            return data;
        }
        List<Map<String, Object>> rows = sql.rows("""
                SELECT a.id, a.title, a.exercise_ids, a.due_at, a.created_at,
                       s.status AS submission_status, s.submitted_at, s.score, s.comment, s.graded_at
                FROM assignment a
                LEFT JOIN submission s ON s.assignment_id = a.id AND s.student_id = ?
                WHERE a.class_id = ?
                ORDER BY a.due_at DESC, a.id DESC
                """, studentId, classId);
        LocalDateTime now = LocalDateTime.now();
        int pending = 0;
        int submitted = 0;
        int graded = 0;
        int overdue = 0;
        List<Map<String, Object>> items = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            List<Long> ids = MetaService.parseIds(String.valueOf(row.get("exerciseIds")));
            String status = String.valueOf(row.get("submissionStatus"));
            LocalDateTime dueAt = row.get("dueAt") instanceof LocalDateTime t ? t : null;
            String derived;
            if ("GRADED".equals(status)) {
                derived = "GRADED";
                graded++;
            } else if ("SUBMITTED".equals(status)) {
                derived = "SUBMITTED";
                submitted++;
            } else if (dueAt != null && now.isAfter(dueAt)) {
                derived = "OVERDUE";
                overdue++;
            } else {
                derived = "PENDING";
                pending++;
            }
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", row.get("id"));
            item.put("title", row.get("title"));
            item.put("exerciseCount", ids.size());
            item.put("dueAt", row.get("dueAt"));
            item.put("status", derived);
            item.put("rawStatus", status);
            item.put("score", row.get("score"));
            item.put("comment", row.get("comment"));
            item.put("submittedAt", row.get("submittedAt"));
            item.put("gradedAt", row.get("gradedAt"));
            items.add(item);
        }
        int from = Math.min((p - 1) * s, items.size());
        int to = Math.min(from + s, items.size());
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("pending", pending);
        summary.put("submitted", submitted);
        summary.put("graded", graded);
        summary.put("overdue", overdue);
        summary.put("total", items.size());
        data.put("items", items.subList(from, to));
        data.put("total", items.size());
        data.put("page", p);
        data.put("size", s);
        data.put("summary", summary);
        return data;
    }

    public Map<String, Object> detail(long studentId, long assignmentId) {
        long classId = classOf(studentId);
        Map<String, Object> assignment = sql.row(
                "SELECT * FROM assignment WHERE id = ? AND class_id = ?", assignmentId, classId);
        if (assignment == null) {
            throw BizException.notFound("E-ASG-001", "作业不存在或不属于你的班级");
        }
        List<Long> ids = MetaService.parseIds(String.valueOf(assignment.get("exerciseIds")));
        List<Map<String, Object>> exercises = new ArrayList<>();
        if (!ids.isEmpty()) {
            String placeholders = String.join(",", ids.stream().map(id -> "?").toList());
            Object[] args = ids.toArray();
            List<Map<String, Object>> rows = sql.rows("""
                    SELECT id, type, title, stem, options_json, difficulty, kp_ids, created_at
                    FROM exercise WHERE id IN (%s)
                    """.formatted(placeholders), args);
            Map<Long, Map<String, Object>> byId = new LinkedHashMap<>();
            for (Map<String, Object> row : rows) {
                byId.put(Sql.asLong(row.get("id"), 0), row);
            }
            for (Long id : ids) {
                Map<String, Object> row = byId.get(id);
                if (row == null) {
                    continue;
                }
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("id", row.get("id"));
                item.put("type", row.get("type"));
                item.put("title", row.get("title"));
                item.put("stem", row.get("stem"));
                item.put("options", Jsons.array(String.valueOf(row.get("optionsJson"))));
                item.put("difficulty", row.get("difficulty"));
                exercises.add(item);
            }
        }
        Map<String, Object> submission = sql.row(
                "SELECT status, submitted_at, score, comment, graded_at, answer_json FROM submission "
                        + "WHERE assignment_id = ? AND student_id = ?", assignmentId, studentId);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("id", assignment.get("id"));
        data.put("title", assignment.get("title"));
        data.put("dueAt", assignment.get("dueAt"));
        data.put("exerciseCount", exercises.size());
        data.put("exercises", exercises);
        if (submission == null) {
            data.put("status", "PENDING");
            data.put("score", null);
            data.put("comment", null);
            data.put("submittedAt", null);
            data.put("answers", List.of());
        } else {
            data.put("status", submission.get("status"));
            data.put("score", submission.get("score"));
            data.put("comment", submission.get("comment"));
            data.put("submittedAt", submission.get("submittedAt"));
            data.put("gradedAt", submission.get("gradedAt"));
            data.put("answers", Jsons.array(String.valueOf(submission.get("answerJson"))));
        }
        return data;
    }

    /**
     * 提交作业：逐题判分并写入作答记录（同一作业同一题重复提交只更新，不重复计数）。
     */
    @Transactional
    public Map<String, Object> submit(long studentId, long assignmentId, List<Map<String, Object>> answers) {
        if (answers == null || answers.isEmpty()) {
            throw BizException.badRequest("E-ASG-002", "提交内容不能为空");
        }
        long classId = classOf(studentId);
        Map<String, Object> assignment = sql.row(
                "SELECT * FROM assignment WHERE id = ? AND class_id = ?", assignmentId, classId);
        if (assignment == null) {
            throw BizException.notFound("E-ASG-001", "作业不存在或不属于你的班级");
        }
        Map<String, Object> existing = sql.row(
                "SELECT status FROM submission WHERE assignment_id = ? AND student_id = ?", assignmentId, studentId);
        if (existing != null && "GRADED".equals(String.valueOf(existing.get("status")))) {
            throw BizException.badRequest("E-ASG-003", "作业已批改，不能再提交");
        }
        List<Long> ids = MetaService.parseIds(String.valueOf(assignment.get("exerciseIds")));
        Map<Long, String> answerMap = new LinkedHashMap<>();
        for (Map<String, Object> item : answers) {
            long exerciseId = Sql.asLong(item.get("exerciseId"), 0);
            Object raw = item.get("answer");
            if (exerciseId > 0 && raw != null && !String.valueOf(raw).isBlank()) {
                answerMap.put(exerciseId, String.valueOf(raw));
            }
        }
        int correct = 0;
        int answered = 0;
        List<Map<String, Object>> stored = new ArrayList<>();
        LocalDateTime now = LocalDateTime.now();
        for (Long exerciseId : ids) {
            String answer = answerMap.get(exerciseId);
            if (answer == null) {
                continue;
            }
            Map<String, Object> exercise = sql.row(
                    "SELECT type, answer, difficulty, kp_ids FROM exercise WHERE id = ?", exerciseId);
            if (exercise == null) {
                continue;
            }
            answered++;
            boolean ok = answerService.judge(String.valueOf(exercise.get("type")), answer,
                    String.valueOf(exercise.get("answer")));
            if (ok) {
                correct++;
            }
            long kpId = MetaService.parseIds(String.valueOf(exercise.get("kpIds"))).stream()
                    .findFirst().orElse(0L);
            String errorTag = ok ? null : ("FILL".equals(String.valueOf(exercise.get("type"))) ? "CALCULATION"
                    : Sql.asDouble(exercise.get("difficulty"), 0.5) >= 0.7 ? "METHOD" : "CONCEPT");
            Map<String, Object> old = sql.row(
                    "SELECT id FROM answer_record WHERE assignment_id = ? AND student_id = ? AND exercise_id = ?",
                    assignmentId, studentId, exerciseId);
            if (old == null) {
                sql.update("""
                        INSERT INTO answer_record(student_id, exercise_id, answer_text, is_correct, duration_sec,
                                                  error_tag, submitted_at, valid_flag, assignment_id)
                        VALUES (?,?,?,?,?,?,?,?,?)
                        """, studentId, exerciseId, answer, ok ? 1 : 0, 0, errorTag, now, 1, assignmentId);
            } else {
                sql.update("""
                        UPDATE answer_record SET answer_text = ?, is_correct = ?, duration_sec = 0,
                               error_tag = ?, submitted_at = ?, valid_flag = 1
                        WHERE id = ?
                        """, answer, ok ? 1 : 0, errorTag, now, Sql.asLong(old.get("id"), 0));
            }
            Map<String, Object> record = new LinkedHashMap<>();
            record.put("exerciseId", exerciseId);
            record.put("answer", answer);
            record.put("correct", ok);
            record.put("kpId", kpId);
            stored.add(record);
        }
        if (answered == 0) {
            throw BizException.badRequest("E-ASG-004", "至少作答一道题才能提交");
        }
        double score = Math.round(correct * 1000.0 / ids.size()) / 10.0;
        if (existing == null) {
            sql.update("""
                    INSERT INTO submission(assignment_id, student_id, status, submitted_at, score, answer_json)
                    VALUES (?,?,?,?,?,?)
                    """, assignmentId, studentId, "SUBMITTED", now, score, Jsons.write(stored));
        } else {
            sql.update("""
                    UPDATE submission SET status = 'SUBMITTED', submitted_at = ?, score = ?, answer_json = ?
                    WHERE assignment_id = ? AND student_id = ?
                    """, now, score, Jsons.write(stored), assignmentId, studentId);
        }
        mastery.recomputeStudent(studentId);
        try {
            warnings.recheckStudent(studentId);
        } catch (RuntimeException ignored) {
            // 预警复核不影响提交
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("assignmentId", assignmentId);
        data.put("total", ids.size());
        data.put("answered", answered);
        data.put("correct", correct);
        data.put("score", score);
        data.put("status", "SUBMITTED");
        return data;
    }

    /** 教师批改：给出分数与评语，状态置为已批改。 */
    @Transactional
    public Map<String, Object> grade(long teacherId, long assignmentId, long studentId, Double score, String comment) {
        Map<String, Object> owned = sql.row("""
                SELECT a.id FROM assignment a JOIN clazz c ON c.id = a.class_id
                WHERE a.id = ? AND c.teacher_id = ?
                """, assignmentId, teacherId);
        if (owned == null) {
            throw BizException.notFound("E-ASG-005", "作业不存在或无权限");
        }
        if (score != null && (score < 0 || score > 100)) {
            throw BizException.badRequest("E-ASG-006", "分数需在 0-100 之间");
        }
        int rows = sql.update("""
                UPDATE submission SET status = 'GRADED', score = ?, comment = ?, graded_at = ?
                WHERE assignment_id = ? AND student_id = ?
                """, score, comment, LocalDateTime.now(), assignmentId, studentId);
        if (rows == 0) {
            throw BizException.notFound("E-ASG-007", "该学生没有这份作业的提交记录");
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("assignmentId", assignmentId);
        data.put("studentId", studentId);
        data.put("status", "GRADED");
        data.put("score", score);
        data.put("comment", comment);
        return data;
    }

}
