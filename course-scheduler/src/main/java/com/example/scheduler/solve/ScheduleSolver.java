package com.example.scheduler.solve;

import com.example.scheduler.schedule.Assignment;
import com.example.scheduler.schedule.Conflict;
import com.example.scheduler.schedule.ScheduleValidator;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;

/**
 * 排课回溯搜索器（纯 Java，不依赖 Spring / MyBatis / 数据库）。
 *
 * <p>算法要点：
 * <ol>
 *   <li>每次求解新建 {@link SearchState}，不共享工作课表、资源占用、当前分数或最佳记录；</li>
 *   <li>按稳定顺序选择未排教学班：默认「可用位置最少优先（并列按教学班编码）」，也可切到纯编码顺序做对照；</li>
 *   <li>依次尝试该班的可用位置，调用第 2 天 {@link ScheduleValidator#checkAdd} 做硬约束校验；</li>
 *   <li>排完全部教学班后检查每班恰好一次并调用 {@link ScheduleValidator#checkAll} 全量复核，严格更低才更新最佳答案（同分保留遍历顺序第一份）；</li>
 *   <li>分支限界：当前罚分 + 每个未排班各自最低候选罚分 ≥ 已知最好罚分时剪掉整棵子树；</li>
 *   <li>节点预算：空课表算第 1 个节点，每成功加入一个教学班形成子节点再计一次；</li>
 *   <li>被校验器直接拒绝的候选不产生子节点、不消耗预算。</li>
 * </ol>
 */
public class ScheduleSolver {

    /** 默认搜索预算：最多访问 100000 个节点。 */
    public static final int DEFAULT_MAX_NODES = 100000;

    /** 未排教学班的选择策略。 */
    public enum SectionOrder {
        /** 可用位置最少的班优先，数量相同按教学班编码升序（稳定）。 */
        FEWEST_PLACEMENTS_FIRST,
        /** 直接按教学班编码升序。 */
        CODE_ORDER
    }

    public SolveResult solve(SolveInput input) {
        return solve(input, DEFAULT_MAX_NODES, line -> { }, SectionOrder.FEWEST_PLACEMENTS_FIRST);
    }

    public SolveResult solve(SolveInput input, int maxNodes) {
        return solve(input, maxNodes, line -> { }, SectionOrder.FEWEST_PLACEMENTS_FIRST);
    }

    public SolveResult solve(SolveInput input, int maxNodes, Consumer<String> trace) {
        return solve(input, maxNodes, trace, SectionOrder.FEWEST_PLACEMENTS_FIRST);
    }

    public SolveResult solve(SolveInput input, int maxNodes, Consumer<String> trace, SectionOrder sectionOrder) {
        Objects.requireNonNull(input, "input 不能为空");
        Objects.requireNonNull(trace, "trace 不能为空");
        Objects.requireNonNull(sectionOrder, "sectionOrder 不能为空");
        if (maxNodes <= 0) {
            throw new IllegalArgumentException("maxNodes 必须是正整数");
        }
        SearchState state = new SearchState(input, maxNodes);
        trace.accept("INIT term=" + input.termCode() + " sections=" + input.sections().size()
                + " placements=" + input.placementCount() + " maxNodes=" + maxNodes
                + " strategy=" + sectionOrder);

        // 0. 输入阶段即可证明的无解：存在没有任何可用位置的教学班（例如 39 座机房导致 B、C 无机房可用）
        List<ConflictReport> inputConflicts = inputBlockingConflicts(input);
        if (!inputConflicts.isEmpty()) {
            trace.accept("node=1 INFEASIBLE-BY-INPUT zeroPlacementSections="
                    + inputConflicts.stream().map(ConflictReport::sectionCode).distinct().toList());
            return new SolveResult(SolveResult.INFEASIBLE, null, state.visitedNodes(), state.prunedNodes(),
                    List.of(), sortReports(inputConflicts));
        }

        // 1. 固定本次求解的稳定遍历顺序（区间 [depth, n) 的最小罚分后缀和用于下界剪枝）
        List<SolveInput.SectionInfo> order = orderedSections(input, sectionOrder);
        int n = order.size();
        int[] suffixMinPenalty = new int[n + 1];
        for (int i = n - 1; i >= 0; i--) {
            int min = input.placementsOf(order.get(i).code()).stream().mapToInt(Placement::penalty).min().orElse(0);
            suffixMinPenalty[i] = suffixMinPenalty[i + 1] + min;
        }
        trace.accept("ORDER " + order.stream().map(SolveInput.SectionInfo::code).toList()
                + " minPenaltySuffix=" + java.util.Arrays.toString(suffixMinPenalty));
        if (n == 0) {
            state.recordBest(0);
            trace.accept("RESULT status=OPTIMAL bestPenalty=0 visitedNodes=1 prunedNodes=0");
            return new SolveResult(SolveResult.OPTIMAL, 0, state.visitedNodes(), state.prunedNodes(), List.of(), List.of());
        }

        // 2. 深度优先回溯搜索
        dfs(0, order, suffixMinPenalty, state, trace);

        int visited = state.visitedNodes();
        int pruned = state.prunedNodes();
        if (state.budgetExhausted()) {
            trace.accept("RESULT status=BUDGET_EXHAUSTED bestPenalty=" + state.bestPenalty()
                    + " visitedNodes=" + visited + " prunedNodes=" + pruned);
            return new SolveResult(SolveResult.BUDGET_EXHAUSTED, state.bestPenalty(), visited, pruned,
                    List.of(), List.of());
        }
        if (state.bestPenalty() != null) {
            List<Placement> items = new ArrayList<>(state.bestPlacements());
            items.sort(Comparator.comparing(Placement::sectionCode));
            trace.accept("RESULT status=OPTIMAL bestPenalty=" + state.bestPenalty()
                    + " firstFoundAtNode=" + state.bestFoundAtNode()
                    + " visitedNodes=" + visited + " prunedNodes=" + pruned);
            return new SolveResult(SolveResult.OPTIMAL, state.bestPenalty(), visited, pruned, items, List.of());
        }
        trace.accept("RESULT status=INFEASIBLE visitedNodes=" + visited + " prunedNodes=" + pruned
                + " conflicts=" + state.conflicts().size());
        return new SolveResult(SolveResult.INFEASIBLE, null, visited, pruned, List.of(), sortReports(state.conflicts()));
    }

