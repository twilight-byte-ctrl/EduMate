package com.xuelian.edumate.dashboard;

import com.xuelian.edumate.common.ApiResult;
import com.xuelian.edumate.common.BizException;
import com.xuelian.edumate.common.ErrorCodes;
import com.xuelian.edumate.common.CurrentUser;
import com.xuelian.edumate.common.PageResult;
import com.xuelian.edumate.common.RequireRole;
import com.xuelian.edumate.common.Sql;
import com.xuelian.edumate.exercise.ExerciseService;
import com.xuelian.edumate.meta.MetaService;
import com.xuelian.edumate.prep.PrepService;
import com.xuelian.edumate.qa.QaService;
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

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 教师端（FR-T-01～T-04）。 */
@RestController
@RequestMapping("/api/teacher")
@RequireRole({"TEACHER", "ADMIN"})
public class TeacherController {

    private final DashboardService dashboardService;
    private final WarningService warningService;
    private final PrepService prepService;
    private final QaService qaService;
    private final ExerciseService exerciseService;
    private final MetaService metaService;
    private final com.xuelian.edumate.admin.ImportService importService;
    private final Sql sql;
    private final com.xuelian.edumate.common.Guard guard;
    private final TeacherMessageService messageService;
    private final com.xuelian.edumate.exercise.AssignmentSubmissionService assignmentSubmissionService;

    public TeacherController(DashboardService dashboardService, WarningService warningService, PrepService prepService,
                             QaService qaService, ExerciseService exerciseService, MetaService metaService,
                             com.xuelian.edumate.admin.ImportService importService, Sql sql,
                             com.xuelian.edumate.common.Guard guard, TeacherMessageService messageService,
                             com.xuelian.edumate.exercise.AssignmentSubmissionService assignmentSubmissionService) {
        this.dashboardService = dashboardService;
        this.warningService = warningService;
        this.prepService = prepService;
        this.qaService = qaService;
        this.exerciseService = exerciseService;
        this.metaService = metaService;
        this.importService = importService;
        this.sql = sql;
        this.guard = guard;
        this.messageService = messageService;
        this.assignmentSubmissionService = assignmentSubmissionService;
    }

    @GetMapping("/classes")
    public ApiResult classes() {
        return ApiResult.ok(metaService.classes());
    }

    @GetMapping("/dashboard")
    public ApiResult dashboard(@RequestParam(required = false) Long classId) {
        long id = resolveClassId(classId);
        Map<String, Object> raw = dashboardService.dashboard(id);
        Map<String, Object> data = new LinkedHashMap<>();
        Object cls = raw.get("class");
        if (cls instanceof Map<?, ?> m) {
            m.forEach((k, v) -> data.put(String.valueOf(k), v));
        }
        Object summary = raw.get("summary");
        if (summary instanceof Map<?, ?> m) {
            m.forEach((k, v) -> data.put(String.valueOf(k), v));
        }
        data.put("distribution", raw.get("distribution"));
        data.put("weakKps", raw.get("weakKps"));
        data.put("knowledgePoints", raw.get("knowledgePoints"));
        data.put("trend", raw.get("trend"));
        data.put("dataQuality", raw.get("dataQuality"));
        data.put("explain", raw.get("explain"));
        return ApiResult.ok(data);
    }

    @GetMapping("/dashboard/knowledge-points")
    public ApiResult knowledgePoints(@RequestParam(required = false) Long classId) {
        long id = resolveClassId(classId);
        return ApiResult.ok(dashboardService.knowledgePoints(id));
    }

    @GetMapping("/dashboard/students")
    public ApiResult students(@RequestParam(required = false) Long classId,
                                                         @RequestParam(required = false) Long kpId,
                                                         @RequestParam(required = false) String keyword,
                                                         @RequestParam(required = false) String warning,
                                                         @RequestParam(defaultValue = "1") int page,
                                                         @RequestParam(defaultValue = "50") int size) {
        long id = resolveClassId(classId);
        List<Map<String, Object>> all = dashboardService.students(id, kpId, keyword, warning, 1, 5000);
        int from = Math.max(0, (page - 1) * size);
        List<Map<String, Object>> rows = from >= all.size() ? List.of()
                : all.subList(from, Math.min(all.size(), from + size));
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("list", rows);
        data.put("total", all.size());
        data.put("page", page);
        data.put("size", size);
        return ApiResult.ok(data);
    }

