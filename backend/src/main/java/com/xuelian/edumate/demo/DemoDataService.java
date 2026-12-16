package com.xuelian.edumate.demo;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.xuelian.edumate.analysis.MasteryService;
import com.xuelian.edumate.analysis.RecommendService;
import com.xuelian.edumate.common.Sql;
import com.xuelian.edumate.dashboard.WarningService;
import com.xuelian.edumate.meta.MetaService;
import org.springframework.core.io.ClassPathResource;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.InputStream;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * 演示数据服务：空库初始化（课程/班级/知识点/题库/知识库/模型版本）+ 学习行为数据生成。
 * 数据完全可复现（固定种子 + 学号哈希），用于答辩演示与前端联调。
 */
@Service
public class DemoDataService {

    private static final String[] SURNAMES = {"王", "李", "张", "刘", "陈", "杨", "黄", "赵", "周", "吴",
            "徐", "孙", "马", "朱", "胡", "郭", "何", "高", "林", "罗"};
    private static final String[] GIVEN_NAMES = {"子涵", "一诺", "浩然", "欣怡", "雨泽", "诗涵", "思远", "梓萱",
            "宇轩", "欣然", "博文", "佳琪", "俊杰", "雨桐", "皓宇", "梦瑶", "泽宇", "若曦", "明轩", "语嫣"};
    private static final String[] ERROR_TAGS = {"CONCEPT", "CALCULATION", "CARELESS", "METHOD"};

    private final Sql sql;
    private final MasteryService mastery;
    private final RecommendService recommend;
    private final WarningService warningService;
    private final BCryptPasswordEncoder encoder;
    private final ObjectMapper mapper = new ObjectMapper();

    public DemoDataService(Sql sql, MasteryService mastery, RecommendService recommend,
                           WarningService warningService, BCryptPasswordEncoder encoder) {
        this.sql = sql;
        this.mastery = mastery;
        this.recommend = recommend;
        this.warningService = warningService;
        this.encoder = encoder;
    }

    public boolean contentExists() {
        return sql.count("SELECT COUNT(*) FROM course") > 0;
    }

    public Map<String, Object> stats() {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("courses", sql.count("SELECT COUNT(*) FROM course"));
        data.put("classes", sql.count("SELECT COUNT(*) FROM clazz"));
        data.put("students", sql.count("SELECT COUNT(*) FROM student"));
        data.put("teachers", sql.count("SELECT COUNT(*) FROM teacher"));
        data.put("knowledgePoints", sql.count("SELECT COUNT(*) FROM knowledge_point"));
        data.put("exercises", sql.count("SELECT COUNT(*) FROM exercise WHERE status <> 'DELETED'"));
        data.put("answers", sql.count("SELECT COUNT(*) FROM answer_record"));
        data.put("kbChunks", sql.count("SELECT COUNT(*) FROM knowledge_base"));
        data.put("assignments", sql.count("SELECT COUNT(*) FROM assignment"));
        data.put("warnings", sql.count("SELECT COUNT(*) FROM academic_warning"));
        return data;
    }

    /** 空库时一次性初始化：内容数据 + 学生 + 行为数据 + 分析结果。 */
    @Transactional
    public Map<String, Object> seedIfEmpty() {
        if (contentExists()) {
            return stats();
        }
        seedContent();
        return seedBehavior(20260901L);
    }

