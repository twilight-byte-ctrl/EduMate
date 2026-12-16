package com.xuelian.edumate.admin;

import com.fasterxml.jackson.databind.JsonNode;
import com.xuelian.edumate.analysis.MasteryService;
import com.xuelian.edumate.analysis.RecommendService;
import com.xuelian.edumate.common.BizException;
import com.xuelian.edumate.common.ErrorCodes;
import com.xuelian.edumate.common.Jsons;
import com.xuelian.edumate.common.Sql;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 数据导入（FR-A-03）：CSV / XLSX，逐行校验、错误行可下载重试、导入任务留痕。
 */
@Service
public class ImportService {

    private static final int MAX_ERRORS = 100;

    private final Sql sql;
    private final MasteryService mastery;
    private final RecommendService recommend;
    private final BCryptPasswordEncoder encoder;

    public ImportService(Sql sql, MasteryService mastery, RecommendService recommend, BCryptPasswordEncoder encoder) {
        this.sql = sql;
        this.mastery = mastery;
        this.recommend = recommend;
        this.encoder = encoder;
    }

    public Map<String, Object> importData(String kind, MultipartFile file, long operatorId) {
        if (file == null || file.isEmpty()) {
            throw BizException.badRequest("E-ADM-002", "请上传 CSV 或 XLSX 文件");
        }
        String name = file.getOriginalFilename() == null ? "" : file.getOriginalFilename().toLowerCase(Locale.ROOT);
        List<Map<String, String>> rows = name.endsWith(".xlsx") || name.endsWith(".xls")
                ? readExcel(file) : readCsv(file);
        if (rows.size() < 2) {
            throw BizException.badRequest("E-ADM-002", "文件没有数据行（第 1 行必须是表头）");
        }
        List<String> headers = new ArrayList<>(rows.get(0).keySet());
        List<Map<String, Object>> errors = new ArrayList<>();
        int success = 0;
        Set<Long> affectedStudents = new LinkedHashSet<>();
        for (int i = 1; i < rows.size(); i++) {
            Map<String, String> row = rows.get(i);
            if (row.values().stream().allMatch(v -> v == null || v.isBlank())) {
                continue;
            }
            try {
                success += switch (kind.toUpperCase(Locale.ROOT)) {
                    case "ROSTER" -> importRoster(row) ? 1 : 0;
                    case "ANSWERS" -> importAnswer(row, affectedStudents) ? 1 : 0;
                    case "EXERCISES" -> importExercise(row) ? 1 : 0;
                    case "KNOWLEDGE_POINTS" -> importKp(row) ? 1 : 0;
                    default -> throw BizException.badRequest("E-ADM-002", "不支持的导入类型: " + kind);
                };
            } catch (BizException e) {
                if (errors.size() < MAX_ERRORS) {
                    errors.add(Map.of("row", i + 1, "message", e.getMessage(),
                            "value", String.join(",", row.values())));
                }
            } catch (Exception e) {
                if (errors.size() < MAX_ERRORS) {
                    errors.add(Map.of("row", i + 1, "message", "数据格式错误", "value", e.getMessage()));
                }
            }
        }
        if (!affectedStudents.isEmpty()) {
            affectedStudents.forEach(mastery::recomputeStudent);
            recommend.recomputeSimilarity();
        }
        long taskId = sql.insert("""
                INSERT INTO import_task(type, file_name, total_rows, success_rows, failed_rows, status, errors_json,
                                        operator_id, created_at, finished_at)
                VALUES (?,?,?,?,?,?,?,?,?,?)
                """, kind.toUpperCase(Locale.ROOT), file.getOriginalFilename(), rows.size() - 1, success,
                rows.size() - 1 - success, "DONE", Jsons.write(Map.of("headers", headers, "errors", errors)),
                operatorId, LocalDateTime.now(), LocalDateTime.now());
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("taskId", taskId);
        data.put("type", kind.toUpperCase(Locale.ROOT));
        data.put("totalRows", rows.size() - 1);
        data.put("successRows", success);
        data.put("failedRows", rows.size() - 1 - success);
        data.put("errors", errors);
        return data;
    }

