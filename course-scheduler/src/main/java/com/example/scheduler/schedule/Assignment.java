package com.example.scheduler.schedule;

/**
 * 一条上课安排：哪个教学班、在哪个时段、用哪间教室。
 * 三个标识均使用业务编码（如 E01 / TUE-P2 / E201），与接口请求示例保持一致。
 */
public record Assignment(String sectionId, String slotId, String roomId) {
}