package com.example.scheduler.section;

/**
 * 分页主查询的结果行：一个教学班一行（候选不在主查询里连接，避免一对多把分页位置撑大）。
 */
public record SectionPageRow(Long id, Long termId, String code,
                             Long courseId, String courseCode, String courseName, Integer credits,
                             Long teacherId, String teacherNo, String teacherName,
                             String category, Long cohortId, String cohortCode,
                             Integer capacity, Integer takenCount, String roomType) {
}