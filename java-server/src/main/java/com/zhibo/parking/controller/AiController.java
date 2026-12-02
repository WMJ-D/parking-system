package com.zhibo.parking.controller;

import com.zhibo.parking.common.ApiResponse;
import com.zhibo.parking.common.JacksonHolder;
import com.zhibo.parking.security.RequireAdmin;
import com.zhibo.parking.service.AiService;
import com.zhibo.parking.service.ai.AiAgentService;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.io.PrintWriter;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

@RestController
@RequestMapping("/api/ai")
public class AiController {

    private static final Logger log = LoggerFactory.getLogger(AiController.class);
    private static final int HEARTBEAT_MS = 15_000;

    private final AiService aiService;
    private final AiAgentService agentService;

    public AiController(AiService aiService, AiAgentService agentService) {
        this.aiService = aiService;
        this.agentService = agentService;
    }

    @GetMapping("/config")
    public ApiResponse<Map<String, Object>> config() {
        return ApiResponse.ok(aiService.getConfigView());
    }

    @PutMapping("/config")
    @RequireAdmin
    public ApiResponse<Map<String, Object>> saveConfig(@RequestBody(required = false) Map<String, Object> body) {
        return ApiResponse.ok(aiService.saveConfig(body));
    }

    @PostMapping("/config/test")
    @RequireAdmin
    public ApiResponse<Map<String, Object>> testConfig(@RequestBody(required = false) Map<String, Object> body) {
        try {
            return ApiResponse.ok(aiService.testConfig(body));
        } catch (AiService.ChatError error) {
            return failChat(error);
        } catch (IllegalStateException error) {
            return ApiResponse.fail(error.getMessage());
        }
    }

    @GetMapping("/conversations")
    public ApiResponse<List<Map<String, Object>>> conversations() {
        return ApiResponse.ok(aiService.listConversations());
    }

    @GetMapping("/conversations/{id}")
    public ApiResponse<Map<String, Object>> conversation(@PathVariable Long id) {
        return ApiResponse.ok(aiService.conversationDetail(id));
    }

    @DeleteMapping("/conversations/{id}")
    public ApiResponse<Void> deleteConversation(@PathVariable Long id) {
        aiService.deleteConversation(id);
        return ApiResponse.ok();
    }

    @PostMapping("/chat")
    public ApiResponse<Map<String, Object>> chat(@RequestBody(required = false) Map<String, Object> body) {
        try {
            return ApiResponse.ok(aiService.chat(body));
        } catch (AiService.ChatError error) {
            return failChat(error);
        } catch (IllegalStateException error) {
            log.error("[ai] chat error: {}", error.getMessage());
            return ApiResponse.fail(error.getMessage() == null ? "AI 服务异常，请稍后重试" : error.getMessage());
        }
    }

    @PostMapping("/chat/stream")
    public void chatStream(@RequestBody(required = false) Map<String, Object> body,
                           HttpServletResponse response) throws IOException {
        AiService.PreparedChat prepared;
        try {
            prepared = aiService.prepareChat(body);
        } catch (AiService.ChatError error) {
            writeJson(response, failChat(error));
            return;
        } catch (Exception error) {
            writeJson(response, ApiResponse.fail(error.getMessage() == null ? "请求失败" : error.getMessage()));
            return;
        }

        response.setContentType("text/event-stream; charset=utf-8");
        response.setHeader("Cache-Control", "no-cache, no-transform");
        response.setHeader("Connection", "keep-alive");
        response.setHeader("X-Accel-Buffering", "no");
        response.flushBuffer();

        AtomicBoolean closed = new AtomicBoolean(false);
        PrintWriter writer = response.getWriter();
        Thread heartbeat = new Thread(() -> {
            while (!closed.get()) {
                try {
                    Thread.sleep(HEARTBEAT_MS);
                    synchronized (writer) {
                        if (!closed.get()) {
                            writer.write(": ping\n\n");
                            writer.flush();
                        }
                    }
                } catch (InterruptedException error) {
                    Thread.currentThread().interrupt();
                    return;
                } catch (Exception ignored) {
                    return;
                }
            }
        }, "ai-sse-heartbeat");
        heartbeat.setDaemon(true);
        heartbeat.start();

        try {
            send(writer, closed, "meta", Map.of("conversationId", prepared.conversationId()));
            AiAgentService.AgentHooks hooks = new AiAgentService.AgentHooks(
                    content -> send(writer, closed, "delta", Map.of("content", content)),
                    tool -> send(writer, closed, "tool", tool),
                    nav -> send(writer, closed, "navigate", nav),
                    download -> send(writer, closed, "download", download),
                    closed::get
            );
            AiAgentService.AgentResult result = agentService.run(
                    prepared.cfg(), prepared.user(), prepared.history(), prepared.message(), hooks);
            aiService.persistAssistant(prepared.conversationId(), result.reply(), result.trace(), result.navigate(), result.downloads());
            send(writer, closed, "done", Map.of(
                    "reply", result.reply(),
                    "trace", result.trace(),
                    "navigate", result.navigate(),
                    "downloads", result.downloads()
            ));
        } catch (Exception error) {
            log.error("[ai] stream error: {}", error.getMessage());
            send(writer, closed, "error", Map.of("message", error.getMessage() == null ? "AI 服务异常" : error.getMessage()));
        } finally {
            closed.set(true);
            heartbeat.interrupt();
            try {
                writer.flush();
            } catch (Exception ignored) {
            }
        }
    }

    private void send(PrintWriter writer, AtomicBoolean closed, String event, Object data) {
        if (closed.get()) {
            return;
        }
        synchronized (writer) {
            writer.write("event: " + event + "\n");
            writer.write("data: " + JacksonHolder.toJson(data) + "\n\n");
            writer.flush();
        }
    }

    private ApiResponse<Map<String, Object>> failChat(AiService.ChatError error) {
        if (error.isNeedConfig()) {
            return ApiResponse.fail(error.getMessage(), Map.of("needConfig", true));
        }
        return ApiResponse.fail(error.getMessage());
    }

    private void writeJson(HttpServletResponse response, ApiResponse<?> body) throws IOException {
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write(JacksonHolder.toJson(body));
    }
}