    private boolean importRoster(Map<String, String> row) {
        String studentNo = required(row, "学号", "studentNo");
        String name = required(row, "姓名", "name");
        String classCode = required(row, "班级编号", "classCode");
        String phone = optional(row, "手机号", "phone");
        if (!studentNo.matches("[A-Za-z0-9_-]{4,20}")) {
            throw BizException.badRequest("E-ADM-002", "学号格式不合法: " + studentNo);
        }
        Map<String, Object> clazz = sql.row("SELECT id FROM clazz WHERE code = ?", classCode);
        if (clazz == null) {
            throw BizException.badRequest("E-ADM-002", "班级不存在: " + classCode);
        }
        if (sql.count("SELECT COUNT(*) FROM app_user WHERE username = ?", studentNo) > 0) {
            throw BizException.badRequest("E-ADM-002", "学号已存在: " + studentNo);
        }
        long classId = Sql.asLong(clazz.get("id"), 0);
        long userId = sql.insert("""
                INSERT INTO app_user(username, password_hash, name, role, phone, status, created_at)
                VALUES (?,?,?,?,?, 'ACTIVE', ?)
                """, studentNo, encoder.encode("Student@123"), name, "STUDENT", phone, LocalDateTime.now());
        sql.insert("""
                INSERT INTO student(user_id, student_no, name, class_id, phone, status, created_at)
                VALUES (?,?,?,?,?, 'ACTIVE', ?)
                """, userId, studentNo, name, classId, phone, LocalDateTime.now());
        return true;
    }

    private boolean importAnswer(Map<String, String> row, Set<Long> affected) {
        String studentNo = required(row, "学号", "studentNo");
        String exerciseIdText = required(row, "题目ID", "exerciseId");
        String answer = optional(row, "答案", "answer");
        String durationText = optional(row, "时长", "durationSec");
        String submittedText = optional(row, "提交时间", "submittedAt");
        Map<String, Object> student = sql.row("""
                SELECT s.id FROM student s JOIN app_user u ON u.id = s.user_id WHERE s.student_no = ? OR u.username = ?
                """, studentNo, studentNo);
        if (student == null) {
            throw BizException.badRequest("E-ADM-002", "学生不存在: " + studentNo);
        }
        long exerciseId;
        try {
            exerciseId = Long.parseLong(exerciseIdText.trim());
        } catch (NumberFormatException e) {
            throw BizException.badRequest("E-ADM-002", "题目ID 必须是数字: " + exerciseIdText);
        }
        Map<String, Object> ex = sql.row("SELECT type, answer FROM exercise WHERE id = ?", exerciseId);
        if (ex == null) {
            throw BizException.badRequest("E-ADM-002", "题目不存在: " + exerciseId);
        }
        int duration = 0;
        if (!durationText.isBlank()) {
            try {
                duration = Integer.parseInt(durationText.trim());
            } catch (NumberFormatException e) {
                throw BizException.badRequest("E-ADM-002", "时长必须是整数秒: " + durationText);
            }
        }
        LocalDateTime submittedAt;
        try {
            submittedAt = submittedText.isBlank() ? LocalDateTime.now()
                    : LocalDateTime.parse(submittedText.trim().replace(' ', 'T'));
        } catch (Exception e) {
            throw BizException.badRequest("E-ADM-002", "提交时间格式应为 yyyy-MM-dd HH:mm:ss: " + submittedText);
        }
        String expected = String.valueOf(ex.get("answer"));
        boolean correct = grade(String.valueOf(ex.get("type")), answer, expected);
        long studentId = Sql.asLong(student.get("id"), 0);
        sql.insert("""
                INSERT INTO answer_record(student_id, exercise_id, answer_text, correct, duration_sec, valid_flag,
                                         error_tag, submitted_at)
                VALUES (?,?,?,?,?,?,?,?)
                """, studentId, exerciseId, answer, correct ? 1 : 0, duration, duration > 10800 ? 0 : 1,
                correct ? null : "UNKNOWN", submittedAt);
        affected.add(studentId);
        return true;
    }

    private boolean grade(String type, String answer, String expected) {
        String a = answer == null ? "" : answer.replaceAll("\\s+", "").toUpperCase(Locale.ROOT);
        String e = expected == null ? "" : expected.replaceAll("\\s+", "").toUpperCase(Locale.ROOT);
        if ("SINGLE".equals(type) || "MULTIPLE".equals(type)) {
            char[] x = a.toCharArray();
            char[] y = e.toCharArray();
            java.util.Arrays.sort(x);
            java.util.Arrays.sort(y);
            return java.util.Arrays.equals(x, y);
        }
        if ("JUDGE".equals(type)) {
            return normalizeJudge(a).equals(normalizeJudge(e));
        }
        return a.equals(e);
    }

