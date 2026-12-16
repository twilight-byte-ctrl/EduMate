package com.xuelian.edumate.report;

import com.xuelian.edumate.common.ApiResult;
import com.xuelian.edumate.common.CurrentUser;
import com.xuelian.edumate.common.Guard;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** 学习报告与学习提醒（FR-S-05 / FR-S-06）。 */
@RestController
@RequestMapping("/api")
public class ReportController {

    private final ReportService reportService;
    private final NotificationService notificationService;
    private final Guard guard;

    public ReportController(ReportService reportService, NotificationService notificationService, Guard guard) {
        this.reportService = reportService;
        this.notificationService = notificationService;
        this.guard = guard;
    }

    @GetMapping("/reports/weekly")
    public ApiResult weekly(@RequestParam(required = false) Long courseId) {
        return ApiResult.ok(reportService.weekly(guard.currentStudentId(), courseId));
    }

    @GetMapping("/reports/monthly")
    public ApiResult monthly(@RequestParam(required = false) Long courseId) {
        return ApiResult.ok(reportService.monthly(guard.currentStudentId(), courseId));
    }

    @GetMapping("/reports/student/summary")
    public ApiResult studentSummary(@RequestParam(required = false, defaultValue = "week") String range,
                                    @RequestParam(required = false) Long courseId) {
        long studentId = guard.currentStudentId();
        return ApiResult.ok("month".equalsIgnoreCase(range)
                ? reportService.monthly(studentId, courseId) : reportService.weekly(studentId, courseId));
    }

    @GetMapping("/notifications")
    public ApiResult notifications(@RequestParam(required = false) String type,
                                                        @RequestParam(defaultValue = "1") int page,
                                                        @RequestParam(defaultValue = "10") int size) {
        return ApiResult.ok(notificationService.list(CurrentUser.require().id(), type, page, size));
    }

    @PostMapping("/notifications/{id}/read")
    public ApiResult read(@PathVariable long id) {
        return ApiResult.ok(notificationService.markRead(CurrentUser.require().id(), id));
    }

    @PostMapping("/notifications/read-all")
    public ApiResult readAll() {
        return ApiResult.ok(notificationService.markAllRead(CurrentUser.require().id()));
    }
}
