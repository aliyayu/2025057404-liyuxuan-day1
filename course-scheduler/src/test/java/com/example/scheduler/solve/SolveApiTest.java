package com.example.scheduler.solve;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.example.scheduler.plan.DraftWriter;
import com.example.scheduler.plan.PlanItem;
import com.example.scheduler.plan.PlanItemMapper;
import com.example.scheduler.plan.PlanMapper;
import com.example.scheduler.support.TestDataReset;
import com.example.scheduler.term.TermMapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Day3 任务3：求解接口与草稿落库集成测试（真实 MySQL + MockMvc + 真实 Security/CSRF/事务）。
 *
 * <p>覆盖：D3-01 连续两次最优各自生成独立草稿与批量写入 SQL；D3-03 预算耗尽 200 不写库与边界
 * （找到完整解但未证明最优、恰好在最后必要节点用完预算仍返回 OPTIMAL）；D3-02 无解 422 证据；
 * 容量不足/跨区通勤/同校区边界变体；maxNodes 参数错误 400 且定位字段（先于任何 SQL）；
 * 角色权限 403/401 与请求体伪造 role 无效；D3-04 写明细中途异常、写入前学期状态变化两轮故障回滚。
 *
 * <p>故障注入只存在于本测试类：{@link FaultyDraftWriter} 覆写受保护扩展点 {@code writeItems}
 * 与 {@code writeDraft}，正式代码 {@link DraftWriter} 不提供任何故障开关。
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(SolveApiTest.FaultInjectionConfig.class)
class SolveApiTest {

    private static final String MODE_NONE = "NONE";
    private static final String MODE_PARTIAL_THEN_THROW = "PARTIAL_THEN_THROW";
    private static final String MODE_CHANGE_TERM_PHASE = "CHANGE_TERM_PHASE";
    private static final String MODE_UNFREEZE = "UNFREEZE";
    private static final AtomicReference<String> FAULT_MODE = new AtomicReference<>(MODE_NONE);

    private static final String SOLVE_URL = "/api/terms/T26F/solve";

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
    @Value("${app.security.teacher-username}")
    private String teacherUser;
    @Value("${app.security.teacher-password}")
    private String teacherPassword;
    @Value("${app.security.student-username}")
    private String studentUser;
    @Value("${app.security.student-password}")
    private String studentPassword;

    private ListAppender<ILoggingEvent> logAppender;
    private ListAppender<ILoggingEvent> txAppender;
    private Logger txLogger;
    private Level txPreviousLevel;

    @BeforeEach
    void setUp() {
        FAULT_MODE.set(MODE_NONE);
        testDataReset.reset("day03/01_four_sections.sql", "day03/02_freeze.sql");
        logAppender = new ListAppender<>();
        logAppender.start();
        ((Logger) LoggerFactory.getLogger("com.example.scheduler")).addAppender(logAppender);
        // 捕获 Spring 事务管理器日志（Creating new transaction / Committing / Rolling back）作为事务日志证据
        txLogger = (Logger) LoggerFactory.getLogger("org.springframework.jdbc.support.JdbcTransactionManager");
        txPreviousLevel = txLogger.getLevel();
        txLogger.setLevel(Level.DEBUG);
        txAppender = new ListAppender<>();
        txAppender.start();
        txLogger.addAppender(txAppender);
    }

    @AfterEach
    void tearDown() {
        FAULT_MODE.set(MODE_NONE);
        if (logAppender != null) {
            ((Logger) LoggerFactory.getLogger("com.example.scheduler")).detachAppender(logAppender);
        }
        if (txLogger != null && txAppender != null) {
            txLogger.detachAppender(txAppender);
            txLogger.setLevel(txPreviousLevel);
        }
        testDataReset.resetToMainFixture();
    }

    // ------------------------------------------------------------------
    // D3-01 最优：连续两次请求生成两份独立草稿
    // ------------------------------------------------------------------

