package com.xuelian.edumate.analysis;

import com.xuelian.edumate.common.BizException;
import com.xuelian.edumate.common.ErrorCodes;
import com.xuelian.edumate.common.Sql;
import com.xuelian.edumate.meta.EnrollmentService;
import com.xuelian.edumate.meta.MetaService;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 学生画像（FR-S-01）：基础信息、指标、趋势、知识点分组、错因聚合。
 * 所有指标都按"学生在修课程"隔离：同一学生在不同课程下的作答、掌握度、班级排名互不影响。
 */
@Service
public class ProfileService {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("MM-dd");
    private static final DateTimeFormatter ISO = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final Map<String, String> TAG_LABELS = Map.of(
            "CONCEPT", "概念不清", "CALCULATION", "计算失误", "CARELESS", "审题粗心",
            "METHOD", "方法不当", "UNKNOWN", "未标注");

    private final Sql sql;
    private final MetaService meta;
    private final MasteryService mastery;
    private final EnrollmentService enrollment;

    public ProfileService(Sql sql, MetaService meta, MasteryService mastery, EnrollmentService enrollment) {
        this.sql = sql;
        this.meta = meta;
        this.mastery = mastery;
        this.enrollment = enrollment;
    }

    public Map<String, Object> profile(long studentId) {
        return profile(studentId, null);
    }

    public Map<String, Object> profile(long studentId, Long courseId) {
        Map<String, Object> student = sql.row("""
                SELECT s.id, s.student_no, s.name, s.class_id, u.name AS user_name, c.grade, c.name AS class_name
                FROM student s JOIN app_user u ON u.id = s.user_id
                LEFT JOIN clazz c ON c.id = s.class_id
                WHERE s.id = ?
                """, studentId);
        if (student == null) {
            throw BizException.notFound(ErrorCodes.PROF_INVALID, "学生不存在");
        }
        EnrollmentService.Enrollment course = enrollment.resolve(studentId, courseId);
        long courseIdValue = course.courseId();
        long classId = course.classId();

        List<Map<String, Object>> kps = meta.knowledgePoints(courseIdValue, studentId);
        Map<Long, Map<String, Object>> masteryRows = mastery.masteryOf(studentId);

        List<Map<String, Object>> answers = sql.rows("""
                SELECT a.*, e.course_id, e.kp_ids, e.title AS exercise_title, e.type AS exercise_type
                FROM answer_record a JOIN exercise e ON e.id = a.exercise_id
                WHERE a.student_id = ? AND a.valid_flag = 1 AND e.course_id = ?
                ORDER BY a.submitted_at
                """, studentId, courseIdValue);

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
            group.put("weight", kp.get("weight"));
            group.put("score", score == null ? null : MasteryService.round(score));
            group.put("status", status(score));
            group.put("attempts", attempts);
            group.put("correct", correct);
            group.put("accuracy", attempts == 0 ? null : Math.round(correct * 1000.0 / attempts) / 1000.0);
            group.put("errorCount", errorCount.getOrDefault(kpId, 0));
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

        int totalKp = kps.size();
        double avg = scored.stream().mapToDouble(Double::doubleValue).average().orElse(0);
        List<Map<String, Object>> peers = enrollment.peersOf(studentId, courseIdValue);
        long classSize = Math.max(enrollment.classSizeOf(studentId, courseIdValue), peers.size());
        long rank = Math.min(rankIn(peers, studentId), Math.max(classSize, 1));

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("avgMastery", MasteryService.round(avg));
        summary.put("evaluatedKp", scored.size());
        summary.put("totalKp", totalKp);
        summary.put("coverage", totalKp == 0 ? 0 : Math.round(scored.size() * 1000.0 / totalKp) / 1000.0);
        summary.put("correctRate", totalAnswers == 0 ? 0 : Math.round(correctCount * 1000.0 / totalAnswers) / 1000.0);
        summary.put("totalAnswers", totalAnswers);
        summary.put("studyMinutes", Math.round(studySeconds / 60.0));
        summary.put("studyDays", days.size());
        summary.put("weakCount", scored.stream().filter(s -> s < 0.4).count());
        summary.put("rank", rank);
        summary.put("classSize", classSize);
        summary.put("warning", warningLevel(avg));
        summary.put("pathDone7d", sql.count("""
                SELECT COUNT(*) FROM path_task p JOIN knowledge_point k ON k.id = p.kp_id
                WHERE p.student_id = ? AND p.status = 'DONE' AND k.course_id = ?
                  AND p.task_date >= ?
                """, studentId, courseIdValue, LocalDate.now().minusDays(7)));

        List<Map<String, Object>> trend = trend(studentId, courseIdValue, answers, daily);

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

        List<Map<String, Object>> insights = insights(summary, groups, errorTags);
        List<Map<String, Object>> plan = plan(studentId, groups, errorTags, courseIdValue);

        Map<String, Object> identity = new LinkedHashMap<>();
        identity.put("studentId", studentId);
        identity.put("studentNo", student.get("studentNo"));
        identity.put("name", student.getOrDefault("userName", student.get("name")));
        identity.put("className", course.className());
        identity.put("courseName", course.courseName());
        identity.put("grade", student.get("grade"));

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("student", identity);
        data.put("course", course.toMap());
        data.put("courses", enrollment.courseOptions(studentId));
        data.put("summary", summary);
        data.put("trend", trend);
        data.put("groups", groups);
        data.put("errorTags", errorTags);
        data.put("insights", insights);
        data.put("plan", plan);
        return data;
    }

