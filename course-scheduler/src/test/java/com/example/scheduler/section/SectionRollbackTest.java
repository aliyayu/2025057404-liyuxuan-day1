package com.example.scheduler.section;

import com.example.scheduler.support.TestDataReset;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.ibatis.executor.Executor;
import org.apache.ibatis.mapping.MappedStatement;
import org.apache.ibatis.plugin.Interceptor;
import org.apache.ibatis.plugin.Intercepts;
import org.apache.ibatis.plugin.Invocation;
import org.apache.ibatis.plugin.Signature;
import org.apache.ibatis.session.SqlSession;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * D1-03 故障回滚：
 * 通过测试专用的 MyBatis 拦截器监视 SectionSlotMapper.insert，在第二条候选写入时抛出异常。
 * 教学班主记录与第一条候选都不得留存（另开 JDBC 连接核对），关闭故障后原请求可重试成功。
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(SectionRollbackTest.FaultInjectionConfig.class)
class SectionRollbackTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private TestDataReset testDataReset;
    @Autowired
    private CandidateFaultInterceptor faultInterceptor;

    @Value("${app.security.admin-username}")
    private String adminUser;
    @Value("${app.security.admin-password}")
    private String adminPassword;

    @BeforeEach
    void setUp() {
        testDataReset.resetToMainFixture();
        faultInterceptor.arm();
    }

    @AfterEach
    void tearDown() {
        faultInterceptor.disarm();
        testDataReset.resetToMainFixture();
    }

    @Test
    @DisplayName("第二条候选写入抛异常：事务整体回滚；关闭故障后同一请求重试成功")
    void secondCandidateInsertFailsAndRollsBackWholeTransaction() throws Exception {
        MvcResult failed = mockMvc.perform(post("/api/terms/T26F/sections")
                        .with(httpBasic(adminUser, adminPassword)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(SectionCreateIntegrationTest.E05_BODY))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
                .andExpect(jsonPath("$.requestId").isNotEmpty())
                .andReturn();
        String failedRequestId = failed.getResponse().getHeader("X-Request-Id");
        String failedBody = failed.getResponse().getContentAsString();
        System.out.printf("[D1-03] 注入故障后请求 requestId=%s status=%d body=%s%n",
                failedRequestId, failed.getResponse().getStatus(), failedBody);
        System.out.printf("[D1-03] SectionSlotMapper.insert 调用次数（第 2 次抛出 INJECTED_FAULT）=%d%n",
                faultInterceptor.insertCalls());
        assertThat(faultInterceptor.insertCalls()).isEqualTo(2);
        assertThat(failedBody).contains("INJECTED_FAULT");

        // 另开一条独立 JDBC 连接核对：主表仍 12 行、候选仍 13 行，E05 不存在
        try (Connection connection = DriverManager.getConnection(
                System.getenv("TEST_DB_URL"), System.getenv("TEST_DB_USER"), System.getenv("TEST_DB_PASSWORD"))) {
            int sectionCount = queryInt(connection, "SELECT COUNT(*) FROM section");
            int slotCount = queryInt(connection, "SELECT COUNT(*) FROM section_slot");
            int e05Count = queryInt(connection,
                    "SELECT COUNT(*) FROM section s JOIN term t ON t.id = s.term_id "
                            + "WHERE t.term_code = 'T26F' AND s.code = 'E05'");
            System.out.printf("[D1-03] 独立连接核对 database=%s section=%d section_slot=%d e05=%d%n",
                    queryString(connection, "SELECT DATABASE()"), sectionCount, slotCount, e05Count);
            assertThat(sectionCount).isEqualTo(12);
            assertThat(slotCount).isEqualTo(13);
            assertThat(e05Count).isZero();
        }

        // 关闭故障：解除拦截器后使用原请求重试
        faultInterceptor.disarm();
        MvcResult retried = mockMvc.perform(post("/api/terms/T26F/sections")
                        .with(httpBasic(adminUser, adminPassword)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(SectionCreateIntegrationTest.E05_BODY))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value("E05"))
                .andExpect(jsonPath("$.candidates.length()").value(2))
                .andReturn();
        JsonNode created = objectMapper.readTree(retried.getResponse().getContentAsString());
        System.out.printf("[D1-03] 关闭故障后重试 requestId=%s status=%d sectionId=%d%n",
                retried.getResponse().getHeader("X-Request-Id"), retried.getResponse().getStatus(),
                created.get("id").asLong());

        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM section", Integer.class)).isEqualTo(13);
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM section_slot", Integer.class)).isEqualTo(15);
    }

    private int queryInt(Connection connection, String sql) throws Exception {
        try (PreparedStatement ps = connection.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
            rs.next();
            return rs.getInt(1);
        }
    }

    private String queryString(Connection connection, String sql) throws Exception {
        try (PreparedStatement ps = connection.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
            rs.next();
            return rs.getString(1);
        }
    }

    @TestConfiguration
    static class FaultInjectionConfig {
        @Bean
        CandidateFaultInterceptor candidateFaultInterceptor() {
            return new CandidateFaultInterceptor();
        }
    }

    /**
     * 测试专用 MyBatis 拦截器：仅拦截 SectionSlotMapper.insert（Executor.update），
     * armed 时第 2 次调用抛出异常，模拟「第二条候选写入数据库失败」。
     */
    @Intercepts(@Signature(type = Executor.class, method = "update",
            args = {MappedStatement.class, Object.class}))
    static class CandidateFaultInterceptor implements Interceptor {

        private final AtomicInteger insertCalls = new AtomicInteger();
        private volatile boolean armed = true;

        @Override
        public Object intercept(Invocation invocation) throws Throwable {
            MappedStatement ms = (MappedStatement) invocation.getArgs()[0];
            if (armed && ms.getId().endsWith("SectionSlotMapper.insert")) {
                int call = insertCalls.incrementAndGet();
                Object parameter = invocation.getArgs()[1];
                System.out.printf("[D1-03] 拦截 SectionSlotMapper.insert 第 %d 次调用 parameter=%s%n", call, parameter);
                if (call == 2) {
                    throw new IllegalStateException("INJECTED_FAULT: 第二条候选写入失败");
                }
            }
            return invocation.proceed();
        }

        void arm() {
            insertCalls.set(0);
            armed = true;
        }

        void disarm() {
            armed = false;
        }

        int insertCalls() {
            return insertCalls.get();
        }
    }
}