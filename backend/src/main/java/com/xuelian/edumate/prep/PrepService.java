package com.xuelian.edumate.prep;

import com.fasterxml.jackson.databind.JsonNode;
import com.xuelian.edumate.common.BizException;
import com.xuelian.edumate.common.CurrentUser;
import com.xuelian.edumate.common.ErrorCodes;
import com.xuelian.edumate.common.Jsons;
import com.xuelian.edumate.common.Sql;
import com.xuelian.edumate.meta.MetaService;
import com.xuelian.edumate.qa.LlmClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 智能备课（FR-T-01）。
 * 生成教案大纲 + 分层习题，与题库做相似度去重；教师审核通过后才能发布并把题目入库、布置作业。
 */
@Service
public class PrepService {

    private final Sql sql;
    private final LlmClient llm;

    public PrepService(Sql sql, LlmClient llm) {
        this.sql = sql;
        this.llm = llm;
    }

    public Map<String, Object> generate(long teacherId, long classId, long kpId, int count,
                                        String distribution, List<String> types, String style) {
        Map<String, Object> kp = sql.row("SELECT * FROM knowledge_point WHERE id = ?", kpId);
        if (kp == null) {
            throw BizException.notFound("E-PREP-004", "知识点不存在");
        }
        int target = Math.min(12, Math.max(3, count));
        String dist = distribution == null || distribution.isBlank() ? "3:4:3" : distribution;
        List<String> typeList = types == null || types.isEmpty() ? List.of("SINGLE", "FILL") : types;
        List<Map<String, Object>> bank = sql.rows("""
                SELECT * FROM exercise WHERE course_id = ? AND status = 'PUBLISHED'
                ORDER BY RAND() LIMIT 40
                """, Sql.asLong(kp.get("courseId"), 0));
        List<String> bankStems = new ArrayList<>();
        sql.rows("SELECT stem FROM exercise WHERE course_id = ? AND status = 'PUBLISHED'",
                Sql.asLong(kp.get("courseId"), 0)).forEach(r -> bankStems.add(String.valueOf(r.get("stem"))));

        boolean degraded = false;
        List<Map<String, Object>> exercises = new ArrayList<>();
        List<String> outline = new ArrayList<>();
        if (llm.available()) {
            try {
                String prompt = buildPrompt(kp, target, dist, typeList, style);
                String raw = llm.chat("""
                        你是教学设计专家。只输出 JSON，不要额外文字。JSON 结构：
                        {"outline":[{"title":"环节名","points":["要点"],"minutes":10}],
                         "exercises":[{"type":"SINGLE|MULTIPLE|FILL|JUDGE","stem":"题干","options":[{"key":"A","text":"选项"}],
                         "answer":"答案","solution":"解析","difficulty":0.5}]}
                        """, prompt);
                String json = extractJson(raw);
                JsonNode root = Jsons.node(json);
                for (JsonNode section : root.path("outline")) {
                    outline.add(Jsons.str(section, "title") + "（" + section.path("minutes").asInt(10) + " 分钟）："
                            + joinNodes(section.path("points")));
                }
                for (JsonNode node : root.path("exercises")) {
                    Map<String, Object> item = new LinkedHashMap<>();
                    item.put("type", Jsons.str(node, "type"));
                    item.put("stem", Jsons.str(node, "stem"));
                    item.put("answer", Jsons.str(node, "answer"));
                    item.put("solution", Jsons.str(node, "solution"));
                    item.put("difficulty", node.path("difficulty").asDouble(0.5));
                    List<Map<String, Object>> options = new ArrayList<>();
                    for (JsonNode option : node.path("options")) {
                        options.add(Map.of("key", Jsons.str(option, "key"), "text", Jsons.str(option, "text")));
                    }
                    item.put("options", options);
                    item.put("kpId", kpId);
                    item.put("reviewed", false);
                    item.put("source", "AI");
                    exercises.add(item);
                }
            } catch (Exception e) {
                degraded = true;
            }
        } else {
            degraded = true;
        }
        if (exercises.isEmpty()) {
            degraded = true;
            exercises = fallback(kp, bank, target, typeList);
        }
        int discarded = 0;
        List<Map<String, Object>> kept = new ArrayList<>();
        for (Map<String, Object> item : exercises) {
            if (similarToBank(String.valueOf(item.get("stem")), bankStems)) {
                discarded++;
                continue;
            }
            kept.add(item);
        }
        if (kept.isEmpty()) {
            kept = exercises;
            discarded = 0;
        }
        if (outline.isEmpty()) {
            outline = List.of(
                    "导入（5 分钟）：回顾「" + kp.get("name") + "」的核心定义，提出一个真实问题。",
                    "探究（15 分钟）：结合例题讲解关键条件与常见误区。",
                    "练习（15 分钟）：分层完成基础/提升/拓展练习，组内互评。",
                    "小结（5 分钟）：学生口述方法要点，教师补充易错点。");
        }
        String title = "《" + kp.get("name") + "》智能备课（" + target + " 题）";
        long draftId = sql.insert("""
                INSERT INTO prep_draft(teacher_id, class_id, kp_id, title, outline_json, exercises_json, params_json,
                                       status, degraded, created_at)
                VALUES (?,?,?,?,?,?,?, 'DRAFT', ?, ?)
                """, teacherId, classId, kpId, title, Jsons.write(outline), Jsons.write(kept),
                Jsons.write(Map.of("count", target, "distribution", dist, "types", typeList,
                        "style", style == null ? "" : style)), degraded ? 1 : 0, LocalDateTime.now());
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("draftId", draftId);
        data.put("title", title);
        data.put("outline", outline);
        data.put("exercises", kept);
        data.put("degraded", degraded);
        data.put("discarded", discarded);
        return data;
    }