    /**
     * 14 天趋势。掌握度取 mastery_daily 的每日快照（与递推公式同源）；
     * 老库没有快照时退化为"累计正确率贝叶斯平滑"，并在 basis 字段里说明，避免两套数字对不上。
     */
    private List<Map<String, Object>> trend(long studentId, long courseId, List<Map<String, Object>> answers,
                                            Map<LocalDate, int[]> daily) {
        LocalDate today = LocalDate.now();
        LocalDate from = today.minusDays(13);
        Map<String, Double> snapshots = new HashMap<>();
        for (Map<String, Object> row : sql.rows("""
                SELECT md.snapshot_date, AVG(md.score) AS score FROM mastery_daily md
                JOIN knowledge_point k ON k.id = md.kp_id
                WHERE md.student_id = ? AND k.course_id = ? AND md.snapshot_date >= ?
                GROUP BY md.snapshot_date
                """, studentId, courseId, from)) {
            snapshots.put(String.valueOf(row.get("snapshotDate")), Sql.asDouble(row.get("score"), 0));
        }
        boolean hasSnapshot = !snapshots.isEmpty();
        List<Map<String, Object>> trend = new ArrayList<>();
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
            point.put("day", ISO.format(day));
            Double snap = snapshots.get(ISO.format(day));
            point.put("mastery", snap != null ? MasteryService.round(snap)
                    : MasteryService.round((0.5 * 5 + upCorrect) / (5 + upTo)));
            point.put("answers", d.length == 0 ? 0 : d[0]);
            point.put("accuracy", d.length == 0 ? null : Math.round(d[1] * 1000.0 / d[0]) / 1000.0);
            trend.add(point);
        }
        if (!hasSnapshot) {
            // 无快照的老库：把趋势口径告诉前端，避免把平滑值当成真实快照
            trend.forEach(p -> p.put("estimated", true));
        }
        return trend;
    }

    /** 指标说明：每个数字都带数据来源、计算方法、结论建议与可执行入口。 */
    private List<Map<String, Object>> insights(Map<String, Object> summary, List<Map<String, Object>> groups,
                                               List<Map<String, Object>> errorTags) {
        List<Map<String, Object>> list = new ArrayList<>();
        double avg = Sql.asDouble(summary.get("avgMastery"), 0);
        int evaluated = (int) Sql.asLong(summary.get("evaluatedKp"), 0);
        int totalKp = (int) Sql.asLong(summary.get("totalKp"), 0);
        long answers = Sql.asLong(summary.get("totalAnswers"), 0);
        double rate = Sql.asDouble(summary.get("correctRate"), 0);
        long weak = Sql.asLong(summary.get("weakCount"), 0);
        long rank = Sql.asLong(summary.get("rank"), 0);
        long classSize = Sql.asLong(summary.get("classSize"), 0);

        String masteryAdvice;
        if (answers == 0) {
            masteryAdvice = "还没有作答记录，先完成 5 道练习，系统才能给出可信的掌握度。";
        } else if (avg < 0.4) {
            masteryAdvice = "整体处于薄弱区间，建议先用学习路径补齐基础知识点，再挑战综合题。";
        } else if (avg < 0.6) {
            masteryAdvice = "基础尚可但未达标，建议每天固定 2 个薄弱知识点专项练习，预计 1-2 周可达标。";
        } else {
            masteryAdvice = "已超过达标线（0.6），建议把练习难度提高一档，冲击 0.85 以上。";
        }
        list.add(metric("avgMastery", "平均掌握度", summary.get("avgMastery"), "",
                "作答记录 answer_record → 按知识点递推（已评估 " + evaluated + "/" + totalKp + " 个知识点）",
                "M' = 0.3 × 近 5 次正确率 + 0.7 × 上一次掌握度，每个知识点独立计算，初值 0.5",
                masteryAdvice, "看薄弱知识点", "/student/profile"));

        list.add(metric("correctRate", "练习正确率", summary.get("correctRate"), "",
                "近 14 天有效作答 answer_record 的 is_correct",
                "正确题数 ÷ 总题数（valid_flag=1）",
                rate >= 0.8 ? "正确率不错，可以尝试更高难度题目。" :
                        rate >= 0.6 ? "正确率刚过及格线，建议把错题按错因归类后再练一遍。"
                                : "正确率偏低，先回看错题解析，不要盲目刷题。",
                "去错题本", "/student/mistakes"));

        list.add(metric("totalAnswers", "练习量", summary.get("totalAnswers"), "题",
                "近 14 天 answer_record 计数",
                "按提交时间统计，同一题重复作答也计入（用于反映练习投入）",
                answers < 20 ? "练习量偏少，建议每天至少 5 题，形成稳定反馈。" : "练习量达标，保持节奏即可。",
                "去练习中心", "/student/practice"));

        list.add(metric("studyMinutes", "学习时长", summary.get("studyMinutes"), "分钟",
                "作答记录的 duration_sec 累加（不含离线阅读）",
                "每道题的作答秒数求和 ÷ 60，四舍五入",
                Sql.asLong(summary.get("studyMinutes"), 0) < 60
                        ? "单次学习时长偏短，建议每次 25 分钟一个知识点，减少碎片化。"
                        : "学习投入稳定，注意每 25 分钟休息一次保持专注。",
                "去学习路径", "/student/path"));

        String rankText = classSize <= 0 ? "暂无班级数据"
                : "班级（同课程 " + classSize + " 人）第 " + rank + " 名，处于前 "
                + Math.max(1, Math.round(rank * 100.0 / classSize)) + "%";
        list.add(metric("rank", "班级排名", rank, "",
                "同班同课程学生的平均掌握度排序",
                "按学生平均掌握度降序，rank = 名次（仅统计已评估学生）",
                classSize <= 0 ? "没有可比同学，先完成练习。"
                        : rank <= Math.max(1, classSize / 3) ? "排名靠前，可尝试挑战拔高题保持优势。"
                        : "排名中后段，优先补 " + weak + " 个薄弱知识点，提升最快。",
                "看班级位置", "/student/profile"));

        if (!errorTags.isEmpty()) {
            Map<String, Object> top = errorTags.get(0);
            list.add(metric("topErrorTag", "主要失分原因", top.get("label"), "",
                    "错题 answer_record.error_tag 聚合",
                    "按错因标签计数并计算占比",
                    "“" + top.get("label") + "”占错题的 " + Math.round(Sql.asDouble(top.get("share"), 0) * 100)
                            + "%，建议先针对这一类错因做专项复盘。",
                    "复盘错题", "/student/mistakes"));
        }
        return list;
    }

    /** 今日三步提升计划：薄弱知识点 → 练习量 → 错因复盘，均给出可点击入口。 */
    private List<Map<String, Object>> plan(long studentId, List<Map<String, Object>> groups,
                                            List<Map<String, Object>> errorTags, long courseId) {
        List<Map<String, Object>> plan = new ArrayList<>();
        List<Map<String, Object>> weak = groups.stream()
                .filter(g -> g.get("score") != null)
                .sorted(Comparator.comparingDouble(g -> Sql.asDouble(g.get("score"), 1)))
                .limit(2).toList();
        for (Map<String, Object> g : weak) {
            Map<String, Object> step = new LinkedHashMap<>();
            step.put("title", "巩固「" + g.get("name") + "」");
            step.put("detail", "当前掌握度 " + g.get("score") + "，建议先看 1 道例题再练 3 道同类题");
            step.put("action", "开始练习");
            step.put("path", "/student/path");
            plan.add(step);
        }
        Map<String, Object> practice = new LinkedHashMap<>();
        practice.put("title", "完成今日 5 道练习");
        practice.put("detail", "推荐列表按「同知识点 + 难度接近 + 未做过」排序，做完会立即更新掌握度");
        practice.put("action", "去练习");
        practice.put("path", "/student/practice");
        plan.add(practice);
        Map<String, Object> review = new LinkedHashMap<>();
        review.put("title", errorTags.isEmpty() ? "整理错题本" : "复盘「" + errorTags.get(0).get("label") + "」类错题");
        review.put("detail", errorTags.isEmpty() ? "把做错的题收进错题本，按错因标签复习"
                : "该类错因占错题 " + Math.round(Sql.asDouble(errorTags.get(0).get("share"), 0) * 100) + "%，优先突破");
        review.put("action", "打开错题本");
        review.put("path", "/student/mistakes");
        plan.add(review);
        return plan;
    }

    private Map<String, Object> metric(String key, String label, Object value, String unit, String source,
                                        String method, String advice, String action, String actionPath) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("key", key);
        item.put("label", label);
        item.put("value", value);
        item.put("unit", unit);
        item.put("source", source);
        item.put("method", method);
        item.put("advice", advice);
        item.put("action", action);
        item.put("actionPath", actionPath);
        return item;
    }

    /**
     * 排名口径：优先「学生行政班 + 该课程」的同学，样本太少（跨课程选课时行政班里可能没人修这门课）时
     * 退化为「该课程该班级花名册」，保证排名与分母始终来自同一批学生（见 {@link EnrollmentService#peersOf}）。
     */
    public long rankIn(List<Map<String, Object>> peers, long studentId) {
        List<Map<String, Object>> sorted = new ArrayList<>(peers);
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
