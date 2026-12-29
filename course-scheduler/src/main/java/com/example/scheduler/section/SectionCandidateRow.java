package com.example.scheduler.section;

/**
 * 当前页教学班的候选批量查询结果行（含所属教学班主键，用于按班分组）。
 */
public record SectionCandidateRow(Long sectionId, Long slotId, String slotCode, Integer dayOfWeek,
                                  String periodCode, String startTime, String endTime, Integer penalty) {
}