    @Test
    @DisplayName("D3-01 连续两次 {}：均 201 OPTIMAL、totalPenalty=4、4 项明细；两个不同 planId，明细相同且各自独立")
    void optimalTwiceCreatesTwoIndependentDrafts() throws Exception {
        assertThat(planCount()).isZero();
        assertThat(planItemCount()).isZero();

        logAppender.list.clear();
        MvcResult firstResult = postSolve(adminUser, adminPassword, "{}")
                .andExpect(status().isCreated()).andReturn();
        JsonNode first = json(firstResult);
        List<String> firstLog = logMessages();

        assertThat(first.get("status").asText()).isEqualTo("OPTIMAL");
        assertThat(first.get("visitedNodes").asInt()).isEqualTo(7);
        assertThat(first.get("prunedNodes").asInt()).isEqualTo(1);
        assertThat(first.get("bestPenalty").asInt()).isEqualTo(4);
        assertThat(first.get("totalPenalty").asInt()).isEqualTo(4);
        assertThat(first.has("planId")).isTrue();
        assertThat(first.has("conflicts")).isFalse();
        assertThat(first.has("code")).isFalse();
        assertThat(scheduleOf(first)).containsExactly(
                "A=MON-P3/E101(4)", "B=MON-P1/E201(0)", "C=MON-P2/E201(0)", "D=MON-P2/E101(0)");
        long planId1 = first.get("planId").asLong();

        // SQL/日志顺序：7 条加载 SQL -> 搜索结束 -> 锁定学期 -> 插入 plan -> 批量插入 plan_item -> 提交后返回
        assertThat(countSql(firstLog)).isEqualTo(10);
        int idxLoaded = indexOf(firstLog, "solve input loaded");
        int idxFinished = indexOf(firstLog, "solve finished");
        int idxLock = indexOf(firstLog, "FOR UPDATE");
        int idxPlanInsert = indexOf(firstLog, "INSERT INTO plan (");
        int idxItemInsert = indexOf(firstLog, "INSERT INTO plan_item");
        int idxWritten = indexOf(firstLog, "draft plan written");
        assertThat(idxLoaded).isPositive();
        assertThat(idxFinished).isGreaterThan(idxLoaded);
        assertThat(idxLock).isGreaterThan(idxFinished);
        assertThat(idxPlanInsert).isGreaterThan(idxLock);
        assertThat(idxItemInsert).isGreaterThan(idxPlanInsert);
        assertThat(idxWritten).isGreaterThan(idxItemInsert);
        long sqlBetweenLoadedAndFinished = firstLog.subList(idxLoaded + 1, idxFinished).stream()
                .filter(m -> m.startsWith("==>  Preparing:")).count();
        assertThat(sqlBetweenLoadedAndFinished).isZero();

        assertThat(planCount()).isEqualTo(1);
        assertThat(planItemCount()).isEqualTo(4);
        Map<String, Object> plan1Row = jdbcTemplate.queryForMap(
                "SELECT id, term_id, status, total_penalty FROM plan WHERE id = ?", planId1);
        assertThat(plan1Row.get("status")).isEqualTo("DRAFT");
        assertThat(((Number) plan1Row.get("total_penalty")).intValue()).isEqualTo(4);
        assertThat(dbSchedule(planId1)).containsExactly(
                "A=MON-P3/E101(4)", "B=MON-P1/E201(0)", "C=MON-P2/E201(0)", "D=MON-P2/E101(0)");

        System.out.printf("[D3-01][optimal#1] planId=%d status=%s totalPenalty=%s visited=%d pruned=%d sql=%d items=%s%n",
                planId1, first.get("status").asText(), first.get("totalPenalty").asInt(),
                first.get("visitedNodes").asInt(), first.get("prunedNodes").asInt(), countSql(firstLog), scheduleOf(first));
        firstLog.stream().filter(m -> m.startsWith("==>  Preparing:") || m.contains("solve input loaded")
                        || m.contains("solve finished") || m.contains("draft plan written"))
                .forEach(m -> System.out.println("[D3-01][trace#1] " + m));

        // 第二次请求：同一四班库不改任何数据
        logAppender.list.clear();
        MvcResult secondResult = postSolve(adminUser, adminPassword, "{}")
                .andExpect(status().isCreated()).andReturn();
        JsonNode second = json(secondResult);
        List<String> secondLog = logMessages();
        long planId2 = second.get("planId").asLong();

        assertThat(second.get("status").asText()).isEqualTo("OPTIMAL");
        assertThat(second.get("totalPenalty").asInt()).isEqualTo(4);
        assertThat(second.get("visitedNodes").asInt()).isEqualTo(7);
        assertThat(second.get("prunedNodes").asInt()).isEqualTo(1);
        assertThat(planId2).isNotEqualTo(planId1);
        assertThat(scheduleOf(second)).isEqualTo(scheduleOf(first));
        assertThat(countSql(secondLog)).isEqualTo(10);

        assertThat(planCount()).isEqualTo(2);
        assertThat(planItemCount()).isEqualTo(8);
        assertThat(dbSchedule(planId2)).isEqualTo(dbSchedule(planId1));
        assertThat(jdbcTemplate.queryForMap("SELECT id, term_id, status, total_penalty FROM plan WHERE id = ?", planId1))
                .isEqualTo(plan1Row);
        assertThat(jdbcTemplate.queryForList("SELECT id FROM plan ORDER BY id", Long.class))
                .containsExactly(planId1, planId2);
        List<Map<String, Object>> itemsPlan1 = rawItems(planId1);
        List<Map<String, Object>> itemsPlan2 = rawItems(planId2);
        assertThat(itemsPlan1).hasSize(4);
        assertThat(itemsPlan2).hasSize(4);
        assertThat(itemsPlan1).noneMatch(itemsPlan2::contains);
        System.out.printf("[D3-01][optimal#2] planId=%d status=%s totalPenalty=%s visited=%d pruned=%d sql=%d items=%s "
                        + "plans=%d planItems=%d oldPlanUnchanged=true%n",
                planId2, second.get("status").asText(), second.get("totalPenalty").asInt(),
                second.get("visitedNodes").asInt(), second.get("prunedNodes").asInt(), countSql(secondLog),
                scheduleOf(second), planCount(), planItemCount());
        secondLog.stream().filter(m -> m.startsWith("==>  Preparing:") || m.contains("draft plan written"))
                .forEach(m -> System.out.println("[D3-01][trace#2] " + m));
    }

    // ------------------------------------------------------------------
    // D3-03 预算耗尽与自选边界
    // ------------------------------------------------------------------

    @Test
    @DisplayName("D3-03 maxNodes=1：HTTP 200 BUDGET_EXHAUSTED，visitedNodes=1，bestPenalty=null，无 planId，两表无新增")
    void maxNodesOneReturns200WithoutWriting() throws Exception {
        logAppender.list.clear();
        MvcResult result = postSolve(adminUser, adminPassword, "{\"maxNodes\":1}")
                .andExpect(status().isOk()).andReturn();
        JsonNode body = json(result);
        List<String> log = logMessages();

        assertThat(body.get("status").asText()).isEqualTo("BUDGET_EXHAUSTED");
        assertThat(body.get("visitedNodes").asInt()).isEqualTo(1);
        assertThat(body.get("prunedNodes").asInt()).isZero();
        assertThat(body.has("bestPenalty")).isTrue();
        assertThat(body.get("bestPenalty").isNull()).isTrue();
        assertThat(body.has("planId")).isFalse();
        assertThat(body.has("totalPenalty")).isFalse();
        assertThat(body.has("items")).isFalse();
        assertThat(body.has("conflicts")).isFalse();
        assertThat(countSql(log)).isEqualTo(7);
        assertThat(planCount()).isZero();
        assertThat(planItemCount()).isZero();
        System.out.println("[D3-03][maxNodes=1] http=200 body=" + body);

        // 恢复默认预算 {}
        logAppender.list.clear();
        MvcResult restored = postSolve(adminUser, adminPassword, "{}")
                .andExpect(status().isCreated()).andReturn();
        JsonNode restoredBody = json(restored);
        assertThat(restoredBody.get("status").asText()).isEqualTo("OPTIMAL");
        assertThat(restoredBody.get("bestPenalty").asInt()).isEqualTo(4);
        assertThat(restoredBody.get("totalPenalty").asInt()).isEqualTo(4);
        assertThat(planCount()).isEqualTo(1);
        assertThat(planItemCount()).isEqualTo(4);
        System.out.printf("[D3-03][restore-default] status=%s bestPenalty=%d totalPenalty=%d planId=%s plans=%d items=%d%n",
                restoredBody.get("status").asText(), restoredBody.get("bestPenalty").asInt(),
                restoredBody.get("totalPenalty").asInt(), restoredBody.get("planId").asText(),
                planCount(), planItemCount());
    }

