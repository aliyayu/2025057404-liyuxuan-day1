package com.example.scheduler;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

/**
 * 数据库探针：通过 MyBatis-Plus（BaseMapper 使用同一套 SqlSessionFactory）执行只读查询，
 * 返回 MySQL 实际库名与版本，用于核对应用连接到了指定数据库。
 */
@Mapper
public interface DatabaseProbeMapper {

    @Select("SELECT DATABASE() AS databaseName, VERSION() AS serverVersion")
    DatabaseInfo probe();

    record DatabaseInfo(String databaseName, String serverVersion) {
    }
}