    @Transactional
    public void seedContent() {
        JsonNode root = loadContent();
        LocalDateTime now = LocalDateTime.now();

        // 管理员账号：admin / admin123
        if (sql.row("SELECT id FROM app_user WHERE username = 'admin'") == null) {
            sql.insert("""
                    INSERT INTO app_user(username, password_hash, name, role, status, created_at)
                    VALUES (?,?,?,?, 'ACTIVE', ?)
                    """, "admin", encoder.encode("admin123"), "系统管理员", "ADMIN", now);
        }

        Map<Integer, Long> courseIds = new LinkedHashMap<>();
        JsonNode courses = root.path("courses");
        for (int i = 0; i < courses.size(); i++) {
            JsonNode c = courses.get(i);
            long id = sql.insert("""
                    INSERT INTO course(code, name, term, description, status, created_at)
                    VALUES (?,?,?,?, 'ACTIVE', ?)
                    """, c.path("code").asText(), c.path("name").asText(), c.path("term").asText(""),
                    c.path("description").asText(""), now);
            courseIds.put(i, id);
        }

        String teacherHash = encoder.encode("Teacher@123");
        String studentHash = encoder.encode("Student@123");
        Map<Integer, Long> teacherUserIds = new LinkedHashMap<>();
        Map<Integer, Long> teacherIds = new LinkedHashMap<>();
        JsonNode teachers = root.path("teachers");
        for (int i = 0; i < teachers.size(); i++) {
            JsonNode t = teachers.get(i);
            long userId = sql.insert("""
                    INSERT INTO app_user(username, password_hash, name, role, status, created_at)
                    VALUES (?,?,?,?,'ACTIVE',?)
                    """, t.path("username").asText(), teacherHash, t.path("name").asText(), "TEACHER", now);
            long teacherId = sql.insert("""
                    INSERT INTO teacher(user_id, teacher_no, title, department) VALUES (?,?,?,?)
                    """, userId, t.path("teacherNo").asText(), t.path("title").asText("讲师"),
                    t.path("department").asText("计算机学院"));
            teacherUserIds.put(i, userId);
            teacherIds.put(i, teacherId);
        }

        Map<Integer, Long> classIds = new LinkedHashMap<>();
        Map<Integer, Long> classTeachers = new LinkedHashMap<>();
        Map<Integer, Long> classCourses = new LinkedHashMap<>();
        JsonNode classes = root.path("classes");
        for (int i = 0; i < classes.size(); i++) {
            JsonNode clazz = classes.get(i);
            int courseIdx = clazz.path("courseIdx").asInt();
            int teacherIdx = clazz.path("teacherIdx").asInt();
            long classId = sql.insert("""
                    INSERT INTO clazz(code, name, course_id, grade, teacher_id, created_at)
                    VALUES (?,?,?,?,?,?)
                    """, clazz.path("code").asText(), clazz.path("name").asText(), courseIds.get(courseIdx),
                    clazz.path("grade").asText(""), teacherIds.get(teacherIdx), now);
            classIds.put(i, classId);
            classTeachers.put(i, teacherUserIds.get(teacherIdx));
            classCourses.put(i, courseIds.get(courseIdx));
            sql.update("INSERT INTO class_teacher(class_id, teacher_id) VALUES (?,?)", classId, teacherIds.get(teacherIdx));
        }
        // 演示：CS2401 班额外配置一名辅导教师，验证多教师协作
        if (classIds.containsKey(0) && teacherIds.size() > 1) {
            sql.update("INSERT INTO class_teacher(class_id, teacher_id) VALUES (?,?)",
                    classIds.get(0), teacherIds.get(1));
        }

        Map<String, Map<Integer, Long>> kpIdsByCourseCode = new HashMap<>();
        JsonNode kps = root.path("kps");
        for (JsonNode kp : kps) {
            int courseIdx = kp.path("courseIdx").asInt();
            long courseId = courseIds.get(courseIdx);
            long kpId = sql.insert("""
                    INSERT INTO knowledge_point(course_id, code, name, prev_ids, weight, level, description)
                    VALUES (?,?,?,?,?,?,?)
                    """, courseId, kp.path("code").asText(), kp.path("name").asText(), "",
                    kp.path("weight").asDouble(1.0), kp.path("level").asInt(1),
                    kp.path("description").asText(""));
            kpIdsByCourseCode.computeIfAbsent(kp.path("code").asText(), k -> new HashMap<>()).put(courseIdx, kpId);
        }
        // 回填前驱知识点 ID
        for (JsonNode kp : kps) {
            String code = kp.path("code").asText();
            int courseIdx = kp.path("courseIdx").asInt();
            Set<String> prev = new LinkedHashSet<>();
            for (JsonNode p : kp.path("prevIds")) {
                Long prevId = kpIdsByCourseCode.getOrDefault(p.asText(), Map.of()).get(courseIdx);
                if (prevId != null) {
                    prev.add(String.valueOf(prevId));
                }
            }
            if (!prev.isEmpty()) {
                sql.update("UPDATE knowledge_point SET prev_ids = ? WHERE id = ?",
                        String.join(",", prev), kpIdsByCourseCode.get(code).get(courseIdx));
            }
        }

        Map<Integer, Integer> classCourseIdx = new HashMap<>();
        JsonNode classNodes = root.path("classes");
        for (int i = 0; i < classNodes.size(); i++) {
            classCourseIdx.put(i, classNodes.get(i).path("courseIdx").asInt());
        }

        Map<Long, List<Long>> exerciseIdsByCourse = new LinkedHashMap<>();
        JsonNode exercises = root.path("exercises");
        for (JsonNode ex : exercises) {
            int courseIdx = ex.path("courseIdx").asInt();
            List<String> kpIds = new ArrayList<>();
            for (JsonNode code : ex.path("kpIds")) {
                Long kpId = kpIdsByCourseCode.getOrDefault(code.asText(), Map.of()).get(courseIdx);
                if (kpId != null) {
                    kpIds.add(String.valueOf(kpId));
                }
            }
            List<Map<String, Object>> options = new ArrayList<>();
            for (JsonNode option : ex.path("options")) {
                options.add(parseOption(option.asText()));
            }
            String stem = ex.path("stem").asText();
            String title = ex.path("title").asText();
            long id = sql.insert("""
                    INSERT INTO exercise(course_id, kp_ids, type, title, stem, options_json, answer, solution,
                                         difficulty, source, status, created_at)
                    VALUES (?,?,?,?,?,?,?,?,?, 'SEED', 'PUBLISHED', ?)
                    """, courseIds.get(courseIdx), String.join(",", kpIds), ex.path("type").asText(),
                    title.isBlank() ? stem.substring(0, Math.min(24, stem.length())) : title, stem,
                    options.isEmpty() ? null : json(options), ex.path("answer").asText(),
                    ex.path("solution").asText(""), ex.path("difficulty").asDouble(0.5), now);
            exerciseIdsByCourse.computeIfAbsent(courseIds.get(courseIdx), k -> new ArrayList<>()).add(id);
        }

        JsonNode kb = root.path("kb");
        Map<Long, Integer> chunkNo = new HashMap<>();
        for (JsonNode doc : kb) {
            long courseId = courseIds.get(doc.path("courseIdx").asInt());
            String title = doc.path("title").asText();
            for (String piece : splitChunks(doc.path("content").asText())) {
                int no = chunkNo.merge(courseId, 1, Integer::sum);
                sql.insert("""
                        INSERT INTO knowledge_base(course_id, title, chunk_no, content, tokens, source, created_at)
                        VALUES (?,?,?,?,?, 'SEED', ?)
                        """, courseId, title, no, piece, piece.length() / 2, now);
            }
        }

        JsonNode assignments = root.path("assignments");
        for (JsonNode a : assignments) {
            int classIdx = a.path("classIdx").asInt();
            long classId = classIds.get(classIdx);
            long courseId = classCourses.get(classIdx);
            Set<String> kpCodes = new LinkedHashSet<>();
            a.path("kps").forEach(n -> kpCodes.add(n.asText()));
            List<Long> courseKpIds = new ArrayList<>();
            for (String code : kpCodes) {
                Long kpId = kpIdsByCourseCode.getOrDefault(code, Map.of()).get(classCourseIdx.get(classIdx));
                if (kpId != null) {
                    courseKpIds.add(kpId);
                }
            }
            List<String> exerciseIds = new ArrayList<>();
            List<Map<String, Object>> matched = sql.rows("""
                    SELECT e.id, e.kp_ids FROM exercise e WHERE e.course_id = ? AND e.status = 'PUBLISHED'
                    ORDER BY e.id
                    """, courseId);
            int count = a.path("count").asInt(5);
            for (Map<String, Object> row : matched) {
                if (exerciseIds.size() >= count) {
                    break;
                }
                String kpIdsText = String.valueOf(row.get("kpIds"));
                for (Long kpId : courseKpIds) {
                    if (kpIdsText.contains(String.valueOf(kpId))) {
                        exerciseIds.add(String.valueOf(Sql.asLong(row.get("id"), 0)));
                        break;
                    }
                }
            }
            if (exerciseIds.isEmpty()) {
                for (Map<String, Object> row : matched) {
                    if (exerciseIds.size() >= count) {
                        break;
                    }
                    exerciseIds.add(String.valueOf(Sql.asLong(row.get("id"), 0)));
                }
            }
            LocalDateTime due = now.plusDays(a.path("dueDays").asLong(7));
            sql.insert("""
                    INSERT INTO assignment(class_id, title, exercise_ids, due_at, created_by, created_at)
                    VALUES (?,?,?,?,?,?)
                    """, classId, a.path("title").asText(), String.join(",", exerciseIds), due,
                    classTeachers.get(classIdx), now);
        }

        JsonNode models = root.path("modelVersions");
        for (JsonNode m : models) {
            sql.insert("""
                    INSERT INTO model_version(version, name, base_model, rouge_l, human_score, status, eval_json,
                                              trained_at, created_at)
                    VALUES (?,?,?,?,?,?,?,?,?)
                    """, m.path("version").asText(), m.path("name").asText(), m.path("baseModel").asText(""),
                    m.path("rougeL").asDouble(), m.path("humanScore").asDouble(0), m.path("status").asText("EXPERIMENT"),
                    m.path("evalJson") == null ? "{}" : json(m.path("evalJson")),
                    now.minusDays(30), now);
        }

        for (Integer idx : classIds.keySet()) {
            sql.insert("""
                    INSERT INTO warning_rule(class_id, mastery_threshold, missing_homework_count, updated_at)
                    VALUES (?,?,?,?)
                    """, classIds.get(idx), 0.4, 2, now);
        }

        for (Map.Entry<String, String> e : defaultConfigs().entrySet()) {
            sql.update("INSERT INTO system_config(config_key, config_value, updated_at) VALUES (?,?,?)",
                    e.getKey(), e.getValue(), now);
        }

        // 学生（每班 50 人）；同时登记选课关系：本班主修一门课，再选修另一门课，1/5 学生加修第三门
        Map<Integer, List<Long>> classStudents = new LinkedHashMap<>();
        for (Integer idx : classIds.keySet()) {
            long classId = classIds.get(idx);
            String classCode = kpClassCode(classId);
            List<Long> studentIds = new ArrayList<>();
            for (int i = 1; i <= 50; i++) {
                String studentNo = classCode + "-" + String.format("%02d", i);
                String name = SURNAMES[(i - 1) % SURNAMES.length] + GIVEN_NAMES[(i * 7 + idx) % GIVEN_NAMES.length];
                long userId = sql.insert("""
                        INSERT INTO app_user(username, password_hash, name, role, status, created_at)
                        VALUES (?,?,?,?,'ACTIVE',?)
                        """, studentNo, studentHash, name, "STUDENT", now);
                long studentId = sql.insert("""
                        INSERT INTO student(user_id, student_no, name, class_id, status, created_at)
                        VALUES (?,?,?,?,'ACTIVE',?)
                        """, userId, studentNo, name, classId, now);
                studentIds.add(studentId);
            }
            classStudents.put(idx, studentIds);
        }

        LocalDateTime enrolledAt = now.minusDays(120);
        for (Map.Entry<Integer, List<Long>> entry : classStudents.entrySet()) {
            int idx = entry.getKey();
            int ownCourseIdx = classCourseIdx.get(idx);
            List<Integer> otherClasses = new ArrayList<>();
            for (Integer candidate : classIds.keySet()) {
                if (classCourseIdx.get(candidate) != ownCourseIdx) {
                    otherClasses.add(candidate);
                }
            }
            Collections.sort(otherClasses);
            for (Long studentId : entry.getValue()) {
                enroll(studentId, classCourses.get(idx), classIds.get(idx), enrolledAt);
                if (!otherClasses.isEmpty()) {
                    int partner = otherClasses.get((int) Math.floorMod(studentId, otherClasses.size()));
                    enroll(studentId, classCourses.get(partner), classIds.get(partner), enrolledAt);
                    if (otherClasses.size() > 1 && studentId % 5 == 0) {
                        int third = otherClasses.get((int) Math.floorMod(studentId + 1, otherClasses.size()));
                        enroll(studentId, classCourses.get(third), classIds.get(third), enrolledAt);
                    }
                }
            }
        }
    }

