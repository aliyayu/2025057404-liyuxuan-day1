package com.example.scheduler.solve;

import com.example.scheduler.schedule.Assignment;
import com.example.scheduler.schedule.Conflict;
import com.example.scheduler.schedule.ScheduleContext;
import com.example.scheduler.schedule.ScheduleValidator;

import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Day3 纯内存测试夹具：构造任务 1/2 的四班场景（A/B/C/D），不启动 Spring、不连接数据库。
 * 与 SolveInputLoader 独立：这里直接按 PDF 表格把四班、时段、罚分、教室写成 Java 对象，
 * 并调用第 2 天 ScheduleValidator.checkAdd 生成可用位置与被排除组合。
 */
final class Day03Fixtures {

    static final String TERM_CODE = "T26F";
    static final long TERM_ID = 1L;

    private static final SlotDef P1 = new SlotDef(11L, "MON-P1", 1, LocalTime.of(8, 0), LocalTime.of(9, 40));
    private static final SlotDef P2 = new SlotDef(12L, "MON-P2", 1, LocalTime.of(10, 0), LocalTime.of(11, 40));
    private static final SlotDef P3 = new SlotDef(13L, "MON-P3", 1, LocalTime.of(14, 0), LocalTime.of(15, 40));
    private static final List<SlotDef> SLOTS = List.of(P1, P2, P3);

    static final List<SectionDef> SECTIONS = List.of(
            new SectionDef(1L, "A", "T01", "G01", "NORMAL", 40),
            new SectionDef(2L, "B", "T01", "G02", "LAB", 40),
            new SectionDef(3L, "C", "T02", "G01", "LAB", 40),
            new SectionDef(4L, "D", "T03", "G02", "NORMAL", 40));

    private Day03Fixtures() {
    }

    /** 原始四班库：两间教室都在东区，各 40 座；A P1(0)/P2(1)/P3(4)，B P1(0)，C P2(0)/P3(5)，D P2(0)/P3(1)。 */
    static SolveInput original() {
        return build(List.of(
                new RoomDef(21L, "E101", "东区", "NORMAL", 40),
                new RoomDef(22L, "E201", "东区", "LAB", 40)),
                Map.of(
                        "A", List.of(cand("A", P1, 0), cand("A", P2, 1), cand("A", P3, 4)),
                        "B", List.of(cand("B", P1, 0)),
                        "C", List.of(cand("C", P2, 0), cand("C", P3, 5)),
                        "D", List.of(cand("D", P2, 0), cand("D", P3, 1))));
    }

    /** 反例变体：只把 A 的 P3 罚分从 4 改成 8，其余与原始输入一致。 */
    static SolveInput aP3Penalty8() {
        return build(List.of(
                new RoomDef(21L, "E101", "东区", "NORMAL", 40),
                new RoomDef(22L, "E201", "东区", "LAB", 40)),
                Map.of(
                        "A", List.of(cand("A", P1, 0), cand("A", P2, 1), cand("A", P3, 8)),
                        "B", List.of(cand("B", P1, 0)),
                        "C", List.of(cand("C", P2, 0), cand("C", P3, 5)),
                        "D", List.of(cand("D", P2, 0), cand("D", P3, 1))));
    }

    /** 无解快照：C 只留 P2，D 只留 P3（6 条候选），A、B 原样。 */
    static SolveInput infeasible() {
        return build(List.of(
                new RoomDef(21L, "E101", "东区", "NORMAL", 40),
                new RoomDef(22L, "E201", "东区", "LAB", 40)),
                Map.of(
                        "A", List.of(cand("A", P1, 0), cand("A", P2, 1), cand("A", P3, 4)),
                        "B", List.of(cand("B", P1, 0)),
                        "C", List.of(cand("C", P2, 0)),
                        "D", List.of(cand("D", P3, 1))));
    }

    /** 容量变体：只把机房 E201 改成 39 座；B、C 没有任何可用位置。 */
    static SolveInput lab39() {
        return build(List.of(
                new RoomDef(21L, "E101", "东区", "NORMAL", 40),
                new RoomDef(22L, "E201", "东区", "LAB", 39)),
                Map.of(
                        "A", List.of(cand("A", P1, 0), cand("A", P2, 1), cand("A", P3, 4)),
                        "B", List.of(cand("B", P1, 0)),
                        "C", List.of(cand("C", P2, 0), cand("C", P3, 5)),
                        "D", List.of(cand("D", P2, 0), cand("D", P3, 1))));
    }

    /** 通勤变体：机房 E201 移到西区，A 只能选 P2。 */
    static SolveInput travel() {
        return build(List.of(
                new RoomDef(21L, "E101", "东区", "NORMAL", 40),
                new RoomDef(22L, "E201", "西区", "LAB", 40)),
                Map.of(
                        "A", List.of(cand("A", P2, 1)),
                        "B", List.of(cand("B", P1, 0)),
                        "C", List.of(cand("C", P2, 0), cand("C", P3, 5)),
                        "D", List.of(cand("D", P2, 0), cand("D", P3, 1))));
    }

