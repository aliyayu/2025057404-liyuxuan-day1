package com.example.scheduler.solve;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.example.scheduler.common.ApiException;
import com.example.scheduler.schedule.Assignment;
import com.example.scheduler.schedule.Conflict;
import com.example.scheduler.schedule.ScheduleValidator;
import com.example.scheduler.support.TestDataReset;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Day3 任务1：SolveInputLoader 集成测试（真实 MySQL + Spring，加载阶段走批量 SQL，位置生成与校验只读内存）。
 *
 * <p>覆盖：冻结前/非 PREPARING 拒绝、四班冻结输入 3/1/2/2 候选与 8 个位置、被排除组合的实际值/所需值、
 * 39 座机房容量不足、6 条候选无解快照、20 分钟跨区通勤与 30 分钟边界、同校区边界、
 * 主线 12 班 13 候选与 E01 四个位置、调换输入记录顺序结果一致，以及 SQL 条数核对。
 */
@SpringBootTest
@ActiveProfiles("test")
class SolveInputLoaderTest {

    @Autowired
    private SolveInputLoader loader;
    @Autowired
    private TestDataReset testDataReset;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    private ListAppender<ILoggingEvent> sqlAppender;
    private final ScheduleSolver solver = new ScheduleSolver();

    @BeforeEach
    void setUp() {
        testDataReset.reset("day03/01_four_sections.sql", "day03/02_freeze.sql");
        sqlAppender = new ListAppender<>();
        sqlAppender.start();
        ((Logger) LoggerFactory.getLogger("com.example.scheduler")).addAppender(sqlAppender);
    }

    @AfterEach
    void tearDown() {
        if (sqlAppender != null) {
            ((Logger) LoggerFactory.getLogger("com.example.scheduler")).detachAppender(sqlAppender);
        }
        testDataReset.resetToMainFixture();
    }

