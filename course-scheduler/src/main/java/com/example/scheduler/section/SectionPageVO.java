package com.example.scheduler.section;

import java.util.List;

/**
 * 教学班分页结果：total 是本学期满足筛选条件的教学班总数（不是联表候选行数），
 * items 为当前页教学班，每个班携带完整候选列表（不受 weekday 筛选影响）。
 */
public record SectionPageVO(int page, int pageSize, long total, long totalPages, List<SectionDetailVO> items) {
}