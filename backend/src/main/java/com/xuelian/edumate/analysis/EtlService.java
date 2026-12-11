package com.xuelian.edumate.analysis;

import com.xuelian.edumate.common.BizException;
import com.xuelian.edumate.common.Jsons;
import com.xuelian.edumate.common.Sql;
import com.xuelian.edumate.dashboard.WarningService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 数据清洗（FR-A-05）：重复提交识别、异常时长、空作答、无效关联，产出数据质量报告并驱动重算。
 */
@Service
public class EtlService {

    private final Sql sql;
    private final MasteryService mastery;
    private final RecommendService recommend;
    private final WarningService warningService;

    public EtlService(Sql sql, MasteryService mastery, RecommendService recommend, WarningService warningService) {
        this.sql = sql;
        this.mastery = mastery;
        this.recommend = recommend;
        this.warningService = warningService;
    }

    @Transactional
    public Map<String, Object> run() {
        long started = System.currentTimeMillis();
        int total = (int) sql.count("SELECT COUNT(*) FROM answer_record");
        int missing = sql.update("""
                UPDATE answer_record SET valid_flag = 0, error_tag = COALESCE(error_tag, 'EMPTY')
                WHERE valid_flag = 1 AND (answer_text IS NULL OR TRIM(answer_text) = '')
                """);
        int abnormal = sql.update("""
                UPDATE answer_record SET valid_flag = 0 WHERE valid_flag = 1 AND duration_sec > 10800
                """);
        int orphan = sql.update("""
                UPDATE answer_record SET valid_flag = 0 WHERE valid_flag = 1
                AND (NOT EXISTS (SELECT 1 FROM student s WHERE s.id = student_id)
                    OR NOT EXISTS (SELECT 1 FROM exercise e WHERE e.id = exercise_id))
                """);
        // 同一学生同一题在 1 分钟内的重复提交，仅保留最早一条
        List<Map<String, Object>> answers = sql.rows("""
                SELECT id, student_id, exercise_id, submitted_at FROM answer_record
                WHERE valid_flag = 1 ORDER BY student_id, exercise_id, submitted_at, id
                """);
        int duplicate = 0;
        String lastKey = null;
        for (Map<String, Object> row : answers) {
            String key = row.get("studentId") + "|" + row.get("exerciseId") + "|"
                    + String.valueOf(row.get("submittedAt")).substring(0, 16);
            if (key.equals(lastKey)) {
                sql.update("UPDATE answer_record SET valid_flag = 0, error_tag = 'DUPLICATE' WHERE id = ?",
                        Sql.asLong(row.get("id"), 0));
                duplicate++;
            } else {
                lastKey = key;
            }
        }
        int valid = (int) sql.count("SELECT COUNT(*) FROM answer_record WHERE valid_flag = 1");
        mastery.recomputeAll();
        recommend.recomputeSimilarity();
        List<Long> classIds = sql.rows("SELECT id FROM clazz").stream()
                .map(r -> Sql.asLong(r.get("id"), 0)).toList();
        int warningCount = (int) Sql.asLong(warningService.generate(classIds).get("created"), 0);

        Map<String, Object> report = new LinkedHashMap<>();
        report.put("rules", List.of("空作答置为无效", "作答时长 > 10800 秒视为异常",
                "同一学生同一题同一分钟内的重复提交只保留首条", "学生/题目不存在的记录置为无效"));
        report.put("total", total);
        report.put("valid", valid);
        report.put("missing", missing);
        report.put("abnormal", abnormal);
        report.put("duplicate", duplicate);
        report.put("orphan", orphan);
        report.put("invalid", total - valid);
        report.put("qualityScore", total == 0 ? 0 : Math.round(valid * 1000.0 / total) / 1000.0);
        report.put("warnings", warningCount);
        report.put("masteryRecomputed", true);
        report.put("similarityRecomputed", true);
        report.put("durationMs", System.currentTimeMillis() - started);
        String batchNo = LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMddHHmmss"));
        sql.insert("""
                INSERT INTO data_quality(batch_no, total_rows, valid_rows, missing_rows, duplicate_rows, abnormal_rows,
                                         report_json, created_at)
                VALUES (?,?,?,?,?,?,?,?)
                """, batchNo, total, valid, missing, duplicate, abnormal, Jsons.write(report), LocalDateTime.now());
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("taskId", batchNo);
        data.put("status", "DONE");
        data.putAll(report);
        return data;
    }

    public Map<String, Object> latest() {
        Map<String, Object> row = sql.row("SELECT * FROM data_quality ORDER BY id DESC LIMIT 1");
        if (row == null) {
            throw BizException.notFound("E-ADM-003", "尚未执行过数据清洗");
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("batchNo", row.get("batchNo"));
        data.put("total", row.get("totalRows"));
        data.put("valid", row.get("validRows"));
        data.put("missing", row.get("missingRows"));
        data.put("duplicate", row.get("duplicateRows"));
        data.put("abnormal", row.get("abnormalRows"));
        data.put("qualityScore", Sql.asLong(row.get("totalRows"), 0) == 0 ? 0
                : Math.round(Sql.asLong(row.get("validRows"), 1) * 1000.0 / Sql.asLong(row.get("totalRows"), 1)) / 1000.0);
        data.put("report", Jsons.node(String.valueOf(row.get("reportJson"))));
        data.put("createdAt", row.get("createdAt"));
        return data;
    }

    public Map<String, Object> history(int limit) {
        List<Map<String, Object>> items = new ArrayList<>();
        for (Map<String, Object> row : sql.rows("SELECT * FROM data_quality ORDER BY id DESC LIMIT ?", limit)) {
            items.add(Map.of("batchNo", row.get("batchNo"), "total", row.get("totalRows"),
                    "valid", row.get("validRows"), "missing", row.get("missingRows"),
                    "duplicate", row.get("duplicateRows"), "abnormal", row.get("abnormalRows"),
                    "createdAt", row.get("createdAt")));
        }
        return Map.of("items", items);
    }
}