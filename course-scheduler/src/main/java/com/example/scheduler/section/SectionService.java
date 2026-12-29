package com.example.scheduler.section;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.example.scheduler.cohort.CohortMapper;
import com.example.scheduler.common.ApiException;
import com.example.scheduler.common.ErrorCodes;
import com.example.scheduler.course.CourseMapper;
import com.example.scheduler.slot.SlotMapper;
import com.example.scheduler.teacher.TeacherMapper;
import com.example.scheduler.term.Term;
import com.example.scheduler.term.TermMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 教学班服务：创建（单事务写主表 + 候选）、按学期与主键回查详情。
 */
@Service
public class SectionService {

    private static final Logger log = LoggerFactory.getLogger(SectionService.class);

    private final TermMapper termMapper;
    private final SectionMapper sectionMapper;
    private final SectionSlotMapper sectionSlotMapper;
    private final CourseMapper courseMapper;
    private final TeacherMapper teacherMapper;
    private final CohortMapper cohortMapper;
    private final SlotMapper slotMapper;

    public SectionService(TermMapper termMapper, SectionMapper sectionMapper, SectionSlotMapper sectionSlotMapper,
                          CourseMapper courseMapper, TeacherMapper teacherMapper, CohortMapper cohortMapper,
                          SlotMapper slotMapper) {
        this.termMapper = termMapper;
        this.sectionMapper = sectionMapper;
        this.sectionSlotMapper = sectionSlotMapper;
        this.courseMapper = courseMapper;
        this.teacherMapper = teacherMapper;
        this.cohortMapper = cohortMapper;
        this.slotMapper = slotMapper;
    }

