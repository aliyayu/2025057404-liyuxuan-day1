package com.example.scheduler.schedule;

import java.time.Duration;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * 课表规则校验器（纯 Java，不依赖 Spring / MyBatis / 数据库）。
 *
 * <p>规则分为三类：
 * <ol>
 *   <li>单条安排合法性：引用存在、学期一致、候选关系、教室类型、教室座位数上限；</li>
 *   <li>同一天时间重叠：同教师 / 同教室 / 同非空行政班（左闭右开区间，端点相接不算重叠）；</li>
 *   <li>跨校区通勤：同一天、不重叠、跨校区、共同教师或行政班，间隔小于 30 分钟报 TRAVEL_GAP。</li>
 * </ol>
 *
 * <p>checkAdd（加入一节新课）与 checkAll（检查整张课表）共用 validateSingle 与 comparePair：
 * checkAdd = 新安排的单条检查 + 与已有安排的成对检查；checkAll = 每条安排单条检查 + 组内两两检查。
 * 求解器尝试放置一节课时看到硬冲突即可放弃；整表检查则保留所有仍有完整比较信息的条目继续参与后续检查。
 */
public final class ScheduleValidator {

    /** 跨校区换场至少需要的分钟数（含等于 30 分钟通过）。 */
    public static final int MIN_TRAVEL_MINUTES = 30;

    private ScheduleValidator() {
    }

    /**
     * 判断加入一节新课是否可行：返回 next 自身的单条问题、重复安排问题以及与 existing 每一条的成对冲突。
     * existing 中已有的冲突不重复报告。
     */
    public static List<Conflict> checkAdd(ScheduleContext context, List<Assignment> existing, Assignment next) {
        Objects.requireNonNull(context, "context 不能为空");
        Objects.requireNonNull(next, "next 不能为空");
        List<Assignment> existingList = existing == null ? List.of() : existing;
        List<Conflict> conflicts = new ArrayList<>(validateSingle(context, next));

        String nextSection = next.sectionId();
        if (isPresent(nextSection)) {
            for (Assignment other : existingList) {
                if (other != null && nextSection.equals(other.sectionId())) {
                    conflicts.add(new Conflict(Conflict.INVALID_ASSIGNMENT, List.of(nextSection),
                            nextSection, null, null));
                    break;
                }
            }
        }
        for (Assignment other : existingList) {
            if (other != null) {
                comparePair(context, other, next, conflicts);
            }
        }
        return Conflict.normalize(conflicts);
    }

    /**
     * 检查整张课表：单条合法性 + 重复教学班 + 组内两两比较。
     * 一条安排即使单条不合法或已与前面冲突，只要比较信息完整仍参与后续成对检查；
     * 缺少教学班/时段/教室引用的条目无法形成完整比较信息，只报告其自身的 INVALID_ASSIGNMENT。
     */
    public static List<Conflict> checkAll(ScheduleContext context, List<Assignment> items) {
        Objects.requireNonNull(context, "context 不能为空");
        List<Assignment> list = items == null ? List.of() : items;
        List<Conflict> conflicts = new ArrayList<>();

        Set<String> seenSections = new HashSet<>();
        for (Assignment item : list) {
            if (item == null) {
                continue;
            }
            conflicts.addAll(validateSingle(context, item));
            String sectionCode = item.sectionId();
            if (isPresent(sectionCode) && !seenSections.add(sectionCode)) {
                // 同一教学班在周课表最多出现一次，后续重复出现逐次标记（去重后只保留一条）
                conflicts.add(new Conflict(Conflict.INVALID_ASSIGNMENT, List.of(sectionCode),
                        sectionCode, null, null));
            }
        }
        for (int i = 0; i < list.size(); i++) {
            Assignment left = list.get(i);
            if (left == null) {
                continue;
            }
            for (int j = i + 1; j < list.size(); j++) {
                Assignment right = list.get(j);
                if (right != null) {
                    comparePair(context, left, right, conflicts);
                }
            }
        }
        return Conflict.normalize(conflicts);
    }

    /**
     * 单条安排合法性：先查引用是否存在，再查学期、候选关系、教室类型与容量。
     */
    static List<Conflict> validateSingle(ScheduleContext context, Assignment assignment) {
        List<Conflict> conflicts = new ArrayList<>();
        String sectionCode = assignment.sectionId();
        String slotCode = assignment.slotId();
        String roomCode = assignment.roomId();
        List<String> involved = isPresent(sectionCode) ? List.of(sectionCode) : List.of();

        ScheduleContext.Section section = isPresent(sectionCode) ? context.section(sectionCode) : null;
        ScheduleContext.Slot slot = isPresent(slotCode) ? context.slot(slotCode) : null;
        ScheduleContext.Room room = isPresent(roomCode) ? context.room(roomCode) : null;

        // 1. 引用存在性：缺少的编号就是有问题的对象
        if (section == null) {
            conflicts.add(new Conflict(Conflict.INVALID_ASSIGNMENT, involved, safe(sectionCode), null, null));
        }
        if (slot == null) {
            conflicts.add(new Conflict(Conflict.INVALID_ASSIGNMENT, involved, safe(slotCode), null, null));
        }
        if (room == null) {
            conflicts.add(new Conflict(Conflict.INVALID_ASSIGNMENT, involved, safe(roomCode), null, null));
        }

        boolean sectionInTerm = section != null && context.termCode().equals(section.termCode());
        boolean slotInTerm = slot != null && context.termCode().equals(slot.termCode());

        // 2. 学期一致性
        if (section != null && !sectionInTerm) {
            conflicts.add(new Conflict(Conflict.INVALID_ASSIGNMENT, List.of(section.code()),
                    section.code(), null, null));
        }
        if (slot != null && !slotInTerm) {
            conflicts.add(new Conflict(Conflict.INVALID_ASSIGNMENT, involved, slot.code(), null, null));
        }

        // 3. 候选关系（仅在学期一致时判断；非候选时段不能安排）
        if (sectionInTerm && slotInTerm && !context.isCandidate(section.code(), slot.code())) {
            conflicts.add(new Conflict(Conflict.INVALID_ASSIGNMENT, List.of(section.code()),
                    slot.code(), null, null));
        }

        // 4. 教室类型与容量（容量按教学班人数上限判断，与当前已选人数无关）
        if (section != null && room != null) {
            if (!section.roomType().equals(room.roomType())) {
                conflicts.add(new Conflict(Conflict.ROOM_TYPE, List.of(section.code()),
                        room.code(), null, null));
            }
            if (room.capacity() < section.capacity()) {
                conflicts.add(new Conflict(Conflict.ROOM_CAPACITY, List.of(section.code()),
                        room.code(), null, null));
            }
        }
        return conflicts;
    }

