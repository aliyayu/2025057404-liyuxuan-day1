package com.example.scheduler.solve;

import com.example.scheduler.schedule.Assignment;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 一次求解独占的可变搜索状态：工作课表、资源占用记录、当前分数、最佳记录、节点计数和冲突证据。
 * 每次 {@link ScheduleSolver#solve} 都新建一个实例，因此即使求解器被 Spring 作为单例管理，
 * 并发请求之间也不会共享任何可变对象。
 */
public final class SearchState {

    private final SolveInput input;
    private final int maxNodes;
    private final List<Placement> working = new ArrayList<>();
    private final List<Assignment> assignments = new ArrayList<>();
    /** 资源占用记录：教师工号 / 教室编码 / 行政班编码 -> 已占用次数（按工作课表实时增删）。 */
    private final Map<String, Integer> teacherUsage = new LinkedHashMap<>();
    private final Map<String, Integer> roomUsage = new LinkedHashMap<>();
    private final Map<String, Integer> cohortUsage = new LinkedHashMap<>();
    private final List<ConflictReport> conflicts = new ArrayList<>();
    private final Map<String, ConflictReport> conflictKeys = new LinkedHashMap<>();

    private int currentPenalty;
    private int visitedNodes = 1; // 空课表是第一个节点
    private int prunedNodes;
    private boolean budgetExhausted;

    private Integer bestPenalty;
    private List<Placement> bestPlacements = List.of();
    private Integer bestFoundAtNode;

    SearchState(SolveInput input, int maxNodes) {
        this.input = input;
        this.maxNodes = maxNodes;
    }

    public SolveInput input() {
        return input;
    }

    public int maxNodes() {
        return maxNodes;
    }

    /** 当前工作课表（可变列表，仅供搜索器回溯时增删，不要直接保存为答案）。 */
    public List<Placement> working() {
        return working;
    }

    public List<Assignment> assignments() {
        return assignments;
    }

    public int currentPenalty() {
        return currentPenalty;
    }

    public int visitedNodes() {
        return visitedNodes;
    }

    public int prunedNodes() {
        return prunedNodes;
    }

    public boolean budgetExhausted() {
        return budgetExhausted;
    }

    public Integer bestPenalty() {
        return bestPenalty;
    }

    public List<Placement> bestPlacements() {
        return bestPlacements;
    }

    public Integer bestFoundAtNode() {
        return bestFoundAtNode;
    }

    public List<ConflictReport> conflicts() {
        return Collections.unmodifiableList(conflicts);
    }

    public Map<String, Integer> teacherUsage() {
        return Collections.unmodifiableMap(teacherUsage);
    }

    public Map<String, Integer> roomUsage() {
        return Collections.unmodifiableMap(roomUsage);
    }

    public Map<String, Integer> cohortUsage() {
        return Collections.unmodifiableMap(cohortUsage);
    }

    /** 加入一个位置：工作课表、安排列表、资源占用和当前罚分同步更新。 */
    void push(Placement placement) {
        working.add(placement);
        assignments.add(placement.assignment());
        currentPenalty += placement.penalty();
        increment(teacherUsage, placement.teacherNo());
        increment(roomUsage, placement.roomCode());
        increment(cohortUsage, placement.cohortCode());
    }

    /** 撤销最后一个位置：工作课表、资源占用和当前分数恢复到加入前的状态；最佳答案不受影响。 */
    Placement pop() {
        if (working.isEmpty()) {
            throw new IllegalStateException("工作课表为空，无法撤销");
        }
        Placement removed = working.remove(working.size() - 1);
        assignments.remove(assignments.size() - 1);
        currentPenalty -= removed.penalty();
        decrement(teacherUsage, removed.teacherNo());
        decrement(roomUsage, removed.roomCode());
        decrement(cohortUsage, removed.cohortCode());
        return removed;
    }

    int incrementVisited() {
        visitedNodes++;
        return visitedNodes;
    }

    void markBudgetExhausted() {
        budgetExhausted = true;
    }

    int incrementPruned() {
        prunedNodes++;
        return prunedNodes;
    }

    /** 保存完整解：复制一份不可变的明细列表，后续回溯清空工作课表也不会影响已保存答案。 */
    void recordBest(int penalty) {
        if (bestPenalty == null || penalty < bestPenalty) {
            bestPenalty = penalty;
            bestPlacements = List.copyOf(working);
            bestFoundAtNode = visitedNodes;
        }
    }

    void addConflict(ConflictReport report) {
        if (conflictKeys.putIfAbsent(report.dedupeKey(), report) == null) {
            conflicts.add(report);
        }
    }

    private static void increment(Map<String, Integer> usage, String key) {
        if (key == null || key.isBlank()) {
            return;
        }
        usage.merge(key, 1, Integer::sum);
    }

    private static void decrement(Map<String, Integer> usage, String key) {
        if (key == null || key.isBlank()) {
            return;
        }
        usage.computeIfPresent(key, (k, count) -> count <= 1 ? null : count - 1);
    }
}