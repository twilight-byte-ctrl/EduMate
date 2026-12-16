package com.xuelian.edumate.analysis;

import com.xuelian.edumate.common.ApiResult;
import com.xuelian.edumate.common.Guard;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** 个性化推荐（FR-S-04 / D-03）。 */
@RestController
@RequestMapping("/api/recommend")
public class RecommendController {

    private final RecommendService recommendService;
    private final Guard guard;

    public RecommendController(RecommendService recommendService, Guard guard) {
        this.recommendService = recommendService;
        this.guard = guard;
    }

    @GetMapping("/exercises")
    public ApiResult exercises(@RequestParam(defaultValue = "10") int count,
                               @RequestParam(required = false) Long courseId) {
        return ApiResult.ok(recommendService.recommend(guard.currentStudentId(), count, courseId));
    }

    @GetMapping("/explain/{exerciseId}")
    public ApiResult explain(@PathVariable long exerciseId) {
        return ApiResult.ok(recommendService.explain(guard.currentStudentId(), exerciseId));
    }

    @GetMapping("/explain")
    public ApiResult explainByQuery(@RequestParam long exerciseId) {
        return ApiResult.ok(recommendService.explain(guard.currentStudentId(), exerciseId));
    }
}
