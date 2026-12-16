package com.xuelian.edumate.exercise;

import com.xuelian.edumate.common.ApiResult;
import com.xuelian.edumate.common.Guard;
import com.xuelian.edumate.common.PageResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** 练习浏览（FR-S-04 / FR-T-04 学生侧）。 */
@RestController
@RequestMapping("/api/exercises")
public class ExerciseController {

    private final ExerciseService exerciseService;
    private final Guard guard;

    public ExerciseController(ExerciseService exerciseService, Guard guard) {
        this.exerciseService = exerciseService;
        this.guard = guard;
    }

    @GetMapping
    public ApiResult list(@RequestParam(required = false) Long kpId,
                                      @RequestParam(required = false) Double difficulty,
                                      @RequestParam(required = false) String type,
                                      @RequestParam(required = false) String keyword,
                                      @RequestParam(required = false) Boolean onlyNew,
                                      @RequestParam(required = false) Long courseId,
                                      @RequestParam(defaultValue = "1") int page,
                                      @RequestParam(defaultValue = "10") int size) {
        return ApiResult.ok(exerciseService.list(guard.currentStudentId(), kpId, difficulty, type, keyword, onlyNew,
                courseId, page, size));
    }

    @GetMapping("/{exerciseId}")
    public ApiResult detail(@PathVariable long exerciseId) {
        guard.currentStudentId();
        Map<String, Object> data = exerciseService.detail(exerciseId, false);
        if (data == null) {
            throw com.xuelian.edumate.common.BizException.notFound(
                    com.xuelian.edumate.common.ErrorCodes.EXERCISE_NOT_FOUND, "题目不存在");
        }
        return ApiResult.ok(data);
    }
}
