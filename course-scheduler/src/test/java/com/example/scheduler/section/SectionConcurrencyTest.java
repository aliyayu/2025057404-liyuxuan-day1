package com.example.scheduler.section;

import com.example.scheduler.support.TestDataReset;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * D1-02 并发创建：两个线程各自准备请求与事务，用 CyclicBarrier 同步屏障同时放行，
 * 向未冻结的 T26F 提交相同编码 E05。学期行锁把写操作串行化，唯一键 uk_section_term_code 兜底，
 * 预期仅一个 201、另一个 409，两表净增 1 个教学班 + 2 条候选。
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class SectionConcurrencyTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private TestDataReset testDataReset;

    @Value("${app.security.admin-username}")
    private String adminUser;
    @Value("${app.security.admin-password}")
    private String adminPassword;

    @BeforeEach
    void setUp() {
        testDataReset.resetToMainFixture();
    }

    @AfterEach
    void tearDown() {
        testDataReset.resetToMainFixture();
    }

    @Test
    @DisplayName("同步屏障并发创建 E05：一个 201、一个 409，净增 1 班 2 候选，两个请求编号不同")
    void concurrentCreateSameCodeOnlyOneSucceeds() throws Exception {
        int beforeSection = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM section", Integer.class);
        int beforeSlot = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM section_slot", Integer.class);
        assertThat(beforeSection).isEqualTo(12);
        assertThat(beforeSlot).isEqualTo(13);

        int threads = 2;
        CyclicBarrier barrier = new CyclicBarrier(threads);
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        List<Future<MvcResult>> futures = new ArrayList<>();
        Callable<MvcResult> task = () -> {
            barrier.await(10, TimeUnit.SECONDS);
            return mockMvc.perform(post("/api/terms/T26F/sections")
                            .with(httpBasic(adminUser, adminPassword)).with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(SectionCreateIntegrationTest.E05_BODY))
                    .andReturn();
        };
        for (int i = 0; i < threads; i++) {
            futures.add(pool.submit(task));
        }

        List<MvcResult> results = new ArrayList<>();
        for (Future<MvcResult> future : futures) {
            results.add(future.get(30, TimeUnit.SECONDS));
        }
        pool.shutdownNow();

        for (MvcResult result : results) {
            JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString());
            String headerRequestId = result.getResponse().getHeader("X-Request-Id");
            System.out.printf("[D1-02] concurrent response status=%d requestId(header)=%s requestId(body)=%s code=%s%n",
                    result.getResponse().getStatus(),
                    headerRequestId,
                    body.has("requestId") ? body.get("requestId").asText() : "(success body has no error requestId)",
                    body.has("requestId") ? body.get("code").asText() : "CREATED id=" + body.path("id").asText());
            assertThat(headerRequestId).isNotBlank();
            if (body.has("requestId")) {
                assertThat(body.get("requestId").asText()).isEqualTo(headerRequestId);
            }
        }

        List<Integer> statuses = results.stream().map(r -> r.getResponse().getStatus()).sorted().toList();
        assertThat(statuses).containsExactly(201, 409);

        String requestId1 = results.get(0).getResponse().getHeader("X-Request-Id");
        String requestId2 = results.get(1).getResponse().getHeader("X-Request-Id");
        assertThat(requestId1).isNotBlank().isNotEqualTo(requestId2);

        MvcResult conflict = results.stream().filter(r -> r.getResponse().getStatus() == 409).findFirst().orElseThrow();
        JsonNode conflictBody = objectMapper.readTree(conflict.getResponse().getContentAsString());
        assertThat(conflictBody.get("code").asText()).isEqualTo("DUPLICATE_SECTION_CODE");

        int afterSection = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM section", Integer.class);
        int afterSlot = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM section_slot", Integer.class);
        int e05Count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM section s JOIN term t ON t.id = s.term_id "
                        + "WHERE t.term_code = 'T26F' AND s.code = 'E05'", Integer.class);
        int e05CandidateCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM section_slot ss JOIN section s ON s.id = ss.section_id "
                        + "WHERE s.code = 'E05'", Integer.class);
        System.out.printf("[D1-02] net increase section=%d section_slot=%d e05Rows=%d e05Candidates=%d%n",
                afterSection - beforeSection, afterSlot - beforeSlot, e05Count, e05CandidateCount);

        assertThat(afterSection).isEqualTo(13);
        assertThat(afterSlot).isEqualTo(15);
        assertThat(e05Count).isEqualTo(1);
        assertThat(e05CandidateCount).isEqualTo(2);
    }
}