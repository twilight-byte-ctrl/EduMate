package com.xuelian.edumate.qa;

import com.fasterxml.jackson.databind.JsonNode;
import com.xuelian.edumate.common.Jsons;
import com.xuelian.edumate.config.AppProps;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/** DeepSeek 大模型客户端（OpenAI 兼容协议）。未配置 Key 时由上层降级。 */
@Component
public class LlmClient {

    private final AppProps props;

    public LlmClient(AppProps props) {
        this.props = props;
    }

    public boolean available() {
        return props.getLlm().isEnabled() && props.getLlm().getApiKey() != null
                && !props.getLlm().getApiKey().isBlank();
    }

    public String model() {
        return props.getLlm().getModel();
    }

    public String chat(String system, String user) {
        return chat(system, user, 600);
    }

    /** 允许调用方指定 max_tokens：结构化输出（如备课的教案 + 多道习题）需要更长上限，否则 JSON 会被截断。 */
    public String chat(String system, String user, int maxTokens) {
        if (!available()) {
            throw new LlmException("未配置 DEEPSEEK_API_KEY，使用本地降级回答");
        }
        try {
            String body = Jsons.write(Map.of(
                    "model", model(),
                    "temperature", 0.3,
                    "max_tokens", Math.max(200, maxTokens),
                    "messages", List.of(
                            Map.of("role", "system", "content", system),
                            Map.of("role", "user", "content", user))));
            HttpClient client = client();
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(props.getLlm().getBaseUrl().replaceAll("/+$", "") + "/chat/completions"))
                    .timeout(Duration.ofSeconds(Math.max(10, props.getLlm().getTimeoutSeconds())))
                    .header("Content-Type", "application/json")
                    .header("Authorization", "Bearer " + props.getLlm().getApiKey())
                    .POST(HttpRequest.BodyPublishers.ofString(body))
                    .build();
            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() / 100 != 2) {
                throw new LlmException("模型服务返回 " + response.statusCode() + "：" + brief(response.body()));
            }
            JsonNode root = Jsons.node(response.body());
            JsonNode content = root.path("choices").path(0).path("message").path("content");
            if (content.isMissingNode() || content.asText().isBlank()) {
                throw new LlmException("模型返回内容为空");
            }
            return content.asText().trim();
        } catch (LlmException e) {
            throw e;
        } catch (Exception e) {
            throw new LlmException("调用模型失败：" + e.getMessage());
        }
    }

    /**
     * 流式对话（OpenAI 兼容 SSE）：每收到一个增量片段回调一次 onDelta，返回完整回答。
     * 用于学生端答疑首字延迟从"整段生成完"降到"第一个 token"。
     */
    public String streamChat(String system, String user, Consumer<String> onDelta) {
        if (!available()) {
            throw new LlmException("未配置 DEEPSEEK_API_KEY，使用本地降级回答");
        }
        try {
            String body = Jsons.write(Map.of(
                    "model", model(),
                    "temperature", 0.3,
                    "max_tokens", 600,
                    "stream", true,
                    "messages", List.of(
                            Map.of("role", "system", "content", system),
                            Map.of("role", "user", "content", user))));
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(props.getLlm().getBaseUrl().replaceAll("/+$", "") + "/chat/completions"))
                    .timeout(Duration.ofSeconds(Math.max(10, props.getLlm().getTimeoutSeconds())))
                    .header("Content-Type", "application/json")
                    .header("Accept", "text/event-stream")
                    .header("Authorization", "Bearer " + props.getLlm().getApiKey())
                    .POST(HttpRequest.BodyPublishers.ofString(body))
                    .build();
            HttpResponse<java.util.stream.Stream<String>> response =
                    client().send(request, HttpResponse.BodyHandlers.ofLines());
            if (response.statusCode() / 100 != 2) {
                String error;
                try (var lines = response.body()) {
                    error = lines.limit(20).reduce("", (a, b) -> a + b);
                }
                throw new LlmException("模型服务返回 " + response.statusCode() + "：" + brief(error));
            }
            StringBuilder answer = new StringBuilder();
            try (var lines = response.body()) {
                var iterator = lines.iterator();
                while (iterator.hasNext()) {
                    String line = iterator.next();
                    if (line == null || line.isEmpty() || line.startsWith(":")) {
                        continue;
                    }
                    if (!line.startsWith("data:")) {
                        continue;
                    }
                    String payload = line.substring(5).trim();
                    if (payload.isEmpty()) {
                        continue;
                    }
                    if ("[DONE]".equals(payload)) {
                        break;
                    }
                    JsonNode root = Jsons.nodeOrNull(payload);
                    if (root == null) {
                        continue;
                    }
                    JsonNode delta = root.path("choices").path(0).path("delta").path("content");
                    if (delta.isMissingNode() || delta.isNull()) {
                        continue;
                    }
                    String text = delta.asText();
                    if (text == null || text.isEmpty()) {
                        continue;
                    }
                    answer.append(text);
                    onDelta.accept(text);
                }
            }
            String result = answer.toString().trim();
            if (result.isEmpty()) {
                throw new LlmException("模型返回内容为空");
            }
            return result;
        } catch (LlmException e) {
            throw e;
        } catch (Exception e) {
            throw new LlmException("调用模型失败：" + e.getMessage());
        }
    }

    private HttpClient client() {
        return HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(Math.max(3, props.getLlm().getConnectTimeoutSeconds())))
                .build();
    }

    private String brief(String text) {
        if (text == null) {
            return "";
        }
        return text.length() > 200 ? text.substring(0, 200) : text;
    }

    public static class LlmException extends RuntimeException {
        public LlmException(String message) {
            super(message);
        }
    }
}