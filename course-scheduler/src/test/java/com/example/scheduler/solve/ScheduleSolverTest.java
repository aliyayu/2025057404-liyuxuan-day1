package com.example.scheduler.solve;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Day3 任务2：ScheduleSolver 纯内存测试（不启动 Spring、不连接数据库）。
 * 覆盖原始四班、罚分变体、反序输入、剪枝、三种结论、节点预算边界、无解诊断与容量/通勤变体。
 */
class ScheduleSolverTest {

    private final ScheduleSolver solver = new ScheduleSolver();

    @Test
    @DisplayName("原始输入：OPTIMAL 4 分，明细 B=P1/C=P2/D=P2/A=P3，节点 7、剪枝 1")
    void originalInputFindsOptimum4() {
        SolveInput input = Day03Fixtures.original();
        List<String> trace = new ArrayList<>();
        SolveResult result = solver.solve(input, ScheduleSolver.DEFAULT_MAX_NODES, trace::add);
        trace.forEach(line -> System.out.println("[D3-01][trace] " + line));

        assertThat(result.status()).isEqualTo(SolveResult.OPTIMAL);
        assertThat(result.bestPenalty()).isEqualTo(4);
        assertThat(result.visitedNodes()).isEqualTo(7);
        assertThat(result.prunedNodes()).isEqualTo(1);
        assertThat(describe(result.items())).containsExactly(
                "A=MON-P3/E101(4)", "B=MON-P1/E201(0)", "C=MON-P2/E201(0)", "D=MON-P2/E101(0)");
        assertThat(trace).anyMatch(line -> line.contains("PRUNE") && line.contains("lowerBound=5"));
        System.out.printf("[D3-01][original] status=%s bestPenalty=%s visitedNodes=%d prunedNodes=%d items=%s%n",
                result.status(), result.bestPenalty(), result.visitedNodes(), result.prunedNodes(), describe(result.items()));
    }

    @Test
    @DisplayName("反例变体 A.P3 罚分 4→8：改选 A=P2，OPTIMAL 7 分；反序输入原始数据仍得 4 分")
    void penaltyVariantAndReversedInput() {
        SolveResult variant = solver.solve(Day03Fixtures.aP3Penalty8());
        assertThat(variant.status()).isEqualTo(SolveResult.OPTIMAL);
        assertThat(variant.bestPenalty()).isEqualTo(7);
        assertThat(describe(variant.items())).containsExactly(
                "A=MON-P2/E101(1)", "B=MON-P1/E201(0)", "C=MON-P3/E201(5)", "D=MON-P3/E101(1)");
        System.out.printf("[D3-01][variant A.P3=8] status=%s bestPenalty=%s visitedNodes=%d prunedNodes=%d items=%s%n",
                variant.status(), variant.bestPenalty(), variant.visitedNodes(), variant.prunedNodes(),
                describe(variant.items()));

        SolveInput reversedInput = Day03Fixtures.original().withReversedPlacements();
        List<String> reversedTrace = new ArrayList<>();
        SolveResult reversed = solver.solve(reversedInput, ScheduleSolver.DEFAULT_MAX_NODES, reversedTrace::add);
        assertThat(reversed.status()).isEqualTo(SolveResult.OPTIMAL);
        assertThat(reversed.bestPenalty()).isEqualTo(4);
        assertThat(describe(reversed.items())).containsExactly(
                "A=MON-P3/E101(4)", "B=MON-P1/E201(0)", "C=MON-P2/E201(0)", "D=MON-P2/E101(0)");
        System.out.printf("[D3-01][reversed] status=%s bestPenalty=%s visitedNodes=%d prunedNodes=%d items=%s%n",
                reversed.status(), reversed.bestPenalty(), reversed.visitedNodes(), reversed.prunedNodes(),
                describe(reversed.items()));
    }