    private String normalizeJudge(String v) {
        return switch (v) {
            case "TRUE", "T", "1", "对", "正确", "是" -> "TRUE";
            case "FALSE", "F", "0", "错", "错误", "否" -> "FALSE";
            default -> v;
        };
    }

    private boolean importExercise(Map<String, String> row) {
        String courseCode = required(row, "课程编号", "courseCode");
        String kpCode = required(row, "知识点编码", "kpCode");
        String type = required(row, "题型", "type").toUpperCase(Locale.ROOT);
        String stem = required(row, "题干", "stem");
        String options = optional(row, "选项", "options");
        String answer = required(row, "答案", "answer");
        String solution = optional(row, "解析", "solution");
        String difficultyText = optional(row, "难度", "difficulty");
        Map<String, Object> course = sql.row("SELECT id FROM course WHERE code = ?", courseCode);
        if (course == null) {
            throw BizException.badRequest("E-ADM-002", "课程不存在: " + courseCode);
        }
        Map<String, Object> kp = sql.row("SELECT id FROM knowledge_point WHERE code = ? AND course_id = ?",
                kpCode, Sql.asLong(course.get("id"), 0));
        if (kp == null) {
            throw BizException.badRequest("E-ADM-002", "知识点不存在: " + kpCode);
        }
        if (!Set.of("SINGLE", "MULTIPLE", "FILL", "JUDGE").contains(type)) {
            throw BizException.badRequest("E-ADM-002", "题型必须是 SINGLE/MULTIPLE/FILL/JUDGE: " + type);
        }
        double difficulty = 0.5;
        if (!difficultyText.isBlank()) {
            try {
                difficulty = Double.parseDouble(difficultyText.trim());
            } catch (NumberFormatException ex) {
                throw BizException.badRequest("E-ADM-002", "难度必须是 0-1 的数字: " + difficultyText);
            }
        }
        List<Map<String, Object>> optionList = parseOptions(options);
        if (("SINGLE".equals(type) || "MULTIPLE".equals(type)) && optionList.size() < 2) {
            throw BizException.badRequest("E-ADM-002", "选择题至少需要 2 个选项: " + stem);
        }
        long courseId = Sql.asLong(course.get("id"), 0);
        long kpId = Sql.asLong(kp.get("id"), 0);
        sql.insert("""
                INSERT INTO exercise(course_id, kp_ids, type, title, stem, options_json, answer, solution, difficulty,
                                     source, status, created_at, updated_at)
                VALUES (?,?,?,?,?,?,?,?,?, 'IMPORT', 'PUBLISHED', ?, ?)
                """, courseId, String.valueOf(kpId), type,
                stem.length() > 26 ? stem.substring(0, 26) + "…" : stem, stem, Jsons.write(optionList), answer,
                solution, difficulty, LocalDateTime.now(), LocalDateTime.now());
        return true;
    }

    private List<Map<String, Object>> parseOptions(String text) {
        List<Map<String, Object>> options = new ArrayList<>();
        if (text == null || text.isBlank()) {
            return options;
        }
        String key = "A";
        for (String part : text.split("[|;；]")) {
            String v = part.trim();
            if (v.isEmpty()) {
                continue;
            }
            if (v.matches("^[A-Ha-h][.．、:：].*")) {
                String k = v.substring(0, 1).toUpperCase(Locale.ROOT);
                options.add(Map.of("key", k, "text", v.substring(2).trim()));
                key = String.valueOf((char) (k.charAt(0) + 1));
            } else {
                options.add(Map.of("key", key, "text", v));
                key = String.valueOf((char) (key.charAt(0) + 1));
            }
        }
        return options;
    }

