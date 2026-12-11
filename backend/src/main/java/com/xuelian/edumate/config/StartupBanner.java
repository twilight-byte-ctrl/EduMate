package com.xuelian.edumate.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/**
 * 启动横幅：打印可直接点击的访问地址。
 *
 * <p>Spring Boot 默认只输出 "Tomcat started on port 8080 (http)"，其中不含完整 URL，
 * 因此 IDE 终端不会把它识别成超链接。这里补一条带协议的地址，方便一键打开。</p>
 */
@Component
public class StartupBanner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(StartupBanner.class);

    private final Environment env;

    public StartupBanner(Environment env) {
        this.env = env;
    }

    @Override
    public void run(ApplicationArguments args) {
        String port = env.getProperty("local.server.port", env.getProperty("server.port", "8080"));
        String db = detectDatabase();
        String seed = env.getProperty("app.demo.seed-on-start", "true");

        log.info("");
        log.info("================================================================");
        log.info("  智学伴 EduMate 已启动（数据来源：{}，演示数据播种：{}）", db, seed);
        log.info("  访问地址：http://localhost:{}", port);
        log.info("  健康检查：http://localhost:{}/api/health", port);
        log.info("  登录账号：admin/admin123 | t_li/Teacher@123 | CS2401-01/Student@123");
        log.info("================================================================");
    }

    private String detectDatabase() {
        String url = env.getProperty("spring.datasource.url", "");
        if (url.contains(":mysql:")) {
            return "MySQL";
        }
        if (url.contains(":h2:")) {
            return "H2 文件库";
        }
        return "未知";
    }
}