package com.example.scheduler.schedule;

import java.util.List;

/**
 * 试排结果：只有最终冲突列表为空时 valid 才为 true。
 */
public record ScheduleCheckResult(boolean valid, List<Conflict> conflicts) {
}