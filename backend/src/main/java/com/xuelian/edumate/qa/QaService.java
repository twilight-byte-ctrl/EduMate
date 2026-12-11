package com.xuelian.edumate.qa;

import com.fasterxml.jackson.databind.JsonNode;
import com.xuelian.edumate.analysis.MasteryService;
import com.xuelian.edumate.analysis.RecommendService;
import com.xuelian.edumate.common.BizException;
import com.xuelian.edumate.common.ErrorCodes;
import com.xuelian.edumate.common.Jsons;
import com.xuelian.edumate.common.PageResult;
import com.xuelian.edumate.common.Sql;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** 智能答疑（FR-S-04）：RAG 检索 + DeepSeek 启发式回答 + 本地降级 + SSE 流式。 */
@Service
public class QaService {

    private static final String SYSTEM_PROMPT = """
            你是“智学伴”学习平台的辅导老师。要求：
            1. 使用中文，坚持启发式教学，不直接给出最终答案；
            2. 先点出关键概念与解题思路，再提一个引导性问题；
            3. 控制在 180 字以内，公式用纯文本表示。
            """;

    private final Sql sql;
    private final RagService rag;
    private final LlmClient llm;
    private final MasteryService mastery;
    private final RecommendService recommend;
    private final ExecutorService executor = Executors.newFixedThreadPool(4, r -> {
        Thread t = new Thread(r, "qa-stream");
        t.setDaemon(true);
        return t;
    });

    public QaService(Sql sql, RagService rag, LlmClient llm, MasteryService mastery, RecommendService recommend) {
        this.sql = sql;
        this.rag = rag;
        this.llm = llm;
        this.mastery = mastery;
        this.recommend = recommend;
    }

    public Map<String, Object> ask(long studentId, String question, Long exerciseId, String mode) {
        if (question == null || question.isBlank()) {
            throw BizException.badRequest(ErrorCodes.QA_TOO_LONG, "问题不能为空");
        }
        String q = question.trim();
        if (q.length() > 500) {
            throw BizException.badRequest(ErrorCodes.QA_TOO_LONG, "问题请控制在 500 字以内");
        }
        long courseId = courseOf(studentId);
        Map<String, Object> exercise = exerciseId == null ? null
                : sql.row("SELECT id, title, stem, kp_ids FROM exercise WHERE id = ?", exerciseId);
        StringBuilder query = new StringBuilder(q);
        if (exercise != null) {
            query.append(' ').append(exercise.get("title")).append(' ').append(exercise.get("stem"));
        }
        long start = System.currentTimeMillis();
        List<Map<String, Object>> citations = rag.search(courseId, query.toString(), 3);
        String context = buildContext(citations);
        String weak = weakPoints(studentId, courseId);
        String prompt = "学生问题：" + q + "\n\n参考知识库：\n" + (context.isBlank() ? "（无匹配资料）" : context)
                + "\n\n学生薄弱知识点：" + (weak.isBlank() ? "暂无" : weak)
                + (exercise == null ? "" : "\n关联题目：" + exercise.get("stem"));
        boolean degraded = false;
        String answer;
        if (llm.available()) {
            try {
                answer = llm.chat(SYSTEM_PROMPT, prompt);
            } catch (LlmClient.LlmException e) {
                degraded = true;
                answer = degradedAnswer(citations, weak);
            }
        } else {
            degraded = true;
            answer = degradedAnswer(citations, weak);
        }
        long latency = System.currentTimeMillis() - start;
        String model = degraded ? "local-fallback" : llm.model();

        List<Map<String, Object>> recommended = recommended(studentId, exerciseId, courseId);
        long id = sql.insert("""
                INSERT INTO qa_log(student_id, exercise_id, question, answer, mode, model_version, citations_json,
                                   latency_ms, degraded, created_at)
                VALUES (?,?,?,?,?,?,?,?,?,?)
                """, studentId, exerciseId, q, answer, mode == null ? "HINT" : mode, model,
                Jsons.write(citations), (int) latency, degraded ? 1 : 0, LocalDateTime.now());

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("id", id);
        data.put("question", q);
        data.put("answer", answer);
        data.put("citations", citations);
        data.put("recommended", recommended);
        data.put("degraded", degraded);
        data.put("model", model);
        data.put("latencyMs", latency);
        return data;
    }