    @Test
    @DisplayName("未冻结 409 TERM_NOT_FROZEN；非 PREPARING 409 TERM_NOT_EDITABLE；学期不存在 404")
    void rejectsUnfrozenNonPreparingAndMissingTerm() {
        // 1) 未冻结：只有 01_four_sections.sql 的冻结前副本
        testDataReset.reset("day03/01_four_sections.sql");
        sqlAppender.list.clear();
        assertThatThrownBy(() -> loader.load("T26F"))
                .isInstanceOfSatisfying(ApiException.class, ex -> {
                    assertThat(ex.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(ex.getCode()).isEqualTo("TERM_NOT_FROZEN");
                });
        long unfrozenSql = preparingSql().size();
        assertThat(unfrozenSql).isEqualTo(1);

        // 2) 已冻结但阶段不是 PREPARING（V1 约束只允许 PREPARING / CLOSED）
        testDataReset.reset("day03/01_four_sections.sql", "day03/02_freeze.sql");
        jdbcTemplate.update("UPDATE term SET phase = 'CLOSED' WHERE term_code = 'T26F'");
        assertThatThrownBy(() -> loader.load("T26F"))
                .isInstanceOfSatisfying(ApiException.class, ex -> {
                    assertThat(ex.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(ex.getCode()).isEqualTo("TERM_NOT_EDITABLE");
                });

        // 3) 学期不存在
        assertThatThrownBy(() -> loader.load("T99X"))
                .isInstanceOfSatisfying(ApiException.class, ex -> {
                    assertThat(ex.getStatus()).isEqualTo(HttpStatus.NOT_FOUND);
                    assertThat(ex.getCode()).isEqualTo("TERM_NOT_FOUND");
                });
        System.out.printf("[D3-01][loader-guard] unfrozen=%s(409 TERM_NOT_FROZEN, sql=%d) closedPhase=%s(409 TERM_NOT_EDITABLE) "
                        + "missing=%s(404 TERM_NOT_FOUND)%n",
                "rejected", unfrozenSql, "rejected", "rejected");
    }

    @Test
    @DisplayName("冻结四班输入：候选 3/1/2/2 共 8 条，位置 A3/B1/C2/D2 共 8 个，7 条批量 SQL，校验零 SQL")
    void loadsFrozenFourSectionInputWithEightPlacements() {
        sqlAppender.list.clear();
        SolveInput input = loader.load("T26F");
        List<String> sql = preparingSql();

        assertThat(input.sectionCodes()).containsExactly("A", "B", "C", "D");
        assertThat(input.candidateCount()).isEqualTo(8);
        assertThat(input.candidateCountOf("A")).isEqualTo(3);
        assertThat(input.candidateCountOf("B")).isEqualTo(1);
        assertThat(input.candidateCountOf("C")).isEqualTo(2);
        assertThat(input.candidateCountOf("D")).isEqualTo(2);
        assertThat(input.placementCount()).isEqualTo(8);
        assertThat(describe(input)).containsExactly(
                "A=[MON-P1/E101(0), MON-P2/E101(1), MON-P3/E101(4)]",
                "B=[MON-P1/E201(0)]",
                "C=[MON-P2/E201(0), MON-P3/E201(5)]",
                "D=[MON-P2/E101(0), MON-P3/E101(1)]");

        // 被排除组合：只有教室类型不符（8 条），保留具体教室/错误码/实际值/所需值
        assertThat(input.excludedOf("A")).hasSize(3).allMatch(e -> "ROOM_TYPE".equals(e.code())
                && "E201".equals(e.roomCode()) && "LAB".equals(e.actual()) && "NORMAL".equals(e.required()));
        assertThat(input.excludedOf("B")).containsExactly(
                new ExcludedPlacement("B", "MON-P1", "E101", "ROOM_TYPE", "NORMAL", "LAB"));
        assertThat(input.excludedOf("C")).hasSize(2).allMatch(e -> "ROOM_TYPE".equals(e.code())
                && "E101".equals(e.roomCode()) && "NORMAL".equals(e.actual()) && "LAB".equals(e.required()));
        assertThat(input.excludedOf("D")).hasSize(2).allMatch(e -> "ROOM_TYPE".equals(e.code())
                && "E201".equals(e.roomCode()) && "LAB".equals(e.actual()) && "NORMAL".equals(e.required()));
        assertThat(input.excludedCount()).isEqualTo(8);

        // SQL 日志：固定 7 条 Preparing（term/section/teacher/cohort/section_slot/slot/room 各 1 条）
        assertThat(sql).hasSize(7);
        assertThat(sql.get(0)).contains("FROM term");
        assertThat(sql.get(1)).contains("FROM section");
        assertThat(sql.get(2)).contains("FROM teacher").contains("IN");
        assertThat(sql.get(3)).contains("FROM cohort").contains("IN");
        assertThat(sql.get(4)).contains("FROM section_slot").contains("IN");
        assertThat(sql.get(5)).contains("FROM slot");
        assertThat(sql.get(6)).contains("FROM room");
        System.out.println("[D3-01][loader] sections=" + input.sectionCodes() + " candidates="
                + input.candidateCountOf("A") + "/" + input.candidateCountOf("B") + "/"
                + input.candidateCountOf("C") + "/" + input.candidateCountOf("D")
                + " placements=" + describe(input) + " excluded=" + input.excludedCount()
                + " loadSql=" + sql.size());
        for (int i = 0; i < sql.size(); i++) {
            System.out.printf("[D3-01][sql %d/%d] %s%n", i + 1, sql.size(), sql.get(i));
        }

        // 加载完成后：位置单项校验 + 全量校验 + 搜索全程不再发 SQL
        sqlAppender.list.clear();
        List<Conflict> single = new ArrayList<>();
        for (List<Placement> placements : input.placementsBySection().values()) {
            for (Placement placement : placements) {
                single.addAll(ScheduleValidator.checkAdd(input.context(), List.of(), placement.assignment()));
            }
        }
        assertThat(single).isEmpty();
        SolveResult solved = solver.solve(input);
        List<Conflict> full = ScheduleValidator.checkAll(input.context(),
                solved.items().stream().map(Placement::assignment).toList());
        long validatorAndSolverSql = preparingSql().size();

        assertThat(full).isEmpty();
        assertThat(solved.status()).isEqualTo(SolveResult.OPTIMAL);
        assertThat(solved.bestPenalty()).isEqualTo(4);
        assertThat(validatorAndSolverSql).isZero();
        System.out.printf("[D3-01][zero-sql-after-load] checkAdd(x8)=%d conflicts, solver=%s best=%s, "
                        + "checkAll=%d conflicts, sqlDuringValidatorAndSolver=%d%n",
                single.size(), solved.status(), solved.bestPenalty(), full.size(), validatorAndSolverSql);
    }

    @Test
    @DisplayName("D3-04 39 座机房：B、C 仍保留在结果中，均留下 ROOM_CAPACITY(39/40) 证据，求解 INFEASIBLE")
    void lab39ExcludesBandCButKeepsThemInResult() {
        testDataReset.reset("day03/01_four_sections.sql", "day03/variants/01_lab39.sql", "day03/02_freeze.sql");
        SolveInput input = loader.load("T26F");

        assertThat(input.sectionCodes()).containsExactly("A", "B", "C", "D");
        assertThat(input.candidateCountOf("B")).isEqualTo(1);
        assertThat(input.candidateCountOf("C")).isEqualTo(2);
        assertThat(input.placementsOf("A")).hasSize(3);
        assertThat(input.placementsOf("B")).isEmpty();
        assertThat(input.placementsOf("C")).isEmpty();
        assertThat(input.placementsOf("D")).hasSize(2);

        assertThat(input.excludedOf("B")).contains(
                new ExcludedPlacement("B", "MON-P1", "E101", "ROOM_TYPE", "NORMAL", "LAB"),
                new ExcludedPlacement("B", "MON-P1", "E201", "ROOM_CAPACITY", "39", "40"));
        assertThat(input.excludedOf("C")).filteredOn(e -> "ROOM_CAPACITY".equals(e.code())).containsExactly(
                new ExcludedPlacement("C", "MON-P2", "E201", "ROOM_CAPACITY", "39", "40"),
                new ExcludedPlacement("C", "MON-P3", "E201", "ROOM_CAPACITY", "39", "40"));

        sqlAppender.list.clear();
        SolveResult result = solver.solve(input);
        long solveSql = preparingSql().size();
        assertThat(solveSql).isZero();
        assertThat(result.status()).isEqualTo(SolveResult.INFEASIBLE);
        assertThat(result.visitedNodes()).isEqualTo(1);
        assertThat(result.bestPenalty()).isNull();
        assertThat(result.conflicts()).filteredOn(c -> "ROOM_CAPACITY".equals(c.code()))
                .extracting(ConflictReport::sectionCode, ConflictReport::slotCode, ConflictReport::roomCode,
                        ConflictReport::actual, ConflictReport::required)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("B", "MON-P1", "E201", "39", "40"),
                        org.assertj.core.groups.Tuple.tuple("C", "MON-P2", "E201", "39", "40"),
                        org.assertj.core.groups.Tuple.tuple("C", "MON-P3", "E201", "39", "40"));
        System.out.println("[D3-04][lab39][loader] positions=" + describe(input)
                + " excludedB=" + input.excludedOf("B") + " excludedCapacityC="
                + input.excludedOf("C").stream().filter(e -> "ROOM_CAPACITY".equals(e.code())).toList()
                + " solveSql=" + solveSql);
        System.out.println("[D3-04][lab39][solver] status=" + result.status() + " conflicts=" + result.conflicts());
    }

    @Test
    @DisplayName("D3-02 无解快照（C 只留 P2、D 只留 P3）：候选共 6 条且每班都有可用位置，求解报告 A 三处受阻")
    void infeasibleFixedCdVariantKeepsSixCandidates() {
        testDataReset.reset("day03/01_four_sections.sql", "day03/variants/02_infeasible_fixed_cd.sql",
                "day03/02_freeze.sql");
        SolveInput input = loader.load("T26F");

        assertThat(input.sectionCodes()).containsExactly("A", "B", "C", "D");
        assertThat(input.candidateCount()).isEqualTo(6);
        assertThat(input.candidateCountOf("A")).isEqualTo(3);
        assertThat(input.candidateCountOf("B")).isEqualTo(1);
        assertThat(input.candidateCountOf("C")).isEqualTo(1);
        assertThat(input.candidateCountOf("D")).isEqualTo(1);
        assertThat(input.placementCount()).isEqualTo(6);
        assertThat(describe(input)).containsExactly(
                "A=[MON-P1/E101(0), MON-P2/E101(1), MON-P3/E101(4)]",
                "B=[MON-P1/E201(0)]",
                "C=[MON-P2/E201(0)]",
                "D=[MON-P3/E101(1)]");

        sqlAppender.list.clear();
        SolveResult result = solver.solve(input);
        assertThat(preparingSql()).isEmpty();
        assertThat(result.status()).isEqualTo(SolveResult.INFEASIBLE);
        assertThat(result.visitedNodes()).isEqualTo(4);
        assertThat(result.prunedNodes()).isZero();
        assertThat(result.conflicts()).extracting(ConflictReport::sectionCode, ConflictReport::slotCode,
                        ConflictReport::code, ConflictReport::otherSections, ConflictReport::resource)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("A", "MON-P1", "TEACHER_OVERLAP", List.of("B"), "T01"),
                        org.assertj.core.groups.Tuple.tuple("A", "MON-P2", "COHORT_OVERLAP", List.of("C"), "G01"),
                        org.assertj.core.groups.Tuple.tuple("A", "MON-P3", "ROOM_OVERLAP", List.of("D"), "E101"));
        System.out.println("[D3-02][infeasible-fixed-cd][loader] candidates=6 positions=" + describe(input));
    }

