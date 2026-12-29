package com.example.scheduler.section;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 教学班 Mapper。
 */
@Mapper
public interface SectionMapper extends BaseMapper<Section> {

    /**
     * 冻结前逐班检查：候选数量、候选时段是否属于当前学期、必修班行政班是否存在及人数、容量。
     * 使用左连接子查询而不是内连接，保证「缺少候选」的教学班也会被查出。
     */
    @Select("""
            SELECT sec.id AS sectionId,
                   sec.code AS code,
                   sec.category AS category,
                   sec.cohort_id AS cohortId,
                   sec.capacity AS capacity,
                   (SELECT COUNT(*) FROM section_slot ss WHERE ss.section_id = sec.id) AS candidateCount,
                   (SELECT COUNT(*)
                    FROM section_slot ss
                             JOIN slot sl ON sl.id = ss.slot_id
                    WHERE ss.section_id = sec.id
                      AND sl.term_id = sec.term_id) AS validCandidateCount,
                   (SELECT COUNT(*)
                    FROM cohort co
                    WHERE co.id = sec.cohort_id
                      AND co.term_id = sec.term_id) AS cohortExists,
                   (SELECT COUNT(*) FROM student s WHERE s.cohort_id = sec.cohort_id) AS cohortSize
            FROM section sec
            WHERE sec.term_id = #{termId}
            ORDER BY sec.code
            """)
    List<SectionCheckRow> findCheckRows(@Param("termId") Long termId);

    record SectionCheckRow(Long sectionId, String code, String category, Long cohortId, Integer capacity,
                           Integer candidateCount, Integer validCandidateCount, Integer cohortExists,
                           Integer cohortSize) {
    }

    /**
     * 教学班联表分页主查询（SQL 定义在 mapper/SectionMapper.xml）。
     * 主查询从 section 出发，一个教学班只占一行；星期筛选通过 EXISTS 判断，不连接 section_slot。
     * 分页插件自动生成同筛选条件的总数 SQL，并把本页查询改写为 LIMIT。
     */
    IPage<SectionPageRow> selectSectionPage(IPage<SectionPageRow> page,
                                           @Param("termId") Long termId,
                                           @Param("query") SectionQuery query);

    /**
     * 按当前页教学班主键一次性批量查出全部候选（不按 weekday 过滤），
     * 按教学班主键、星期、开始时间、时段编码排序，供 Service 归组后组装 VO。
     */
    List<SectionCandidateRow> selectCandidatesBySectionIds(@Param("sectionIds") List<Long> sectionIds);
}