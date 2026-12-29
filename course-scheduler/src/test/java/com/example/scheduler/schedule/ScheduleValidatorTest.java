package com.example.scheduler.schedule;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 任务 1 规则单元测试：全部数据在内存中构造，断开数据库也能运行。
 * 覆盖 D2-01 / D2-02 / D2-03、规则矩阵（区间包含、端点相等、跨日、通勤边界）与两种校验入口的一致性。
 */
class ScheduleValidatorTest {

    private static final LocalTime T08 = LocalTime.of(8, 0);
    private static final LocalTime T0830 = LocalTime.of(8, 30);
    private static final LocalTime T09 = LocalTime.of(9, 0);
    private static final LocalTime T0929 = LocalTime.of(9, 29);
    private static final LocalTime T0930 = LocalTime.of(9, 30);
    private static final LocalTime T0931 = LocalTime.of(9, 31);
    private static final LocalTime T0940 = LocalTime.of(9, 40);
    private static final LocalTime T10 = LocalTime.of(10, 0);
    private static final LocalTime T11 = LocalTime.of(11, 0);
    private static final LocalTime T1140 = LocalTime.of(11, 40);
    private static final LocalTime T12 = LocalTime.of(12, 0);
    private static final LocalTime T1540 = LocalTime.of(15, 40);

    // ------------------------------------------------------------------
    // 主线 T26F 内存快照
    // ------------------------------------------------------------------

    private static ScheduleContext.Builder mainBuilder() {
        return ScheduleContext.builder("T26F")
                .room("E101", "东区", "NORMAL", 60)
                .room("E102", "东区", "NORMAL", 30)
                .room("E201", "东区", "LAB", 40)
                .room("W101", "西区", "NORMAL", 60)
                .room("W201", "西区", "LAB", 30)
                .section("M01", "T01", "G01", "REQUIRED", 25, 0, "NORMAL")
                .section("M02", "T02", "G02", "REQUIRED", 25, 0, "NORMAL")
                .section("E01", "T09", null, "ELECTIVE", 30, 0, "LAB")
                .section("E02", "T10", null, "ELECTIVE", 30, 0, "LAB")
                .section("E03", "T11", null, "ELECTIVE", 30, 0, "NORMAL")
                .section("E04", "T12", null, "ELECTIVE", 30, 0, "NORMAL")
                .slot("MON-P1", 1, "P1", T08, T0940)
                .slot("TUE-P1", 2, "P1", T08, T0940)
                .slot("TUE-P2", 2, "P2", T10, T1140)
                .slot("TUE-P3", 2, "P3", LocalTime.of(14, 0), T1540)
                .slot("WED-P2", 3, "P2", T10, T1140)
                .candidate("M01", "MON-P1")
                .candidate("M02", "MON-P1")
                .candidate("E01", "TUE-P2", "WED-P2")
                .candidate("E02", "TUE-P3")
                .candidate("E03", "TUE-P2")
                .candidate("E04", "TUE-P1");
    }

    private static ScheduleContext mainContext() {
        return mainBuilder().build();
    }

    /** 任务 1/2 的 T09 变体：只把 E04 教师由 T12 改为 T09。 */
    private static ScheduleContext t09Context(LocalTime tueP1End) {
        return mainBuilder()
                .section(new ScheduleContext.Section("E04", "T26F", "T09", null, "ELECTIVE", 30, 0, "NORMAL"))
                .slot("TUE-P1", 2, "P1", T08, tueP1End)
                .build();
    }

    /** 任务 1 第三步：两门共用教师、行政班和教室的必修课，以及端点相接/整十开始的变体时段。 */
    private static ScheduleContext sharedRequiredContext() {
        return ScheduleContext.builder("T26F")
                .room("E101", "东区", "NORMAL", 60)
                .slot("MON-A", 1, "P1", T08, T0940)
                .slot("MON-B", 1, "P2", T0930, T11)
                .slot("MON-C", 1, "P2", T0940, T11)
                .section("R01", "T01", "G01", "REQUIRED", 25, 0, "NORMAL")
                .section("R02", "T01", "G01", "REQUIRED", 25, 0, "NORMAL")
                .candidate("R01", "MON-A")
                .candidate("R02", "MON-B", "MON-C")
                .build();
    }

