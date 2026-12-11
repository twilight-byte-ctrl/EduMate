package com.xuelian.edumate.analysis;

import com.xuelian.edumate.common.BizException;
import com.xuelian.edumate.common.ErrorCodes;
import com.xuelian.edumate.common.Sql;
import com.xuelian.edumate.meta.MetaService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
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

    private final Sql sql;
    private final MetaService meta;
    private final MasteryService mastery;

    public PathService(Sql sql, MetaService meta, MasteryService mastery) {
        this.sql = sql;
        this.meta = meta;
        this.mastery = mastery;
    }

    @Transactional
    public Map<String, Object> today(long studentId) {
        Map<String, Object> student = sql.row("""
                SELECT s.*, c.course_id FROM student s JOIN clazz c ON c.id = s.class_id WHERE s.id = ?
                """, studentId);
        if (student == null) {
            throw BizException.notFound(ErrorCodes.PROF_INVALID, "学生不存在");
        }
        long courseId = Sql.asLong(student.get("courseId"), 0);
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

    /** 作答后自动完成当日对应知识点任务。 */
    public void markDone(long studentId, List<Long> kpIds) {
        LocalDate today = LocalDate.now();
        for (Long kpId : kpIds) {
            sql.update("UPDATE path_task SET status = 'DONE', updated_at = ? WHERE student_id = ? AND kp_id = ? AND task_date = ?",
                    LocalDateTime.now(), studentId, kpId, today);
        }
    }

    public Map<String, Object> history(long studentId, int days) {
        List<Map<String, Object>> rows = sql.rows("""
                SELECT task_date, COUNT(*) AS total,
                       SUM(CASE WHEN status = 'DONE' THEN 1 ELSE 0 END) AS done,
                       SUM(CASE WHEN status = 'SKIPPED' THEN 1 ELSE 0 END) AS skipped
                FROM path_task WHERE student_id = ? AND task_date >= ?
                GROUP BY task_date ORDER BY task_date DESC
                """, studentId, LocalDate.now().minusDays(Math.max(1, days)));
        return Map.of("items", rows);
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