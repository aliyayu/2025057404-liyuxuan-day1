package com.example.scheduler.plan;

import com.example.scheduler.common.ApiException;
import com.example.scheduler.common.ErrorCodes;
import com.example.scheduler.solve.Placement;
import com.example.scheduler.solve.SolveInput;
import com.example.scheduler.term.Term;
import com.example.scheduler.term.TermMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

/**
 * 草稿写入器：独立的 Spring Bean，由 SolveService 在「搜索结束并复核通过」之后调用，
 * 因此写事务只在真正需要落库时才开启，搜索阶段不占用写事务。
 *
 * <p>事务内动作顺序：
 * <ol>
 *   <li>按学期主键锁定读取（SELECT ... FOR UPDATE），重新检查阶段与冻结标志；</li>
 *   <li>插入 plan 主表（状态 DRAFT）并取得自增主键；</li>
 *   <li>为本批明细填写相同的方案编号，一条批量 INSERT 写入 plan_item；</li>
 *   <li>方法正常返回后提交事务；任何运行时异常都会让主表与明细一起回滚。</li>
 * </ol>
 * 正式工程不提供任何故障开关；测试中的故障注入由测试子类覆写受保护方法完成。
 */
@Component
public class DraftWriter {

    private static final Logger log = LoggerFactory.getLogger(DraftWriter.class);

    private final TermMapper termMapper;
    private final PlanMapper planMapper;
    private final PlanItemMapper planItemMapper;

    public DraftWriter(TermMapper termMapper, PlanMapper planMapper, PlanItemMapper planItemMapper) {
        this.termMapper = termMapper;
        this.planMapper = planMapper;
        this.planItemMapper = planItemMapper;
    }

    /**
     * 在单个事务中保存整张课表，成功提交后返回新方案主键。
     *
     * @param input        求解输入（提供学期主键 termId）
     * @param placements   经 SolveService 复核通过的完整明细
     * @param totalPenalty 复核后按冻结候选重算的总罚分
     */
    @Transactional
    public Long writeDraft(SolveInput input, List<Placement> placements, int totalPenalty) {
        // 1. 按学期主键锁定读取，重新检查状态与冻结标志（防搜索期间学期被冻结/关闭/取消冻结）
        Term term = termMapper.selectByIdForUpdate(input.termId());
        if (term == null) {
            throw new ApiException(HttpStatus.NOT_FOUND, ErrorCodes.TERM_NOT_FOUND,
                    "学期不存在：id=" + input.termId());
        }
        if (!"PREPARING".equals(term.getPhase())) {
            throw new ApiException(HttpStatus.CONFLICT, ErrorCodes.TERM_NOT_EDITABLE,
                    "学期 " + term.getTermCode() + " 状态已变化（当前阶段 " + term.getPhase() + "），拒绝生成草稿");
        }
        if (!Integer.valueOf(1).equals(term.getFrozen())) {
            throw new ApiException(HttpStatus.CONFLICT, ErrorCodes.TERM_NOT_FROZEN,
                    "学期 " + term.getTermCode() + " 冻结状态已变化（当前 frozen=" + term.getFrozen() + "），拒绝生成草稿");
        }

        // 2. 新建草稿主记录并取得自增主键
        Plan plan = new Plan();
        plan.setTermId(input.termId());
        plan.setStatus(Plan.STATUS_DRAFT);
        plan.setTotalPenalty(totalPenalty);
        planMapper.insert(plan);
        Long planId = plan.getId();
        if (planId == null) {
            throw new IllegalStateException("方案主表未返回自增主键");
        }

        // 3. 为本批明细填写相同方案编号，批量写入
        List<PlanItem> entities = new ArrayList<>(placements.size());
        for (Placement placement : placements) {
            PlanItem item = new PlanItem();
            item.setPlanId(planId);
            item.setSectionId(placement.sectionId());
            item.setSlotId(placement.slotId());
            item.setRoomId(placement.roomId());
            entities.add(item);
        }
        writeItems(planId, entities);

        log.info("draft plan written term={} planId={} status={} totalPenalty={} itemCount={}",
                term.getTermCode(), planId, Plan.STATUS_DRAFT, totalPenalty, entities.size());
        return planId;
    }

    /** 受保护扩展点：供测试子类在一部分明细写入后注入运行时异常，验证整事务回滚。 */
    protected void writeItems(Long planId, List<PlanItem> items) {
        planItemMapper.insertBatch(items);
    }
}