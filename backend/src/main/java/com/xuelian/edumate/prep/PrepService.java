package com.xuelian.edumate.prep;

import com.fasterxml.jackson.databind.JsonNode;
import com.xuelian.edumate.common.BizException;
import com.xuelian.edumate.common.CurrentUser;
import com.xuelian.edumate.common.ErrorCodes;
import com.xuelian.edumate.common.Jsons;
import com.xuelian.edumate.common.PageResult;
import com.xuelian.edumate.common.Sql;
import com.xuelian.edumate.meta.MetaService;
import com.xuelian.edumate.qa.LlmClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/**
 * 智能备课（FR-T-03）：按题型、题量与基础/提升/拓展比例生成教案大纲 + 分层习题。
 * <p>生成流程不是把参数原样丢给模型：先按比例算出每一层的题数（最大余数法，确保总题数精确），
 * 再把「每层几题、难度区间、可用题型、教学风格」写进提示词；模型返回后逐题校验题型、选项、
 * 答案与难度，不足的按层从题库补足，最后与题库做 Jaccard 去重。
 */
@Service
public class PrepService {

    private static final Logger log = LoggerFactory.getLogger(PrepService.class);
    /** 层的顺序即难度从低到高，前端滑杆也按这个顺序展示。 */
    private static final List<String> LEVELS = List.of("BASIC", "MEDIUM", "HARD");
    private static final List<String> LEVEL_LABELS = List.of("基础", "提升", "拓展");
    private static final Map<String, double[]> LEVEL_RANGE = Map.of(
            "BASIC", new double[]{0.15, 0.4},
            "MEDIUM", new double[]{0.45, 0.65},
            "HARD", new double[]{0.7, 0.92});

    private final Sql sql;
    private final LlmClient llm;

    public PrepService(Sql sql, LlmClient llm) {
        this.sql = sql;
        this.llm = llm;
    }

    public Map<String, Object> generate(long teacherId, long classId, long kpId, int count,
                                        Map<String, Object> distribution, List<String> types, String style) {
        return generate(teacherId, classId, kpId, count, distribution, types, null, style, true);
    }

