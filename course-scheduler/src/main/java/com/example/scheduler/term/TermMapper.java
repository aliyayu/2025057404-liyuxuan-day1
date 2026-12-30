package com.example.scheduler.term;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/**
 * 学期 Mapper。创建教学班与冻结输入都先通过 selectByCodeForUpdate 锁定同一行学期记录，
 * 从而把同一学期的写操作串行化。
 */
@Mapper
public interface TermMapper extends BaseMapper<Term> {

    @Select("SELECT * FROM term WHERE term_code = #{termCode} FOR UPDATE")
    Term selectByCodeForUpdate(@Param("termCode") String termCode);

    /** Day3 草稿写入：按学期主键锁定读取，复核状态与冻结标志。 */
    @Select("SELECT * FROM term WHERE id = #{id} FOR UPDATE")
    Term selectByIdForUpdate(@Param("id") Long id);

    @Update("UPDATE term SET frozen = 1 WHERE id = #{id} AND frozen = 0")
    int markFrozen(@Param("id") Long id);
}