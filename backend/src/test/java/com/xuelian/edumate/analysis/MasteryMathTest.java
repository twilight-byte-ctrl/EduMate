package com.xuelian.edumate.analysis;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 掌握度公式单元测试：M' = α × 近 N 次正确率 + (1-α) × M。
 * 对应需求 D-02 与设计说明书中「掌握度递推」一节。
 */
class MasteryMathTest {

    private static final double ALPHA = 0.3;

    @Test
    @DisplayName("单步递推：初值 0.5、本次正确率 0.6 → 0.53")
    void singleStepBlend() {
        assertEquals(0.53, MasteryService.blend(0.5, 0.6, ALPHA), 1e-9);
    }

    @Test
    @DisplayName("连续答对 20 次后掌握度收敛到 1")
    void convergesToOneOnAllCorrect() {
        double mastery = 0.5;
        for (int i = 0; i < 20; i++) {
            mastery = MasteryService.blend(mastery, 1.0, ALPHA);
        }
        assertTrue(mastery > 0.999, "掌握度应收敛到 1，实际 " + mastery);
    }

    @Test
    @DisplayName("连续答错 20 次后掌握度收敛到 0")
    void convergesToZeroOnAllWrong() {
        double mastery = 0.5;
        for (int i = 0; i < 20; i++) {
            mastery = MasteryService.blend(mastery, 0.0, ALPHA);
        }
        assertTrue(mastery < 0.001, "掌握度应收敛到 0，实际 " + mastery);
    }

    @Test
    @DisplayName("结果截断在 [0,1] 并保留三位小数")
    void clampsAndRounds() {
        assertEquals(1.0, MasteryService.blend(0.95, 1.0, 1.0), 1e-9);
        assertEquals(0.0, MasteryService.blend(0.05, 0.0, 1.0), 1e-9);
        assertEquals(0.667, MasteryService.round(0.666666), 1e-9);
    }
}