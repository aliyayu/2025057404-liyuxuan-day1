package com.example.scheduler.student;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 学籍与成绩汇总查询 Mapper，供冻结时复核「学生必修学分 + 已获学分 <= 学籍上限」。
 */
@Mapper
public interface StudentMapper {

    /**
     * 已获学分：已发布且及格（>=60）的历史成绩对应课程学分之和。
     * 必修学分：本学期绑定到该生所在行政班的必修教学班对应课程学分之和。
     */
    @Select("""
            SELECT s.student_no AS studentCode,
                   st.credit_limit AS creditLimit,
                   COALESCE((SELECT SUM(c.credits)
                             FROM grade g
                                      JOIN course c ON c.id = g.course_id
                             WHERE g.student_id = st.student_id
                               AND g.published = 1
                               AND g.score >= 60), 0) AS earnedCredits,
                   COALESCE((SELECT SUM(c.credits)
                             FROM section sec
                                      JOIN course c ON c.id = sec.course_id
                             WHERE sec.term_id = st.term_id
                               AND sec.category = 'REQUIRED'
                               AND sec.cohort_id = s.cohort_id), 0) AS requiredCredits
            FROM student_term st
                     JOIN student s ON s.id = st.student_id
            WHERE st.term_id = #{termId}
            ORDER BY s.student_no
            """)
    List<StudentCreditRow> findCreditSummary(@Param("termId") Long termId);

    record StudentCreditRow(String studentCode, Integer creditLimit, Integer earnedCredits, Integer requiredCredits) {
    }
}