    @GetMapping("/students/{studentId}")
    public ApiResult studentDetail(@PathVariable long studentId,
                                                        @RequestParam(required = false) Long classId) {
        long studentClass = resolveStudentClass(studentId);
        if (classId != null) {
            guard.classAccess(classId);
        }
        return ApiResult.ok(dashboardService.studentDetail(studentClass, studentId));
    }

    @GetMapping("/warnings")
    public ApiResult warnings(@RequestParam(required = false) Long classId,
                                                               @RequestParam(required = false) String level,
                                                               @RequestParam(required = false) String status,
                                                               @RequestParam(defaultValue = "1") int page,
                                                               @RequestParam(defaultValue = "10") int size) {
        return ApiResult.ok(warningService.list(guard.classIds(), classId, level, status, page, size));
    }

    @PostMapping("/warnings/generate")
    public ApiResult generateWarnings(@RequestParam(required = false) Long classId,
                                      @RequestBody(required = false) Map<String, Object> body) {
        List<Long> classIds = guard.classIds();
        if (classId == null && body != null && body.get("classId") instanceof Number n) {
            classId = n.longValue();
        }
        if (classId != null) {
            guard.classAccess(classId);
            classIds = List.of(classId);
        }
        return ApiResult.ok(warningService.generate(classIds));
    }

    @GetMapping("/warnings/stats")
    public ApiResult warningStats(@RequestParam(required = false) Long classId) {
        return ApiResult.ok(warningService.stats(guard.classIds(), classId));
    }

    @PatchMapping("/warnings/{id}")
    public ApiResult updateWarning(@PathVariable long id, @RequestBody Map<String, Object> body) {
        String status = body.get("status") == null ? null : String.valueOf(body.get("status"));
        String note = body.get("note") == null ? null : String.valueOf(body.get("note"));
        return ApiResult.ok(warningService.updateStatus(guard.classIds(), id, status, note));
    }

    /** 发消息给该学生并标记「已联系」；学生端在消息中心看到留言。 */
    @PostMapping("/warnings/{id}/contact")
    public ApiResult contactWarning(@PathVariable long id, @RequestBody(required = false) Map<String, Object> body) {
        String message = body == null || body.get("message") == null ? null : String.valueOf(body.get("message"));
        return ApiResult.ok(warningService.contact(guard.classIds(), id, message));
    }

    /** 一键生成给该学生的提醒消息草稿（大模型改写预警原因，失败时回退模板）。 */
    @PostMapping("/warnings/{id}/draft-message")
    public ApiResult draftWarningMessage(@PathVariable long id) {
        return ApiResult.ok(warningService.draftMessage(guard.classIds(), id));
    }

    /** 学生名册：与预警解耦，任何在册学生都能查看并发消息。 */
    @GetMapping("/students")
    public ApiResult students(@RequestParam(required = false) Long classId,
                              @RequestParam(required = false) String keyword,
                              @RequestParam(defaultValue = "1") int page,
                              @RequestParam(defaultValue = "20") int size) {
        return ApiResult.ok(messageService.students(guard.classIds(), classId, keyword, page, size));
    }

    /** 让大模型根据学生当前学情起草一条一对一消息（不依赖预警）。 */
    @PostMapping("/students/{id}/draft-message")
    public ApiResult draftStudentMessage(@PathVariable long id) {
        return ApiResult.ok(messageService.draft(guard.classIds(), id));
    }

    /** 给任意学生发消息，学生端在消息中心看到。 */
    @PostMapping("/students/{id}/message")
    public ApiResult sendStudentMessage(@PathVariable long id,
                                        @RequestBody(required = false) Map<String, Object> body) {
        String message = body == null || body.get("message") == null ? null : String.valueOf(body.get("message"));
        return ApiResult.ok(messageService.send(guard.classIds(), id, message));
    }