    private String behaviorKey(long studentId, long courseId, int day) {
        return studentId + "|" + courseId + "|" + day;
    }

    /** 登记一条选课关系（同一学生同一门课只登记一次）。 */
    private void enroll(long studentId, long courseId, long classId, LocalDateTime at) {
        if (sql.count("SELECT COUNT(*) FROM student_course WHERE student_id = ? AND course_id = ?",
                studentId, courseId) > 0) {
            return;
        }
        sql.update("""
                INSERT INTO student_course(student_id, course_id, class_id, enrolled_at) VALUES (?,?,?,?)
                """, studentId, courseId, classId, at);
    }

    private String json(Object value) {
        try {
            return mapper.writeValueAsString(value);
        } catch (Exception e) {
            throw new IllegalStateException("JSON 序列化失败：" + e.getMessage(), e);
        }
    }

    private JsonNode loadContent() {
        try (InputStream in = new ClassPathResource("seed/content.json").getInputStream()) {
            return mapper.readTree(in);
        } catch (Exception e) {
            throw new IllegalStateException("种子内容 seed/content.json 读取失败：" + e.getMessage(), e);
        }
    }

    private String kpClassCode(long classId) {
        return String.valueOf(sql.scalar("SELECT code FROM clazz WHERE id = ?", String.class, classId));
    }

