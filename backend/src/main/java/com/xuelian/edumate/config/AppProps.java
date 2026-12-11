package com.xuelian.edumate.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** app.* 配置项。 */
@ConfigurationProperties(prefix = "app")
public class AppProps {

    private String dataDir = "./data";
    private Jwt jwt = new Jwt();
    private Llm llm = new Llm();
    private Recommend recommend = new Recommend();
    private Etl etl = new Etl();

    public String getDataDir() {
        return dataDir;
    }

    public void setDataDir(String dataDir) {
        this.dataDir = dataDir;
    }

    public Jwt getJwt() {
        return jwt;
    }

    public void setJwt(Jwt jwt) {
        this.jwt = jwt;
    }

    public Llm getLlm() {
        return llm;
    }

    public void setLlm(Llm llm) {
        this.llm = llm;
    }

    public Recommend getRecommend() {
        return recommend;
    }

    public void setRecommend(Recommend recommend) {
        this.recommend = recommend;
    }

    public Etl getEtl() {
        return etl;
    }

    public void setEtl(Etl etl) {
        this.etl = etl;
    }

    public static class Jwt {
        private String secret = "";
        private long ttlHours = 12;

        public String getSecret() {
            return secret;
        }

        public void setSecret(String secret) {
            this.secret = secret;
        }

        public long getTtlHours() {
            return ttlHours;
        }

        public void setTtlHours(long ttlHours) {
            this.ttlHours = ttlHours;
        }
    }

    public static class Llm {
        private boolean enabled = true;
        private String baseUrl = "https://api.deepseek.com";
        private String apiKey = "";
        private String model = "deepseek-chat";
        private int timeoutSeconds = 120;
        private int connectTimeoutSeconds = 10;

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public String getBaseUrl() {
            return baseUrl;
        }

        public void setBaseUrl(String baseUrl) {
            this.baseUrl = baseUrl;
        }

        public String getApiKey() {
            return apiKey;
        }

        public void setApiKey(String apiKey) {
            this.apiKey = apiKey;
        }

        public String getModel() {
            return model;
        }

        public void setModel(String model) {
            this.model = model;
        }

        public int getTimeoutSeconds() {
            return timeoutSeconds;
        }

        public void setTimeoutSeconds(int timeoutSeconds) {
            this.timeoutSeconds = timeoutSeconds;
        }

        public int getConnectTimeoutSeconds() {
            return connectTimeoutSeconds;
        }

        public void setConnectTimeoutSeconds(int connectTimeoutSeconds) {
            this.connectTimeoutSeconds = connectTimeoutSeconds;
        }
    }

    public static class Recommend {
        private int dailyHour = 3;
        private double alpha = 0.3;
        private int recentN = 5;
        private double masteryThreshold = 0.6;

        public int getDailyHour() {
            return dailyHour;
        }

        public void setDailyHour(int dailyHour) {
            this.dailyHour = dailyHour;
        }

        public double getAlpha() {
            return alpha;
        }

        public void setAlpha(double alpha) {
            this.alpha = alpha;
        }

        public int getRecentN() {
            return recentN;
        }

        public void setRecentN(int recentN) {
            this.recentN = recentN;
        }

        public double getMasteryThreshold() {
            return masteryThreshold;
        }

        public void setMasteryThreshold(double masteryThreshold) {
            this.masteryThreshold = masteryThreshold;
        }
    }

    public static class Etl {
        private String scheduleCron = "0 30 2 * * *";

        public String getScheduleCron() {
            return scheduleCron;
        }

        public void setScheduleCron(String scheduleCron) {
            this.scheduleCron = scheduleCron;
        }
    }
}