    /**
     * 创建教学班：教学班主记录与全部候选时段在同一事务内保存，任一步失败全部回滚。
     * 先锁定学期行（SELECT ... FOR UPDATE），在锁内复核编码唯一、行政班规则、容量和候选时段，
     * 数据库唯一键 uk_section_term_code 作为并发场景的最后一道防线。
     */
    @Transactional
    public SectionDetailVO createSection(String termCode, CreateSectionRequest request) {
        // 1. 锁定学期行，确认处于 PREPARING 且未冻结（冻结后维护入口停止写入）
        Term term = termMapper.selectByCodeForUpdate(termCode);
        if (term == null) {
            throw new ApiException(HttpStatus.NOT_FOUND, ErrorCodes.TERM_NOT_FOUND, "学期不存在：" + termCode);
        }
        if (Integer.valueOf(1).equals(term.getFrozen())) {
            throw new ApiException(HttpStatus.CONFLICT, ErrorCodes.TERM_FROZEN,
                    "学期 " + termCode + " 已冻结，禁止新增教学班");
        }
        if (!"PREPARING".equals(term.getPhase())) {
            throw new ApiException(HttpStatus.CONFLICT, ErrorCodes.TERM_NOT_EDITABLE,
                    "学期 " + termCode + " 不处于 PREPARING 阶段，不能新增教学班");
        }

        // 2. 在锁内复核需要查库的规则
        String code = request.getCode().trim();
        String category = request.getCategory().trim().toUpperCase();
        if (!"REQUIRED".equals(category) && !"ELECTIVE".equals(category)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, ErrorCodes.INVALID_FIELD,
                    "教学班类别只能是 REQUIRED 或 ELECTIVE", "category");
        }
        String roomType = request.getRoomType().trim().toUpperCase();
        if (!"NORMAL".equals(roomType) && !"LAB".equals(roomType)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, ErrorCodes.INVALID_FIELD,
                    "教室类型只能是 NORMAL 或 LAB", "roomType");
        }
        CourseMapper.CourseRow course = courseMapper.findByCode(request.getCourseId().trim());
        if (course == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, ErrorCodes.INVALID_FIELD,
                    "课程不存在：" + request.getCourseId(), "courseId");
        }
        TeacherMapper.TeacherRow teacher = teacherMapper.findByNo(request.getTeacherId().trim());
        if (teacher == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, ErrorCodes.INVALID_FIELD,
                    "教师不存在：" + request.getTeacherId(), "teacherId");
        }

        Long existing = sectionMapper.selectCount(new LambdaQueryWrapper<Section>()
                .eq(Section::getTermId, term.getId())
                .eq(Section::getCode, code));
        if (existing != null && existing > 0) {
            throw new ApiException(HttpStatus.CONFLICT, ErrorCodes.DUPLICATE_SECTION_CODE,
                    "学期 " + termCode + " 已存在编码为 " + code + " 的教学班");
        }

        // 必修班必须绑定本学期存在的行政班，且容量不小于该班人数；选修班必须为空，已选人数由服务端置 0
        Long cohortId;
        if ("REQUIRED".equals(category)) {
            String cohortCode = trimToNull(request.getCohortId());
            if (cohortCode == null) {
                throw new ApiException(HttpStatus.BAD_REQUEST, ErrorCodes.REQUIRED_COHORT_MISSING,
                        "必修班必须绑定行政班", "cohortId");
            }
            CohortMapper.CohortRow cohort = cohortMapper.findByTermAndCode(term.getId(), cohortCode);
            if (cohort == null) {
                throw new ApiException(HttpStatus.BAD_REQUEST, ErrorCodes.COHORT_NOT_FOUND,
                        "行政班不存在或不属于当前学期：" + cohortCode, "cohortId");
            }
            int cohortSize = cohortMapper.countStudents(cohort.id());
            if (request.getCapacity() < cohortSize) {
                throw new ApiException(HttpStatus.BAD_REQUEST, ErrorCodes.CAPACITY_BELOW_COHORT_SIZE,
                        "必修班容量不能小于行政班人数（" + cohortSize + " 人）", "capacity");
            }
            cohortId = cohort.id();
        } else {
            if (trimToNull(request.getCohortId()) != null) {
                throw new ApiException(HttpStatus.BAD_REQUEST, ErrorCodes.ELECTIVE_COHORT_FORBIDDEN,
                        "选修班不能绑定行政班", "cohortId");
            }
            cohortId = null;
        }

        // 候选时段：非空（@NotEmpty）、不重复、属于当前学期、罚分非负（@Min）
        Set<String> seenSlotCodes = new HashSet<>();
        List<Long> slotIds = new ArrayList<>();
        List<Integer> penalties = new ArrayList<>();
        List<CandidateRequest> candidates = request.getCandidates();
        for (int i = 0; i < candidates.size(); i++) {
            CandidateRequest candidate = candidates.get(i);
            String slotCode = candidate.getSlotId().trim();
            if (!seenSlotCodes.add(slotCode)) {
                throw new ApiException(HttpStatus.BAD_REQUEST, ErrorCodes.DUPLICATE_CANDIDATE,
                        "候选时段不能重复：" + slotCode, "candidates[" + i + "].slotId");
            }
            SlotMapper.SlotRow slot = slotMapper.findByTermAndCode(term.getId(), slotCode);
            if (slot == null) {
                throw new ApiException(HttpStatus.BAD_REQUEST, ErrorCodes.INVALID_CANDIDATE_SLOT,
                        "候选时段不存在或不属于当前学期：" + slotCode, "candidates[" + i + "].slotId");
            }
            slotIds.add(slot.id());
            penalties.add(candidate.getPenalty());
        }

        // 3. 插入教学班主记录并取回自增主键
        Section section = new Section();
        section.setTermId(term.getId());
        section.setCode(code);
        section.setCourseId(course.id());
        section.setTeacherId(teacher.id());
        section.setCategory(category);
        section.setCohortId(cohortId);
        section.setCapacity(request.getCapacity());
        section.setTakenCount(0);
        section.setRoomType(roomType);
        try {
            sectionMapper.insert(section);
        } catch (DuplicateKeyException ex) {
            // 并发请求同时通过预检查时，由数据库唯一键 uk_section_term_code 拦截
            throw new ApiException(HttpStatus.CONFLICT, ErrorCodes.DUPLICATE_SECTION_CODE,
                    "学期 " + termCode + " 已存在编码为 " + code + " 的教学班", ex);
        }

        // 4. 用主记录主键逐条写入候选；第二条写入异常会触发整个事务回滚
        for (int i = 0; i < slotIds.size(); i++) {
            SectionSlot sectionSlot = new SectionSlot();
            sectionSlot.setSectionId(section.getId());
            sectionSlot.setSlotId(slotIds.get(i));
            sectionSlot.setPenalty(penalties.get(i));
            sectionSlotMapper.insert(sectionSlot);
        }

        log.info("section created term={} sectionId={} code={} candidates={}",
                termCode, section.getId(), code, slotIds.size());
        return getSectionDetail(term, section);
    }

    /**
     * 按学期编码 + 教学班主键回查详情：先用 BaseMapper + LambdaQueryWrapper 同时限定学期与教学班，
     * 再加载候选并按星期、开始时间稳定排序。
     */
    @Transactional(readOnly = true)
    public SectionDetailVO getSection(String termCode, Long sectionId) {
        Term term = termMapper.selectOne(new LambdaQueryWrapper<Term>().eq(Term::getTermCode, termCode));
        if (term == null) {
            throw new ApiException(HttpStatus.NOT_FOUND, ErrorCodes.TERM_NOT_FOUND, "学期不存在：" + termCode);
        }
        Section section = sectionMapper.selectOne(new LambdaQueryWrapper<Section>()
                .eq(Section::getTermId, term.getId())
                .eq(Section::getId, sectionId));
        if (section == null) {
            throw new ApiException(HttpStatus.NOT_FOUND, ErrorCodes.SECTION_NOT_FOUND,
                    "教学班不存在或不属于学期 " + termCode + "：id=" + sectionId);
        }
        return getSectionDetail(term, section);
    }

    /**
     * 教学班联表分页与筛选（任务 3）。
     * 1) 由分页插件执行「总数查询 + 当前页查询」两条 SQL，每个教学班只占一个分页位置；
     * 2) 页内没有教学班时直接返回空列表（保留总数），不再执行候选查询；
     * 3) 当前页非空时用一次 IN 批量查询取出这些班的全部候选（不带 weekday 条件），
     *    按教学班主键归组后按原有分页顺序组装 VO，因此按周二筛选仍能看到 E01 的周三候选。
     */
    @Transactional(readOnly = true)
    public SectionPageVO listSections(String termCode, SectionQuery query) {
        Term term = termMapper.selectOne(new LambdaQueryWrapper<Term>().eq(Term::getTermCode, termCode));
        if (term == null) {
            throw new ApiException(HttpStatus.NOT_FOUND, ErrorCodes.TERM_NOT_FOUND, "学期不存在：" + termCode);
        }
        SectionQuery filter = query == null ? new SectionQuery() : query;
        filter.setKeyword(trimToNull(filter.getKeyword()));
        filter.setTeacherId(trimToNull(filter.getTeacherId()));
        filter.setCohortId(trimToNull(filter.getCohortId()));
        int pageNo = filter.getPage() == null ? 1 : filter.getPage();
        int pageSize = filter.getPageSize() == null ? 10 : filter.getPageSize();

        Page<SectionPageRow> page = new Page<>(pageNo, pageSize);
        IPage<SectionPageRow> result = sectionMapper.selectSectionPage(page, term.getId(), filter);
        List<SectionPageRow> rows = result.getRecords() == null ? List.of() : result.getRecords();
        long total = result.getTotal();
        long totalPages = result.getPages();
        if (rows.isEmpty()) {
            log.info("section page term={} page={} pageSize={} total={} returned=0 candidateQuery=false",
                    termCode, pageNo, pageSize, total);
            return new SectionPageVO(pageNo, pageSize, total, totalPages, List.of());
        }

        List<Long> sectionIds = rows.stream().map(SectionPageRow::id).toList();
        List<SectionCandidateRow> candidateRows = sectionMapper.selectCandidatesBySectionIds(sectionIds);
        Map<Long, List<SectionCandidateVO>> candidatesBySection = new LinkedHashMap<>();
        for (Long id : sectionIds) {
            candidatesBySection.put(id, new ArrayList<>());
        }
        for (SectionCandidateRow row : candidateRows) {
            List<SectionCandidateVO> list = candidatesBySection.get(row.sectionId());
            if (list != null) {
                list.add(new SectionCandidateVO(row.slotId(), row.slotCode(), row.dayOfWeek(), row.periodCode(),
                        row.startTime(), row.endTime(), row.penalty()));
            }
        }

        List<SectionDetailVO> items = new ArrayList<>(rows.size());
        for (SectionPageRow row : rows) {
            items.add(toDetailVO(term.getTermCode(), row, candidatesBySection.getOrDefault(row.id(), List.of())));
        }
        log.info("section page term={} page={} pageSize={} total={} totalPages={} returned={} candidateQuery=true candidates={}",
                termCode, pageNo, pageSize, total, totalPages, items.size(), candidateRows.size());
        return new SectionPageVO(pageNo, pageSize, total, totalPages, items);
    }

    private static SectionDetailVO toDetailVO(String termCode, SectionPageRow row, List<SectionCandidateVO> candidates) {
        return new SectionDetailVO(
                row.id(),
                termCode,
                row.code(),
                row.courseCode(),
                row.courseName(),
                row.credits(),
                row.teacherNo(),
                row.teacherName(),
                row.category(),
                row.cohortCode(),
                row.capacity(),
                row.takenCount(),
                row.roomType(),
                candidates);
    }

    private SectionDetailVO getSectionDetail(Term term, Section section) {
        CourseMapper.CourseRow course = courseMapper.findById(section.getCourseId());
        TeacherMapper.TeacherRow teacher = teacherMapper.findById(section.getTeacherId());
        String cohortCode = null;
        if (section.getCohortId() != null) {
            CohortMapper.CohortRow cohort = cohortMapper.findById(section.getCohortId());
            cohortCode = cohort == null ? null : cohort.cohortCode();
        }
        List<SectionCandidateVO> candidates = sectionSlotMapper.findCandidatesBySectionId(section.getId());
        return new SectionDetailVO(
                section.getId(),
                term.getTermCode(),
                section.getCode(),
                course == null ? null : course.courseCode(),
                course == null ? null : course.name(),
                course == null ? null : course.credits(),
                teacher == null ? null : teacher.teacherNo(),
                teacher == null ? null : teacher.name(),
                section.getCategory(),
                cohortCode,
                section.getCapacity(),
                section.getTakenCount(),
                section.getRoomType(),
                candidates);
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}