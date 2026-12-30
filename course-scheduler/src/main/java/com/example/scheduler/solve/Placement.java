package com.example.scheduler.solve;

import com.example.scheduler.schedule.Assignment;

import java.time.LocalTime;
import java.util.Comparator;

/**
 * 一个「教学班 × 候选时段 × 合规教室」组成的可选位置。
 *
 * <p>同时保存业务编码（给第 2 天纯内存校验器使用）和数据库主键（给方案明细落库使用），
 * 以及教师、行政班、校区和候选罚分。罚分按教学班计一次，与教室无关。
 */
public record Placement(
        Long sectionId, String sectionCode,
        String teacherNo, String cohortCode,
        Long slotId, String slotCode, int weekday, LocalTime startTime, LocalTime endTime,
        Long roomId, String roomCode, String campus,
        int penalty) {

    /** 转成第 2 天校验器认得的安排（业务编码）。 */
    public Assignment assignment() {
        return new Assignment(sectionCode, slotCode, roomCode);
    }

    /**
     * 班内固定顺序：罚分 → 星期 → 开始时间 → 教室编码 → 教室主键（教室编码相同时按主键兜底）。
     */
    public static final Comparator<Placement> STABLE_ORDER = Comparator
            .comparingInt(Placement::penalty)
            .thenComparingInt(Placement::weekday)
            .thenComparing(Placement::startTime)
            .thenComparing(Placement::roomCode)
            .thenComparing(Placement::roomId);
}