    @Test
    @DisplayName("自选预算边界：maxNodes=6 已找到 4 分完整解但未证明最优（200，不写库）；maxNodes=7 恰好在最后必要节点用完仍 OPTIMAL(201)")
    void budgetBoundaryFoundButUnprovenThenExactOptimal() throws Exception {
        logAppender.list.clear();
        MvcResult unprovenResult = postSolve(adminUser, adminPassword, "{\"maxNodes\":6}")
                .andExpect(status().isOk()).andReturn();
        JsonNode unproven = json(unprovenResult);
        assertThat(unproven.get("status").asText()).isEqualTo("BUDGET_EXHAUSTED");
        assertThat(unproven.get("visitedNodes").asInt()).isEqualTo(6);
        assertThat(unproven.get("prunedNodes").asInt()).isZero();
        assertThat(unproven.get("bestPenalty").asInt()).isEqualTo(4);
        assertThat(unproven.has("planId")).isFalse();
        assertThat(unproven.has("items")).isFalse();
        assertThat(planCount()).isZero();
        assertThat(planItemCount()).isZero();
        System.out.println("[D3-03][budget-boundary-6] http=200 body=" + unproven);

        logAppender.list.clear();
        MvcResult exactResult = postSolve(adminUser, adminPassword, "{\"maxNodes\":7}")
                .andExpect(status().isCreated()).andReturn();
        JsonNode exact = json(exactResult);
        assertThat(exact.get("status").asText()).isEqualTo("OPTIMAL");
        assertThat(exact.get("visitedNodes").asInt()).isEqualTo(7);
        assertThat(exact.get("prunedNodes").asInt()).isEqualTo(1);
        assertThat(exact.get("bestPenalty").asInt()).isEqualTo(4);
        assertThat(exact.has("planId")).isTrue();
        assertThat(scheduleOf(exact)).containsExactly(
                "A=MON-P3/E101(4)", "B=MON-P1/E201(0)", "C=MON-P2/E201(0)", "D=MON-P2/E101(0)");
        assertThat(planCount()).isEqualTo(1);
        assertThat(planItemCount()).isEqualTo(4);
        System.out.printf("[D3-03][budget-boundary-7] http=201 status=%s visited=%d pruned=%d bestPenalty=%d planId=%s%n",
                exact.get("status").asText(), exact.get("visitedNodes").asInt(), exact.get("prunedNodes").asInt(),
                exact.get("bestPenalty").asInt(), exact.get("planId").asText());
    }

    // ------------------------------------------------------------------
    // D3-02 无解与 D3-04 容量 / 通勤变体
    // ------------------------------------------------------------------

    @Test
    @DisplayName("D3-02 无解快照：HTTP 422 INFEASIBLE，visitedNodes=4，conflicts 指出 A 的 P1/P2/P3 分别撞 B 教师、C 行政班、D 教室；无草稿")
    void infeasibleReturns422WithDiagnosisAndNoDraft() throws Exception {
        resetToVariant("day03/variants/02_infeasible_fixed_cd.sql");
        logAppender.list.clear();
        MvcResult result = postSolve(adminUser, adminPassword, "{}")
                .andExpect(status().isUnprocessableEntity()).andReturn();
        JsonNode body = json(result);
        List<String> log = logMessages();

        assertThat(body.get("status").asText()).isEqualTo("INFEASIBLE");
        assertThat(body.get("visitedNodes").asInt()).isEqualTo(4);
        assertThat(body.get("prunedNodes").asInt()).isZero();
        assertThat(body.has("bestPenalty")).isTrue();
        assertThat(body.get("bestPenalty").isNull()).isTrue();
        assertThat(body.get("code").asText()).isEqualTo("SOLVE_INFEASIBLE");
        assertThat(body.get("message").asText()).isNotBlank();
        assertThat(body.get("requestId").asText()).isNotBlank()
                .isEqualTo(result.getResponse().getHeader("X-Request-Id"));
        assertThat(body.has("planId")).isFalse();
        assertThat(body.has("items")).isFalse();
        assertThat(body.get("conflicts")).hasSize(3);

        JsonNode c0 = body.get("conflicts").get(0);
        assertThat(c0.get("sectionCode").asText()).isEqualTo("A");
        assertThat(c0.get("slotCode").asText()).isEqualTo("MON-P1");
        assertThat(c0.get("roomCode").asText()).isEqualTo("E101");
        assertThat(c0.get("code").asText()).isEqualTo("TEACHER_OVERLAP");
        assertThat(c0.get("otherSections").toString()).isEqualTo("[\"B\"]");
        assertThat(c0.get("resource").asText()).isEqualTo("T01");

        JsonNode c1 = body.get("conflicts").get(1);
        assertThat(c1.get("slotCode").asText()).isEqualTo("MON-P2");
        assertThat(c1.get("code").asText()).isEqualTo("COHORT_OVERLAP");
        assertThat(c1.get("otherSections").toString()).isEqualTo("[\"C\"]");
        assertThat(c1.get("resource").asText()).isEqualTo("G01");

        JsonNode c2 = body.get("conflicts").get(2);
        assertThat(c2.get("slotCode").asText()).isEqualTo("MON-P3");
        assertThat(c2.get("code").asText()).isEqualTo("ROOM_OVERLAP");
        assertThat(c2.get("otherSections").toString()).isEqualTo("[\"D\"]");
        assertThat(c2.get("resource").asText()).isEqualTo("E101");

        assertThat(countSql(log)).isEqualTo(7);
        assertThat(planCount()).isZero();
        assertThat(planItemCount()).isZero();
        System.out.printf("[D3-02][http-422] requestId=%s http=422 body=%s sql=%d plans=%d items=%d%n",
                body.get("requestId").asText(), body, countSql(log), planCount(), planItemCount());
    }

