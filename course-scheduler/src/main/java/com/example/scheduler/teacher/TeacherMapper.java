package com.example.scheduler.teacher;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 教师只读查询 Mapper。
 */
@Mapper
public interface TeacherMapper extends BaseMapper<Teacher> {

    @Select("SELECT id, teacher_no AS teacherNo, name FROM teacher WHERE teacher_no = #{teacherNo}")
    TeacherRow findByNo(@Param("teacherNo") String teacherNo);

    @Select("SELECT id, teacher_no AS teacherNo, name FROM teacher WHERE id = #{id}")
    TeacherRow findById(@Param("id") Long id);

    record TeacherRow(Long id, String teacherNo, String name) {
    }
}