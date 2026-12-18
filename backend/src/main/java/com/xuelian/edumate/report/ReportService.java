package com.xuelian.edumate.report;

import com.xuelian.edumate.common.Sql;
import com.xuelian.edumate.meta.EnrollmentService;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 学习报告（FR-S-05）：按「学生 × 课程」聚合近 7/30 日学习行为、掌握度变化与改进建议。
 * 每个指标都带来源与算法说明（methodology），并配可执行的提升计划（plan），避免只给孤立数字。
 */
@Service
public class ReportService {

    private static final DateTimeFormatter DAY_CODE = DateTimeFormatter.ofPattern("MM-dd");

    private final Sql sql;
    private final EnrollmentService enrollment;

    public ReportService(Sql sql, EnrollmentService enrollment) {
        this.sql = sql;
        this.enrollment = enrollment;
    }

    public Map<String, Object> weekly(long studentId, Long courseId) {
        return report(studentId, courseId, 7);
    }

    public Map<String, Object> monthly(long studentId, Long courseId) {
        return report(studentId, courseId, 30);
    }

    public Map<String, Object> report(long studentId, Long courseIdArg, int days) {
        EnrollmentService.Enrollment course = enrollment.resolve(studentId, courseIdArg);
        long courseId = course.courseId();
        long classId = course.classId();
        LocalDate today = LocalDate.now();
        LocalDate fromDate = today.minusDays(days - 1L);
        LocalDateTime from = fromDate.atStartOfDay();

        Map<String, Object> student = sql.row("""
                SELECT s.id, s.name, s.class_id, s.student_no, c.name AS class_name, c.grade
                FROM student s LEFT JOIN clazz c ON c.id = s.class_id WHERE s.id = ?
                """, studentId);
        if (student == null) {
            student = Map.of("id", studentId);
        }
        Map<String, Object> studentView = new LinkedHashMap<>();
        studentView.put("studentId", studentId);
        studentView.put("studentNo", student.get("studentNo"));
        studentView.put("name", student.get("name"));
        studentView.put("className", course.className());
        studentView.put("grade", student.get("grade"));

        List<Map<String, Object>> answers = sql.rows("""
                SELECT a.is_correct, a.submitted_at, a.error_tag FROM answer_record a
                JOIN exercise e ON e.id = a.exercise_id
                WHERE a.student_id = ? AND e.course_id = ? AND a.valid_flag = 1 AND a.submitted_at >= ?
                """, studentId, courseId, from);
        int total = answers.size();
        int correct = (int) answers.stream().filter(r -> Sql.asLong(r.get("isCorrect"), 0) == 1).count();

        long studySec = sql.count("""
                SELECT COALESCE(SUM(duration_sec),0) FROM learning_activity
                WHERE student_id = ? AND occurred_at >= ?
                """, studentId, from);
        List<Map<String, Object>> activityDays = sql.rows("""
                SELECT DISTINCT CAST(occurred_at AS DATE) AS active_date FROM learning_activity
                WHERE student_id = ? AND occurred_at >= ?
                """, studentId, from);

        // 按日聚合：作答数 / 正确数 / 学习时长
        Map<String, int[]> answerByDay = new LinkedHashMap<>();
        for (Map<String, Object> row : answers) {
            String day = String.valueOf(row.get("submittedAt")).substring(0, 10);
            int[] bucket = answerByDay.computeIfAbsent(day, k -> new int[2]);
            bucket[0]++;
            if (Sql.asLong(row.get("isCorrect"), 0) == 1) {
                bucket[1]++;
            }
        }
        Map<String, Long> secByDay = new LinkedHashMap<>();
        for (Map<String, Object> row : sql.rows("""
                SELECT CAST(occurred_at AS DATE) AS d, COALESCE(SUM(duration_sec),0) AS sec
                FROM learning_activity WHERE student_id = ? AND occurred_at >= ?
                GROUP BY CAST(occurred_at AS DATE)
                """, studentId, from)) {
            secByDay.put(String.valueOf(row.get("d")), Sql.asLong(row.get("sec"), 0));
        }
        Map<String, Double> masteryByDay = new LinkedHashMap<>();
        for (Map<String, Object> row : sql.rows("""
                SELECT md.snapshot_date AS d, AVG(md.score) AS m FROM mastery_daily md
                JOIN knowledge_point k ON k.id = md.kp_id
                WHERE md.student_id = ? AND k.course_id = ? AND md.snapshot_date >= ?
                GROUP BY md.snapshot_date
                """, studentId, courseId, fromDate)) {
            masteryByDay.put(String.valueOf(row.get("d")), round(Sql.asDouble(row.get("m"), 0)));
        }

        List<Map<String, Object>> daily = new ArrayList<>();
        Double lastMastery = null;
        for (int i = 0; i < days; i++) {
            LocalDate day = fromDate.plusDays(i);
            String code = day.toString();
            int[] bucket = answerByDay.getOrDefault(code, new int[2]);
            int dayAnswers = bucket[0];
            int dayCorrect = bucket[1];
            long sec = secByDay.getOrDefault(code, 0L);
            Map<String, Object> point = new LinkedHashMap<>();
            point.put("date", code);
            point.put("label", day.format(DAY_CODE));
            point.put("answers", dayAnswers);
            point.put("correct", dayCorrect);
            point.put("accuracy", dayAnswers == 0 ? null : round(dayCorrect * 1.0 / dayAnswers));
            point.put("studyMinutes", Math.round(sec / 60.0));
            // 当日快照要等夜间 ETL 落库；当天/当天前一日往往还没有快照，若直接给 null，前端折线会在这里断掉。
            // 用「最近一次已知快照」向后填充（LOCF），并标记 masteryEstimated 让前端能说明这是沿用值。
            Double dayMastery = masteryByDay.get(code);
            if (dayMastery != null) {
                lastMastery = dayMastery;
            } else if (lastMastery != null) {
                dayMastery = lastMastery;
                point.put("masteryEstimated", true);
            }
            point.put("mastery", dayMastery);
            daily.add(point);
        }

        Double avg = sql.scalar("""
                SELECT AVG(m.score) FROM mastery m JOIN knowledge_point k ON k.id = m.kp_id
                WHERE m.student_id = ? AND k.course_id = ?
                """, Double.class, studentId, courseId);
        List<Map<String, Object>> classRows = enrollment.peersOf(studentId, courseId);
        Double classAvg = classRows.isEmpty() ? null
                : classRows.stream().mapToDouble(r -> Sql.asDouble(r.get("avgScore"), 0)).average().orElse(0);
        double myAvg = avg == null ? 0 : avg;
        int rank = 1;
        for (Map<String, Object> row : classRows) {
            if (Sql.asDouble(row.get("avgScore"), 0) > myAvg) {
                rank++;
            }
        }
        int classSize = (int) Math.max(classRows.size(), enrollment.classSizeOf(studentId, courseId));
        rank = Math.min(rank, Math.max(classSize, 1));

        Double startMastery = sql.scalar("""
                SELECT AVG(md.score) FROM mastery_daily md JOIN knowledge_point k ON k.id = md.kp_id
                WHERE md.student_id = ? AND k.course_id = ? AND md.snapshot_date = ?
                """, Double.class, studentId, courseId, fromDate);

        List<Map<String, Object>> weakRows = sql.rows("""
                SELECT m.kp_id, k.name AS kp_name, m.score, m.attempts, m.correct_count
                FROM mastery m JOIN knowledge_point k ON k.id = m.kp_id
                WHERE m.student_id = ? AND k.course_id = ? ORDER BY m.score ASC LIMIT 3
                """, studentId, courseId);
        List<Map<String, Object>> weakList = new ArrayList<>();
        for (Map<String, Object> w : weakRows) {
            long kpId = Sql.asLong(w.get("kpId"), 0);
            String tag = sql.scalar("""
                    SELECT a.error_tag FROM answer_record a JOIN exercise e ON e.id = a.exercise_id
                    WHERE a.student_id = ? AND a.is_correct = 0 AND a.valid_flag = 1 AND e.course_id = ?
                      AND e.kp_ids LIKE ?
                    GROUP BY a.error_tag ORDER BY COUNT(*) DESC LIMIT 1
                    """, String.class, studentId, courseId, "%" + kpId + "%");
            double score = Sql.asDouble(w.get("score"), 0);
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("kpId", kpId);
            item.put("kpName", w.get("kpName"));
            item.put("score", round(score));
            item.put("attempts", w.get("attempts"));
            item.put("correct", w.get("correctCount"));
            item.put("errorTag", tag);
            item.put("errorLabel", tagLabel(tag));
            item.put("advice", score < 0.6
                    ? "掌握度低于 0.6：先回看该知识点的定义与一个典型例题，再完成 3 道基础题巩固，最后做 2 道变式题检验。"
                    : "掌握度已达标但仍有错题：把错题按错因归类重做一遍，重点检查审题与计算步骤。");
            weakList.add(item);
        }

        List<Map<String, Object>> errorTags = new ArrayList<>();
        for (Map<String, Object> row : sql.rows("""
                SELECT a.error_tag, COUNT(*) AS c FROM answer_record a JOIN exercise e ON e.id = a.exercise_id
                WHERE a.student_id = ? AND e.course_id = ? AND a.is_correct = 0 AND a.valid_flag = 1
                  AND a.submitted_at >= ?
                GROUP BY a.error_tag ORDER BY c DESC
                """, studentId, courseId, from)) {
            String tag = String.valueOf(row.get("errorTag"));
            long c = Sql.asLong(row.get("c"), 0);
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("tag", tag);
            item.put("label", tagLabel(tag));
            item.put("count", c);
            item.put("share", total == 0 ? 0 : round(c * 1.0 / Math.max(1, total - correct)));
            item.put("advice", tagAdvice(tag));
            errorTags.add(item);
        }

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("answers", total);
        summary.put("correct", correct);
        summary.put("correctRate", total == 0 ? null : round(correct * 1.0 / total));
        summary.put("studyMinutes", Math.round(studySec / 60.0));
        summary.put("activeDays", activityDays.size());
        summary.put("avgMastery", avg == null ? null : round(avg));
        summary.put("classAvgMastery", classAvg == null ? null : round(classAvg));
        summary.put("masteryChange", avg == null || startMastery == null ? null : round(avg - startMastery));
        summary.put("rank", rank);
        summary.put("classSize", classSize);
        summary.put("gap", classAvg == null || avg == null ? null : round(avg - classAvg));

        Map<String, Object> range = new LinkedHashMap<>();
        range.put("from", fromDate.toString());
        range.put("to", today.toString());
        range.put("days", days);

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("student", studentView);
        data.put("course", course.toMap());
        data.put("courses", enrollment.courseOptions(studentId));
        data.put("range", range);
        data.put("summary", summary);
        data.put("methodology", methodology());
        data.put("daily", daily);
        data.put("weakKps", weakList);
        data.put("errorTags", errorTags);
        data.put("compare", compare(avg, classAvg, rank, classSize));
        data.put("suggestions", suggestions(total, correct, weakList, activityDays.size(), avg, classAvg));
        data.put("plan", plan(courseId, weakList, errorTags, total, correct));
        return data;
    }