    /** 任务 1 第四步：同一教师同一天三节课，A 长课覆盖两节短课，教室各不相同且同校区。 */
    private static ScheduleContext longAndShortContext() {
        return ScheduleContext.builder("T26F")
                .room("R101", "东区", "NORMAL", 60)
                .room("R102", "东区", "NORMAL", 60)
                .room("R103", "东区", "NORMAL", 60)
                .slot("LONG", 1, "P1", T08, T12)
                .slot("SHORT-B", 1, "P1", T0830, T09)
                .slot("SHORT-C", 1, "P2", T10, T11)
                .section("K01", "T01", "G01", "REQUIRED", 25, 0, "NORMAL")
                .section("K02", "T01", "G02", "REQUIRED", 25, 0, "NORMAL")
                .section("K03", "T01", "G03", "REQUIRED", 25, 0, "NORMAL")
                .candidate("K01", "LONG")
                .candidate("K02", "SHORT-B")
                .candidate("K03", "SHORT-C")
                .build();
    }

    private static Assignment a(String section, String slot, String room) {
        return new Assignment(section, slot, room);
    }

    private static List<String> codes(List<Conflict> conflicts) {
        return conflicts.stream().map(Conflict::code).toList();
    }

    // ------------------------------------------------------------------
    // D2-01 选修班同排：空行政班不能分到同一组
    // ------------------------------------------------------------------

    @Test
    @DisplayName("D2-01 主线 E01/E03 同为周二 P2：教师、教室不同且无行政班，允许同时上课")
    void d2_01_electiveSectionsCanShareSameSlot() {
        ScheduleContext context = mainContext();
        List<Assignment> items = List.of(a("E01", "TUE-P2", "E201"), a("E03", "TUE-P2", "E102"));

        assertThat(context.section("E01").teacherNo()).isEqualTo("T09");
        assertThat(context.section("E03").teacherNo()).isEqualTo("T11");
        assertThat(context.section("E01").cohortCode()).isNull();
        assertThat(context.section("E03").cohortCode()).isNull();
        assertThat(context.section("E01").roomType()).isEqualTo("LAB");
        assertThat(context.section("E03").roomType()).isEqualTo("NORMAL");

        assertThat(ScheduleValidator.checkAll(context, items)).isEmpty();
        assertThat(ScheduleValidator.checkAdd(context, List.of(items.get(0)), items.get(1))).isEmpty();
    }

    @Test
    @DisplayName("空行政班不分组：同教师的两门选修班同时上课只报 TEACHER_OVERLAP，不报 COHORT_OVERLAP")
    void emptyCohortsAreNotGroupedTogether() {
        ScheduleContext context = mainBuilder()
                .section("E03", "T09", null, "ELECTIVE", 30, 0, "NORMAL")
                .build();
        List<Conflict> conflicts = ScheduleValidator.checkAll(context,
                List.of(a("E01", "TUE-P2", "E201"), a("E03", "TUE-P2", "E102")));

        assertThat(codes(conflicts)).containsExactly(Conflict.TEACHER_OVERLAP);
        assertThat(conflicts.get(0).sections()).containsExactly("E01", "E03");
        assertThat(conflicts.get(0).resource()).isEqualTo("T09");
    }

    // ------------------------------------------------------------------
    // 第二步：单条安排的四种结果
    // ------------------------------------------------------------------

