package com.example.scheduler.term;

/**
 * 冻结成功响应。冻结只改变 frozen 标志，学期阶段仍为 PREPARING。
 */
public record FreezeResult(String termCode, String phase, boolean frozen, int sectionCount, int studentCount) {
}