package com.xuelian.edumate.common;

import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Component;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * JdbcTemplate 薄封装：统一把列名转成 camelCase，空结果返回 null，插入返回自增主键。
 * 数据访问层刻意保持轻量（见设计说明书 4.2 节“为什么不用 JPA”）。
 */
@Component
public class Sql {

    private final JdbcTemplate jdbc;

    public Sql(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public JdbcTemplate jdbc() {
        return jdbc;
    }

    public List<Map<String, Object>> rows(String sql, Object... args) {
        return jdbc.query(sql, (rs, rowNum) -> readRow(rs), args);
    }

    public Map<String, Object> row(String sql, Object... args) {
        List<Map<String, Object>> list = rows(sql, args);
        return list.isEmpty() ? null : list.get(0);
    }

    public <T> T scalar(String sql, Class<T> type, Object... args) {
        try {
            return jdbc.queryForObject(sql, type, args);
        } catch (EmptyResultDataAccessException e) {
            return null;
        }
    }

    public long count(String sql, Object... args) {
        Long value = scalar(sql, Long.class, args);
        return value == null ? 0L : value;
    }

    public int update(String sql, Object... args) {
        return jdbc.update(sql, args);
    }

    /** 批量插入/更新：args 为参数数组列表。 */
    public int[] batch(String sql, List<Object[]> rows) {
        if (rows == null || rows.isEmpty()) {
            return new int[0];
        }
        return jdbc.batchUpdate(sql, rows);
    }

    public long insert(String sql, Object... args) {
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbc.update(con -> {
            PreparedStatement ps = con.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
            for (int i = 0; i < args.length; i++) {
                ps.setObject(i + 1, args[i]);
            }
            return ps;
        }, keyHolder);
        Number key;
        try {
            key = keyHolder.getKey();
        } catch (Exception e) {
            // 复合主键或字符串主键（如 system_config）无法取数字主键，视为无需返回自增值
            key = null;
        }
        return key == null ? -1L : key.longValue();
    }

    /** 简单分页查询：select 语句不含 LIMIT，由本方法拼接。 */
    public PageResult<Map<String, Object>> page(String selectSql, String countSql, int page, int size, Object... args) {
        int p = Math.max(1, page);
        int s = Math.max(1, Math.min(200, size));
        long total = count(countSql, args);
        if (total == 0) {
            return PageResult.empty(p, s);
        }
        List<Object> params = new ArrayList<>(List.of(args));
        params.add(s);
        params.add((p - 1) * s);
        return PageResult.of(rows(selectSql + " LIMIT ? OFFSET ?", params.toArray()), total, p, s);
    }

    private static Map<String, Object> readRow(ResultSet rs) throws SQLException {
        ResultSetMetaData md = rs.getMetaData();
        Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 1; i <= md.getColumnCount(); i++) {
            map.put(camel(md.getColumnLabel(i)), normalize(rs.getObject(i)));
        }
        return map;
    }

    public static String camel(String label) {
        String lower = label.toLowerCase();
        StringBuilder sb = new StringBuilder(lower.length());
        boolean upper = false;
        for (char c : lower.toCharArray()) {
            if (c == '_') {
                upper = true;
            } else if (upper) {
                sb.append(Character.toUpperCase(c));
                upper = false;
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    private static Object normalize(Object value) {
        if (value instanceof java.sql.Timestamp ts) {
            return ts.toLocalDateTime();
        }
        if (value instanceof java.sql.Date d) {
            return d.toLocalDate();
        }
        if (value instanceof java.sql.Time t) {
            return t.toLocalTime();
        }
        if (value instanceof Byte b) {
            return b.intValue();
        }
        if (value instanceof Boolean b) {
            return b ? 1 : 0;
        }
        return value;
    }

    /** 构建有序 Map，允许 null 值（Map.of 不允许）。 */
    public static Map<String, Object> map(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) {
            m.put(String.valueOf(kv[i]), kv[i + 1]);
        }
        return m;
    }

    public static long asLong(Object value, long defaultValue) {
        if (value instanceof Number n) {
            return n.longValue();
        }
        if (value != null) {
            try {
                return Long.parseLong(value.toString());
            } catch (NumberFormatException ignored) {
                return defaultValue;
            }
        }
        return defaultValue;
    }

    public static double asDouble(Object value, double defaultValue) {
        if (value instanceof Number n) {
            return n.doubleValue();
        }
        if (value != null) {
            try {
                return Double.parseDouble(value.toString());
            } catch (NumberFormatException ignored) {
                return defaultValue;
            }
        }
        return defaultValue;
    }
}