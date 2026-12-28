package com.example.scheduler.course;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 课程只读查询 Mapper。
 */
@Mapper
public interface CourseMapper {

    @Select("SELECT id, course_code AS courseCode, name, credits FROM course WHERE course_code = #{courseCode}")
    CourseRow findByCode(@Param("courseCode") String courseCode);

    @Select("SELECT id, course_code AS courseCode, name, credits FROM course WHERE id = #{id}")
    CourseRow findById(@Param("id") Long id);

    record CourseRow(Long id, String courseCode, String name, Integer credits) {
    }
}