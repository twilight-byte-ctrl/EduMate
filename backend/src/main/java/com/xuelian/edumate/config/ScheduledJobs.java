package com.xuelian.edumate.config;

import com.xuelian.edumate.analysis.EtlService;
import com.xuelian.edumate.analysis.MasteryService;
import com.xuelian.edumate.analysis.RecommendService;
import com.xuelian.edumate.common.Sql;
import com.xuelian.edumate.dashboard.WarningService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/** 定时任务（需求 D-01 / D-03 / T-02）：ETL、掌握度与推荐刷新、预警生成。 */
@Component
public class ScheduledJobs {

    private static final Logger log = LoggerFactory.getLogger(ScheduledJobs.class);

    private final EtlService etlService;
    private final MasteryService masteryService;
    private final RecommendService recommendService;
    private final WarningService warningService;
    private final Sql sql;

    public ScheduledJobs(EtlService etlService, MasteryService masteryService, RecommendService recommendService,
                         WarningService warningService, Sql sql) {
        this.etlService = etlService;
        this.masteryService = masteryService;
        this.recommendService = recommendService;
        this.warningService = warningService;
        this.sql = sql;
    }

    /** 每日 02:30 数据清洗（cron 可配置）。 */
    @Scheduled(cron = "${app.etl.schedule-cron:0 30 2 * * *}")
    public void nightlyEtl() {
        try {
            Map<String, Object> report = etlService.run();
            log.info("定时 ETL 完成：{}", report);
        } catch (Exception e) {
            log.error("定时 ETL 失败", e);
        }
    }

    /** 每日 03:00 重算掌握度并刷新全体学生推荐。 */
    @Scheduled(cron = "0 0 3 * * *")
    public void refreshRecommendations() {
        try {
            long students = masteryService.recomputeAll();
            List<Map<String, Object>> rows = sql.rows("SELECT DISTINCT student_id FROM answer_record WHERE submitted_at >= ?",
                    java.time.LocalDateTime.now().minusDays(30));
            int refreshed = 0;
            for (Map<String, Object> row : rows) {
                long studentId = Sql.asLong(row.get("studentId"), 0);
                if (studentId > 0) {
                    recommendService.recommend(studentId, 6);
                    refreshed++;
                }
            }
            log.info("每日推荐刷新完成：掌握度 {} 条，学生 {} 名（{} 条作答记录）", students, refreshed, rows.size());
        } catch (Exception e) {
            log.error("每日推荐刷新失败", e);
        }
    }

    /** 每日 03:20 生成学业预警。 */
    @Scheduled(cron = "0 20 3 * * *")
    public void generateWarnings() {
        try {
            List<Long> classIds = sql.rows("SELECT id FROM clazz").stream()
                    .map(r -> Sql.asLong(r.get("id"), 0)).filter(id -> id > 0).toList();
            Map<String, Object> result = warningService.generate(classIds);
            log.info("每日学业预警生成完成：{}", result);
        } catch (Exception e) {
            log.error("每日学业预警生成失败", e);
        }
    }
}