    private Map<String, String> defaultConfigs() {
        Map<String, String> configs = new LinkedHashMap<>();
        configs.put("recommend.weights", "{\"weak\":0.45,\"similar\":0.25,\"fresh\":0.20,\"difficulty\":0.10}");
        configs.put("recommend.dailyCount", "6");
        configs.put("qa.hintLevels", "L1,L2,L3");
        configs.put("llm.model", "deepseek-chat");
        configs.put("demo.seedVersion", "v1");
        return configs;
    }

    private Map<String, Object> parseOption(String text) {
        Map<String, Object> option = new LinkedHashMap<>();
        String t = text.trim();
        if (t.length() > 1 && t.charAt(0) >= 'A' && t.charAt(0) <= 'H' && ".．、:：".indexOf(t.charAt(1)) >= 0) {
            option.put("key", String.valueOf(t.charAt(0)));
            option.put("text", t.substring(2).trim());
        } else {
            option.put("key", "");
            option.put("text", t);
        }
        return option;
    }

    /** 生成学习行为数据（可复现），并刷新掌握度、相似度、预警。 */
    @Transactional
    public Map<String, Object> seedBehavior(long seed) {
        clearBehavior();
        LocalDateTime now = LocalDateTime.now();
        List<Map<String, Object>> classes = sql.rows("SELECT c.id, c.course_id, c.teacher_id FROM clazz c ORDER BY c.id");
        List<Map<String, Object>> exercisesByCourse = sql.rows("""
                SELECT id, course_id, kp_ids, difficulty, type FROM exercise
                WHERE status = 'PUBLISHED' ORDER BY course_id, id
                """);
        Map<Long, List<Map<String, Object>>> exercises = new HashMap<>();
        for (Map<String, Object> ex : exercisesByCourse) {
            exercises.computeIfAbsent(Sql.asLong(ex.get("courseId"), 0), k -> new ArrayList<>()).add(ex);
        }
        Map<Long, List<Map<String, Object>>> kpsByCourse = new HashMap<>();
        for (Map<String, Object> kp : sql.rows("SELECT id, course_id FROM knowledge_point")) {
            kpsByCourse.computeIfAbsent(Sql.asLong(kp.get("courseId"), 0), k -> new ArrayList<>()).add(kp);
        }
        List<Object[]> answers = new ArrayList<>();
        List<Object[]> activities = new ArrayList<>();
        List<Object[]> submissions = new ArrayList<>();
        Map<Long, Long> courseOfClass = new HashMap<>();
        for (Map<String, Object> clazz : classes) {
            courseOfClass.put(Sql.asLong(clazz.get("id"), 0), Sql.asLong(clazz.get("courseId"), 0));
        }
        Map<Long, List<Map<String, Object>>> assignmentsOfClass = new HashMap<>();
        for (Map<String, Object> a : sql.rows("SELECT id, class_id, exercise_ids, created_at, due_at FROM assignment")) {
            assignmentsOfClass.computeIfAbsent(Sql.asLong(a.get("classId"), 0), k -> new ArrayList<>()).add(a);
        }

        Map<String, Set<Long>> answeredKps = new HashMap<>();
        List<Object[]> pathTasks = new ArrayList<>();
        List<Map<String, Object>> enrollments = sql.rows("""
                SELECT sc.student_id, sc.course_id, COALESCE(sc.class_id, s.class_id) AS class_id,
                       s.class_id AS home_class_id
                FROM student_course sc JOIN student s ON s.id = sc.student_id
                ORDER BY sc.student_id, sc.course_id
                """);
        if (enrollments.isEmpty()) {
            // 兼容没有选课记录的旧库：按学生所属班级推断
            enrollments = sql.rows("""
                    SELECT s.id AS student_id, c.course_id, s.class_id, s.class_id AS home_class_id
                    FROM student s JOIN clazz c ON c.id = s.class_id
                    ORDER BY s.id
                    """);
        }
        for (Map<String, Object> enrollment : enrollments) {
            long studentId = Sql.asLong(enrollment.get("studentId"), 0);
            long courseId = Sql.asLong(enrollment.get("courseId"), 0);
            long classId = Sql.asLong(enrollment.get("classId"), 0);
            long homeClassId = Sql.asLong(enrollment.get("homeClassId"), classId);
            boolean homeClass = homeClassId == classId;
            List<Map<String, Object>> courseExercises = exercises.getOrDefault(courseId, List.of());
            if (courseExercises.isEmpty()) {
                continue;
            }
            List<Map<String, Object>> courseKps = kpsByCourse.getOrDefault(courseId, List.of());
            Random random = new Random(seed * 1000003 + studentId * 7919 + courseId * 104729);
            double ability = clamp(0.60 + gauss(random) * 0.16, 0.25, 0.95);
            double diligence = 0.35 + random.nextDouble() * 0.65;
            for (int day = 14; day >= 1; day--) {
                if (random.nextDouble() > diligence * 0.85) {
                    continue;
                }
                int answersToday = 3 + random.nextInt(10);
                for (int n = 0; n < answersToday; n++) {
                    Map<String, Object> ex = courseExercises.get(random.nextInt(courseExercises.size()));
                    double difficulty = Sql.asDouble(ex.get("difficulty"), 0.5);
                    double probability = clamp(ability - (difficulty - 0.5) * 0.45, 0.08, 0.96);
                    boolean correct = random.nextDouble() < probability;
                    int duration = correct ? 20 + random.nextInt(110) : 35 + random.nextInt(200);
                    LocalDateTime submittedAt = now.minusDays(day)
                            .withHour(8 + random.nextInt(13)).withMinute(random.nextInt(60)).withSecond(random.nextInt(60));
                    answers.add(new Object[]{studentId, Sql.asLong(ex.get("id"), 0),
                            correct ? "A" : "B", correct ? 1 : 0, duration, submittedAt,
                            correct ? null : ERROR_TAGS[random.nextInt(ERROR_TAGS.length)], 1});
                    for (Long kpId : MetaService.parseIds(String.valueOf(ex.get("kpIds")))) {
                        answeredKps.computeIfAbsent(behaviorKey(studentId, courseId, day), k -> new HashSet<>()).add(kpId);
                    }
                    if (random.nextDouble() < 0.12) {
                        Map<String, Object> kp = courseKps.get(random.nextInt(courseKps.size()));
                        activities.add(new Object[]{studentId, Sql.asLong(kp.get("id"), 0),
                                random.nextBoolean() ? "STUDY" : "REVIEW", 300 + random.nextInt(2400),
                                submittedAt.minusMinutes(5 + random.nextInt(40))});
                    }
                }
            }
            // 学习路径：近 7 天每天 3 个知识点任务；当天答过该知识点练习记为 DONE，其余为 TODO / SKIPPED
            for (int day = 7; day >= 1; day--) {
                LocalDate taskDate = LocalDate.now().minusDays(day);
                Set<Long> answered = new HashSet<>(answeredKps.getOrDefault(behaviorKey(studentId, courseId, day), Set.of()));
                List<Long> doneToday = new ArrayList<>(answered);
                Collections.shuffle(doneToday, random);
                int planned = 0;
                for (Long kpId : doneToday) {
                    if (planned >= 3) {
                        break;
                    }
                    pathTasks.add(new Object[]{studentId, kpId, taskDate, "DONE", 0, now});
                    planned++;
                }
                int attempts = 0;
                while (planned < 3 && !courseKps.isEmpty() && attempts++ < 20) {
                    Map<String, Object> kp = courseKps.get(random.nextInt(courseKps.size()));
                    long kpId = Sql.asLong(kp.get("id"), 0);
                    if (!answered.add(kpId)) {
                        continue;
                    }
                    String status = random.nextDouble() < 0.55 ? "TODO" : "SKIPPED";
                    pathTasks.add(new Object[]{studentId, kpId, taskDate, status, "SKIPPED".equals(status) ? 1 : 0, now});
                    planned++;
                }
            }
            // 作业提交只对学籍在本班的学生生成：教师端作业统计以行政班为口径，避免出现「提交数 > 应交人数」
            for (Map<String, Object> a : homeClass ? assignmentsOfClass.getOrDefault(classId, List.of()) : List.<Map<String, Object>>of()) {
                double submitP = 0.62 + diligence * 0.3;
                boolean submitted = random.nextDouble() < submitP;
                if (!submitted) {
                    submissions.add(new Object[]{Sql.asLong(a.get("id"), 0), studentId, "PENDING", null, null});
                    continue;
                }
                double score = clamp(100 * (ability + gauss(random) * 0.12), 20, 100);
                LocalDateTime due = toDateTime(a.get("dueAt"));
                LocalDateTime submittedAt = due.minusHours(10 + random.nextInt(140));
                if (random.nextDouble() < 0.08) {
                    submittedAt = due.plusHours(1 + random.nextInt(30));
                }
                submissions.add(new Object[]{Sql.asLong(a.get("id"), 0), studentId, "SUBMITTED",
                        submittedAt, Math.round(score * 10) / 10.0});
            }
        }
        sql.jdbc().batchUpdate("""
                INSERT INTO answer_record(student_id, exercise_id, answer_text, is_correct, duration_sec, submitted_at,
                                         error_tag, valid_flag)
                VALUES (?,?,?,?,?,?,?,?)
                """, answers);
        sql.batch("""
                INSERT INTO learning_activity(student_id, kp_id, activity_type, duration_sec, occurred_at)
                VALUES (?,?,?,?,?)
                """, activities);
        sql.batch("""
                INSERT INTO submission(assignment_id, student_id, status, submitted_at, score)
                VALUES (?,?,?,?,?)
                """, submissions);
        if (!pathTasks.isEmpty()) {
            sql.batch("""
                    INSERT INTO path_task(student_id, kp_id, task_date, status, skipped_count, updated_at)
                    VALUES (?,?,?,?,?,?)
                    """, pathTasks);
        }

        mastery.recomputeAll();
        mastery.snapshotDaily(30);
        recommend.recomputeSimilarity();
        List<Long> classIds = sql.rows("SELECT id FROM clazz").stream().map(r -> Sql.asLong(r.get("id"), 0)).toList();
        Map<String, Object> generated = warningService.generate(classIds);

        List<Object[]> notifications = new ArrayList<>();
        for (Map<String, Object> user : sql.rows("SELECT id, role FROM app_user")) {
            if ("STUDENT".equals(String.valueOf(user.get("role")))) {
                notifications.add(new Object[]{Sql.asLong(user.get("id"), 0), "欢迎使用智学伴",
                        "你的个性化学习空间已准备就绪：查看今日学习路径，完成推荐练习，随时向 AI 助教提问。",
                        "SYSTEM", 0, now.minusDays(13)});
            }
        }
        sql.batch("""
                INSERT INTO notification(user_id, title, content, type, read_flag, created_at)
                VALUES (?,?,?,?,?,?)
                """, notifications);

        Map<String, Object> data = stats();
        data.put("answersGenerated", answers.size());
        data.put("warningsGenerated", generated.get("created"));
        data.put("seed", seed);
        return data;
    }