    public SseEmitter stream(long studentId, String question, Long exerciseId) {
        if (question == null || question.trim().isEmpty()) {
            throw BizException.badRequest(ErrorCodes.QA_TOO_LONG, "问题不能为空");
        }
        SseEmitter emitter = new SseEmitter(180_000L);
        executor.submit(() -> runStream(studentId, question.trim(), exerciseId, emitter));
        return emitter;
    }

    /**
     * 真流式：先推 meta，再按模型增量逐 token 推 delta，最后推 done。
     * 首字延迟从“整段回答生成完”降到“第一个 token 到达”；模型异常时退回本地知识库降级回答。
     */
    private void runStream(long studentId, String question, Long exerciseId, SseEmitter emitter) {
        long start = System.currentTimeMillis();
        try {
            long courseId = courseOf(studentId);
            Map<String, Object> exercise = exerciseId == null ? null
                    : sql.row("SELECT id, title, stem, kp_ids FROM exercise WHERE id = ?", exerciseId);
            String smallTalk = smallTalkReply(question);
            List<Map<String, Object>> citations;
            String weak = "";
            String model = llm.model();
            boolean degraded = false;
            StringBuilder answer = new StringBuilder();

            if (smallTalk != null) {
                citations = List.of();
                model = "local-greeting";
            } else {
                StringBuilder query = new StringBuilder(question);
                if (exercise != null) {
                    query.append(' ').append(exercise.get("title")).append(' ').append(exercise.get("stem"));
                }
                citations = rag.search(courseId, query.toString(), 3);
                weak = weakPoints(studentId, courseId);
            }

            Map<String, Object> meta = new LinkedHashMap<>();
            meta.put("model", smallTalk != null ? model : (llm.available() ? model : "local-fallback"));
            meta.put("degraded", smallTalk == null && !llm.available());
            meta.put("retrieved", citations.size());
            emitter.send(SseEmitter.event().name("meta").data(meta));

            if (smallTalk != null) {
                answer.append(smallTalk);
                emitter.send(SseEmitter.event().name("delta").data(Map.of("content", smallTalk)));
            } else if (llm.available()) {
                String prompt = "学生问题：" + question + "\n\n参考知识库：\n"
                        + (buildContext(citations).isBlank() ? "（无匹配资料）" : buildContext(citations))
                        + "\n\n学生薄弱知识点：" + (weak.isBlank() ? "暂无" : weak)
                        + (exercise == null ? "" : "\n关联题目：" + exercise.get("stem"));
                try {
                    llm.streamChat(SYSTEM_PROMPT, prompt, delta -> {
                        answer.append(delta);
                        try {
                            emitter.send(SseEmitter.event().name("delta").data(Map.of("content", delta)));
                        } catch (Exception e) {
                            throw new LlmClient.LlmException("客户端已断开");
                        }
                    });
                } catch (RuntimeException e) {
                    degraded = true;
                    model = "local-fallback";
                    answer.setLength(0);
                }
            } else {
                degraded = true;
                model = "local-fallback";
            }

            if (smallTalk == null && (degraded || answer.length() == 0)) {
                degraded = true;
                model = "local-fallback";
                String fallback = degradedAnswer(citations, weak);
                for (String chunk : chunks(fallback)) {
                    answer.append(chunk);
                    emitter.send(SseEmitter.event().name("delta").data(Map.of("content", chunk)));
                    Thread.sleep(20);
                }
            }

            long latency = System.currentTimeMillis() - start;
            String finalAnswer = answer.toString().trim();
            long id = sql.insert("""
                    INSERT INTO qa_log(student_id, exercise_id, question, answer, mode, model_version, citations_json,
                                       latency_ms, degraded, created_at)
                    VALUES (?,?,?,?,?,?,?,?,?,?)
                    """, studentId, exerciseId, question, finalAnswer, "STREAM", model,
                    Jsons.write(citations), (int) latency, degraded ? 1 : 0, LocalDateTime.now());

            Map<String, Object> done = new LinkedHashMap<>();
            done.put("id", id);
            done.put("answer", finalAnswer);
            done.put("citations", citations);
            done.put("recommended", recommended(studentId, exerciseId, courseId));
            done.put("degraded", degraded);
            done.put("model", model);
            done.put("latencyMs", latency);
            emitter.send(SseEmitter.event().name("done").data(done));
            emitter.complete();
        } catch (Exception e) {
            try {
                emitter.send(SseEmitter.event().name("error").data(Map.of("message", "生成中断，请稍后重试")));
            } catch (Exception ignored) {
                // 客户端已断开
            }
            emitter.completeWithError(e);
        }
    }

