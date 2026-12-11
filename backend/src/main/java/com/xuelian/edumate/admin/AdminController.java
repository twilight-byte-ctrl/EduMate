package com.xuelian.edumate.admin;

import com.xuelian.edumate.analysis.EtlService;
import com.xuelian.edumate.common.ApiResult;
import com.xuelian.edumate.common.BizException;
import com.xuelian.edumate.common.CurrentUser;
import com.xuelian.edumate.common.PageResult;
import com.xuelian.edumate.common.RequireRole;
import com.xuelian.edumate.common.Sql;
import com.xuelian.edumate.dashboard.TeacherController;
import com.xuelian.edumate.dashboard.WarningService;
import com.xuelian.edumate.meta.MetaService;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 管理端（FR-A-01 / A-02 / D-01 / D-04 / D-05）。 */
@RestController
@RequestMapping("/api/admin")
@RequireRole({"ADMIN"})
public class AdminController {

    private final AdminService adminService;
    private final ImportService importService;
    private final EtlService etlService;
    private final WarningService warningService;
    private final MetaService metaService;
    private final Sql sql;
    private final org.springframework.security.crypto.password.PasswordEncoder encoder;
    private final com.xuelian.edumate.common.AuditService auditService;

    public AdminController(AdminService adminService, ImportService importService, EtlService etlService,
                           WarningService warningService, MetaService metaService, Sql sql,
                           org.springframework.security.crypto.password.PasswordEncoder encoder,
                           com.xuelian.edumate.common.AuditService auditService) {
        this.adminService = adminService;
        this.importService = importService;
        this.etlService = etlService;
        this.warningService = warningService;
        this.metaService = metaService;
        this.sql = sql;
        this.encoder = encoder;
        this.auditService = auditService;
    }

    @GetMapping("/overview")
    public ApiResult overview() {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("users", sql.count("SELECT COUNT(*) FROM app_user"));
        data.put("students", sql.count("SELECT COUNT(*) FROM student"));
        data.put("teachers", sql.count("SELECT COUNT(*) FROM teacher"));
        data.put("courses", sql.count("SELECT COUNT(*) FROM course"));
        data.put("classes", sql.count("SELECT COUNT(*) FROM clazz"));
        data.put("knowledgePoints", sql.count("SELECT COUNT(*) FROM knowledge_point"));
        data.put("exercises", sql.count("SELECT COUNT(*) FROM exercise WHERE status <> 'DELETED'"));
        data.put("answers", sql.count("SELECT COUNT(*) FROM answer_record"));
        data.put("kbChunks", sql.count("SELECT COUNT(*) FROM knowledge_base"));
        data.put("warnings", sql.count("SELECT COUNT(*) FROM academic_warning WHERE status <> 'RESOLVED'"));
        data.put("qaCount", sql.count("SELECT COUNT(*) FROM qa_log"));
        data.put("activeUsers7d", sql.count("""
                SELECT COUNT(DISTINCT user_id) FROM audit_log WHERE created_at >= ?
                """, LocalDateTime.now().minusDays(7)));
        data.put("model", sql.row("SELECT version, name, rouge_l, human_score, status FROM model_version WHERE status = 'ACTIVE' LIMIT 1"));
        Map<String, Object> latestQuality;
        try {
            latestQuality = etlService.latest();
        } catch (BizException e) {
            latestQuality = emptyQuality(e.getMessage());
        }
        data.put("dataQuality", latestQuality);
        data.put("recentAudit", adminService.auditLogs(null, null, 1, 8).items());
        return ApiResult.ok(data);
    }

    @GetMapping("/courses")
    public ApiResult courses() {
        return ApiResult.ok(metaService.courses());
    }

    @PostMapping("/courses")
    public ApiResult createCourse(@RequestBody Map<String, Object> body) {
        String code = requireText(body.get("code"), "课程编号不能为空");
        String name = requireText(body.get("name"), "课程名称不能为空");
        if (sql.row("SELECT id FROM course WHERE code = ?", code) != null) {
            throw BizException.badRequest(com.xuelian.edumate.common.ErrorCodes.ADM_DUPLICATE, "课程编号已存在");
        }
        long id = sql.insert("""
                INSERT INTO course(code, name, term, description, status, created_at) VALUES (?,?,?,?,?,?)
                """, code, name, text(body.get("term"), "2026-2027-1"),
                text(body.get("description"), ""), "ACTIVE", LocalDateTime.now());
        return ApiResult.ok(Map.of("id", id));
    }