    /**
     * 生成题目并落草稿。
     * <p>题型数量按 {@code typeCounts} 精确分配（如单选 3 道、填空 2 道），不再让模型随机挑题型；
     * 每种题型各发一次模型请求并行执行，整体耗时约等于「最慢的那一次」，而不是所有题目串行生成。
     * 作业页只要题目，{@code withOutline=false} 时不请求教案大纲，输出更短、更快。
     */
    public Map<String, Object> generate(long teacherId, long classId, long kpId, int count,
                                        Map<String, Object> distribution, List<String> types,
                                        Map<String, Integer> typeCounts, String style, boolean withOutline) {
        Map<String, Object> kp = sql.row("SELECT * FROM knowledge_point WHERE id = ?", kpId);
        if (kp == null) {
            throw BizException.notFound("E-PREP-004", "知识点不存在");
        }
        long courseId = Sql.asLong(kp.get("courseId"), 0);
        if (classId != 0) {
            Map<String, Object> clazz = sql.row("SELECT course_id FROM clazz WHERE id = ?", classId);
            if (clazz != null && Sql.asLong(clazz.get("courseId"), 0) != courseId) {
                throw BizException.badRequest("E-PREP-007", "该知识点不属于所选班级的课程，请切换班级后重试");
            }
        }
        Map<String, Integer> counts = normalizeTypeCounts(typeCounts, types, count);
        int target = counts.values().stream().mapToInt(Integer::intValue).sum();
        List<String> typeList = new ArrayList<>(counts.keySet());
        String styleText = style == null || style.isBlank() ? "课堂练习，结合真实案例" : style.trim();
        Map<String, Integer> plan = allocate(target, distribution);

        List<Map<String, Object>> bank = sql.rows("""
                SELECT * FROM exercise WHERE course_id = ? AND status = 'PUBLISHED' ORDER BY RAND() LIMIT 60
                """, courseId);
        List<String> bankStems = new ArrayList<>();
        sql.rows("SELECT stem FROM exercise WHERE course_id = ? AND status = 'PUBLISHED'", courseId)
                .forEach(r -> bankStems.add(String.valueOf(r.get("stem"))));

        boolean degraded = false;
        List<Map<String, Object>> exercises = new ArrayList<>();
        List<String> outline = new ArrayList<>();
        long startedAt = System.currentTimeMillis();
        if (llm.available()) {
            List<Map.Entry<String, Integer>> entries = new ArrayList<>(counts.entrySet());
            ExecutorService pool = Executors.newFixedThreadPool(Math.max(1, Math.min(3, entries.size())));
            List<Future<List<Map<String, Object>>>> futures = new ArrayList<>();
            Future<List<String>> outlineFuture = null;
            try {
                for (Map.Entry<String, Integer> entry : entries) {
                    String type = entry.getKey();
                    Map<String, Integer> split = allocate(entry.getValue(), plan);
                    String prompt = buildTypePrompt(kp, type, split, styleText);
                    int tokens = Math.min(2400, 300 + entry.getValue() * 260);
                    futures.add(pool.submit(() -> {
                        String raw = llm.chat(SYSTEM_PROMPT, prompt, tokens);
                        List<Map<String, Object>> items = new ArrayList<>();
                        for (JsonNode node : Jsons.node(extractJson(raw)).path("exercises")) {
                            Map<String, Object> item = normalizeExercise(node, List.of(type));
                            if (item != null) {
                                items.add(item);
                            }
                        }
                        return items;
                    }));
                }
                if (withOutline) {
                    String outlinePrompt = buildOutlinePrompt(kp, plan, typeList, styleText);
                    outlineFuture = pool.submit(() -> parseOutline(llm.chat(SYSTEM_PROMPT, outlinePrompt, 700)));
                }
                for (Future<List<Map<String, Object>>> future : futures) {
                    try {
                        exercises.addAll(future.get(180, TimeUnit.SECONDS));
                    } catch (Exception e) {
                        degraded = true;
                        log.warn("某题型生成失败，改用题库兜底：{}", e.getMessage());
                    }
                }
                if (outlineFuture != null) {
                    try {
                        outline = outlineFuture.get(30, TimeUnit.SECONDS);
                    } catch (Exception e) {
                        log.warn("教案大纲生成失败，改用本地模板：{}", e.getMessage());
                    }
                }
            } finally {
                pool.shutdownNow();
            }
            if (exercises.isEmpty()) {
                degraded = true;
                log.warn("备课生成未解析出题目（知识点 {}），改用题库兜底", kpId);
            }
        } else {
            degraded = true;
        }

        // 按计划把每一层补足：先从题库里找同层题目，仍不足时再放宽到任意难度
        Map<String, Integer> produced = new LinkedHashMap<>();
        for (String level : LEVELS) {
            produced.put(level, 0);
        }
        for (Map<String, Object> item : exercises) {
            produced.merge(String.valueOf(item.get("level")), 1, Integer::sum);
        }
        for (int i = 0; i < LEVELS.size(); i++) {
            String level = LEVELS.get(i);
            int need = plan.getOrDefault(level, 0) - produced.getOrDefault(level, 0);
            if (need > 0) {
                List<Map<String, Object>> picked = pickFromBank(bank, level, typeList, need, bankStems);
                for (Map<String, Object> item : picked) {
                    exercises.add(item);
                    produced.merge(level, 1, Integer::sum);
                }
                if (picked.size() < need) {
                    degraded = true;
                }
            }
        }
        if (exercises.size() > target) {
            exercises = new ArrayList<>(exercises.subList(0, target));
        }
        if (exercises.isEmpty()) {
            degraded = true;
            exercises = fallback(kp, bank, target, typeList);
        }
        int duplicates = 0;
        List<Map<String, Object>> kept = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Map<String, Object> item : exercises) {
            String stem = String.valueOf(item.get("stem"));
            if (similarToBank(stem, bankStems) || similarToBank(stem, new ArrayList<>(seen))) {
                duplicates++;
                continue;
            }
            seen.add(stem);
            kept.add(item);
        }
        // 标题兜底：模型与题库都不给 title 时，按「知识点·层级·题型」生成可读标题
        for (Map<String, Object> item : kept) {
            if (item.get("title") == null || String.valueOf(item.get("title")).isBlank()) {
                item.put("title", titleOf(kp, String.valueOf(item.get("level")), String.valueOf(item.get("type"))));
            }
        }
        if (kept.isEmpty()) {
            kept = exercises;
            duplicates = 0;
        }