    @Test
    @DisplayName("单条检查：E01 放东区 E102（30 座普通教室）-> ROOM_TYPE，容量足够也不通过")
    void singleCheck_roomTypeMismatch() {
        List<Conflict> conflicts = ScheduleValidator.checkAll(mainContext(),
                List.of(a("E01", "TUE-P2", "E102")));

        assertThat(conflicts).hasSize(1);
        Conflict conflict = conflicts.get(0);
        assertThat(conflict.code()).isEqualTo(Conflict.ROOM_TYPE);
        assertThat(conflict.sections()).containsExactly("E01");
        assertThat(conflict.resource()).isEqualTo("E102");
        assertThat(conflict.actualMinutes()).isNull();
        assertThat(conflict.requiredMinutes()).isNull();
    }

    @Test
    @DisplayName("单条检查：E01 放临时 29 座机房 -> ROOM_CAPACITY（已选 0 人也按上限 30 判断）")
    void singleCheck_capacityUsesSectionLimitNotTakenCount() {
        ScheduleContext context = mainBuilder()
                .room("TEMP29", "东区", "LAB", 29)
                .build();

        assertThat(context.section("E01").takenCount()).isZero();
        assertThat(context.section("E01").capacity()).isEqualTo(30);

        List<Conflict> conflicts = ScheduleValidator.checkAll(context,
                List.of(a("E01", "TUE-P2", "TEMP29")));

        assertThat(conflicts).hasSize(1);
        assertThat(conflicts.get(0).code()).isEqualTo(Conflict.ROOM_CAPACITY);
        assertThat(conflicts.get(0).sections()).containsExactly("E01");
        assertThat(conflicts.get(0).resource()).isEqualTo("TEMP29");
    }

    @Test
    @DisplayName("单条检查：E01 放西区 W201（LAB 30 座，容量刚好等于上限）-> 通过")
    void singleCheck_exactCapacityPasses() {
        List<Conflict> conflicts = ScheduleValidator.checkAll(mainContext(),
                List.of(a("E01", "TUE-P2", "W201")));

        assertThat(conflicts).isEmpty();
    }

    @Test
    @DisplayName("单条检查：E01 改用周二 P3（非候选时段）-> INVALID_ASSIGNMENT 指向 TUE-P3")
    void singleCheck_nonCandidateSlot() {
        List<Conflict> conflicts = ScheduleValidator.checkAll(mainContext(),
                List.of(a("E01", "TUE-P3", "W201")));

        assertThat(conflicts).hasSize(1);
        assertThat(conflicts.get(0).code()).isEqualTo(Conflict.INVALID_ASSIGNMENT);
        assertThat(conflicts.get(0).sections()).containsExactly("E01");
        assertThat(conflicts.get(0).resource()).isEqualTo("TUE-P3");
    }

    @Test
    @DisplayName("单条检查：缺失引用与跨学期安排均返回 INVALID_ASSIGNMENT，并指明有问题的对象")
    void singleCheck_missingReferencesAndCrossTerm() {
        ScheduleContext context = mainBuilder()
                .section(new ScheduleContext.Section("S01", "T26S", "T01", "G01", "REQUIRED", 25, 0, "NORMAL"))
                .slot("OLD-P1", "T26S", 1, "P1", T08, T0940)
                .candidate("S01", "TUE-P2")
                .build();

        List<Conflict> missingSection = ScheduleValidator.checkAll(context,
                List.of(a("X99", "TUE-P2", "W201")));
        assertThat(missingSection).extracting(Conflict::code).containsOnly(Conflict.INVALID_ASSIGNMENT);
        assertThat(missingSection).anySatisfy(c -> {
            assertThat(c.resource()).isEqualTo("X99");
            assertThat(c.sections()).containsExactly("X99");
        });

        List<Conflict> missingSlot = ScheduleValidator.checkAll(context,
                List.of(a("E01", "TUE-P9", "W201")));
        assertThat(missingSlot).extracting(Conflict::code).containsOnly(Conflict.INVALID_ASSIGNMENT);
        assertThat(missingSlot).anySatisfy(c -> assertThat(c.resource()).isEqualTo("TUE-P9"));

        List<Conflict> missingRoom = ScheduleValidator.checkAll(context,
                List.of(a("E01", "TUE-P2", "Z999")));
        assertThat(missingRoom).extracting(Conflict::code).containsOnly(Conflict.INVALID_ASSIGNMENT);
        assertThat(missingRoom).anySatisfy(c -> assertThat(c.resource()).isEqualTo("Z999"));

        List<Conflict> crossTermSection = ScheduleValidator.checkAll(context,
                List.of(a("S01", "TUE-P2", "E102")));
        assertThat(crossTermSection).extracting(Conflict::code).containsOnly(Conflict.INVALID_ASSIGNMENT);
        assertThat(crossTermSection).anySatisfy(c -> assertThat(c.resource()).isEqualTo("S01"));

        List<Conflict> crossTermSlot = ScheduleValidator.checkAll(context,
                List.of(a("E01", "OLD-P1", "W201")));
        assertThat(crossTermSlot).extracting(Conflict::code).containsOnly(Conflict.INVALID_ASSIGNMENT);
        assertThat(crossTermSlot).anySatisfy(c -> assertThat(c.resource()).isEqualTo("OLD-P1"));
    }

