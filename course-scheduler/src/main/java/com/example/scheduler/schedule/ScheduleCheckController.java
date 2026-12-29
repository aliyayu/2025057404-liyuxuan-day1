package com.example.scheduler.schedule;

import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 教务试排接口：POST /api/terms/{termId}/schedule/check（仅教务员 ADMIN，保留 CSRF 校验）。
 * 服务器完成检查后，无论是否可排都返回 HTTP 200，业务结果看响应体的 valid 与 conflicts。
 */
@RestController
@RequestMapping("/api/terms/{termId}/schedule")
public class ScheduleCheckController {

    private final ScheduleCheckService scheduleCheckService;

    public ScheduleCheckController(ScheduleCheckService scheduleCheckService) {
        this.scheduleCheckService = scheduleCheckService;
    }

    @PostMapping("/check")
    public ScheduleCheckResult check(@PathVariable String termId,
                                     @Valid @RequestBody ScheduleCheckRequest request) {
        return scheduleCheckService.check(termId, request);
    }
}