    @Test
    @DisplayName("D3-04 39 座机房：HTTP 422 INFEASIBLE，conflicts 含 B/C 的 ROOM_CAPACITY(39/40)，无草稿")
    void lab39CapacityVariantReturns422() throws Exception {
        resetToVariant("day03/variants/01_lab39.sql");
        MvcResult result = postSolve(adminUser, adminPassword, "{}")
                .andExpect(status().isUnprocessableEntity()).andReturn();
        JsonNode body = json(result);

        assertThat(body.get("status").asText()).isEqualTo("INFEASIBLE");
        assertThat(body.get("visitedNodes").asInt()).isEqualTo(1);
        assertThat(body.get("code").asText()).isEqualTo("SOLVE_INFEASIBLE");
        List<String> capacityLines = new ArrayList<>();
        for (JsonNode conflict : body.get("conflicts")) {
            if ("ROOM_CAPACITY".equals(conflict.get("code").asText())) {
                capacityLines.add(conflict.get("sectionCode").asText() + "/" + conflict.get("slotCode").asText()
                        + "/" + conflict.get("roomCode").asText() + "/" + conflict.get("actual").asText()
                        + "/" + conflict.get("required").asText());
            }
        }
        assertThat(capacityLines).containsExactly(
                "B/MON-P1/E201/39/40", "C/MON-P2/E201/39/40", "C/MON-P3/E201/39/40");
        assertThat(planCount()).isZero();
        assertThat(planItemCount()).isZero();
        System.out.printf("[D3-04][lab39-http] http=422 status=%s code=%s visited=%d capacityConflicts=%s plans=%d items=%d%n",
                body.get("status").asText(), body.get("code").asText(), body.get("visitedNodes").asInt(),
                capacityLines, planCount(), planItemCount());
    }

    @Test
    @DisplayName("D3-04 跨区 20 分钟：HTTP 422 INFEASIBLE，TRAVEL_GAP(20/30, T01, B vs A)；同校区边界变体恢复为 201 OPTIMAL 7 分")
    void travelVariantReturns422AndSameCampusBoundaryReturns201() throws Exception {
        resetToVariant("day03/variants/03_travel_campus.sql");
        MvcResult travelResult = postSolve(adminUser, adminPassword, "{}")
                .andExpect(status().isUnprocessableEntity()).andReturn();
        JsonNode travel = json(travelResult);
        assertThat(travel.get("status").asText()).isEqualTo("INFEASIBLE");
        assertThat(travel.get("visitedNodes").asInt()).isEqualTo(2);
        assertThat(travel.get("conflicts")).hasSize(1);
        JsonNode gap = travel.get("conflicts").get(0);
        assertThat(gap.get("code").asText()).isEqualTo("TRAVEL_GAP");
        assertThat(gap.get("sectionCode").asText()).isEqualTo("B");
        assertThat(gap.get("slotCode").asText()).isEqualTo("MON-P1");
        assertThat(gap.get("roomCode").asText()).isEqualTo("E201");
        assertThat(gap.get("otherSections").toString()).isEqualTo("[\"A\"]");
        assertThat(gap.get("resource").asText()).isEqualTo("T01");
        assertThat(gap.get("actual").asText()).isEqualTo("20");
        assertThat(gap.get("required").asText()).isEqualTo("30");
        assertThat(planCount()).isZero();
        assertThat(planItemCount()).isZero();
        System.out.printf("[D3-04][travel20-http] http=422 status=%s visited=%d conflict=%s%n",
                travel.get("status").asText(), travel.get("visitedNodes").asInt(), gap);

        // 自选边界（只把机房校区移回东区）：同校区 20 分钟不检查通勤，得到 OPTIMAL 7 分并落草稿
        resetToVariant("day03/variants/04_boundary_same_campus.sql");
        MvcResult boundaryResult = postSolve(adminUser, adminPassword, "{}")
                .andExpect(status().isCreated()).andReturn();
        JsonNode boundary = json(boundaryResult);
        assertThat(boundary.get("status").asText()).isEqualTo("OPTIMAL");
        assertThat(boundary.get("bestPenalty").asInt()).isEqualTo(7);
        assertThat(boundary.get("totalPenalty").asInt()).isEqualTo(7);
        assertThat(scheduleOf(boundary)).containsExactly(
                "A=MON-P2/E101(1)", "B=MON-P1/E201(0)", "C=MON-P3/E201(5)", "D=MON-P3/E101(1)");
        assertThat(planCount()).isEqualTo(1);
        assertThat(planItemCount()).isEqualTo(4);
        System.out.printf("[D3-04][boundary-http] http=201 status=%s bestPenalty=%d planId=%s items=%s plans=%d items=%d%n",
                boundary.get("status").asText(), boundary.get("bestPenalty").asInt(),
                boundary.get("planId").asText(), scheduleOf(boundary), planCount(), planItemCount());
    }

    // ------------------------------------------------------------------
    // 参数校验：maxNodes 非正整数 -> 400 INVALID_FIELD, field=maxNodes，先于数据库
    // ------------------------------------------------------------------

