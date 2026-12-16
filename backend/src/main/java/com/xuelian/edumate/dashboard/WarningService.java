package com.xuelian.edumate.dashboard;

import com.xuelian.edumate.common.BizException;
import com.xuelian.edumate.common.CurrentUser;
import com.xuelian.edumate.common.PageResult;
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
 * 学情预警（FR-T-04）：规则触发、去重、状态流转、通知与导出。
 *
 * <p>规则口径：掌握度阈值与未交作业次数都来自 warning_rule 表；规则保存后再次生成会
 * <b>重算</b>未解除的预警（触发条件变化时更新等级与原因，条件消失时自动解除），
 * 而不是像旧实现那样遇到未解除预警就直接跳过。
 */
@Service
public class WarningService {

    private static final Logger log = LoggerFactory.getLogger(WarningService.class);

    /**
     * 预警状态机（只保留三步）：PENDING 未联系 → CONTACTED 已联系 → RESOLVED 已解除。
     *
     * <p>「未联系」是记录刚生成或重算后仍不达标的自然状态；老师点「发消息并标记已联系」
     * 后进入 CONTACTED；学生掌握度回到阈值以上时由系统自动置为 RESOLVED，无需人工点解除。
     */
    private static final List<String> STATUSES = List.of("PENDING", "CONTACTED", "RESOLVED");

    private final Sql sql;
    private final LlmClient llm;

    public WarningService(Sql sql, LlmClient llm) {
        this.sql = sql;
        this.llm = llm;
    }

    public Map<String, Object> rule(long classId) {
        Map<String, Object> row = sql.row("SELECT * FROM warning_rule WHERE class_id = ?", classId);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("classId", classId);
        data.put("masteryThreshold", row == null ? 0.4 : Sql.asDouble(row.get("masteryThreshold"), 0.4));
        data.put("missingHomeworkCount", row == null ? 2 : Sql.asLong(row.get("missingHomeworkCount"), 2));
        data.put("consecutiveMisses", data.get("missingHomeworkCount"));
        data.put("autoGenerate", row == null || Sql.asLong(row.get("autoGenerate"), 1) != 0);
        data.put("updatedAt", row == null ? null : row.get("updatedAt"));
        return data;
    }

    public Map<String, Object> saveRule(long classId, double masteryThreshold, int missingHomeworkCount,
                                        Boolean autoGenerate) {
        if (masteryThreshold <= 0 || masteryThreshold >= 1) {
            throw BizException.badRequest("E-WARN-001", "掌握度阈值需在 0-1 之间");
        }
        if (missingHomeworkCount < 0 || missingHomeworkCount > 20) {
            throw BizException.badRequest("E-WARN-002", "未交作业次数阈值需在 0-20 之间");
        }
        boolean auto = autoGenerate == null || autoGenerate;
        Map<String, Object> existing = sql.row("SELECT id FROM warning_rule WHERE class_id = ?", classId);
        if (existing == null) {
            sql.update("""
                    INSERT INTO warning_rule(class_id, mastery_threshold, missing_homework_count, auto_generate, updated_at)
                    VALUES (?,?,?,?,?)
                    """, classId, masteryThreshold, missingHomeworkCount, auto ? 1 : 0, LocalDateTime.now());
        } else {
            sql.update("""
                    UPDATE warning_rule SET mastery_threshold = ?, missing_homework_count = ?, auto_generate = ?, updated_at = ?
                    WHERE class_id = ?
                    """, masteryThreshold, missingHomeworkCount, auto ? 1 : 0, LocalDateTime.now(), classId);
        }
        return rule(classId);
    }

