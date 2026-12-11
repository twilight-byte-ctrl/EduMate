package com.xuelian.edumate.exercise;

import com.xuelian.edumate.common.ApiResult;
import com.xuelian.edumate.common.BizException;
import com.xuelian.edumate.common.ErrorCodes;
import com.xuelian.edumate.common.Guard;
import com.xuelian.edumate.common.PageResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/** 答题与错题本（FR-S-04 / FR-S-05）。 */
@RestController
@RequestMapping("/api")
public class AnswerController {

    private final AnswerService answerService;
    private final Guard guard;

    public AnswerController(AnswerService answerService, Guard guard) {
        this.answerService = answerService;
        this.guard = guard;
    }

    @PostMapping("/answers")
    public ApiResult submit(@RequestBody Map<String, Object> body) {
        long exerciseId = ((Number) body.getOrDefault("exerciseId", 0)).longValue();
        if (exerciseId <= 0) {
            throw BizException.badRequest(ErrorCodes.ANSWER_INVALID, "exerciseId 不能为空");
        }
        Object raw = body.get("answer");
        String answer = raw == null ? "" : String.valueOf(raw);
        Integer duration = body.get("durationSec") instanceof Number n ? n.intValue() : null;
        return ApiResult.ok(answerService.submit(guard.currentStudentId(), exerciseId, answer, duration));
    }

    @GetMapping("/answers/history")
    public ApiResult history(@RequestParam(defaultValue = "1") int page,
                                         @RequestParam(defaultValue = "10") int size) {
        return ApiResult.ok(answerService.history(guard.currentStudentId(), page, size));
    }

    @GetMapping("/mistakes")
    public ApiResult mistakes(@RequestParam(required = false) Long kpId,
                                          @RequestParam(defaultValue = "1") int page,
                                          @RequestParam(defaultValue = "10") int size) {
        return ApiResult.ok(answerService.mistakes(guard.currentStudentId(), kpId, page, size));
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
