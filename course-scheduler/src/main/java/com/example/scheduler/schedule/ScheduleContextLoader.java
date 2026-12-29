package com.example.scheduler.schedule;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.scheduler.cohort.Cohort;
import com.example.scheduler.cohort.CohortMapper;
import com.example.scheduler.common.ApiException;
import com.example.scheduler.common.ErrorCodes;
import com.example.scheduler.room.Room;
import com.example.scheduler.room.RoomMapper;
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

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 试排上下文加载器：按学期与请求中的去重编号，用 MyBatis-Plus 批量加载教学班、候选、时段、教室、
 * 教师和行政班，装配成内存 ScheduleContext，并记录加载阶段发现的问题（如查不到的编号或悬空引用）。
 * 本类之外不再访问数据库；参数是去重编号集合，原始 items 列表由 Service 保留，避免把教学班编号当唯一键丢条目。
 */
@Component
public class ScheduleContextLoader {

    private static final Logger log = LoggerFactory.getLogger(ScheduleContextLoader.class);

    private final TermMapper termMapper;
    private final SectionMapper sectionMapper;
    private final SectionSlotMapper sectionSlotMapper;
    private final SlotMapper slotMapper;
    private final RoomMapper roomMapper;
    private final TeacherMapper teacherMapper;
    private final CohortMapper cohortMapper;

