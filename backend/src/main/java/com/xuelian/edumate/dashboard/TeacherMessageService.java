package com.xuelian.edumate.dashboard;

import com.xuelian.edumate.common.BizException;
import com.xuelian.edumate.common.CurrentUser;
import com.xuelian.edumate.common.Sql;
import com.xuelian.edumate.qa.LlmClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 与学生的一对一沟通：与「学业预警」解耦，任何在册学生都可以发消息。
 *
 * <p>预警的联系动作仍然记在 {@code academic_warning} 上，这里只写
 * {@code notification(type='MESSAGE')}，学生端在消息中心看到。
 */
@Service
public class TeacherMessageService {

    private static final Logger log = LoggerFactory.getLogger(TeacherMessageService.class);

    private final Sql sql;
    private final LlmClient llm;

    public TeacherMessageService(Sql sql, LlmClient llm) {
        this.sql = sql;
        this.llm = llm;
    }

    /** 教师名下班级的学生名册，附带掌握度、作答量、未解除预警与最近沟通时间。 */
    public Map<String, Object> students(List<Long> classIds, Long classId, String keyword, int page, int size) {
        if (classIds == null || classIds.isEmpty()) {
            return page(List.of(), 0, page, size);
        }
        List<Long> scope = classId == null ? classIds : (classIds.contains(classId) ? List.of(classId) : List.of());
        if (scope.isEmpty()) {
            return page(List.of(), 0, page, size);
        }
        StringBuilder in = new StringBuilder();
        List<Object> args = new ArrayList<>();
        for (int i = 0; i < scope.size(); i++) {
            in.append(i == 0 ? "?" : ",?");
            args.add(scope.get(i));
        }
        String where = " WHERE s.class_id IN (" + in + ")";
        String kw = keyword == null ? "" : keyword.trim();
        if (!kw.isEmpty()) {
            where += " AND (s.student_no LIKE ? OR s.name LIKE ?)";
            args.add("%" + kw + "%");
            args.add("%" + kw + "%");
        }
        String base = """
                SELECT s.id, s.student_no, s.name, s.class_id, c.name AS class_name,
                       (SELECT ROUND(AVG(m.score), 3) FROM mastery m WHERE m.student_id = s.id) AS avg_mastery,
                       (SELECT COUNT(*) FROM answer_record a WHERE a.student_id = s.id) AS answers,
                       (SELECT COUNT(*) FROM academic_warning w
                         WHERE w.student_id = s.id AND w.status <> 'RESOLVED') AS open_warnings,
                       (SELECT MAX(n.created_at) FROM notification n
                         WHERE n.user_id = s.user_id AND n.type IN ('MESSAGE', 'WARNING')) AS last_message_at
                FROM student s
                JOIN clazz c ON c.id = s.class_id
                """ + where;
        long total = sql.count("SELECT COUNT(*) FROM (" + base + ") t", args.toArray());
        int safeSize = Math.max(1, Math.min(size, 100));
        int offset = (Math.max(1, page) - 1) * safeSize;
        List<Object> paged = new ArrayList<>(args);
        paged.add(safeSize);
        paged.add(offset);
        List<Map<String, Object>> rows = sql.rows(base + " ORDER BY s.class_id, s.student_no LIMIT ? OFFSET ?",
                paged.toArray());
        List<Map<String, Object>> items = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("studentId", Sql.asLong(row.get("id"), 0));
            item.put("studentNo", row.get("studentNo"));
            item.put("name", row.get("name"));
            item.put("classId", Sql.asLong(row.get("classId"), 0));
            item.put("className", row.get("className"));
            item.put("avgMastery", Sql.asDouble(row.get("avgMastery"), 0));
            item.put("answers", Sql.asLong(row.get("answers"), 0));
            item.put("openWarnings", Sql.asLong(row.get("openWarnings"), 0));
            item.put("lastMessageAt", row.get("lastMessageAt"));
            items.add(item);
        }
        return page(items, total, page, size);
    }

    /** 一键起草给某位学生的消息（不一定有预警）：结合掌握度、近 7 天作答与薄弱知识点。 */
    public Map<String, Object> draft(List<Long> classIds, long studentId) {
        Map<String, Object> student = requireStudent(classIds, studentId);
        String name = str(student.get("name"), "同学");
        String klass = str(student.get("className"), "本班");
        Map<String, Object> avg = sql.row(
                "SELECT ROUND(AVG(score), 3) AS avg_score, COUNT(*) AS kp_count FROM mastery WHERE student_id = ?",
                studentId);
        double avgScore = avg == null ? 0 : Sql.asDouble(avg.get("avgScore"), 0);
        long kpCount = avg == null ? 0 : Sql.asLong(avg.get("kpCount"), 0);
        long weekAnswers = sql.count("""
                SELECT COUNT(*) FROM answer_record WHERE student_id = ? AND submitted_at >= ?
                """, studentId, LocalDateTime.now().minusDays(7));
        List<Map<String, Object>> weak = sql.rows("""
                SELECT kp.name FROM mastery m JOIN knowledge_point kp ON kp.id = m.kp_id
                WHERE m.student_id = ? ORDER BY m.score ASC LIMIT 2
                """, studentId);
        List<String> weakNames = new ArrayList<>();
        for (Map<String, Object> row : weak) {
            String kp = str(row.get("name"), "");
            if (!kp.isEmpty()) {
                weakNames.add(kp);
            }
        }
        long open = sql.count("""
                SELECT COUNT(*) FROM academic_warning WHERE student_id = ? AND status <> 'RESOLVED'
                """, studentId);
        String teacher = currentName();
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("message", fallback(name, weekAnswers, weakNames, open, teacher));
        data.put("degraded", true);
        data.put("model", null);
        if (!llm.available()) {
            return data;
        }
        String system = """
                你是学生的任课老师，正在给学生发一条一对一的站内消息（不是通知，也不是系统提醒）。
                要求：1) 80~120 字，自然、真诚，像老师本人说话；
                2) 不出现“预警”“系统”“数据”“算法”“掌握度分数”等字眼；
                3) 结合学生最近的练习情况给一句具体的建议或鼓励，至少提到一个知识点或一道题；
                4) 结尾留一句让学生方便回复的话；
                5) 只输出消息正文，不要标题、引号或序号。""";
        StringBuilder user = new StringBuilder();
        user.append("学生：").append(name).append("（班级 ").append(klass).append("）\n");
        if (kpCount > 0) {
            user.append("已学习知识点 ").append(kpCount).append(" 个，平均掌握程度约 ")
                    .append(Math.round(avgScore * 100)).append("%\n");
        } else {
            user.append("还没有做过练习\n");
        }
        user.append("近 7 天完成练习 ").append(weekAnswers).append(" 题\n");
        if (!weakNames.isEmpty()) {
            user.append("相对薄弱的点：").append(String.join("、", weakNames)).append("\n");
        }
        if (open > 0) {
            user.append("注意：这位学生当前有一条待处理的学习提醒，语气要更关心一些\n");
        }
        user.append("你的署名：").append(teacher);
        try {
            String cleaned = clean(llm.chat(system, user.toString(), 400));
            if (!cleaned.isEmpty()) {
                data.put("message", cleaned);
                data.put("degraded", false);
                data.put("model", llm.model());
            }
        } catch (RuntimeException e) {
            log.warn("学生消息生成失败，回退模板：{}", e.getMessage());
        }
        return data;
    }

    /** 发送消息给学生（任何学生，不限是否有预警）。 */
    @Transactional
    public Map<String, Object> send(List<Long> classIds, long studentId, String message) {
        Map<String, Object> student = requireStudent(classIds, studentId);
        String text = message == null ? "" : message.trim();
        if (text.isEmpty()) {
            throw new BizException("E-MSG-001", "消息内容不能为空");
        }
        if (text.length() > 500) {
            text = text.substring(0, 500);
        }
        long userId = Sql.asLong(student.get("userId"), 0);
        String teacher = currentName();
        String title = "来自" + (teacher == null || teacher.isBlank() ? "任课老师" : teacher) + "的消息";
        sql.insert("""
                INSERT INTO notification(user_id, title, content, type, read_flag, created_at)
                VALUES (?,?,?, 'MESSAGE', 0, ?)
                """, userId, title, text + "\n——" + (teacher == null || teacher.isBlank() ? "任课老师" : teacher),
                LocalDateTime.now());
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("success", true);
        data.put("studentId", studentId);
        data.put("notified", userId > 0);
        return data;
    }

    private Map<String, Object> requireStudent(List<Long> classIds, long studentId) {
        Map<String, Object> student = sql.row("""
                SELECT s.id, s.user_id, s.student_no, s.name, s.class_id, c.name AS class_name
                FROM student s JOIN clazz c ON c.id = s.class_id WHERE s.id = ?
                """, studentId);
        if (student == null) {
            throw BizException.notFound("E-MSG-002", "学生不存在");
        }
        long classId = Sql.asLong(student.get("classId"), 0);
        if (classIds == null || !classIds.contains(classId)) {
            throw BizException.forbidden("无权给该学生发消息");
        }
        return student;
    }

    private String fallback(String name, long weekAnswers, List<String> weak, long open, String teacher) {
        String sign = teacher == null || teacher.isBlank() ? "任课老师" : teacher;
        if (weekAnswers == 0) {
            return name + "你好，最近一周没看到你完成练习，是不是时间安排上遇到了困难？"
                    + "今天先挑 1~2 道基础题做做看，做完回我一条消息，我帮你看看哪里卡住。" + sign;
        }
        String tail = weak.isEmpty() ? "继续保持这个状态，有卡住的地方随时回我。" : "这两天可以把「" + weak.get(0) + "」的错题再过一遍。";
        String care = open > 0 ? "最近你的学习节奏我有点担心，" : "";
        return name + "你好，" + care + "看到你最近练了 " + weekAnswers + " 题，" + tail
                + "做完回我一条消息就好。" + sign;
    }

    /** 去掉模型偶尔加的引号、「消息：」前缀，并截断过长内容。 */
    private String clean(String raw) {
        if (raw == null) {
            return "";
        }
        String text = raw.trim().replaceAll("^[\"“”'‘’]+|[\"“”'‘’]+$", "").trim();
        text = text.replaceFirst("^(消息|内容|站内消息)[:：]\\s*", "").trim();
        return text.length() > 300 ? text.substring(0, 300) : text;
    }

    private String currentName() {
        try {
            return CurrentUser.require().name();
        } catch (RuntimeException e) {
            return "任课老师";
        }
    }

    private String str(Object value, String fallback) {
        String text = value == null ? "" : String.valueOf(value);
        return text.isBlank() ? fallback : text;
    }

    private Map<String, Object> page(List<Map<String, Object>> items, long total, int page, int size) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("items", items);
        data.put("total", total);
        data.put("page", page);
        data.put("size", size);
        return data;
    }
}
