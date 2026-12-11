package com.xuelian.edumate.admin;

import com.xuelian.edumate.common.AuditService;
import com.xuelian.edumate.common.BizException;
import com.xuelian.edumate.common.CurrentUser;
import com.xuelian.edumate.common.ErrorCodes;
import com.xuelian.edumate.common.Jsons;
import com.xuelian.edumate.common.PageResult;
import com.xuelian.edumate.common.Sql;
import com.xuelian.edumate.demo.DemoDataService;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 系统管理（FR-A-01/04/06）：账号、配置、模型版本、审计日志、演示数据。
 */
@Service
public class AdminService {

    private final Sql sql;
    private final DemoDataService demo;
    private final AuditService audit;

    public AdminService(Sql sql, DemoDataService demo, AuditService audit) {
        this.sql = sql;
        this.demo = demo;
        this.audit = audit;
    }

    public PageResult<Map<String, Object>> users(String role, String keyword, int page, int size) {
        String where = " WHERE 1=1";
        java.util.List<Object> args = new java.util.ArrayList<>();
        if (role != null && !role.isBlank()) {
            where += " AND u.role = ?";
            args.add(role);
        }
        if (keyword != null && !keyword.isBlank()) {
            where += " AND (u.username LIKE ? OR u.name LIKE ?)";
            String like = "%" + keyword.trim() + "%";
            args.add(like);
            args.add(like);
        }
        String select = """
                SELECT u.id, u.username, u.name, u.role, u.status, u.phone, u.email, u.last_login_at,
                       u.created_at, s.student_no, c.name AS class_name,
                       t.teacher_no
                FROM app_user u
                LEFT JOIN student s ON s.user_id = u.id
                LEFT JOIN clazz c ON c.id = s.class_id
                LEFT JOIN teacher t ON t.user_id = u.id
                """ + where + " ORDER BY u.id LIMIT ? OFFSET ?";
        java.util.List<Object> pageArgs = new java.util.ArrayList<>(args);
        pageArgs.add(size);
        pageArgs.add((page - 1) * size);
        List<Map<String, Object>> items = sql.rows(select, pageArgs.toArray());
        long total = sql.count("SELECT COUNT(*) FROM app_user u" + where, args.toArray());
        return PageResult.of(items, total, page, size);
    }

    public Map<String, Object> toggleUser(long userId, boolean enabled) {
        Map<String, Object> user = sql.row("SELECT id, username, role, status FROM app_user WHERE id = ?", userId);
        if (user == null) {
            throw BizException.notFound("E-USR-001", "账号不存在");
        }
        CurrentUser.User current = CurrentUser.get();
        if (current != null && current.id() == userId) {
            throw BizException.badRequest("E-USR-002", "不能停用当前登录账号");
        }
        if ("ADMIN".equals(String.valueOf(user.get("role"))) && !enabled) {
            long activeAdmins = sql.count("SELECT COUNT(*) FROM app_user WHERE role = 'ADMIN' AND status = 'ACTIVE'");
            if (activeAdmins <= 1) {
                throw BizException.badRequest("E-USR-003", "至少保留一个启用的管理员账号");
            }
        }
        String status = enabled ? "ACTIVE" : "DISABLED";
        sql.update("UPDATE app_user SET status = ? WHERE id = ?", status, userId);
        audit.log(enabled ? "ENABLE_USER" : "DISABLE_USER", "app_user:" + userId, user.get("username") + " -> " + status);
        return Map.of("userId", userId, "status", status);
    }

    public Map<String, Object> configs() {
        Map<String, Object> values = new LinkedHashMap<>();
        for (Map<String, Object> row : sql.rows("SELECT * FROM system_config ORDER BY config_key")) {
            values.put(String.valueOf(row.get("configKey")), row.get("configValue"));
        }
        return Map.of("configs", values);
    }

    public Map<String, Object> updateConfigs(Map<String, Object> body) {
        Object configsValue = body.get("configs");
        if (!(configsValue instanceof Map<?, ?> configs) || configs.isEmpty()) {
            throw BizException.badRequest("E-ADM-001", "configs 不能为空");
        }
        for (Map.Entry<?, ?> entry : configs.entrySet()) {
            String key = String.valueOf(entry.getKey());
            String value = entry.getValue() == null ? "" : String.valueOf(entry.getValue());
            if (!key.matches("[a-zA-Z0-9._-]{2,64}")) {
                throw BizException.badRequest("E-ADM-001", "配置键不合法: " + key);
            }
            if (value.length() > 500) {
                throw BizException.badRequest("E-ADM-001", "配置值过长: " + key);
            }
            if ("recommend.weights".equals(key) || "recommend.dailyCount".equals(key)) {
                if ("recommend.weights".equals(key)) {
                    Jsons.node(value);
                    double sum = 0;
                    var node = Jsons.node(value);
                    for (String field : List.of("weak", "similar", "fresh", "difficulty")) {
                        sum += node.path(field).asDouble(0);
                    }
                    if (Math.abs(sum - 1.0) > 0.01) {
                        throw BizException.badRequest("E-ADM-001", "推荐权重之和必须为 1.0，当前为 " + Math.round(sum * 100) / 100.0);
                    }
                } else if (Integer.parseInt(value) < 1 || Integer.parseInt(value) > 20) {
                    throw BizException.badRequest("E-ADM-001", "每日推荐数量需在 1-20 之间");
                }
            }
            Map<String, Object> existing = sql.row("SELECT config_key FROM system_config WHERE config_key = ?", key);
            if (existing == null) {
                sql.update("INSERT INTO system_config(config_key, config_value, updated_at) VALUES (?,?,?)",
                        key, value, LocalDateTime.now());
            } else {
                sql.update("UPDATE system_config SET config_value = ?, updated_at = ? WHERE config_key = ?",
                        value, LocalDateTime.now(), key);
            }
        }
        audit.log("UPDATE_CONFIG", "system_config", configs.size() + " 项配置被更新");
        return configs();
    }

