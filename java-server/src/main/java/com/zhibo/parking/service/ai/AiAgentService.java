package com.zhibo.parking.service.ai;

import com.zhibo.parking.common.JacksonHolder;
import com.zhibo.parking.entity.AiConfig;
import com.zhibo.parking.security.CurrentUser;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

@Service
public class AiAgentService {

    private static final int MAX_ROUNDS = 6;

    private final LlmClient llmClient;
    private final AiToolService aiToolService;

    public AiAgentService(LlmClient llmClient, AiToolService aiToolService) {
        this.llmClient = llmClient;
        this.aiToolService = aiToolService;
    }

    public AgentResult run(AiConfig cfg, CurrentUser user, List<Map<String, Object>> history, String message, AgentHooks hooks) {
        AgentHooks h = hooks == null ? AgentHooks.NOOP : hooks;
        List<Map<String, Object>> messages = new ArrayList<>();
        messages.add(Map.of("role", "system", "content", buildSystemPrompt(user)));
        if (history != null) {
            messages.addAll(history);
        }
        messages.add(Map.of("role", "user", "content", message));

        List<Map<String, Object>> trace = new ArrayList<>();
        List<Map<String, Object>> navigate = new ArrayList<>();
        List<Map<String, Object>> downloads = new ArrayList<>();
        StringBuilder fullText = new StringBuilder();
        List<Map<String, Object>> tools = aiToolService.toolDefs();

        for (int round = 0; round < MAX_ROUNDS; round++) {
            if (h.isAborted()) {
                return new AgentResult(fullText.toString().trim(), trace, navigate, downloads, true);
            }
            StringBuilder roundText = new StringBuilder();
            List<Map<String, Object>> callsAcc = new ArrayList<>();
            llmClient.chatCompletionStream(cfg, messages, tools, chunk -> {
                if (chunk.content() != null && !chunk.content().isEmpty()) {
                    roundText.append(chunk.content());
                    fullText.append(chunk.content());
                    h.onDelta(chunk.content());
                }
                if (chunk.toolCalls() != null) {
                    mergeToolCalls(callsAcc, chunk.toolCalls());
                }
            }, h::isAborted);

            List<Map<String, Object>> calls = new ArrayList<>();
            for (Map<String, Object> call : callsAcc) {
                if (call != null) {
                    calls.add(call);
                }
            }
            if (calls.isEmpty()) {
                String reply = fullText.toString().trim();
                if (reply.isEmpty()) {
                    reply = "我暂时无法回答这个问题，请换一种说法试试。";
                }
                return new AgentResult(reply, trace, navigate, downloads, false);
            }

            Map<String, Object> assistant = new LinkedHashMap<>();
            assistant.put("role", "assistant");
            assistant.put("content", roundText.toString());
            assistant.put("tool_calls", calls);
            messages.add(assistant);

            for (Map<String, Object> call : calls) {
                Map<String, Object> fn = asMap(call.get("function"));
                String name = String.valueOf(fn.getOrDefault("name", ""));
                Map<String, Object> args;
                try {
                    args = JacksonHolder.parseMap(String.valueOf(fn.getOrDefault("arguments", "{}")));
                } catch (Exception error) {
                    args = Map.of();
                }
                Map<String, Object> result;
                try {
                    result = aiToolService.exec(name, args, user);
                } catch (Exception error) {
                    result = new LinkedHashMap<>();
                    result.put("ok", false);
                    result.put("summary", (AiToolService.TOOL_TITLES.getOrDefault(name, name)) + "执行失败");
                    result.put("error", error.getMessage() == null ? "执行失败" : error.getMessage());
                }
                Map<String, Object> toolInfo = new LinkedHashMap<>();
                toolInfo.put("name", name);
                toolInfo.put("title", AiToolService.TOOL_TITLES.getOrDefault(name, name));
                toolInfo.put("args", args);
                toolInfo.put("ok", !Boolean.FALSE.equals(result.get("ok")));
                Object summary = result.get("summary");
                if (summary == null) {
                    summary = result.get("error");
                }
                toolInfo.put("summary", summary == null ? "" : String.valueOf(summary));
                trace.add(toolInfo);
                h.onTool(toolInfo);
                Object nav = result.get("navigate");
                if (nav instanceof Map<?, ?> navMap) {
                    @SuppressWarnings("unchecked")
                    Map<String, Object> n = (Map<String, Object>) navMap;
                    navigate.add(n);
                    h.onNavigate(n);
                }
                Object download = result.get("download");
                if (download instanceof Map<?, ?> dlMap) {
                    @SuppressWarnings("unchecked")
                    Map<String, Object> d = (Map<String, Object>) dlMap;
                    downloads.add(d);
                    h.onDownload(d);
                }
                Map<String, Object> toolMsg = new LinkedHashMap<>();
                toolMsg.put("role", "tool");
                toolMsg.put("tool_call_id", call.get("id"));
                toolMsg.put("content", JacksonHolder.toJson(result));
                messages.add(toolMsg);
            }
        }

        String reply = fullText.toString().trim();
        if (!reply.isEmpty()) {
            reply = reply + "\n\n这个需求需要的操作步骤过多，已自动停止。请拆分成更简单的查询或操作后重试。";
        } else {
            reply = "这个需求需要的操作步骤过多，已自动停止。请拆分成更简单的查询或操作后重试。";
        }
        return new AgentResult(reply, trace, navigate, downloads, false);
    }