    private void dfs(int depth, List<SolveInput.SectionInfo> order, int[] suffixMinPenalty,
                     SearchState state, Consumer<String> trace) {
        if (state.budgetExhausted()) {
            return;
        }
        int nodeId = state.visitedNodes();
        int n = order.size();

        // 叶子节点：排完全部教学班，先核对每班恰好出现一次，再做全量校验
        if (depth == n) {
            boolean exactlyOnce = sectionsExactlyOnce(state);
            List<Conflict> fullCheck = ScheduleValidator.checkAll(state.input().context(), state.assignments());
            int penalty = state.currentPenalty();
            if (exactlyOnce && fullCheck.isEmpty()) {
                if (state.bestPenalty() == null || penalty < state.bestPenalty()) {
                    state.recordBest(penalty);
                    trace.accept("node=" + nodeId + " COMPLETE penalty=" + penalty + " -> newBest="
                            + state.bestPenalty() + " (foundAtNode=" + state.bestFoundAtNode() + ")");
                } else {
                    trace.accept("node=" + nodeId + " COMPLETE penalty=" + penalty
                            + " notBetterThanBest=" + state.bestPenalty());
                }
            } else {
                trace.accept("node=" + nodeId + " COMPLETE rejected exactlyOnce=" + exactlyOnce
                        + " fullCheck=" + fullCheck.size());
            }
            return;
        }

        // 分支限界剪枝：已有完整解且 当前罚分 + 剩余班最低罚分之和 ≥ 最好罚分，整棵子树不必再搜
        if (state.bestPenalty() != null) {
            int lowerBound = state.currentPenalty() + suffixMinPenalty[depth];
            if (lowerBound >= state.bestPenalty()) {
                int prunedCount = state.incrementPruned();
                trace.accept("node=" + nodeId + " PRUNE depth=" + depth
                        + " currentPenalty=" + state.currentPenalty()
                        + " lowerBound=" + lowerBound + " bestPenalty=" + state.bestPenalty()
                        + " (prunedNodes=" + prunedCount + ")");
                return;
            }
        }

        SolveInput.SectionInfo section = order.get(depth);
        List<Placement> options = state.input().placementsOf(section.code());
        List<ConflictReport> localFailures = new ArrayList<>();
        boolean anyValid = false;

        for (Placement placement : options) {
            List<Conflict> conflicts = ScheduleValidator.checkAdd(
                    state.input().context(), state.assignments(), placement.assignment());
            if (!conflicts.isEmpty()) {
                trace.accept("node=" + nodeId + " REJECT section=" + section.code()
                        + " slot=" + placement.slotCode() + " room=" + placement.roomCode()
                        + " codes=" + conflicts.stream().map(Conflict::code).toList());
                for (Conflict conflict : conflicts) {
                    localFailures.add(toReport(section.code(), placement, conflict));
                }
                continue;
            }
            // 创建子节点前检查预算；预算已用完且仍有可探索分支 -> 标记预算耗尽并中断回溯
            if (state.visitedNodes() >= state.maxNodes()) {
                state.markBudgetExhausted();
                trace.accept("node=" + nodeId + " BUDGET_EXHAUSTED beforeChild section=" + section.code()
                        + " slot=" + placement.slotCode() + " room=" + placement.roomCode()
                        + " visitedNodes=" + state.visitedNodes() + " maxNodes=" + state.maxNodes());
                return;
            }
            anyValid = true;
            state.push(placement);
            int childNode = state.incrementVisited();
            trace.accept("node=" + childNode + " ENTER section=" + section.code()
                    + " slot=" + placement.slotCode() + " room=" + placement.roomCode()
                    + " +penalty=" + placement.penalty() + " currentPenalty=" + state.currentPenalty()
                    + " working=" + state.working().size()
                    + " teacherUse=" + state.teacherUsage()
                    + " roomUse=" + state.roomUsage()
                    + " cohortUse=" + state.cohortUsage());
            dfs(depth + 1, order, suffixMinPenalty, state, trace);
            boolean aborted = state.budgetExhausted();
            Placement removed = state.pop();
            trace.accept("node=" + nodeId + " UNDO section=" + removed.sectionCode()
                    + " fromNode=" + childNode + " currentPenalty=" + state.currentPenalty()
                    + " workingSize=" + state.working().size()
                    + " teacherUse=" + state.teacherUsage()
                    + " roomUse=" + state.roomUsage());
            if (aborted) {
                return;
            }
        }

        if (!anyValid) {
            // 该前缀下所有候选位置都被硬规则拒绝：记录这一层受阻证据（只对无解结论有用，成功求解时丢弃）
            for (ConflictReport report : localFailures) {
                state.addConflict(report);
            }
            trace.accept("node=" + nodeId + " DEAD-END section=" + section.code()
                    + " candidates=" + options.size() + " conflictsRecorded=" + localFailures.size());
        }
    }