    /** 寒暄类短问不走向量检索与模型，直接给引导语，避免“你好”也要等 3 秒。 */
    private String smallTalkReply(String question) {
        String q = question.replaceAll("[\\s，。！？、,.!?~～]", "");
        if (q.isEmpty() || q.length() > 12) {
            return null;
        }
        for (String word : new String[]{"你好", "您好", "嗨", "hi", "hello", "在吗", "在不在", "早上好", "晚上好"}) {
            if (q.equalsIgnoreCase(word) || q.toLowerCase().startsWith(word)) {
                return "你好！我是智学伴 AI 助教。\n可以直接这样问我：\n1. 某个知识点怎么理解，例如「时间复杂度上界怎么判断」；\n2. 这道题为什么错、下一步该练什么；\n3. 帮我按薄弱知识点排一下今天的学习任务。";
            }
        }
        for (String word : new String[]{"谢谢", "多谢", "感谢"}) {
            if (q.equalsIgnoreCase(word) || q.startsWith(word)) {
                return "不客气！需要我继续拆解某个知识点，或者再出一道同类题练手，随时说。";
            }
        }
        return null;
    }

    private List<String> chunks(String answer) {
        List<String> chunks = new ArrayList<>();
        int size = 18;
        for (int i = 0; i < answer.length(); i += size) {
            chunks.add(answer.substring(i, Math.min(answer.length(), i + size)));
        }
        return chunks;
    }

    private String buildContext(List<Map<String, Object>> citations) {
        StringBuilder sb = new StringBuilder();
        for (Map<String, Object> c : citations) {
            sb.append("【").append(c.get("title")).append("】").append(c.get("snippet")).append('\n');
        }
        return sb.toString().trim();
    }

    private String degradedAnswer(List<Map<String, Object>> citations, String weak) {
        StringBuilder sb = new StringBuilder();
        if (!citations.isEmpty()) {
            sb.append("先看知识库中与本题最相关的片段：\n「").append(citations.get(0).get("title"))
                    .append("」").append(citations.get(0).get("snippet")).append("\n\n");
        }
        sb.append("可以按三步思考：\n1. 回顾该知识点的定义与成立条件；\n2. 把题目已知量逐一对应到公式或规则；\n3. 先写出第一步，再检查是否满足所有条件。\n");
        if (weak != null && !weak.isBlank()) {
            sb.append("\n你近期在「").append(weak).append("」上正确率偏低，建议先复习该知识点的例题。\n");
        }
        sb.append("\n（当前未配置大模型 Key 或模型服务不可用，以上为本地知识库降级回答。）");
        return sb.toString();
    }