    public ScheduleContextLoader(TermMapper termMapper, SectionMapper sectionMapper,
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
     * 批量加载结果：上下文、三组查不到的编号，以及加载阶段发现的其他完整性问题。
     */
    public record LoadResult(ScheduleContext context,
                             Set<String> missingSectionCodes,
                             Set<String> missingSlotCodes,
                             Set<String> missingRoomCodes,
                             List<Conflict> loadIssues,
                             int loadedSections,
                             int loadedCandidates,
                             int loadedSlots,
                             int loadedRooms) {
    }

    public LoadResult load(String termCode, Set<String> sectionCodes, Set<String> slotCodes, Set<String> roomCodes) {
        Term term = termMapper.selectOne(new LambdaQueryWrapper<Term>().eq(Term::getTermCode, termCode));
        if (term == null) {
            throw new ApiException(HttpStatus.NOT_FOUND, ErrorCodes.TERM_NOT_FOUND, "学期不存在：" + termCode);
        }

        // 1. 教学班：只加载路径学期内、请求出现的编号
        List<Section> sections = sectionCodes.isEmpty() ? List.of()
                : sectionMapper.selectList(new LambdaQueryWrapper<Section>()
                .eq(Section::getTermId, term.getId())
                .in(Section::getCode, sectionCodes));
        Map<String, Section> sectionByCode = new LinkedHashMap<>();
        Map<Long, Section> sectionById = new LinkedHashMap<>();
        for (Section section : sections) {
            sectionByCode.put(section.getCode(), section);
            sectionById.put(section.getId(), section);
        }
        Set<String> missingSectionCodes = new LinkedHashSet<>(sectionCodes);
        missingSectionCodes.removeAll(sectionByCode.keySet());

        // 2. 教师与行政班：按教学班里的主键去重后 selectBatchIds 批量加载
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
        Map<Long, String> teacherNoById = new LinkedHashMap<>();
        if (!teacherIds.isEmpty()) {
            for (Teacher teacher : teacherMapper.selectBatchIds(teacherIds)) {
                teacherNoById.put(teacher.getId(), teacher.getTeacherNo());
            }
        }
        Map<Long, String> cohortCodeById = new LinkedHashMap<>();
        if (!cohortIds.isEmpty()) {
            for (Cohort cohort : cohortMapper.selectBatchIds(cohortIds)) {
                cohortCodeById.put(cohort.getId(), cohort.getCohortCode());
            }
        }
        List<Conflict> loadIssues = new ArrayList<>();
        for (Section section : sections) {
            if (section.getTeacherId() != null && !teacherNoById.containsKey(section.getTeacherId())) {
                loadIssues.add(new Conflict(Conflict.INVALID_ASSIGNMENT, List.of(section.getCode()),
                        section.getCode(), null, null));
            }
            if (section.getCohortId() != null && !cohortCodeById.containsKey(section.getCohortId())) {
                loadIssues.add(new Conflict(Conflict.INVALID_ASSIGNMENT, List.of(section.getCode()),
                        section.getCode(), null, null));
            }
        }

        // 3. 候选关系：按本次加载到的教学班主键批量查询，包含每个班的全部候选
        List<SectionSlot> candidates = sectionById.isEmpty() ? List.of()
                : sectionSlotMapper.selectList(new LambdaQueryWrapper<SectionSlot>()
                .in(SectionSlot::getSectionId, sectionById.keySet()));

        // 4. 时段：当前学期的全部周时段一次加载，用于核对候选关系与取星期/起止时间
        List<Slot> slots = slotMapper.selectList(new LambdaQueryWrapper<Slot>().eq(Slot::getTermId, term.getId()));
        Map<String, Slot> slotByCode = new LinkedHashMap<>();
        Map<Long, Slot> slotById = new LinkedHashMap<>();
        for (Slot slot : slots) {
            slotByCode.put(slot.getSlotCode(), slot);
            slotById.put(slot.getId(), slot);
        }
        Set<String> missingSlotCodes = new LinkedHashSet<>(slotCodes);
        missingSlotCodes.removeAll(slotByCode.keySet());

        // 5. 教室：按房号批量查询类型、容量与校区（房号在不同校区允许重复，这里取首个匹配并保持稳定）
        List<Room> rooms = roomCodes.isEmpty() ? List.of()
                : roomMapper.selectList(new LambdaQueryWrapper<Room>().in(Room::getRoomNo, roomCodes));
        Map<String, Room> roomByCode = new LinkedHashMap<>();
        for (Room room : rooms) {
            roomByCode.putIfAbsent(room.getRoomNo(), room);
        }
        Set<String> missingRoomCodes = new LinkedHashSet<>(roomCodes);
        missingRoomCodes.removeAll(roomByCode.keySet());

        // 6. 装配内存上下文
        ScheduleContext.Builder builder = ScheduleContext.builder(termCode);
        for (Room room : roomByCode.values()) {
            builder.room(room.getRoomNo(), room.getCampus(), room.getRoomType(), room.getCapacity());
        }
        for (Slot slot : slots) {
            builder.slot(slot.getSlotCode(), termCode, slot.getDayOfWeek(), slot.getPeriodCode(),
                    slot.getStartTime(), slot.getEndTime());
        }
        for (Section section : sections) {
            String teacherNo = teacherNoById.get(section.getTeacherId());
            String cohortCode = section.getCohortId() == null ? null : cohortCodeById.get(section.getCohortId());
            builder.section(new ScheduleContext.Section(section.getCode(), termCode, teacherNo, cohortCode,
                    section.getCategory(), section.getCapacity(), section.getTakenCount(), section.getRoomType()));
        }
        int loadedCandidates = 0;
        for (SectionSlot candidate : candidates) {
            Section section = sectionById.get(candidate.getSectionId());
            Slot slot = slotById.get(candidate.getSlotId());
            if (section != null && slot != null) {
                builder.candidate(section.getCode(), slot.getSlotCode());
                loadedCandidates++;
            }
        }

        log.info("schedule context loaded term={} requestedSections={} loadedSections={} loadedCandidates={} "
                        + "loadedSlots={} requestedRooms={} loadedRooms={} missingSections={} missingSlots={} missingRooms={}",
                termCode, sectionCodes.size(), sections.size(), loadedCandidates, slots.size(), roomCodes.size(),
                roomByCode.size(), missingSectionCodes, missingSlotCodes, missingRoomCodes);

        return new LoadResult(builder.build(), missingSectionCodes, missingSlotCodes, missingRoomCodes,
                loadIssues, sections.size(), loadedCandidates, slots.size(), roomByCode.size());
    }
}