    @PutMapping("/courses/{id}")
    public ApiResult updateCourse(@PathVariable long id, @RequestBody Map<String, Object> body) {
        if (sql.row("SELECT id FROM course WHERE id = ?", id) == null) {
            throw BizException.notFound("E-ADM-002", "课程不存在");
        }
        sql.update("UPDATE course SET name = COALESCE(?, name), term = COALESCE(?, term), description = COALESCE(?, description) WHERE id = ?",
                body.get("name"), body.get("term"), body.get("description"), id);
        return ApiResult.ok(true);
    }

    @GetMapping("/classes")
    public ApiResult classes() {
        return ApiResult.ok(metaService.classes());
    }

    @PostMapping("/classes")
    public ApiResult createClass(@RequestBody Map<String, Object> body) {
        String code = requireText(body.get("code"), "班级编号不能为空");
        String name = requireText(body.get("name"), "班级名称不能为空");
        long courseId = body.get("courseId") instanceof Number n ? n.longValue() : 0;
        if (courseId == 0 || sql.row("SELECT id FROM course WHERE id = ?", courseId) == null) {
            throw BizException.badRequest("E-ADM-002", "课程不存在");
        }
        if (sql.row("SELECT id FROM clazz WHERE code = ?", code) != null) {
            throw BizException.badRequest(com.xuelian.edumate.common.ErrorCodes.ADM_DUPLICATE, "班级编号已存在");
        }
        Long teacherId = body.get("teacherId") instanceof Number n ? n.longValue() : null;
        long id = sql.insert("""
                INSERT INTO clazz(code, name, course_id, grade, teacher_id, created_at) VALUES (?,?,?,?,?,?)
                """, code, name, courseId, text(body.get("grade"), "2024"), teacherId, LocalDateTime.now());
        return ApiResult.ok(Map.of("id", id));
    }

    @PutMapping("/classes/{id}")
    public ApiResult updateClass(@PathVariable long id, @RequestBody Map<String, Object> body) {
        if (sql.row("SELECT id FROM clazz WHERE id = ?", id) == null) {
            throw BizException.notFound("E-ADM-002", "班级不存在");
        }
        Long teacherId = body.get("teacherId") instanceof Number n ? n.longValue() : null;
        sql.update("""
                UPDATE clazz SET name = COALESCE(?, name), grade = COALESCE(?, grade),
                                 teacher_id = COALESCE(?, teacher_id), course_id = COALESCE(?, course_id)
                WHERE id = ?
                """, body.get("name"), body.get("grade"), teacherId,
                body.get("courseId") instanceof Number c ? c.longValue() : null, id);
        return ApiResult.ok(true);
    }

    @DeleteMapping("/classes/{id}")
    public ApiResult deleteClass(@PathVariable long id) {
        if (sql.count("SELECT COUNT(*) FROM student WHERE class_id = ?", id) > 0) {
            throw BizException.badRequest(com.xuelian.edumate.common.ErrorCodes.ADM_DEPENDENCY,
                    "班级下仍有学生，无法删除");
        }
        sql.update("DELETE FROM class_teacher WHERE class_id = ?", id);
        sql.update("DELETE FROM warning_rule WHERE class_id = ?", id);
        sql.update("DELETE FROM clazz WHERE id = ?", id);
        return ApiResult.ok(true);
    }

