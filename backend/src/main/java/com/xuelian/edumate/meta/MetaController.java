package com.xuelian.edumate.meta;

import com.xuelian.edumate.common.ApiResult;
import com.xuelian.edumate.common.CurrentUser;
import com.xuelian.edumate.common.Sql;
import com.xuelian.edumate.config.AppProps;
import com.xuelian.edumate.qa.LlmClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class MetaController {

    private final MetaService metaService;
    private final Sql sql;
    private final LlmClient llm;
    private final AppProps props;

    public MetaController(MetaService metaService, Sql sql, LlmClient llm, AppProps props) {
        this.metaService = metaService;
        this.sql = sql;
        this.llm = llm;
        this.props = props;
    }

    @GetMapping("/health")
    public ApiResult health() {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("status", "UP");
        data.put("time", LocalDateTime.now());
        data.put("db", sql.count("SELECT COUNT(*) FROM app_user") > 0 ? "READY" : "EMPTY");
        data.put("llm", llmSummary());
        return ApiResult.ok(data);
    }

    /** 模型配置概览：绝不返回完整 Key，只给前 3 位 + 后 4 位。 */
    @GetMapping("/meta/llm-status")
    public ApiResult llmStatus() {
        return ApiResult.ok(llmSummary());
    }

    /** 模型连通性自测：真正发一次极短的对话请求，用于配置后立即验证。 */
    @GetMapping("/meta/llm-ping")
    public ApiResult llmPing() {
        CurrentUser.User user = CurrentUser.get();
        if (user == null || (!"ADMIN".equals(user.role()) && !"TEACHER".equals(user.role()))) {
            return ApiResult.fail("E-AUTH-403", "仅教师或管理员可测试模型连通性", 403);
        }
        Map<String, Object> data = llmSummary();
        long start = System.currentTimeMillis();
        try {
            String reply = llm.chat("你是教育系统的连通性检查助手，回答极简。", "只回复两个字符：OK");
            data.put("ok", true);
            data.put("reply", reply);
        } catch (RuntimeException e) {
            data.put("ok", false);
            data.put("error", e.getMessage());
        }
        data.put("latencyMs", System.currentTimeMillis() - start);
        return ApiResult.ok(data);
    }

    private Map<String, Object> llmSummary() {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("enabled", props.getLlm().isEnabled());
        data.put("configured", llm.available());
        data.put("model", llm.model());
        data.put("baseUrl", props.getLlm().getBaseUrl());
        data.put("key", maskKey(props.getLlm().getApiKey()));
        return data;
    }

    private String maskKey(String key) {
        if (key == null || key.isBlank()) {
            return "";
        }
        String trimmed = key.trim();
        if (trimmed.length() <= 8) {
            return "****";
        }
        return trimmed.substring(0, 3) + "****" + trimmed.substring(trimmed.length() - 4);
    }

    @GetMapping("/meta/courses")
    public ApiResult courses() {
        return ApiResult.ok(metaService.courses());
    }

    @GetMapping("/meta/classes")
    public ApiResult classes() {
        return ApiResult.ok(metaService.classes());
    }

    @GetMapping("/meta/knowledge-points")
    public ApiResult knowledgePoints(@RequestParam(required = false) Long courseId) {
        return ApiResult.ok(metaService.knowledgePoints(courseId, ownStudentId()));
    }

    @GetMapping("/meta/enums")
    public ApiResult enums() {
        return ApiResult.ok(metaService.enums());
    }

    private Long ownStudentId() {
        CurrentUser.User user = CurrentUser.get();
        if (user == null || !"STUDENT".equals(user.role())) {
            return null;
        }
        Map<String, Object> st = sql.row("SELECT id FROM student WHERE user_id = ?", user.id());
        return st == null ? null : Sql.asLong(st.get("id"), 0);
    }
}