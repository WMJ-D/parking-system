package com.zhibo.parking.common;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 把 MyBatis Map 结果整理成与 Node mysql2 dateStrings + 下划线字段一致的形态。
 */
public final class MapNormalize {

    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd");

    private MapNormalize() {
    }

    public static List<Map<String, Object>> list(List<Map<String, Object>> rows) {
        if (rows == null) {
            return List.of();
        }
        List<Map<String, Object>> out = new ArrayList<>(rows.size());
        for (Map<String, Object> row : rows) {
            out.add(one(row));
        }
        return out;
    }

    public static Map<String, Object> one(Map<String, Object> row) {
        Map<String, Object> out = new LinkedHashMap<>();
        if (row == null) {
            return out;
        }
        for (Map.Entry<String, Object> entry : row.entrySet()) {
            out.put(toSnake(String.valueOf(entry.getKey())), scalar(entry.getValue()));
        }
        return out;
    }

    public static Object scalar(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof LocalDateTime time) {
            return DATE_TIME.format(time);
        }
        if (value instanceof LocalDate date) {
            return DATE.format(date);
        }
        if (value instanceof Timestamp timestamp) {
            return DATE_TIME.format(timestamp.toLocalDateTime());
        }
        if (value instanceof Date date) {
            return DATE.format(date.toLocalDate());
        }
        if (value instanceof java.util.Date date) {
            return DATE_TIME.format(new Timestamp(date.getTime()).toLocalDateTime());
        }
        if (value instanceof BigDecimal decimal) {
            return decimal;
        }
        return value;
    }

    public static String toSnake(String key) {
        if (key == null || key.isEmpty()) {
            return key;
        }
        if (key.indexOf('_') >= 0) {
            return key;
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < key.length(); i++) {
            char c = key.charAt(i);
            if (Character.isUpperCase(c)) {
                if (i > 0) {
                    sb.append('_');
                }
                sb.append(Character.toLowerCase(c));
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }
}
