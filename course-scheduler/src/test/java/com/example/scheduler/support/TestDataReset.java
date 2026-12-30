package com.example.scheduler.support;

import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.EncodedResource;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.Statement;
import java.util.List;

/**
 * 测试数据复位工具：清空全部业务表（含 Day3 的 plan_item / plan）后按需导入类路径下的 SQL 脚本。
 * - resetToMainFixture()：Day1/Day2 主线夹具（12 个教学班、13 条候选、未冻结）；
 * - reset("day03/01_four_sections.sql", "day03/02_freeze.sql")：Day3 四班库冻结快照。
 */
@Component
public class TestDataReset {

    private static final List<String> TABLES = List.of(
            "plan_item", "plan",
            "section_slot", "section", "grade", "student_term", "student",
            "cohort", "slot", "room", "course_prerequisite", "course", "teacher", "term");

    private final JdbcTemplate jdbcTemplate;

    public TestDataReset(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public void resetToMainFixture() {
        reset("fixtures/01_master.sql", "fixtures/02_main_t26f.sql");
    }

    /** 清空全部业务表并按传入顺序执行类路径 SQL 脚本（同一连接内完成）。 */
    public void reset(String... classpathScripts) {
        jdbcTemplate.execute((ConnectionCallback<Void>) connection -> {
            try (Statement statement = connection.createStatement()) {
                statement.execute("SET FOREIGN_KEY_CHECKS = 0");
                for (String table : TABLES) {
                    statement.execute("TRUNCATE TABLE " + table);
                }
                statement.execute("SET FOREIGN_KEY_CHECKS = 1");
            }
            for (String script : classpathScripts) {
                executeFixture(connection, script);
            }
            return null;
        });
    }

    /** 在当前数据上追加执行一个或多个脚本（不清空），用于从冻结前副本派生变体。 */
    public void apply(String... classpathScripts) {
        jdbcTemplate.execute((ConnectionCallback<Void>) connection -> {
            for (String script : classpathScripts) {
                executeFixture(connection, script);
            }
            return null;
        });
    }

    private void executeFixture(Connection connection, String classpathLocation) {
        EncodedResource resource = new EncodedResource(new ClassPathResource(classpathLocation), StandardCharsets.UTF_8);
        ScriptUtils.executeSqlScript(connection, resource);
    }
}