    @PostMapping("/users")
    public ApiResult createUser(@RequestBody Map<String, Object> body) {
        String role = requireText(body.get("role"), "角色不能为空").toUpperCase();
        if (!List.of("STUDENT", "TEACHER", "ADMIN").contains(role)) {
            throw BizException.badRequest(com.xuelian.edumate.common.ErrorCodes.ADM_ILLEGAL_ROLE, "角色不合法");
        }
        String username = requireText(body.get("username"), "登录名不能为空");
        String name = requireText(body.get("name"), "姓名不能为空");
        if (sql.row("SELECT id FROM app_user WHERE username = ?", username) != null) {
            throw BizException.badRequest(com.xuelian.edumate.common.ErrorCodes.ADM_DUPLICATE, "登录名已存在");
        }
        String password = text(body.get("password"), role.equals("STUDENT") ? "Student@123" : "Teacher@123");
        long userId = sql.insert("""
                INSERT INTO app_user(username, password_hash, name, role, status, phone, email, created_at)
                VALUES (?,?,?,?,?,?,?,?)
                """, username, encoder.encode(password), name, role, "ACTIVE",
                body.get("phone"), body.get("email"), LocalDateTime.now());
        if (role.equals("STUDENT")) {
            long classId = body.get("classId") instanceof Number n ? n.longValue() : 0;
            if (classId == 0 || sql.row("SELECT id FROM clazz WHERE id = ?", classId) == null) {
                throw BizException.badRequest("E-ADM-002", "班级不存在");
            }
            String studentNo = text(body.get("studentNo"), username);
            if (sql.row("SELECT id FROM student WHERE student_no = ?", studentNo) != null) {
                throw BizException.badRequest(com.xuelian.edumate.common.ErrorCodes.ADM_DUPLICATE, "学号已存在");
            }
            sql.insert("INSERT INTO student(user_id, student_no, class_id, grade, status, created_at) VALUES (?,?,?,?,?,?)",
                    userId, studentNo, classId, text(body.get("grade"), "2024"), "ACTIVE", LocalDateTime.now());
        } else if (role.equals("TEACHER")) {
            sql.insert("""
                    INSERT INTO teacher(user_id, teacher_no, title, department, status, created_at)
                    VALUES (?,?,?,?,?,?)
                    """, userId, text(body.get("teacherNo"), username), text(body.get("title"), "讲师"),
                    text(body.get("department"), "未分配"), "ACTIVE", LocalDateTime.now());
        }
        auditService.log("CREATE_USER", "app_user:" + userId, role + " " + username);
        return ApiResult.ok(Map.of("id", userId));
    }

    @PutMapping("/users/{id}")
    public ApiResult updateUser(@PathVariable long id, @RequestBody Map<String, Object> body) {
        Map<String, Object> user = sql.row("SELECT id, username FROM app_user WHERE id = ?", id);
        if (user == null) {
            throw BizException.notFound("E-USR-001", "账号不存在");
        }
        if (Boolean.TRUE.equals(body.get("resetPassword"))) {
            String role = String.valueOf(sql.row("SELECT role FROM app_user WHERE id = ?", id).get("role"));
            String password = text(body.get("password"), role.equals("STUDENT") ? "Student@123" : "Teacher@123");
            sql.update("UPDATE app_user SET password_hash = ? WHERE id = ?", encoder.encode(password), id);
            auditService.log("RESET_PASSWORD", "app_user:" + id, "管理员重置密码");
            return ApiResult.ok(true);
        }
        boolean enabled = !(body.get("status") != null && "DISABLED".equalsIgnoreCase(String.valueOf(body.get("status"))));
        adminService.toggleUser(id, enabled);
        sql.update("UPDATE app_user SET name = COALESCE(?, name), phone = COALESCE(?, phone), email = COALESCE(?, email) WHERE id = ?",
                body.get("name"), body.get("phone"), body.get("email"), id);
        return ApiResult.ok(true);
    }

    @GetMapping("/users")
    public ApiResult users(@RequestParam(required = false) String role,
                                                            @RequestParam(required = false) String keyword,
                                                            @RequestParam(defaultValue = "1") int page,
                                                            @RequestParam(defaultValue = "10") int size) {
        return ApiResult.ok(adminService.users(role, keyword, page, size));
    }

    @PatchMapping("/users/{id}")
    public ApiResult toggleUser(@PathVariable long id, @RequestBody Map<String, Object> body) {
        boolean enabled = !(body.get("status") != null && "DISABLED".equalsIgnoreCase(String.valueOf(body.get("status"))));
        return ApiResult.ok(adminService.toggleUser(id, enabled));
    }

    @GetMapping("/configs")
    public ApiResult configs() {
        return ApiResult.ok(adminService.configs());
    }

