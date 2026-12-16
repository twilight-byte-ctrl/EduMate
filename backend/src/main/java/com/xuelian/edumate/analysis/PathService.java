package com.xuelian.edumate.analysis;

import com.xuelian.edumate.common.BizException;
import com.xuelian.edumate.common.ErrorCodes;
import com.xuelian.edumate.common.Sql;
import com.xuelian.edumate.meta.EnrollmentService;
import com.xuelian.edumate.meta.MetaService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 个性化学习路径（FR-S-02）。
 * 规则：得分 = 0.7×(1-掌握度) + 0.3×知识点权重；前置未达标的知识点本轮不排（除非前置已在路径中）；
 * 每日最多 3 个知识点；连续跳过 3 次以上降级为复习任务。
 */
@Service
public class PathService {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("MM-dd");

    private final Sql sql;
    private final MetaService meta;
    private final MasteryService mastery;
    private final EnrollmentService enrollment;

    public PathService(Sql sql, MetaService meta, MasteryService mastery, EnrollmentService enrollment) {
        this.sql = sql;
        this.meta = meta;
        this.mastery = mastery;
        this.enrollment = enrollment;
    }

    @Transactional
    public Map<String, Object> today(long studentId) {
        return today(studentId, null);
    }

    /**
     * 今日学习路径（按课程生成）。每天最多 3 个知识点，前置未达标的知识点本轮不排。
     * 同一个知识点当天只会有一条 path_task，状态由作答/跳过动作回写。
     */
    @Transactional
    public Map<String, Object> today(long studentId, Long courseIdParam) {
        EnrollmentService.Enrollment course = enrollment.resolve(studentId, courseIdParam);
        long courseId = course.courseId();
        List<Map<String, Object>> kps = meta.knowledgePoints(courseId, studentId);
        Map<Long, Map<String, Object>> kpById = new LinkedHashMap<>();
        for (Map<String, Object> kp : kps) {
            kpById.put(Sql.asLong(kp.get("id"), 0), kp);
        }
        Map<Long, Double> masteryMap = new LinkedHashMap<>();
        for (Map.Entry<Long, Map<String, Object>> e : mastery.masteryOf(studentId).entrySet()) {
            masteryMap.put(e.getKey(), Sql.asDouble(e.getValue().get("score"), 0));
        }

        record Candidate(Map<String, Object> kp, double score, double effective) {
        }
        List<Candidate> candidates = new ArrayList<>();
        for (Map<String, Object> kp : kps) {
            long id = Sql.asLong(kp.get("id"), 0);
            Double m = masteryMap.get(id);
            double effective = m == null ? 0.4 : m;
            double weight = Sql.asDouble(kp.getOrDefault("weight", 1.0), 1.0);
            double score = 0.7 * (1 - effective) + 0.3 * weight;
            candidates.add(new Candidate(kp, score, effective));
        }
        candidates.sort(Comparator.comparingDouble(Candidate::score).reversed());

        Set<Long> picked = new HashSet<>();
        List<Map<String, Object>> tasks = new ArrayList<>();
        for (Candidate candidate : candidates) {
            if (tasks.size() >= 3) {
                break;
            }
            long kpId = Sql.asLong(candidate.kp().get("id"), 0);
            List<Long> prevIds = MetaService.parseIds(String.valueOf(candidate.kp().getOrDefault("prevIds", "")));
            Long blockedBy = null;
            for (Long prev : prevIds) {
                if (picked.contains(prev)) {
                    continue;
                }
                Double pm = masteryMap.get(prev);
                if ((pm == null && candidate.effective() < 0.6) || (pm != null && pm < 0.6)) {
                    blockedBy = prev;
                    break;
                }
            }
            if (blockedBy != null) {
                continue;
            }
            picked.add(kpId);
            tasks.add(task(studentId, candidate.kp(), candidate.score(), candidate.effective(), kpById));
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("generatedAt", LocalDateTime.now());
        result.put("course", course.toMap());
        result.put("tasks", tasks);
        return result;
    }

    private Map<String, Object> task(long studentId, Map<String, Object> kp, double score, double effective,
                                     Map<Long, Map<String, Object>> kpById) {
        long kpId = Sql.asLong(kp.get("id"), 0);
        LocalDate today = LocalDate.now();
        Map<String, Object> existing = sql.row("SELECT * FROM path_task WHERE student_id = ? AND kp_id = ? AND task_date = ?",
                studentId, kpId, today);
        String status = existing == null ? "TODO" : String.valueOf(existing.get("status"));
        long skippedTotal = sql.count("SELECT COALESCE(SUM(skipped_count),0) FROM path_task WHERE student_id = ? AND kp_id = ?",
                studentId, kpId);
        if (existing == null) {
            sql.update("INSERT INTO path_task(student_id, kp_id, task_date, status, skipped_count, updated_at) VALUES (?,?,?,'TODO',0,?)",
                    studentId, kpId, today, LocalDateTime.now());
        }
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("kpId", kpId);
        item.put("kpName", kp.get("name"));
        item.put("code", kp.get("code"));
        item.put("score", MasteryService.round(score));
        item.put("mastery", MasteryService.round(effective));
        item.put("reason", reason(kp, kpById, effective, score));
        item.put("exerciseCount", Sql.asLong(kp.get("exerciseCount"), 0));
        item.put("estimatedMinutes", Math.max(6, Sql.asLong(kp.get("exerciseCount"), 0) * 3));
        item.put("status", status);
        item.put("skippedCount", skippedTotal);
        item.put("degraded", skippedTotal >= 3);
        return item;
    }

    private String reason(Map<String, Object> kp, Map<Long, Map<String, Object>> kpById, double effective, double score) {
        List<Long> prevIds = MetaService.parseIds(String.valueOf(kp.getOrDefault("prevIds", "")));
        for (Long prev : prevIds) {
            Map<String, Object> prevKp = kpById.get(prev);
            if (prevKp != null) {
                return "前置知识点「" + prevKp.get("name") + "」尚未达标，建议同步巩固（当前掌握度 " + fmt(effective) + "）";
            }
        }
        if (effective < 0.4) {
            return "掌握度 " + fmt(effective) + " 处于薄弱区间，建议优先练习基础题";
        }
        return "掌握度 " + fmt(effective) + "，建议通过综合练习继续提升（路径得分 " + fmt(score) + "）";
    }

    private String fmt(double v) {
        return String.format("%.2f", v);
    }

    /** 学生跳过任务：计数 +1，状态置 SKIPPED。 */
    @Transactional
    public Map<String, Object> skip(long studentId, long kpId) {
        LocalDate today = LocalDate.now();
        Map<String, Object> existing = sql.row("SELECT * FROM path_task WHERE student_id = ? AND kp_id = ? AND task_date = ?",
                studentId, kpId, today);
        if (existing == null) {
            sql.update("INSERT INTO path_task(student_id, kp_id, task_date, status, skipped_count, updated_at) VALUES (?,?,?,'SKIPPED',1,?)",
                    studentId, kpId, today, LocalDateTime.now());
        } else {
            sql.update("UPDATE path_task SET skipped_count = skipped_count + 1, status = 'SKIPPED', updated_at = ? WHERE student_id = ? AND kp_id = ? AND task_date = ?",
                    LocalDateTime.now(), studentId, kpId, today);
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("success", true);
        data.put("skippedCount", sql.count("SELECT COALESCE(SUM(skipped_count),0) FROM path_task WHERE student_id = ? AND kp_id = ?", studentId, kpId));
        return data;
    }

    /**
     * 作答后回写路径状态：当天没有生成过该知识点的任务时补一条 DONE 记录，
     * 这样"近 7 天路径完成记录"不会因为没有手动打开路径页而丢失。
     */
    public void markDone(long studentId, List<Long> kpIds) {
        LocalDate today = LocalDate.now();
        for (Long kpId : kpIds) {
            int updated = sql.update("""
                    UPDATE path_task SET status = 'DONE', updated_at = ?
                    WHERE student_id = ? AND kp_id = ? AND task_date = ?
                    """, LocalDateTime.now(), studentId, kpId, today);
            if (updated == 0) {
                sql.update("""
                        INSERT INTO path_task(student_id, kp_id, task_date, status, skipped_count, updated_at)
                        VALUES (?,?,?,'DONE',0,?)
                        """, studentId, kpId, today, LocalDateTime.now());
            }
        }
    }

    /** 近 N 天路径完成记录：按天补齐（无任务的日期也返回 0），并给出完成率与任务说明。 */
    public Map<String, Object> history(long studentId, Long courseIdParam, int days) {
        int span = Math.max(1, Math.min(31, days));
        EnrollmentService.Enrollment course = enrollment.resolve(studentId, courseIdParam);
        LocalDate from = LocalDate.now().minusDays(span - 1L);
        List<Map<String, Object>> rows = sql.rows("""
                SELECT pt.task_date, pt.kp_id, k.name AS kp_name, pt.status, pt.skipped_count
                FROM path_task pt LEFT JOIN knowledge_point k ON k.id = pt.kp_id
                WHERE pt.student_id = ? AND pt.kp_id IN (SELECT id FROM knowledge_point WHERE course_id = ?)
                  AND pt.task_date >= ?
                ORDER BY pt.task_date
                """, studentId, course.courseId(), from);
        Map<String, Map<String, Object>> byDay = new LinkedHashMap<>();
        LocalDate cursor = from;
        while (!cursor.isAfter(LocalDate.now())) {
            Map<String, Object> day = new LinkedHashMap<>();
            day.put("date", cursor.toString());
            day.put("label", DAY.format(cursor));
            day.put("total", 0);
            day.put("done", 0);
            day.put("skipped", 0);
            day.put("items", new ArrayList<Map<String, Object>>());
            byDay.put(cursor.toString(), day);
            cursor = cursor.plusDays(1);
        }
        for (Map<String, Object> row : rows) {
            String key = String.valueOf(row.get("taskDate"));
            Map<String, Object> day = byDay.get(key);
            if (day == null) {
                continue;
            }
            day.put("total", Sql.asLong(day.get("total"), 0) + 1);
            String status = String.valueOf(row.get("status"));
            if ("DONE".equals(status)) {
                day.put("done", Sql.asLong(day.get("done"), 0) + 1);
            } else if ("SKIPPED".equals(status)) {
                day.put("skipped", Sql.asLong(day.get("skipped"), 0) + 1);
            }
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> items = (List<Map<String, Object>>) day.get("items");
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("kpId", row.get("kpId"));
            item.put("kpName", row.get("kpName"));
            item.put("status", status);
            item.put("skippedCount", row.get("skippedCount"));
            items.add(item);
        }
        List<Map<String, Object>> items = new ArrayList<>(byDay.values());
        long done = items.stream().mapToLong(d -> Sql.asLong(d.get("done"), 0)).sum();
        long total = items.stream().mapToLong(d -> Sql.asLong(d.get("total"), 0)).sum();
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("done", done);
        summary.put("total", total);
        summary.put("days", span);
        summary.put("doneRate", total == 0 ? 0 : Math.round(done * 1000.0 / total) / 1000.0);
        summary.put("explain", "路径记录的是系统每天为该课程生成的最多 3 个知识点任务：完成对应知识点的任意一道练习即记为「完成」，"
                + "手动跳过的记为「跳过」，当天没做的记为「未完成」。完成率 = 完成数 ÷ 生成任务数。");
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("course", course.toMap());
        data.put("summary", summary);
        data.put("items", items);
        return data;
    }

    public Map<String, Object> summaryCard(long studentId) {
        Map<String, Object> card = today(studentId);
        List<Map<String, Object>> tasks = new ArrayList<>();
        for (Object t : (List<?>) card.get("tasks")) {
            tasks.add((Map<String, Object>) t);
        }
        long done = tasks.stream().filter(t -> "DONE".equals(t.get("status"))).count();
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("done", done);
        data.put("total", tasks.size());
        return data;
    }

    public void ensureStudent(long studentId) {
        if (sql.row("SELECT id FROM student WHERE id = ?", studentId) == null) {
            throw BizException.notFound(ErrorCodes.PROF_INVALID, "学生不存在");
        }
    }
}