    public Map<String, Object> models() {
        List<Map<String, Object>> items = sql.rows("SELECT * FROM model_version ORDER BY created_at DESC");
        for (Map<String, Object> item : items) {
            item.put("eval", Jsons.node(String.valueOf(item.get("evalJson"))));
            item.remove("evalJson");
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("items", items);
        data.put("active", items.stream().filter(m -> "ACTIVE".equals(String.valueOf(m.get("status"))))
                .map(m -> m.get("version")).findFirst().orElse(null));
        return data;
    }

    public Map<String, Object> addModel(Map<String, Object> body) {
        String version = String.valueOf(body.getOrDefault("version", "")).trim();
        if (!version.matches("v\\d+(\\.\\d+){1,3}")) {
            throw BizException.badRequest("E-ADM-004", "版本号格式应为 v1.0.0");
        }
        if (sql.row("SELECT version FROM model_version WHERE version = ?", version) != null) {
            throw BizException.badRequest("E-ADM-004", "版本号已存在: " + version);
        }
        String name = String.valueOf(body.getOrDefault("name", "")).trim();
        if (name.isBlank()) {
            throw BizException.badRequest("E-ADM-004", "模型名称不能为空");
        }
        double rouge = body.get("rougeL") == null ? 0 : Double.parseDouble(String.valueOf(body.get("rougeL")));
        double human = body.get("humanScore") == null ? 0 : Double.parseDouble(String.valueOf(body.get("humanScore")));
        if (rouge < 0 || rouge > 1) {
            throw BizException.badRequest("E-ADM-004", "ROUGE-L 需在 0-1 之间");
        }
        if (human < 0 || human > 5) {
            throw BizException.badRequest("E-ADM-004", "人工评分需在 0-5 之间");
        }
        sql.insert("""
                INSERT INTO model_version(version, name, base_model, rouge_l, human_score, status, eval_json,
                                          trained_at, created_at)
                VALUES (?,?,?,?,?, 'EXPERIMENT', ?, ?, ?)
                """, version, name, String.valueOf(body.getOrDefault("baseModel", "deepseek-chat")), rouge, human,
                Jsons.write(body.getOrDefault("eval", Map.of())), LocalDateTime.now(), LocalDateTime.now());
        audit.log("ADD_MODEL_VERSION", "model_version:" + version, name);
        return models();
    }

    public Map<String, Object> activateModel(String version) {
        Map<String, Object> model = sql.row("SELECT version, status FROM model_version WHERE version = ?", version);
        if (model == null) {
            throw BizException.notFound("E-ADM-004", "模型版本不存在: " + version);
        }
        sql.update("""
                UPDATE model_version SET status = CASE WHEN version = ? THEN 'ACTIVE'
                WHEN status = 'ACTIVE' THEN 'ARCHIVED' ELSE status END
                """, version);
        audit.log("ACTIVATE_MODEL_VERSION", "model_version:" + version, "切换为在线版本");
        return models();
    }

    public PageResult<Map<String, Object>> auditLogs(String action, String keyword, int page, int size) {
        String where = " WHERE 1=1";
        java.util.List<Object> args = new java.util.ArrayList<>();
        if (action != null && !action.isBlank()) {
            where += " AND action = ?";
            args.add(action);
        }
        if (keyword != null && !keyword.isBlank()) {
            where += " AND (username LIKE ? OR target LIKE ? OR detail LIKE ?)";
            String like = "%" + keyword.trim() + "%";
            args.add(like);
            args.add(like);
            args.add(like);
        }
        java.util.List<Object> pageArgs = new java.util.ArrayList<>(args);
        pageArgs.add(size);
        pageArgs.add((page - 1) * size);
        List<Map<String, Object>> items = sql.rows("SELECT * FROM audit_log" + where
                + " ORDER BY id DESC LIMIT ? OFFSET ?", pageArgs.toArray());
        long total = sql.count("SELECT COUNT(*) FROM audit_log" + where, args.toArray());
        return PageResult.of(items, total, page, size);
    }

    public Map<String, Object> demoStats() {
        Map<String, Object> data = new LinkedHashMap<>(demo.stats());
        data.put("contentExists", demo.contentExists());
        return data;
    }

    public Map<String, Object> demoGenerate(long seed) {
        return demo.seedBehavior(seed);
    }

    public Map<String, Object> demoReset(long seed) {
        return demo.reset(seed);
    }

    public Map<String, Object> demoSeedIfEmpty() {
        return demo.seedIfEmpty();
    }
}