        // 补齐：模型少给题时按题型继续追问，仍不足再从题库按题型补，尽量凑够目标题数
        Map<String, Integer> shortfall = new LinkedHashMap<>();
        if (kept.size() < target) {
            Map<String, Integer> missing = missingByType(kept, counts);
            for (int round = 0; round < 2 && kept.size() < target; round++) {
                List<String> avoid = new ArrayList<>();
                for (Map<String, Object> item : kept) {
                    avoid.add(String.valueOf(item.get("stem")));
                    if (avoid.size() >= 8) {
                        break;
                    }
                }
                List<Map<String, Object>> extra = topUp(kp, missing, plan, styleText, avoid, target - kept.size());
                if (extra.isEmpty()) {
                    break;
                }
                for (Map<String, Object> item : extra) {
                    if (kept.size() >= target) {
                        break;
                    }
                    String stem = String.valueOf(item.get("stem"));
                    List<String> existing = new ArrayList<>();
                    for (Map<String, Object> k : kept) {
                        existing.add(String.valueOf(k.get("stem")));
                    }
                    if (similarToBank(stem, bankStems) || similarToBank(stem, existing)) {
                        continue;
                    }
                    kept.add(item);
                }
                missing = missingByType(kept, counts);
            }
            for (Map.Entry<String, Integer> entry : missingByType(kept, counts).entrySet()) {
                if (entry.getValue() <= 0 || kept.size() >= target) {
                    continue;
                }
                kept.addAll(pickFromBankByType(bank, entry.getKey(),
                        Math.min(entry.getValue(), target - kept.size()), bankStems));
            }
            shortfall = missingByType(kept, counts);
            shortfall.values().removeIf(value -> value <= 0);
            if (!shortfall.isEmpty()) {
                log.warn("备课生成未达目标题数：target={} actual={} shortfall={}", target, kept.size(), shortfall);
            }
        }
        if (kept.size() > target) {
            kept = new ArrayList<>(kept.subList(0, target));
        }
        produced.clear();
        for (String level : LEVELS) {
            produced.put(level, 0);
        }
        for (Map<String, Object> item : kept) {
            produced.merge(String.valueOf(item.get("level")), 1, Integer::sum);
        }
        if (outline.isEmpty()) {
            outline = defaultOutline(kp.get("name"), kept);
        }
        String title = "《" + kp.get("name") + "》智能备课（" + kept.size() + " 题）";
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("count", target);
        params.put("distribution", distribution == null ? Map.of() : distribution);
        params.put("plan", plan);
        params.put("types", typeList);
        params.put("typeCounts", counts);
        params.put("style", styleText);
        long draftId = sql.insert("""
                INSERT INTO prep_draft(teacher_id, class_id, kp_id, title, outline_json, exercises_json, params_json,
                                       status, degraded, created_at)
                VALUES (?,?,?,?,?,?,?, 'DRAFT', ?, ?)
                """, teacherId, classId, kpId, title, Jsons.write(outline), Jsons.write(kept),
                Jsons.write(params), degraded ? 1 : 0, LocalDateTime.now());
        // 同一老师对同一知识点反复「换一批」时，只保留最新草稿，避免草稿箱越堆越多
        sql.update("""
                DELETE FROM prep_draft WHERE teacher_id = ? AND class_id = ? AND kp_id = ?
                  AND status = 'DRAFT' AND id <> ?
                """, teacherId, classId, kpId, draftId);