    @GetMapping("/warnings/export")
    public void exportWarnings(@RequestParam(required = false) Long classId,
                               @RequestParam(required = false) String status,
                               HttpServletResponse response) throws IOException {
        List<Map<String, Object>> rows = warningService.exportRows(guard.classIds(), classId, status);
        List<String> headers = List.of("学生姓名", "学号", "班级", "预警级别", "触发原因", "状态", "触发时间");
        StringBuilder sb = new StringBuilder();
        sb.append('\uFEFF').append(String.join(",", headers)).append('\n');
        for (Map<String, Object> row : rows) {
            sb.append(csv(row.get("studentName"))).append(',')
                    .append(csv(row.get("studentNo"))).append(',')
                    .append(csv(row.get("className"))).append(',')
                    .append(csv(row.get("level"))).append(',')
                    .append(csv(row.get("reason"))).append(',')
                    .append(csv(row.get("status"))).append(',')
                    .append(csv(row.get("createdAt"))).append('\n');
        }
        writeCsv(response, "warnings.csv", sb.toString());
    }

    @GetMapping("/warning-rules")
    public ApiResult rule(@RequestParam(required = false) Long classId) {
        return ApiResult.ok(warningService.rule(resolveClassId(classId)));
    }

    @PutMapping("/warning-rules")
    public ApiResult saveRule(@RequestBody Map<String, Object> body) {
        long classId = body.get("classId") instanceof Number n ? n.longValue() : resolveClassId(null);
        guard.classAccess(classId);
        double threshold = body.get("masteryThreshold") instanceof Number n ? n.doubleValue() : 0.4;
        Object missingRaw = body.get("missingHomeworkCount") != null
                ? body.get("missingHomeworkCount") : body.get("consecutiveMisses");
        int missing = missingRaw instanceof Number n ? n.intValue() : 2;
        Boolean auto = body.get("autoGenerate") instanceof Boolean b ? b : null;
        Map<String, Object> saved = new LinkedHashMap<>(warningService.saveRule(classId, threshold, missing, auto));
        // 规则保存后立即按新规则重算本班预警：条件消失的自动解除，条件变化的只刷新等级与原因（保留已联系）
        Map<String, Object> applied = warningService.generate(List.of(classId));
        saved.put("scanned", applied.get("scanned"));
        saved.put("created", applied.get("created"));
        saved.put("updated", applied.get("updated"));
        saved.put("resolved", applied.get("resolved"));
        saved.put("skipped", applied.get("skipped"));
        return ApiResult.ok(saved);
    }

    @GetMapping("/qa-log")
    public ApiResult qaLog(@RequestParam(defaultValue = "1") int page,
                                       @RequestParam(defaultValue = "10") int size) {
        return ApiResult.ok(qaService.teacherLogs(guard.classIds(), page, size));
    }

    @PostMapping("/prep/generate")
    public ApiResult prepGenerate(@RequestBody Map<String, Object> body) {
        long classId = body.get("classId") instanceof Number n ? n.longValue() : 0;
        long kpId = body.get("kpId") instanceof Number n ? n.longValue() : 0;
        int count = body.get("count") instanceof Number n ? n.intValue() : 8;
        Map<String, Object> distribution = body.get("distribution") instanceof Map<?, ?> m
                ? toMap(m) : Map.of();
        String style = body.get("style") == null ? null : String.valueOf(body.get("style"));
        List<String> types = new ArrayList<>();
        if (body.get("types") instanceof List<?> list) {
            for (Object t : list) {
                types.add(String.valueOf(t));
            }
        }
        Map<String, Integer> typeCounts = new LinkedHashMap<>();
        if (body.get("typeCounts") instanceof Map<?, ?> map) {
            map.forEach((key, value) -> {
                if (value instanceof Number n) {
                    typeCounts.put(String.valueOf(key).toUpperCase(), n.intValue());
                }
            });
        }
        boolean withOutline = body.get("withOutline") instanceof Boolean b && b;
        long teacherId = guard.currentTeacherId();
        if (classId == 0) {
            classId = prepService.classOfTeacher(teacherId);
        } else {
            prepService.assertClassAccess(teacherId, classId);
        }
        return ApiResult.ok(prepService.generate(teacherId, classId, kpId, count, distribution, types,
                typeCounts.isEmpty() ? null : typeCounts, style, withOutline));
    }

