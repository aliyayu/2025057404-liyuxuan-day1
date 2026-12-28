package com.example.scheduler;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 测试环境数据库连接校验（D1-01）。
 * 断言实际库名等于环境变量 TEST_DB_NAME，版本号以 8. 开头。
 * 轮次 2（TEST_DB_URL 指向 A 库而 TEST_DB_NAME 填 B 库）应失败，用于模拟切库时漏改连接地址。
 */
@SpringBootTest
@ActiveProfiles("test")
class DatabaseConnectionTest {

    @Autowired
    private DatabaseProbeMapper databaseProbeMapper;

    @Test
    @DisplayName("test 环境连接到 TEST_DB_NAME 指定的 MySQL 8 测试库")
    void connectsToExpectedTestDatabase() {
        DatabaseProbeMapper.DatabaseInfo info = databaseProbeMapper.probe();
        String expected = System.getenv("TEST_DB_NAME");

        System.out.printf("[D1-01][DatabaseConnectionTest] expectedDb=%s actualDb=%s version=%s%n",
                expected, info.databaseName(), info.serverVersion());

        assertThat(expected).as("必须设置环境变量 TEST_DB_NAME 作为预期库名").isNotBlank();
        assertThat(info.databaseName())
                .as("实际连接的库名应与 TEST_DB_NAME 一致")
                .isEqualTo(expected);
        assertThat(info.serverVersion())
                .as("MySQL 版本号应以 8. 开头")
                .startsWith("8.");
    }
}