    private List<Map<String, Object>> recommended(long studentId, Long exerciseId, long courseId) {
        List<Map<String, Object>> result = new ArrayList<>();
        if (exerciseId != null) {
            for (Map<String, Object> sim : recommend.similar(exerciseId, 3)) {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("exerciseId", sim.get("similarId"));
                item.put("title", sim.get("title"));
                item.put("reason", "与当前题目知识点相近");
                result.add(item);
            }
        }
        if (result.isEmpty()) {
            for (Map<String, Object> ex : sql.rows("""
                    SELECT e.id, e.title FROM exercise e JOIN knowledge_point k ON CONCAT(',', e.kp_ids, ',') LIKE CONCAT('%,', k.id, ',%')
                    WHERE k.course_id = ? AND e.status = 'PUBLISHED' ORDER BY e.difficulty LIMIT 3
                    """, courseId)) {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("exerciseId", ex.get("id"));
                item.put("title", ex.get("title"));
                item.put("reason", "巩固相关知识点");
                result.add(item);
            }
        }
        return result;
    }

    private String weakPoints(long studentId, long courseId) {
        List<Map<String, Object>> rows = sql.rows("""
                SELECT k.name, m.score FROM mastery m JOIN knowledge_point k ON k.id = m.kp_id
                WHERE m.student_id = ? AND k.course_id = ? AND m.score < 0.6 ORDER BY m.score LIMIT 2
                """, studentId, courseId);
        if (rows.isEmpty()) {
            return "";
        }
        List<String> names = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            names.add(String.valueOf(row.get("name")) + "（" + MasteryService.round(Sql.asDouble(row.get("score"), 0)) + "）");
        }
        return String.join("、", names);
    }

    private long courseOf(long studentId) {
        Map<String, Object> row = sql.row("""
                SELECT c.course_id FROM student s JOIN clazz c ON c.id = s.class_id WHERE s.id = ?
                """, studentId);
        return row == null ? 0 : Sql.asLong(row.get("courseId"), 0);
    }

    public PageResult history(long studentId, int page, int size) {
        return sql.page("""
                SELECT id, question, answer, mode, model_version, citations_json, latency_ms, degraded, helpful, created_at
                FROM qa_log WHERE student_id = ? ORDER BY created_at DESC, id DESC
                """, "SELECT COUNT(*) FROM qa_log WHERE student_id = ?", page, size, studentId);
    }

    public Map<String, Object> feedback(long studentId, long qaId, boolean helpful) {
        Map<String, Object> row = sql.row("SELECT id FROM qa_log WHERE id = ? AND student_id = ?", qaId, studentId);
        if (row == null) {
            throw BizException.notFound("E-QA-003", "答疑记录不存在");
        }
        sql.update("UPDATE qa_log SET helpful = ? WHERE id = ?", helpful ? 1 : 0, qaId);
        return Map.of("success", true);
    }

    public PageResult teacherLogs(List<Long> classIds, int page, int size) {
        if (classIds.isEmpty()) {
            return PageResult.empty(page, size);
        }
        String placeholders = String.join(",", classIds.stream().map(x -> "?").toList());
        List<Object> args = new ArrayList<>(classIds);
        return sql.page("""
                        SELECT q.id, q.question, q.answer, q.mode, q.model_version, q.citations_json, q.latency_ms,
                               q.degraded, q.helpful, q.created_at, s.student_no, u.name AS student_name
                        FROM qa_log q JOIN student s ON s.id = q.student_id JOIN app_user u ON u.id = s.user_id
                        WHERE s.class_id IN (%s)
                        ORDER BY q.created_at DESC, q.id DESC
                        """.formatted(placeholders),
                "SELECT COUNT(*) FROM qa_log q JOIN student s ON s.id = q.student_id WHERE s.class_id IN (%s)"
                        .formatted(placeholders),
                page, size, args.toArray());
    }

    public JsonNode parseCitations(Object json) {
        return Jsons.nodeOrNull(String.valueOf(json));
    }
}