    private static Map<String, Object> toMap(Map<?, ?> m) {
        Map<String, Object> item = new LinkedHashMap<>();
        m.forEach((k, v) -> item.put(String.valueOf(k), v));
        return item;
    }

    @GetMapping("/prep/drafts")
    public ApiResult drafts(@RequestParam(defaultValue = "1") int page,
                                                 @RequestParam(defaultValue = "10") int size) {
        return ApiResult.ok(prepService.list(guard.currentTeacherId(), page, size));
    }

    @GetMapping("/prep/drafts/{id}")
    public ApiResult draft(@PathVariable long id) {
        return ApiResult.ok(prepService.get(guard.currentTeacherId(), id));
    }

    @PutMapping("/prep/drafts/{id}")
    public ApiResult updateDraft(@PathVariable long id, @RequestBody Map<String, Object> body) {
        List<String> outline = new ArrayList<>();
        if (body.get("outline") instanceof List<?> list) {
            for (Object o : list) {
                outline.add(String.valueOf(o));
            }
        }
        List<Map<String, Object>> exercises = new ArrayList<>();
        if (body.get("exercises") instanceof List<?> list) {
            for (Object o : list) {
                if (o instanceof Map<?, ?> m) {
                    Map<String, Object> item = new LinkedHashMap<>();
                    m.forEach((k, v) -> item.put(String.valueOf(k), v));
                    exercises.add(item);
                }
            }
        }
        return ApiResult.ok(prepService.update(guard.currentTeacherId(), id, outline, exercises));
    }

    @DeleteMapping("/prep/drafts/{id}")
    public ApiResult deleteDraft(@PathVariable long id) {
        prepService.delete(guard.currentTeacherId(), id);
        return ApiResult.ok(true);
    }

    @PostMapping("/prep/drafts/{id}/publish")
    public ApiResult publish(@PathVariable long id,
                             @RequestBody(required = false) Map<String, Object> body) {
        String title = body == null ? null : (String) body.get("title");
        boolean withAssignment = body == null || !Boolean.FALSE.equals(body.get("createAssignment"));
        LocalDateTime dueAt = null;
        Object rawDue = body == null ? null : body.get("dueAt");
        if (rawDue instanceof String text && !text.isBlank()) {
            dueAt = LocalDateTime.parse(text.length() > 16 ? text.substring(0, 19) : text);
        }
        return ApiResult.ok(prepService.publish(guard.currentTeacherId(), id, title, dueAt, withAssignment));
    }

    @GetMapping("/exercises")
    public ApiResult exercises(@RequestParam(required = false) String keyword,
                                           @RequestParam(required = false) String type,
                                           @RequestParam(defaultValue = "1") int page,
                                           @RequestParam(defaultValue = "10") int size) {
        return ApiResult.ok(exerciseService.listForTeacher(guard.currentTeacherId(), keyword, type, page, size));
    }

    @PostMapping("/exercises")
    public ApiResult createExercise(@RequestBody Map<String, Object> body) {
        long teacherId = guard.currentTeacherId();
        long id = exerciseService.create(teacherId, body);
        return ApiResult.ok(Map.of("id", id));
    }

