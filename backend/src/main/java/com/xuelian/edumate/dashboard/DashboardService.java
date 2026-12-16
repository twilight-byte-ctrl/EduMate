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

/**
 * 教师工作台（FR-T-02/03）：班级掌握度概览、分布、薄弱知识点、知识点下钻、学生明细。
 *
 * <p>口径说明（前端展示与答辩口径一致）：
 * <ul>
 *   <li>班级学生 = 学籍班级是该班（student.class_id）的在册学生，即行政班口径；选修其他课程的学生不计入本班统计，
 *       保证「班级列表 / 看板 / 预警 / 作业 / 排名」的分母完全一致；</li>
 *   <li>掌握度只统计本班所属课程的知识点，未产生作答的知识点以 0 计入雷达图，不再被丢弃；</li>
 *   <li>掌握度趋势取 mastery_daily 快照（每日快照由 ETL 与演示数据生成时写入），与画像页口径一致；</li>
 *   <li>活跃人数 = 近 7 天有有效作答的去重学生数，同时给出绝对人数与占比。</li>
 * </ul>
 */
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
        List<Long> studentIds = studentIds(classId);
        long studentCount = studentIds.size();
        List<Map<String, Object>> masteryRows = sql.rows("""
                SELECT m.student_id, m.score FROM mastery m
                JOIN knowledge_point k ON k.id = m.kp_id
                WHERE k.course_id = ? AND m.student_id IN (
                    SELECT id FROM student WHERE class_id = ?)
                """, courseId, classId);
        long evaluated = masteryRows.stream().map(r -> Sql.asLong(r.get("studentId"), 0)).distinct().count();
        double avg = masteryRows.stream().mapToDouble(r -> Sql.asDouble(r.get("score"), 0)).average().orElse(0);
        List<Double> scores = new ArrayList<>(studentAverages(masteryRows));
        scores.sort(Double::compareTo);
        double median = scores.isEmpty() ? 0 : scores.size() % 2 == 1 ? scores.get(scores.size() / 2)
                : (scores.get(scores.size() / 2 - 1) + scores.get(scores.size() / 2)) / 2;

        LocalDateTime weekAgo = LocalDateTime.now().minusDays(7);
        Map<String, Object> week = sql.row("""
                SELECT COUNT(*) AS answers, COUNT(DISTINCT a.student_id) AS active
                FROM answer_record a JOIN exercise e ON e.id = a.exercise_id
                WHERE a.valid_flag = 1 AND e.course_id = ? AND a.submitted_at >= ?
                  AND a.student_id IN (SELECT id FROM student WHERE class_id = ?)
                """, courseId, weekAgo, classId);
        long weekAnswers = week == null ? 0 : Sql.asLong(week.get("answers"), 0);
        long activeStudents = week == null ? 0 : Sql.asLong(week.get("active"), 0);

        Object warningCountRaw = sql.scalar("""
                SELECT COUNT(DISTINCT student_id) FROM academic_warning
                WHERE class_id = ? AND status <> 'RESOLVED'
                """, Object.class, classId);
        long warningCount = warningCountRaw instanceof Number n ? n.longValue() : 0;

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("studentCount", studentCount);
        summary.put("evaluatedCount", evaluated);
        summary.put("avgMastery", MasteryService.round(avg));
        summary.put("medianMastery", MasteryService.round(median));
        summary.put("activeStudents", activeStudents);
        summary.put("activeCount", activeStudents);
        summary.put("activeRate", studentCount == 0 ? 0 : Math.round(activeStudents * 1000.0 / studentCount) / 1000.0);
        summary.put("weekAnswers", weekAnswers);
        summary.put("warningCount", warningCount);
        summary.put("dataSufficient", studentCount > 0 && evaluated >= 1 && avg > 0);
        Object lastEtl = sql.scalar("SELECT MAX(created_at) FROM data_quality", Object.class);
        summary.put("lastEtlAt", lastEtl instanceof java.sql.Timestamp ts ? ts.toLocalDateTime() : lastEtl);

        Map<String, Object> data = new LinkedHashMap<>();
        Map<String, Object> classView = new LinkedHashMap<>();
        classView.put("classId", classId);
        classView.put("className", clazz.get("name"));
        classView.put("classCode", clazz.get("code"));
        classView.put("courseId", courseId);
        classView.put("courseName", clazz.get("courseName"));
        data.put("class", classView);
        data.put("summary", summary);
        data.put("distribution", distribution(scores));
        List<Map<String, Object>> kps = kpStats(classId, courseId);
        data.put("weakKps", kps.stream().filter(k -> Sql.asLong(k.get("evaluated"), 0) > 0).limit(5).toList());
        data.put("knowledgePoints", kps);
        data.put("trend", trend(classId, 14));
        data.put("dataQuality", sql.row("SELECT * FROM data_quality ORDER BY created_at DESC LIMIT 1"));
        data.put("explain", Map.of(
                "scope", "统计范围：本班所属课程《" + clazz.get("courseName") + "》的全部知识点",
                "mastery", "掌握度 = 0.3 × 最近 5 次正确率 + 0.7 × 历史掌握度（递推，范围 0～1）",
                "active", "活跃人数 = 近 7 天在本课程有有效作答的去重学生数"));
        return data;
    }

    /** 班级学生 id 列表（行政班口径：学籍班级即本班）。 */
    public List<Long> studentIds(long classId) {
        List<Long> ids = new ArrayList<>();
        for (Map<String, Object> row : sql.rows("""
                SELECT id FROM student WHERE class_id = ? ORDER BY student_no
                """, classId)) {
            ids.add(Sql.asLong(row.get("id"), 0));
        }
        return ids;
    }

    /** 每个学生的课程平均掌握度（分布直方图与中位数都按「学生」而不是「学生×知识点」计数）。 */
    private List<Double> studentAverages(List<Map<String, Object>> masteryRows) {
        Map<Long, double[]> acc = new LinkedHashMap<>();
        for (Map<String, Object> row : masteryRows) {
            long studentId = Sql.asLong(row.get("studentId"), 0);
            double score = Sql.asDouble(row.get("score"), 0);
            double[] pair = acc.computeIfAbsent(studentId, k -> new double[2]);
            pair[0] += score;
            pair[1] += 1;
        }
        List<Double> averages = new ArrayList<>(acc.size());
        for (double[] pair : acc.values()) {
            averages.add(pair[1] == 0 ? 0 : pair[0] / pair[1]);
        }
        return averages;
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
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("key", labels[i]);
            item.put("bucket", labels[i]);
            item.put("range", labels[i]);
            item.put("count", buckets[i]);
            item.put("value", buckets[i]);
            result.add(item);
        }
        return result;
    }

    /**
     * 本课程每个知识点的班级掌握度。没有作答记录的知识点也返回（evaluated = 0，均分记 0），
     * 避免雷达图因为个别知识点没有数据就缺一维。
     */
    public List<Map<String, Object>> kpStats(long classId, long courseId) {
        List<Map<String, Object>> kps = meta.knowledgePoints(courseId, null);
        List<Map<String, Object>> result = new ArrayList<>();
        for (Map<String, Object> kp : kps) {
            long kpId = Sql.asLong(kp.get("id"), 0);
            List<Map<String, Object>> rows = sql.rows("""
                    SELECT m.score FROM mastery m
                    WHERE m.kp_id = ? AND m.student_id IN (
                        SELECT id FROM student WHERE class_id = ?)
                    """, kpId, classId);
            double avg = rows.stream().mapToDouble(r -> Sql.asDouble(r.get("score"), 0)).average().orElse(0);
            long unmastered = rows.stream().filter(r -> Sql.asDouble(r.get("score"), 0) < 0.6).count();
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("kpId", kpId);
            item.put("code", kp.get("code"));
            item.put("name", kp.get("name"));
            item.put("weight", kp.get("weight"));
            item.put("avgMastery", MasteryService.round(avg));
            item.put("avgScore", MasteryService.round(avg));
            item.put("evaluated", rows.size());
            item.put("unmasteredCount", unmastered);
            item.put("weakRatio", rows.isEmpty() ? 0 : Math.round(unmastered * 1000.0 / rows.size()) / 1000.0);
            result.add(item);
        }
        result.sort(Comparator.comparingDouble((Map<String, Object> r) -> Sql.asDouble(r.get("avgMastery"), 0)));
        return result;
    }

    public List<Map<String, Object>> weakKps(long classId, long courseId, int limit) {
        List<Map<String, Object>> all = kpStats(classId, courseId);
        return all.subList(0, Math.min(limit, all.size()));
    }

    /**
     * 掌握度趋势：优先取 mastery_daily 每日快照（与本班学生、本课程知识点对齐），
     * 同时给出当日活跃人数和作答量，供前端画三组指标。
     */
    public List<Map<String, Object>> trend(long classId, int days) {
        Map<String, Object> clazz = sql.row("SELECT course_id FROM clazz WHERE id = ?", classId);
        long courseId = clazz == null ? 0 : Sql.asLong(clazz.get("courseId"), 0);
        List<Map<String, Object>> result = new ArrayList<>();
        for (int i = days - 1; i >= 0; i--) {
            LocalDate day = LocalDate.now().minusDays(i);
            Map<String, Object> mastery = sql.row("""
                    SELECT AVG(d.score) AS mastery FROM mastery_daily d
                    JOIN knowledge_point k ON k.id = d.kp_id
                     WHERE k.course_id = ? AND d.snapshot_date = ? AND d.student_id IN (
                         SELECT id FROM student WHERE class_id = ?)
                    """, courseId, day, classId);
            Map<String, Object> activity = sql.row("""
                    SELECT COUNT(*) AS answers, COUNT(DISTINCT a.student_id) AS active
                    FROM answer_record a JOIN exercise e ON e.id = a.exercise_id
                    WHERE a.valid_flag = 1 AND e.course_id = ? AND CAST(a.submitted_at AS DATE) = ?
                      AND a.student_id IN (SELECT id FROM student WHERE class_id = ?)
                    """, courseId, day, classId);
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("date", DAY.format(day));
            item.put("day", day.toString());
            Object value = mastery == null ? null : mastery.get("mastery");
            item.put("avgMastery", value == null ? null : MasteryService.round(Sql.asDouble(value, 0)));
            item.put("answers", activity == null ? 0 : Sql.asLong(activity.get("answers"), 0));
            item.put("activeCount", activity == null ? 0 : Sql.asLong(activity.get("active"), 0));
            item.put("activeStudents", item.get("activeCount"));
            result.add(item);
        }
        return result;
    }

    public Map<String, Object> knowledgePoints(long classId) {
        Map<String, Object> clazz = sql.row("SELECT course_id FROM clazz WHERE id = ?", classId);
        long courseId = clazz == null ? 0 : Sql.asLong(clazz.get("courseId"), 0);
        return Map.of("items", kpStats(classId, courseId), "classId", classId, "courseId", courseId);
    }

    public List<Map<String, Object>> students(long classId, Long kpId) {
        return students(classId, kpId, null, null, 1, 500);
    }

    /** 学生明细：支持关键词、预警状态筛选与分页（前端「查看全部」与知识点下钻共用）。 */
    public List<Map<String, Object>> students(long classId, Long kpId, String keyword, String warning,
                                              int page, int size) {
        Map<String, Object> clazz = sql.row("SELECT course_id FROM clazz WHERE id = ?", classId);
        long courseId = clazz == null ? 0 : Sql.asLong(clazz.get("courseId"), 0);
        StringBuilder sqlText = new StringBuilder("""
                SELECT s.id, s.student_no, u.name, s.class_id,
                       (SELECT AVG(m.score) FROM mastery m JOIN knowledge_point k ON k.id = m.kp_id
                        WHERE m.student_id = s.id AND k.course_id = ?) AS avg_mastery,
                       (SELECT MAX(a.submitted_at) FROM answer_record a JOIN exercise e ON e.id = a.exercise_id
                        WHERE a.student_id = s.id AND e.course_id = ?) AS last_active,
                       (SELECT COUNT(*) FROM answer_record a JOIN exercise e ON e.id = a.exercise_id
                        WHERE a.student_id = s.id AND e.course_id = ? AND a.valid_flag = 1) AS answers,
                       (SELECT COUNT(DISTINCT CAST(a.submitted_at AS DATE)) FROM answer_record a
                        JOIN exercise e ON e.id = a.exercise_id
                        WHERE a.student_id = s.id AND e.course_id = ? AND a.valid_flag = 1
                          AND a.submitted_at >= ?) AS active_days
                FROM student s JOIN app_user u ON u.id = s.user_id
                WHERE s.class_id = ?
                """);
        LocalDateTime monthAgo = LocalDateTime.now().minusDays(30);
        List<Object> args = new ArrayList<>(List.of(courseId, courseId, courseId, courseId, monthAgo, classId));
        if (keyword != null && !keyword.isBlank()) {
            sqlText.append(" AND (u.name LIKE ? OR s.student_no LIKE ?)");
            args.add("%" + keyword.trim() + "%");
            args.add("%" + keyword.trim() + "%");
        }
        sqlText.append(" ORDER BY avg_mastery ASC, s.id ASC");
        List<Map<String, Object>> rows = sql.rows(sqlText.toString(), args.toArray());
        List<Map<String, Object>> result = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            long studentId = Sql.asLong(row.get("id"), 0);
            Double value = row.get("avgMastery") == null ? null : Sql.asDouble(row.get("avgMastery"), 0);
            if (kpId != null) {
                Map<String, Object> kp = sql.row("SELECT score FROM mastery WHERE student_id = ? AND kp_id = ?",
                        studentId, kpId);
                value = kp == null ? null : Sql.asDouble(kp.get("score"), 0);
            }
            Map<String, Object> latest = latestWarning(studentId);
            String warningStatus = latest == null ? null : String.valueOf(latest.get("status"));
            if (warning != null && !warning.isBlank() && !"ALL".equalsIgnoreCase(warning)) {
                boolean anyWarning = "true".equalsIgnoreCase(warning) || "1".equals(warning);
                if (anyWarning) {
                    if (latest == null) {
                        continue;
                    }
                } else if (latest == null || !warning.equalsIgnoreCase(warningStatus)) {
                    continue;
                }
            }
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("studentId", studentId);
            item.put("studentNo", row.get("studentNo"));
            item.put("name", row.get("name"));
            item.put("className", clazz == null ? null : sql.scalar("SELECT name FROM clazz WHERE id = ?",
                    String.class, classId));
            item.put("avgMastery", value == null ? null : MasteryService.round(value));
            item.put("level", value == null ? "UNKNOWN" : value < 0.4 ? "HIGH" : value < 0.6 ? "MEDIUM" : "LOW");
            item.put("answers", row.get("answers"));
            item.put("activeDays", row.get("activeDays"));
            item.put("lastActive", row.get("lastActive"));
            item.put("warning", latest != null);
            item.put("warningLevel", latest == null ? "NONE" : latest.get("level"));
            item.put("warningStatus", warningStatus);
            item.put("warningDetail", latest);
            result.add(item);
        }
        int from = Math.max(0, (page - 1) * size);
        if (from >= result.size()) {
            return List.of();
        }
        return result.subList(from, Math.min(result.size(), from + size));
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