    private List<Map<String, Object>> fallback(Map<String, Object> kp, List<Map<String, Object>> bank,
                                               int count, List<String> types) {
        List<Map<String, Object>> result = new ArrayList<>();
        for (Map<String, Object> row : bank) {
            if (result.size() >= count) {
                break;
            }
            if (!types.contains(String.valueOf(row.get("type")))) {
                continue;
            }
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("type", row.get("type"));
            item.put("stem", row.get("stem"));
            item.put("options", parseOptions(row.get("optionsJson")));
            item.put("answer", row.get("answer"));
            item.put("solution", row.get("solution"));
            item.put("difficulty", row.get("difficulty"));
            item.put("kpId", kp.get("id"));
            item.put("reviewed", false);
            item.put("source", "BANK");
            result.add(item);
        }
        return result;
    }

    private List<Map<String, Object>> parseOptions(Object json) {
        List<Map<String, Object>> options = new ArrayList<>();
        for (JsonNode node : Jsons.array(String.valueOf(json))) {
            options.add(Map.of("key", Jsons.str(node, "key"), "text", Jsons.str(node, "text")));
        }
        return options;
    }

    private String buildPrompt(Map<String, Object> kp, int count, String dist, List<String> types, String style) {
        return "请为知识点「" + kp.get("name") + "」（编码 " + kp.get("code") + "）设计一节 40 分钟课程。\n"
                + "知识点说明：" + kp.get("description") + "\n"
                + "生成 " + count + " 道题，难度分布（基础:提升:拓展）=" + dist + "，题型限定为 " + types + "。\n"
                + "教学风格：" + (style == null || style.isBlank() ? "启发式、结合真实案例" : style) + "。\n"
                + "题干必须完整且与已有题库不同。";
    }

    private String extractJson(String raw) {
        int start = raw.indexOf('{');
        int end = raw.lastIndexOf('}');
        if (start < 0 || end <= start) {
            throw new IllegalArgumentException("模型未返回 JSON");
        }
        return raw.substring(start, end + 1);
    }