    /**
     * 题库批量上传（FR-T-04）：CSV/Excel，表头「题干,题型,选项,答案,解析,难度,知识点编码」，
     * 题型与知识点可留空由后端自动识别；逐行校验，返回成功条数与失败行号原因。
     */
    @PostMapping("/exercises/import")
    public ApiResult importExercises(@RequestParam("file") org.springframework.web.multipart.MultipartFile file,
                                     @RequestParam(required = false) Long courseId) throws IOException {
        long teacherId = guard.currentTeacherId();
        long course = courseId != null ? courseId : exerciseService.teacherCourseId(teacherId);
        if (course == 0) {
            throw BizException.badRequest("E-EXER-011", "当前账号未绑定班级/课程，无法导入题库");
        }
        if (courseId != null) {
            boolean allowed = sql.count("""
                    SELECT COUNT(*) FROM clazz WHERE course_id = ? AND (teacher_id = ? OR id IN
                    (SELECT class_id FROM class_teacher WHERE teacher_id = ?))
                    """, course, teacherId, teacherId) > 0;
            if (!allowed) {
                throw BizException.forbidden("无权导入该课程题目");
            }
        }
        List<Map<String, Object>> rows = importService.exerciseRows(file, course);
        return ApiResult.ok(exerciseService.bulkImport(teacherId, course, rows));
    }

    @PutMapping("/exercises/{id}")
    public ApiResult updateExercise(@PathVariable long id, @RequestBody Map<String, Object> body) {
        exerciseService.update(id, body);
        return ApiResult.ok(true);
    }

    @DeleteMapping("/exercises/{id}")
    public ApiResult deleteExercise(@PathVariable long id) {
        exerciseService.delete(id);
        return ApiResult.ok(true);
    }

    @GetMapping("/assignments")
    public ApiResult assignments(@RequestParam(required = false) Long classId,
                                                       @RequestParam(defaultValue = "1") int page,
                                                       @RequestParam(defaultValue = "10") int size) {
        List<Long> classIds = guard.classIds();
        if (classId != null) {
            guard.classAccess(classId);
            classIds = List.of(classId);
        }
        if (classIds.isEmpty()) {
            return ApiResult.ok(PageResult.empty(page, size));
        }
        String in = classIds.stream().map(String::valueOf).collect(java.util.stream.Collectors.joining(","));
        String where = " WHERE a.class_id IN (" + in + ")";
        List<Map<String, Object>> items = sql.rows("""
                SELECT a.id, a.class_id, c.name AS class_name, a.title, a.exercise_ids, a.due_at, a.created_at,
                       (SELECT COUNT(*) FROM submission s JOIN student st ON st.id = s.student_id
                         WHERE s.assignment_id = a.id AND s.status <> 'PENDING' AND st.class_id = a.class_id) AS submitted_count,
                       (SELECT COUNT(*) FROM student st WHERE st.class_id = a.class_id) AS student_count
                FROM assignment a JOIN clazz c ON c.id = a.class_id
                """ + where + " ORDER BY a.id DESC LIMIT ? OFFSET ?", size, (page - 1) * size);
        long total = sql.count("SELECT COUNT(*) FROM assignment a" + where);
        return ApiResult.ok(PageResult.of(items, total, page, size));
    }