    @Test
    @DisplayName("maxNodes=0/-1/1.5/1.0/\"10\"/true/2147483648 -> 400 INVALID_FIELD field=maxNodes 且零 SQL；非法 JSON -> 400 INVALID_REQUEST")
    void invalidMaxNodesRejectedBeforeDatabase() throws Exception {
        List<String> invalidBodies = List.of(
                "{\"maxNodes\":0}",
                "{\"maxNodes\":-1}",
                "{\"maxNodes\":1.5}",
                "{\"maxNodes\":1.0}",
                "{\"maxNodes\":\"10\"}",
                "{\"maxNodes\":true}",
                "{\"maxNodes\":2147483648}");
        for (String requestBody : invalidBodies) {
            logAppender.list.clear();
            MvcResult result = postSolve(adminUser, adminPassword, requestBody)
                    .andExpect(status().isBadRequest()).andReturn();
            JsonNode body = json(result);
            assertThat(body.get("code").asText()).as(requestBody).isEqualTo("INVALID_FIELD");
            assertThat(body.get("field").asText()).as(requestBody).isEqualTo("maxNodes");
            assertThat(body.get("message").asText()).as(requestBody).isNotBlank();
            assertThat(body.get("requestId").asText()).as(requestBody).isNotBlank()
                    .isEqualTo(result.getResponse().getHeader("X-Request-Id"));
            assertThat(countSql(logMessages())).as(requestBody).isZero();
            System.out.printf("[D3-03][invalid-maxNodes] body=%s -> http=400 code=%s field=%s message=%s sql=0%n",
                    requestBody, body.get("code").asText(), body.get("field").asText(), body.get("message").asText());
        }
        // 非法 JSON：请求体不可读
        logAppender.list.clear();
        MvcResult malformed = postSolve(adminUser, adminPassword, "{\"maxNodes\":")
                .andExpect(status().isBadRequest()).andReturn();
        JsonNode malformedBody = json(malformed);
        assertThat(malformedBody.get("code").asText()).isEqualTo("INVALID_REQUEST");
        assertThat(malformedBody.get("requestId").asText()).isNotBlank();
        assertThat(countSql(logMessages())).isZero();
        assertThat(planCount()).isZero();
        assertThat(planItemCount()).isZero();
        System.out.printf("[D3-03][malformed-json] http=400 code=%s message=%s sql=0 plans=0 items=0%n",
                malformedBody.get("code").asText(), malformedBody.get("message").asText());
    }

    // ------------------------------------------------------------------
    // 权限自测：服务端身份为准，修改请求体 role 不能提权
    // ------------------------------------------------------------------

    @Test
    @DisplayName("权限：教师/学生 403、匿名 401、教务员缺 CSRF 403、伪造 role 无效；全部不产生草稿")
    void permissionsAndBodyRoleCannotEscalate() throws Exception {
        // 教师 + 合法 CSRF，请求体伪造 role=ADMIN
        logAppender.list.clear();
        MvcResult teacher = performSolve(teacherUser, teacherPassword, true, "{\"role\":\"ADMIN\"}")
                .andExpect(status().isForbidden()).andReturn();
        JsonNode teacherBody = json(teacher);
        assertThat(teacherBody.get("code").asText()).isEqualTo("FORBIDDEN");
        assertThat(teacherBody.get("requestId").asText()).isEqualTo(teacher.getResponse().getHeader("X-Request-Id"));
        assertThat(countSql(logMessages())).isZero();
        System.out.printf("[D3-perm][teacher] http=403 requestId=%s body=%s sql=0 plans=0 items=0%n",
                teacherBody.get("requestId").asText(), teacherBody);

        // 学生 + 合法 CSRF，请求体伪造 role=ADMIN
        logAppender.list.clear();
        MvcResult student = performSolve(studentUser, studentPassword, true, "{\"role\":\"ADMIN\",\"maxNodes\":1}")
                .andExpect(status().isForbidden()).andReturn();
        JsonNode studentBody = json(student);
        assertThat(studentBody.get("code").asText()).isEqualTo("FORBIDDEN");
        assertThat(countSql(logMessages())).isZero();
        System.out.printf("[D3-perm][student] http=403 requestId=%s body=%s sql=0 plans=0 items=0%n",
                studentBody.get("requestId").asText(), studentBody);

        // 匿名访问：没有认证上下文
        logAppender.list.clear();
        MvcResult anonymous = mockMvc.perform(post(SOLVE_URL).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized()).andReturn();
        JsonNode anonymousBody = json(anonymous);
        assertThat(anonymousBody.get("code").asText()).isEqualTo("UNAUTHORIZED");
        assertThat(countSql(logMessages())).isZero();
        System.out.printf("[D3-perm][anonymous] http=401 requestId=%s body=%s sql=0 plans=0 items=0%n",
                anonymousBody.get("requestId").asText(), anonymousBody);

        // 教务员但缺失 CSRF 令牌
        logAppender.list.clear();
        MvcResult noCsrf = performSolve(adminUser, adminPassword, false, "{}")
                .andExpect(status().isForbidden()).andReturn();
        JsonNode noCsrfBody = json(noCsrf);
        assertThat(noCsrfBody.get("code").asText()).isEqualTo("FORBIDDEN");
        assertThat(noCsrfBody.get("message").asText()).contains("CSRF");
        assertThat(countSql(logMessages())).isZero();
        System.out.printf("[D3-perm][admin-no-csrf] http=403 requestId=%s body=%s sql=0 plans=0 items=0%n",
                noCsrfBody.get("requestId").asText(), noCsrfBody);

        assertThat(planCount()).isZero();
        assertThat(planItemCount()).isZero();

        // 教务员会话伪造 role=STUDENT：服务端仍按 ADMIN 处理（角色字段被忽略），预算 1 时正常返回 200 预算耗尽
        MvcResult adminFakeRole = postSolve(adminUser, adminPassword, "{\"role\":\"STUDENT\",\"maxNodes\":1}")
                .andExpect(status().isOk()).andReturn();
        JsonNode fakeRoleBody = json(adminFakeRole);
        assertThat(fakeRoleBody.get("status").asText()).isEqualTo("BUDGET_EXHAUSTED");
        assertThat(fakeRoleBody.get("visitedNodes").asInt()).isEqualTo(1);
        System.out.printf("[D3-perm][admin-fake-role] body={\"role\":\"STUDENT\",\"maxNodes\":1} -> http=200 status=%s visited=%d%n",
                fakeRoleBody.get("status").asText(), fakeRoleBody.get("visitedNodes").asInt());
    }