    @PutMapping("/configs")
    public ApiResult updateConfigs(@RequestBody Map<String, Object> body) {
        return ApiResult.ok(adminService.updateConfigs(body));
    }

    @PostMapping("/import/{type}")
    public ApiResult importData(@PathVariable String type,
                                                     @RequestParam("file") MultipartFile file) {
        return ApiResult.ok(importService.importData(type.toUpperCase(), file, CurrentUser.require().id()));
    }

    @GetMapping("/import/tasks")
    public ApiResult importTasks(@RequestParam(required = false) String type,
                                                      @RequestParam(defaultValue = "1") int page,
                                                      @RequestParam(defaultValue = "10") int size) {
        return ApiResult.ok(importService.tasks(type, page, size));
    }

    @GetMapping("/import/tasks/{id}/errors")
    public void importErrors(@PathVariable long id, HttpServletResponse response) throws IOException {
        TeacherController.writeCsv(response, "import-errors-" + id + ".csv", importService.errorCsv(id));
    }

    @GetMapping("/data-quality")
    public ApiResult dataQuality() {
        try {
            return ApiResult.ok(etlService.latest());
        } catch (BizException e) {
            return ApiResult.ok(emptyQuality("尚未执行过数据清洗"));
        }
    }

    private Map<String, Object> emptyQuality(String message) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("batchNo", null);
        data.put("total", 0);
        data.put("valid", 0);
        data.put("qualityScore", 0);
        data.put("message", message);
        return data;
    }

    @GetMapping("/data-quality/history")
    public ApiResult dataQualityHistory(@RequestParam(defaultValue = "10") int limit) {
        return ApiResult.ok(etlService.history(limit));
    }

    @PostMapping("/etl/run")
    public ApiResult etlRun() {
        return ApiResult.ok(etlService.run());
    }

    @GetMapping("/export/{type}")
    public void export(@PathVariable String type,
                       @RequestParam(required = false) Long classId,
                       HttpServletResponse response) throws IOException {
        String kind = type.toLowerCase();
        String csv = switch (kind) {
            case "answers" -> exportAnswers(classId);
            case "mastery" -> exportMastery(classId);
            case "warnings" -> exportWarnings(classId);
            default -> throw BizException.badRequest("E-ADM-002", "不支持的导出类型：" + type);
        };
        TeacherController.writeCsv(response, kind + ".csv", csv);
    }

    @GetMapping("/audit-logs")
    public ApiResult auditLogs(@RequestParam(required = false) String action,
                                                                @RequestParam(required = false) String keyword,
                                                                @RequestParam(defaultValue = "1") int page,
                                                                @RequestParam(defaultValue = "10") int size) {
        return ApiResult.ok(adminService.auditLogs(action, keyword, page, size));
    }

    @GetMapping("/model-versions")
    public ApiResult models() {
        return ApiResult.ok(adminService.models());
    }

    @PostMapping("/model-versions")
    public ApiResult addModel(@RequestBody Map<String, Object> body) {
        return ApiResult.ok(adminService.addModel(body));
    }

    @PostMapping("/model-versions/{version}/activate")
    public ApiResult activateModel(@PathVariable String version) {
        return ApiResult.ok(adminService.activateModel(version));
    }

    @GetMapping("/knowledge-base")
    public ApiResult knowledgeBase(@RequestParam(required = false) Long courseId,
                                                                    @RequestParam(required = false) String keyword,
                                                                    @RequestParam(defaultValue = "1") int page,
                                                                    @RequestParam(defaultValue = "10") int size) {
        int p = Math.max(1, page);
        int s = Math.min(100, Math.max(1, size));
        StringBuilder where = new StringBuilder(" WHERE 1 = 1");
        List<Object> args = new ArrayList<>();
        if (courseId != null) {
            where.append(" AND kb.course_id = ?");
            args.add(courseId);
        }
        if (keyword != null && !keyword.isBlank()) {
            where.append(" AND (kb.title LIKE ? OR kb.content LIKE ?)");
            args.add("%" + keyword.trim() + "%");
            args.add("%" + keyword.trim() + "%");
        }
        long total = sql.count("SELECT COUNT(*) FROM knowledge_base kb" + where, args.toArray());
        List<Object> pageArgs = new ArrayList<>(args);
        pageArgs.add(s);
        pageArgs.add((p - 1) * s);
        List<Map<String, Object>> items = sql.rows("""
                SELECT kb.*, c.name AS course_name FROM knowledge_base kb LEFT JOIN course c ON c.id = kb.course_id
                """ + where + " ORDER BY kb.id DESC LIMIT ? OFFSET ?", pageArgs.toArray());
        return ApiResult.ok(new PageResult<>(items, p, s, total));
    }

    @PostMapping("/knowledge-base")
    public ApiResult addKnowledge(@RequestBody Map<String, Object> body) {
        String title = requireText(body.get("title"), "标题不能为空");
        String content = requireText(body.get("content"), "内容不能为空");
        long courseId = body.get("courseId") instanceof Number n ? n.longValue() : 0;
        if (courseId == 0) {
            throw BizException.badRequest("E-ADM-002", "请指定课程");
        }
        int chunkNo = sql.count("SELECT COUNT(*) FROM knowledge_base WHERE course_id = ?", courseId) == 0 ? 1 : 1;
        long id = sql.insert("""
                INSERT INTO knowledge_base(course_id, title, chunk_no, content, tokens, source, created_at)
                VALUES (?,?,?,?,?,?,?)
                """, courseId, title, chunkNo, content, content.length() / 2, text(body.get("source"), "MANUAL"), LocalDateTime.now());
        return ApiResult.ok(Map.of("id", id));
    }

    @PutMapping("/knowledge-base/{id}")
    public ApiResult updateKnowledge(@PathVariable long id, @RequestBody Map<String, Object> body) {
        if (sql.row("SELECT id FROM knowledge_base WHERE id = ?", id) == null) {
            throw BizException.notFound("E-ADM-002", "知识库切片不存在");
        }
        Object content = body.get("content");
        sql.update("""
                UPDATE knowledge_base SET title = COALESCE(?, title), content = COALESCE(?, content),
                                          tokens = COALESCE(?, tokens), source = COALESCE(?, source)
                WHERE id = ?
                """, body.get("title"), content,
                content == null ? null : String.valueOf(content).length() / 2,
                body.get("source"), id);
        return ApiResult.ok(true);
    }

    @DeleteMapping("/knowledge-base/{id}")
    public ApiResult deleteKnowledge(@PathVariable long id) {
        sql.update("DELETE FROM knowledge_base WHERE id = ?", id);
        return ApiResult.ok(true);
    }

    @GetMapping("/demo/stats")
    public ApiResult demoStats() {
        return ApiResult.ok(adminService.demoStats());
    }

    @PostMapping("/demo/generate")
    public ApiResult demoGenerate(@RequestBody(required = false) Map<String, Object> body) {
        long seed = body != null && body.get("seed") instanceof Number n ? n.longValue() : 20260901L;
        return ApiResult.ok(adminService.demoGenerate(seed));
    }

    @PostMapping("/demo/reset")
    public ApiResult demoReset(@RequestBody(required = false) Map<String, Object> body) {
        long seed = body != null && body.get("seed") instanceof Number n ? n.longValue() : 20260901L;
        return ApiResult.ok(adminService.demoReset(seed));
    }

    private String exportAnswers(Long classId) {
        StringBuilder where = new StringBuilder(" WHERE 1 = 1");
        List<Object> args = new ArrayList<>();
        if (classId != null) {
            where.append(" AND s.class_id = ?");
            args.add(classId);
        }
        List<Map<String, Object>> rows = sql.rows("""
                SELECT s.student_no, u.name AS student_name, c.name AS class_name, e.title, a.answer_text,
                       e.answer AS correct_answer, a.is_correct, a.error_tag, a.duration_sec, a.submitted_at
                FROM answer_record a JOIN student s ON s.id = a.student_id JOIN app_user u ON u.id = s.user_id
                JOIN clazz c ON c.id = s.class_id JOIN exercise e ON e.id = a.exercise_id
                """ + where + " ORDER BY a.submitted_at DESC", args.toArray());
        StringBuilder sb = csvHeader("学号", "学生姓名", "班级", "题目标题", "学生作答", "正确答案", "是否正确", "错因", "时长(秒)", "提交时间");
        for (Map<String, Object> row : rows) {
            sb.append(csv(row.get("studentNo"))).append(',')
                    .append(csv(row.get("studentName"))).append(',')
                    .append(csv(row.get("className"))).append(',')
                    .append(csv(row.get("title"))).append(',')
                    .append(csv(row.get("answerText"))).append(',')
                    .append(csv(row.get("correctAnswer"))).append(',')
                    .append(Sql.asLong(row.get("isCorrect"), 0) == 1 ? "是" : "否").append(',')
                    .append(csv(row.get("errorTag"))).append(',')
                    .append(csv(row.get("durationSec"))).append(',')
                    .append(csv(row.get("submittedAt"))).append('\n');
        }
        return sb.toString();
    }

    private String exportMastery(Long classId) {
        StringBuilder where = new StringBuilder(" WHERE 1 = 1");
        List<Object> args = new ArrayList<>();
        if (classId != null) {
            where.append(" AND s.class_id = ?");
            args.add(classId);
        }
        List<Map<String, Object>> rows = sql.rows("""
                SELECT s.student_no, u.name AS student_name, c.name AS class_name, k.code AS kp_code, k.name AS kp_name,
                       m.score, m.attempts, m.correct_count, m.updated_at
                FROM mastery m JOIN student s ON s.id = m.student_id JOIN app_user u ON u.id = s.user_id
                JOIN clazz c ON c.id = s.class_id JOIN knowledge_point k ON k.id = m.kp_id
                """ + where + " ORDER BY s.student_no, k.code", args.toArray());
        StringBuilder sb = csvHeader("学号", "学生姓名", "班级", "知识点编码", "知识点", "掌握度", "作答次数", "正确次数", "更新时间");
        for (Map<String, Object> row : rows) {
            sb.append(csv(row.get("studentNo"))).append(',')
                    .append(csv(row.get("studentName"))).append(',')
                    .append(csv(row.get("className"))).append(',')
                    .append(csv(row.get("kpCode"))).append(',')
                    .append(csv(row.get("kpName"))).append(',')
                    .append(csv(row.get("score"))).append(',')
                    .append(csv(row.get("attempts"))).append(',')
                    .append(csv(row.get("correctCount"))).append(',')
                    .append(csv(row.get("updatedAt"))).append('\n');
        }
        return sb.toString();
    }

    private String exportWarnings(Long classId) {
        List<Long> all = new ArrayList<>();
        sql.rows("SELECT id FROM clazz").forEach(r -> all.add(Sql.asLong(r.get("id"), 0)));
        List<Map<String, Object>> rows = warningService.exportRows(all, classId, null);
        StringBuilder sb = csvHeader("学号", "学生姓名", "班级", "预警级别", "触发原因", "状态", "触发时间");
        for (Map<String, Object> row : rows) {
            sb.append(csv(row.get("studentNo"))).append(',')
                    .append(csv(row.get("studentName"))).append(',')
                    .append(csv(row.get("className"))).append(',')
                    .append(csv(row.get("level"))).append(',')
                    .append(csv(row.get("reason"))).append(',')
                    .append(csv(row.get("status"))).append(',')
                    .append(csv(row.get("createdAt"))).append('\n');
        }
        return sb.toString();
    }

    private static StringBuilder csvHeader(String... names) {
        return new StringBuilder("\uFEFF").append(String.join(",", names)).append('\n');
    }

    private static String csv(Object value) {
        if (value == null) {
            return "";
        }
        String text = String.valueOf(value);
        if (text.contains(",") || text.contains("\"") || text.contains("\n")) {
            return '"' + text.replace("\"", "\"\"") + '"';
        }
        return text;
    }

    private static String text(Object value, String fallback) {
        return value == null || String.valueOf(value).isBlank() ? fallback : String.valueOf(value);
    }

    private static String requireText(Object value, String message) {
        if (value == null || String.valueOf(value).isBlank()) {
            throw BizException.badRequest("E-ADM-002", message);
        }
        return String.valueOf(value).trim();
    }
}
