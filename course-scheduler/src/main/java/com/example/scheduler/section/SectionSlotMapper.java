package com.example.scheduler.section;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 教学班候选时段 Mapper。
 */
@Mapper
public interface SectionSlotMapper extends BaseMapper<SectionSlot> {

    /**
     * 按教学班加载候选时段，按星期、开始时间、时段编码稳定排序。
     */
    @Select("""
            SELECT ss.slot_id AS slotId,
                   sl.slot_code AS slotCode,
                   sl.day_of_week AS dayOfWeek,
                   sl.period_code AS periodCode,
                   DATE_FORMAT(sl.start_time, '%H:%i') AS startTime,
                   DATE_FORMAT(sl.end_time, '%H:%i') AS endTime,
                   ss.penalty AS penalty
            FROM section_slot ss
                     JOIN slot sl ON sl.id = ss.slot_id
            WHERE ss.section_id = #{sectionId}
            ORDER BY sl.day_of_week, sl.start_time, sl.slot_code
            """)
    List<SectionCandidateVO> findCandidatesBySectionId(@Param("sectionId") Long sectionId);
}