    @Transactional
    public Map<String, Object> reset(long seed) {
        return seedBehavior(seed);
    }

    private void clearBehavior() {
        for (String table : List.of("answer_record", "learning_activity", "submission", "recommendation",
                "path_task", "academic_warning", "notification", "qa_log", "mastery", "mastery_daily", "item_similarity",
                "data_quality", "audit_log", "prep_draft", "import_task")) {
            sql.update("DELETE FROM " + table);
        }
    }

    private LocalDateTime toDateTime(Object value) {
        if (value instanceof LocalDateTime time) {
            return time;
        }
        if (value instanceof java.sql.Timestamp ts) {
            return ts.toLocalDateTime();
        }
        return LocalDateTime.now();
    }

    private double gauss(Random random) {
        return random.nextGaussian();
    }

    /**
     * 把一篇知识库讲解切成 200-320 字的片段：先按空行分段，段落过长再按句号/分号/逗号回退切分。
     * 片段过大会让检索命中后塞进提示词的噪声变多，过小又会丢失上下文，因此控制在 1-2 个自然段。
     */
    private static List<String> splitChunks(String text) {
        List<String> out = new ArrayList<>();
        if (text == null || text.isBlank()) {
            return out;
        }
        StringBuilder buf = new StringBuilder();
        for (String para : text.split("\\n\\s*\\n")) {
            String trimmed = para.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            for (String seg : splitLong(trimmed, 240)) {
                if (buf.length() > 0 && buf.length() + seg.length() > 320) {
                    out.add(buf.toString().trim());
                    buf.setLength(0);
                }
                if (buf.length() > 0) {
                    buf.append('\n');
                }
                buf.append(seg);
            }
        }
        if (buf.length() > 0) {
            out.add(buf.toString().trim());
        }
        return out;
    }

    private static List<String> splitLong(String text, int max) {
        List<String> parts = new ArrayList<>();
        if (text.length() <= max) {
            parts.add(text);
            return parts;
        }
        int start = 0;
        while (start < text.length()) {
            int end = Math.min(text.length(), start + max);
            if (end < text.length()) {
                int cut = Math.max(text.lastIndexOf('。', end), Math.max(text.lastIndexOf('；', end), text.lastIndexOf('，', end)));
                if (cut > start + max / 2) {
                    end = cut + 1;
                }
            }
            parts.add(text.substring(start, end));
            start = end;
        }
        return parts;
    }

    private double clamp(double v, double min, double max) {
        return Math.max(min, Math.min(max, v));
    }
}