        List<Map<String, Object>> planView = new ArrayList<>();
        for (int i = 0; i < LEVELS.size(); i++) {
            String level = LEVELS.get(i);
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("level", level);
            item.put("label", LEVEL_LABELS.get(i));
            item.put("count", plan.getOrDefault(level, 0));
            item.put("generated", produced.getOrDefault(level, 0));
            item.put("difficulty", LEVEL_RANGE.get(level)[0] + "-" + LEVEL_RANGE.get(level)[1]);
            planView.add(item);
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("draftId", draftId);
        data.put("title", title);
        data.put("outline", outline);
        data.put("exercises", kept);
        data.put("plan", planView);
        Map<String, Object> requested = new LinkedHashMap<>();
        requested.put("count", target);
        requested.put("actual", kept.size());
        requested.put("types", typeList);
        requested.put("typeCounts", counts);
        requested.put("style", styleText);
        requested.put("elapsedMs", System.currentTimeMillis() - startedAt);
        data.put("requested", requested);
        data.put("shortfall", shortfall);
        data.put("degraded", degraded);
        data.put("discarded", duplicates);
        return data;
    }

    /** 最大余数法分配，保证三层题数之和精确等于 target。 */
    private Map<String, Integer> allocate(int target, Map<String, ?> distribution) {
        double[] weights = new double[LEVELS.size()];
        double sum = 0;
        for (int i = 0; i < LEVELS.size(); i++) {
            double value = distribution == null ? 0 : number(distribution, LEVELS.get(i), LEVEL_LABELS.get(i));
            weights[i] = Math.max(0, value);
            sum += weights[i];
        }
        if (sum <= 0) {
            weights = new double[]{40, 40, 20};
            sum = 100;
        }
        int[] counts = new int[LEVELS.size()];
        double[] remainders = new double[LEVELS.size()];
        int assigned = 0;
        for (int i = 0; i < LEVELS.size(); i++) {
            double exact = target * weights[i] / sum;
            counts[i] = (int) Math.floor(exact);
            remainders[i] = exact - counts[i];
            assigned += counts[i];
        }
        while (assigned < target) {
            int best = 0;
            for (int i = 1; i < LEVELS.size(); i++) {
                if (remainders[i] > remainders[best]) {
                    best = i;
                }
            }
            counts[best]++;
            remainders[best] = -1;
            assigned++;
        }
        Map<String, Integer> plan = new LinkedHashMap<>();
        for (int i = 0; i < LEVELS.size(); i++) {
            plan.put(LEVELS.get(i), counts[i]);
        }
        return plan;
    }

    private double number(Map<String, ?> map, String... keys) {
        if (map == null) {
            return 0;
        }
        for (String key : keys) {
            if (map.get(key) instanceof Number n) {
                return n.doubleValue();
            }
        }
        return 0;
    }

    private List<String> normalizeTypes(List<String> types) {
        List<String> allowed = List.of("SINGLE", "MULTIPLE", "FILL", "JUDGE");
        List<String> result = new ArrayList<>();
        if (types != null) {
            for (String type : types) {
                if (type == null) {
                    continue;
                }
                String value = type.trim().toUpperCase();
                if (allowed.contains(value) && !result.contains(value)) {
                    result.add(value);
                }
            }
        }
        return result.isEmpty() ? List.of("SINGLE", "FILL") : result;
    }

