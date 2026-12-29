package com.example.scheduler.schedule;

import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 校验上下文：当前学期，以及按编号查询教师、行政班、教学班、候选、起止时间和教室信息的内存快照。
 * 所有取值方法只读内存 Map，不调用任何 Mapper，因此校验阶段可以完全离开数据库运行。
 */
public final class ScheduleContext {

    /**
     * 教学班信息。cohortCode 为空表示选修班（没有行政班），不能参与任何行政班分组。
     */
    public record Section(String code, String termCode, String teacherNo, String cohortCode,
                          String category, int capacity, int takenCount, String roomType) {
    }

    /**
     * 周时段信息：星期（1=周一…5=周五）、节次、起止时间（左闭右开）。
     */
    public record Slot(String code, String termCode, int weekday, String periodCode,
                       LocalTime startTime, LocalTime endTime) {
    }

    /**
     * 教室信息：校区、房号、类型、座位数。
     */
    public record Room(String code, String campus, String roomType, int capacity) {
    }

    private final String termCode;
    private final Map<String, Section> sections;
    private final Map<String, Slot> slots;
    private final Map<String, Room> rooms;
    private final Map<String, Set<String>> candidates;
    private final Set<String> teacherNos;
    private final Set<String> cohortCodes;
    /**
     * 预留：教学班 -> 实际修读学生学号列表。今天的人员冲突只使用教师和行政班，
     * 后续需要按学生逐人判断时直接从该结构读取，无需修改取值接口。
     */
    private final Map<String, List<String>> enrolledStudents;

    private ScheduleContext(Builder builder) {
        this.termCode = builder.termCode;
        this.sections = Collections.unmodifiableMap(new LinkedHashMap<>(builder.sections));
        this.slots = Collections.unmodifiableMap(new LinkedHashMap<>(builder.slots));
        this.rooms = Collections.unmodifiableMap(new LinkedHashMap<>(builder.rooms));
        Map<String, Set<String>> copiedCandidates = new LinkedHashMap<>();
        builder.candidates.forEach((key, value) -> copiedCandidates.put(key, Collections.unmodifiableSet(new LinkedHashSet<>(value))));
        this.candidates = Collections.unmodifiableMap(copiedCandidates);
        this.teacherNos = Collections.unmodifiableSet(new LinkedHashSet<>(builder.teacherNos));
        this.cohortCodes = Collections.unmodifiableSet(new LinkedHashSet<>(builder.cohortCodes));
        Map<String, List<String>> copiedStudents = new LinkedHashMap<>();
        builder.enrolledStudents.forEach((key, value) -> copiedStudents.put(key, List.copyOf(value)));
        this.enrolledStudents = Collections.unmodifiableMap(copiedStudents);
    }

    public static Builder builder(String termCode) {
        return new Builder(termCode);
    }

    public String termCode() {
        return termCode;
    }

    public Section section(String code) {
        return code == null ? null : sections.get(code);
    }

    public Slot slot(String code) {
        return code == null ? null : slots.get(code);
    }

    public Room room(String code) {
        return code == null ? null : rooms.get(code);
    }

    public Map<String, Section> sections() {
        return sections;
    }

    public Map<String, Slot> slots() {
        return slots;
    }

    public Map<String, Room> rooms() {
        return rooms;
    }

    public Set<String> candidatesOf(String sectionCode) {
        return candidates.getOrDefault(sectionCode, Set.of());
    }

    public boolean isCandidate(String sectionCode, String slotCode) {
        return candidatesOf(sectionCode).contains(slotCode);
    }

    public Map<String, Set<String>> candidates() {
        return candidates;
    }

    public Set<String> teacherNos() {
        return teacherNos;
    }

    public Set<String> cohortCodes() {
        return cohortCodes;
    }

    /**
     * 预留接口：按教学班查询实际修读学生编号；未传入时返回空列表。
     */
    public List<String> studentIdsOf(String sectionCode) {
        return enrolledStudents.getOrDefault(sectionCode, List.of());
    }

    public static final class Builder {
        private final String termCode;
        private final Map<String, Section> sections = new LinkedHashMap<>();
        private final Map<String, Slot> slots = new LinkedHashMap<>();
        private final Map<String, Room> rooms = new LinkedHashMap<>();
        private final Map<String, Set<String>> candidates = new LinkedHashMap<>();
        private final Set<String> teacherNos = new LinkedHashSet<>();
        private final Set<String> cohortCodes = new LinkedHashSet<>();
        private final Map<String, List<String>> enrolledStudents = new LinkedHashMap<>();

        private Builder(String termCode) {
            if (termCode == null || termCode.isBlank()) {
                throw new IllegalArgumentException("termCode 不能为空");
            }
            this.termCode = termCode;
        }

        public Builder section(Section section) {
            sections.put(section.code(), section);
            if (section.teacherNo() != null) {
                teacherNos.add(section.teacherNo());
            }
            if (section.cohortCode() != null) {
                cohortCodes.add(section.cohortCode());
            }
            return this;
        }

        public Builder section(String code, String teacherNo, String cohortCode, String category,
                               int capacity, int takenCount, String roomType) {
            return section(new Section(code, termCode, teacherNo, cohortCode, category, capacity, takenCount, roomType));
        }

        public Builder slot(Slot slot) {
            slots.put(slot.code(), slot);
            return this;
        }

        public Builder slot(String code, int weekday, String periodCode, LocalTime startTime, LocalTime endTime) {
            return slot(new Slot(code, termCode, weekday, periodCode, startTime, endTime));
        }

        public Builder slot(String code, String termCodeOfSlot, int weekday, String periodCode,
                            LocalTime startTime, LocalTime endTime) {
            return slot(new Slot(code, termCodeOfSlot, weekday, periodCode, startTime, endTime));
        }

        public Builder room(Room room) {
            rooms.put(room.code(), room);
            return this;
        }

        public Builder room(String code, String campus, String roomType, int capacity) {
            return room(new Room(code, campus, roomType, capacity));
        }

        public Builder candidate(String sectionCode, String... slotCodes) {
            Set<String> set = candidates.computeIfAbsent(sectionCode, key -> new LinkedHashSet<>());
            Collections.addAll(set, slotCodes);
            return this;
        }

        public Builder students(String sectionCode, List<String> studentIds) {
            enrolledStudents.put(sectionCode, new ArrayList<>(studentIds));
            return this;
        }

        public ScheduleContext build() {
            return new ScheduleContext(this);
        }
    }
}