    @Test
    @DisplayName("无解快照：INFEASIBLE，A 的三个候选分别撞 B 教师、C 行政班、D 教室")
    void infeasibleSnapshotReportsThreeBlockagesOfA() {
        List<String> trace = new ArrayList<>();
        SolveResult result = solver.solve(Day03Fixtures.infeasible(), ScheduleSolver.DEFAULT_MAX_NODES, trace::add);
        trace.forEach(line -> System.out.println("[D3-02][trace] " + line));

        assertThat(result.status()).isEqualTo(SolveResult.INFEASIBLE);
        assertThat(result.bestPenalty()).isNull();
        assertThat(result.visitedNodes()).isEqualTo(4);
        assertThat(result.prunedNodes()).isZero();
        assertThat(result.conflicts()).hasSize(3);

        ConflictReport p1 = result.conflicts().get(0);
        assertThat(p1.sectionCode()).isEqualTo("A");
        assertThat(p1.slotCode()).isEqualTo("MON-P1");
        assertThat(p1.roomCode()).isEqualTo("E101");
        assertThat(p1.code()).isEqualTo("TEACHER_OVERLAP");
        assertThat(p1.otherSections()).containsExactly("B");
        assertThat(p1.resource()).isEqualTo("T01");

        ConflictReport p2 = result.conflicts().get(1);
        assertThat(p2.sectionCode()).isEqualTo("A");
        assertThat(p2.slotCode()).isEqualTo("MON-P2");
        assertThat(p2.roomCode()).isEqualTo("E101");
        assertThat(p2.code()).isEqualTo("COHORT_OVERLAP");
        assertThat(p2.otherSections()).containsExactly("C");
        assertThat(p2.resource()).isEqualTo("G01");

        ConflictReport p3 = result.conflicts().get(2);
        assertThat(p3.sectionCode()).isEqualTo("A");
        assertThat(p3.slotCode()).isEqualTo("MON-P3");
        assertThat(p3.roomCode()).isEqualTo("E101");
        assertThat(p3.code()).isEqualTo("ROOM_OVERLAP");
        assertThat(p3.otherSections()).containsExactly("D");
        assertThat(p3.resource()).isEqualTo("E101");

        System.out.println("[D3-02][infeasible] conflicts=" + result.conflicts());
    }

    @Test
    @DisplayName("节点预算：maxNodes=1 只访问空课表根节点，BUDGET_EXHAUSTED 且无最好分")
    void maxNodesOneExhaustedAtRoot() {
        SolveResult result = solver.solve(Day03Fixtures.original(), 1);
        assertThat(result.status()).isEqualTo(SolveResult.BUDGET_EXHAUSTED);
        assertThat(result.visitedNodes()).isEqualTo(1);
        assertThat(result.prunedNodes()).isZero();
        assertThat(result.bestPenalty()).isNull();
        assertThat(result.items()).isEmpty();
        System.out.printf("[D3-03][maxNodes=1] status=%s bestPenalty=%s visitedNodes=%d prunedNodes=%d%n",
                result.status(), result.bestPenalty(), result.visitedNodes(), result.prunedNodes());
    }

    @Test
    @DisplayName("预算边界 A：恰好在最后一个必要节点用完预算（maxNodes=7）仍返回 OPTIMAL；maxNodes=6 则未证明最优")
    void budgetExactlyAtLastNecessaryNode() {
        SolveResult exact = solver.solve(Day03Fixtures.original(), 7);
        assertThat(exact.status()).isEqualTo(SolveResult.OPTIMAL);
        assertThat(exact.bestPenalty()).isEqualTo(4);
        assertThat(exact.visitedNodes()).isEqualTo(7);
        assertThat(exact.prunedNodes()).isEqualTo(1);

        SolveResult oneShort = solver.solve(Day03Fixtures.original(), 6);
        assertThat(oneShort.status()).isEqualTo(SolveResult.BUDGET_EXHAUSTED);
        assertThat(oneShort.bestPenalty()).isEqualTo(4);
        assertThat(oneShort.visitedNodes()).isEqualTo(6);
        assertThat(oneShort.items()).isEmpty();
        System.out.printf("[D3-03][budget-boundary] maxNodes=7 -> %s best=%s visited=%d pruned=%d; "
                        + "maxNodes=6 -> %s best=%s visited=%d pruned=%d%n",
                exact.status(), exact.bestPenalty(), exact.visitedNodes(), exact.prunedNodes(),
                oneShort.status(), oneShort.bestPenalty(), oneShort.visitedNodes(), oneShort.prunedNodes());
    }