    @Test
    @DisplayName("单条检查：同一教学班在整表出现两次或在 checkAdd 中重复加入 -> INVALID_ASSIGNMENT")
    void duplicateSectionArrangement() {
        ScheduleContext context = mainContext();
        Assignment e01 = a("E01", "TUE-P2", "W201");

        List<Conflict> all = ScheduleValidator.checkAll(context, List.of(e01, e01));
        assertThat(all).hasSize(1);
        assertThat(all.get(0).code()).isEqualTo(Conflict.INVALID_ASSIGNMENT);
        assertThat(all.get(0).sections()).containsExactly("E01");
        assertThat(all.get(0).resource()).isEqualTo("E01");

        List<Conflict> add = ScheduleValidator.checkAdd(context, List.of(e01), e01);
        assertThat(add).hasSize(1);
        assertThat(add.get(0).code()).isEqualTo(Conflict.INVALID_ASSIGNMENT);
        assertThat(add.get(0).resource()).isEqualTo("E01");
    }

    @Test
    @DisplayName("整表检查保留单条不合法的条目继续参与成对冲突检查")
    void invalidItemStillParticipatesInPairwiseCheck() {
        ScheduleContext context = ScheduleContext.builder("T26F")
                .room("E101", "东区", "NORMAL", 60)
                .room("E102", "东区", "NORMAL", 30)
                .slot("MON-P1", 1, "P1", T08, T0940)
                .section("P01", "T01", "G01", "REQUIRED", 25, 0, "LAB")
                .section("P02", "T01", "G01", "REQUIRED", 25, 0, "NORMAL")
                .candidate("P01", "MON-P1")
                .candidate("P02", "MON-P1")
                .build();

        // P01 要求机房却排普通教室 E102（ROOM_TYPE），但仍与 P02 共用教师/教室/行政班且时间重叠
        List<Conflict> conflicts = ScheduleValidator.checkAll(context,
                List.of(a("P01", "MON-P1", "E102"), a("P02", "MON-P1", "E102")));

        assertThat(codes(conflicts)).containsExactlyInAnyOrder(
                Conflict.ROOM_TYPE, Conflict.TEACHER_OVERLAP, Conflict.ROOM_OVERLAP, Conflict.COHORT_OVERLAP);
    }

    // ------------------------------------------------------------------
    // D2-02 三种资源同时冲突、倒序、端点相等、长课包含短课
    // ------------------------------------------------------------------

