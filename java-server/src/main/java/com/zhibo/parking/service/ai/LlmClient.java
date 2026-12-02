package com.zhibo.parking.service.ai;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.zhibo.parking.common.JacksonHolder;
import com.zhibo.parking.entity.AiConfig;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.net.ConnectException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;

@Component
public class LlmClient {

    public static final int TIMEOUT_MS = 60_000;
    public static final int STREAM_TIMEOUT_MS = 120_000;

    private final HttpClient httpClient;

    public LlmClient() {
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(15))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }

    public static String resolveUrl(String base) {
        String b = base == null ? "" : base.trim().replaceAll("/+$", "");
        if (b.isEmpty()) {
            return "";
        }
        return b.matches("(?i).*/chat/completions") ? b : b + "/chat/completions";
    }

    public Map<String, Object> chatCompletion(AiConfig cfg, List<Map<String, Object>> messages, List<Map<String, Object>> tools) {
        HttpResponse<String> response = requestCompletion(cfg, messages, tools, false, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        JsonNode data;
        try {
            data = JacksonHolder.mapper().readTree(response.body());
        } catch (Exception error) {
            throw new IllegalStateException("模型返回非 JSON 内容");
        }
        JsonNode msg = data.path("choices").path(0).path("message");
        if (msg.isMissingNode() || msg.isNull()) {
            throw new IllegalStateException("模型返回结果为空");
        }
        return JacksonHolder.mapper().convertValue(msg, new TypeReference<>() {
        });
    }

    public void chatCompletionStream(AiConfig cfg,
                                     List<Map<String, Object>> messages,
                                     List<Map<String, Object>> tools,
                                     StreamConsumer consumer,
                                     BooleanSupplier aborted) {
        HttpResponse<InputStream> response = requestCompletion(cfg, messages, tools, true, HttpResponse.BodyHandlers.ofInputStream());
        String contentType = response.headers().firstValue("content-type").orElse("");
        try (InputStream body = response.body()) {
            if (!contentType.contains("text/event-stream")) {
                emitFromJson(readUtf8(body), consumer);
                return;
            }
            parseSse(body, consumer, aborted);
        } catch (IllegalStateException error) {
            throw error;
        } catch (Exception error) {
            throw wrapNetwork(error, true);
        }
    }

    private <T> HttpResponse<T> requestCompletion(AiConfig cfg,
                                                  List<Map<String, Object>> messages,
                                                  List<Map<String, Object>> tools,
                                                  boolean stream,
                                                  HttpResponse.BodyHandler<T> handler) {
        String url = resolveUrl(cfg == null ? null : cfg.getBaseUrl());
        if (url.isEmpty()) {
            throw new IllegalStateException("未配置大模型 API 地址");
        }
        String apiKey = cfg.getApiKey();
        if (apiKey == null || apiKey.isBlank()) {
            throw new IllegalStateException("未配置大模型 API Key");
        }
        if (cfg.getModel() == null || cfg.getModel().isBlank()) {
            throw new IllegalStateException("未配置模型名称");
        }

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("model", cfg.getModel());
        payload.put("messages", messages);
        payload.put("temperature", temperatureOf(cfg));
        payload.put("max_tokens", maxTokensOf(cfg));
        payload.put("stream", stream);
        if (tools != null && !tools.isEmpty()) {
            payload.put("tools", tools);
            payload.put("tool_choice", "auto");
        }

        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofMillis(stream ? STREAM_TIMEOUT_MS : TIMEOUT_MS))
                .header("Content-Type", "application/json")
                .header("Accept", stream ? "text/event-stream" : "application/json")
                .header("Authorization", "Bearer " + apiKey)
                .POST(HttpRequest.BodyPublishers.ofString(JacksonHolder.toJson(payload), StandardCharsets.UTF_8))
                .build();

        HttpResponse<T> response;
        try {
            response = httpClient.send(request, handler);
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            throw wrapNetwork(error, stream);
        } catch (Exception error) {
            throw wrapNetwork(error, stream);
        }

        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            String text = readErrorBody(response.body());
            JsonNode data = JacksonHolder.parseLenient(text);
            String msg = text;
            if (data != null) {
                JsonNode err = data.path("error").path("message");
                if (!err.isMissingNode() && !err.isNull()) {
                    msg = err.asText();
                } else if (data.hasNonNull("message")) {
                    msg = data.get("message").asText();
                }
            }
            if (msg != null && msg.length() > 300) {
                msg = msg.substring(0, 300);
            }
            int status = response.statusCode();
            if (status == 401) {
                throw new IllegalStateException("模型接口鉴权失败（401），请检查 API Key");
            }
            if (status == 404) {
                throw new IllegalStateException("模型接口地址不存在（404），请检查 API 地址与模型名称");
            }
            throw new IllegalStateException("模型接口错误（HTTP " + status + "）：" + msg);
        }
        return response;
    }

    private void parseSse(InputStream body, StreamConsumer consumer, BooleanSupplier aborted) throws Exception {
        BufferedReader reader = new BufferedReader(new InputStreamReader(body, StandardCharsets.UTF_8));
        String line;
        while ((line = reader.readLine()) != null) {
            if (aborted != null && aborted.getAsBoolean()) {
                return;
            }
            StreamChunk chunk = parseLine(line);
            if (chunk != null) {
                consumer.accept(chunk);
            }
        }
    }

    private StreamChunk parseLine(String raw) {
        if (raw == null) {
            return null;
        }
        String line = raw.trim();
        if (line.isEmpty() || line.startsWith(":") || !line.startsWith("data:")) {
            return null;
        }
        String payload = line.substring(5).trim();
        if (payload.isEmpty() || "[DONE]".equals(payload)) {
            return null;
        }
        JsonNode json;
        try {
            json = JacksonHolder.mapper().readTree(payload);
        } catch (Exception error) {
            return null;
        }
        JsonNode delta = json.path("choices").path(0).path("delta");
        String content = delta.path("content").isTextual() ? delta.get("content").asText() : "";
        List<Map<String, Object>> toolCalls = null;
        JsonNode toolNode = delta.get("tool_calls");
        if (toolNode != null && toolNode.isArray() && toolNode.size() > 0) {
            toolCalls = JacksonHolder.mapper().convertValue(toolNode, new TypeReference<>() {
            });
        }
        if (content.isEmpty() && toolCalls == null) {
            return null;
        }
        return new StreamChunk(content, toolCalls);
    }

    private void emitFromJson(String text, StreamConsumer consumer) throws Exception {
        JsonNode data;
        try {
            data = JacksonHolder.mapper().readTree(text);
        } catch (Exception error) {
            throw new IllegalStateException("模型返回无法解析的内容");
        }
        JsonNode msg = data.path("choices").path(0).path("message");
        if (msg.isMissingNode() || msg.isNull()) {
            throw new IllegalStateException("模型返回结果为空");
        }
        if (msg.path("content").isTextual()) {
            String content = msg.get("content").asText();
            if (content != null && !content.isEmpty()) {
                consumer.accept(new StreamChunk(content, null));
            }
        }
        JsonNode toolNode = msg.get("tool_calls");
        if (toolNode != null && toolNode.isArray() && toolNode.size() > 0) {
            List<Map<String, Object>> calls = new ArrayList<>();
            int i = 0;
            for (JsonNode tc : toolNode) {
                Map<String, Object> item = JacksonHolder.mapper().convertValue(tc, new TypeReference<>() {
                });
                item.put("index", i++);
                calls.add(item);
            }
            consumer.accept(new StreamChunk("", calls));
        }
    }

    private String readUtf8(InputStream body) throws Exception {
        return new String(body.readAllBytes(), StandardCharsets.UTF_8);
    }

    private String readErrorBody(Object body) {
        try {
            if (body instanceof String text) {
                return text == null ? "" : text;
            }
            if (body instanceof InputStream in) {
                return new String(in.readAllBytes(), StandardCharsets.UTF_8);
            }
            return body == null ? "" : String.valueOf(body);
        } catch (Exception error) {
            return "";
        }
    }

    private double temperatureOf(AiConfig cfg) {
        BigDecimal value = cfg.getTemperature();
        return value == null ? 0.3D : value.doubleValue();
    }

    private int maxTokensOf(AiConfig cfg) {
        Integer value = cfg.getMaxTokens();
        return value == null || value <= 0 ? 1200 : value;
    }

    private IllegalStateException wrapNetwork(Exception error, boolean stream) {
        if (error instanceof IllegalStateException state) {
            return state;
        }
        Throwable cause = error;
        while (cause != null) {
            if (cause instanceof HttpTimeoutException) {
                return new IllegalStateException(stream ? "模型响应超时（120 秒），请稍后重试" : "模型响应超时（60 秒），请稍后重试");
            }
            if (cause instanceof ConnectException || String.valueOf(cause.getMessage()).contains("Connection refused")) {
                return new IllegalStateException("无法连接模型服务，请检查 API 地址是否正确");
            }
            cause = cause.getCause();
        }
        String message = error.getMessage();
        if (message != null && (message.contains("timed out") || message.contains("timeout") || message.contains("Timeout"))) {
            return new IllegalStateException(stream ? "模型响应超时（120 秒），请稍后重试" : "模型响应超时（60 秒），请稍后重试");
        }
        return new IllegalStateException("模型请求失败：" + (message == null ? "网络异常" : message));
    }

    @FunctionalInterface
    public interface StreamConsumer {
        void accept(StreamChunk chunk) throws Exception;
    }

    public record StreamChunk(String content, List<Map<String, Object>> toolCalls) {
    }
}