    @Test
    @DisplayName("预算边界 B：反序输入先找到 7 分完整解，maxNodes=5 中断时 bestPenalty=7（不是部分课表分数）")
    void budgetStopsAfterSuboptimalCompleteSolution() {
        SolveInput reversed = Day03Fixtures.original().withReversedPlacements();
        List<String> trace = new ArrayList<>();
        SolveResult result = solver.solve(reversed, 5, trace::add);
        trace.forEach(line -> System.out.println("[D3-03][reverse-budget5] " + line));

        assertThat(result.status()).isEqualTo(SolveResult.BUDGET_EXHAUSTED);
        assertThat(result.visitedNodes()).isEqualTo(5);
        assertThat(result.bestPenalty()).isEqualTo(7);
        assertThat(result.items()).isEmpty();
        // 反序输入的第 5 个节点确实是一份 7 分完整解
        assertThat(trace).anyMatch(line -> line.contains("node=5 COMPLETE penalty=7"));
        System.out.printf("[D3-03][budget-boundary-reversed] status=%s bestPenalty=%s visitedNodes=%d prunedNodes=%d%n",
                result.status(), result.bestPenalty(), result.visitedNodes(), result.prunedNodes());
    }

    @Test
    @DisplayName("39 座机房变体：生成位置阶段即发现 B、C 无机房可用，返回 ROOM_CAPACITY(39/40) 证据")
    void lab39InfeasibleDetectedAtInputGeneration() {
        SolveInput input = Day03Fixtures.lab39();
        assertThat(input.placementsOf("A")).hasSize(3);
        assertThat(input.placementsOf("B")).isEmpty();
        assertThat(input.placementsOf("C")).isEmpty();
        assertThat(input.placementsOf("D")).hasSize(2);
        assertThat(input.excludedOf("B")).anyMatch(e -> "ROOM_CAPACITY".equals(e.code())
                && "E201".equals(e.roomCode()) && "39".equals(e.actual()) && "40".equals(e.required()));

        SolveResult result = solver.solve(input);
        assertThat(result.status()).isEqualTo(SolveResult.INFEASIBLE);
        assertThat(result.visitedNodes()).isEqualTo(1);
        assertThat(result.bestPenalty()).isNull();
        Map<String, Long> capacityBySection = new LinkedHashMap<>();
        result.conflicts().stream().filter(c -> "ROOM_CAPACITY".equals(c.code()))
                .forEach(c -> capacityBySection.merge(c.sectionCode(), 1L, Long::sum));
        assertThat(capacityBySection).containsOnlyKeys("B", "C");
        assertThat(capacityBySection.get("B")).isEqualTo(1L);
        assertThat(capacityBySection.get("C")).isEqualTo(2L);
        assertThat(result.conflicts()).filteredOn(c -> "ROOM_CAPACITY".equals(c.code()))
                .allMatch(c -> "39".equals(c.actual()) && "40".equals(c.required()) && "E201".equals(c.roomCode()));
        System.out.println("[D3-04][lab39] placements=" + placementsSummary(input)
                + " conflicts=" + result.conflicts());
    }