    @Test
    @DisplayName("D2-02 两门必修共用教师/行政班/教室，08:00–09:40 与 09:30–11:00 重叠 10 分钟 -> 三种冲突")
    void d2_02_threeResourceOverlaps_forwardAndReverseStable() {
        ScheduleContext context = sharedRequiredContext();
        Assignment r01 = a("R01", "MON-A", "E101");
        Assignment r02 = a("R02", "MON-B", "E101");

        List<Conflict> forward = ScheduleValidator.checkAll(context, List.of(r01, r02));
        assertThat(forward).hasSize(3);
        assertThat(forward).extracting(Conflict::code).containsExactlyInAnyOrder(
                Conflict.TEACHER_OVERLAP, Conflict.ROOM_OVERLAP, Conflict.COHORT_OVERLAP);
        assertThat(forward).allSatisfy(c -> {
            assertThat(c.sections()).containsExactly("R01", "R02");
            assertThat(c.actualMinutes()).isNull();
            assertThat(c.requiredMinutes()).isNull();
        });
        assertThat(forward).anySatisfy(c -> {
            assertThat(c.code()).isEqualTo(Conflict.TEACHER_OVERLAP);
            assertThat(c.resource()).isEqualTo("T01");
        });
        assertThat(forward).anySatisfy(c -> {
            assertThat(c.code()).isEqualTo(Conflict.ROOM_OVERLAP);
            assertThat(c.resource()).isEqualTo("E101");
        });
        assertThat(forward).anySatisfy(c -> {
            assertThat(c.code()).isEqualTo(Conflict.COHORT_OVERLAP);
            assertThat(c.resource()).isEqualTo("G01");
        });

        // 互换输入顺序：输出完全一致（班级编码已排序、稳定排序）
        List<Conflict> reversed = ScheduleValidator.checkAll(context, List.of(r02, r01));
        assertThat(reversed).containsExactlyElementsOf(forward);

        // checkAdd 与倒序添加结果一致（先加 R02，再加 R01）
        List<Conflict> addReversed = ScheduleValidator.checkAdd(context, List.of(r02), r01);
        assertThat(addReversed).containsExactlyElementsOf(forward);
    }

    @Test
    @DisplayName("D2-02 端点相等：第二节改为 09:40 开始（首尾相接）同校区通过，三条冲突全部消失")
    void d2_02_touchingEndpointsHaveNoConflict() {
        ScheduleContext context = sharedRequiredContext();
        Assignment r01 = a("R01", "MON-A", "E101");
        Assignment r02Touching = a("R02", "MON-C", "E101");

        // 候选同步改为 MON-C（09:40–11:00），区间 [08:00,09:40) 与 [09:40,11:00) 端点相接不重叠
        assertThat(ScheduleValidator.checkAll(context, List.of(r01, r02Touching))).isEmpty();
    }

    @Test
    @DisplayName("长课包含两节短课：K01 08:00–12:00 与 K02 08:30–09:00、K03 10:00–11:00 全部成对检查，不能只比相邻")
    void longCourseContainsTwoShortCourses_reportsBothPairs() {
        ScheduleContext context = longAndShortContext();
        List<Assignment> items = List.of(
                a("K01", "LONG", "R101"),
                a("K02", "SHORT-B", "R102"),
                a("K03", "SHORT-C", "R103"));

        List<Conflict> conflicts = ScheduleValidator.checkAll(context, items);

        assertThat(conflicts).hasSize(2);
        assertThat(conflicts).extracting(Conflict::code).containsOnly(Conflict.TEACHER_OVERLAP);
        assertThat(conflicts).extracting(Conflict::sections)
                .containsExactly(List.of("K01", "K02"), List.of("K01", "K03"));
        assertThat(conflicts).extracting(Conflict::resource).containsOnly("T01");
        // 如果只比较排序后相邻的 K01-K02 与 K02-K03，就会漏掉 K01-K03
        assertThat(conflicts).noneSatisfy(c -> assertThat(c.sections()).containsExactly("K02", "K03"));
    }

    // ------------------------------------------------------------------
    // D2-03 跨校区换场：20 / 29 / 30 分钟与跨日
    // ------------------------------------------------------------------

