package com.xuelian.edumate.exercise;

import com.xuelian.edumate.common.BizException;
import com.xuelian.edumate.common.ErrorCodes;
import com.xuelian.edumate.common.Jsons;
import com.xuelian.edumate.common.PageResult;
import com.xuelian.edumate.common.Sql;
import com.xuelian.edumate.meta.EnrollmentService;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 题库：列表/详情/教师维护（FR-T-01 配套）。 */
@Service
public class ExerciseService {

    private final Sql sql;
    private final EnrollmentService enrollment;

    public ExerciseService(Sql sql, EnrollmentService enrollment) {
        this.sql = sql;
        this.enrollment = enrollment;
    }

    public PageResult list(long studentId, Long kpId, Double difficulty, String type, String keyword,
                           Boolean onlyNew, Long courseId, int page, int size) {
        int p = Math.max(1, page);
        int s = Math.min(50, Math.max(1, size));
        long course = enrollment.resolve(studentId, courseId).courseId();
        Set<Long> answered = new HashSet<>();
        sql.rows("SELECT DISTINCT exercise_id FROM answer_record WHERE student_id = ?", studentId)
                .forEach(r -> answered.add(Sql.asLong(r.get("exerciseId"), 0)));
        List<Map<String, Object>> filtered = new ArrayList<>();
        for (Map<String, Object> row : sql.rows("""
                SELECT * FROM exercise WHERE course_id = ? AND status = 'PUBLISHED' ORDER BY id
                """, course)) {
            List<Long> kpIds = com.xuelian.edumate.meta.MetaService.parseIds(String.valueOf(row.get("kpIds")));
            if (kpId != null && !kpIds.contains(kpId)) {
                continue;
            }
            if (difficulty != null && Math.abs(Sql.asDouble(row.get("difficulty"), 0) - difficulty) > 0.2) {
                continue;
            }
            if (type != null && !type.isBlank() && !type.equals(row.get("type"))) {
                continue;
            }
            if (keyword != null && !keyword.isBlank()) {
                String kw = keyword.trim();
                if (!String.valueOf(row.get("title")).contains(kw) && !String.valueOf(row.get("stem")).contains(kw)) {
                    continue;
                }
            }
            long id = Sql.asLong(row.get("id"), 0);
            if (Boolean.TRUE.equals(onlyNew) && answered.contains(id)) {
                continue;
            }
            filtered.add(toView(row, answered.contains(id)));
        }
        int from = Math.min((p - 1) * s, filtered.size());
        int to = Math.min(from + s, filtered.size());
        return new PageResult(new ArrayList<>(filtered.subList(from, to)), p, s, filtered.size());
    }

