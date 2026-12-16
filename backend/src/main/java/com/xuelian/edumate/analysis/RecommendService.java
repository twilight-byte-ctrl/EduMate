package com.xuelian.edumate.analysis;

import com.xuelian.edumate.common.Sql;
import com.xuelian.edumate.meta.EnrollmentService;
import com.xuelian.edumate.meta.MetaService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 个性化推荐（FR-D-03）。
 * 相似度：基于共同作答学生的余弦相似度，除以 log(1+热度)，离线写入 item_similarity；
 * 冷启动（交互 < 5 次）：知识点内容相似 + 难度匹配 + 班级热门；
 * 常规：0.55×知识点薄弱度 + 0.25×与错题的相似度 + 0.2×难度匹配。
 */
@Service
public class RecommendService {

    private final Sql sql;
    private final MasteryService mastery;
    private final MetaService meta;
    private final EnrollmentService enrollment;

    public RecommendService(Sql sql, MasteryService mastery, MetaService meta, EnrollmentService enrollment) {
        this.sql = sql;
        this.mastery = mastery;
        this.meta = meta;
        this.enrollment = enrollment;
    }

    /** 全量重算题目相似度（ETL 任务调用）。 */
    @Transactional
    public int recomputeSimilarity() {
        List<Map<String, Object>> exercises = sql.rows("""
                SELECT e.id, e.kp_ids, e.course_id FROM exercise e WHERE e.status = 'PUBLISHED'
                """);
        Map<Long, Set<Long>> users = new LinkedHashMap<>();
        Map<Long, Set<Long>> kps = new LinkedHashMap<>();
        Map<Long, Long> popularity = new LinkedHashMap<>();
        for (Map<String, Object> ex : exercises) {
            long id = Sql.asLong(ex.get("id"), 0);
            users.put(id, new HashSet<>());
            kps.put(id, new HashSet<>(MetaService.parseIds(String.valueOf(ex.get("kpIds")))));
        }
        for (Map<String, Object> row : sql.rows("SELECT exercise_id, student_id FROM answer_record WHERE valid_flag = 1")) {
            long exId = Sql.asLong(row.get("exerciseId"), 0);
            if (users.containsKey(exId)) {
                users.get(exId).add(Sql.asLong(row.get("studentId"), 0));
                popularity.merge(exId, 1L, Long::sum);
            }
        }
        sql.update("DELETE FROM item_similarity");
        List<Object[]> batch = new ArrayList<>();
        for (Long a : users.keySet()) {
            List<Map.Entry<Long, Double>> scores = new ArrayList<>();
            for (Long b : users.keySet()) {
                if (a.equals(b)) {
                    continue;
                }
                Set<Long> ua = users.get(a);
                Set<Long> ub = users.get(b);
                double cosine = 0;
                if (!ua.isEmpty() && !ub.isEmpty()) {
                    Set<Long> inter = new HashSet<>(ua);
                    inter.retainAll(ub);
                    cosine = inter.size() / Math.sqrt((double) ua.size() * ub.size());
                }
                Set<Long> ka = kps.get(a);
                Set<Long> kb = kps.get(b);
                double jaccard = 0;
                if (!ka.isEmpty() && !kb.isEmpty()) {
                    Set<Long> inter = new HashSet<>(ka);
                    inter.retainAll(kb);
                    Set<Long> union = new HashSet<>(ka);
                    union.addAll(kb);
                    jaccard = inter.size() / (double) union.size();
                }
                double score = cosine / Math.log(1 + popularity.getOrDefault(b, 1L) + 1.0);
                if (score <= 0) {
                    score = jaccard * 0.2;
                }
                if (score > 0.0001) {
                    scores.add(Map.entry(b, score));
                }
            }
            scores.sort(Map.Entry.<Long, Double>comparingByValue().reversed());
            for (int i = 0; i < Math.min(20, scores.size()); i++) {
                batch.add(new Object[]{a, scores.get(i).getKey(), round5(scores.get(i).getValue())});
            }
        }
        sql.batch("INSERT INTO item_similarity(exercise_id, similar_id, score) VALUES (?,?,?)", batch);
        return batch.size();
    }