    @Test
    @DisplayName("D2-03 跨校区换场：E04 结束 09:40 可用 20 分钟 -> TRAVEL_GAP 实际 20 要求 30")
    void d2_03_travelGap20Minutes() {
        ScheduleContext context = t09Context(T0940);
        List<Conflict> conflicts = ScheduleValidator.checkAll(context,
                List.of(a("E04", "TUE-P1", "W101"), a("E01", "TUE-P2", "E201")));

        assertThat(conflicts).hasSize(1);
        Conflict conflict = conflicts.get(0);
        assertThat(conflict.code()).isEqualTo(Conflict.TRAVEL_GAP);
        assertThat(conflict.sections()).containsExactly("E01", "E04");
        assertThat(conflict.resource()).isEqualTo("T09");
        assertThat(conflict.actualMinutes()).isEqualTo(20);
        assertThat(conflict.requiredMinutes()).isEqualTo(30);

        // 倒序提交仍得到相同的班级顺序 [E01, E04]
        List<Conflict> reversed = ScheduleValidator.checkAll(context,
                List.of(a("E01", "TUE-P2", "E201"), a("E04", "TUE-P1", "W101")));
        assertThat(reversed).containsExactlyElementsOf(conflicts);
    }

    @Test
    @DisplayName("D2-03 跨校区换场：E04 结束 09:31 可用 29 分钟 -> TRAVEL_GAP 还差 1 分钟")
    void d2_03_travelGap29Minutes() {
        ScheduleContext context = t09Context(T0931);
        List<Conflict> conflicts = ScheduleValidator.checkAll(context,
                List.of(a("E04", "TUE-P1", "W101"), a("E01", "TUE-P2", "E201")));

        assertThat(conflicts).hasSize(1);
        assertThat(conflicts.get(0).code()).isEqualTo(Conflict.TRAVEL_GAP);
        assertThat(conflicts.get(0).sections()).containsExactly("E01", "E04");
        assertThat(conflicts.get(0).resource()).isEqualTo("T09");
        assertThat(conflicts.get(0).actualMinutes()).isEqualTo(29);
        assertThat(conflicts.get(0).requiredMinutes()).isEqualTo(30);
    }

    @Test
    @DisplayName("D2-03 跨校区换场：E04 结束 09:30 恰好 30 分钟 -> 通过")
    void d2_03_travelGap30MinutesPasses() {
        ScheduleContext context = t09Context(T0930);
        List<Conflict> conflicts = ScheduleValidator.checkAll(context,
                List.of(a("E04", "TUE-P1", "W101"), a("E01", "TUE-P2", "E201")));

        assertThat(conflicts).isEmpty();
    }

    @Test
    @DisplayName("个人边界：只把 E04 结束时间推后 1 分钟（09:30 通过 -> 09:31 失败，仍差 1 分钟）")
    void personalBoundary_oneMinuteEndpointChange() {
        ScheduleContext passing = t09Context(T0930);
        ScheduleContext failing = t09Context(T0931);
        List<Assignment> pair = List.of(a("E04", "TUE-P1", "W101"), a("E01", "TUE-P2", "E201"));

        assertThat(ScheduleValidator.checkAll(passing, pair)).isEmpty();
        List<Conflict> conflicts = ScheduleValidator.checkAll(failing, pair);
        assertThat(conflicts).hasSize(1);
        assertThat(conflicts.get(0).code()).isEqualTo(Conflict.TRAVEL_GAP);
        assertThat(conflicts.get(0).actualMinutes()).isEqualTo(29);
        assertThat(conflicts.get(0).requiredMinutes()).isEqualTo(30);
    }

    @Test
    @DisplayName("D2-03 跨日：E01 改到周三 P2 后与周二 P1 的 E04 不检查通勤")
    void d2_03_differentWeekdaySkipsTravelCheck() {
        ScheduleContext context = t09Context(T0940);
        List<Conflict> conflicts = ScheduleValidator.checkAll(context,
                List.of(a("E04", "TUE-P1", "W101"), a("E01", "WED-P2", "E201")));

        assertThat(conflicts).isEmpty();
    }

