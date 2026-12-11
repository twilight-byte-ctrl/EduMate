package com.xuelian.edumate.common;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;

/** 轻量 JSON 工具（与 Spring 的 ObjectMapper 解耦，便于单元测试）。 */
public final class Jsons {

    public static final ObjectMapper MAPPER = new ObjectMapper()
            .registerModule(new JavaTimeModule())
            .configure(com.fasterxml.jackson.databind.DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    private Jsons() {
    }

    public static String str(Object value) {
        try {
            return MAPPER.writeValueAsString(value);
        } catch (Exception e) {
            throw new IllegalStateException("JSON 序列化失败", e);
        }
    }

    public static JsonNode node(String json) {
        try {
            return MAPPER.readTree(json);
        } catch (Exception e) {
            throw new IllegalArgumentException("JSON 解析失败", e);
        }
    }

    public static <T> T parse(String json, Class<T> type) {
        try {
            return MAPPER.readValue(json, type);
        } catch (Exception e) {
            throw new IllegalArgumentException("JSON 解析失败", e);
        }
    }

    public static <T> T parse(String json, TypeReference<T> type) {
        try {
            return MAPPER.readValue(json, type);
        } catch (Exception e) {
            throw new IllegalArgumentException("JSON 解析失败", e);
        }
    }

    /** 安全解析，失败返回 null。 */
    public static JsonNode nodeOrNull(String json) {
        try {
            return json == null || json.isBlank() ? null : MAPPER.readTree(json);
        } catch (Exception e) {
            return null;
        }
    }

    public static String write(Object value) {
        return str(value);
    }

    /** 解析 JSON 数组为节点列表，非法返回空列表。 */
    public static java.util.List<JsonNode> array(String json) {
        JsonNode node = nodeOrNull(json);
        if (node == null || !node.isArray()) {
            return java.util.List.of();
        }
        java.util.List<JsonNode> list = new java.util.ArrayList<>();
        node.forEach(list::add);
        return list;
    }

    /** 读取节点指定字段的文本值。 */
    public static String str(JsonNode node, String field) {
        JsonNode value = node == null ? null : node.get(field);
        return value == null || value.isNull() ? "" : value.asText();
    }
}