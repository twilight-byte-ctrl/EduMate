package com.xuelian.edumate.exercise;

import com.xuelian.edumate.analysis.MasteryService;
import com.xuelian.edumate.analysis.PathService;
import com.xuelian.edumate.analysis.RecommendService;
import com.xuelian.edumate.common.BizException;
import com.xuelian.edumate.common.ErrorCodes;
import com.xuelian.edumate.common.PageResult;
import com.xuelian.edumate.common.Sql;
import com.xuelian.edumate.dashboard.WarningService;
import com.xuelian.edumate.meta.EnrollmentService;
import com.xuelian.edumate.meta.MetaService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 答题判定与记录（FR-S-03）。 */
@Service
public class AnswerService {

    private final Sql sql;
    private final ExerciseService exercises;
    private final MasteryService mastery;
    private final RecommendService recommend;
    private final PathService path;
    private final EnrollmentService enrollment;
    private final WarningService warnings;

    public AnswerService(Sql sql, ExerciseService exercises, MasteryService mastery,
                         RecommendService recommend, PathService path, EnrollmentService enrollment,
                         WarningService warnings) {
        this.sql = sql;
        this.exercises = exercises;
        this.mastery = mastery;
        this.recommend = recommend;
        this.path = path;
        this.enrollment = enrollment;
        this.warnings = warnings;
    }

    @Transactional
    public Map<String, Object> submit(long studentId, long exerciseId, String answer, Integer durationSec) {
        Map<String, Object> exercise = sql.row("SELECT * FROM exercise WHERE id = ? AND status = 'PUBLISHED'", exerciseId);
        if (exercise == null) {
            throw BizException.notFound(ErrorCodes.EXERCISE_NOT_FOUND, "题目不存在或未发布");
        }
        if (answer == null || answer.isBlank()) {
            throw BizException.badRequest(ErrorCodes.ANSWER_INVALID, "答案不能为空");
        }
        Map<String, Object> duplicate = sql.row("""
                SELECT id FROM answer_record WHERE student_id = ? AND exercise_id = ? AND submitted_at >= ?
                ORDER BY id DESC LIMIT 1
                """, studentId, exerciseId, LocalDateTime.now().minusMinutes(5));
        if (duplicate != null) {
            throw BizException.badRequest(ErrorCodes.ANSWER_DUPLICATE, "5 分钟内请勿重复提交同一题目");
        }

        String type = String.valueOf(exercise.get("type"));
        String correctAnswer = String.valueOf(exercise.get("answer"));
        boolean correct = judge(type, answer, correctAnswer);
        int duration = durationSec == null ? 0 : Math.max(0, durationSec);
        boolean abnormal = duration > 10800;
        if (abnormal) {
            duration = 10800;
        }
        long kpId = MetaService.parseIds(String.valueOf(exercise.get("kpIds"))).stream().findFirst().orElse(0L);
        Double before = kpId == 0 ? null : mastery.scoreOf(studentId, kpId);
        String errorTag = correct ? null : inferErrorTag(type, Sql.asDouble(exercise.get("difficulty"), 0.5), kpId);
        LocalDateTime now = LocalDateTime.now();
        long answerId = sql.insert("""
                INSERT INTO answer_record(student_id, exercise_id, answer_text, is_correct, duration_sec, error_tag,
                                          submitted_at, valid_flag)
                VALUES (?,?,?,?,?,?,?,?)
                """, studentId, exerciseId, answer, correct ? 1 : 0, duration, errorTag, now, abnormal ? 0 : 1);

        if (!abnormal) {
            mastery.recomputeStudent(studentId);
            path.markDone(studentId, MetaService.parseIds(String.valueOf(exercise.get("kpIds"))));
            try {
                // 掌握度变化后即时复核预警：达标自动解除，避免要等下一次批量重算
                warnings.recheckStudent(studentId);
            } catch (RuntimeException ignored) {
                // 预警复核不能影响答题主流程
            }
        }
        Double after = kpId == 0 ? null : mastery.scoreOf(studentId, kpId);

        Map<String, Object> masteryView = new LinkedHashMap<>();
        masteryView.put("kpId", kpId == 0 ? null : kpId);
        masteryView.put("before", before == null ? 0.5 : MasteryService.round(before));
        masteryView.put("after", after == null ? null : MasteryService.round(after));
        masteryView.put("delta", before == null || after == null ? null : MasteryService.round(after - before));

        List<Map<String, Object>> recommendations = new ArrayList<>();
        Object rec = recommend.recommend(studentId, 3).get("items");
        if (rec instanceof List<?> list) {
            for (Object o : list) {
                if (o instanceof Map<?, ?> m) {
                    Map<String, Object> item = new LinkedHashMap<>();
                    item.put("exerciseId", m.get("exerciseId"));
                    item.put("title", m.get("title"));
                    item.put("reason", m.get("reason"));
                    recommendations.add(item);
                }
            }
        }

        String warning = null;
        if (abnormal) {
            warning = "作答时长超过 3 小时，本次记录已标记为异常，不计入掌握度。";
        } else if (before != null && before >= 0.4 && after != null && after < 0.4) {
            warning = "该知识点掌握度跌破 0.4，建议回顾讲解并完成一组基础练习。";
        }

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("answerId", answerId);
        data.put("exerciseId", exerciseId);
        data.put("correct", correct);
        data.put("correctAnswer", correctAnswer);
        data.put("solution", exercise.get("solution"));
        data.put("mastery", masteryView);
        data.put("errorTag", errorTag);
        data.put("recommendations", recommendations);
        data.put("warning", warning);
        return data;
    }