    @Transactional
    public Map<String, Object> generate(List<Long> classIds) {
        int created = 0;
        int updated = 0;
        int resolved = 0;
        int skipped = 0;
        int scanned = 0;
        for (Long classId : classIds) {
            Map<String, Object> rule = rule(classId);
            double threshold = Sql.asDouble(rule.get("masteryThreshold"), 0.4);
            int missingThreshold = (int) Sql.asLong(rule.get("missingHomeworkCount"), 2);
            String courseName = sql.scalar("""
                    SELECT co.name FROM clazz c JOIN course co ON co.id = c.course_id WHERE c.id = ?
                    """, String.class, classId);
            for (Map<String, Object> student : sql.rows("""
                    SELECT s.id, s.user_id FROM student s
                    WHERE s.class_id = ?
                    ORDER BY s.id
                    """, classId)) {
                scanned++;
                long studentId = Sql.asLong(student.get("id"), 0);
                Map<String, Object> evaluation = evaluate(classId, studentId, threshold, missingThreshold);
                Outcome outcome = settle(classId, studentId, Sql.asLong(student.get("user_id"), 0),
                        (String) evaluation.get("level"), (String) evaluation.get("reason"), courseName);
                created += outcome.created();
                updated += outcome.updated();
                resolved += outcome.resolved();
                skipped += outcome.skipped();
            }
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("scanned", scanned);
        data.put("created", created);
        data.put("updated", updated);
        data.put("resolved", resolved);
        data.put("skipped", skipped);
        return data;
    }

    /** 开启了「自动生成」的班级（定时任务与 ETL 只处理这些班级）。 */
    public List<Long> autoClassIds() {
        return sql.rows("""
                SELECT c.id FROM clazz c
                LEFT JOIN warning_rule r ON r.class_id = c.id
                WHERE COALESCE(r.auto_generate, 1) = 1
                ORDER BY c.id
                """).stream().map(r -> Sql.asLong(r.get("id"), 0)).filter(id -> id > 0).toList();
    }

    /**
     * 按班级规则评估单个学生：返回 level 与 reason，reason 为 null 表示当前不触发预警。
     */
    private Map<String, Object> evaluate(long classId, long studentId, double threshold, int missingThreshold) {
        Map<String, Object> avgRow = sql.row("""
                SELECT AVG(m.score) AS avg_score FROM mastery m JOIN knowledge_point k ON k.id = m.kp_id
                WHERE m.student_id = ? AND k.course_id = (SELECT course_id FROM clazz WHERE id = ?)
                """, studentId, classId);
        Double avg = avgRow == null || avgRow.get("avgScore") == null
                ? null : Sql.asDouble(avgRow.get("avgScore"), 0);
        long missing = sql.count("""
                SELECT COUNT(*) FROM assignment a
                WHERE a.class_id = ? AND a.due_at < ?
                  AND NOT EXISTS (SELECT 1 FROM submission s WHERE s.assignment_id = a.id
                                  AND s.student_id = ? AND s.status IN ('SUBMITTED','GRADED'))
                """, classId, LocalDateTime.now(), studentId);
        String reason = null;
        String level = null;
        double highLine = Math.max(0.15, threshold - 0.1);
        if (avg != null && avg < highLine) {
            level = "HIGH";
            reason = "平均掌握度 " + fmt(avg) + "，低于高风险线 " + fmt(highLine) + "，存在明显掉队风险";
        } else if (avg != null && avg < threshold) {
            level = "MEDIUM";
            reason = "平均掌握度 " + fmt(avg) + "，低于预警阈值 " + fmt(threshold);
        }
        if (missing >= Math.max(1, missingThreshold)) {
            String missingReason = "已连续 " + missing + " 次作业未提交";
            if (level == null) {
                level = "LOW";
                reason = missingReason + "，掌握度未低于阈值，仅按作业欠交判定";
            } else {
                reason = reason + "；" + missingReason;
            }
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("level", level);
        data.put("reason", reason);
        return data;
    }

    /**
     * 把一次评估结果落到 academic_warning：达标自动解除、触发且未解除则更新、没有记录则新建。
     *
     * <p>已经「已联系」的记录只更新等级与原因，不会被重算打回「未联系」；
     * 只有等级/原因确实变化时才写入，避免每次重算刷屏。若同一学生近期被人工解除且
     * 触发原因完全没变（7 天内），不会重新生成，尊重老师「已处理」的判断。
     */
    private Outcome settle(long classId, long studentId, long userId, String level, String reason, String courseName) {
        Map<String, Object> open = sql.row("""
                SELECT id, level, reason, status, note FROM academic_warning
                WHERE student_id = ? AND class_id = ? AND status <> 'RESOLVED'
                ORDER BY created_at DESC LIMIT 1
                """, studentId, classId);
        LocalDateTime now = LocalDateTime.now();
        if (reason == null) {
            if (open == null) {
                return new Outcome(0, 0, 0, 0);
            }
            String previous = String.valueOf(open.get("note") == null ? "" : open.get("note")).trim();
            String autoNote = "系统自动解除：已不满足当前预警规则";
            String note = previous.isEmpty()
                    ? autoNote
                    : previous + " / " + autoNote;
            sql.update("""
                    UPDATE academic_warning SET status = 'RESOLVED', handled_at = ?, note = ? WHERE id = ?
                    """, now, note.length() > 240 ? note.substring(0, 240) : note, open.get("id"));
            return new Outcome(0, 0, 1, 0);
        }
        String fullReason = reason + "（课程《" + (courseName == null ? "本课程" : courseName) + "》）";
        if (open != null) {
            boolean changed = !String.valueOf(open.get("level")).equals(level)
                    || !String.valueOf(open.get("reason")).equals(fullReason);
            if (!changed) {
                return new Outcome(0, 0, 0, 0);
            }
            // 保留处理状态（已联系的不会被重算打回未联系），只刷新等级与原因
            sql.update("""
                    UPDATE academic_warning SET level = ?, reason = ? WHERE id = ?
                    """, level, fullReason, open.get("id"));
            return new Outcome(0, 1, 0, 0);
        }
        Map<String, Object> resolvedRow = sql.row("""
                SELECT id, reason, handled_at FROM academic_warning
                WHERE student_id = ? AND class_id = ? AND status = 'RESOLVED'
                ORDER BY handled_at DESC, id DESC LIMIT 1
                """, studentId, classId);
        if (resolvedRow != null && resolvedRow.get("handledAt") != null) {
            LocalDateTime handledAt = asTime(resolvedRow.get("handledAt"));
            boolean recent = handledAt != null && handledAt.isAfter(now.minusDays(7));
            boolean sameReason = fullReason.equals(String.valueOf(resolvedRow.get("reason")));
            if (recent && sameReason) {
                return new Outcome(0, 0, 0, 1);
            }
        }
        sql.insert("""
                INSERT INTO academic_warning(student_id, class_id, level, reason, status, created_at)
                VALUES (?,?,?,?, 'PENDING', ?)
                """, studentId, classId, level, fullReason, now);
        if (userId > 0) {
            sql.insert("""
                    INSERT INTO notification(user_id, title, content, type, read_flag, created_at)
                    VALUES (?,?,?, 'WARNING', 0, ?)
                    """, userId, "学情预警提醒",
                    "系统检测到你的学习状态需要关注：" + fullReason + "。建议前往学习路径完成巩固练习。",
                    now);
        }
        return new Outcome(1, 0, 0, 0);
    }

    /** 单次评估的结果计数，供 generate 汇总。 */
    private record Outcome(int created, int updated, int resolved, int skipped) {
    }

    /**
     * 学生作答后按班级规则即时复核：掌握度回到阈值以上则自动解除预警。
     *
     * <p>由 {@code AnswerService#submit} 在掌握度重算后调用，返回本次变化，方便日志排查。
     */
    @Transactional
    public Map<String, Object> recheckStudent(long studentId) {
        Map<String, Object> student = sql.row("SELECT id, user_id, class_id FROM student WHERE id = ?", studentId);
        if (student == null) {
            return Map.of("checked", 0);
        }
        long classId = Sql.asLong(student.get("classId"), 0);
        long userId = Sql.asLong(student.get("userId"), 0);
        Map<String, Object> rule = rule(classId);
        double threshold = Sql.asDouble(rule.get("masteryThreshold"), 0.4);
        int missingThreshold = (int) Sql.asLong(rule.get("missingHomeworkCount"), 2);
        String courseName = sql.scalar("""
                SELECT co.name FROM clazz c JOIN course co ON co.id = c.course_id WHERE c.id = ?
                """, String.class, classId);
        Map<String, Object> evaluation = evaluate(classId, studentId, threshold, missingThreshold);
        Outcome outcome = settle(classId, studentId, userId,
                (String) evaluation.get("level"), (String) evaluation.get("reason"), courseName);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("checked", 1);
        data.put("created", outcome.created());
        data.put("updated", outcome.updated());
        data.put("resolved", outcome.resolved());
        data.put("skipped", outcome.skipped());
        data.put("triggered", evaluation.get("reason") != null);
        return data;
    }

    /**
     * 老师「发消息并标记已联系」：给该学生写一条站内通知，并把预警置为 CONTACTED。
     *
     * <p>学生端在「消息中心」看到老师留言，按建议完成练习；掌握度达标后由
     * {@link #recheckStudent(long)} 自动解除，不需要老师再点一次。
     */
    @Transactional
    public Map<String, Object> contact(List<Long> classIds, long warningId, String message) {
        Map<String, Object> row = sql.row("SELECT * FROM academic_warning WHERE id = ?", warningId);
        if (row == null) {
            throw BizException.notFound("E-WARN-004", "预警记录不存在");
        }
        long classId = Sql.asLong(row.get("classId"), 0);
        if (!classIds.contains(classId)) {
            throw BizException.forbidden("无权处理该班级预警");
        }
        if ("RESOLVED".equals(String.valueOf(row.get("status")))) {
            throw BizException.badRequest("E-WARN-005", "该预警已解除，无需再联系");
        }
        String text = message == null ? "" : message.trim();
        if (text.isEmpty()) {
            throw BizException.badRequest("E-WARN-006", "请填写要发送给学生的消息");
        }
        if (text.length() > 300) {
            text = text.substring(0, 300);
        }
        CurrentUser.User user = CurrentUser.require();
        long userId = Sql.asLong(row.get("studentId"), 0);
        Map<String, Object> student = sql.row("SELECT user_id FROM student WHERE id = ?", userId);
        long targetUser = student == null ? 0 : Sql.asLong(student.get("userId"), 0);
        if (targetUser > 0) {
            sql.insert("""
                    INSERT INTO notification(user_id, title, content, type, read_flag, created_at)
                    VALUES (?,?,?, 'WARNING', 0, ?)
                    """, targetUser, "老师给你的一条学习提醒",
                    text + "（" + (user.name() == null ? "任课老师" : user.name()) + "）", LocalDateTime.now());
        }
        sql.update("""
                UPDATE academic_warning SET status = 'CONTACTED', handled_by = ?, handled_at = ?, note = ?
                WHERE id = ?
                """, user.id(), LocalDateTime.now(), text, warningId);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("success", true);
        data.put("status", "CONTACTED");
        data.put("notified", targetUser > 0);
        return data;
    }

    /**
     * 一键生成给学生看的学习提醒：把预警原因交给大模型改写成一段平和、可执行的消息。
     *
     * <p>模型不可用或调用失败时退回固定模板（{@code degraded=true}），保证老师点一下总有内容可改。
     */
    public Map<String, Object> draftMessage(List<Long> classIds, long warningId) {
        Map<String, Object> row = sql.row("""
                SELECT w.id, w.class_id, w.level, w.reason, w.status,
                       s.student_no, u.name AS student_name, c.name AS class_name, co.name AS course_name
                FROM academic_warning w
                JOIN student s ON s.id = w.student_id
                JOIN app_user u ON u.id = s.user_id
                JOIN clazz c ON c.id = w.class_id
                LEFT JOIN course co ON co.id = c.course_id
                WHERE w.id = ?
                """, warningId);
        if (row == null) {
            throw BizException.notFound("E-WARN-004", "预警记录不存在");
        }
        long classId = Sql.asLong(row.get("classId"), 0);
        if (!classIds.contains(classId)) {
            throw BizException.forbidden("无权处理该班级预警");
        }
        String studentName = str(row.get("studentName"), "同学");
        String className = str(row.get("className"), "本班");
        String courseName = str(row.get("courseName"), "本课程");
        String reason = str(row.get("reason"), "");
        String teacher = CurrentUser.require().name();
        String fallback = fallbackMessage(studentName, courseName, reason, teacher);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("message", fallback);
        data.put("degraded", true);
        data.put("model", null);
        if (!llm.available()) {
            return data;
        }
        String system = """
                你是一位负责的任课老师，正在给一名学习状态需要关注的学生写一条站内消息。
                要求：1) 80~140 字，口语化；2) 语气平和、具体，不指责、不上纲上线；
                3) 不出现“预警”“系统”“数据”“算法”“掌握度”等字眼；
                4) 给出 1~2 个今天就能完成的具体动作；
                5) 结尾请学生做完后回一条消息；
                6) 只输出消息正文，不要标题、引号、序号或解释。""";
        String user = "学生：" + studentName + "（学号 " + str(row.get("studentNo"), "—")
                + "，班级 " + className + "，课程《" + courseName + "》）\n"
                + "最近的学业情况：" + (reason.isEmpty() ? "最近练习完成得不太理想" : reason) + "\n"
                + "你的署名：" + (teacher == null || teacher.isBlank() ? "任课老师" : teacher);
        try {
            String cleaned = cleanMessage(llm.chat(system, user, 400));
            if (!cleaned.isEmpty()) {
                data.put("message", cleaned);
                data.put("degraded", false);
                data.put("model", llm.model());
            }
        } catch (RuntimeException e) {
            log.warn("预警消息生成失败，回退模板：{}", e.getMessage());
        }
        return data;
    }

    private String fallbackMessage(String studentName, String courseName, String reason, String teacher) {
        String hint;
        if (reason.contains("作业")) {
            hint = "最近几次作业还没有交，可能是节奏没跟上";
        } else if (reason.contains("掌握度")) {
            hint = "《" + courseName + "》里有几个知识点还需要再巩固一下";
        } else {
            hint = "最近的学习状态还需要再提一提";
        }
        String sign = teacher == null || teacher.isBlank() ? "任课老师" : teacher;
        return studentName + "你好，我是" + sign + "。" + hint
                + "，建议今天先挑 2~3 道基础题做一遍，把错题重做并对照解析看一遍；"
                + "完成后回我一条消息，我再根据你的情况给你补一份练习。";
    }

    /** 去掉模型偶尔加的引号、「消息：」前缀和多余空行。 */
    private String cleanMessage(String raw) {
        if (raw == null) {
            return "";
        }
        String text = raw.trim();
        text = text.replaceAll("^[\"“”'‘’]+|[\"“”'‘’]+$", "").trim();
        text = text.replaceFirst("^(消息|内容|短信|站内消息)[:：]\\s*", "").trim();
        return text.length() > 300 ? text.substring(0, 300) : text;
    }

    private String str(Object value, String fallback) {
        String text = value == null ? "" : String.valueOf(value);
        return text.isBlank() ? fallback : text;
    }

    public PageResult list(List<Long> classIds, Long classId, String level, String status, int page, int size) {
        List<Long> scope = classId != null ? List.of(classId) : classIds;
        if (scope.isEmpty()) {
            return PageResult.empty(page, size);
        }
        StringBuilder where = new StringBuilder(" WHERE w.class_id IN (")
                .append(String.join(",", scope.stream().map(x -> "?").toList())).append(')');
        List<Object> args = new ArrayList<>(scope);
        if (level != null && !level.isBlank()) {
            where.append(" AND w.level = ?");
            args.add(level);
        }
        if (status != null && !status.isBlank()) {
            String canonical = canonicalStatus(status);
            if ("OPEN".equals(canonical) || "UNRESOLVED".equals(canonical) || "ACTIVE".equals(canonical)) {
                where.append(" AND w.status <> 'RESOLVED'");
            } else {
                where.append(" AND w.status = ?");
                args.add(canonical);
            }
        }
        return sql.page("""
                SELECT w.id, w.student_id, s.student_no, u.name AS student_name, w.class_id, c.name AS class_name,
                       w.level, w.reason, w.status, w.handled_at, w.note, w.created_at
                FROM academic_warning w JOIN student s ON s.id = w.student_id JOIN app_user u ON u.id = s.user_id
                JOIN clazz c ON c.id = w.class_id
                """ + where
                        + " ORDER BY CASE w.status WHEN 'PENDING' THEN 0 WHEN 'CONTACTED' THEN 1 ELSE 2 END,"
                        + " w.created_at DESC, w.id DESC",
                "SELECT COUNT(*) FROM academic_warning w" + where,
                page, size, args.toArray());
    }

    public Map<String, Object> stats(List<Long> classIds) {
        return stats(classIds, null);
    }

    /** 统计口径：只数 PENDING（按等级分桶）+ 已解除；传 classId 时只看该班。 */
    public Map<String, Object> stats(List<Long> classIds, Long classId) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("pending", 0);
        data.put("contacted", 0);
        data.put("high", 0);
        data.put("medium", 0);
        data.put("low", 0);
        data.put("resolved", 0);
        List<Long> scope = classId != null ? List.of(classId) : classIds;
        if (scope.isEmpty() || !classIds.containsAll(scope)) {
            return data;
        }
        String in = String.join(",", scope.stream().map(x -> "?").toList());
        for (Map<String, Object> row : sql.rows(
                "SELECT status, level, COUNT(*) AS cnt FROM academic_warning"
                        + " WHERE status <> 'RESOLVED' AND class_id IN (" + in + ") GROUP BY status, level",
                scope.toArray())) {
            long count = Sql.asLong(row.get("cnt"), 0);
            String status = String.valueOf(row.get("status"));
            data.put("PENDING".equals(status) ? "pending" : "contacted",
                    Sql.asLong(data.get("PENDING".equals(status) ? "pending" : "contacted"), 0) + count);
            switch (String.valueOf(row.get("level"))) {
                case "HIGH" -> data.put("high", Sql.asLong(data.get("high"), 0) + count);
                case "MEDIUM" -> data.put("medium", Sql.asLong(data.get("medium"), 0) + count);
                default -> data.put("low", Sql.asLong(data.get("low"), 0) + count);
            }
        }
        data.put("resolved", sql.count(
                "SELECT COUNT(*) FROM academic_warning WHERE status = 'RESOLVED' AND class_id IN (" + in + ")",
                scope.toArray()));
        return data;
    }

    public Map<String, Object> updateStatus(List<Long> classIds, long warningId, String status, String note) {
        String canonical = canonicalStatus(status);
        if (!STATUSES.contains(canonical)) {
            throw BizException.badRequest("E-WARN-003", "预警状态非法：" + status);
        }
        Map<String, Object> row = sql.row("SELECT * FROM academic_warning WHERE id = ?", warningId);
        if (row == null) {
            throw BizException.notFound("E-WARN-004", "预警记录不存在");
        }
        if (!classIds.contains(Sql.asLong(row.get("classId"), 0))) {
            throw BizException.forbidden("无权处理该班级预警");
        }
        CurrentUser.User user = CurrentUser.require();
        sql.update("""
                UPDATE academic_warning SET status = ?, handled_by = ?, handled_at = ?, note = ? WHERE id = ?
                """, canonical, user.id(), LocalDateTime.now(), note == null ? "" : note, warningId);
        return Map.of("success", true, "status", canonical);
    }

    public List<Map<String, Object>> exportRows(List<Long> classIds, Long classId, String status) {
        if (classIds.isEmpty()) {
            return List.of();
        }
        List<Long> scope = classId != null ? List.of(classId) : classIds;
        String in = String.join(",", scope.stream().map(x -> "?").toList());
        List<Object> args = new ArrayList<>(scope);
        String where = " WHERE w.class_id IN (" + in + ")";
        if (status != null && !status.isBlank()) {
            where += " AND w.status = ?";
            args.add(canonicalStatus(status));
        }
        List<Map<String, Object>> rows = new ArrayList<>(sql.rows("""
                SELECT w.id, s.student_no, u.name AS student_name, c.name AS class_name, w.level, w.reason,
                       w.status, w.created_at
                FROM academic_warning w JOIN student s ON s.id = w.student_id JOIN app_user u ON u.id = s.user_id
                JOIN clazz c ON c.id = w.class_id
                """ + where + " ORDER BY w.created_at DESC", args.toArray()));
        rows.forEach(r -> {
            r.put("level", switch (String.valueOf(r.get("level"))) {
                case "HIGH" -> "高";
                case "MEDIUM" -> "中";
                default -> "低";
            });
            r.put("status", switch (String.valueOf(r.get("status"))) {
                case "PENDING" -> "未联系";
                case "CONTACTED" -> "已联系";
                default -> "已解除";
            });
        });
        return rows;
    }

    /** 兼容历史数据里的 FOLLOWED / FOLLOWING，统一落到 CONTACTED。 */
    private String canonicalStatus(String status) {
        if (status == null) {
            return null;
        }
        String s = status.trim().toUpperCase();
        return "FOLLOWED".equals(s) || "FOLLOWING".equals(s) ? "CONTACTED" : s;
    }

    /** 兼容 H2 / MySQL 返回的时间类型差异。 */
    private LocalDateTime asTime(Object value) {
        if (value instanceof LocalDateTime time) {
            return time;
        }
        if (value instanceof java.sql.Timestamp timestamp) {
            return timestamp.toLocalDateTime();
        }
        if (value instanceof java.util.Date date) {
            return date.toInstant().atZone(java.time.ZoneId.systemDefault()).toLocalDateTime();
        }
        return null;
    }

    private String fmt(double v) {
        return String.format("%.2f", v);
    }
}
