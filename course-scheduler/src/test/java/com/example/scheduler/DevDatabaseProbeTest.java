package com.example.scheduler;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 开发环境只读核对：使用 @ActiveProfiles("dev") 注入同一个探针 Mapper，
 * 记录开发库名与版本，不执行任何写操作。需单独运行：
 * mvn -Dtest=DevDatabaseProbeTest test
 */
@SpringBootTest
@ActiveProfiles("dev")
class DevDatabaseProbeTest {

    @Autowired
    private DatabaseProbeMapper databaseProbeMapper;

    @Test
    @DisplayName("dev 环境只读查询返回开发库名与 MySQL 8 版本")
    void devProfileConnectsToDevDatabase() {
        DatabaseProbeMapper.DatabaseInfo info = databaseProbeMapper.probe();
        String expected = System.getenv("DEV_DB_NAME");

        System.out.printf("[D1-01][DevDatabaseProbeTest] expectedDb=%s actualDb=%s version=%s%n",
                expected, info.databaseName(), info.serverVersion());

        assertThat(expected).as("必须设置环境变量 DEV_DB_NAME 作为预期开发库名").isNotBlank();
        assertThat(info.databaseName()).isEqualTo(expected);
        assertThat(info.serverVersion()).startsWith("8.");
    }
}