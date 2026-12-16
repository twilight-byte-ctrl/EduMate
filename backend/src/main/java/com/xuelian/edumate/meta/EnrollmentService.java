package com.xuelian.edumate.meta;

import com.xuelian.edumate.common.BizException;
import com.xuelian.edumate.common.ErrorCodes;
import com.xuelian.edumate.common.Sql;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 学生在修课程（多课程支持）。
 * 一个学生可同时选修多门课程，每门课程对应自己的班级、知识点与作答记录；
 * 学生端页面通过 courseId 参数切换学科，缺省时使用"主修"（student.class_id 指向的那门课）。
 */
@Service
public class EnrollmentService {

    public record Enrollment(long studentId, long courseId, long classId, String courseName, String courseCode,
                             String className, boolean primary) {
        public Map<String, Object> toMap() {
            Map<String, Object> map = new LinkedHashMap<>();
            map.put("courseId", courseId);
            map.put("courseName", courseName);
            map.put("courseCode", courseCode);
            map.put("classId", classId);
            map.put("className", className);
            map.put("primary", primary);
            return map;
        }
    }

    private final Sql sql;

    public EnrollmentService(Sql sql) {
        this.sql = sql;
    }

    public List<Enrollment> enrollments(long studentId) {
        List<Map<String, Object>> rows = sql.rows("""
                SELECT sc.course_id, sc.class_id, co.name AS course_name, co.code AS course_code, c.name AS class_name
                FROM student_course sc JOIN course co ON co.id = sc.course_id
                LEFT JOIN clazz c ON c.id = sc.class_id
                WHERE sc.student_id = ? ORDER BY sc.course_id
                """, studentId);
        long homeCourse = Sql.asLong(sql.scalar("""
                SELECT c.course_id FROM student s JOIN clazz c ON c.id = s.class_id WHERE s.id = ?
                """, Long.class, studentId), 0);
        List<Enrollment> list = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            long courseId = Sql.asLong(row.get("courseId"), 0);
            list.add(new Enrollment(studentId, courseId, Sql.asLong(row.get("classId"), 0),
                    str(row.get("courseName")), str(row.get("courseCode")), str(row.get("className")),
                    courseId == homeCourse));
        }
        if (list.isEmpty()) {
            Map<String, Object> home = sql.row("""
                    SELECT s.id, s.class_id, c.course_id, c.name AS class_name, co.name AS course_name, co.code AS course_code
                    FROM student s LEFT JOIN clazz c ON c.id = s.class_id LEFT JOIN course co ON co.id = c.course_id
                    WHERE s.id = ?
                    """, studentId);
            if (home == null) {
                throw BizException.notFound(ErrorCodes.PROF_INVALID, "学生不存在");
            }
            long courseId = Sql.asLong(home.get("courseId"), 0);
            if (courseId > 0) {
                list.add(new Enrollment(studentId, courseId, Sql.asLong(home.get("classId"), 0),
                        str(home.get("courseName")), str(home.get("courseCode")), str(home.get("className")), true));
            }
        }
        return list;
    }

    public List<Map<String, Object>> courseOptions(long studentId) {
        List<Map<String, Object>> result = new ArrayList<>();
        for (Enrollment e : enrollments(studentId)) {
            result.add(e.toMap());
        }
        return result;
    }

    public Enrollment resolve(long studentId, Long courseId) {
        List<Enrollment> list = enrollments(studentId);
        if (list.isEmpty()) {
            throw BizException.badRequest(ErrorCodes.PROF_INVALID, "该学生尚未选修任何课程");
        }
        if (courseId == null || courseId <= 0) {
            return list.stream().filter(Enrollment::primary).findFirst().orElse(list.get(0));
        }
        for (Enrollment e : list) {
            if (e.courseId() == courseId) {
                return e;
            }
        }
        throw BizException.badRequest("E-COURSE-404", "该学生未选修课程 " + courseId);
    }

    public long courseIdOf(long studentId, Long courseId) {
        return resolve(studentId, courseId).courseId();
    }

    public long classIdOf(long studentId, Long courseId) {
        return resolve(studentId, courseId).classId();
    }

    /** 排名分母：与学生「学籍同班」且修读同一门课的人数（排行榜单元格与分子分母同一口径）。 */
    public long classSizeOf(long studentId, long courseId) {
        long home = sql.count("""
                SELECT COUNT(*) FROM student_course sc JOIN student s ON s.id = sc.student_id
                WHERE s.class_id = (SELECT class_id FROM student WHERE id = ?) AND sc.course_id = ?
                """, studentId, courseId);
        if (home > 0) {
            return home;
        }
        return sql.count("SELECT COUNT(*) FROM student WHERE class_id = (SELECT class_id FROM student WHERE id = ?)",
                studentId);
    }

    /** 排名用的同学集合：学籍同班 + 修读同一门课，返回每个学生的课程平均掌握度。 */
    public List<Map<String, Object>> peersOf(long studentId, long courseId) {
        List<Map<String, Object>> rows = sql.rows("""
                SELECT sc.student_id AS student_id, AVG(m.score) AS avg_score
                FROM student_course sc
                JOIN student s ON s.id = sc.student_id
                JOIN mastery m ON m.student_id = sc.student_id
                JOIN knowledge_point k ON k.id = m.kp_id AND k.course_id = sc.course_id
                WHERE s.class_id = (SELECT class_id FROM student WHERE id = ?) AND sc.course_id = ?
                GROUP BY sc.student_id
                """, studentId, courseId);
        return rows;
    }

    /** 同班同课程的学生数，用于排名分母。优先按「行政班 + 该课程」，查不到再退化为课程班级花名册。 */
    public long classSize(long classId, long courseId) {
        long home = sql.count("""
                SELECT COUNT(*) FROM student_course sc
                JOIN student s ON s.id = sc.student_id AND s.class_id = ?
                WHERE sc.class_id = ? AND sc.course_id = ?
                """, classId, classId, courseId);
        if (home > 0) {
            return home;
        }
        long enrolled = sql.count("SELECT COUNT(*) FROM student_course WHERE class_id = ? AND course_id = ?",
                classId, courseId);
        if (enrolled > 0) {
            return enrolled;
        }
        return sql.count("SELECT COUNT(*) FROM student WHERE class_id = ?", classId);
    }

    /** 排名用的同学集合：每个学生在该课程上的平均掌握度，口径与 {@link #classSize} 一致。 */
    public List<Map<String, Object>> peers(long classId, long courseId) {
        List<Map<String, Object>> rows = peerRows(classId, courseId, true);
        if (rows.size() < 3) {
            rows = peerRows(classId, courseId, false);
        }
        return rows;
    }

    private List<Map<String, Object>> peerRows(long classId, long courseId, boolean homeClassOnly) {
        String homeJoin = homeClassOnly ? "JOIN student s ON s.id = sc.student_id AND s.class_id = ?" : "";
        String text = """
                SELECT sc.student_id AS student_id, AVG(m.score) AS avg_score
                FROM student_course sc
                %s
                JOIN mastery m ON m.student_id = sc.student_id
                JOIN knowledge_point k ON k.id = m.kp_id AND k.course_id = sc.course_id
                WHERE sc.class_id = ? AND sc.course_id = ?
                GROUP BY sc.student_id
                """.formatted(homeJoin);
        return homeClassOnly
                ? sql.rows(text, classId, classId, courseId)
                : sql.rows(text, classId, courseId);
    }

    private static String str(Object value) {
        return value == null ? "" : String.valueOf(value);
    }
}
