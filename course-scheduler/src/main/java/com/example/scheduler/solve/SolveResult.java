package com.example.scheduler.solve;

import java.util.List;

/**
 * 求解结论。
 *
 * @param status       OPTIMAL（已证明最优）/ INFEASIBLE（已证明无解）/ BUDGET_EXHAUSTED（预算耗尽，尚未判定）
 * @param bestPenalty  已找到的最低完整解总罚分；尚无完整解或无解时为 null（预算耗尽但已有完整解时保留该值）
 * @param visitedNodes 访问节点数：空课表算第 1 个节点，每成功加入一个教学班形成子节点 +1；被校验器拒绝的候选不计数
 * @param prunedNodes  被下界剪掉的节点数：进入某节点时 当前罚分+剩余班最低罚分下界 ≥ 已知最好罚分，跳过其整棵子树 +1
 * @param items        仅 OPTIMAL 时给出：按教学班编码排序的完整明细
 * @param conflicts    仅 INFEASIBLE 时给出：无解诊断证据
 */
public record SolveResult(
        String status,
        Integer bestPenalty,
        int visitedNodes,
        int prunedNodes,
        List<Placement> items,
        List<ConflictReport> conflicts) {

    public static final String OPTIMAL = "OPTIMAL";
    public static final String INFEASIBLE = "INFEASIBLE";
    public static final String BUDGET_EXHAUSTED = "BUDGET_EXHAUSTED";

    public SolveResult {
        items = items == null ? List.of() : List.copyOf(items);
        conflicts = conflicts == null ? List.of() : List.copyOf(conflicts);
    }

    public boolean optimal() {
        return OPTIMAL.equals(status);
    }

    public boolean infeasible() {
        return INFEASIBLE.equals(status);
    }

    public boolean budgetExhausted() {
        return BUDGET_EXHAUSTED.equals(status);
    }
}