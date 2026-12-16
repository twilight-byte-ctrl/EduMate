package com.xuelian.edumate.auth;

import com.xuelian.edumate.common.AuditService;
import com.xuelian.edumate.common.BizException;
import com.xuelian.edumate.common.CurrentUser;
import com.xuelian.edumate.common.ErrorCodes;
import com.xuelian.edumate.common.JwtService;
import com.xuelian.edumate.common.Sql;
import com.xuelian.edumate.meta.EnrollmentService;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class AuthService {

    private final Sql sql;
    private final BCryptPasswordEncoder encoder;
    private final JwtService jwtService;
    private final AuditService auditService;
    private final EnrollmentService enrollment;

    public AuthService(Sql sql, BCryptPasswordEncoder encoder, JwtService jwtService,
                       AuditService auditService, EnrollmentService enrollment) {
        this.sql = sql;
        this.encoder = encoder;
        this.jwtService = jwtService;
        this.auditService = auditService;
        this.enrollment = enrollment;
    }

    public Map<String, Object> login(AuthDtos.LoginRequest request) {
        Map<String, Object> user = sql.row("SELECT * FROM app_user WHERE username = ?", request.username().trim());
        if (user == null || !encoder.matches(request.password(), String.valueOf(user.get("passwordHash")))) {
            throw new BizException(ErrorCodes.AUTH_BAD_CREDENTIALS, "用户名或密码错误", HttpStatus.UNAUTHORIZED);
        }
        if (!"ACTIVE".equals(user.get("status"))) {
            throw new BizException(ErrorCodes.AUTH_DISABLED, "账号已停用，请联系管理员", HttpStatus.FORBIDDEN);
        }
        String role = String.valueOf(user.get("role"));
        if (request.role() != null && !request.role().isBlank() && !request.role().equals(role)) {
            throw new BizException(ErrorCodes.AUTH_BAD_CREDENTIALS, "账号角色不匹配", HttpStatus.UNAUTHORIZED);
        }
        long userId = Sql.asLong(user.get("id"), 0);
        sql.update("UPDATE app_user SET last_login_at = ? WHERE id = ?", LocalDateTime.now(), userId);
        auditService.log("LOGIN", "app_user:" + userId, "登录成功");
        return profile(userId, user);
    }

    public Map<String, Object> me() {
        CurrentUser.User current = CurrentUser.require();
        Map<String, Object> user = sql.row("SELECT * FROM app_user WHERE id = ?", current.id());
        if (user == null) {
            throw BizException.unauthorized("账号不存在");
        }
        Map<String, Object> data = profile(current.id(), user);
        Object nested = data.get("user");
        if (nested instanceof Map<?, ?> u) {
            for (Map.Entry<?, ?> e : u.entrySet()) {
                data.put(String.valueOf(e.getKey()), e.getValue());
            }
        }
        return data;
    }

    @Transactional
    public boolean changePassword(AuthDtos.PasswordRequest request) {
        CurrentUser.User current = CurrentUser.require();
        Map<String, Object> user = sql.row("SELECT * FROM app_user WHERE id = ?", current.id());
        if (user == null || !encoder.matches(request.oldPassword(), String.valueOf(user.get("passwordHash")))) {
            throw new BizException(ErrorCodes.AUTH_BAD_CREDENTIALS, "原密码不正确", HttpStatus.BAD_REQUEST);
        }
        sql.update("UPDATE app_user SET password_hash = ? WHERE id = ?", encoder.encode(request.newPassword()), current.id());
        auditService.log("CHANGE_PASSWORD", "app_user:" + current.id(), "修改密码");
        return true;
    }

    @Transactional
    public Map<String, Object> register(AuthDtos.RegisterRequest request) {
        String username = request.username().trim();
        if (sql.count("SELECT COUNT(*) FROM app_user WHERE username = ?", username) > 0) {
            throw new BizException(ErrorCodes.AUTH_DUPLICATE, "用户名已存在", HttpStatus.CONFLICT);
        }
        if (sql.count("SELECT COUNT(*) FROM student WHERE student_no = ?", request.studentNo().trim()) > 0) {
            throw new BizException(ErrorCodes.ADM_DUPLICATE, "学号已存在", HttpStatus.CONFLICT);
        }
        Long classId = request.classId();
        Map<String, Object> clazz = classId == null ? null : sql.row("SELECT * FROM clazz WHERE id = ?", classId);
        if (clazz == null) {
            throw BizException.badRequest("E-ADM-002", "班级不存在，请先由管理员创建班级");
        }
        long userId = sql.insert("""
                        INSERT INTO app_user(username, password_hash, name, role, status, created_at)
                        VALUES (?,?,?,?,?,?)
                        """,
                username, encoder.encode(request.password()), request.name().trim(), "STUDENT", "ACTIVE", LocalDateTime.now());
        sql.insert("""
                        INSERT INTO student(user_id, student_no, name, class_id, status, created_at)
                        VALUES (?,?,?,?,?,?)
                        """,
                userId, request.studentNo().trim(), request.name().trim(), classId, "ACTIVE", LocalDateTime.now());
        auditService.log("REGISTER", "app_user:" + userId, "学生自助注册");
        Map<String, Object> user = sql.row("SELECT * FROM app_user WHERE id = ?", userId);
        return profile(userId, user);
    }

    /** 登录/查询统一返回结构（见 API.md 第 2 节）。 */
    private Map<String, Object> profile(long userId, Map<String, Object> user) {
        String role = String.valueOf(user.get("role"));
        String name = String.valueOf(user.get("name"));
        Map<String, Object> u = new LinkedHashMap<>();
        u.put("userId", userId);
        u.put("username", user.get("username"));
        u.put("name", name);
        u.put("role", role);
        u.put("phone", user.get("phone"));
        u.put("email", user.get("email"));
        u.put("status", user.get("status"));
        u.put("lastLoginAt", user.get("lastLoginAt"));
        u.put("avatarText", name.isEmpty() ? "?" : name.substring(0, 1));

        switch (role) {
            case "STUDENT" -> {
                Map<String, Object> st = sql.row("""
                        SELECT s.*, c.id AS class_id, c.name AS class_name, co.id AS course_id, co.name AS course_name
                        FROM student s
                        LEFT JOIN clazz c ON c.id = s.class_id
                        LEFT JOIN course co ON co.id = c.course_id
                        WHERE s.user_id = ?
                        """, userId);
                if (st != null) {
                    long studentId = Sql.asLong(st.get("id"), 0);
                    u.put("studentId", studentId);
                    u.put("studentNo", st.get("studentNo"));
                    u.put("classId", st.get("classId"));
                    u.put("className", st.get("className"));
                    u.put("courseId", st.get("courseId"));
                    u.put("courseName", st.get("courseName"));
                    u.put("courses", enrollment.courseOptions(studentId));
                }
            }
            case "TEACHER" -> {
                Map<String, Object> t = sql.row("SELECT * FROM teacher WHERE user_id = ?", userId);
                if (t != null) {
                    u.put("teacherId", t.get("id"));
                    u.put("teacherNo", t.get("teacherNo"));
                    u.put("title", t.get("title"));
                    u.put("department", t.get("department"));
                    List<Map<String, Object>> classes = sql.rows("""
                            SELECT c.id, c.code, c.name, c.grade, co.name AS course_name, c.course_id
                            FROM class_teacher ct
                            JOIN clazz c ON c.id = ct.class_id
                            JOIN course co ON co.id = c.course_id
                            WHERE ct.teacher_id = ?
                            ORDER BY c.id
                            """, t.get("id"));
                    u.put("classes", classes);
                    List<Long> classIds = new ArrayList<>();
                    classes.forEach(c -> classIds.add(Sql.asLong(c.get("id"), 0)));
                    u.put("classIds", classIds);
                }
            }
            case "ADMIN" -> u.put("adminId", userId);
            default -> {
            }
        }

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("token", jwtService.issue(userId, String.valueOf(user.get("username")), name, role));
        data.put("expiresIn", jwtService.ttlSeconds());
        data.put("user", u);
        return data;
    }
}