    // ------------------------------------------------------------------
    // D3-04 两轮故障注入：明细写入中断 / 写入前学期状态变化
    // ------------------------------------------------------------------

    @Test
    @DisplayName("D3-04 第一轮：明细写入 2 条后抛运行时异常 -> 500，plan 与 plan_item 全部回滚，原方案与明细不变")
    void partialItemWriteFailureRollsBackWholeDraft() throws Exception {
        MvcResult seedResult = postSolve(adminUser, adminPassword, "{}")
                .andExpect(status().isCreated()).andReturn();
        long oldPlanId = json(seedResult).get("planId").asLong();
        Map<String, Object> oldPlanRow = jdbcTemplate.queryForMap(
                "SELECT id, term_id, status, total_penalty, created_at FROM plan WHERE id = ?", oldPlanId);
        List<Map<String, Object>> oldItems = rawItems(oldPlanId);
        List<String> oldSchedule = dbSchedule(oldPlanId);
        assertThat(planCount()).isEqualTo(1);
        assertThat(planItemCount()).isEqualTo(4);
        assertThat(oldItems).hasSize(4);

        try {
            FAULT_MODE.set(MODE_PARTIAL_THEN_THROW);
            logAppender.list.clear();
            MvcResult failed = postSolve(adminUser, adminPassword, "{}")
                    .andExpect(status().isInternalServerError()).andReturn();
            JsonNode failedBody = json(failed);
            List<String> log = logMessages();

            assertThat(failedBody.get("code").asText()).isEqualTo("INTERNAL_ERROR");
            assertThat(failedBody.get("message").asText()).contains("模拟明细写入中断");
            assertThat(failedBody.get("requestId").asText()).isEqualTo(failed.getResponse().getHeader("X-Request-Id"));
            // 故障前已执行：INSERT plan + 批量写入前 2 条明细的 INSERT plan_item
            assertThat(log).anyMatch(m -> m.startsWith("==>  Preparing:") && m.contains("INSERT INTO plan ("));
            assertThat(log).anyMatch(m -> m.startsWith("==>  Preparing:") && m.contains("INSERT INTO plan_item"));
            assertThat(log).noneMatch(m -> m.contains("draft plan written"));

            // 用独立连接（JdbcTemplate）复查：两表行数、旧方案、旧明细完全不变
            assertThat(planCount()).isEqualTo(1);
            assertThat(planItemCount()).isEqualTo(4);
            assertThat(jdbcTemplate.queryForList("SELECT id FROM plan ORDER BY id", Long.class))
                    .containsExactly(oldPlanId);
            assertThat(jdbcTemplate.queryForMap(
                    "SELECT id, term_id, status, total_penalty, created_at FROM plan WHERE id = ?", oldPlanId))
                    .isEqualTo(oldPlanRow);
            assertThat(rawItems(oldPlanId)).isEqualTo(oldItems);
            assertThat(dbSchedule(oldPlanId)).isEqualTo(oldSchedule);
            List<String> txLog = txMessages();
            assertThat(txLog).anyMatch(m -> m.contains("Creating new transaction with name [") && m.contains("FaultyDraftWriter.writeDraft]"));
            assertThat(txLog).anyMatch(m -> m.contains("Rolling back JDBC transaction"));
            log.stream().filter(m -> m.contains("fault injection")
                            || (m.startsWith("==>  Preparing:") && m.contains("INSERT INTO plan")))
                    .forEach(m -> System.out.println("[D3-04][fault-1-trace] " + m));
            txLog.stream().filter(m -> m.contains("Creating new transaction") || m.contains("Rolling back")
                            || m.contains("Committing JDBC transaction"))
                    .forEach(m -> System.out.println("[D3-04][fault-1-tx] " + m));
            System.out.printf("[D3-04][fault-1-partial-items] requestId=%s http=500 code=%s plans=%d planItems=%d "
                            + "oldPlan=%d unchanged=true insertedBeforeFailure=1plan+2items rolledBack=true%n",
                    failedBody.get("requestId").asText(), failedBody.get("code").asText(), planCount(), planItemCount(),
                    oldPlanId);
        } finally {
            FAULT_MODE.set(MODE_NONE);
        }

        // 故障解除后仍可正常生成新方案，旧方案不受影响
        MvcResult recoveredResult = postSolve(adminUser, adminPassword, "{}")
                .andExpect(status().isCreated()).andReturn();
        long newPlanId = json(recoveredResult).get("planId").asLong();
        assertThat(newPlanId).isNotEqualTo(oldPlanId);
        assertThat(planCount()).isEqualTo(2);
        assertThat(planItemCount()).isEqualTo(8);
        assertThat(rawItems(oldPlanId)).isEqualTo(oldItems);
        System.out.printf("[D3-04][fault-1-recovered] newPlanId=%d plans=%d planItems=%d oldPlanIntact=true%n",
                newPlanId, planCount(), planItemCount());
    }