    private String buildSystemPrompt(CurrentUser user) {
        String time = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"));
        String roleText = user != null && user.isAdmin() ? "管理员" : "操作员";
        String name = user == null ? "" : user.name();
        String username = user == null ? "" : user.username();
        return """
                你是「智泊停车管理系统」内置的 AI 助手，服务于小区停车场日常管理。
                当前用户：%s（%s，%s）；当前时间：%s。

                ## 能力
                1. 数据查询：经营看板、车位、分区、车辆档案、进出记录、欠费、收入报表、月卡缴费记录、收费规则、操作日志、登录日志（仅管理员）、系统用户（仅管理员）。
                2. 业务办理：登记车辆、车辆入场、车辆出场、月卡续费、结清欠费、新增车位、新增分区、修改收费规则。写操作会真实写入数据库并记录操作日志。
                3. 页面导航：按用户意图调用 navigate_page 打开对应功能页面。

                ## 规则
                - 所有数据必须来自工具返回结果，禁止编造；查不到就如实说明。
                - 写操作前先确认必要参数（如车牌号、车主姓名、续费月数）；参数缺失时先询问用户，不要臆测。
                - 查询结果较多时只展示最关键的部分（最多 10 条），其余用"共 N 条"概括。
                - 金额保留两位小数；日期时间使用 YYYY-MM-DD HH:mm 格式。
                - 使用简体中文，回答简洁、结构清晰，可用短列表。
                - 不要输出工具调用的技术细节，用一句话说明查询或操作结果即可。
                """.formatted(name, username, roleText, time);
    }

    @SuppressWarnings("unchecked")
    private void mergeToolCalls(List<Map<String, Object>> acc, List<Map<String, Object>> deltas) {
        if (deltas == null) {
            return;
        }
        for (Map<String, Object> d : deltas) {
            int idx = d.get("index") instanceof Number number ? number.intValue() : acc.size();
            while (acc.size() <= idx) {
                acc.add(null);
            }
            Map<String, Object> item = acc.get(idx);
            if (item == null) {
                item = new LinkedHashMap<>();
                item.put("id", "");
                item.put("type", "function");
                Map<String, Object> fn = new LinkedHashMap<>();
                fn.put("name", "");
                fn.put("arguments", "");
                item.put("function", fn);
                acc.set(idx, item);
            }
            if (d.get("id") != null) {
                item.put("id", String.valueOf(d.get("id")));
            }
            if (d.get("type") != null) {
                item.put("type", String.valueOf(d.get("type")));
            }
            Map<String, Object> fn = (Map<String, Object>) item.get("function");
            Map<String, Object> deltaFn = asMap(d.get("function"));
            Object name = deltaFn.get("name");
            if (name != null) {
                String n = String.valueOf(name);
                String cur = String.valueOf(fn.getOrDefault("name", ""));
                if (cur.isEmpty()) {
                    fn.put("name", n);
                } else if (!cur.endsWith(n)) {
                    fn.put("name", cur + n);
                }
            }
            Object arguments = deltaFn.get("arguments");
            if (arguments != null) {
                fn.put("arguments", String.valueOf(fn.getOrDefault("arguments", "")) + arguments);
            }
        }
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> asMap(Object value) {
        if (value instanceof Map<?, ?> map) {
            return (Map<String, Object>) map;
        }
        return Map.of();
    }

    public record AgentResult(String reply,
                              List<Map<String, Object>> trace,
                              List<Map<String, Object>> navigate,
                              List<Map<String, Object>> downloads,
                              boolean aborted) {
    }

    public static class AgentHooks {
        public static final AgentHooks NOOP = new AgentHooks(c -> {
        }, t -> {
        }, n -> {
        }, d -> {
        }, () -> false);

        private final Consumer<String> onDelta;
        private final Consumer<Map<String, Object>> onTool;
        private final Consumer<Map<String, Object>> onNavigate;
        private final Consumer<Map<String, Object>> onDownload;
        private final BooleanSupplier aborted;

        public AgentHooks(Consumer<String> onDelta,
                          Consumer<Map<String, Object>> onTool,
                          Consumer<Map<String, Object>> onNavigate,
                          Consumer<Map<String, Object>> onDownload,
                          BooleanSupplier aborted) {
            this.onDelta = onDelta == null ? c -> {
            } : onDelta;
            this.onTool = onTool == null ? t -> {
            } : onTool;
            this.onNavigate = onNavigate == null ? n -> {
            } : onNavigate;
            this.onDownload = onDownload == null ? d -> {
            } : onDownload;
            this.aborted = aborted == null ? () -> false : aborted;
        }

        public void onDelta(String content) {
            onDelta.accept(content);
        }

        public void onTool(Map<String, Object> tool) {
            onTool.accept(tool);
        }

        public void onNavigate(Map<String, Object> nav) {
            onNavigate.accept(nav);
        }

        public void onDownload(Map<String, Object> download) {
            onDownload.accept(download);
        }

        public boolean isAborted() {
            return aborted.getAsBoolean();
        }
    }
}
