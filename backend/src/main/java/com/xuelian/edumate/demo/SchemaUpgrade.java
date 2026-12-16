package com.xuelian.edumate.demo;

import com.xuelian.edumate.analysis.MasteryService;
import com.xuelian.edumate.common.Sql;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * 老库兼容：schema.sql 只负责建新表，已存在的库需要在这里补齐新增列与选课数据。
 * 所有 DDL 都是幂等的，执行失败只记 debug 日志（列/表已存在时数据库会直接报错）。
 * <p>MySQL 不支持 {@code CREATE INDEX IF NOT EXISTS}，这里先按 H2 语法建，失败再退回标准语法，
 * 保证 H2 与 MySQL 两种模式都能补上索引。</p>
 */
@Component
@Order(0)
public class SchemaUpgrade implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(SchemaUpgrade.class);

    private final Sql sql;
    private final MasteryService masteryService;

    public SchemaUpgrade(Sql sql, MasteryService masteryService) {
        this.sql = sql;
        this.masteryService = masteryService;
    }

    @Override
    public void run(ApplicationArguments args) {
        exec("ALTER TABLE exercise ADD COLUMN updated_at DATETIME");
        exec("ALTER TABLE warning_rule ADD COLUMN auto_generate TINYINT NOT NULL DEFAULT 1");
        exec("ALTER TABLE answer_record ADD COLUMN assignment_id BIGINT");
        exec("ALTER TABLE submission ADD COLUMN answer_json TEXT");
        exec("ALTER TABLE submission ADD COLUMN comment VARCHAR(255)");
        exec("ALTER TABLE submission ADD COLUMN graded_at DATETIME");
        exec("""
                CREATE TABLE IF NOT EXISTS student_course (
                  student_id BIGINT NOT NULL,
                  course_id BIGINT NOT NULL,
                  class_id BIGINT,
                  enrolled_at DATETIME NOT NULL,
                  PRIMARY KEY (student_id, course_id)
                )
                """);
        index("CREATE INDEX IF NOT EXISTS idx_student_course_course ON student_course(course_id, class_id)",
                "CREATE INDEX idx_student_course_course ON student_course(course_id, class_id)");
        exec("""
                CREATE TABLE IF NOT EXISTS mastery_daily (
                  student_id BIGINT NOT NULL,
                  kp_id BIGINT NOT NULL,
                  snapshot_date DATE NOT NULL,
                  score DECIMAL(4,3) NOT NULL,
                  PRIMARY KEY (student_id, kp_id, snapshot_date)
                )
                """);
        index("CREATE INDEX IF NOT EXISTS idx_mastery_daily_date ON mastery_daily(snapshot_date)",
                "CREATE INDEX idx_mastery_daily_date ON mastery_daily(snapshot_date)");
        index("CREATE UNIQUE INDEX IF NOT EXISTS uk_warning_rule_class ON warning_rule(class_id)",
                "CREATE UNIQUE INDEX uk_warning_rule_class ON warning_rule(class_id)");
        try {
            sql.update("UPDATE exercise SET updated_at = created_at WHERE updated_at IS NULL");
        } catch (RuntimeException e) {
            log.debug("跳过 updated_at 回填：{}", e.getMessage());
        }
        try {
            // 预警状态简化为「未联系 / 已联系 / 已解除」，老数据里的跟进中并入已联系
            int rows = sql.update(
                    "UPDATE academic_warning SET status = 'CONTACTED' WHERE status IN ('FOLLOWING','FOLLOWED')");
            if (rows > 0) {
                log.info("已把 {} 条「跟进中」预警合并为「已联系」", rows);
            }
        } catch (RuntimeException e) {
            log.debug("跳过预警状态迁移：{}", e.getMessage());
        }
        backfillEnrollment();
        backfillMasteryDaily();
    }

    /** 老库中每个学生只有班级一门课：按班级课程补一条选课记录，保证多课程页面不空。 */
    private void backfillEnrollment() {
        try {
            if (sql.count("SELECT COUNT(*) FROM student_course") > 0) {
                return;
            }
            int inserted = sql.update("""
                    INSERT INTO student_course(student_id, course_id, class_id, enrolled_at)
                    SELECT s.id, c.course_id, c.id, COALESCE(s.created_at, CURRENT_TIMESTAMP)
                    FROM student s JOIN clazz c ON c.id = s.class_id
                    WHERE c.course_id IS NOT NULL
                    """);
            log.info("已为 {} 名学生补齐选课记录", inserted);
        } catch (RuntimeException e) {
            log.warn("补齐选课记录失败：{}", e.getMessage());
        }
    }

    /**
     * 掌握度每日快照是趋势图与报告的数据源；老库/MySQL 库若为空（只在没有重新播种时出现），
     * 启动时按作答记录回放补一次，避免趋势图退化成"贝叶斯估算"。
     */
    private void backfillMasteryDaily() {
        try {
            if (sql.count("SELECT COUNT(*) FROM mastery_daily") > 0) {
                return;
            }
            if (sql.count("SELECT COUNT(*) FROM answer_record") == 0) {
                return;
            }
            int rows = masteryService.snapshotDaily(30);
            log.info("已按作答记录补齐 {} 条掌握度每日快照", rows);
        } catch (RuntimeException e) {
            log.warn("补齐掌握度每日快照失败：{}", e.getMessage());
        }
    }

    /** 建索引：H2 支持 IF NOT EXISTS，MySQL 不支持，失败后退回标准语法。 */
    private void index(String h2Ddl, String plainDdl) {
        try {
            sql.jdbc().execute(h2Ddl);
            return;
        } catch (RuntimeException e) {
            log.debug("H2 语法建索引失败，改用标准语法：{}", e.getMessage());
        }
        exec(plainDdl);
    }

    private void exec(String ddl) {
        try {
            sql.jdbc().execute(ddl);
        } catch (RuntimeException e) {
            log.debug("DDL 已存在或执行失败，忽略：{}", e.getMessage());
        }
    }
}
