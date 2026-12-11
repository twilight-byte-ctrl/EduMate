package com.xuelian.edumate.demo;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * 启动时初始化演示数据：库为空才执行，避免覆盖真实数据。
 */
@Component
public class DemoSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DemoSeeder.class);

    private final DemoDataService demo;
    private final boolean seedOnStart;

    public DemoSeeder(DemoDataService demo, @Value("${app.demo.seed-on-start:true}") boolean seedOnStart) {
        this.demo = demo;
        this.seedOnStart = seedOnStart;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!seedOnStart) {
            log.info("演示数据初始化已关闭（app.demo.seed-on-start=false）");
            return;
        }
        try {
            if (demo.contentExists()) {
                log.info("数据库已有数据，跳过演示数据初始化；当前数据量：{}", demo.stats());
                return;
            }
            long started = System.currentTimeMillis();
            Map<String, Object> stats = demo.seedIfEmpty();
            log.info("演示数据初始化完成，用时 {} ms，数据量：{}", System.currentTimeMillis() - started, stats);
        } catch (RuntimeException e) {
            log.error("演示数据初始化失败，可在系统管理端手动初始化。原因：{}", e.getMessage(), e);
        }
    }
}