    /** 模型返回的单题校验：题型必须在勾选范围内，选择题至少有 2 个选项，答案不能为空。 */
    private Map<String, Object> normalizeExercise(JsonNode node, List<String> types) {
        String type = Jsons.str(node, "type").toUpperCase();
        String stem = Jsons.str(node, "stem");
        String answer = Jsons.str(node, "answer");
        if (!types.contains(type) || stem.isBlank() || answer.isBlank()) {
            return null;
        }
        List<Map<String, Object>> options = new ArrayList<>();
        for (JsonNode option : node.path("options")) {
            String key = Jsons.str(option, "key");
            String text = Jsons.str(option, "text");
            if (!key.isBlank() && !text.isBlank()) {
                options.add(Map.of("key", key, "text", text));
            }
        }
        if (("SINGLE".equals(type) || "MULTIPLE".equals(type)) && options.size() < 2) {
            return null;
        }
        double difficulty = node.path("difficulty").asDouble(0.5);
        String level = Jsons.str(node, "level").toUpperCase();
        if (!LEVELS.contains(level)) {
            level = levelOf(difficulty);
        }
        double[] range = LEVEL_RANGE.get(level);
        difficulty = Math.min(range[1], Math.max(range[0], difficulty));

        Map<String, Object> item = new LinkedHashMap<>();
        item.put("type", type);
        item.put("level", level);
        item.put("stem", stem);
        item.put("options", options);
        item.put("answer", "JUDGE".equals(type) ? ("true".equalsIgnoreCase(answer) || "正确".equals(answer) ? "正确" : "错误") : answer);
        item.put("solution", Jsons.str(node, "solution"));
        item.put("difficulty", Math.round(difficulty * 100) / 100.0);
        item.put("source", "LLM");
        item.put("reviewed", false);
        return item;
    }

    private String titleOf(Map<String, Object> kp, String level, String type) {
        int index = LEVELS.indexOf(level);
        String label = index >= 0 ? LEVEL_LABELS.get(index) : "综合";
        String typeLabel = switch (type) {
            case "SINGLE" -> "单选";
            case "MULTIPLE" -> "多选";
            case "JUDGE" -> "判断";
            default -> "填空";
        };
        return kp.get("name") + "·" + label + typeLabel;
    }

    private String levelOf(double difficulty) {
        return difficulty < 0.45 ? "BASIC" : difficulty < 0.68 ? "MEDIUM" : "HARD";
    }

    /** 统计每种题型还差几道。 */
    private Map<String, Integer> missingByType(List<Map<String, Object>> items, Map<String, Integer> counts) {
        Map<String, Integer> missing = new LinkedHashMap<>();
        for (Map.Entry<String, Integer> entry : counts.entrySet()) {
            int got = 0;
            for (Map<String, Object> item : items) {
                if (entry.getKey().equalsIgnoreCase(String.valueOf(item.get("type")))) {
                    got++;
                }
            }
            missing.put(entry.getKey(), Math.max(0, entry.getValue() - got));
        }
        return missing;
    }

    /** 针对缺口题型继续请求模型，多个题型并行。 */
    private List<Map<String, Object>> topUp(Map<String, Object> kp, Map<String, Integer> missing,
                                            Map<String, Integer> plan, String style, List<String> avoid, int room) {
        List<Map<String, Object>> result = new ArrayList<>();
        if (!llm.available() || room <= 0) {
            return result;
        }
        int budget = room;
        List<Map.Entry<String, Integer>> entries = new ArrayList<>();
        for (Map.Entry<String, Integer> entry : missing.entrySet()) {
            if (entry.getValue() > 0 && budget > 0) {
                int n = Math.min(entry.getValue(), budget);
                entries.add(Map.entry(entry.getKey(), n));
                budget -= n;
            }
        }
        if (entries.isEmpty()) {
            return result;
        }
        ExecutorService pool = Executors.newFixedThreadPool(Math.max(1, Math.min(3, entries.size())));
        List<Future<List<Map<String, Object>>>> futures = new ArrayList<>();
        try {
            for (Map.Entry<String, Integer> entry : entries) {
                String type = entry.getKey();
                int n = entry.getValue();
                Map<String, Integer> split = allocate(n, plan);
                String prompt = buildTypePrompt(kp, type, split, style) + avoidBlock(avoid);
                int tokens = Math.min(2400, 300 + n * 260);
                futures.add(pool.submit(() -> {
                    String raw = llm.chat(SYSTEM_PROMPT, prompt, tokens);
                    List<Map<String, Object>> items = new ArrayList<>();
                    for (JsonNode node : Jsons.node(extractJson(raw)).path("exercises")) {
                        Map<String, Object> item = normalizeExercise(node, List.of(type));
                        if (item != null) {
                            items.add(item);
                        }
                    }
                    return items;
                }));
            }
            for (Future<List<Map<String, Object>>> future : futures) {
                try {
                    result.addAll(future.get(120, TimeUnit.SECONDS));
                } catch (Exception e) {
                    log.warn("补题请求失败：{}", e.getMessage());
                }
            }
        } finally {
            pool.shutdownNow();
        }
        return result;
    }

