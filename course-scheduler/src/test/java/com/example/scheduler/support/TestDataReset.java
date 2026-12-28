package com.example.scheduler.support;

import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.core.io.support.EncodedResource;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.sql.Statement;
import java.util.List;

/**
 * 测试数据复位工具：清空业务表并重新导入 01_master.sql + 02_main_t26f.sql，
 * 让每组独立测试都从「12 个教学班、13 条候选、未冻结」的同一份测试副本开始。
 */
@Component
public class TestDataReset {

    private static final List<String> TABLES = List.of(
            "section_slot", "section", "grade", "student_term", "student",
            "cohort", "slot", "room", "course_prerequisite", "course", "teacher", "term");

    private final JdbcTemplate jdbcTemplate;

    public TestDataReset(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public void resetToMainFixture() {
        jdbcTemplate.execute((ConnectionCallback<Void>) connection -> {
            try (Statement statement = connection.createStatement()) {
                statement.execute("SET FOREIGN_KEY_CHECKS = 0");
                for (String table : TABLES) {
                    statement.execute("TRUNCATE TABLE " + table);
                }
                statement.execute("SET FOREIGN_KEY_CHECKS = 1");
            }
            executeFixture(connection, "fixtures/01_master.sql");
            executeFixture(connection, "fixtures/02_main_t26f.sql");
            return null;
        });
    }

    private void executeFixture(java.sql.Connection connection, String classpathLocation) {
        EncodedResource resource = new EncodedResource(new ClassPathResource(classpathLocation), StandardCharsets.UTF_8);
        ScriptUtils.executeSqlScript(connection, resource);
    }
}