package com.zhibo.parking.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.zhibo.parking.common.BizException;
import com.zhibo.parking.common.JacksonHolder;
import com.zhibo.parking.common.JsonMaps;
import com.zhibo.parking.entity.AiConfig;
import com.zhibo.parking.entity.AiConversation;
import com.zhibo.parking.entity.AiMessage;
import com.zhibo.parking.mapper.AiConfigMapper;
import com.zhibo.parking.mapper.AiConversationMapper;
import com.zhibo.parking.mapper.AiMessageMapper;
import com.zhibo.parking.security.AuthContext;
import com.zhibo.parking.security.CurrentUser;
import com.zhibo.parking.service.ai.AiAgentService;
import com.zhibo.parking.service.ai.LlmClient;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class AiService {

    public static final int MAX_MESSAGE_LEN = 2000;
    public static final int MAX_HISTORY = 20;

    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final AiConfigMapper aiConfigMapper;
    private final AiConversationMapper conversationMapper;
    private final AiMessageMapper messageMapper;
    private final AiAgentService agentService;
    private final LlmClient llmClient;
    private final OpLogService opLogService;

    public AiService(AiConfigMapper aiConfigMapper,
                     AiConversationMapper conversationMapper,
                     AiMessageMapper messageMapper,
                     AiAgentService agentService,
                     LlmClient llmClient,
                     OpLogService opLogService) {
        this.aiConfigMapper = aiConfigMapper;
        this.conversationMapper = conversationMapper;
        this.messageMapper = messageMapper;
        this.agentService = agentService;
        this.llmClient = llmClient;
        this.opLogService = opLogService;
    }

    public Map<String, Object> getConfigView() {
        AiConfig cfg = getConfig();
        if (cfg == null) {
            return JsonMaps.of("configured", false, "enabled", false);
        }
        boolean configured = notBlank(cfg.getBaseUrl()) && notBlank(cfg.getApiKey()) && notBlank(cfg.getModel());
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("base_url", cfg.getBaseUrl());
        data.put("api_key_masked", maskKey(cfg.getApiKey()));
        data.put("model", cfg.getModel());
        data.put("temperature", cfg.getTemperature() == null ? 0.3 : cfg.getTemperature().doubleValue());
        data.put("max_tokens", cfg.getMaxTokens());
        data.put("enabled", cfg.getEnabled() != null && cfg.getEnabled() != 0);
        data.put("configured", configured);
        data.put("updated_at", cfg.getUpdatedAt() == null ? null : DATE_TIME.format(cfg.getUpdatedAt()));
        return data;
    }

    public Map<String, Object> saveConfig(Map<String, Object> body) {
        CurrentUser user = AuthContext.require();
        Map<String, Object> payload = body == null ? Map.of() : body;
        AiConfig cur = getConfig();
        if (cur == null) {
            cur = new AiConfig();
            cur.setId(1);
        }
        String baseUrl = String.valueOf(payload.getOrDefault("base_url", nvl(cur.getBaseUrl()))).trim().replaceAll("/+$", "");
        String model = String.valueOf(payload.getOrDefault("model", nvl(cur.getModel()))).trim();
        int enabled = payload.get("enabled") == null ? 1 : (isTruthy(payload.get("enabled")) ? 1 : 0);
        String apiKey = cur.getApiKey() == null ? "" : cur.getApiKey();
        Object incomingObj = payload.get("api_key");
        String incoming = incomingObj == null ? "" : String.valueOf(incomingObj).trim();
        if (!incoming.isEmpty() && !"__CLEAR__".equals(incoming) && !incoming.contains("****")) {
            apiKey = incoming;
        }
        if ("__CLEAR__".equals(incoming)) {
            apiKey = "";
        }
        double temperature = payload.get("temperature") != null
                ? toDouble(payload.get("temperature"))
                : (cur.getTemperature() == null ? 0.3 : cur.getTemperature().doubleValue());
        int maxTokens = payload.get("max_tokens") != null
                ? (int) toDouble(payload.get("max_tokens"))
                : (cur.getMaxTokens() == null ? 1200 : cur.getMaxTokens());

        if (!baseUrl.matches("(?i)^https?://.+")) {
            throw new BizException("API 地址需以 http:// 或 https:// 开头");
        }
        if (model.isEmpty()) {
            throw new BizException("请填写模型名称");
        }
        if (apiKey.isEmpty()) {
            throw new BizException("请填写 API Key");
        }
        if (temperature < 0 || temperature > 2) {
            throw new BizException("温度需在 0~2 之间");
        }
        if (maxTokens < 64 || maxTokens > 8192) {
            throw new BizException("最大回复长度需在 64~8192 之间");
        }

        cur.setBaseUrl(baseUrl);
        cur.setApiKey(apiKey);
        cur.setModel(model);
        cur.setTemperature(BigDecimal.valueOf(temperature));
        cur.setMaxTokens(maxTokens);
        cur.setEnabled(enabled);
        if (aiConfigMapper.selectById(1) == null) {
            aiConfigMapper.insert(cur);
        } else {
            aiConfigMapper.updateById(cur);
        }
        opLogService.log(user.username(), "配置 AI 助手", baseUrl + " " + model);
        return JsonMaps.of("api_key_masked", maskKey(apiKey), "configured", true, "enabled", enabled != 0);
    }

    public Map<String, Object> testConfig(Map<String, Object> body) {
        Map<String, Object> payload = body == null ? Map.of() : body;
        AiConfig cur = getConfig();
        AiConfig cfg = new AiConfig();
        cfg.setBaseUrl(String.valueOf(payload.getOrDefault("base_url", cur == null ? "" : nvl(cur.getBaseUrl()))).trim());
        String incoming = payload.get("api_key") == null ? "" : String.valueOf(payload.get("api_key")).trim();
        String apiKey = (incoming.isEmpty() || incoming.contains("****"))
                ? (cur == null ? "" : nvl(cur.getApiKey()))
                : incoming;
        cfg.setApiKey(apiKey);
        cfg.setModel(String.valueOf(payload.getOrDefault("model", cur == null ? "" : nvl(cur.getModel()))).trim());
        cfg.setTemperature(BigDecimal.ZERO);
        cfg.setMaxTokens(32);
        if (!notBlank(cfg.getBaseUrl()) || !notBlank(cfg.getApiKey()) || !notBlank(cfg.getModel())) {
            throw new BizException("请先填写 API 地址、API Key 和模型名称");
        }
        long started = System.currentTimeMillis();
        Map<String, Object> msg = llmClient.chatCompletion(cfg, List.of(Map.of("role", "user", "content", "请只回复两个字：正常")), List.of());
        String reply = msg.get("content") == null ? "" : String.valueOf(msg.get("content"));
        if (reply.length() > 200) {
            reply = reply.substring(0, 200);
        }
        return JsonMaps.of("ms", System.currentTimeMillis() - started, "reply", reply);
    }

    public List<Map<String, Object>> listConversations() {
        CurrentUser user = AuthContext.require();
        LambdaQueryWrapper<AiConversation> qw = new LambdaQueryWrapper<>();
        qw.eq(AiConversation::getUserId, user.id())
                .orderByDesc(AiConversation::getUpdatedAt)
                .orderByDesc(AiConversation::getId)
                .last("LIMIT 50");
        List<Map<String, Object>> list = new ArrayList<>();
        for (AiConversation row : conversationMapper.selectList(qw)) {
            list.add(JsonMaps.of(
                    "id", row.getId(),
                    "title", row.getTitle(),
                    "created_at", row.getCreatedAt() == null ? null : DATE_TIME.format(row.getCreatedAt()),
                    "updated_at", row.getUpdatedAt() == null ? null : DATE_TIME.format(row.getUpdatedAt())
            ));
        }
        return list;
    }

    public Map<String, Object> conversationDetail(Long id) {
        CurrentUser user = AuthContext.require();
        AiConversation conv = conversationMapper.selectById(id);
        if (conv == null || conv.getUserId() == null || conv.getUserId() != user.id()) {
            throw new BizException("会话不存在");
        }
        LambdaQueryWrapper<AiMessage> qw = new LambdaQueryWrapper<>();
        qw.eq(AiMessage::getConversationId, conv.getId()).orderByAsc(AiMessage::getId);
        List<Map<String, Object>> messages = new ArrayList<>();
        for (AiMessage m : messageMapper.selectList(qw)) {
            messages.add(JsonMaps.of(
                    "id", m.getId(),
                    "role", m.getRole(),
                    "content", m.getContent(),
                    "meta", parseMeta(m.getMeta()),
                    "created_at", m.getCreatedAt() == null ? null : DATE_TIME.format(m.getCreatedAt())
            ));
        }
        return JsonMaps.of(
                "conversation", JsonMaps.of(
                        "id", conv.getId(),
                        "title", conv.getTitle(),
                        "created_at", conv.getCreatedAt() == null ? null : DATE_TIME.format(conv.getCreatedAt()),
                        "updated_at", conv.getUpdatedAt() == null ? null : DATE_TIME.format(conv.getUpdatedAt())
                ),
                "messages", messages
        );
    }

    public void deleteConversation(Long id) {
        CurrentUser user = AuthContext.require();
        LambdaQueryWrapper<AiConversation> qw = new LambdaQueryWrapper<>();
        qw.eq(AiConversation::getId, id).eq(AiConversation::getUserId, user.id());
        if (conversationMapper.delete(qw) == 0) {
            throw new BizException("会话不存在");
        }
    }

    public PreparedChat prepareChat(Map<String, Object> body) {
        CurrentUser user = AuthContext.require();
        Map<String, Object> payload = body == null ? Map.of() : body;
        String message = payload.get("message") == null ? "" : String.valueOf(payload.get("message")).trim();
        long conversationId = payload.get("conversationId") == null ? 0 : (long) toDouble(payload.get("conversationId"));
        if (message.isEmpty()) {
            throw new ChatError("请输入问题", false);
        }
        if (message.length() > MAX_MESSAGE_LEN) {
            throw new ChatError("问题过长，请控制在 " + MAX_MESSAGE_LEN + " 字以内", false);
        }
        AiConfig cfg = getConfig();
        if (cfg == null || cfg.getEnabled() == null || cfg.getEnabled() == 0
                || !notBlank(cfg.getBaseUrl()) || !notBlank(cfg.getApiKey()) || !notBlank(cfg.getModel())) {
            throw new ChatError("尚未配置可用的大模型，请先在 AI 设置中填写 API 地址、API Key 和模型名称", true);
        }
        AiConversation conv = null;
        if (conversationId > 0) {
            conv = conversationMapper.selectById(conversationId);
            if (conv != null && !Long.valueOf(user.id()).equals(conv.getUserId())) {
                conv = null;
            }
        }
        if (conv == null) {
            String title = message.replaceAll("\\s+", " ");
            if (title.length() > 30) {
                title = title.substring(0, 30);
            }
            conv = new AiConversation();
            conv.setUserId(user.id());
            conv.setTitle(title);
            conversationMapper.insert(conv);
            conversationId = conv.getId();
        } else {
            conversationId = conv.getId();
        }

        LambdaQueryWrapper<AiMessage> histQw = new LambdaQueryWrapper<>();
        histQw.eq(AiMessage::getConversationId, conversationId)
                .in(AiMessage::getRole, "user", "assistant")
                .orderByDesc(AiMessage::getId)
                .last("LIMIT " + MAX_HISTORY);
        List<AiMessage> histRows = messageMapper.selectList(histQw);
        List<Map<String, Object>> history = new ArrayList<>();
        for (int i = histRows.size() - 1; i >= 0; i--) {
            AiMessage m = histRows.get(i);
            if (m.getContent() != null && !m.getContent().isBlank()) {
                history.add(Map.of("role", m.getRole(), "content", m.getContent()));
            }
        }
        AiMessage userMsg = new AiMessage();
        userMsg.setConversationId(conversationId);
        userMsg.setRole("user");
        userMsg.setContent(message);
        messageMapper.insert(userMsg);
        return new PreparedChat(cfg, conversationId, history, message, user);
    }

    public void persistAssistant(long conversationId, String reply, List<Map<String, Object>> trace,
                                 List<Map<String, Object>> navigate, List<Map<String, Object>> downloads) {
        AiMessage msg = new AiMessage();
        msg.setConversationId(conversationId);
        msg.setRole("assistant");
        msg.setContent(reply);
        msg.setMeta(JacksonHolder.toJson(JsonMaps.of("trace", trace, "navigate", navigate, "downloads", downloads)));
        messageMapper.insert(msg);
        AiConversation conv = conversationMapper.selectById(conversationId);
        if (conv != null) {
            conv.setUpdatedAt(java.time.LocalDateTime.now());
            conversationMapper.updateById(conv);
        }
    }

    public Map<String, Object> chat(Map<String, Object> body) {
        PreparedChat prepared = prepareChat(body);
        AiAgentService.AgentResult result = agentService.run(
                prepared.cfg(), prepared.user(), prepared.history(), prepared.message(), AiAgentService.AgentHooks.NOOP);
        persistAssistant(prepared.conversationId(), result.reply(), result.trace(), result.navigate(), result.downloads());
        return JsonMaps.of(
                "conversationId", prepared.conversationId(),
                "reply", result.reply(),
                "trace", result.trace(),
                "navigate", result.navigate(),
                "downloads", result.downloads()
        );
    }

    public AiConfig getConfig() {
        return aiConfigMapper.selectById(1);
    }

    public static String maskKey(String key) {
        if (key == null || key.isEmpty()) {
            return "";
        }
        if (key.length() <= 8) {
            return "****";
        }
        return key.substring(0, 4) + "****" + key.substring(key.length() - 4);
    }

    private Object parseMeta(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return JacksonHolder.mapper().readValue(raw, Object.class);
        } catch (Exception error) {
            return null;
        }
    }

    private static boolean notBlank(String value) {
        return value != null && !value.isBlank();
    }

    private static String nvl(String value) {
        return value == null ? "" : value;
    }

    private static boolean isTruthy(Object value) {
        if (value == null) {
            return false;
        }
        if (value instanceof Boolean bool) {
            return bool;
        }
        if (value instanceof Number number) {
            return number.intValue() != 0;
        }
        String text = String.valueOf(value);
        return "true".equalsIgnoreCase(text) || "1".equals(text);
    }

    private static double toDouble(Object value) {
        if (value instanceof Number number) {
            return number.doubleValue();
        }
        try {
            return Double.parseDouble(String.valueOf(value));
        } catch (Exception error) {
            return 0;
        }
    }

    public record PreparedChat(AiConfig cfg, long conversationId, List<Map<String, Object>> history,
                               String message, CurrentUser user) {
    }

    public static class ChatError extends RuntimeException {
        private final boolean needConfig;

        public ChatError(String message, boolean needConfig) {
            super(message);
            this.needConfig = needConfig;
        }

        public boolean isNeedConfig() {
            return needConfig;
        }
    }
}
