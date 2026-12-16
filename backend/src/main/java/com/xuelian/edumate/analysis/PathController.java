package com.xuelian.edumate.analysis;

import com.xuelian.edumate.common.ApiResult;
import com.xuelian.edumate.common.Guard;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** 学习路径（FR-S-02）。 */
@RestController
@RequestMapping("/api/path")
public class PathController {

    private final PathService pathService;
    private final Guard guard;

    public PathController(PathService pathService, Guard guard) {
        this.pathService = pathService;
        this.guard = guard;
    }

    @GetMapping("/today")
    public ApiResult today(@RequestParam(required = false) Long courseId) {
        return ApiResult.ok(pathService.today(guard.currentStudentId(), courseId));
    }

    @PostMapping("/tasks/{kpId}/skip")
    public ApiResult skip(@PathVariable long kpId) {
        pathService.skip(guard.currentStudentId(), kpId);
        return ApiResult.ok(true);
    }

    @GetMapping("/history")
    public ApiResult history(@RequestParam(defaultValue = "7") int days,
                             @RequestParam(required = false) Long courseId) {
        return ApiResult.ok(pathService.history(guard.currentStudentId(), courseId, days));
    }
}