    /** 作业详情：题目清单 + 每名学生的提交状态，供教师端作业页展示完成率与未交名单。 */
    @GetMapping("/assignments/{id}")
    public ApiResult assignmentDetail(@PathVariable long id) {
        Map<String, Object> row = sql.row("""
                SELECT a.*, c.name AS class_name FROM assignment a JOIN clazz c ON c.id = a.class_id WHERE a.id = ?
                """, id);
        if (row == null) {
            throw BizException.notFound("E-ASSIGN-001", "作业不存在");
        }
        guard.classAccess(Sql.asLong(row.get("classId"), 0));
        List<Map<String, Object>> exercises = new ArrayList<>();
        List<Long> ids = new ArrayList<>();
        for (String part : String.valueOf(row.get("exerciseIds")).split(",")) {
            if (!part.isBlank()) {
                try {
                    ids.add(Long.parseLong(part.trim()));
                } catch (NumberFormatException ignored) {
                    // 忽略脏数据
                }
            }
        }
        for (Long exerciseId : ids) {
            Map<String, Object> exercise = sql.row("""
                    SELECT id, title, type, difficulty, kp_ids FROM exercise WHERE id = ?
                    """, exerciseId);
            if (exercise != null) {
                exercises.add(exercise);
            }
        }
        List<Map<String, Object>> students = sql.rows("""
                SELECT s.id AS student_id, s.student_no, u.name AS student_name,
                       (SELECT s2.status FROM submission s2 WHERE s2.assignment_id = ? AND s2.student_id = s.id) AS status,
                       (SELECT s2.submitted_at FROM submission s2 WHERE s2.assignment_id = ? AND s2.student_id = s.id) AS submitted_at,
                       (SELECT s2.score FROM submission s2 WHERE s2.assignment_id = ? AND s2.student_id = s.id) AS score
                FROM student s JOIN app_user u ON u.id = s.user_id
                WHERE s.class_id = ?
                ORDER BY s.student_no
                """, id, id, id, row.get("classId"));
        long submitted = students.stream().filter(s -> s.get("status") != null && !"PENDING".equals(s.get("status"))).count();
        Map<String, Object> stats = new LinkedHashMap<>();
        stats.put("studentCount", students.size());
        stats.put("submittedCount", submitted);
        stats.put("submitRate", students.isEmpty() ? 0 : Math.round(submitted * 1000.0 / students.size()) / 1000.0);
        stats.put("exerciseCount", exercises.size());
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("assignment", row);
        data.put("exercises", exercises);
        data.put("students", students);
        data.put("stats", stats);
        return ApiResult.ok(data);
    }

    @PutMapping("/assignments/{id}")
    public ApiResult updateAssignment(@PathVariable long id, @RequestBody Map<String, Object> body) {
        Map<String, Object> row = sql.row("SELECT * FROM assignment WHERE id = ?", id);
        if (row == null) {
            throw BizException.notFound("E-ASSIGN-001", "作业不存在");
        }
        guard.classAccess(Sql.asLong(row.get("classId"), 0));
        String title = body.get("title") == null ? String.valueOf(row.get("title")) : String.valueOf(body.get("title"));
        Object dueAt = body.get("dueAt");
        java.time.LocalDateTime due = dueAt == null ? null
                : java.time.LocalDateTime.parse(String.valueOf(dueAt).replace(' ', 'T'));
        List<Long> exerciseIds = new ArrayList<>();
        if (body.get("exerciseIds") instanceof List<?> list) {
            for (Object o : list) {
                if (o instanceof Number n) {
                    exerciseIds.add(n.longValue());
                }
            }
        }
        String exerciseText = exerciseIds.isEmpty() ? String.valueOf(row.get("exerciseIds"))
                : exerciseIds.stream().map(String::valueOf).collect(java.util.stream.Collectors.joining(","));
        if (due == null) {
            sql.update("UPDATE assignment SET title = ?, exercise_ids = ? WHERE id = ?", title, exerciseText, id);
        } else {
            sql.update("UPDATE assignment SET title = ?, exercise_ids = ?, due_at = ? WHERE id = ?", title, exerciseText, due, id);
        }
        return ApiResult.ok(Map.of("success", true));
    }

    @DeleteMapping("/assignments/{id}")
    public ApiResult deleteAssignment(@PathVariable long id) {
        Map<String, Object> row = sql.row("SELECT class_id FROM assignment WHERE id = ?", id);
        if (row == null) {
            throw BizException.notFound("E-ASSIGN-001", "作业不存在");
        }
        guard.classAccess(Sql.asLong(row.get("classId"), 0));
        sql.update("DELETE FROM submission WHERE assignment_id = ?", id);
        sql.update("DELETE FROM assignment WHERE id = ?", id);
        return ApiResult.ok(Map.of("success", true));
    }

    /** 批改：给某学生的作业打分并写评语。 */
    @PutMapping("/assignments/{id}/submissions/{studentId}/grade")
    public ApiResult gradeSubmission(@PathVariable long id, @PathVariable long studentId,
                                     @RequestBody Map<String, Object> body) {
        Double score = body.get("score") instanceof Number n ? n.doubleValue() : null;
        String comment = body.get("comment") instanceof String text ? text : null;
        return ApiResult.ok(assignmentSubmissionService.grade(guard.currentTeacherId(), id, studentId, score, comment));
    }

