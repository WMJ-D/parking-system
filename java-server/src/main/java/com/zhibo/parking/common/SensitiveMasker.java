package com.zhibo.parking.common;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.Iterator;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public final class SensitiveMasker {

    private static final Set<String> KEYS = Set.of(
            "password", "oldpassword", "newpassword", "confirmpassword",
            "api_key", "apikey", "token", "refreshtoken", "authorization", "secret");
    private static final int MAX_TEXT = 4000;

    private SensitiveMasker() {
    }

    public static String maskJson(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        JsonNode node = JacksonHolder.parseLenient(raw);
        if (node == null) {
            return cut(raw);
        }
        return cut(JacksonHolder.toJson(maskNode(node)));
    }

    public static String maskText(String raw) {
        return cut(raw == null ? "" : raw);
    }

    public static Object maskNode(JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        if (node.isObject()) {
            ObjectNode copy = JacksonHolder.mapper().createObjectNode();
            Iterator<Map.Entry<String, JsonNode>> it = node.fields();
            while (it.hasNext()) {
                Map.Entry<String, JsonNode> entry = it.next();
                if (isSensitive(entry.getKey())) {
                    copy.put(entry.getKey(), "******");
                } else {
                    copy.set(entry.getKey(), JacksonHolder.mapper().valueToTree(maskNode(entry.getValue())));
                }
            }
            return copy;
        }
        if (node.isArray()) {
            ArrayNode arr = JacksonHolder.mapper().createArrayNode();
            for (JsonNode item : node) {
                arr.add(JacksonHolder.mapper().valueToTree(maskNode(item)));
            }
            return arr;
        }
        if (node.isNumber()) {
            return node.numberValue();
        }
        if (node.isBoolean()) {
            return node.booleanValue();
        }
        return node.asText();
    }

    private static boolean isSensitive(String key) {
        if (key == null) {
            return false;
        }
        String k = key.toLowerCase(Locale.ROOT).replace("-", "").replace("_", "");
        return KEYS.contains(k);
    }

    private static String cut(String text) {
        if (text.length() <= MAX_TEXT) {
            return text;
        }
        return text.substring(0, MAX_TEXT) + "...(truncated)";
    }
}