    public List<Map<String, Object>> similar(long exerciseId, int limit) {
        List<Map<String, Object>> rows = sql.rows("""
                SELECT s.similar_id, s.score, e.title, e.type, e.difficulty, e.kp_ids
                FROM item_similarity s JOIN exercise e ON e.id = s.similar_id
                WHERE s.exercise_id = ? AND e.status = 'PUBLISHED'
                ORDER BY s.score DESC LIMIT ?
                """, exerciseId, Math.min(20, Math.max(1, limit)));
        if (rows.isEmpty()) {
            Map<Long, Set<Long>> kps = new HashMap<>();
            for (Map<String, Object> ex : sql.rows("SELECT id, kp_ids FROM exercise WHERE status = 'PUBLISHED'")) {
                kps.put(Sql.asLong(ex.get("id"), 0), new HashSet<>(MetaService.parseIds(String.valueOf(ex.get("kpIds")))));
            }
            Set<Long> base = kps.getOrDefault(exerciseId, Set.of());
            for (Map.Entry<Long, Set<Long>> entry : kps.entrySet()) {
                if (entry.getKey() == exerciseId || base.isEmpty()) {
                    continue;
                }
                Set<Long> inter = new HashSet<>(base);
                inter.retainAll(entry.getValue());
                if (inter.isEmpty()) {
                    continue;
                }
                Set<Long> union = new HashSet<>(base);
                union.addAll(entry.getValue());
                rows.add(Map.of("similarId", entry.getKey(), "score", round5(inter.size() / (double) union.size()),
                        "title", meta.exerciseBrief(entry.getKey()).get("title")));
            }
            rows.sort((x, y) -> Double.compare(Sql.asDouble(y.get("score"), 0), Sql.asDouble(x.get("score"), 0)));
            rows = rows.subList(0, Math.min(limit, rows.size()));
        }
        return rows;
    }

    public Map<String, Object> recommend(long studentId, int count) {
        return recommend(studentId, count, null);
    }