    private boolean importKp(Map<String, String> row) {
        String courseCode = required(row, "课程编号", "courseCode");
        String code = required(row, "编码", "code");
        String name = required(row, "名称", "name");
        String prev = optional(row, "前驱编码", "prevCode");
        String weightText = optional(row, "难度权重", "weight");
        String description = optional(row, "描述", "description");
        Map<String, Object> course = sql.row("SELECT id FROM course WHERE code = ?", courseCode);
        if (course == null) {
            throw BizException.badRequest("E-ADM-002", "课程不存在: " + courseCode);
        }
        long courseId = Sql.asLong(course.get("id"), 0);
        if (sql.count("SELECT COUNT(*) FROM knowledge_point WHERE code = ? AND course_id = ?", code, courseId) > 0) {
            throw BizException.badRequest("E-ADM-002", "知识点编码重复: " + code);
        }
        Object prevId = null;
        if (!prev.isBlank()) {
            Map<String, Object> p = sql.row("SELECT id FROM knowledge_point WHERE code = ? AND course_id = ?", prev, courseId);
            if (p == null) {
                throw BizException.badRequest("E-ADM-002", "前驱知识点不存在: " + prev);
            }
            prevId = p.get("id");
        }
        double weight = 1.0;
        if (!weightText.isBlank()) {
            try {
                weight = Double.parseDouble(weightText.trim());
            } catch (NumberFormatException e) {
                throw BizException.badRequest("E-ADM-002", "难度权重必须是数字: " + weightText);
            }
        }
        sql.insert("""
                INSERT INTO knowledge_point(course_id, code, name, prev_ids, weight, level, description)
                VALUES (?,?,?,?,?,?,?)
                """, courseId, code, name, prevId == null ? null : String.valueOf(prevId), weight, 1, description);
        return true;
    }

    private String required(Map<String, String> row, String... aliases) {
        String v = optional(row, aliases);
        if (v.isBlank()) {
            throw BizException.badRequest("E-ADM-002", "缺少必填列: " + aliases[0]);
        }
        return v;
    }

    private String optional(Map<String, String> row, String... aliases) {
        for (String alias : aliases) {
            String v = row.get(alias);
            if (v != null && !v.isBlank()) {
                return v.trim();
            }
        }
        return "";
    }

    private List<Map<String, String>> readCsv(MultipartFile file) {
        List<Map<String, String>> rows = new ArrayList<>();
        try (InputStream in = file.getInputStream();
             BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            List<String> headers = null;
            String line;
            while ((line = reader.readLine()) != null) {
                List<String> cells = parseCsvLine(line);
                if (headers == null) {
                    headers = cells.stream().map(c -> c.replace("\uFEFF", "").trim()).toList();
                    continue;
                }
                Map<String, String> map = new LinkedHashMap<>();
                for (int i = 0; i < headers.size(); i++) {
                    map.put(headers.get(i), i < cells.size() ? cells.get(i) : "");
                }
                rows.add(map);
            }
        } catch (Exception e) {
            throw BizException.badRequest("E-ADM-002", "CSV 解析失败，请使用 UTF-8 编码: " + e.getMessage());
        }
        return rows;
    }

