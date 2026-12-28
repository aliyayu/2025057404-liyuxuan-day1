package com.example.scheduler.section;

/**
 * 教学班候选时段视图对象。
 */
public record SectionCandidateVO(Long slotId, String slotCode, Integer dayOfWeek, String periodCode,
                                 String startTime, String endTime, Integer penalty) {
}