    @PostMapping("/assignments")
    public ApiResult createAssignment(@RequestBody Map<String, Object> body) {
        long teacherId = guard.currentTeacherId();
        long classId = body.get("classId") instanceof Number n ? n.longValue() : resolveClassId(null);
        guard.classAccess(classId);
        String title = body.get("title") == null ? "课后练习" : String.valueOf(body.get("title"));
        List<Long> exerciseIds = new ArrayList<>();
        if (body.get("exerciseIds") instanceof List<?> list) {
            for (Object o : list) {
                if (o instanceof Number n) {
                    exerciseIds.add(n.longValue());
                }
            }
        }
        Object dueAt = body.get("dueAt");
        java.time.LocalDateTime due = dueAt == null ? java.time.LocalDateTime.now().plusDays(7)
                : java.time.LocalDateTime.parse(String.valueOf(dueAt).replace(' ', 'T'));
        if (exerciseIds.isEmpty()) {
            throw BizException.badRequest("E-ASSIGN-002", "请至少选择一道题目");
        }
        long courseId = Sql.asLong(sql.scalar("SELECT course_id FROM clazz WHERE id = ?", Long.class, classId), 0);
        for (Long exerciseId : exerciseIds) {
            Map<String, Object> exercise = sql.row("SELECT course_id FROM exercise WHERE id = ? AND status <> 'DELETED'",
                    exerciseId);
            if (exercise == null || Sql.asLong(exercise.get("courseId"), 0) != courseId) {
                throw BizException.badRequest("E-ASSIGN-003", "题目不存在或不属于本班课程：" + exerciseId);
            }
        }
        long id = sql.insert("""
                INSERT INTO assignment(class_id, title, exercise_ids, due_at, created_by, created_at)
                VALUES (?,?,?,?,?,?)
                """, classId, title, exerciseIds.stream().map(String::valueOf).collect(java.util.stream.Collectors.joining(",")),
                due, teacherId, java.time.LocalDateTime.now());
        // 同步生成 submission 占位行，学生端“未交作业”统计才能立刻生效
        for (Map<String, Object> student : sql.rows("""
                SELECT id AS id FROM student WHERE class_id = ?
                """, classId)) {
            long studentId = Sql.asLong(student.get("id"), 0);
            if (sql.count("SELECT COUNT(*) FROM submission WHERE assignment_id = ? AND student_id = ?", id, studentId) == 0) {
                sql.update("""
                        INSERT INTO submission(assignment_id, student_id, status, submitted_at, score)
                        VALUES (?,?, 'PENDING', NULL, NULL)
                        """, id, studentId);
            }
        }
        return ApiResult.ok(Map.of("id", id));
    }

    private long resolveClassId(Long classId) {
        if (classId != null) {
            guard.classAccess(classId);
            return classId;
        }
        List<Long> ids = guard.classIds();
        if (ids.isEmpty()) {
            throw BizException.badRequest(ErrorCodes.DASH_ILLEGAL_PARAM, "当前账号未绑定任何班级");
        }
        return ids.get(0);
    }

    private long resolveStudentClass(long studentId) {
        Map<String, Object> row = sql.row("SELECT class_id FROM student WHERE id = ?", studentId);
        if (row == null) {
            throw BizException.notFound("E-STU-001", "学生不存在");
        }
        long classId = Sql.asLong(row.get("classId"), 0);
        guard.classAccess(classId);
        return classId;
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

    public static void writeCsv(HttpServletResponse response, String filename, String content) throws IOException {
        response.setContentType("text/csv;charset=UTF-8");
        response.setHeader("Content-Disposition", "attachment; filename=" + URLEncoder.encode(filename, StandardCharsets.UTF_8));
        response.getOutputStream().write(content.getBytes(StandardCharsets.UTF_8));
        response.flushBuffer();
    }
}