    private String joinNodes(JsonNode array) {
        List<String> parts = new ArrayList<>();
        array.forEach(n -> parts.add(n.asText()));
        return String.join("；", parts);
    }

    /** 去重：题干二元组 Jaccard > 0.9 视为重复。 */
    private boolean similarToBank(String stem, List<String> bankStems) {
        Set<String> target = grams(stem);
        for (String bank : bankStems) {
            Set<String> other = grams(bank);
            if (target.isEmpty() || other.isEmpty()) {
                continue;
            }
            Set<String> inter = new HashSet<>(target);
            inter.retainAll(other);
            Set<String> union = new HashSet<>(target);
            union.addAll(other);
            if (inter.size() / (double) union.size() > 0.9) {
                return true;
            }
        }
        return false;
    }

    private Set<String> grams(String text) {
        String clean = text == null ? "" : text.replaceAll("\\s+", "");
        Set<String> set = new HashSet<>();
        for (int i = 0; i + 1 < clean.length(); i++) {
            set.add(clean.substring(i, i + 2));
        }
        return set;
    }

    public Map<String, Object> list(long teacherId, int page, int size) {
        return Map.of("items", sql.page("""
                SELECT d.*, k.name AS kp_name, c.name AS class_name FROM prep_draft d
                LEFT JOIN knowledge_point k ON k.id = d.kp_id LEFT JOIN clazz c ON c.id = d.class_id
                WHERE d.teacher_id = ? ORDER BY d.created_at DESC
                """, "SELECT COUNT(*) FROM prep_draft WHERE teacher_id = ?", page, size, teacherId));
    }

    public Map<String, Object> get(long teacherId, long draftId) {
        Map<String, Object> row = sql.row("SELECT * FROM prep_draft WHERE id = ? AND teacher_id = ?", draftId, teacherId);
        if (row == null) {
            throw BizException.notFound("E-PREP-005", "备课草稿不存在");
        }
        return view(row);
    }