    @Test
    @DisplayName("D3-04 跨区 20 分钟：单项与全量校验一致报 TRAVEL_GAP(20/30)，校验零 SQL；只把 P2 开始改到 10:10 即通过")
    void travelVariantTwentyMinutesAndThirtyMinuteBoundary() {
        testDataReset.reset("day03/01_four_sections.sql", "day03/variants/03_travel_campus.sql", "day03/02_freeze.sql");
        SolveInput input = loader.load("T26F");
        assertThat(input.candidateCount()).isEqualTo(6);
        assertThat(input.placementsOf("A")).extracting(SolveInputLoaderTest::describePlacement)
                .containsExactly("MON-P2/E101(1)");
        assertThat(input.placementsOf("B")).hasSize(1);
        assertThat(input.placementsOf("C")).hasSize(2);
        assertThat(input.placementsOf("D")).hasSize(2);
        Placement a = input.placementsOf("A").get(0);
        Placement b = input.placementsOf("B").get(0);

        sqlAppender.list.clear();
        List<Conflict> singleAdd = ScheduleValidator.checkAdd(input.context(),
                List.of(a.assignment()), b.assignment());
        List<Conflict> fullCheck = ScheduleValidator.checkAll(input.context(),
                List.of(a.assignment(), b.assignment()));
        long checkSql = preparingSql().size();
        assertThat(checkSql).isZero();
        assertThat(singleAdd).hasSize(1);
        assertThat(fullCheck).hasSize(1);
        assertThat(singleAdd.get(0).code()).isEqualTo("TRAVEL_GAP");
        assertThat(fullCheck.get(0).code()).isEqualTo("TRAVEL_GAP");
        assertThat(singleAdd.get(0).actualMinutes()).isEqualTo(20);
        assertThat(singleAdd.get(0).requiredMinutes()).isEqualTo(30);
        assertThat(singleAdd.get(0).resource()).isEqualTo("T01");
        assertThat(singleAdd.get(0).sections()).containsExactly("A", "B");

        SolveResult result = solver.solve(input);
        assertThat(preparingSql()).isEmpty();
        assertThat(result.status()).isEqualTo(SolveResult.INFEASIBLE);
        assertThat(result.visitedNodes()).isEqualTo(2);
        assertThat(result.conflicts()).hasSize(1);
        ConflictReport report = result.conflicts().get(0);
        assertThat(report.code()).isEqualTo("TRAVEL_GAP");
        assertThat(report.sectionCode()).isEqualTo("B");
        assertThat(report.slotCode()).isEqualTo("MON-P1");
        assertThat(report.roomCode()).isEqualTo("E201");
        assertThat(report.otherSections()).containsExactly("A");
        assertThat(report.resource()).isEqualTo("T01");
        assertThat(report.actual()).isEqualTo("20");
        assertThat(report.required()).isEqualTo("30");
        System.out.println("[D3-04][travel20][loader] positions=" + describe(input)
                + " singleCheckAdd=" + singleAdd + " checkAll=" + fullCheck + " sql=" + checkSql);
        System.out.println("[D3-04][travel20][solver] status=" + result.status() + " visited="
                + result.visitedNodes() + " conflicts=" + result.conflicts());

        // 自选边界：只改一次换场间隔——把 MON-P2 开始时间从 10:00 改为 10:10，可用换场 20 -> 30 分钟
        jdbcTemplate.update("UPDATE slot SET start_time = '10:10:00' WHERE slot_code = 'MON-P2' "
                + "AND term_id = (SELECT id FROM term WHERE term_code = 'T26F')");
        sqlAppender.list.clear();
        SolveInput boundaryInput = loader.load("T26F");
        long reloadSql = preparingSql().size();
        assertThat(reloadSql).isEqualTo(7);
        sqlAppender.list.clear();
        Placement a2 = boundaryInput.placementsOf("A").get(0);
        Placement b2 = boundaryInput.placementsOf("B").get(0);
        List<Conflict> boundaryAdd = ScheduleValidator.checkAdd(boundaryInput.context(),
                List.of(a2.assignment()), b2.assignment());
        List<Conflict> boundaryAll = ScheduleValidator.checkAll(boundaryInput.context(),
                List.of(a2.assignment(), b2.assignment()));
        long boundaryCheckSql = preparingSql().size();
        SolveResult boundaryResult = solver.solve(boundaryInput);
        assertThat(boundaryAdd).isEmpty();
        assertThat(boundaryAll).isEmpty();
        assertThat(boundaryCheckSql).isZero();
        assertThat(boundaryResult.status()).isEqualTo(SolveResult.OPTIMAL);
        assertThat(boundaryResult.bestPenalty()).isEqualTo(7);
        assertThat(ScheduleSolverTest.describe(boundaryResult.items())).containsExactly(
                "A=MON-P2/E101(1)", "B=MON-P1/E201(0)", "C=MON-P3/E201(5)", "D=MON-P3/E101(1)");
        System.out.println("[D3-04][boundary-30min] A.P2.start=10:10 gap=30min singleCheckAdd=" + boundaryAdd
                + " checkAll=" + boundaryAll + " sqlDuringCheck=" + boundaryCheckSql
                + " solver=" + boundaryResult.status() + " best=" + boundaryResult.bestPenalty()
                + " items=" + ScheduleSolverTest.describe(boundaryResult.items()));
    }

