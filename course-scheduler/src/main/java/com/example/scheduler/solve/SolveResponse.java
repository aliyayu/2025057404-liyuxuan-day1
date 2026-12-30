package com.example.scheduler.solve;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

/**
 * 求解接口响应体。
 *
 * <p>三种求解响应都带 status、visitedNodes、prunedNodes、bestPenalty：
 * <ul>
 *   <li>OPTIMAL（HTTP 201）：额外带 planId、totalPenalty、items；</li>
 *   <li>BUDGET_EXHAUSTED（HTTP 200）：只带计数与 bestPenalty（尚无完整解时为 null），没有 planId，不写库；</li>
 *   <li>INFEASIBLE（HTTP 422）：额外带 code、message、requestId 与 conflicts 无解证据，不写库。</li>
 * </ul>
 * bestPenalty 始终序列化（允许 JSON null）；其余可空字段为 null 时省略。
 */
public record SolveResponse(
        String status,
        int visitedNodes,
        int prunedNodes,
        Integer bestPenalty,
        @JsonInclude(JsonInclude.Include.NON_NULL) Integer totalPenalty,
        @JsonInclude(JsonInclude.Include.NON_NULL) Long planId,
        @JsonInclude(JsonInclude.Include.NON_NULL) List<Item> items,
        @JsonInclude(JsonInclude.Include.NON_NULL) List<ConflictReport> conflicts,
        @JsonInclude(JsonInclude.Include.NON_NULL) String code,
        @JsonInclude(JsonInclude.Include.NON_NULL) String message,
        @JsonInclude(JsonInclude.Include.NON_NULL) String requestId) {

    /**
     * 方案明细项：数据库三段主键（sectionId/slotId/roomId）与对应业务编码、罚分。
     */
    public record Item(
            Long sectionId, String sectionCode,
            Long slotId, String slotCode,
            Long roomId, String roomCode,
            int penalty) {
    }
}