    /** 把已用过的题干拼进提示词，避免补题时重复。 */
    private String avoidBlock(List<String> avoid) {
        if (avoid.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder("\n以下题干已经用过，请勿重复：\n");
        for (String stem : avoid) {
            String text = stem.length() > 40 ? stem.substring(0, 40) : stem;
            sb.append("- ").append(text).append('\n');
        }
        return sb.toString();
    }

    /** 按题型从题库补题，忽略难度层级。 */
    private List<Map<String, Object>> pickFromBankByType(List<Map<String, Object>> bank, String type,
                                                         int need, List<String> bankStems) {
        List<Map<String, Object>> result = new ArrayList<>();
        Set<Long> used = new HashSet<>();
        for (Map<String, Object> row : bank) {
            if (result.size() >= need) {
                break;
            }
            if (!type.equalsIgnoreCase(String.valueOf(row.get("type")))) {
                continue;
            }
            long id = Sql.asLong(row.get("id"), 0);
            if (used.contains(id) || similarToBank(String.valueOf(row.get("stem")), bankStems)) {
                continue;
            }
            double difficulty = Sql.asDouble(row.get("difficulty"), 0.5);
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("type", row.get("type"));
            item.put("level", levelOf(difficulty));
            item.put("stem", row.get("stem"));
            item.put("options", parseOptions(row.get("optionsJson")));
            item.put("answer", row.get("answer"));
            item.put("solution", row.get("solution"));
            item.put("difficulty", difficulty);
            item.put("exerciseId", id);
            item.put("reviewed", false);
            item.put("source", "BANK");
            result.add(item);
            used.add(id);
        }
        return result;
    }

    private List<Map<String, Object>> pickFromBank(List<Map<String, Object>> bank, String level, List<String> types,
                                                   int need, List<String> bankStems) {
        double[] range = LEVEL_RANGE.get(level);
        List<Map<String, Object>> result = new ArrayList<>();
        Set<Long> used = new HashSet<>();
        for (int pass = 0; pass < 2 && result.size() < need; pass++) {
            for (Map<String, Object> row : bank) {
                if (result.size() >= need) {
                    break;
                }
                long id = Sql.asLong(row.get("id"), 0);
                if (used.contains(id)) {
                    continue;
                }
                String type = String.valueOf(row.get("type"));
                if (!types.contains(type)) {
                    continue;
                }
                double difficulty = Sql.asDouble(row.get("difficulty"), 0.5);
                if (pass == 0 && (difficulty < range[0] || difficulty > range[1])) {
                    continue;
                }
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("type", type);
                item.put("level", pass == 0 ? level : levelOf(difficulty));
                item.put("stem", row.get("stem"));
                item.put("options", parseOptions(row.get("optionsJson")));
                item.put("answer", row.get("answer"));
                item.put("solution", row.get("solution"));
                item.put("difficulty", difficulty);
                item.put("exerciseId", id);
                item.put("reviewed", false);
                item.put("source", "BANK");
                result.add(item);
                used.add(id);
            }
        }
        return result;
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
            double difficulty = Sql.asDouble(row.get("difficulty"), 0.5);
            item.put("level", levelOf(difficulty));
            item.put("stem", row.get("stem"));
            item.put("options", parseOptions(row.get("optionsJson")));
            item.put("answer", row.get("answer"));
            item.put("solution", row.get("solution"));
            item.put("difficulty", difficulty);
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

    private static final String SYSTEM_PROMPT = """
            你是命题专家。只输出 JSON，不要输出任何解释文字。
            JSON 结构：{"exercises":[{"type":"SINGLE|MULTIPLE|FILL|JUDGE","level":"BASIC|MEDIUM|HARD",
            "stem":"题干","options":[{"key":"A","text":"选项"}],"answer":"答案","solution":"解析","difficulty":0.5}]}
            选择题必须 4 个选项且只有一个正确答案；判断题 options 为空、answer 只能是“正确”或“错误”；
            填空题 options 为空、answer 写要填的内容。题干不超过 60 字，解析不超过 60 字。
            """;

    private static final List<String> ALL_TYPES = List.of("SINGLE", "MULTIPLE", "JUDGE", "FILL");

    /** 题型 → 题数；未传时按旧参数（总题数 + 题型列表）平均分。总题数上限 12。 */
    private Map<String, Integer> normalizeTypeCounts(Map<String, Integer> typeCounts, List<String> types, int count) {
        Map<String, Integer> result = new LinkedHashMap<>();
        int total = 0;
        if (typeCounts != null) {
            for (String type : ALL_TYPES) {
                Integer value = typeCounts.get(type);
                int n = value == null ? 0 : Math.max(0, value);
                if (n > 0) {
                    result.put(type, n);
                    total += n;
                }
            }
        }
        if (total == 0) {
            List<String> typeList = normalizeTypes(types);
            int target = Math.min(12, Math.max(1, count));
            int base = target / typeList.size();
            int rest = target % typeList.size();
            for (int i = 0; i < typeList.size(); i++) {
                int n = base + (i < rest ? 1 : 0);
                if (n > 0) {
                    result.put(typeList.get(i), n);
                }
            }
            total = target;
        }
        if (total > 12) {
            int left = 12;
            Map<String, Integer> capped = new LinkedHashMap<>();
            for (Map.Entry<String, Integer> entry : result.entrySet()) {
                if (left <= 0) {
                    break;
                }
                int n = Math.min(entry.getValue(), left);
                capped.put(entry.getKey(), n);
                left -= n;
            }
            return capped;
        }
        return result;
    }

    private String buildTypePrompt(Map<String, Object> kp, String type, Map<String, Integer> split, String style) {
        int total = split.values().stream().mapToInt(Integer::intValue).sum();
        StringBuilder sb = new StringBuilder();
        sb.append("知识点：").append(kp.get("name")).append("（").append(kp.get("code")).append("）\n");
        Object description = kp.get("description");
        if (description != null && !String.valueOf(description).isBlank()) {
            String text = String.valueOf(description);
            sb.append("说明：").append(text.length() > 120 ? text.substring(0, 120) : text).append('\n');
        }
        sb.append("请出 ").append(total).append(" 道").append(typeLabel(type)).append("，用于").append(style).append("。\n");
        sb.append("层级分布：");
        for (String level : LEVELS) {
            int n = split.getOrDefault(level, 0);
            if (n > 0) {
                sb.append(level).append(' ').append(n).append(" 道，");
            }
        }
        sb.append("level 字段必须与之一致。\n");
        sb.append("所有题目的 type 字段都是 ").append(type).append("；题干不要与教材原题雷同。\n");
        return sb.toString();
    }

    private String buildOutlinePrompt(Map<String, Object> kp, Map<String, Integer> plan, List<String> types, String style) {
        return "请为知识点「" + kp.get("name") + "」设计一节 40 分钟课程大纲，风格：" + style + "，配套题型：" + types + "。\n"
                + "只输出 JSON：{\"outline\":[{\"title\":\"环节标题\",\"points\":[\"要点\"],\"minutes\":10}]}";
    }

    private List<String> parseOutline(String raw) {
        List<String> outline = new ArrayList<>();
        for (JsonNode section : Jsons.node(extractJson(raw)).path("outline")) {
            outline.add(Jsons.str(section, "title") + "（" + section.path("minutes").asInt(10) + " 分钟）："
                    + joinNodes(section.path("points")));
        }
        return outline;
    }

    private String typeLabel(String type) {
        return switch (type) {
            case "SINGLE" -> "单选题";
            case "MULTIPLE" -> "多选题";
            case "JUDGE" -> "判断题";
            default -> "填空题";
        };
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

    private List<String> defaultOutline(Object kpName, List<Map<String, Object>> exercises) {
        long basic = exercises.stream().filter(e -> "BASIC".equals(e.get("level"))).count();
        long medium = exercises.stream().filter(e -> "MEDIUM".equals(e.get("level"))).count();
        long hard = exercises.stream().filter(e -> "HARD".equals(e.get("level"))).count();
        return List.of(
                "导入（5 分钟）：用真实场景引出「" + kpName + "」，让学生先说出已有理解。",
                "讲授（12 分钟）：给出定义与适用条件，对比易混概念，板演一道典型例题。",
                "基础练习（8 分钟）：完成 " + basic + " 道基础题，当堂核对答案并定位错因。",
                "提升练习（10 分钟）：完成 " + medium + " 道提升题，小组讨论解题思路。",
                "拓展与小结（5 分钟）：挑战 " + hard + " 道拓展题，总结方法清单与易错点。");
    }

    /** 去重：题干二元组 Jaccard > 0.9 视为重复。 */
    private boolean similarToBank(String stem, List<String> bankStems) {
        Set<String> target = grams(stem);
        if (target.isEmpty()) {
            return false;
        }
        for (String bank : bankStems) {
            Set<String> other = grams(bank);
            if (other.isEmpty()) {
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

    public PageResult<Map<String, Object>> list(long teacherId, int page, int size) {
        return sql.page("""
                SELECT d.*, k.name AS kp_name, c.name AS class_name FROM prep_draft d
                LEFT JOIN knowledge_point k ON k.id = d.kp_id LEFT JOIN clazz c ON c.id = d.class_id
                WHERE d.teacher_id = ? ORDER BY d.created_at DESC
                """, "SELECT COUNT(*) FROM prep_draft WHERE teacher_id = ?", page, size, teacherId);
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
        data.put("params", row.get("paramsJson") == null ? Map.of()
                : Jsons.MAPPER.convertValue(Jsons.node(String.valueOf(row.get("paramsJson"))), Map.class));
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
        return publish(teacherId, draftId, null, null, true);
    }

    /**
     * 发布备课草稿：题目写入题库；草稿绑定了班级时同时生成一份作业。
     * @param title 作业标题（为空则用草稿标题）
     * @param dueAt 作业截止时间（为空则默认 7 天后）
     */
    public Map<String, Object> publish(long teacherId, long draftId, String title, LocalDateTime dueAt,
                                       boolean withAssignment) {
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
            if (Jsons.str(node, "stem").isBlank() || Jsons.str(node, "answer").isBlank()) {
                throw BizException.badRequest("E-PREP-008", "存在题干或答案为空白的题目，请补全后再发布");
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
            String exerciseTitle = stream(node, "title", stem.length() > 24 ? stem.substring(0, 24) + "…" : stem);
            long id = sql.insert("""
                    INSERT INTO exercise(course_id, kp_ids, type, title, stem, options_json, answer, solution, difficulty,
                                         source, status, creator_id, created_at, updated_at)
                    VALUES (?,?,?,?,?,?,?,?,?, 'PREP', 'PUBLISHED', ?, ?, ?)
                    """, courseId, String.valueOf(row.get("kpId")), type, exerciseTitle, stem, Jsons.write(options), answer,
                    Jsons.str(node, "solution"), difficulty, teacherId, LocalDateTime.now(), LocalDateTime.now());
            exerciseIds.add(id);
        }
        Long assignmentId = null;
        if (withAssignment && row.get("classId") != null) {
            String assignmentTitle = title == null || title.isBlank() ? String.valueOf(row.get("title")) : title.trim();
            LocalDateTime deadline = dueAt == null ? LocalDateTime.now().plusDays(7) : dueAt;
            assignmentId = sql.insert("""
                    INSERT INTO assignment(class_id, title, exercise_ids, due_at, created_by, created_at)
                    VALUES (?,?,?,?,?,?)
                    """, Sql.asLong(row.get("classId"), 0), assignmentTitle,
                    String.join(",", exerciseIds.stream().map(String::valueOf).toList()),
                    deadline, teacherId, LocalDateTime.now());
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
