package com.xuelian.edumate.exercise;

import com.xuelian.edumate.common.ApiResult;
import com.xuelian.edumate.common.BizException;
import com.xuelian.edumate.common.ErrorCodes;
import com.xuelian.edumate.common.Guard;
import com.xuelian.edumate.common.PageResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 答题与错题本（FR-S-04 / FR-S-05）。 */
@RestController
@RequestMapping("/api")
public class AnswerController {

    private final AnswerService answerService;
    private final AssignmentSubmissionService assignmentService;
    private final Guard guard;

    public AnswerController(AnswerService answerService, AssignmentSubmissionService assignmentService, Guard guard) {
        this.answerService = answerService;
        this.assignmentService = assignmentService;
        this.guard = guard;
    }

    /** 我的作业列表（含提交状态与得分）。 */
    @GetMapping("/student/assignments")
    public ApiResult assignments(@RequestParam(defaultValue = "1") int page,
                                 @RequestParam(defaultValue = "10") int size) {
        return ApiResult.ok(assignmentService.list(guard.currentStudentId(), page, size));
    }

    /** 作业详情（题干不含答案与解析，防止泄题）。 */
    @GetMapping("/student/assignments/{id}")
    public ApiResult assignment(@PathVariable long id) {
        return ApiResult.ok(assignmentService.detail(guard.currentStudentId(), id));
    }

    /** 提交作业：逐题判分，可重复提交（已批改后不可再交）。 */
    @PostMapping("/student/assignments/{id}/submit")
    public ApiResult submitAssignment(@PathVariable long id, @RequestBody Map<String, Object> body) {
        Object raw = body.get("answers");
        List<Map<String, Object>> answers = new java.util.ArrayList<>();
        if (raw instanceof List<?> list) {
            for (Object item : list) {
                if (item instanceof Map<?, ?> map) {
                    Map<String, Object> one = new LinkedHashMap<>();
                    map.forEach((k, v) -> one.put(String.valueOf(k), v));
                    answers.add(one);
                }
            }
        }
        return ApiResult.ok(assignmentService.submit(guard.currentStudentId(), id, answers));
    }

    @PostMapping("/answers")
    public ApiResult submit(@RequestBody Map<String, Object> body) {
        long exerciseId = ((Number) body.getOrDefault("exerciseId", 0)).longValue();
        if (exerciseId <= 0) {
            throw BizException.badRequest(ErrorCodes.ANSWER_INVALID, "exerciseId 不能为空");
        }
        Object raw = body.get("answer");
        String answer = raw == null ? "" : toAnswerText(raw);
        Integer duration = body.get("durationSec") instanceof Number n ? n.intValue() : null;
        return ApiResult.ok(answerService.submit(guard.currentStudentId(), exerciseId, answer, duration));
    }

    /** 多选题前端提交的是数组（如 ["A","C"]），统一拼成 "A,C" 交给判分逻辑；其它题型原样转字符串。 */
    private String toAnswerText(Object raw) {
        if (raw instanceof java.util.Collection<?> list) {
            return list.stream().map(item -> item == null ? "" : String.valueOf(item))
                    .filter(s -> !s.isBlank())
                    .collect(java.util.stream.Collectors.joining(","));
        }
        if (raw instanceof Object[] array) {
            return java.util.Arrays.stream(array).map(item -> item == null ? "" : String.valueOf(item))
                    .filter(s -> !s.isBlank())
                    .collect(java.util.stream.Collectors.joining(","));
        }
        return String.valueOf(raw);
    }

    @GetMapping("/answers/history")
    public ApiResult history(@RequestParam(defaultValue = "1") int page,
                                         @RequestParam(defaultValue = "10") int size,
                                         @RequestParam(required = false) Long courseId) {
        return ApiResult.ok(answerService.history(guard.currentStudentId(), courseId, page, size));
    }

    @GetMapping("/mistakes")
    public ApiResult mistakes(@RequestParam(required = false) Long kpId,
                                          @RequestParam(required = false) Long courseId,
                                          @RequestParam(defaultValue = "1") int page,
                                          @RequestParam(defaultValue = "10") int size) {
        return ApiResult.ok(answerService.mistakes(guard.currentStudentId(), kpId, courseId, page, size));
    }

    /** 前端演示用：题目列表上的高频知识点提示（与练习详情同源，减少一次请求）。 */
    @GetMapping("/answers/hint")
    public ApiResult hint(@RequestParam long exerciseId) {
        guard.currentStudentId();
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("exerciseId", exerciseId);
        data.put("tip", "先独立思考，再对照解析；错题会自动进入错题本并按错因归类。");
        return ApiResult.ok(data);
    }
}
