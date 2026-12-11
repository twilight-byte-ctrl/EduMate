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
    private final Sql sql;
    private final com.xuelian.edumate.common.Guard guard;

    public TeacherController(DashboardService dashboardService, WarningService warningService, PrepService prepService,
                             QaService qaService, ExerciseService exerciseService, MetaService metaService, Sql sql,
                             com.xuelian.edumate.common.Guard guard) {
        this.dashboardService = dashboardService;
        this.warningService = warningService;
        this.prepService = prepService;
        this.qaService = qaService;
        this.exerciseService = exerciseService;
        this.metaService = metaService;
        this.sql = sql;
        this.guard = guard;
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
        data.put("trend", raw.get("trend"));
        data.put("dataQuality", raw.get("dataQuality"));
        return ApiResult.ok(data);
    }

    @GetMapping("/dashboard/knowledge-points")
    public ApiResult knowledgePoints(@RequestParam(required = false) Long classId) {
        long id = resolveClassId(classId);
        return ApiResult.ok(dashboardService.knowledgePoints(id));
    }

    @GetMapping("/dashboard/students")
    public ApiResult students(@RequestParam(required = false) Long classId,
                                                         @RequestParam(required = false) Long kpId) {
        long id = resolveClassId(classId);
        return ApiResult.ok(dashboardService.students(id, kpId));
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
    public ApiResult generateWarnings(@RequestBody(required = false) Map<String, Object> body) {
        List<Long> classIds = guard.classIds();
        Long classId = body != null && body.get("classId") instanceof Number n ? n.longValue() : null;
        if (classId != null) {
            guard.classAccess(classId);
            classIds = List.of(classId);
        }
        return ApiResult.ok(warningService.generate(classIds));
    }

    @GetMapping("/warnings/stats")
    public ApiResult warningStats() {
        return ApiResult.ok(warningService.stats(guard.classIds()));
    }

    @PatchMapping("/warnings/{id}")
    public ApiResult updateWarning(@PathVariable long id, @RequestBody Map<String, Object> body) {
        String status = body.get("status") == null ? null : String.valueOf(body.get("status"));
        String note = body.get("note") == null ? null : String.valueOf(body.get("note"));
        return ApiResult.ok(warningService.updateStatus(guard.classIds(), id, status, note));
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
        double threshold = body.get("masteryThreshold") instanceof Number n ? n.doubleValue() : 0.4;
        int missing = body.get("missingHomeworkCount") instanceof Number n ? n.intValue() : 2;
        return ApiResult.ok(warningService.saveRule(classId, threshold, missing));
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
        String distribution = body.get("distribution") == null ? null : String.valueOf(body.get("distribution"));
        String style = body.get("style") == null ? null : String.valueOf(body.get("style"));
        List<String> types = new ArrayList<>();
        if (body.get("types") instanceof List<?> list) {
            for (Object t : list) {
                types.add(String.valueOf(t));
            }
        }
        long teacherId = guard.currentTeacherId();
        if (classId == 0) {
            classId = prepService.classOfTeacher(teacherId);
        } else {
            prepService.assertClassAccess(teacherId, classId);
        }
        return ApiResult.ok(prepService.generate(teacherId, classId, kpId, count, distribution, types, style));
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
    public ApiResult publish(@PathVariable long id) {
        return ApiResult.ok(prepService.publish(guard.currentTeacherId(), id));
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
                       (SELECT COUNT(*) FROM submission s WHERE s.assignment_id = a.id AND s.status = 'SUBMITTED') AS submitted_count,
                       (SELECT COUNT(*) FROM student s2 WHERE s2.class_id = a.class_id) AS student_count
                FROM assignment a JOIN clazz c ON c.id = a.class_id
                """ + where + " ORDER BY a.id DESC LIMIT ? OFFSET ?", size, (page - 1) * size);
        long total = sql.count("SELECT COUNT(*) FROM assignment a" + where);
        return ApiResult.ok(PageResult.of(items, total, page, size));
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
        long id = sql.insert("""
                INSERT INTO assignment(class_id, title, exercise_ids, due_at, created_by, created_at)
                VALUES (?,?,?,?,?,?)
                """, classId, title, exerciseIds.stream().map(String::valueOf).collect(java.util.stream.Collectors.joining(",")),
                due, teacherId, java.time.LocalDateTime.now());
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
