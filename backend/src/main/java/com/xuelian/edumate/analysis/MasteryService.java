package com.xuelian.edumate.analysis;

import com.xuelian.edumate.common.Sql;
import com.xuelian.edumate.config.AppProps;
import com.xuelian.edumate.meta.MetaService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 掌握度计算（FR-D-02）。
 * 递推公式：M_t = α × 近 N 次正确率 + (1-α) × M_{t-1}，α=0.3，N=5，初值 0.5。
 * 每个知识点独立维护窗口与历史值。
 */
@Service
public class MasteryService {

    private final Sql sql;
    private final AppProps props;

    public MasteryService(Sql sql, AppProps props) {
        this.sql = sql;
        this.props = props;
    }

    /** 全量重算（ETL 任务、演示数据生成后调用）。 */
    @Transactional
    public int recomputeAll() {
        Map<Long, List<Long>> exerciseKps = exerciseKps();
        List<Map<String, Object>> students = sql.rows("SELECT id FROM student ORDER BY id");
        List<Map<String, Object>> records = sql.rows("""
                SELECT student_id, exercise_id, is_correct, submitted_at
                FROM answer_record WHERE valid_flag = 1
                ORDER BY student_id, submitted_at, id
                """);
        Map<Long, List<Map<String, Object>>> grouped = new LinkedHashMap<>();
        for (Map<String, Object> record : records) {
            long studentId = Sql.asLong(record.get("studentId"), 0);
            grouped.computeIfAbsent(studentId, k -> new ArrayList<>()).add(record);
        }
        sql.update("DELETE FROM mastery");
        List<Object[]> batch = new ArrayList<>();
        LocalDateTime now = LocalDateTime.now();
        for (Map<String, Object> student : students) {
            long studentId = Sql.asLong(student.get("id"), 0);
            compute(studentId, grouped.getOrDefault(studentId, List.of()), exerciseKps, batch, now);
        }
        sql.batch("""
                INSERT INTO mastery(student_id, kp_id, score, attempts, correct_count, updated_at)
                VALUES (?,?,?,?,?,?)
                """, batch);
        return batch.size();
    }

    /** 单学生增量重算。 */
    @Transactional
    public void recomputeStudent(long studentId) {
        Map<Long, List<Long>> exerciseKps = exerciseKps();
        List<Map<String, Object>> records = sql.rows("""
                SELECT student_id, exercise_id, is_correct, submitted_at
                FROM answer_record WHERE valid_flag = 1 AND student_id = ?
                ORDER BY submitted_at, id
                """, studentId);
        sql.update("DELETE FROM mastery WHERE student_id = ?", studentId);
        List<Object[]> batch = new ArrayList<>();
        compute(studentId, records, exerciseKps, batch, LocalDateTime.now());
        sql.batch("""
                INSERT INTO mastery(student_id, kp_id, score, attempts, correct_count, updated_at)
                VALUES (?,?,?,?,?,?)
                """, batch);
    }

    private void compute(long studentId, List<Map<String, Object>> records, Map<Long, List<Long>> exerciseKps,
                         List<Object[]> batch, LocalDateTime now) {
        Map<Long, State> states = new LinkedHashMap<>();
        for (Map<String, Object> record : records) {
            long exerciseId = Sql.asLong(record.get("exerciseId"), 0);
            boolean correct = Sql.asLong(record.get("isCorrect"), 0) == 1;
            for (Long kpId : exerciseKps.getOrDefault(exerciseId, List.of())) {
                State state = states.computeIfAbsent(kpId, k -> new State());
                state.window.addLast(correct ? 1 : 0);
                if (state.window.size() > Math.max(1, props.getRecommend().getRecentN())) {
                    state.window.removeFirst();
                }
                double rate = state.window.stream().mapToInt(Integer::intValue).average().orElse(0);
                double alpha = props.getRecommend().getAlpha();
                state.mastery = blend(state.mastery, rate, alpha);
                state.attempts++;
                if (correct) {
                    state.correct++;
                }
            }
        }
        for (Map.Entry<Long, State> entry : states.entrySet()) {
            State state = entry.getValue();
            batch.add(new Object[]{studentId, entry.getKey(),
                    round(Math.max(0, Math.min(1, state.mastery))), state.attempts, state.correct, now});
        }
    }

    public Map<Long, Map<String, Object>> masteryOf(long studentId) {
        Map<Long, Map<String, Object>> result = new LinkedHashMap<>();
        for (Map<String, Object> row : sql.rows("SELECT * FROM mastery WHERE student_id = ?", studentId)) {
            result.put(Sql.asLong(row.get("kpId"), 0), row);
        }
        return result;
    }

    public Double scoreOf(long studentId, long kpId) {
        Map<String, Object> row = sql.row("SELECT score FROM mastery WHERE student_id = ? AND kp_id = ?", studentId, kpId);
        return row == null ? null : Sql.asDouble(row.get("score"), 0);
    }

    public long countOf(long studentId) {
        return sql.count("SELECT COUNT(*) FROM mastery WHERE student_id = ?", studentId);
    }

    private Map<Long, List<Long>> exerciseKps() {
        Map<Long, List<Long>> map = new HashMap<>();
        for (Map<String, Object> row : sql.rows("SELECT id, kp_ids FROM exercise")) {
            map.put(Sql.asLong(row.get("id"), 0), MetaService.parseIds(String.valueOf(row.get("kpIds"))));
        }
        return map;
    }

    public static double round(double value) {
        return Math.round(value * 1000.0) / 1000.0;
    }

    /**
     * 掌握度递推公式：M' = α × 近 N 次正确率 + (1-α) × M，结果截断到 [0,1] 并保留三位小数。
     */
    public static double blend(double before, double recentRate, double alpha) {
        double next = alpha * recentRate + (1 - alpha) * before;
        return Math.max(0, Math.min(1, next));
    }

    private static final class State {
        private final Deque<Integer> window = new ArrayDeque<>();
        private double mastery = 0.5;
        private int attempts;
        private int correct;
    }
}