    @Test
    @DisplayName("个人边界：同校区间隔 20 分钟不检查通勤；教室本身不报 TRAVEL_GAP")
    void sameCampusGapIsNotTravelConflict() {
        ScheduleContext context = t09Context(T0940);
        List<Conflict> conflicts = ScheduleValidator.checkAll(context,
                List.of(a("E04", "TUE-P1", "E102"), a("E01", "TUE-P2", "E201")));

        assertThat(conflicts).isEmpty();
    }

    @Test
    @DisplayName("时间重叠时只报重叠，不再重复报 TRAVEL_GAP")
    void overlapDoesNotAlsoReportTravelGap() {
        ScheduleContext context = ScheduleContext.builder("T26F")
                .room("W101", "西区", "NORMAL", 60)
                .room("E201", "东区", "LAB", 40)
                .slot("CROSS-W", 2, "P1", T08, T10)
                .slot("CROSS-E", 2, "P2", T0940, T1140)
                .section("E04", "T09", null, "ELECTIVE", 30, 0, "NORMAL")
                .section("E01", "T09", null, "ELECTIVE", 30, 0, "LAB")
                .candidate("E04", "CROSS-W")
                .candidate("E01", "CROSS-E")
                .build();

        List<Conflict> conflicts = ScheduleValidator.checkAll(context,
                List.of(a("E04", "CROSS-W", "W101"), a("E01", "CROSS-E", "E201")));

        assertThat(codes(conflicts)).containsExactly(Conflict.TEACHER_OVERLAP);
        assertThat(conflicts).noneSatisfy(c -> assertThat(c.code()).isEqualTo(Conflict.TRAVEL_GAP));
    }

    // ------------------------------------------------------------------
    // 第五步：两个校验入口对相同输入给出一致结果
    // ------------------------------------------------------------------

    @Test
    @DisplayName("第五步 A/B/C：逐条 checkAdd 累积的冲突与一次 checkAll 完全一致")
    void checkAddSequentialMatchesCheckAll_forThreeCourseGroup() {
        ScheduleContext context = longAndShortContext();
        List<Assignment> items = List.of(
                a("K01", "LONG", "R101"),
                a("K02", "SHORT-B", "R102"),
                a("K03", "SHORT-C", "R103"));

        List<Assignment> placed = new ArrayList<>();
        List<Conflict> collected = new ArrayList<>();
        for (Assignment next : items) {
            collected.addAll(ScheduleValidator.checkAdd(context, placed, next));
            placed.add(next);
        }
        List<Conflict> sequential = Conflict.normalize(collected);
        List<Conflict> all = ScheduleValidator.checkAll(context, items);

        assertThat(sequential).containsExactlyElementsOf(all);
    }

    @Test
    @DisplayName("第五步 D2-02 组：逐条 checkAdd（含重复教学班）与 checkAll 去重排序后一致")
    void checkAddSequentialMatchesCheckAll_forSharedRequiredGroup() {
        ScheduleContext context = sharedRequiredContext();
        List<Assignment> items = List.of(
                a("R01", "MON-A", "E101"),
                a("R02", "MON-B", "E101"),
                a("R01", "MON-A", "E101"));

        List<Assignment> placed = new ArrayList<>();
        List<Conflict> collected = new ArrayList<>();
        for (Assignment next : items) {
            collected.addAll(ScheduleValidator.checkAdd(context, placed, next));
            placed.add(next);
        }

        assertThat(Conflict.normalize(collected)).containsExactlyElementsOf(ScheduleValidator.checkAll(context, items));
    }

    @Test
    @DisplayName("预留学生编号：上下文可传入实际修读学生列表，今天不改变教师/行政班冲突判定")
    void studentIdsAreReservedAndDoNotChangeCurrentRules() {
        ScheduleContext context = mainBuilder()
                .students("E01", List.of("S001", "S002"))
                .build();

        assertThat(context.studentIdsOf("E01")).containsExactly("S001", "S002");
        assertThat(context.studentIdsOf("E03")).isEmpty();
        assertThat(ScheduleValidator.checkAll(context,
                List.of(a("E01", "TUE-P2", "E201"), a("E03", "TUE-P2", "E102")))).isEmpty();
    }
}