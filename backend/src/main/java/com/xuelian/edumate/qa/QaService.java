package com.xuelian.edumate.qa;

import com.fasterxml.jackson.databind.JsonNode;
import com.xuelian.edumate.analysis.MasteryService;
import com.xuelian.edumate.analysis.RecommendService;
import com.xuelian.edumate.common.BizException;
import com.xuelian.edumate.common.ErrorCodes;
import com.xuelian.edumate.common.Jsons;
import com.xuelian.edumate.common.PageResult;
import com.xuelian.edumate.common.Sql;
import com.xuelian.edumate.meta.EnrollmentService;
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
            你是“智学伴”平台的课程辅导老师，只能依据【参考资料】作答，不得编造资料中没有的定义、结论或公式。
            回答规则：
            1. 先判断问题类型（概念理解 / 解题 / 学习规划），再按类型组织答案；
            2. 概念题：一句话给出定义 → 成立条件与常见误区 → 一个最小例子；
            3. 解题题：先给思路提纲，再给关键步骤，不直接抛出最终答案，最后给一个自我检查问题；
            4. 资料中没有的内容，直接说明“这部分知识库暂未收录”，并给出可替代的学习建议；
            5. 结合【对话历史】理解「它 / 这个 / 继续」等指代；指代仍不明确时先反问一句；
            6. 中文作答，180～320 字，分点呈现，公式用纯文本，结尾给一句下一步可执行的建议。
            """;

    private final Sql sql;
    private final RagService rag;
    private final LlmClient llm;
    private final MasteryService mastery;
    private final RecommendService recommend;
    private final EnrollmentService enrollment;
    private final ExecutorService executor = Executors.newFixedThreadPool(4, r -> {
        Thread t = new Thread(r, "qa-stream");
        t.setDaemon(true);
        return t;
    });

    public QaService(Sql sql, RagService rag, LlmClient llm, MasteryService mastery,
                     RecommendService recommend, EnrollmentService enrollment) {
        this.sql = sql;
        this.rag = rag;
        this.llm = llm;
        this.mastery = mastery;
        this.recommend = recommend;
        this.enrollment = enrollment;
    }

    public Map<String, Object> ask(long studentId, String question, Long exerciseId, String mode, Long courseIdArg) {
        if (question == null || question.isBlank()) {
            throw BizException.badRequest(ErrorCodes.QA_TOO_LONG, "问题不能为空");
        }
        String q = question.trim();
        if (q.length() > 500) {
            throw BizException.badRequest(ErrorCodes.QA_TOO_LONG, "问题请控制在 500 字以内");
        }
        EnrollmentService.Enrollment course = enrollment.resolve(studentId, courseIdArg);
        long courseId = course.courseId();
        Map<String, Object> exercise = exerciseId == null ? null
                : sql.row("SELECT id, title, stem, kp_ids FROM exercise WHERE id = ?", exerciseId);
        long start = System.currentTimeMillis();
        List<Map<String, Object>> citations = rag.searchRelevant(courseId, retrievalQuery(studentId, q, exercise), 3);
        boolean outOfScope = citations.isEmpty();
        String weak = weakPoints(studentId, courseId);
        boolean degraded = false;
        String answer;
        String model;
        if (outOfScope) {
            answer = outOfScopeReply(courseId, weak);
            model = "local-scope-guard";
        } else if (llm.available()) {
            try {
                answer = llm.chat(SYSTEM_PROMPT, buildPrompt(studentId, q, citations, weak, exercise));
                model = llm.model();
            } catch (LlmClient.LlmException e) {
                degraded = true;
                model = "local-fallback";
                answer = degradedAnswer(citations, weak);
            }
        } else {
            degraded = true;
            model = "local-fallback";
            answer = degradedAnswer(citations, weak);
        }
        long latency = System.currentTimeMillis() - start;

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
        data.put("scope", outOfScope ? "OUT_OF_SCOPE" : "IN_SCOPE");
        data.put("course", course.toMap());
        data.put("suggestions", outOfScope ? scopeSuggestions(courseId) : List.of());
        return data;
    }

    public SseEmitter stream(long studentId, String question, Long exerciseId, Long courseIdArg) {
        if (question == null || question.trim().isEmpty()) {
            throw BizException.badRequest(ErrorCodes.QA_TOO_LONG, "问题不能为空");
        }
        SseEmitter emitter = new SseEmitter(180_000L);
        executor.submit(() -> runStream(studentId, question.trim(), exerciseId, courseIdArg, emitter));
        return emitter;
    }

    /**
     * 真流式：先推 meta，再按模型增量逐 token 推 delta，最后推 done。
     * 首字延迟从“整段回答生成完”降到“第一个 token 到达”；模型异常时退回本地知识库降级回答。
     */
    private void runStream(long studentId, String question, Long exerciseId, Long courseIdArg, SseEmitter emitter) {
        long start = System.currentTimeMillis();
        try {
            EnrollmentService.Enrollment course = enrollment.resolve(studentId, courseIdArg);
            long courseId = course.courseId();
            Map<String, Object> exercise = exerciseId == null ? null
                    : sql.row("SELECT id, title, stem, kp_ids FROM exercise WHERE id = ?", exerciseId);
            String smallTalk = smallTalkReply(question);
            List<Map<String, Object>> citations;
            String weak = "";
            String model = llm.model();
            boolean degraded = false;
            boolean outOfScope = false;
            StringBuilder answer = new StringBuilder();

            if (smallTalk != null) {
                citations = List.of();
                model = "local-greeting";
            } else {
                citations = rag.searchRelevant(courseId, retrievalQuery(studentId, question, exercise), 3);
                outOfScope = citations.isEmpty();
                weak = weakPoints(studentId, courseId);
            }

            Map<String, Object> meta = new LinkedHashMap<>();
            meta.put("model", smallTalk != null ? model : (outOfScope ? "local-scope-guard"
                    : (llm.available() ? model : "local-fallback")));
            meta.put("degraded", smallTalk == null && !outOfScope && !llm.available());
            meta.put("retrieved", citations.size());
            meta.put("scope", outOfScope ? "OUT_OF_SCOPE" : (smallTalk != null ? "SMALL_TALK" : "IN_SCOPE"));
            meta.put("course", course.toMap());
            emitter.send(SseEmitter.event().name("meta").data(meta));

            if (smallTalk != null) {
                answer.append(smallTalk);
                emitter.send(SseEmitter.event().name("delta").data(Map.of("content", smallTalk)));
            } else if (outOfScope) {
                String reply = outOfScopeReply(courseId, weak);
                answer.append(reply);
                emitter.send(SseEmitter.event().name("delta").data(Map.of("content", reply)));
                model = "local-scope-guard";
            } else if (llm.available()) {
                String prompt = buildPrompt(studentId, question, citations, weak, exercise);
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

            if (smallTalk == null && !outOfScope && (degraded || answer.length() == 0)) {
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
            done.put("scope", outOfScope ? "OUT_OF_SCOPE" : (smallTalk != null ? "SMALL_TALK" : "IN_SCOPE"));
            done.put("course", course.toMap());
            done.put("suggestions", outOfScope ? scopeSuggestions(courseId) : List.of());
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
        return enrollment.resolve(studentId, null).courseId();
    }

    /** 追问（「它/这个/继续/为什么」等）把上一问拼进检索词，解决代词无指代对象的问题。 */
    private String retrievalQuery(long studentId, String question, Map<String, Object> exercise) {
        StringBuilder q = new StringBuilder();
        String previous = lastQuestion(studentId);
        if (previous != null && isFollowUp(question)) {
            q.append(previous).append(' ');
        }
        q.append(question);
        if (exercise != null) {
            q.append(' ').append(exercise.get("title")).append(' ').append(exercise.get("stem"));
        }
        return q.toString();
    }

    private boolean isFollowUp(String question) {
        String q = question.replaceAll("\\s", "");
        if (q.length() > 14) {
            return false;
        }
        for (String marker : new String[]{"它", "这个", "那个", "这题", "那题", "继续", "为什么", "怎么", "还有", "举个例子", "详细", "再讲", "不懂"}) {
            if (q.contains(marker)) {
                return true;
            }
        }
        return q.length() <= 6;
    }

    private String lastQuestion(long studentId) {
        Map<String, Object> row = sql.row("""
                SELECT question FROM qa_log WHERE student_id = ?
                ORDER BY created_at DESC, id DESC LIMIT 1
                """, studentId);
        return row == null ? null : String.valueOf(row.get("question"));
    }

    private String recentDialog(long studentId) {
        List<Map<String, Object>> rows = sql.rows("""
                SELECT question, answer FROM qa_log
                WHERE student_id = ? AND answer IS NOT NULL AND answer <> ''
                ORDER BY created_at DESC, id DESC LIMIT 2
                """, studentId);
        List<String> lines = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            String a = String.valueOf(row.get("answer"));
            if (a.length() > 120) {
                a = a.substring(0, 120) + "…";
            }
            lines.add(0, "问：" + row.get("question") + "\n答：" + a);
        }
        return String.join("\n", lines);
    }

    private String buildPrompt(long studentId, String question, List<Map<String, Object>> citations,
                               String weak, Map<String, Object> exercise) {
        StringBuilder sb = new StringBuilder();
        sb.append("【参考资料】\n").append(buildContext(citations));
        String history = recentDialog(studentId);
        if (!history.isBlank()) {
            sb.append("\n\n【对话历史】\n").append(history);
        }
        sb.append("\n\n【学生薄弱知识点】").append(weak.isBlank() ? "暂无" : weak);
        if (exercise != null) {
            sb.append("\n【关联题目】").append(String.valueOf(exercise.get("stem")));
        }
        sb.append("\n\n【学生问题】").append(question);
        return sb.toString();
    }

    /** 超出知识库范围时不调用大模型，直接隔离并引导回课程知识点（避免编造答案）。 */
    private String outOfScopeReply(long courseId, String weak) {
        StringBuilder sb = new StringBuilder();
        sb.append("这个问题暂时不在本课程知识库的覆盖范围内，我不能凭空编一个答案以免误导你。\n\n");
        sb.append("可以换个问法，我就能帮上忙：\n");
        sb.append("1. 落到具体知识点，例如「").append(sampleTopic(courseId)).append("」怎么理解；\n");
        sb.append("2. 把题目原文发给我，我按「思路 → 关键步骤 → 检查点」拆解；\n");
        if (weak != null && !weak.isBlank()) {
            sb.append("3. 你近期在「").append(weak).append("」上偏弱，可以直接说「带我把这个知识点过一遍」；\n");
        } else {
            sb.append("3. 说「帮我排今天的任务」，我按课程知识点给出练习顺序；\n");
        }
        sb.append("\n本课程已收录：").append(topics(courseId)).append("。");
        return sb.toString();
    }

    private String sampleTopic(long courseId) {
        List<Map<String, Object>> rows = sql.rows(
                "SELECT name FROM knowledge_point WHERE course_id = ? ORDER BY id LIMIT 1", courseId);
        return rows.isEmpty() ? "线性表" : String.valueOf(rows.get(0).get("name"));
    }

    private String topics(long courseId) {
        List<Map<String, Object>> rows = sql.rows(
                "SELECT name FROM knowledge_point WHERE course_id = ? ORDER BY id", courseId);
        List<String> names = new ArrayList<>();
        rows.forEach(r -> names.add(String.valueOf(r.get("name"))));
        return names.isEmpty() ? "暂无知识点" : String.join("、", names);
    }

    private List<String> scopeSuggestions(long courseId) {
        List<String> list = new ArrayList<>();
        for (Map<String, Object> row : sql.rows(
                "SELECT name FROM knowledge_point WHERE course_id = ? ORDER BY id LIMIT 3", courseId)) {
            list.add("试着问「" + row.get("name") + "」的概念或例题");
        }
        list.add("把题目原文发给我，我按思路拆解");
        list.add("说「帮我排今天的任务」，按薄弱点生成练习顺序");
        return list;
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