    /** 自选边界：在通勤变体上只把机房 E201 移回东区（A 仍只能选 P2，换场仍 20 分钟但同校区）。 */
    static SolveInput boundarySameCampus() {
        return build(List.of(
                new RoomDef(21L, "E101", "东区", "NORMAL", 40),
                new RoomDef(22L, "E201", "东区", "LAB", 40)),
                Map.of(
                        "A", List.of(cand("A", P2, 1)),
                        "B", List.of(cand("B", P1, 0)),
                        "C", List.of(cand("C", P2, 0), cand("C", P3, 5)),
                        "D", List.of(cand("D", P2, 0), cand("D", P3, 1))));
    }

    private static CandidateDef cand(String sectionCode, SlotDef slot, int penalty) {
        return new CandidateDef(sectionCode, slot, penalty);
    }

    private static SolveInput build(List<RoomDef> roomDefs, Map<String, List<CandidateDef>> candidateDefs) {
        ScheduleContext.Builder contextBuilder = ScheduleContext.builder(TERM_CODE);
        for (RoomDef room : roomDefs) {
            contextBuilder.room(room.roomNo(), room.campus(), room.roomType(), room.capacity());
        }
        for (SlotDef slot : SLOTS) {
            contextBuilder.slot(slot.slotCode(), TERM_CODE, slot.weekday(), slot.periodCode(),
                    slot.startTime(), slot.endTime());
        }
        List<SolveInput.SectionInfo> sectionInfos = new ArrayList<>();
        for (SectionDef def : SECTIONS) {
            contextBuilder.section(new ScheduleContext.Section(def.code(), TERM_CODE, def.teacherNo(),
                    def.cohortCode(), "REQUIRED", def.capacity(), 0, def.roomType()));
            sectionInfos.add(new SolveInput.SectionInfo(def.id(), def.code(), def.teacherNo(), def.cohortCode(),
                    "REQUIRED", def.capacity(), 0, def.roomType()));
        }

        Map<String, List<Placement>> placements = new LinkedHashMap<>();
        Map<String, List<ExcludedPlacement>> excluded = new LinkedHashMap<>();
        Map<String, Integer> candidateCounts = new LinkedHashMap<>();
        List<RoomDef> sortedRooms = new ArrayList<>(roomDefs);
        sortedRooms.sort(Comparator.comparing(RoomDef::roomNo).thenComparing(RoomDef::id));

        for (SectionDef def : SECTIONS) {
            List<CandidateDef> candidates = new ArrayList<>(candidateDefs.getOrDefault(def.code(), List.of()));
            for (CandidateDef candidate : candidates) {
                contextBuilder.candidate(def.code(), candidate.slot().slotCode());
            }
            candidateCounts.put(def.code(), candidates.size());
            candidates.sort(Comparator
                    .comparingInt(CandidateDef::penalty)
                    .thenComparingInt(c -> c.slot().weekday())
                    .thenComparing(c -> c.slot().startTime())
                    .thenComparing(c -> c.slot().slotCode()));

            List<Placement> sectionPlacements = new ArrayList<>();
            List<ExcludedPlacement> sectionExcluded = new ArrayList<>();
            ScheduleContext context = contextBuilder.build();
            for (CandidateDef candidate : candidates) {
                SlotDef slot = candidate.slot();
                for (RoomDef room : sortedRooms) {
                    Placement placement = new Placement(def.id(), def.code(), def.teacherNo(), def.cohortCode(),
                            slot.id(), slot.slotCode(), slot.weekday(), slot.startTime(), slot.endTime(),
                            room.id(), room.roomNo(), room.campus(), candidate.penalty());
                    Assignment assignment = placement.assignment();
                    List<Conflict> conflicts = ScheduleValidator.checkAdd(context, List.of(), assignment);
                    if (conflicts.isEmpty()) {
                        sectionPlacements.add(placement);
                    } else {
                        for (Conflict conflict : conflicts) {
                            String actual = null;
                            String required = null;
                            if (Conflict.ROOM_CAPACITY.equals(conflict.code())) {
                                actual = String.valueOf(room.capacity());
                                required = String.valueOf(def.capacity());
                            } else if (Conflict.ROOM_TYPE.equals(conflict.code())) {
                                actual = room.roomType();
                                required = def.roomType();
                            }
                            sectionExcluded.add(new ExcludedPlacement(def.code(), slot.slotCode(), room.roomNo(),
                                    conflict.code(), actual, required));
                        }
                    }
                }
            }
            sectionPlacements.sort(Placement.STABLE_ORDER);
            sectionExcluded.sort(Comparator
                    .comparing((ExcludedPlacement e) -> e.slotCode() == null ? "" : e.slotCode())
                    .thenComparing(e -> e.roomCode() == null ? "" : e.roomCode())
                    .thenComparing(e -> e.code() == null ? "" : e.code()));
            placements.put(def.code(), sectionPlacements);
            excluded.put(def.code(), sectionExcluded);
        }
        ScheduleContext context = contextBuilder.build();
        return new SolveInput(TERM_ID, TERM_CODE, context, sectionInfos, placements, excluded, candidateCounts);
    }

    record SectionDef(long id, String code, String teacherNo, String cohortCode, String roomType, int capacity) {
    }

    record SlotDef(long id, String slotCode, int weekday, LocalTime startTime, LocalTime endTime) {
        String periodCode() {
            return slotCode.substring(slotCode.indexOf('-') + 1);
        }
    }

    record RoomDef(long id, String roomNo, String campus, String roomType, int capacity) {
    }

    record CandidateDef(String sectionCode, SlotDef slot, int penalty) {
    }
}