    @Test
    @DisplayName("D3-04 第二轮：搜索结束、落库前在另一事务提交学期状态变化 -> 锁定读发现 CLOSED，409 TERM_NOT_EDITABLE，无新草稿")
    void termStateChangeBeforeDraftWriteRejectedWith409() throws Exception {
        MvcResult seedResult = postSolve(adminUser, adminPassword, "{}")
                .andExpect(status().isCreated()).andReturn();
        long oldPlanId = json(seedResult).get("planId").asLong();
        Map<String, Object> oldPlanRow = jdbcTemplate.queryForMap(
                "SELECT id, term_id, status, total_penalty, created_at FROM plan WHERE id = ?", oldPlanId);
        List<Map<String, Object>> oldItems = rawItems(oldPlanId);
        assertThat(planCount()).isEqualTo(1);
        assertThat(planItemCount()).isEqualTo(4);

        try {
            FAULT_MODE.set(MODE_CHANGE_TERM_PHASE);
            logAppender.list.clear();
            MvcResult rejected = postSolve(adminUser, adminPassword, "{}")
                    .andExpect(status().isConflict()).andReturn();
            JsonNode body = json(rejected);
            List<String> log = logMessages();

            assertThat(body.get("code").asText()).isEqualTo("TERM_NOT_EDITABLE");
            assertThat(body.get("message").asText()).contains("状态已变化").contains("CLOSED");
            assertThat(body.get("requestId").asText()).isEqualTo(rejected.getResponse().getHeader("X-Request-Id"));

            int idxFinished = indexOf(log, "solve finished");
            int idxCommittedChange = indexOf(log, "committed term phase=CLOSED in REQUIRES_NEW");
            int idxLock = indexOf(log, "FOR UPDATE");
            assertThat(idxFinished).isPositive();
            assertThat(idxCommittedChange).isGreaterThan(idxFinished);
            assertThat(idxLock).isGreaterThan(idxCommittedChange);
            assertThat(log).noneMatch(m -> m.startsWith("==>  Preparing:") && m.contains("INSERT INTO plan"));
            assertThat(log).noneMatch(m -> m.contains("draft plan written"));

            // 独立连接复查：新事务提交了 CLOSED；本次未新增任何 plan/plan_item，旧方案未被改动
            assertThat(jdbcTemplate.queryForObject("SELECT phase FROM term WHERE term_code = 'T26F'", String.class))
                    .isEqualTo("CLOSED");
            assertThat(planCount()).isEqualTo(1);
            assertThat(planItemCount()).isEqualTo(4);
            assertThat(jdbcTemplate.queryForList("SELECT id FROM plan ORDER BY id", Long.class))
                    .containsExactly(oldPlanId);
            assertThat(jdbcTemplate.queryForMap(
                    "SELECT id, term_id, status, total_penalty, created_at FROM plan WHERE id = ?", oldPlanId))
                    .isEqualTo(oldPlanRow);
            assertThat(rawItems(oldPlanId)).isEqualTo(oldItems);
            List<String> txLog = txMessages();
            assertThat(txLog).anyMatch(m -> m.contains("Creating new transaction with name [") && m.contains("FaultyDraftWriter.writeDraft]"));
            assertThat(txLog).anyMatch(m -> m.contains("Rolling back JDBC transaction"));
            txLog.stream().filter(m -> m.contains("Creating new transaction") || m.contains("Rolling back"))
                    .forEach(m -> System.out.println("[D3-04][fault-2-tx] " + m));
            System.out.printf("[D3-04][fault-2-term-closed] requestId=%s http=409 code=%s message=%s plans=%d "
                            + "planItems=%d oldPlan=%d unchanged=true insertPlanExecuted=false%n",
                    body.get("requestId").asText(), body.get("code").asText(), body.get("message").asText(),
                    planCount(), planItemCount(), oldPlanId);
            log.stream().filter(m -> m.contains("solve finished") || m.contains("REQUIRES_NEW")
                            || m.contains("FOR UPDATE") || m.contains("INSERT INTO plan") || m.contains("状态已变化"))
                    .forEach(m -> System.out.println("[D3-04][fault-2-trace] " + m));
        } finally {
            FAULT_MODE.set(MODE_NONE);
        }
    }

    @Test
    @DisplayName("D3-04 第二轮补充：落库前另一事务把 frozen 改为 0 -> 锁定读发现冻结标志变化，409 TERM_NOT_FROZEN，无新草稿")
    void unfreezeBeforeDraftWriteRejectedWith409() throws Exception {
        MvcResult seedResult = postSolve(adminUser, adminPassword, "{}")
                .andExpect(status().isCreated()).andReturn();
        long oldPlanId = json(seedResult).get("planId").asLong();
        List<Map<String, Object>> oldItems = rawItems(oldPlanId);
        try {
            FAULT_MODE.set(MODE_UNFREEZE);
            MvcResult rejected = postSolve(adminUser, adminPassword, "{}")
                    .andExpect(status().isConflict()).andReturn();
            JsonNode body = json(rejected);
            assertThat(body.get("code").asText()).isEqualTo("TERM_NOT_FROZEN");
            assertThat(body.get("message").asText()).contains("冻结状态已变化");
            assertThat(jdbcTemplate.queryForObject("SELECT frozen FROM term WHERE term_code = 'T26F'", Integer.class))
                    .isZero();
            assertThat(planCount()).isEqualTo(1);
            assertThat(planItemCount()).isEqualTo(4);
            assertThat(rawItems(oldPlanId)).isEqualTo(oldItems);
            System.out.printf("[D3-04][fault-2b-unfrozen] requestId=%s http=409 code=%s plans=%d items=%d unchanged=true%n",
                    body.get("requestId").asText(), body.get("code").asText(), planCount(), planItemCount());
        } finally {
            FAULT_MODE.set(MODE_NONE);
        }
    }

    // ------------------------------------------------------------------
    // 辅助
    // ------------------------------------------------------------------

    private void resetToVariant(String variantScript) {
        testDataReset.reset("day03/01_four_sections.sql", variantScript, "day03/02_freeze.sql");
    }

    private ResultActions postSolve(String user, String password, String body) throws Exception {
        return performSolve(user, password, true, body);
    }

    private ResultActions performSolve(String user, String password, boolean withCsrf, String body) throws Exception {
        var request = post(SOLVE_URL).with(httpBasic(user, password))
                .contentType(MediaType.APPLICATION_JSON).content(body);
        if (withCsrf) {
            request = request.with(csrf());
        }
        return mockMvc.perform(request);
    }