    @Test
    @DisplayName("自选边界（只改校区的对照）：通勤变体把机房 E201 移回东区 -> 20 分钟同校区不报 TRAVEL_GAP，OPTIMAL 7 分")
    void sameCampusBoundaryVariantBecomesOptimal() {
        testDataReset.reset("day03/01_four_sections.sql", "day03/variants/04_boundary_same_campus.sql",
                "day03/02_freeze.sql");
        SolveInput input = loader.load("T26F");
        assertThat(input.candidateCount()).isEqualTo(6);
        assertThat(input.placementCount()).isEqualTo(6);
        Placement a = input.placementsOf("A").get(0);
        Placement b = input.placementsOf("B").get(0);

        sqlAppender.list.clear();
        List<Conflict> add = ScheduleValidator.checkAdd(input.context(), List.of(a.assignment()), b.assignment());
        List<Conflict> all = ScheduleValidator.checkAll(input.context(),
                List.of(a.assignment(), b.assignment()));
        SolveResult result = solver.solve(input);
        assertThat(preparingSql()).isEmpty();
        assertThat(add).isEmpty();
        assertThat(all).isEmpty();
        assertThat(result.status()).isEqualTo(SolveResult.OPTIMAL);
        assertThat(result.bestPenalty()).isEqualTo(7);
        assertThat(ScheduleSolverTest.describe(result.items())).containsExactly(
                "A=MON-P2/E101(1)", "B=MON-P1/E201(0)", "C=MON-P3/E201(5)", "D=MON-P3/E101(1)");
        System.out.printf("[D3-04][boundary-same-campus] E201=东区 A仅P2 gap=20min sameCampus -> "
                        + "checkAdd=%s checkAll=%s solver=%s best=%s items=%s%n",
                add, all, result.status(), result.bestPenalty(), ScheduleSolverTest.describe(result.items()));
    }

