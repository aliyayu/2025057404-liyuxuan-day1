package com.example.scheduler.solve;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * 被排除的「教学班 × 候选时段 × 教室」组合及其原因。
 * 教学班、时段一定存在且为候选关系；排除只来自单项校验器发现的教室类型或容量硬限制。
 *
 * @param code     错误码：ROOM_TYPE / ROOM_CAPACITY
 * @param actual   实际值：教室类型（如 NORMAL）或教室座位数（如 39）
 * @param required 所需值：教学班要求的类型（如 LAB）或人数上限（如 40）
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ExcludedPlacement(
        String sectionCode,
        String slotCode,
        String roomCode,
        String code,
        String actual,
        String required) {
}