    private JsonNode json(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private List<String> logMessages() {
        List<String> messages = new ArrayList<>();
        for (ILoggingEvent event : logAppender.list) {
            messages.add(event.getFormattedMessage());
        }
        return messages;
    }

    private List<String> txMessages() {
        List<String> messages = new ArrayList<>();
        for (ILoggingEvent event : txAppender.list) {
            messages.add(event.getFormattedMessage());
        }
        return messages;
    }

    private static long countSql(List<String> messages) {
        return messages.stream().filter(m -> m.startsWith("==>  Preparing:")).count();
    }

    private static int indexOf(List<String> messages, String needle) {
        for (int i = 0; i < messages.size(); i++) {
            if (messages.get(i).contains(needle)) {
                return i;
            }
        }
        return -1;
    }

    private int planCount() {
        return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM plan", Integer.class);
    }

    private int planItemCount() {
        return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM plan_item", Integer.class);
    }

    private List<Map<String, Object>> rawItems(long planId) {
        return jdbcTemplate.queryForList(
                "SELECT id, plan_id, section_id, slot_id, room_id FROM plan_item WHERE plan_id = ? ORDER BY id", planId);
    }

    /** 忽略 plan_item 自增主键，按教学班编码排序比对各班时段、教室与罚分。 */
    private List<String> dbSchedule(long planId) {
        return jdbcTemplate.queryForList("""
                SELECT CONCAT(s.code, '=', sl.slot_code, '/', r.room_no, '(', ss.penalty, ')') AS line
                FROM plan_item pi
                         JOIN section s ON s.id = pi.section_id
                         JOIN slot sl ON sl.id = pi.slot_id
                         JOIN room r ON r.id = pi.room_id
                         JOIN section_slot ss ON ss.section_id = s.id AND ss.slot_id = pi.slot_id
                WHERE pi.plan_id = ?
                ORDER BY s.code
                """, String.class, planId);
    }

    private static List<String> scheduleOf(JsonNode body) {
        Map<String, String> bySection = new LinkedHashMap<>();
        for (JsonNode item : body.get("items")) {
            bySection.put(item.get("sectionCode").asText(),
                    item.get("sectionCode").asText() + "=" + item.get("slotCode").asText() + "/"
                            + item.get("roomCode").asText() + "(" + item.get("penalty").asInt() + ")");
        }
        List<String> lines = new ArrayList<>(bySection.values());
        lines.sort(String::compareTo);
        return lines;
    }

    // ------------------------------------------------------------------
    // 测试专用故障注入：仅在 SolveApiTest 的 Spring 上下文中覆盖 DraftWriter
    // ------------------------------------------------------------------

    @TestConfiguration
    static class FaultInjectionConfig {
        @Bean
        @Primary
        FaultyDraftWriter faultyDraftWriter(TermMapper termMapper, PlanMapper planMapper,
                                            PlanItemMapper planItemMapper, JdbcTemplate jdbcTemplate,
                                            PlatformTransactionManager transactionManager) {
            return new FaultyDraftWriter(termMapper, planMapper, planItemMapper, jdbcTemplate, transactionManager);
        }
    }

    /**
     * 故障注入草稿写入器：
     * - PARTIAL_THEN_THROW：writeItems 先批量写入一半明细，再抛运行时异常（异常传出 @Transactional 方法）；
     * - CHANGE_TERM_PHASE / UNFREEZE：writeDraft 入口先用 REQUIRES_NEW 独立事务提交 term 状态变化，再放行写入，
     *   随后的 SELECT ... FOR UPDATE 锁定读应发现状态已变并拒绝。
     */
    static class FaultyDraftWriter extends DraftWriter {

        private static final org.slf4j.Logger log =
                org.slf4j.LoggerFactory.getLogger(FaultyDraftWriter.class);

        private final PlanItemMapper itemMapper;
        private final JdbcTemplate jdbcTemplate;
        private final TransactionTemplate requiresNew;

        FaultyDraftWriter(TermMapper termMapper, PlanMapper planMapper, PlanItemMapper itemMapper,
                          JdbcTemplate jdbcTemplate, PlatformTransactionManager transactionManager) {
            super(termMapper, planMapper, itemMapper);
            this.itemMapper = itemMapper;
            this.jdbcTemplate = jdbcTemplate;
            this.requiresNew = new TransactionTemplate(transactionManager);
            this.requiresNew.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        }

        @Override
        @Transactional
        public Long writeDraft(SolveInput input, List<Placement> placements, int totalPenalty) {
            String mode = FAULT_MODE.get();
            if (MODE_CHANGE_TERM_PHASE.equals(mode)) {
                Integer updated = requiresNew.execute(status -> jdbcTemplate.update(
                        "UPDATE term SET phase = 'CLOSED' WHERE id = ?", input.termId()));
                if (updated == null || updated != 1) {
                    throw new IllegalStateException("测试准备失败：未能提交学期状态 CLOSED");
                }
                log.info("D3-04 fault injection: committed term phase=CLOSED in REQUIRES_NEW before write lock");
            } else if (MODE_UNFREEZE.equals(mode)) {
                Integer updated = requiresNew.execute(status -> jdbcTemplate.update(
                        "UPDATE term SET frozen = 0 WHERE id = ?", input.termId()));
                if (updated == null || updated != 1) {
                    throw new IllegalStateException("测试准备失败：未能提交学期 frozen=0");
                }
                log.info("D3-04 fault injection: committed term frozen=0 in REQUIRES_NEW before write lock");
            }
            return super.writeDraft(input, placements, totalPenalty);
        }

        @Override
        protected void writeItems(Long planId, List<PlanItem> items) {
            if (MODE_PARTIAL_THEN_THROW.equals(FAULT_MODE.get())) {
                int partial = Math.max(1, items.size() / 2);
                itemMapper.insertBatch(items.subList(0, partial));
                log.info("D3-04 fault injection: partial plan_item batch executed ({} of {} items), now throwing",
                        partial, items.size());
                throw new IllegalStateException("D3-04 模拟明细写入中断：已写入 " + partial + " 条明细后抛出异常");
            }
            super.writeItems(planId, items);
        }
    }
}