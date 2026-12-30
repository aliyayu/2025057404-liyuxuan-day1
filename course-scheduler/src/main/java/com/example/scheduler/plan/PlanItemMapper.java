package com.example.scheduler.plan;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 方案明细 Mapper：
 * - insertBatch：一条 INSERT ... VALUES (...),(...) 批量写入整张课表的明细；
 * - selectByPlanId：按方案编号查询全部明细（按教学班主键稳定排序）。
 */
@Mapper
public interface PlanItemMapper extends BaseMapper<PlanItem> {

    @Insert("""
            <script>
            INSERT INTO plan_item (plan_id, section_id, slot_id, room_id)
            VALUES
            <foreach collection="items" item="it" separator=",">
                (#{it.planId}, #{it.sectionId}, #{it.slotId}, #{it.roomId})
            </foreach>
            </script>
            """)
    int insertBatch(@Param("items") List<PlanItem> items);

    @Select("SELECT * FROM plan_item WHERE plan_id = #{planId} ORDER BY section_id, id")
    List<PlanItem> selectByPlanId(@Param("planId") Long planId);

    @Select("SELECT COUNT(*) FROM plan_item WHERE plan_id = #{planId}")
    int countByPlanId(@Param("planId") Long planId);
}