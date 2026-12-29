package com.example.scheduler.slot;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalTime;

/**
 * 周时段只读查询 Mapper（按学期限定）。
 */
@Mapper
public interface SlotMapper extends BaseMapper<Slot> {

    @Select("SELECT id, term_id AS termId, slot_code AS slotCode, day_of_week AS dayOfWeek, "
            + "period_code AS periodCode, start_time AS startTime, end_time AS endTime "
            + "FROM slot WHERE term_id = #{termId} AND slot_code = #{slotCode}")
    SlotRow findByTermAndCode(@Param("termId") Long termId, @Param("slotCode") String slotCode);

    record SlotRow(Long id, Long termId, String slotCode, Integer dayOfWeek, String periodCode,
                   LocalTime startTime, LocalTime endTime) {
    }
}