package com.example.scheduler.schedule;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 试排服务：保留完整 items，另取三组去重编号交给加载器；把加载发现的问题与校验器冲突合并、去重、稳定排序。
 * 整个流程只读：只调用批量查询与内存校验，不执行任何 INSERT/UPDATE/DELETE，也不会生成草稿。
 */
@Service
public class ScheduleCheckService {

    private static final Logger log = LoggerFactory.getLogger(ScheduleCheckService.class);

    private final ScheduleContextLoader contextLoader;

    public ScheduleCheckService(ScheduleContextLoader contextLoader) {
        this.contextLoader = contextLoader;
    }

    @Transactional(readOnly = true)
    public ScheduleCheckResult check(String termCode, ScheduleCheckRequest request) {
        List<ScheduleCheckItem> items = request.getItems();

        // 1. 提取三组去重编号交给加载器；原始 items 的顺序与重复条目保持不变
        Set<String> sectionCodes = new LinkedHashSet<>();
        Set<String> slotCodes = new LinkedHashSet<>();
        Set<String> roomCodes = new LinkedHashSet<>();
        List<Assignment> assignments = new ArrayList<>(items.size());
        for (ScheduleCheckItem item : items) {
            String sectionId = item.getSectionId().trim();
            String slotId = item.getSlotId().trim();
            String roomId = item.getRoomId().trim();
            sectionCodes.add(sectionId);
            slotCodes.add(slotId);
            roomCodes.add(roomId);
            assignments.add(new Assignment(sectionId, slotId, roomId));
        }

        // 2. 批量加载（此阶段执行全部 SQL）
        ScheduleContextLoader.LoadResult loaded =
                contextLoader.load(termCode, sectionCodes, slotCodes, roomCodes);

        // 3. 合并加载时发现的问题（查不到的编号定位到原条目）+ 纯内存校验器冲突
        List<Conflict> merged = new ArrayList<>(loaded.loadIssues());
        for (Assignment assignment : assignments) {
            if (loaded.missingSectionCodes().contains(assignment.sectionId())) {
                merged.add(new Conflict(Conflict.INVALID_ASSIGNMENT, List.of(assignment.sectionId()),
                        assignment.sectionId(), null, null));
            }
            if (loaded.missingSlotCodes().contains(assignment.slotId())) {
                merged.add(new Conflict(Conflict.INVALID_ASSIGNMENT, List.of(assignment.sectionId()),
                        assignment.slotId(), null, null));
            }
            if (loaded.missingRoomCodes().contains(assignment.roomId())) {
                merged.add(new Conflict(Conflict.INVALID_ASSIGNMENT, List.of(assignment.sectionId()),
                        assignment.roomId(), null, null));
            }
        }
        List<Conflict> validated = ScheduleValidator.checkAll(loaded.context(), assignments);
        merged.addAll(validated);

        // 4. 按资源去重后，按教学班编码、错误码、资源类型及编号稳定排序；只有列表为空才 valid=true
        List<Conflict> conflicts = Conflict.normalize(merged);
        log.info("schedule check term={} requestedItems={} loadedSections={} loadedCandidates={} "
                        + "loadIssues={} validatorConflicts={} mergedConflicts={} valid={}",
                termCode, assignments.size(), loaded.loadedSections(), loaded.loadedCandidates(),
                merged.size() - validated.size(), validated.size(), conflicts.size(), conflicts.isEmpty());
        return new ScheduleCheckResult(conflicts.isEmpty(), conflicts);
    }
}