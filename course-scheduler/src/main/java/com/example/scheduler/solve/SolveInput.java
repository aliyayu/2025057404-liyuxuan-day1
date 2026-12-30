package com.example.scheduler.solve;

import com.example.scheduler.schedule.ScheduleContext;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 求解输入：一个已冻结学期全部教学班、其可用位置列表与被排除组合的内存快照。
 * 创建后只读；搜索器每次求解只读取本对象，不再访问数据库。
 */
public final class SolveInput {

    /**
     * 教学班摘要：主键、编码、教师、行政班（选修班为 null）、类别、人数上限、已选人数、要求教室类型。
     */
    public record SectionInfo(Long id, String code, String teacherNo, String cohortCode, String category,
                              int capacity, int takenCount, String roomType) {
    }

    private final Long termId;
    private final String termCode;
    private final ScheduleContext context;
    private final List<SectionInfo> sections;
    private final Map<String, List<Placement>> placementsBySection;
    private final Map<String, List<ExcludedPlacement>> excludedBySection;
    private final Map<String, Integer> candidateCountBySection;
    private final int candidateCount;

    public SolveInput(Long termId, String termCode, ScheduleContext context,
                      List<SectionInfo> sections,
                      Map<String, List<Placement>> placementsBySection,
                      Map<String, List<ExcludedPlacement>> excludedBySection,
                      Map<String, Integer> candidateCountBySection) {
        this.termId = termId;
        this.termCode = termCode;
        this.context = context;
        this.sections = List.copyOf(sections);
        Map<String, List<Placement>> copiedPlacements = new LinkedHashMap<>();
        Map<String, List<ExcludedPlacement>> copiedExcluded = new LinkedHashMap<>();
        int totalCandidates = 0;
        Map<String, Integer> copiedCandidateCounts = new LinkedHashMap<>();
        for (SectionInfo section : sections) {
            copiedPlacements.put(section.code(), List.copyOf(
                    placementsBySection.getOrDefault(section.code(), List.of())));
            copiedExcluded.put(section.code(), List.copyOf(
                    excludedBySection.getOrDefault(section.code(), List.of())));
            int count = candidateCountBySection == null ? 0 : candidateCountBySection.getOrDefault(section.code(), 0);
            copiedCandidateCounts.put(section.code(), count);
            totalCandidates += count;
        }
        this.placementsBySection = Collections.unmodifiableMap(copiedPlacements);
        this.excludedBySection = Collections.unmodifiableMap(copiedExcluded);
        this.candidateCountBySection = Collections.unmodifiableMap(copiedCandidateCounts);
        this.candidateCount = totalCandidates;
    }

    public Long termId() {
        return termId;
    }

    public String termCode() {
        return termCode;
    }

    public ScheduleContext context() {
        return context;
    }

    /** 教学班按固定遍历顺序（加载器按编码升序；测试可按需传入顺序）。 */
    public List<SectionInfo> sections() {
        return sections;
    }

    public List<String> sectionCodes() {
        return sections.stream().map(SectionInfo::code).toList();
    }

    public List<Placement> placementsOf(String sectionCode) {
        return placementsBySection.getOrDefault(sectionCode, List.of());
    }

    public Map<String, List<Placement>> placementsBySection() {
        return placementsBySection;
    }

    public List<ExcludedPlacement> excludedOf(String sectionCode) {
        return excludedBySection.getOrDefault(sectionCode, List.of());
    }

    public Map<String, List<ExcludedPlacement>> excludedBySection() {
        return excludedBySection;
    }

    public int candidateCountOf(String sectionCode) {
        return candidateCountBySection.getOrDefault(sectionCode, 0);
    }

    /** 从 section_slot 读出的候选关系总数（含被排除位置对应的候选）。 */
    public int candidateCount() {
        return candidateCount;
    }

    /** 全部可选位置数量（所有教学班的位置列表长度之和）。 */
    public int placementCount() {
        return placementsBySection.values().stream().mapToInt(List::size).sum();
    }

    /** 全部被排除的 教学班×时段×教室 组合数量（按错误码逐条计数）。 */
    public int excludedCount() {
        return excludedBySection.values().stream().mapToInt(List::size).sum();
    }

    /** 按三段主键定位加载器生成的位置，用于写库前复核与重算总罚分。 */
    public Optional<Placement> findPlacement(Long sectionId, Long slotId, Long roomId) {
        for (List<Placement> list : placementsBySection.values()) {
            for (Placement placement : list) {
                if (placement.sectionId().equals(sectionId)
                        && placement.slotId().equals(slotId)
                        && placement.roomId().equals(roomId)) {
                    return Optional.of(placement);
                }
            }
        }
        return Optional.empty();
    }

    /** 返回一个新输入，仅把每个教学班的位置列表按传入顺序反转（用于稳定性/预算边界测试）。 */
    public SolveInput withReversedPlacements() {
        Map<String, List<Placement>> reversed = new LinkedHashMap<>();
        placementsBySection.forEach((code, list) -> {
            List<Placement> copy = new ArrayList<>(list);
            Collections.reverse(copy);
            reversed.put(code, copy);
        });
        return new SolveInput(termId, termCode, context, sections, reversed, excludedBySection, candidateCountBySection);
    }
}