    @Test
    @DisplayName("主线库 E01：12 个教学班 / 13 条候选，E01 两个时段 × 两间合规机房 = 4 个可选位置")
    void mainLineFixtureLoadsTwelveSectionsAndE01FourPlacements() {
        testDataReset.resetToMainFixture();
        jdbcTemplate.update("UPDATE term SET frozen = 1 WHERE term_code = 'T26F'");
        sqlAppender.list.clear();
        SolveInput input = loader.load("T26F");

        assertThat(input.sections()).hasSize(12);
        assertThat(input.sectionCodes()).containsExactly(
                "E01", "E02", "E03", "E04", "M01", "M02", "M03", "M04", "M05", "M06", "M07", "M08");
        assertThat(input.candidateCount()).isEqualTo(13);
        assertThat(input.candidateCountOf("E01")).isEqualTo(2);
        assertThat(input.placementsOf("E01")).extracting(SolveInputLoaderTest::describePlacement)
                .containsExactly("TUE-P2/E201(0)", "TUE-P2/W201(0)", "WED-P2/E201(1)", "WED-P2/W201(1)");
        assertThat(preparingSql()).hasSize(7);
        System.out.println("[D3-01][main-line] sections=" + input.sections().size()
                + " candidates=" + input.candidateCount() + " E01 candidates=" + input.candidateCountOf("E01")
                + " E01 placements=" + describePlacements(input.placementsOf("E01")));
    }

