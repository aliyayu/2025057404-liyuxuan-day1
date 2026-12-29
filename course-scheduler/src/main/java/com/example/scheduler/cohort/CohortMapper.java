package com.example.scheduler.cohort;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 行政班只读查询 Mapper。
 */
@Mapper
public interface CohortMapper extends BaseMapper<Cohort> {

    @Select("SELECT id, term_id AS termId, cohort_code AS cohortCode, name FROM cohort "
            + "WHERE term_id = #{termId} AND cohort_code = #{cohortCode}")
    CohortRow findByTermAndCode(@Param("termId") Long termId, @Param("cohortCode") String cohortCode);

    @Select("SELECT id, term_id AS termId, cohort_code AS cohortCode, name FROM cohort WHERE id = #{id}")
    CohortRow findById(@Param("id") Long id);

    @Select("SELECT COUNT(*) FROM student WHERE cohort_id = #{cohortId}")
    int countStudents(@Param("cohortId") Long cohortId);

    record CohortRow(Long id, Long termId, String cohortCode, String name) {
    }
}