package com.xuelian.edumate.auth;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 认证与角色权限集成测试（需求 A-01）：无 token 401、密码错误 401、越权 403、正常访问 200。
 * 使用内存 H2，关闭演示数据播种，最小化数据由测试自行插入。
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:authtest;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
        "spring.sql.init.mode=always",
        "app.demo.seed-on-start=false",
        "app.jwt.secret=unit-test-secret-key-please-change-0123456789",
        "app.data.dir=target/test-data",
        "logging.file.name=target/test-data/test.log"
})
@AutoConfigureMockMvc
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class AuthPermissionTest {

    private static final String PASSWORD = "Test@1234";

    @Autowired
    private MockMvc mvc;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private PasswordEncoder encoder;
    @Autowired
    private ObjectMapper mapper;

    @BeforeAll
    void seedAccounts() {
        LocalDateTime now = LocalDateTime.now();
        jdbc.update("INSERT INTO course(id, code, name, term, created_at) VALUES (1,'TST101','测试课程','2026-2027-1',?)", now);
        jdbc.update("INSERT INTO clazz(id, code, name, course_id, grade, created_at) VALUES (1,'TST-01','测试班',1,'2024',?)", now);
        insertUser(1, "admin_test", "ADMIN", "测试管理员", now);
        insertUser(2, "teacher_test", "TEACHER", "测试教师", now);
        insertUser(3, "student_test", "STUDENT", "测试学生", now);
        jdbc.update("INSERT INTO teacher(id, user_id, teacher_no, title, department) VALUES (1,2,'TT001','讲师','测试学院')");
        jdbc.update("INSERT INTO student(id, user_id, student_no, name, class_id, status, created_at) VALUES (1,3,'T2024001','测试学生',1,'ACTIVE',?)", now);
    }

    private void insertUser(long id, String username, String role, String name, LocalDateTime now) {
        jdbc.update("INSERT INTO app_user(id, username, password_hash, name, role, status, created_at) VALUES (?,?,?,?,?,'ACTIVE',?)",
                id, username, encoder.encode(PASSWORD), name, role, now);
    }

    private String login(String username, String role) throws Exception {
        String body = mapper.writeValueAsString(new java.util.LinkedHashMap<String, Object>() {{
            put("username", username);
            put("password", PASSWORD);
            put("role", role);
        }});
        String json = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        JsonNode node = mapper.readTree(json).path("data").path("token");
        assertNotNull(node.asText(null), "登录应返回 token");
        return node.asText();
    }

    @Test
    @DisplayName("未携带 token 访问受保护接口返回 401")
    void anonymousIsUnauthorized() throws Exception {
        mvc.perform(get("/api/profile"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("E-AUTH-401"));
    }

    @Test
    @DisplayName("密码错误返回 401 E-AUTH-001")
    void wrongPassword() throws Exception {
        String body = "{\"username\":\"student_test\",\"password\":\"bad-password\",\"role\":\"STUDENT\"}";
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("E-AUTH-001"));
    }

    @Test
    @DisplayName("登录成功后可直接读取个人信息")
    void loginThenProfile() throws Exception {
        String token = login("student_test", "STUDENT");
        String json = mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        JsonNode data = mapper.readTree(json).path("data");
        assertEquals("STUDENT", data.path("user").path("role").asText());
        assertEquals("T2024001", data.path("studentNo").asText());
    }

    @Test
    @DisplayName("管理员可访问管理端总览")
    void adminCanOpenAdminApi() throws Exception {
        String token = login("admin_test", "ADMIN");
        mvc.perform(get("/api/admin/overview").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("学生越权访问管理端返回 403")
    void studentCannotOpenAdminApi() throws Exception {
        String token = login("student_test", "STUDENT");
        mvc.perform(get("/api/admin/overview").header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("E-AUTH-403"));
    }
}