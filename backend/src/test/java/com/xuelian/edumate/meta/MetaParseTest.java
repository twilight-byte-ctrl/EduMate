package com.xuelian.edumate.meta;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 知识点前驱编码解析单元测试（"1,2" / "[1, 2]" / 分号分隔 / 脏数据容错）。 */
class MetaParseTest {

    @Test
    @DisplayName("空值与空白返回空列表")
    void nullAndBlank() {
        assertTrue(MetaService.parseIds(null).isEmpty());
        assertTrue(MetaService.parseIds("   ").isEmpty());
    }

    @Test
    @DisplayName("逗号、分号、方括号混合分隔")
    void mixedSeparators() {
        assertEquals(List.of(1L, 2L, 3L), MetaService.parseIds("[1, 2];3"));
        assertEquals(List.of(5L, 6L), MetaService.parseIds("5;6"));
    }

    @Test
    @DisplayName("非法片段被忽略而不是抛异常")
    void ignoresIllegalParts() {
        assertEquals(List.of(7L), MetaService.parseIds("abc,7,,,"));
    }
}