    public boolean judge(String type, String answer, String correctAnswer) {
        String a = normalize(answer);
        String c = normalize(correctAnswer);
        return switch (type) {
            case "SINGLE" -> a.equalsIgnoreCase(c);
            case "MULTIPLE" -> sortChars(a).equals(sortChars(c));
            case "JUDGE" -> ExerciseService.normalizeJudge(a).equals(ExerciseService.normalizeJudge(c));
            case "FILL" -> a.replace(" ", "").replace("　", "").equalsIgnoreCase(c.replace(" ", "").replace("　", ""));
            default -> a.equalsIgnoreCase(c);
        };
    }

    private String normalize(String s) {
        return s == null ? "" : s.trim();
    }

    private String sortChars(String s) {
        char[] chars = s.replace(",", "").replace("，", "").replace(" ", "").toCharArray();
        java.util.Arrays.sort(chars);
        return new String(chars);
    }

    /** 错因推断（启发式）：高难度错题记“方法不当”，填空记“计算失误”，其余记“概念不清”。 */
    private String inferErrorTag(String type, double difficulty, long kpId) {
        if ("FILL".equals(type)) {
            return "CALCULATION";
        }
        if (difficulty >= 0.7) {
            return "METHOD";
        }
        return "CONCEPT";
    }

    public PageResult history(long studentId, Long courseId, int page, int size) {
        long course = enrollment.resolve(studentId, courseId).courseId();
        return sql.page("""
                SELECT a.id AS answer_id, a.exercise_id, a.answer_text, a.is_correct, a.duration_sec, a.error_tag,
                       a.submitted_at, a.valid_flag, e.title, e.type, e.kp_ids
                FROM answer_record a JOIN exercise e ON e.id = a.exercise_id
                WHERE a.student_id = ? AND e.course_id = ?
                ORDER BY a.submitted_at DESC, a.id DESC
                """, "SELECT COUNT(*) FROM answer_record a JOIN exercise e ON e.id = a.exercise_id "
                + "WHERE a.student_id = ? AND e.course_id = ?", page, size, studentId, course);
    }

    public PageResult mistakes(long studentId, Long kpId, Long courseId, int page, int size) {
        int p = Math.max(1, page);
        int s = Math.min(50, Math.max(1, size));
        long course = enrollment.resolve(studentId, courseId).courseId();
        List<Map<String, Object>> rows = sql.rows("""
                SELECT a.exercise_id, COUNT(*) AS wrong_count, MAX(a.submitted_at) AS last_at,
                       MAX(a.answer_text) AS my_answer, e.title, e.type, e.kp_ids, e.answer, e.solution
                FROM answer_record a JOIN exercise e ON e.id = a.exercise_id
                WHERE a.student_id = ? AND a.is_correct = 0 AND a.valid_flag = 1 AND e.course_id = ?
                GROUP BY a.exercise_id, e.title, e.type, e.kp_ids, e.answer, e.solution
                ORDER BY last_at DESC
                """, studentId, course);
        List<Map<String, Object>> filtered = new ArrayList<>();
        Map<Long, String> kpNames = new LinkedHashMap<>();
        for (Map<String, Object> kp : sql.rows("SELECT id, name FROM knowledge_point")) {
            kpNames.put(Sql.asLong(kp.get("id"), 0), String.valueOf(kp.get("name")));
        }
        Map<Long, Double> masteryMap = new LinkedHashMap<>();
        mastery.masteryOf(studentId).forEach((k, v) -> masteryMap.put(k, Sql.asDouble(v.get("score"), 0)));
        for (Map<String, Object> row : rows) {
            List<Long> kpIds = MetaService.parseIds(String.valueOf(row.get("kpIds")));
            if (kpId != null && !kpIds.contains(kpId)) {
                continue;
            }
            Map<String, Object> item = new LinkedHashMap<>(row);
            item.keySet().remove("kpIds");
            item.put("kpIds", kpIds);
            item.put("kpName", kpIds.isEmpty() ? null : kpNames.get(kpIds.get(0)));
            double m = kpIds.isEmpty() ? 1 : masteryMap.getOrDefault(kpIds.get(0), 0.5);
            item.put("mastered", m >= 0.6);
            filtered.add(item);
        }
        int from = Math.min((p - 1) * s, filtered.size());
        int to = Math.min(from + s, filtered.size());
        return new PageResult(new ArrayList<>(filtered.subList(from, to)), p, s, filtered.size());
    }
}
