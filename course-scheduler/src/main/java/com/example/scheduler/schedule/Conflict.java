package com.example.scheduler.schedule;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 校验冲突明细：哪条规则没有通过、涉及哪些教学班、哪项资源、换场实际与至少需要的分钟数。
 * 重叠类与单条非法类冲突没有分钟数，序列化时省略为 null 的字段。
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record Conflict(String code, List<String> sections, String resource,
                       Integer actualMinutes, Integer requiredMinutes) {

    public static final String INVALID_ASSIGNMENT = "INVALID_ASSIGNMENT";
    public static final String ROOM_TYPE = "ROOM_TYPE";
    public static final String ROOM_CAPACITY = "ROOM_CAPACITY";
    public static final String TEACHER_OVERLAP = "TEACHER_OVERLAP";
    public static final String ROOM_OVERLAP = "ROOM_OVERLAP";
    public static final String COHORT_OVERLAP = "COHORT_OVERLAP";
    public static final String TRAVEL_GAP = "TRAVEL_GAP";

    /**
     * 稳定排序：教学班编码（第一节、第二节）、错误码、资源类型、资源编号。
     */
    public static final Comparator<Conflict> STABLE_ORDER = Comparator
            .comparing((Conflict c) -> sectionAt(c, 0))
            .thenComparing(c -> sectionAt(c, 1))
            .thenComparing(Conflict::code)
            .thenComparingInt(c -> resourceTypeRank(c.code()))
            .thenComparing(c -> c.resource() == null ? "" : c.resource());

    public Conflict {
        sections = sections == null ? List.of() : List.copyOf(sections);
    }

    /**
     * 去重依据：错误码 + 双方教学班编码 + 资源编号。
     * 资源类型已经包含在错误码中（TEACHER_OVERLAP / ROOM_OVERLAP / COHORT_OVERLAP / ROOM_TYPE / ROOM_CAPACITY 等）。
     */
    public String dedupeKey() {
        return code + "|" + String.join(",", sections) + "|" + (resource == null ? "" : resource);
    }

    /**
     * 先按 dedupeKey 去重（保留首次出现），再按 STABLE_ORDER 稳定排序。
     */
    public static List<Conflict> normalize(List<Conflict> raw) {
        Map<String, Conflict> unique = new LinkedHashMap<>();
        for (Conflict conflict : raw) {
            unique.putIfAbsent(conflict.dedupeKey(), conflict);
        }
        return unique.values().stream().sorted(STABLE_ORDER).toList();
    }

    private static String sectionAt(Conflict conflict, int index) {
        return index < conflict.sections().size() ? conflict.sections().get(index) : "";
    }

    private static int resourceTypeRank(String code) {
        return switch (code) {
            case TEACHER_OVERLAP, TRAVEL_GAP -> 1;
            case ROOM_OVERLAP, ROOM_TYPE, ROOM_CAPACITY -> 2;
            case COHORT_OVERLAP -> 3;
            default -> 4;
        };
    }
}