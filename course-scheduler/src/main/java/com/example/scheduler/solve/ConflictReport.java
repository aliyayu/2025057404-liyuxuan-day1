package com.example.scheduler.solve;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

/**
 * 无解诊断 / 不可用位置的冲突证据：
 * 哪个教学班、在哪个候选时段和教室、被哪条硬规则挡住、对方教学班和资源是什么。
 * 与第 2 天 {@link com.example.scheduler.schedule.Conflict} 对应，但额外带上受阻候选的具体时段与教室。
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ConflictReport(
        String sectionCode,
        String slotCode,
        String roomCode,
        String code,
        List<String> otherSections,
        String resource,
        String actual,
        String required) {

    public ConflictReport {
        otherSections = otherSections == null ? List.of() : List.copyOf(otherSections);
    }

    public String dedupeKey() {
        return sectionCode + "|" + slotCode + "|" + roomCode + "|" + code + "|"
                + String.join(",", otherSections) + "|" + (resource == null ? "" : resource)
                + "|" + (actual == null ? "" : actual) + "|" + (required == null ? "" : required);
    }
}