    private static boolean sectionsExactlyOnce(SearchState state) {
        SolveInput input = state.input();
        if (state.working().size() != input.sections().size()) {
            return false;
        }
        Set<Long> ids = new HashSet<>();
        Set<String> codes = new HashSet<>();
        for (Placement placement : state.working()) {
            ids.add(placement.sectionId());
            codes.add(placement.sectionCode());
        }
        if (ids.size() != input.sections().size() || codes.size() != input.sections().size()) {
            return false;
        }
        return codes.equals(new HashSet<>(input.sectionCodes()));
    }

    private static ConflictReport toReport(String blockedSection, Placement placement, Conflict conflict) {
        List<String> others = conflict.sections().stream()
                .filter(code -> !blockedSection.equals(code))
                .toList();
        String actual = conflict.actualMinutes() == null ? null : String.valueOf(conflict.actualMinutes());
        String required = conflict.requiredMinutes() == null ? null : String.valueOf(conflict.requiredMinutes());
        return new ConflictReport(blockedSection, placement.slotCode(), placement.roomCode(),
                conflict.code(), others, conflict.resource(), actual, required);
    }

    /** 生成位置阶段就发现的无解证据：没有任何可用位置的教学班及其被排除的教室原因。 */
    private static List<ConflictReport> inputBlockingConflicts(SolveInput input) {
        List<ConflictReport> reports = new ArrayList<>();
        for (SolveInput.SectionInfo section : input.sections()) {
            if (!input.placementsOf(section.code()).isEmpty()) {
                continue;
            }
            List<ExcludedPlacement> excluded = input.excludedOf(section.code());
            if (excluded.isEmpty()) {
                reports.add(new ConflictReport(section.code(), null, null, "NO_AVAILABLE_PLACEMENT",
                        List.of(), null, "0", "1"));
            }
            for (ExcludedPlacement item : excluded) {
                reports.add(new ConflictReport(section.code(), item.slotCode(), item.roomCode(), item.code(),
                        List.of(), item.roomCode(), item.actual(), item.required()));
            }
        }
        return reports;
    }

    private static List<SolveInput.SectionInfo> orderedSections(SolveInput input, SectionOrder sectionOrder) {
        List<SolveInput.SectionInfo> order = new ArrayList<>(input.sections());
        if (sectionOrder == SectionOrder.CODE_ORDER) {
            order.sort(Comparator.comparing(SolveInput.SectionInfo::code));
        } else {
            order.sort(Comparator
                    .comparingInt((SolveInput.SectionInfo s) -> input.placementsOf(s.code()).size())
                    .thenComparing(SolveInput.SectionInfo::code));
        }
        return order;
    }

    private static List<ConflictReport> sortReports(List<ConflictReport> reports) {
        Comparator<ConflictReport> comparator = Comparator
                .comparing(ConflictReport::sectionCode, Comparator.nullsLast(String::compareTo))
                .thenComparing(ConflictReport::slotCode, Comparator.nullsLast(String::compareTo))
                .thenComparing(ConflictReport::roomCode, Comparator.nullsLast(String::compareTo))
                .thenComparing(ConflictReport::code, Comparator.nullsLast(String::compareTo))
                .thenComparing(r -> String.join(",", r.otherSections()));
        return reports.stream().distinct().sorted(comparator).toList();
    }
}