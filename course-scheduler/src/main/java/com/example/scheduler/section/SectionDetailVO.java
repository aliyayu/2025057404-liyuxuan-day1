package com.example.scheduler.section;

import java.util.List;

/**
 * 教学班详情视图对象：创建接口与详情接口共用。
 */
public record SectionDetailVO(Long id, String termCode, String code,
                              String courseCode, String courseName, Integer credits,
                              String teacherNo, String teacherName,
                              String category, String cohortCode,
                              Integer capacity, Integer takenCount, String roomType,
                              List<SectionCandidateVO> candidates) {
}