    private List<String> parseCsvLine(String line) {
        List<String> cells = new ArrayList<>();
        StringBuilder sb = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '"') {
                if (quoted && i + 1 < line.length() && line.charAt(i + 1) == '"') {
                    sb.append('"');
                    i++;
                } else {
                    quoted = !quoted;
                }
            } else if (c == ',' && !quoted) {
                cells.add(sb.toString());
                sb.setLength(0);
            } else {
                sb.append(c);
            }
        }
        cells.add(sb.toString());
        return cells;
    }

    private List<Map<String, String>> readExcel(MultipartFile file) {
        List<Map<String, String>> rows = new ArrayList<>();
        try (InputStream in = file.getInputStream(); Workbook workbook = WorkbookFactory.create(in)) {
            Sheet sheet = workbook.getSheetAt(0);
            DataFormatter formatter = new DataFormatter();
            Row headerRow = sheet.getRow(sheet.getFirstRowNum());
            if (headerRow == null) {
                return rows;
            }
            Map<Integer, String> headers = new HashMap<>();
            for (Cell cell : headerRow) {
                headers.put(cell.getColumnIndex(), formatter.formatCellValue(cell).replace("\uFEFF", "").trim());
            }
            for (int r = sheet.getFirstRowNum() + 1; r <= sheet.getLastRowNum(); r++) {
                Row row = sheet.getRow(r);
                if (row == null) {
                    continue;
                }
                Map<String, String> map = new LinkedHashMap<>();
                for (Map.Entry<Integer, String> h : headers.entrySet()) {
                    Cell cell = row.getCell(h.getKey());
                    map.put(h.getValue(), cell == null ? "" : formatter.formatCellValue(cell).trim());
                }
                rows.add(map);
            }
        } catch (Exception e) {
            throw BizException.badRequest("E-ADM-002", "Excel 解析失败: " + e.getMessage());
        }
        return rows;
    }

    /**
     * 教师端题库批量上传：读取 CSV/Excel 并转换成题目行（不落库，由 ExerciseService 逐行校验入库）。
     * 支持中文表头「题干/题型/选项/答案/解析/难度/知识点编码/标题」，也接受对应英文字段。
     */
    public List<Map<String, Object>> exerciseRows(MultipartFile file, long courseId) {
        if (file == null || file.isEmpty()) {
            throw BizException.badRequest("E-ADM-002", "请选择要上传的文件");
        }
        String name = file.getOriginalFilename() == null ? "" : file.getOriginalFilename().toLowerCase(Locale.ROOT);
        List<Map<String, String>> rows = name.endsWith(".xlsx") || name.endsWith(".xls")
                ? readExcel(file) : readCsv(file);
        List<Map<String, Object>> result = new ArrayList<>();
        for (Map<String, String> row : rows) {
            String stem = optional(row, "题干", "stem");
            String answer = optional(row, "答案", "answer");
            if (stem.isBlank() && answer.isBlank() && optional(row, "题型", "type").isBlank()) {
                continue; // 跳过空行
            }
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("stem", stem);
            body.put("title", optional(row, "标题", "title"));
            body.put("answer", answer);
            body.put("solution", optional(row, "解析", "solution"));
            String type = optional(row, "题型", "type");
            if (!type.isBlank()) {
                body.put("type", type.trim().toUpperCase(Locale.ROOT));
            }
            String options = optional(row, "选项", "options");
            if (!options.isBlank()) {
                body.put("options", parseOptions(options));
            }
            String difficulty = optional(row, "难度", "difficulty");
            if (!difficulty.isBlank()) {
                try {
                    body.put("difficulty", Double.parseDouble(difficulty.trim()));
                } catch (NumberFormatException ignored) {
                    // 非法难度交给逐行校验反馈，而不是让整批失败
                }
            }
            String kpCode = optional(row, "知识点编码", "kpCode", "知识点");
            List<Long> kpIds = new ArrayList<>();
            if (!kpCode.isBlank()) {
                for (String code : kpCode.split("[,，;；]")) {
                    Map<String, Object> kp = sql.row("SELECT id FROM knowledge_point WHERE code = ? AND course_id = ?",
                            code.trim(), courseId);
                    if (kp != null) {
                        kpIds.add(Sql.asLong(kp.get("id"), 0));
                    }
                }
            } else {
                Map<String, Object> kp = sql.row("SELECT id FROM knowledge_point WHERE name = ? AND course_id = ?",
                        optional(row, "知识点名称", "kpName"), courseId);
                if (kp != null) {
                    kpIds.add(Sql.asLong(kp.get("id"), 0));
                }
            }
            if (!kpIds.isEmpty()) {
                body.put("kpIds", kpIds);
            }
            result.add(body);
        }
        if (result.isEmpty()) {
            throw BizException.badRequest("E-ADM-002", "文件中没有有效数据行，请检查表头是否为：题干,题型,选项,答案,解析,难度,知识点编码");
        }
        return result;
    }

    public Map<String, Object> tasks(String type, int page, int size) {
        String where = type == null || type.isBlank() ? "" : " WHERE type = '" + type.replace("'", "") + "'";
        List<Map<String, Object>> items = sql.rows("SELECT * FROM import_task" + where
                + " ORDER BY created_at DESC LIMIT ? OFFSET ?", size, (page - 1) * size);
        for (Map<String, Object> item : items) {
            JsonNode detail = Jsons.node(String.valueOf(item.get("errorsJson")));
            item.put("errorCount", detail.path("errors").size());
            item.remove("errorsJson");
        }
        return Map.of("items", items, "total", sql.count("SELECT COUNT(*) FROM import_task" + where), "page", page, "size", size);
    }

    /** 导入任务错误明细导出（CSV）。 */
    public String errorCsv(long taskId) {
        Map<String, Object> task = sql.row("SELECT * FROM import_task WHERE id = ?", taskId);
        if (task == null) {
            throw BizException.notFound("E-ADM-002", "导入任务不存在");
        }
        StringBuilder sb = new StringBuilder("行号,错误信息,原始数据\n");
        JsonNode errors = Jsons.node(String.valueOf(task.get("errorsJson"))).path("errors");
        for (JsonNode node : errors) {
            sb.append(node.path("row").asInt()).append(',')
                    .append(escapeCsv(node.path("message").asText())).append(',')
                    .append(escapeCsv(node.path("value").asText())).append('\n');
        }
        return sb.toString();
    }

    private String escapeCsv(String text) {
        if (text == null) {
            return "";
        }
        String v = text.replace("\"", "\"\"");
        return v.contains(",") || v.contains("\n") ? "\"" + v + "\"" : v;
    }
}