    public Map<String, Object> recommend(long studentId, int count, Long courseIdArg) {
        int limit = Math.min(20, Math.max(1, count));
        List<Map<String, Object>> answeredRows = sql.rows("""
                SELECT DISTINCT a.exercise_id FROM answer_record a WHERE a.student_id = ? AND a.valid_flag = 1
                """, studentId);
        Set<Long> answered = new HashSet<>();
        answeredRows.forEach(r -> answered.add(Sql.asLong(r.get("exerciseId"), 0)));
        int interactions = answered.size();
        boolean coldStart = interactions < 5;

        Map<String, Object> student = sql.row("SELECT c.name AS class_name FROM student s LEFT JOIN clazz c ON c.id = s.class_id WHERE s.id = ?", studentId);
        if (student == null) {
            return Map.of("strategy", "WEAK", "coldStart", true, "items", List.of());
        }
        EnrollmentService.Enrollment enrollment = this.enrollment.resolve(studentId, courseIdArg);
        long courseId = enrollment.courseId();
        long classId = enrollment.classId();
        Map<Long, Double> masteryMap = new LinkedHashMap<>();
        mastery.masteryOf(studentId).forEach((k, v) -> masteryMap.put(k, Sql.asDouble(v.get("score"), 0)));

        List<Map<String, Object>> exerciseRows = sql.rows("""
                SELECT e.*, (SELECT COUNT(*) FROM answer_record a JOIN student s ON s.id = a.student_id
                             WHERE a.exercise_id = e.id AND a.valid_flag = 1 AND s.class_id = ?) AS class_pop
                FROM exercise e WHERE e.course_id = ? AND e.status = 'PUBLISHED'
                """, classId, courseId);
        long maxPop = exerciseRows.stream().mapToLong(r -> Sql.asLong(r.get("classPop"), 0)).max().orElse(1);
        Map<Long, Map<String, Object>> exById = new LinkedHashMap<>();
        for (Map<String, Object> ex : exerciseRows) {
            exById.put(Sql.asLong(ex.get("id"), 0), ex);
        }

        // 学生错题集合
        Map<Long, Double> wrongSim = new HashMap<>();
        for (Map<String, Object> row : sql.rows("""
                SELECT DISTINCT exercise_id FROM answer_record WHERE student_id = ? AND valid_flag = 1 AND is_correct = 0
                """, studentId)) {
            long wrongId = Sql.asLong(row.get("exerciseId"), 0);
            for (Map<String, Object> sim : sql.rows("SELECT similar_id, score FROM item_similarity WHERE exercise_id = ?", wrongId)) {
                wrongSim.merge(Sql.asLong(sim.get("similarId"), 0), Sql.asDouble(sim.get("score"), 0), Math::max);
            }
        }

        double targetDifficulty = 0.55;
        Map<String, Object> avgDiff = sql.row("""
                SELECT AVG(e.difficulty) AS d FROM answer_record a JOIN exercise e ON e.id = a.exercise_id
                WHERE a.student_id = ? AND a.valid_flag = 1
                """, studentId);
        if (avgDiff != null && avgDiff.get("d") != null) {
            targetDifficulty = Sql.asDouble(avgDiff.get("d"), 0.55);
        }

        Map<Long, String> kpNames = new HashMap<>();
        for (Map<String, Object> kp : sql.rows("SELECT id, name FROM knowledge_point WHERE course_id = ?", courseId)) {
            kpNames.put(Sql.asLong(kp.get("id"), 0), String.valueOf(kp.get("name")));
        }

        record Item(Map<String, Object> ex, double score, Map<String, Object> factors, String reason) {
        }
        List<Item> items = new ArrayList<>();
        for (Map<String, Object> ex : exerciseRows) {
            long id = Sql.asLong(ex.get("id"), 0);
            if (answered.contains(id)) {
                continue;
            }
            List<Long> kpIds = MetaService.parseIds(String.valueOf(ex.get("kpIds")));
            double weakness = 0;
            String weakKpName = null;
            for (Long kpId : kpIds) {
                double m = masteryMap.getOrDefault(kpId, 0.45);
                if (1 - m > weakness) {
                    weakness = 1 - m;
                    weakKpName = kpNames.get(kpId);
                }
            }
            double cf = wrongSim.getOrDefault(id, 0.0);
            double difficulty = Sql.asDouble(ex.get("difficulty"), 0.5);
            double diffMatch = 1 - Math.abs(difficulty - targetDifficulty);
            double pop = Sql.asLong(ex.get("classPop"), 0) / (double) Math.max(1, maxPop);
            double score;
            String strategy;
            if (coldStart) {
                score = 0.5 * weakness + 0.3 * diffMatch + 0.2 * pop;
                strategy = "WEAK";
            } else {
                score = 0.55 * weakness + 0.25 * Math.min(1, cf * 4) + 0.2 * diffMatch;
                strategy = "CF";
            }
            String reason;
            if (weakness >= 0.5 && weakKpName != null) {
                reason = "针对薄弱知识点「" + weakKpName + "」";
            } else if (cf > 0.05) {
                reason = "与你近期做错的题目相似";
            } else if (coldStart) {
                reason = "难度匹配，适合当前水平";
            } else {
                reason = "综合你的薄弱点与难度偏好推荐";
            }
            Map<String, Object> factors = new LinkedHashMap<>();
            factors.put("kpWeakness", round5(weakness));
            factors.put("cfScore", round5(cf));
            factors.put("difficultyMatch", round5(diffMatch));
            factors.put("popularity", round5(pop));
            factors.put("strategy", strategy);
            items.add(new Item(ex, score, factors, reason));
        }
        items.sort((x, y) -> Double.compare(y.score(), x.score()));
        List<Map<String, Object>> result = new ArrayList<>();
        sql.update("DELETE FROM recommendation WHERE student_id = ?", studentId);
        List<Object[]> batch = new ArrayList<>();
        for (int i = 0; i < Math.min(limit, items.size()); i++) {
            Item item = items.get(i);
            long exerciseId = Sql.asLong(item.ex().get("id"), 0);
            Map<String, Object> view = new LinkedHashMap<>();
            view.put("exerciseId", exerciseId);
            view.put("title", item.ex().get("title"));
            view.put("type", item.ex().get("type"));
            view.put("difficulty", item.ex().get("difficulty"));
            view.put("kpName", item.ex().get("kpIds") == null ? null
                    : kpNames.getOrDefault(MetaService.parseIds(String.valueOf(item.ex().get("kpIds"))).stream().findFirst().orElse(-1L), null));
            view.put("score", round5(item.score()));
            view.put("reason", item.reason());
            view.put("factors", item.factors());
            result.add(view);
            batch.add(new Object[]{studentId, exerciseId, round5(item.score()), item.reason(),
                    coldStart ? "WEAK" : "CF", LocalDateTime.now()});
        }
        sql.batch("""
                INSERT INTO recommendation(student_id, exercise_id, score, reason, strategy, created_at)
                VALUES (?,?,?,?,?,?)
                """, batch);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("strategy", coldStart ? "WEAK" : "CF");
        data.put("coldStart", coldStart);
        data.put("course", enrollment.toMap());
        data.put("items", result);
        return data;
    }

    public Map<String, Object> explain(long studentId, long exerciseId) {
        Map<String, Object> rec = sql.row("""
                SELECT * FROM recommendation WHERE student_id = ? AND exercise_id = ? ORDER BY created_at DESC LIMIT 1
                """, studentId, exerciseId);
        Map<String, Object> data = new LinkedHashMap<>();
        if (rec != null) {
            data.put("exerciseId", exerciseId);
            data.put("score", rec.get("score"));
            data.put("reason", rec.get("reason"));
            data.put("source", "recommendation");
        } else {
            data.put("exerciseId", exerciseId);
            data.put("score", 0);
            data.put("reason", "该题目不在最近推荐列表中，可参考知识点薄弱度与相似题分析");
            data.put("source", "fallback");
        }
        data.put("similar", similar(exerciseId, 5));
        return data;
    }

    private static double round5(double v) {
        return Math.round(v * 100000.0) / 100000.0;
    }
}