    private Map<String, Object> view(Map<String, Object> row) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("draftId", row.get("id"));
        data.put("title", row.get("title"));
        data.put("classId", row.get("classId"));
        data.put("kpId", row.get("kpId"));
        data.put("status", row.get("status"));
        data.put("degraded", Sql.asLong(row.get("degraded"), 0) == 1);
        data.put("outline", Jsons.array(String.valueOf(row.get("outlineJson"))).stream()
                .map(JsonNode::asText).toList());
        data.put("exercises", Jsons.array(String.valueOf(row.get("exercisesJson"))).stream()
                .map(node -> Jsons.MAPPER.convertValue(node, Map.class)).toList());
        data.put("createdAt", row.get("createdAt"));
        return data;
    }

    @Transactional
    public Map<String, Object> update(long teacherId, long draftId, List<String> outline, List<Map<String, Object>> exercises) {
        Map<String, Object> row = sql.row("SELECT * FROM prep_draft WHERE id = ? AND teacher_id = ?", draftId, teacherId);
        if (row == null) {
            throw BizException.notFound("E-PREP-005", "备课草稿不存在");
        }
        sql.update("UPDATE prep_draft SET outline_json = ?, exercises_json = ? WHERE id = ?",
                Jsons.write(outline == null ? List.of() : outline), Jsons.write(exercises == null ? List.of() : exercises), draftId);
        return get(teacherId, draftId);
    }

    @Transactional
    public Map<String, Object> publish(long teacherId, long draftId) {
        Map<String, Object> row = sql.row("SELECT * FROM prep_draft WHERE id = ? AND teacher_id = ?", draftId, teacherId);
        if (row == null) {
            throw BizException.notFound("E-PREP-005", "备课草稿不存在");
        }
        if ("PUBLISHED".equals(row.get("status"))) {
            throw BizException.badRequest("E-PREP-006", "该草稿已发布");
        }
        List<JsonNode> nodes = Jsons.array(String.valueOf(row.get("exercisesJson")));
        if (nodes.isEmpty()) {
            throw BizException.badRequest("E-PREP-002", "草稿中没有题目，无法发布");
        }
        for (JsonNode node : nodes) {
            if (!node.path("reviewed").asBoolean(false)) {
                throw BizException.badRequest(ErrorCodes.PREP_NOT_REVIEWED, "存在未审核题目，请逐题确认后再发布");
            }
        }
        long courseId = Sql.asLong(sql.scalar("SELECT course_id FROM knowledge_point WHERE id = ?", Long.class,
                Sql.asLong(row.get("kpId"), 0)), 0);
        List<Long> exerciseIds = new ArrayList<>();
        for (JsonNode node : nodes) {
            String type = Jsons.str(node, "type");
            String stem = Jsons.str(node, "stem");
            String answer = Jsons.str(node, "answer");
            double difficulty = node.path("difficulty").asDouble(0.5);
            List<Map<String, Object>> options = new ArrayList<>();
            for (JsonNode option : node.path("options")) {
                options.add(Map.of("key", Jsons.str(option, "key"), "text", Jsons.str(option, "text")));
            }
            String title = stream(node, "title", stem.length() > 24 ? stem.substring(0, 24) + "…" : stem);
            long id = sql.insert("""
                    INSERT INTO exercise(course_id, kp_ids, type, title, stem, options_json, answer, solution, difficulty,
                                         source, status, creator_id, created_at)
                    VALUES (?,?,?,?,?,?,?,?,?, 'PREP', 'PUBLISHED', ?, ?)
                    """, courseId, String.valueOf(row.get("kpId")), type, title, stem, Jsons.write(options), answer,
                    Jsons.str(node, "solution"), difficulty, teacherId, LocalDateTime.now());
            exerciseIds.add(id);
        }
        Long assignmentId = null;
        if (row.get("classId") != null) {
            assignmentId = sql.insert("""
                    INSERT INTO assignment(class_id, title, exercise_ids, due_at, created_by, created_at)
                    VALUES (?,?,?,?,?,?)
                    """, Sql.asLong(row.get("classId"), 0), row.get("title"), String.join(",", exerciseIds.stream().map(String::valueOf).toList()),
                    LocalDateTime.now().plusDays(7), teacherId, LocalDateTime.now());
        }
        sql.update("UPDATE prep_draft SET status = 'PUBLISHED', published_at = ? WHERE id = ?", LocalDateTime.now(), draftId);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("draftId", draftId);
        data.put("publishedCount", exerciseIds.size());
        data.put("exerciseIds", exerciseIds);
        data.put("assignmentId", assignmentId);
        return data;
    }

    private String stream(JsonNode node, String field, String fallback) {
        String v = Jsons.str(node, field);
        return v.isBlank() ? fallback : v;
    }

    public void delete(long teacherId, long draftId) {
        sql.update("DELETE FROM prep_draft WHERE id = ? AND teacher_id = ?", draftId, teacherId);
    }

    public long classOfTeacher(long teacherId) {
        Map<String, Object> row = sql.row("SELECT id FROM clazz WHERE teacher_id = ? ORDER BY id LIMIT 1", teacherId);
        return row == null ? 0 : Sql.asLong(row.get("id"), 0);
    }

    public void assertClassAccess(long teacherId, long classId) {
        if (classId == 0) {
            return;
        }
        if (ClassIds.contains(sql, teacherId, classId)) {
            return;
        }
        CurrentUser.User user = CurrentUser.get();
        if (user != null && "ADMIN".equals(user.role())) {
            return;
        }
        throw BizException.forbidden("无权访问该班级");
    }

    private static final class ClassIds {
        static boolean contains(Sql sql, long teacherId, long classId) {
            return sql.count("""
                    SELECT COUNT(*) FROM clazz WHERE id = ? AND (teacher_id = ? OR id IN
                    (SELECT class_id FROM class_teacher WHERE teacher_id = ?))
                    """, classId, teacherId, teacherId) > 0;
        }
    }
}