    /** 教师端题库列表：按教师所属课程过滤，含答案与解析。 */
    public PageResult listForTeacher(long teacherId, String keyword, String type, int page, int size) {
        int p = Math.max(1, page);
        int s = Math.min(100, Math.max(1, size));
        long courseId = teacherCourseId(teacherId);
        if (courseId == 0) {
            return new PageResult(new ArrayList<>(), p, s, 0);
        }
        StringBuilder where = new StringBuilder(" WHERE e.course_id = ? AND e.status <> 'DELETED'");
        List<Object> args = new ArrayList<>();
        args.add(courseId);
        if (keyword != null && !keyword.isBlank()) {
            where.append(" AND (e.title LIKE ? OR e.stem LIKE ?)");
            args.add("%" + keyword.trim() + "%");
            args.add("%" + keyword.trim() + "%");
        }
        if (type != null && !type.isBlank()) {
            where.append(" AND e.type = ?");
            args.add(type);
        }
        long total = sql.count("SELECT COUNT(*) FROM exercise e" + where, args.toArray());
        List<Object> pageArgs = new ArrayList<>(args);
        pageArgs.add(s);
        pageArgs.add((p - 1) * s);
        List<Map<String, Object>> rows = sql.rows("SELECT e.* FROM exercise e" + where + " ORDER BY e.id DESC LIMIT ? OFFSET ?",
                pageArgs.toArray());
        List<Map<String, Object>> items = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            Map<String, Object> view = toView(row, false);
            view.put("answer", row.get("answer"));
            view.put("solution", row.get("solution"));
            view.put("status", row.get("status"));
            items.add(view);
        }
        return new PageResult(items, p, s, total);
    }

    public Map<String, Object> detail(long exerciseId, boolean includeSolution) {
        Map<String, Object> row = sql.row("SELECT * FROM exercise WHERE id = ? AND status <> 'DELETED'", exerciseId);
        if (row == null) {
            throw BizException.notFound(ErrorCodes.EXERCISE_NOT_FOUND, "题目不存在");
        }
        Map<String, Object> view = toView(row, false);
        if (includeSolution) {
            view.put("answer", row.get("answer"));
            view.put("solution", row.get("solution"));
        }
        return view;
    }

    public Map<String, Object> toView(Map<String, Object> row, boolean answered) {
        Map<String, Object> view = new LinkedHashMap<>();
        long id = Sql.asLong(row.get("id"), 0);
        List<Long> kpIds = com.xuelian.edumate.meta.MetaService.parseIds(String.valueOf(row.get("kpIds")));
        view.put("id", id);
        view.put("title", row.get("title"));
        view.put("type", row.get("type"));
        view.put("stem", row.get("stem"));
        view.put("options", parseOptions(row.get("optionsJson")));
        view.put("difficulty", row.get("difficulty"));
        view.put("kpIds", kpIds);
        view.put("answered", answered);
        view.put("source", row.get("source"));
        view.put("createdAt", row.get("createdAt"));
        if (!kpIds.isEmpty()) {
            Map<String, Object> kp = sql.row("SELECT code, name FROM knowledge_point WHERE id = ?", kpIds.get(0));
            view.put("kpId", kpIds.get(0));
            view.put("kpName", kp == null ? null : kp.get("name"));
            view.put("kpCode", kp == null ? null : kp.get("code"));
        }
        return view;
    }

    public List<Map<String, Object>> parseOptions(Object json) {
        if (json == null || String.valueOf(json).isBlank()) {
            return List.of();
        }
        List<Map<String, Object>> list = new ArrayList<>();
        for (com.fasterxml.jackson.databind.JsonNode node : Jsons.array(String.valueOf(json))) {
            Map<String, Object> option = new LinkedHashMap<>();
            option.put("key", Jsons.str(node, "key"));
            option.put("text", Jsons.str(node, "text"));
            list.add(option);
        }
        return list;
    }

    public long create(long teacherId, Map<String, Object> body) {
        long courseId = Sql.asLong(body.get("courseId"), 0);
        if (courseId == 0) {
            Map<String, Object> t = sql.row("SELECT t.department, c.course_id FROM teacher t LEFT JOIN clazz c ON c.teacher_id = t.id WHERE t.id = ?", teacherId);
            if (t != null && t.get("courseId") != null) {
                courseId = Sql.asLong(t.get("courseId"), 0);
            }
        }
        if (courseId == 0 || sql.row("SELECT id FROM course WHERE id = ?", courseId) == null) {
            throw BizException.badRequest(ErrorCodes.ADM_DEPENDENCY, "课程不存在，请指定 courseId");
        }
        Map<String, Object> row = validate(body, courseId);
        long id = sql.insert("""
                INSERT INTO exercise(course_id, kp_ids, type, title, stem, options_json, answer, solution, difficulty,
                                     source, status, creator_id, created_at)
                VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?)
                """, courseId, row.get("kpIds"), row.get("type"), row.get("title"), row.get("stem"),
                row.get("optionsJson"), row.get("answer"), row.get("solution"), row.get("difficulty"),
                "MANUAL", "PUBLISHED", teacherId, LocalDateTime.now());
        return id;
    }

    public void update(long exerciseId, Map<String, Object> body) {
        Map<String, Object> existing = sql.row("SELECT * FROM exercise WHERE id = ? AND status <> 'DELETED'", exerciseId);
        if (existing == null) {
            throw BizException.notFound(ErrorCodes.EXERCISE_NOT_FOUND, "题目不存在");
        }
        long courseId = Sql.asLong(existing.get("courseId"), 0);
        Map<String, Object> row = validate(body, courseId);
        String status = str(body, "status");
        if (status.isBlank()) {
            status = String.valueOf(existing.get("status"));
        } else if (!List.of("PUBLISHED", "DRAFT", "DELETED").contains(status)) {
            throw BizException.badRequest("E-EXER-010", "题目状态非法");
        }
        sql.update("""
                UPDATE exercise SET kp_ids = ?, type = ?, title = ?, stem = ?, options_json = ?, answer = ?,
                       solution = ?, difficulty = ?, status = ?, updated_at = ? WHERE id = ?
                """, row.get("kpIds"), row.get("type"), row.get("title"), row.get("stem"), row.get("optionsJson"),
                row.get("answer"), row.get("solution"), row.get("difficulty"), status,
                LocalDateTime.now(), exerciseId);
    }

    public void delete(long exerciseId) {
        sql.update("UPDATE exercise SET status = 'DELETED', updated_at = ? WHERE id = ?", LocalDateTime.now(), exerciseId);
    }

    private Map<String, Object> validate(Map<String, Object> body, long courseId) {
        String title = str(body, "title");
        String type = str(body, "type");
        String stem = str(body, "stem");
        String answer = str(body, "answer");
        if (title.isBlank()) {
            // 前端单题弹窗只填题干时不强制标题，用题干前 24 字兜底，避免保存恒失败
            title = stem.length() > 24 ? stem.substring(0, 24) + "…" : stem;
        }
        if (stem.isBlank()) {
            throw BizException.badRequest("E-EXER-002", "题干不能为空");
        }
        if (type.isBlank()) {
            type = inferType(body, answer);
        }
        if (!List.of("SINGLE", "MULTIPLE", "FILL", "JUDGE").contains(type)) {
            throw BizException.badRequest("E-EXER-003", "题型非法");
        }
        double difficulty = body.get("difficulty") == null ? 0.5 : Sql.asDouble(body.get("difficulty"), 0.5);
        if (difficulty < 0 || difficulty > 1) {
            throw BizException.badRequest("E-EXER-004", "难度需在 0-1 之间");
        }
        List<?> kpIdsRaw = body.get("kpIds") instanceof List<?> l ? l : List.of();
        List<Long> kpIds = new ArrayList<>();
        for (Object o : kpIdsRaw) {
            kpIds.add(Sql.asLong(o, 0));
        }
        if (kpIds.isEmpty()) {
            throw BizException.badRequest("E-EXER-005", "至少绑定一个知识点");
        }
        for (Long kpId : kpIds) {
            Map<String, Object> kp = sql.row("SELECT id, course_id FROM knowledge_point WHERE id = ?", kpId);
            if (kp == null || Sql.asLong(kp.get("courseId"), 0) != courseId) {
                throw BizException.badRequest("E-EXER-005", "知识点不存在或不属于该课程");
            }
        }
        List<Map<String, Object>> options = new ArrayList<>();
        if (body.get("options") instanceof List<?> list) {
            for (Object o : list) {
                if (o instanceof Map<?, ?> m) {
                    Map<String, Object> option = new LinkedHashMap<>();
                    option.put("key", String.valueOf(m.get("key")));
                    option.put("text", String.valueOf(m.get("text")));
                    options.add(option);
                }
            }
        }
        if (("SINGLE".equals(type) || "MULTIPLE".equals(type)) && options.size() < 2) {
            throw BizException.badRequest("E-EXER-006", "选择题至少需要两个选项");
        }
        String normalized = answer.trim().toUpperCase();
        if ("SINGLE".equals(type) || "MULTIPLE".equals(type)) {
            Set<String> keys = new HashSet<>();
            options.forEach(o -> keys.add(String.valueOf(o.get("key"))));
            if (normalized.isEmpty() || !normalized.chars().allMatch(c -> keys.contains(String.valueOf((char) c)))) {
                throw BizException.badRequest("E-EXER-007", "答案须为选项字母");
            }
        } else if ("JUDGE".equals(type)) {
            normalized = normalizeJudge(answer);
            if (!List.of("TRUE", "FALSE").contains(normalized)) {
                throw BizException.badRequest("E-EXER-008", "判断题答案应为 TRUE/FALSE");
            }
        } else if (normalized.isEmpty()) {
            throw BizException.badRequest("E-EXER-009", "填空题答案不能为空");
        }
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("title", title);
        row.put("type", type);
        row.put("stem", stem);
        row.put("answer", normalized);
        row.put("solution", body.get("solution") == null ? "" : String.valueOf(body.get("solution")));
        row.put("difficulty", Math.round(difficulty * 100.0) / 100.0);
        row.put("kpIds", String.join(",", kpIds.stream().map(String::valueOf).toList()));
        row.put("optionsJson", Jsons.write(options));
        return row;
    }

    public static String normalizeJudge(String answer) {
        String v = answer == null ? "" : answer.trim().toUpperCase();
        return switch (v) {
            case "TRUE", "T", "对", "正确", "√", "YES" -> "TRUE";
            case "FALSE", "F", "错", "错误", "×", "NO" -> "FALSE";
            default -> v;
        };
    }

    private String str(Map<String, Object> body, String key) {
        Object v = body.get(key);
        return v == null ? "" : String.valueOf(v).trim();
    }

    /**
     * 题型自动识别：有选项 → 单选/多选（答案长度大于 1 视为多选）；答案是 对/错/true/false → 判断；其余为填空。
     * 教师批量上传时不必逐列填写题型。
     */
    private String inferType(Map<String, Object> body, String answer) {
        if (body.get("options") instanceof List<?> options && options.size() >= 2) {
            String normalized = answer.replaceAll("[^A-Za-z]", "");
            return normalized.length() > 1 ? "MULTIPLE" : "SINGLE";
        }
        return switch (normalizeJudge(answer)) {
            case "TRUE", "FALSE" -> "JUDGE";
            default -> "FILL";
        };
    }

    /** 依据题干里的知识点名称/编码推断所属知识点，供批量上传时自动归类。 */
    private List<Long> inferKpIds(long courseId, String stem) {
        List<Long> result = new ArrayList<>();
        long best = 0;
        int bestScore = 0;
        for (Map<String, Object> kp : sql.rows("SELECT id, code, name FROM knowledge_point WHERE course_id = ?", courseId)) {
            String name = String.valueOf(kp.get("name"));
            int score = 0;
            if (!name.isBlank() && stem.contains(name)) {
                score += name.length() * 2;
            }
            String code = String.valueOf(kp.get("code"));
            if (!code.isBlank() && stem.contains(code)) {
                score += code.length();
            }
            if (score > bestScore) {
                bestScore = score;
                best = Sql.asLong(kp.get("id"), 0);
            }
        }
        if (best > 0) {
            result.add(best);
        }
        return result;
    }

    /**
     * 教师端批量导入题目（FR-T-04）：逐行校验，合法行立即入库，非法行返回行号与原因，
     * 不因个别行失败而中断整批。题型、知识点缺省时自动识别。
     */
    public Map<String, Object> bulkImport(long teacherId, long courseIdArg, List<Map<String, Object>> rows) {
        long courseId = courseIdArg > 0 ? courseIdArg : teacherCourseId(teacherId);
        if (courseId == 0) {
            throw BizException.badRequest("E-EXER-011", "未找到所属课程，请先绑定班级或在文件中指定 courseId");
        }
        if (rows == null || rows.isEmpty()) {
            throw BizException.badRequest("E-EXER-012", "文件中没有可导入的题目");
        }
        if (rows.size() > 300) {
            throw BizException.badRequest("E-EXER-013", "单次最多导入 300 道题，请拆分文件");
        }
        List<Long> created = new ArrayList<>();
        List<Map<String, Object>> errors = new ArrayList<>();
        for (int i = 0; i < rows.size(); i++) {
            Map<String, Object> body = new LinkedHashMap<>(rows.get(i));
            body.putIfAbsent("courseId", courseId);
            try {
                String stem = str(body, "stem");
                if (str(body, "type").isBlank()) {
                    body.put("type", inferType(body, str(body, "answer")));
                }
                if (!(body.get("kpIds") instanceof List<?> list) || list.isEmpty()) {
                    List<Long> inferred = inferKpIds(courseId, stem);
                    if (inferred.isEmpty()) {
                        throw BizException.badRequest("E-EXER-005", "无法从题干识别知识点，请补充 kpIds 或知识点名称");
                    }
                    body.put("kpIds", inferred);
                }
                created.add(create(teacherId, body));
            } catch (BizException e) {
                errors.add(Map.of("row", i + 1, "message", e.getMessage()));
            } catch (Exception e) {
                errors.add(Map.of("row", i + 1, "message", "解析失败：" + e.getMessage()));
            }
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("total", rows.size());
        data.put("success", created.size());
        data.put("failed", errors.size());
        data.put("ids", created);
        data.put("errors", errors);
        data.put("courseId", courseId);
        return data;
    }

    public long teacherCourseId(long teacherId) {
        Map<String, Object> row = sql.row("""
                SELECT c.course_id FROM clazz c WHERE c.teacher_id = ?
                UNION SELECT c2.course_id FROM clazz c2 JOIN class_teacher ct ON ct.class_id = c2.id
                WHERE ct.teacher_id = ? LIMIT 1
                """, teacherId, teacherId);
        return row == null ? 0 : Sql.asLong(row.get("courseId"), 0);
    }
}