    @Test
    @DisplayName("D3-01 输入顺序稳定性：整体倒序插入的记录与正序库得到完全相同的每班位置列表与最优安排")
    void reorderedInputRecordsProduceIdenticalPlacements() {
        testDataReset.reset("day03/01_four_sections_reordered.sql", "day03/02_freeze.sql");
        List<String> reversedSectionPkOrder = jdbcTemplate.queryForList(
                "SELECT code FROM section ORDER BY id", String.class);
        SolveInput reorderedInput = loader.load("T26F");

        testDataReset.reset("day03/01_four_sections.sql", "day03/02_freeze.sql");
        List<String> normalSectionPkOrder = jdbcTemplate.queryForList(
                "SELECT code FROM section ORDER BY id", String.class);
        SolveInput normalInput = loader.load("T26F");

        assertThat(normalSectionPkOrder).containsExactly("A", "B", "C", "D");
        assertThat(reversedSectionPkOrder).containsExactly("D", "C", "B", "A");
        assertThat(describe(reorderedInput)).isEqualTo(describe(normalInput));
        assertThat(describe(reorderedInput)).containsExactly(
                "A=[MON-P1/E101(0), MON-P2/E101(1), MON-P3/E101(4)]",
                "B=[MON-P1/E201(0)]",
                "C=[MON-P2/E201(0), MON-P3/E201(5)]",
                "D=[MON-P2/E101(0), MON-P3/E101(1)]");

        SolveResult normalResult = solver.solve(normalInput);
        SolveResult reorderedResult = solver.solve(reorderedInput);
        assertThat(normalResult.status()).isEqualTo(SolveResult.OPTIMAL);
        assertThat(reorderedResult.status()).isEqualTo(SolveResult.OPTIMAL);
        assertThat(normalResult.bestPenalty()).isEqualTo(4);
        assertThat(reorderedResult.bestPenalty()).isEqualTo(4);
        assertThat(ScheduleSolverTest.describe(reorderedResult.items()))
                .isEqualTo(ScheduleSolverTest.describe(normalResult.items()))
                .containsExactly("A=MON-P3/E101(4)", "B=MON-P1/E201(0)", "C=MON-P2/E201(0)", "D=MON-P2/E101(0)");
        System.out.println("[D3-01][order-stability] normalPkOrder=" + normalSectionPkOrder
                + " reversedPkOrder=" + reversedSectionPkOrder + " placementsEqual=" + describe(reorderedInput)
                + " both=" + normalResult.status() + "/" + normalResult.bestPenalty()
                + " items=" + ScheduleSolverTest.describe(normalResult.items()));
    }

    // ------------------------------------------------------------------

    private List<String> preparingSql() {
        List<String> sql = new ArrayList<>();
        for (ILoggingEvent event : sqlAppender.list) {
            String message = event.getFormattedMessage();
            if (message.startsWith("==>  Preparing:")) {
                sql.add(message.substring("==>  Preparing:".length()).trim());
            }
        }
        return sql;
    }

    private static List<String> describe(SolveInput input) {
        List<String> lines = new ArrayList<>();
        for (String code : input.sectionCodes()) {
            lines.add(code + "=" + describePlacements(input.placementsOf(code)));
        }
        return lines;
    }

    private static List<String> describePlacements(List<Placement> placements) {
        return placements.stream().map(SolveInputLoaderTest::describePlacement).toList();
    }

    private static String describePlacement(Placement p) {
        return p.slotCode() + "/" + p.roomCode() + "(" + p.penalty() + ")";
    }
}