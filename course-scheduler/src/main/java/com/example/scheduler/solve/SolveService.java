package com.example.scheduler.solve;

import com.example.scheduler.common.ApiException;
import com.example.scheduler.common.ErrorCodes;
import com.example.scheduler.plan.DraftWriter;
import com.example.scheduler.schedule.Assignment;
import com.example.scheduler.schedule.Conflict;
import com.example.scheduler.schedule.ScheduleValidator;
import com.fasterxml.jackson.databind.JsonNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 求解服务：校验请求 -> 批量加载冻结输入 -> 纯内存求解 -> 最优时复核 -> 调独立 Bean 落库。
 *
 * <p>本类的 solve 方法刻意不加 @Transactional：批量加载自身是只读事务，搜索和复核不占用写事务，
 * 只有确认 OPTIMAL 并且复核通过后才进入 {@link DraftWriter#writeDraft} 的独立写事务。
 */
@Service
public class SolveService {

    private static final Logger log = LoggerFactory.getLogger(SolveService.class);

    private final SolveInputLoader inputLoader;
    private final ScheduleSolver solver;
    private final DraftWriter draftWriter;

    public SolveService(SolveInputLoader inputLoader, DraftWriter draftWriter) {
        this.inputLoader = inputLoader;
        this.solver = new ScheduleSolver();
        this.draftWriter = draftWriter;
    }

    public SolveResponse solve(String termCode, SolveRequest request, String requestId) {
        // 1. 参数校验先于任何数据库访问：非法 maxNodes 直接 400 并定位字段
        int maxNodes = parseMaxNodes(request);

        // 2. 批量加载该学期冻结输入（全部 SQL 在此阶段完成）
        SolveInput input = inputLoader.load(termCode);

        // 3. 纯内存回溯搜索：搜索与复核阶段 SQL 增量为 0，不占用写事务
        SolveResult result = solver.solve(input, maxNodes);
        log.info("solve finished term={} maxNodes={} status={} bestPenalty={} visitedNodes={} prunedNodes={}",
                termCode, maxNodes, result.status(), result.bestPenalty(),
                result.visitedNodes(), result.prunedNodes());

        return switch (result.status()) {
            case SolveResult.INFEASIBLE -> new SolveResponse(
                    SolveResult.INFEASIBLE, result.visitedNodes(), result.prunedNodes(), null,
                    null, null, null, result.conflicts(),
                    ErrorCodes.SOLVE_INFEASIBLE,
                    "学期 " + termCode + " 在冻结候选下无可行排课方案（已排除全部可能）",
                    requestId);
            case SolveResult.BUDGET_EXHAUSTED -> new SolveResponse(
                    SolveResult.BUDGET_EXHAUSTED, result.visitedNodes(), result.prunedNodes(), result.bestPenalty(),
                    null, null, null, null, null, null, null);
            case SolveResult.OPTIMAL -> writeOptimal(termCode, input, result);
            default -> throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, ErrorCodes.SOLVE_RESULT_INVALID,
                    "未知求解状态：" + result.status());
        };
    }

    private SolveResponse writeOptimal(String termCode, SolveInput input, SolveResult result) {
        // 4. 写入前复核：班集合/条数、三段主键、全量校验、按冻结候选重算总罚分
        Verified verified = verifyOptimal(input, result);

        // 5. 复核通过后才调用独立 Bean 的写事务保存草稿（201 由 Controller 在提交成功后返回）
        Long planId = draftWriter.writeDraft(input, verified.placements(), verified.totalPenalty());
        List<SolveResponse.Item> items = new ArrayList<>(verified.placements().size());
        for (Placement placement : verified.placements()) {
            items.add(new SolveResponse.Item(
                    placement.sectionId(), placement.sectionCode(),
                    placement.slotId(), placement.slotCode(),
                    placement.roomId(), placement.roomCode(),
                    placement.penalty()));
        }
        log.info("solve optimal draft created term={} planId={} totalPenalty={} items={}",
                termCode, planId, verified.totalPenalty(), items.size());
        return new SolveResponse(
                SolveResult.OPTIMAL, result.visitedNodes(), result.prunedNodes(), verified.totalPenalty(),
                verified.totalPenalty(), planId, items, null, null, null, null);
    }

    private Verified verifyOptimal(SolveInput input, SolveResult result) {
        if (result.bestPenalty() == null || result.items() == null) {
            throw invalid("最优结果缺少总罚分或明细");
        }
        List<Placement> items = result.items();
        int expectedCount = input.sections().size();
        if (items.size() != expectedCount) {
            throw invalid("明细条数 " + items.size() + " 与应排教学班数 " + expectedCount + " 不一致");
        }
        Set<Long> expectedIds = new HashSet<>();
        Set<String> expectedCodes = new HashSet<>();
        for (SolveInput.SectionInfo section : input.sections()) {
            expectedIds.add(section.id());
            expectedCodes.add(section.code());
        }
        Set<Long> seenIds = new HashSet<>();
        Set<String> seenCodes = new HashSet<>();
        List<Placement> verified = new ArrayList<>(items.size());
        int totalPenalty = 0;
        for (Placement item : items) {
            if (item == null || item.sectionId() == null || item.slotId() == null || item.roomId() == null) {
                throw invalid("明细缺少 sectionId/slotId/roomId");
            }
            if (!seenIds.add(item.sectionId()) || !seenCodes.add(item.sectionCode())) {
                throw invalid("同一教学班在明细中重复出现：" + item.sectionCode());
            }
            if (!expectedIds.contains(item.sectionId()) || !expectedCodes.contains(item.sectionCode())) {
                throw invalid("明细包含不属于本学期的教学班：" + item.sectionCode());
            }
            Placement frozen = input.findPlacement(item.sectionId(), item.slotId(), item.roomId())
                    .orElseThrow(() -> invalid("明细不在冻结候选生成的可用位置中："
                            + item.sectionCode() + "/" + item.slotCode() + "/" + item.roomCode()));
            if (!frozen.sectionCode().equals(item.sectionCode())
                    || !frozen.slotCode().equals(item.slotCode())
                    || !frozen.roomCode().equals(item.roomCode())) {
                throw invalid("明细业务编码与主键不一致：" + item.sectionCode());
            }
            verified.add(frozen);
            totalPenalty += frozen.penalty();
        }
        if (!seenIds.equals(expectedIds) || !seenCodes.equals(expectedCodes)) {
            throw invalid("明细未覆盖全部应排教学班（可能用重复班掩盖缺班）");
        }
        List<Assignment> assignments = verified.stream().map(Placement::assignment).toList();
        List<Conflict> conflicts = ScheduleValidator.checkAll(input.context(), assignments);
        if (!conflicts.isEmpty()) {
            throw invalid("第 2 天全量校验器发现 " + conflicts.size() + " 条冲突");
        }
        if (totalPenalty != result.bestPenalty()) {
            throw invalid("按冻结候选重算总罚分 " + totalPenalty + " 与求解结论 " + result.bestPenalty() + " 不一致");
        }
        verified.sort(Comparator.comparing(Placement::sectionCode));
        return new Verified(verified, totalPenalty);
    }

    private static ApiException invalid(String reason) {
        return new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, ErrorCodes.SOLVE_RESULT_INVALID,
                "求解结果复核未通过：" + reason);
    }

    /** 解析 maxNodes：省略或 null 用默认值；必须是大于 0 的 JSON 整数。 */
    static int parseMaxNodes(SolveRequest request) {
        if (request == null || request.getMaxNodes() == null || request.getMaxNodes().isNull()) {
            return ScheduleSolver.DEFAULT_MAX_NODES;
        }
        JsonNode node = request.getMaxNodes();
        if (!node.isIntegralNumber() || !node.canConvertToInt()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, ErrorCodes.INVALID_FIELD,
                    "maxNodes 必须是正整数", "maxNodes");
        }
        int value = node.intValue();
        if (value <= 0) {
            throw new ApiException(HttpStatus.BAD_REQUEST, ErrorCodes.INVALID_FIELD,
                    "maxNodes 必须是正整数", "maxNodes");
        }
        return value;
    }

    private record Verified(List<Placement> placements, int totalPenalty) {
    }
}