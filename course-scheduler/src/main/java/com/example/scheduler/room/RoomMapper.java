package com.example.scheduler.room;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;

/**
 * 教室 Mapper：试排按房号批量加载教室类型、容量与校区。
 */
@Mapper
public interface RoomMapper extends BaseMapper<Room> {
}