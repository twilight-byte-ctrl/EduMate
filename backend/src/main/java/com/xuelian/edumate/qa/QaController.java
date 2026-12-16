package com.xuelian.edumate.qa;

import com.xuelian.edumate.common.ApiResult;
import com.xuelian.edumate.common.BizException;
import com.xuelian.edumate.common.ErrorCodes;
import com.xuelian.edumate.common.Guard;
import com.xuelian.edumate.common.PageResult;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.Map;

/** 智能答疑（FR-S-03）：同步问答、流式问答、历史与反馈。 */
@RestController
@RequestMapping("/api/qa")
public class QaController {

    private final QaService qaService;
    private final Guard guard;

    public QaController(QaService qaService, Guard guard) {
        this.qaService = qaService;
        this.guard = guard;
    }

    @PostMapping("/ask")
    public ApiResult ask(@RequestBody Map<String, Object> body) {
        String question = str(body.get("question"));
        if (question == null || question.isBlank()) {
            throw BizException.badRequest(ErrorCodes.QA_TOO_LONG, "问题不能为空");
        }
        Long exerciseId = body.get("exerciseId") instanceof Number n ? n.longValue() : null;
        Long courseId = body.get("courseId") instanceof Number n ? n.longValue() : null;
        String mode = str(body.get("mode"));
        return ApiResult.ok(qaService.ask(guard.currentStudentId(), question, exerciseId, mode, courseId));
    }

    @PostMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(@RequestBody Map<String, Object> body) {
        String question = str(body.get("question"));
        if (question == null || question.isBlank()) {
            throw BizException.badRequest(ErrorCodes.QA_TOO_LONG, "问题不能为空");
        }
        Long exerciseId = body.get("exerciseId") instanceof Number n ? n.longValue() : null;
        Long courseId = body.get("courseId") instanceof Number n ? n.longValue() : null;
        return qaService.stream(guard.currentStudentId(), question, exerciseId, courseId);
    }

    @GetMapping("/history")
    public ApiResult history(@RequestParam(defaultValue = "1") int page,
                                         @RequestParam(defaultValue = "10") int size) {
        return ApiResult.ok(qaService.history(guard.currentStudentId(), page, size));
    }

    @PostMapping("/{qaId}/feedback")
    public ApiResult feedback(@PathVariable long qaId, @RequestBody Map<String, Object> body) {
        Object raw = body.get("helpful");
        boolean helpful = raw instanceof Boolean b ? b : raw != null && "1".equals(String.valueOf(raw));
        return ApiResult.ok(qaService.feedback(guard.currentStudentId(), qaId, helpful));
    }

    private static String str(Object value) {
        return value == null ? null : String.valueOf(value);
    }
}
