package com.example.scheduler.solve;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.scheduler.cohort.Cohort;
import com.example.scheduler.cohort.CohortMapper;
import com.example.scheduler.common.ApiException;
import com.example.scheduler.common.ErrorCodes;
import com.example.scheduler.room.Room;
import com.example.scheduler.room.RoomMapper;
import com.example.scheduler.schedule.Assignment;
import com.example.scheduler.schedule.Conflict;
import com.example.scheduler.schedule.ScheduleContext;
import com.example.scheduler.schedule.ScheduleValidator;
import com.example.scheduler.section.Section;
import com.example.scheduler.section.SectionMapper;
import com.example.scheduler.section.SectionSlot;
import com.example.scheduler.section.SectionSlotMapper;
import com.example.scheduler.slot.Slot;
import com.example.scheduler.slot.SlotMapper;
import com.example.scheduler.teacher.Teacher;
import com.example.scheduler.teacher.TeacherMapper;
import com.example.scheduler.term.Term;
import com.example.scheduler.term.TermMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Day3 任务1：按学期批量读取排课数据，建立每个教学班的可用位置列表与被排除组合。
 *
 * <p>全部 SQL 都在本类的批量查询阶段完成（固定条数：学期 1、教学班 1、教师 0/1、行政班 0/1、
 * 候选 0/1、时段 1、教室 1，后续按主键/IN 批量加载）；生成位置时只调用第 2 天纯内存校验器
 * {@link ScheduleValidator#checkAdd} 做单条检查，不再访问数据库。
 */
@Component
public class SolveInputLoader {

    private static final Logger log = LoggerFactory.getLogger(SolveInputLoader.class);

    private final TermMapper termMapper;
    private final SectionMapper sectionMapper;
    private final SectionSlotMapper sectionSlotMapper;
    private final SlotMapper slotMapper;
    private final RoomMapper roomMapper;
    private final TeacherMapper teacherMapper;
    private final CohortMapper cohortMapper;

    public SolveInputLoader(TermMapper termMapper, SectionMapper sectionMapper,
                            SectionSlotMapper sectionSlotMapper, SlotMapper slotMapper,
                            RoomMapper roomMapper, TeacherMapper teacherMapper, CohortMapper cohortMapper) {
        this.termMapper = termMapper;
        this.sectionMapper = sectionMapper;
        this.sectionSlotMapper = sectionSlotMapper;
        this.slotMapper = slotMapper;
        this.roomMapper = roomMapper;
        this.teacherMapper = teacherMapper;
        this.cohortMapper = cohortMapper;
    }

    /**
     * 加载一个学期的求解输入。
     * 只有「PREPARING 且已冻结」的学期才允许求解：未冻结 409 TERM_NOT_FROZEN，非准备期 409 TERM_NOT_EDITABLE。
     */
    @Transactional(readOnly = true)
    public SolveInput load(String termCode) {
        // 1. 学期校验：必须存在、处于 PREPARING 且已冻结
        Term term = termMapper.selectOne(new LambdaQueryWrapper<Term>().eq(Term::getTermCode, termCode));
        if (term == null) {
            throw new ApiException(HttpStatus.NOT_FOUND, ErrorCodes.TERM_NOT_FOUND, "学期不存在：" + termCode);
        }
        if (!"PREPARING".equals(term.getPhase())) {
            throw new ApiException(HttpStatus.CONFLICT, ErrorCodes.TERM_NOT_EDITABLE,
                    "学期 " + termCode + " 不处于 PREPARING 阶段，不能加载求解输入");
        }
        if (!Integer.valueOf(1).equals(term.getFrozen())) {
            throw new ApiException(HttpStatus.CONFLICT, ErrorCodes.TERM_NOT_FROZEN,
                    "学期 " + termCode + " 尚未冻结排课输入，不能加载求解输入");
        }

        // 2. 该学期全部教学班：一次查询，按编码升序（固定遍历顺序）
        List<Section> sections = sectionMapper.selectList(new LambdaQueryWrapper<Section>()
                .eq(Section::getTermId, term.getId())
                .orderByAsc(Section::getCode));

        // 3. 按主键批量加载教师与行政班（空集合不产生 SQL）
        Set<Long> teacherIds = new LinkedHashSet<>();
        Set<Long> cohortIds = new LinkedHashSet<>();
        for (Section section : sections) {
            if (section.getTeacherId() != null) {
                teacherIds.add(section.getTeacherId());
            }
            if (section.getCohortId() != null) {
                cohortIds.add(section.getCohortId());
            }
        }
        Map<Long, String> teacherNoById = new HashMap<>();
        if (!teacherIds.isEmpty()) {
            for (Teacher teacher : teacherMapper.selectBatchIds(teacherIds)) {
                teacherNoById.put(teacher.getId(), teacher.getTeacherNo());
            }
        }
        Map<Long, String> cohortCodeById = new HashMap<>();
        if (!cohortIds.isEmpty()) {
            for (Cohort cohort : cohortMapper.selectBatchIds(cohortIds)) {
                cohortCodeById.put(cohort.getId(), cohort.getCohortCode());
            }
        }

        // 4. 候选关系：按教学班主键一次 IN 批量查询
        List<SectionSlot> candidateRows = sections.isEmpty() ? List.of()
                : sectionSlotMapper.selectList(new LambdaQueryWrapper<SectionSlot>()
                .in(SectionSlot::getSectionId, sections.stream().map(Section::getId).toList()));

        // 5. 本学期全部周时段：一次查询
        List<Slot> slots = slotMapper.selectList(new LambdaQueryWrapper<Slot>()
                .eq(Slot::getTermId, term.getId()));
        Map<Long, Slot> slotById = new LinkedHashMap<>();
        for (Slot slot : slots) {
            slotById.put(slot.getId(), slot);
        }

        // 6. 全部教室：一次查询，按教室编码、主键排序
        List<Room> rooms = roomMapper.selectList(new LambdaQueryWrapper<Room>()
                .orderByAsc(Room::getRoomNo)
                .orderByAsc(Room::getId));

        // 7. 装配内存上下文（第 2 天校验器认得的 ScheduleContext）
        ScheduleContext.Builder contextBuilder = ScheduleContext.builder(termCode);
        for (Room room : rooms) {
            contextBuilder.room(room.getRoomNo(), room.getCampus(), room.getRoomType(), room.getCapacity());
        }
        for (Slot slot : slots) {
            contextBuilder.slot(slot.getSlotCode(), termCode, slot.getDayOfWeek(), slot.getPeriodCode(),
                    slot.getStartTime(), slot.getEndTime());
        }
        List<SolveInput.SectionInfo> sectionInfos = new ArrayList<>(sections.size());
        for (Section section : sections) {
            String teacherNo = section.getTeacherId() == null ? null : teacherNoById.get(section.getTeacherId());
            String cohortCode = section.getCohortId() == null ? null : cohortCodeById.get(section.getCohortId());
            int capacity = section.getCapacity() == null ? 0 : section.getCapacity();
            int taken = section.getTakenCount() == null ? 0 : section.getTakenCount();
            contextBuilder.section(new ScheduleContext.Section(section.getCode(), termCode, teacherNo, cohortCode,
                    section.getCategory(), capacity, taken, section.getRoomType()));
            sectionInfos.add(new SolveInput.SectionInfo(section.getId(), section.getCode(), teacherNo, cohortCode,
                    section.getCategory(), capacity, taken, section.getRoomType()));
        }

        // 8. 按教学班整理候选（每个候选保留罚分），同时写入上下文的候选关系
        Map<Long, List<Candidate>> candidatesBySection = new LinkedHashMap<>();
        Map<String, Integer> candidateCountBySection = new LinkedHashMap<>();
        int totalCandidates = 0;
        int validCandidateRows = 0;
        for (SectionSlot row : candidateRows) {
            Slot slot = slotById.get(row.getSlotId());
            Section section = sections.stream().filter(s -> s.getId().equals(row.getSectionId())).findFirst().orElse(null);
            if (slot == null || section == null) {
                continue;
            }
            contextBuilder.candidate(section.getCode(), slot.getSlotCode());
            candidatesBySection.computeIfAbsent(section.getId(), key -> new ArrayList<>())
                    .add(new Candidate(slot, row.getPenalty() == null ? 0 : row.getPenalty()));
            validCandidateRows++;
        }
        Map<Long, Integer> countsBySectionId = new HashMap<>();
        candidatesBySection.forEach((sectionId, list) -> countsBySectionId.put(sectionId, list.size()));

        // 所有候选关系写入后构建一次不可变上下文；后面每个组合的单项校验只读这个内存快照
        ScheduleContext context = contextBuilder.build();

        // 9. 配时段与教室：每个组合放进空课表调用单项校验器（纯内存，零 SQL）
        Map<String, List<Placement>> placementsBySection = new LinkedHashMap<>();
        Map<String, List<ExcludedPlacement>> excludedBySection = new LinkedHashMap<>();
        List<Room> sortedRooms = new ArrayList<>(rooms);
        sortedRooms.sort(Comparator.comparing(Room::getRoomNo).thenComparing(Room::getId));
        int totalPlacements = 0;
        int totalExcluded = 0;

        for (Section section : sections) {
            int capacity = section.getCapacity() == null ? 0 : section.getCapacity();
            int count = countsBySectionId.getOrDefault(section.getId(), 0);
            candidateCountBySection.put(section.getCode(), count);
            totalCandidates += count;

            List<Candidate> candidates = new ArrayList<>(candidatesBySection.getOrDefault(section.getId(), List.of()));
            candidates.sort(Comparator
                    .comparingInt(Candidate::penalty)
                    .thenComparingInt(c -> c.slot().getDayOfWeek())
                    .thenComparing(c -> c.slot().getStartTime())
                    .thenComparing(c -> c.slot().getSlotCode()));

            List<Placement> placements = new ArrayList<>();
            List<ExcludedPlacement> excluded = new ArrayList<>();
            for (Candidate candidate : candidates) {
                Slot slot = candidate.slot();
                for (Room room : sortedRooms) {
                    Placement placement = new Placement(
                            section.getId(), section.getCode(), teacherNoById.get(section.getTeacherId()),
                            section.getCohortId() == null ? null : cohortCodeById.get(section.getCohortId()),
                            slot.getId(), slot.getSlotCode(), slot.getDayOfWeek(), slot.getStartTime(), slot.getEndTime(),
                            room.getId(), room.getRoomNo(), room.getCampus(), candidate.penalty());
                    Assignment assignment = placement.assignment();
                    List<Conflict> conflicts = ScheduleValidator.checkAdd(context, List.of(), assignment);
                    if (conflicts.isEmpty()) {
                        placements.add(placement);
                    } else {
                        for (Conflict conflict : conflicts) {
                            excluded.add(toExcluded(section, slot, room, conflict));
                        }
                    }
                }
            }
            placements.sort(Placement.STABLE_ORDER);
            excluded.sort(Comparator
                    .comparing((ExcludedPlacement e) -> e.slotCode() == null ? "" : e.slotCode())
                    .thenComparing(e -> e.roomCode() == null ? "" : e.roomCode())
                    .thenComparing(e -> e.code() == null ? "" : e.code()));
            placementsBySection.put(section.getCode(), placements);
            excludedBySection.put(section.getCode(), excluded);
            totalPlacements += placements.size();
            totalExcluded += excluded.size();
        }

        log.info("solve input loaded term={} termId={} sections={} candidateRows={} validCandidates={} "
                        + "placements={} excluded={} slots={} rooms={} perSectionCandidates={} perSectionPlacements={}",
                termCode, term.getId(), sections.size(), candidateRows.size(), validCandidateRows,
                totalPlacements, totalExcluded, slots.size(), rooms.size(),
                candidateCountBySection,
                placementsBySection.entrySet().stream().collect(LinkedHashMap::new,
                        (m, e) -> m.put(e.getKey(), e.getValue().size()), Map::putAll));

        return new SolveInput(term.getId(), termCode, context, sectionInfos,
                placementsBySection, excludedBySection, candidateCountBySection);
    }

    private static ExcludedPlacement toExcluded(Section section, Slot slot, Room room, Conflict conflict) {
        String actual = null;
        String required = null;
        if (Conflict.ROOM_CAPACITY.equals(conflict.code())) {
            actual = String.valueOf(room.getCapacity());
            required = String.valueOf(section.getCapacity());
        } else if (Conflict.ROOM_TYPE.equals(conflict.code())) {
            actual = room.getRoomType();
            required = section.getRoomType();
        }
        return new ExcludedPlacement(section.getCode(), slot.getSlotCode(), room.getRoomNo(),
                conflict.code(), actual, required);
    }

    private record Candidate(Slot slot, int penalty) {
    }
}