    /**
     * 两条安排的成对比较：
     * 同一天且左闭右开区间重叠 -> 教师/教室/非空行政班三种重叠分别报告，不再检查通勤；
     * 同一天、不重叠、跨校区且共享教师或行政班 -> 间隔小于 30 分钟报告 TRAVEL_GAP。
     */
    static void comparePair(ScheduleContext context, Assignment left, Assignment right, List<Conflict> out) {
        // 同一教学班重复出现只报告 INVALID_ASSIGNMENT，不与自身比较出“自己和自己冲突”
        if (isPresent(left.sectionId()) && left.sectionId().equals(right.sectionId())) {
            return;
        }
        ScheduleContext.Section sectionA = isPresent(left.sectionId()) ? context.section(left.sectionId()) : null;
        ScheduleContext.Section sectionB = isPresent(right.sectionId()) ? context.section(right.sectionId()) : null;
        ScheduleContext.Slot slotA = isPresent(left.slotId()) ? context.slot(left.slotId()) : null;
        ScheduleContext.Slot slotB = isPresent(right.slotId()) ? context.slot(right.slotId()) : null;
        if (sectionA == null || sectionB == null || slotA == null || slotB == null) {
            return;
        }
        if (slotA.weekday() != slotB.weekday()) {
            return; // 不同日期不构成同一时间窗内的重叠或通勤
        }

        LocalTime startA = slotA.startTime();
        LocalTime endA = slotA.endTime();
        LocalTime startB = slotB.startTime();
        LocalTime endB = slotB.endTime();
        // 左闭右开：startA < endB && startB < endA；首尾相接（startB == endA）不算重叠
        boolean overlap = startA.isBefore(endB) && startB.isBefore(endA);
        List<String> pair = orderedPair(left.sectionId(), right.sectionId());

        if (overlap) {
            if (sameTeacher(sectionA, sectionB)) {
                out.add(new Conflict(Conflict.TEACHER_OVERLAP, pair, sectionA.teacherNo(), null, null));
            }
            if (isPresent(left.roomId()) && left.roomId().equals(right.roomId())) {
                out.add(new Conflict(Conflict.ROOM_OVERLAP, pair, left.roomId(), null, null));
            }
            if (sameCohort(sectionA, sectionB)) {
                out.add(new Conflict(Conflict.COHORT_OVERLAP, pair, sectionA.cohortCode(), null, null));
            }
            return; // 时间已重叠时只报告重叠，不再报告通勤
        }

        // 不重叠：只有共同教师或行政班且教室跨校区时才检查通勤，教室本身没有通勤要求
        ScheduleContext.Room roomA = isPresent(left.roomId()) ? context.room(left.roomId()) : null;
        ScheduleContext.Room roomB = isPresent(right.roomId()) ? context.room(right.roomId()) : null;
        if (roomA == null || roomB == null || roomA.campus().equals(roomB.campus())) {
            return;
        }
        LocalTime earlierEnd;
        LocalTime laterStart;
        if (startA.isBefore(startB)) {
            earlierEnd = endA;
            laterStart = startB;
        } else if (startB.isBefore(startA)) {
            earlierEnd = endB;
            laterStart = startA;
        } else {
            return; // 同时开始且不重叠在正时长时段下不会出现
        }
        long gapMinutes = Duration.between(earlierEnd, laterStart).toMinutes();
        if (gapMinutes >= MIN_TRAVEL_MINUTES) {
            return;
        }
        int actual = (int) gapMinutes;
        if (sameTeacher(sectionA, sectionB)) {
            out.add(new Conflict(Conflict.TRAVEL_GAP, pair, sectionA.teacherNo(), actual, MIN_TRAVEL_MINUTES));
        }
        if (sameCohort(sectionA, sectionB)) {
            out.add(new Conflict(Conflict.TRAVEL_GAP, pair, sectionA.cohortCode(), actual, MIN_TRAVEL_MINUTES));
        }
    }

    private static boolean sameTeacher(ScheduleContext.Section a, ScheduleContext.Section b) {
        return isPresent(a.teacherNo()) && a.teacherNo().equals(b.teacherNo());
    }

    /**
     * 空行政班（选修班）不能与另一个空行政班视为同组，避免 E01 与 E03 误报 COHORT_OVERLAP。
     */
    private static boolean sameCohort(ScheduleContext.Section a, ScheduleContext.Section b) {
        return isPresent(a.cohortCode()) && a.cohortCode().equals(b.cohortCode());
    }

    private static List<String> orderedPair(String left, String right) {
        String a = safe(left);
        String b = safe(right);
        return a.compareTo(b) <= 0 ? List.of(a, b) : List.of(b, a);
    }

    private static boolean isPresent(String value) {
        return value != null && !value.isBlank();
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }
}