    private List<Map<String, Object>> methodology() {
        List<Map<String, Object>> list = new ArrayList<>();
        list.add(method("correctRate", "正确率", "正确题数 ÷ 作答题数（仅统计本课程有效作答）", "answer_record + exercise"));
        list.add(method("avgMastery", "平均掌握度", "M' = 0.3 × 近 5 次作答正确率 + 0.7 × 上一次掌握度，初始 0.5，逐题递推", "answer_record 递推，落库 mastery"));
        list.add(method("masteryChange", "掌握度变化", "区间末平均掌握度 − 区间首日平均掌握度", "mastery_daily 每日快照"));
        list.add(method("studyMinutes", "学习时长", "Σ 单次作答耗时 ÷ 60（秒），只统计有效作答", "answer_record.duration_sec"));
        list.add(method("activeDays", "活跃天数", "本课程内有作答或学习行为的自然日数量", "answer_record / learning_activity"));
        list.add(method("rank", "班级排名", "同班同课程平均掌握度从高到低排序，自己前面的学生数 + 1", "student_course + mastery"));
        list.add(method("errorTags", "错因分布", "错题按错误标签计数，占比 = 该错因错题数 ÷ 错题总数", "answer_record.error_tag"));
        return list;
    }

    private Map<String, Object> method(String key, String label, String formula, String source) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("key", key);
        m.put("label", label);
        m.put("formula", formula);
        m.put("source", source);
        return m;
    }

    private Map<String, Object> compare(Double avg, Double classAvg, int rank, int classSize) {
        Map<String, Object> c = new LinkedHashMap<>();
        c.put("mastery", avg == null ? null : round(avg));
        c.put("classAvg", classAvg == null ? null : round(classAvg));
        c.put("gap", avg == null || classAvg == null ? null : round(avg - classAvg));
        c.put("rank", rank);
        c.put("classSize", classSize);
        c.put("percentile", classSize <= 1 ? null : round(1 - (rank - 1.0) / classSize));
        c.put("verdict", avg == null || classAvg == null ? "暂无足够数据对比班级水平"
                : avg >= classAvg + 0.05 ? "高于班级平均水平"
                : avg >= classAvg - 0.05 ? "与班级平均水平基本持平" : "低于班级平均水平");
        return c;
    }

    private List<String> suggestions(int total, int correct, List<Map<String, Object>> weak,
                                     int activeDays, Double avg, Double classAvg) {
        List<String> list = new ArrayList<>();
        if (total == 0) {
            list.add("本周期内还没有本课程的作答记录：先完成今日学习路径中的 1 个知识点、做 3 道练习，报告才会产生有效数据。");
            return list;
        }
        if (activeDays < 3) {
            list.add("本周期只活跃了 " + activeDays + " 天，建议把练习拆成每天 15 分钟，连续 5 天比一次做 1 小时更有效。");
        }
        double rate = correct * 1.0 / total;
        if (rate < 0.6) {
            list.add("正确率 " + Math.round(rate * 100) + "% 偏低：不要继续刷题，先用错题本按错因归类复盘 10 分钟，再做同类题。");
        } else if (rate < 0.8) {
            list.add("正确率 " + Math.round(rate * 100) + "% 处于提升期：把错题对应的知识点各补 2 道变式题，把正确率推到 80% 以上。");
        } else {
            list.add("正确率 " + Math.round(rate * 100) + "% 已经不错：可以尝试提高难度（+0.1～0.2），保持挑战性。");
        }
        if (!weak.isEmpty()) {
            Map<String, Object> first = weak.get(0);
            list.add("最薄弱的知识点是「" + first.get("kpName") + "」（掌握度 " + first.get("score")
                    + "）：按今日路径顺序完成该知识点练习，掌握度到 0.6 后再进入下一个。");
        }
        if (avg != null && classAvg != null) {
            list.add(avg < classAvg
                    ? "你的平均掌握度比班级低 " + Math.round((classAvg - avg) * 100) + " 个百分点，重点补齐薄弱知识点即可缩小差距。"
                    : "你的平均掌握度高于班级平均 " + Math.round((avg - classAvg) * 100) + " 个百分点，可以尝试帮同学讲解来巩固理解。");
        }
        return list;
    }

    private List<Map<String, Object>> plan(long courseId, List<Map<String, Object>> weak,
                                           List<Map<String, Object>> errorTags, int total, int correct) {
        List<Map<String, Object>> plan = new ArrayList<>();
        if (!weak.isEmpty()) {
            Map<String, Object> first = weak.get(0);
            plan.add(step(1, "补齐最薄弱知识点",
                    "完成「" + first.get("kpName") + "」的 5 道练习（3 基础 + 2 变式），答错立刻看解析并记录错因。",
                    "/student/path"));
        }
        if (!errorTags.isEmpty()) {
            plan.add(step(plan.size() + 1, "针对主要错因专项训练",
                    "本周期最主要的错因是「" + errorTags.get(0).get("label") + "」，按错题本筛选同类错题重做，直到连续两题全对。",
                    "/student/mistakes"));
        }
        if (total < 5) {
            plan.add(step(plan.size() + 1, "建立稳定反馈节奏",
                    "今天先完成推荐练习 5 题，让系统收集足够数据用于更新掌握度。",
                    "/student/practice"));
        } else if (total > 0 && correct * 1.0 / total >= 0.8) {
            plan.add(step(plan.size() + 1, "适度提高难度",
                    "下一次练习把难度偏好调到 +0.1，保持正确率在 70%～85% 之间最有利于提升。",
                    "/student/practice"));
        } else {
            plan.add(step(plan.size() + 1, "用答疑解决卡点",
                    "遇到看不懂的解析，直接把题目或概念发给智能答疑，要求「先讲思路再给答案」。",
                    "/student/qa"));
        }
        return plan;
    }

    private Map<String, Object> step(int index, String title, String detail, String path) {
        Map<String, Object> s = new LinkedHashMap<>();
        s.put("step", index);
        s.put("title", title);
        s.put("detail", detail);
        s.put("path", path);
        return s;
    }

    private static String tagLabel(String tag) {
        if (tag == null) {
            return "未标注";
        }
        return switch (tag) {
            case "CONCEPT" -> "概念不清";
            case "CALCULATION" -> "计算错误";
            case "CARELESS" -> "审题错误";
            case "METHOD" -> "方法不当";
            default -> tag;
        };
    }

    private static String tagAdvice(String tag) {
        if (tag == null) {
            return "把错题重做一遍并标注错因，方便下次针对性复习。";
        }
        return switch (tag) {
            case "CONCEPT" -> "回到教材对应小节，先用自己的话复述定义，再做 2 道概念辨析题。";
            case "CALCULATION" -> "放慢计算步骤，每步写清楚中间结果，做完用逆运算或代入法验算。";
            case "CARELESS" -> "答题前圈出题干关键词（如「不正确」「时间复杂度」），提交前再读一遍问题。";
            case "METHOD" -> "先判断题目属于哪类方法（遍历/分治/动态规划等），对照例题总结解题模板。";
            default -> "把错题重做一遍并标注错因，方便下次针对性复习。";
        };
    }

    private static double round(double v) {
        return Math.round(v * 1000) / 1000.0;
    }
}
