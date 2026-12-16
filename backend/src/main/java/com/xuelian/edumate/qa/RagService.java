package com.xuelian.edumate.qa;

import com.xuelian.edumate.common.Sql;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 知识库检索（简单 BM25，中文按二元切分 + 英文单词切分）。 */
@Service
public class RagService {

    private final Sql sql;

    public RagService(Sql sql) {
        this.sql = sql;
    }

    /**
     * 带相关度门限的检索：只有同时满足「词项覆盖率」与「BM25 分数」的片段才算命中，
     * 避免模板化知识点文本用“复杂度/判断/错误”这类泛词把任何问题都匹配进 Top-K。
     */
    public List<Map<String, Object>> searchRelevant(long courseId, String query, int topK) {
        return search(courseId, query, topK, 0.2, 0.45);
    }

    public List<Map<String, Object>> search(long courseId, String query, int topK) {
        return search(courseId, query, topK, 0, 0);
    }

    public List<Map<String, Object>> search(long courseId, String query, int topK,
                                            double minCoverage, double minScore) {
        List<Map<String, Object>> chunks = sql.rows("""
                SELECT id, title, content, source FROM knowledge_base WHERE course_id = ? ORDER BY id
                """, courseId);
        if (chunks.isEmpty()) {
            return List.of();
        }
        List<Set<String>> docs = new ArrayList<>();
        Map<String, Integer> df = new HashMap<>();
        int totalLength = 0;
        for (Map<String, Object> chunk : chunks) {
            Set<String> terms = terms(String.valueOf(chunk.get("title")) + " " + chunk.get("content"));
            docs.add(terms);
            for (String term : terms) {
                df.merge(term, 1, Integer::sum);
            }
            totalLength += String.valueOf(chunk.get("content")).length();
        }
        double avgLength = Math.max(1, totalLength / (double) chunks.size());
        Set<String> queryTerms = terms(query);
        List<Map<String, Object>> scored = new ArrayList<>();
        for (int i = 0; i < chunks.size(); i++) {
            Map<String, Object> chunk = chunks.get(i);
            String content = String.valueOf(chunk.get("content"));
            Set<String> docTerms = docs.get(i);
            double score = 0;
            int matched = 0;
            for (String term : queryTerms) {
                if (docTerms.contains(term)) {
                    matched++;
                    double idf = Math.log(1 + (chunks.size() - df.getOrDefault(term, 0) + 0.5) / (df.getOrDefault(term, 0) + 0.5));
                    double tf = 1.0 / (1.0 + 0.5 * content.length() / avgLength);
                    score += idf * tf;
                }
            }
            double coverage = queryTerms.isEmpty() ? 0 : matched / (double) queryTerms.size();
            if (score <= 0 || score < minScore || coverage < minCoverage) {
                continue;
            }
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", chunk.get("id"));
            item.put("title", chunk.get("title"));
            item.put("content", content);
            item.put("snippet", snippet(content, queryTerms));
            item.put("score", Math.round(score * 1000.0) / 1000.0);
            item.put("coverage", Math.round(coverage * 1000.0) / 1000.0);
            item.put("source", chunk.get("source"));
            scored.add(item);
        }
        scored.sort((a, b) -> Double.compare((double) b.get("score"), (double) a.get("score")));
        return scored.subList(0, Math.min(topK, scored.size()));
    }

    private String snippet(String content, Set<String> queryTerms) {
        int pos = -1;
        for (String term : queryTerms) {
            int idx = content.indexOf(term);
            if (idx >= 0 && (pos < 0 || idx < pos)) {
                pos = idx;
            }
        }
        int start = Math.max(0, pos < 0 ? 0 : pos - 40);
        int end = Math.min(content.length(), start + 160);
        return content.substring(start, end) + (end < content.length() ? "…" : "");
    }

    /** 中文二元切分 + 拉丁单词，过滤单字停用词。 */
    static Set<String> terms(String text) {
        Set<String> result = new HashSet<>();
        if (text == null) {
            return result;
        }
        String lower = text.toLowerCase();
        StringBuilder latin = new StringBuilder();
        StringBuilder han = new StringBuilder();
        for (char c : lower.toCharArray()) {
            if (c >= 0x4e00 && c <= 0x9fff) {
                if (!latin.isEmpty()) {
                    addLatin(result, latin);
                }
                han.append(c);
            } else if (Character.isLetterOrDigit(c)) {
                if (!han.isEmpty()) {
                    addHan(result, han);
                }
                latin.append(c);
            } else {
                if (!latin.isEmpty()) {
                    addLatin(result, latin);
                }
                if (!han.isEmpty()) {
                    addHan(result, han);
                }
            }
        }
        if (!latin.isEmpty()) {
            addLatin(result, latin);
        }
        if (!han.isEmpty()) {
            addHan(result, han);
        }
        return result;
    }

    private static void addLatin(Set<String> result, StringBuilder buffer) {
        if (buffer.length() >= 2) {
            result.add(buffer.toString());
        }
        buffer.setLength(0);
    }

    private static void addHan(Set<String> result, StringBuilder buffer) {
        String s = buffer.toString();
        if (s.length() == 1) {
            result.add(s);
        }
        for (int i = 0; i + 1 < s.length(); i++) {
            result.add(s.substring(i, i + 2));
        }
        buffer.setLength(0);
    }
}