    @Test
    @DisplayName("20 分钟跨区通勤变体：搜索到 B 与 A 同排时才发现 TRAVEL_GAP(20/30, T01)")
    void travelVariantInfeasibleDetectedDuringSearch() {
        SolveInput input = Day03Fixtures.travel();
        List<String> trace = new ArrayList<>();
        SolveResult result = solver.solve(input, ScheduleSolver.DEFAULT_MAX_NODES, trace::add);
        trace.forEach(line -> System.out.println("[D3-04][travel] " + line));

        assertThat(result.status()).isEqualTo(SolveResult.INFEASIBLE);
        assertThat(result.bestPenalty()).isNull();
        assertThat(result.visitedNodes()).isEqualTo(2);
        assertThat(result.conflicts()).hasSize(1);
        ConflictReport conflict = result.conflicts().get(0);
        assertThat(conflict.sectionCode()).isEqualTo("B");
        assertThat(conflict.slotCode()).isEqualTo("MON-P1");
        assertThat(conflict.roomCode()).isEqualTo("E201");
        assertThat(conflict.code()).isEqualTo("TRAVEL_GAP");
        assertThat(conflict.otherSections()).containsExactly("A");
        assertThat(conflict.resource()).isEqualTo("T01");
        assertThat(conflict.actual()).isEqualTo("20");
        assertThat(conflict.required()).isEqualTo("30");
        System.out.println("[D3-04][travel] conflicts=" + result.conflicts());
    }

    @Test
    @DisplayName("自选边界：通勤变体上只把机房校区移回东区 -> 20 分钟同校区不报 TRAVEL_GAP，OPTIMAL 7 分")
    void boundarySameCampusBecomesOptimal() {
        SolveInput input = Day03Fixtures.boundarySameCampus();
        SolveResult result = solver.solve(input);
        assertThat(result.status()).isEqualTo(SolveResult.OPTIMAL);
        assertThat(result.bestPenalty()).isEqualTo(7);
        assertThat(describe(result.items())).containsExactly(
                "A=MON-P2/E101(1)", "B=MON-P1/E201(0)", "C=MON-P3/E201(5)", "D=MON-P3/E101(1)");
        System.out.printf("[D3-04][boundary-same-campus] status=%s bestPenalty=%s visitedNodes=%d prunedNodes=%d items=%s%n",
                result.status(), result.bestPenalty(), result.visitedNodes(), result.prunedNodes(), describe(result.items()));
    }

    @Test
    @DisplayName("选做对照：编码顺序 vs 可用位置最少优先，两种稳定顺序都得到 OPTIMAL 4，最少优先访问节点更少")
    void sectionOrderStrategyComparison() {
        SolveResult mrv = solver.solve(Day03Fixtures.original(), ScheduleSolver.DEFAULT_MAX_NODES,
                line -> { }, ScheduleSolver.SectionOrder.FEWEST_PLACEMENTS_FIRST);
        SolveResult codeOrder = solver.solve(Day03Fixtures.original(), ScheduleSolver.DEFAULT_MAX_NODES,
                line -> { }, ScheduleSolver.SectionOrder.CODE_ORDER);
        assertThat(mrv.status()).isEqualTo(SolveResult.OPTIMAL);
        assertThat(codeOrder.status()).isEqualTo(SolveResult.OPTIMAL);
        assertThat(mrv.bestPenalty()).isEqualTo(4);
        assertThat(codeOrder.bestPenalty()).isEqualTo(4);
        assertThat(mrv.visitedNodes()).isLessThanOrEqualTo(codeOrder.visitedNodes());
        System.out.printf("[D3-optional][order-compare] fewestFirst visited=%d pruned=%d; codeOrder visited=%d pruned=%d%n",
                mrv.visitedNodes(), mrv.prunedNodes(), codeOrder.visitedNodes(), codeOrder.prunedNodes());
    }

    @Test
    @DisplayName("maxNodes 非正整数由求解器直接拒绝（接口层在此之前已返回 400）")
    void solverRejectsNonPositiveBudget() {
        assertThatThrownBy(() -> solver.solve(Day03Fixtures.original(), 0))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("maxNodes");
        assertThatThrownBy(() -> solver.solve(Day03Fixtures.original(), -3))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("maxNodes");
    }

    static List<String> describe(List<Placement> items) {
        return items.stream().map(p -> p.sectionCode() + "=" + p.slotCode() + "/" + p.roomCode()
                + "(" + p.penalty() + ")").toList();
    }

    static String placementsSummary(SolveInput input) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        input.sections().forEach(s -> counts.put(s.code(), input.placementsOf(s.code()).size()));
        return counts.toString();
    }
}