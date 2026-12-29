package com.example.scheduler.section;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.example.scheduler.support.TestDataReset;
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
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 任务 3 集成测试：MyBatis-Plus 分页插件 + SectionMapper.xml 联表分页 + 当前页候选一次批量加载。
 * 覆盖 D2-05 全量三页、周二/周三筛选、组合筛选、空结果不查候选、SQL 对照、绑定参数与越权边界。
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class SectionPageTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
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

    private ListAppender<ILoggingEvent> sqlAppender;

    @BeforeEach
    void setUp() {
        testDataReset.resetToMainFixture();
        sqlAppender = new ListAppender<>();
        sqlAppender.start();
        ((Logger) LoggerFactory.getLogger("com.example.scheduler")).addAppender(sqlAppender);
    }

    @AfterEach
    void tearDown() {
        if (sqlAppender != null) {
            ((Logger) LoggerFactory.getLogger("com.example.scheduler")).detachAppender(sqlAppender);
        }
        testDataReset.resetToMainFixture();
    }

    @Test
    @DisplayName("D2-05 全量分页：pageSize=5 共12班，三页 5/5/2，合并后12个不同教学班，末页 M07、M08")
    void fullPaginationThreePagesNoDuplicates() throws Exception {
        List<String> allCodes = new ArrayList<>();
        Set<Long> allIds = new LinkedHashSet<>();
        int[] expectedSizes = {5, 5, 2};
        for (int page = 1; page <= 3; page++) {
            JsonNode body = getJson(adminUser, adminPassword, "/api/terms/T26F/sections", "page", String.valueOf(page),
                    "pageSize", "5");
            assertThat(body.get("page").asInt()).isEqualTo(page);
            assertThat(body.get("pageSize").asInt()).isEqualTo(5);
            assertThat(body.get("total").asLong()).isEqualTo(12L);
            assertThat(body.get("totalPages").asLong()).isEqualTo(3L);
            assertThat(body.get("items").size()).isEqualTo(expectedSizes[page - 1]);
            for (JsonNode item : body.get("items")) {
                allCodes.add(item.get("code").asText());
                allIds.add(item.get("id").asLong());
            }
            System.out.printf("[D2-05][all page=%d] total=%d totalPages=%d codes=%s%n",
                    page, body.get("total").asLong(), body.get("totalPages").asLong(),
                    codesOf(body.get("items")));
        }
        assertThat(allCodes).containsExactly("E01", "E02", "E03", "E04", "M01", "M02", "M03", "M04",
                "M05", "M06", "M07", "M08");
        assertThat(allIds).hasSize(12);
        assertThat(allCodes).doesNotHaveDuplicates();
        JsonNode page3 = getJson(adminUser, adminPassword, "/api/terms/T26F/sections", "page", "3", "pageSize", "5");
        assertThat(codesOf(page3.get("items"))).containsExactly("M07", "M08");

        // 个人边界：第 4 页超过总页数，总数仍为 12、当前页 0 条，不回到第 1 页
        MvcResult page4 = list(adminUser, adminPassword, "/api/terms/T26F/sections", "page", "4", "pageSize", "5")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(12))
                .andExpect(jsonPath("$.totalPages").value(3))
                .andExpect(jsonPath("$.items.length()").value(0))
                .andReturn();
        System.out.printf("[D2-05][all page=4-boundary] body=%s%n", page4.getResponse().getContentAsString());
    }

    @Test
    @DisplayName("D2-05 周二/周三筛选：周二共4班且 E01 仍带周二、周三两条候选；周三仅 E01，罚分依次 0、1")
    void weekdayFilterKeepsCompleteCandidates() throws Exception {
        JsonNode tuesday = getJson(adminUser, adminPassword, "/api/terms/T26F/sections",
                "weekday", "2", "page", "1", "pageSize", "5");
        assertThat(tuesday.get("total").asLong()).isEqualTo(4L);
        assertThat(tuesday.get("items").size()).isEqualTo(4);
        assertThat(codesOf(tuesday.get("items"))).containsExactly("E01", "E02", "E03", "E04");
        JsonNode e01 = tuesday.get("items").get(0);
        assertThat(e01.get("code").asText()).isEqualTo("E01");
        assertThat(e01.get("candidates").size()).isEqualTo(2);
        assertThat(e01.get("candidates").get(0).get("slotCode").asText()).isEqualTo("TUE-P2");
        assertThat(e01.get("candidates").get(0).get("dayOfWeek").asInt()).isEqualTo(2);
        assertThat(e01.get("candidates").get(0).get("penalty").asInt()).isZero();
        assertThat(e01.get("candidates").get(1).get("slotCode").asText()).isEqualTo("WED-P2");
        assertThat(e01.get("candidates").get(1).get("dayOfWeek").asInt()).isEqualTo(3);
        assertThat(e01.get("candidates").get(1).get("penalty").asInt()).isEqualTo(1);
        System.out.printf("[D2-05][weekday=2] total=%d codes=%s e01Candidates=%s%n",
                tuesday.get("total").asLong(), codesOf(tuesday.get("items")), e01.get("candidates"));

        JsonNode wednesday = getJson(adminUser, adminPassword, "/api/terms/T26F/sections",
                "weekday", "3", "page", "1", "pageSize", "5");
        assertThat(wednesday.get("total").asLong()).isEqualTo(1L);
        assertThat(codesOf(wednesday.get("items"))).containsExactly("E01");
        JsonNode wedCandidates = wednesday.get("items").get(0).get("candidates");
        assertThat(wedCandidates.size()).isEqualTo(2);
        assertThat(wedCandidates.get(0).get("penalty").asInt()).isZero();
        assertThat(wedCandidates.get(1).get("penalty").asInt()).isEqualTo(1);
        assertThat(wedCandidates.get(0).get("slotCode").asText()).isEqualTo("TUE-P2");
        assertThat(wedCandidates.get(1).get("slotCode").asText()).isEqualTo("WED-P2");
        System.out.printf("[D2-05][weekday=3] total=%d codes=%s candidates=%s%n",
                wednesday.get("total").asLong(), codesOf(wednesday.get("items")), wedCandidates);
    }

    @Test
    @DisplayName("单独与组合筛选：课程/教师/行政班分别生效，课程+教师=1，G01+周一=1，G01+周二=0")
    void singleAndCombinedFilters() throws Exception {
        JsonNode keyword = getJson(adminUser, adminPassword, "/api/terms/T26F/sections",
                "keyword", "数据库", "page", "1", "pageSize", "5");
        assertThat(keyword.get("total").asLong()).isEqualTo(2L);
        assertThat(codesOf(keyword.get("items"))).containsExactly("E01", "E02");

        JsonNode teacher = getJson(adminUser, adminPassword, "/api/terms/T26F/sections",
                "teacherId", "T09", "page", "1", "pageSize", "5");
        assertThat(teacher.get("total").asLong()).isEqualTo(1L);
        assertThat(codesOf(teacher.get("items"))).containsExactly("E01");

        JsonNode cohort = getJson(adminUser, adminPassword, "/api/terms/T26F/sections",
                "cohortId", "G01", "page", "1", "pageSize", "5");
        assertThat(cohort.get("total").asLong()).isEqualTo(1L);
        assertThat(codesOf(cohort.get("items"))).containsExactly("M01");

        JsonNode combo = getJson(adminUser, adminPassword, "/api/terms/T26F/sections",
                "keyword", "数据库", "teacherId", "T09", "page", "1", "pageSize", "5");
        assertThat(combo.get("total").asLong()).isEqualTo(1L);
        assertThat(codesOf(combo.get("items"))).containsExactly("E01");
        System.out.printf("[D2-05][keyword=数据库,teacherId=T09] total=%d codes=%s%n",
                combo.get("total").asLong(), codesOf(combo.get("items")));

        JsonNode cohortMonday = getJson(adminUser, adminPassword, "/api/terms/T26F/sections",
                "cohortId", "G01", "weekday", "1", "page", "1", "pageSize", "5");
        assertThat(cohortMonday.get("total").asLong()).isEqualTo(1L);
        assertThat(codesOf(cohortMonday.get("items"))).containsExactly("M01");
        System.out.printf("[D2-05][cohortId=G01,weekday=1] total=%d codes=%s%n",
                cohortMonday.get("total").asLong(), codesOf(cohortMonday.get("items")));

        // 空结果：G01+周二总数为 0，列表为空，且不执行候选查询（SQL 只有 count 与 page 两条）
        sqlAppender.list.clear();
        JsonNode empty = getJson(adminUser, adminPassword, "/api/terms/T26F/sections",
                "cohortId", "G01", "weekday", "2", "page", "1", "pageSize", "5");
        assertThat(empty.get("total").asLong()).isZero();
        assertThat(empty.get("items").size()).isZero();
        List<String> sqls = preparingSqls();
        System.out.printf("[D2-05][cohortId=G01,weekday=2] total=0 items=0 sqlCount=%d sqls=%s%n",
                sqls.size(), sqls);
        // term 查询 + 总数查询 = 2 条；总数为 0 时分页插件跳过本页数据查询，也不执行候选查询
        assertThat(sqls).hasSize(2);
        assertThat(sqls.get(1)).contains("COUNT(*)");
        assertThat(sqls).noneMatch(sql -> sql.contains("WHERE ss.section_id IN"));
    }

    @Test
    @DisplayName("SQL 复核：总数与分页同筛选条件、参数绑定、三类 SQL 归位、每页候选始终只查 1 次")
    void sqlReview_countPageCandidate_andParameterBinding() throws Exception {
        // 1) 全量第一页 pageSize=5：term 查询 + 总数查询 + 分页查询 + 候选批量查询 = 4 条 SQL
        sqlAppender.list.clear();
        getJson(adminUser, adminPassword, "/api/terms/T26F/sections", "page", "1", "pageSize", "5");
        List<String> fullSqls = preparingSqls();
        printSqlPhase("[D2-05][SQL full page1 size5]", fullSqls);
        assertThat(fullSqls).hasSize(4);
        assertThat(fullSqls.get(0)).contains("FROM term").contains("term_code = ?");
        assertThat(fullSqls.get(1)).contains("COUNT(*)").doesNotContain("LIMIT");
        assertThat(fullSqls.get(2)).doesNotContain("COUNT(*)").contains("ORDER BY s.code ASC, s.id ASC").contains("LIMIT ?");
        assertThat(fullSqls.get(3)).contains("FROM section_slot ss").contains("WHERE ss.section_id IN")
                .doesNotContain("day_of_week =");
        assertThat(fullSqls.get(2)).contains("s.term_id = ?");
        assertThat(fullSqls.get(1)).contains("s.term_id = ?");

        // 2) 周二筛选：count 与 page 都带同一个 EXISTS 星期条件；候选查询只按 4 个主键 IN，不带 weekday
        sqlAppender.list.clear();
        getJson(adminUser, adminPassword, "/api/terms/T26F/sections", "weekday", "2", "page", "1", "pageSize", "5");
        List<String> tuesdaySqls = preparingSqls();
        printSqlEvents("[D2-05][SQL weekday=2 page1 size5]");
        assertThat(tuesdaySqls).hasSize(4);
        assertThat(tuesdaySqls.get(1)).contains("COUNT(*)").contains("EXISTS").contains("sl.day_of_week = ?");
        assertThat(tuesdaySqls.get(2)).contains("EXISTS").contains("sl.day_of_week = ?").contains("LIMIT ?");
        assertThat(tuesdaySqls.get(3)).contains("FROM section_slot ss").contains("IN ( ? , ? , ? , ? )");
        assertThat(tuesdaySqls.get(3)).doesNotContain("EXISTS").doesNotContain("day_of_week =");

        // 3) 组合筛选（课程关键字 + 教师）：值通过 ? 参数绑定，不拼进 SQL 文本
        sqlAppender.list.clear();
        getJson(adminUser, adminPassword, "/api/terms/T26F/sections",
                "keyword", "数据库", "teacherId", "T09", "page", "1", "pageSize", "5");
        List<String> comboEvents = sqlEvents();
        printSqlEvents("[D2-05][SQL keyword=数据库 teacherId=T09 page1 size5]");
        List<String> comboSqls = preparingSqls();
        assertThat(comboSqls).hasSize(4);
        assertThat(comboSqls.get(1)).contains("c.name LIKE CONCAT('%', ?, '%')").contains("te.teacher_no = ?")
                .doesNotContain("数据库").doesNotContain("T09");
        assertThat(comboSqls.get(2)).contains("c.name LIKE CONCAT('%', ?, '%')").contains("te.teacher_no = ?")
                .doesNotContain("数据库").doesNotContain("T09");
        assertThat(comboSqls.get(3)).doesNotContain("数据库").doesNotContain("T09");
        assertThat(comboEvents.stream().anyMatch(e -> e.contains("Parameters:") && e.contains("数据库"))).isTrue();
        assertThat(comboEvents.stream().anyMatch(e -> e.contains("Parameters:") && e.contains("T09"))).isTrue();

        // 4) 每页数量 1 与 5：候选查询都只执行 1 次，不随班数增加
        sqlAppender.list.clear();
        getJson(adminUser, adminPassword, "/api/terms/T26F/sections", "page", "1", "pageSize", "1");
        long candidateSize1 = countCandidateSql();
        printSqlPhase("[D2-05][SQL full page1 size1]", preparingSqls());
        sqlAppender.list.clear();
        getJson(adminUser, adminPassword, "/api/terms/T26F/sections", "page", "1", "pageSize", "5");
        long candidateSize5 = countCandidateSql();
        printSqlPhase("[D2-05][SQL full page1 size5 again]", preparingSqls());
        assertThat(candidateSize1).isEqualTo(1L);
        assertThat(candidateSize5).isEqualTo(1L);
        System.out.printf("[D2-05][candidate-query-count] pageSize=1 -> %d, pageSize=5 -> %d (expected 1 / 1)%n",
                candidateSize1, candidateSize5);
    }

    @Test
    @DisplayName("个人边界：pageSize=1 翻完 12 页，每页 1 个班且主键不重复，E01 两条候选不被切开")
    void pageSizeOneAllPagesKeepCandidatesIntact() throws Exception {
        Set<Long> ids = new LinkedHashSet<>();
        List<String> codes = new ArrayList<>();
        int candidateSqlTotal = 0;
        for (int page = 1; page <= 12; page++) {
            sqlAppender.list.clear();
            JsonNode body = getJson(adminUser, adminPassword, "/api/terms/T26F/sections",
                    "page", String.valueOf(page), "pageSize", "1");
            candidateSqlTotal += countCandidateSql();
            assertThat(body.get("total").asLong()).isEqualTo(12L);
            assertThat(body.get("totalPages").asLong()).isEqualTo(12L);
            assertThat(body.get("items").size()).isEqualTo(1);
            JsonNode item = body.get("items").get(0);
            ids.add(item.get("id").asLong());
            codes.add(item.get("code").asText());
            if ("E01".equals(item.get("code").asText())) {
                assertThat(item.get("candidates").size()).isEqualTo(2);
            }
        }
        assertThat(ids).hasSize(12);
        assertThat(codes).containsExactly("E01", "E02", "E03", "E04", "M01", "M02", "M03", "M04",
                "M05", "M06", "M07", "M08");
        assertThat(candidateSqlTotal).isEqualTo(12);
        System.out.printf("[D2-05][pageSize=1] pages=12 distinctIds=%d candidateSqlTotal=%d codes=%s%n",
                ids.size(), candidateSqlTotal, codes);
    }

    @Test
    @DisplayName("查询参数校验：page=0、pageSize=0/101、weekday=0/6、page=abc 返回 400 INVALID_FIELD 并定位字段")
    void invalidQueryParamsReturn400() throws Exception {
        expectBadField("page", "0");
        expectBadField("pageSize", "0");
        expectBadField("pageSize", "101");
        expectBadField("weekday", "0");
        expectBadField("weekday", "6");
        expectBadField("page", "abc");

        MvcResult termMissing = mockMvc.perform(get("/api/terms/T99X/sections").param("page", "1").param("pageSize", "5")
                        .with(httpBasic(adminUser, adminPassword)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("TERM_NOT_FOUND"))
                .andReturn();
        System.out.printf("[D2-05][bad-term] status=%d body=%s%n",
                termMissing.getResponse().getStatus(), termMissing.getResponse().getContentAsString());
    }

    @Test
    @DisplayName("权限：教师与学生不能按条件查教学班（403），匿名 401，admin 200")
    void permissionsForSectionList() throws Exception {
        mockMvc.perform(get("/api/terms/T26F/sections").param("page", "1").param("pageSize", "5")
                        .with(httpBasic(teacherUser, teacherPassword)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        mockMvc.perform(get("/api/terms/T26F/sections").param("page", "1").param("pageSize", "5")
                        .with(httpBasic(studentUser, studentPassword)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        mockMvc.perform(get("/api/terms/T26F/sections").param("page", "1").param("pageSize", "5"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/terms/T26F/sections").param("page", "1").param("pageSize", "5")
                        .with(httpBasic(adminUser, adminPassword)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(12));
        System.out.println("[D2-05][permissions] teacher=403 student=403 anonymous=401 admin=200");
    }

    // ------------------------------------------------------------------
    // 辅助
    // ------------------------------------------------------------------

    private void expectBadField(String param, String value) throws Exception {
        MvcResult result = list(adminUser, adminPassword, "/api/terms/T26F/sections", param, value)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_FIELD"))
                .andExpect(jsonPath("$.field").value(param))
                .andReturn();
        System.out.printf("[D2-05][invalid %s=%s] status=%d body=%s%n",
                param, value, result.getResponse().getStatus(), result.getResponse().getContentAsString());
    }

    private ResultActions list(String user, String password, String url, String... kv) throws Exception {
        var request = get(url).with(httpBasic(user, password));
        for (int i = 0; i + 1 < kv.length; i += 2) {
            request = request.param(kv[i], kv[i + 1]);
        }
        return mockMvc.perform(request);
    }

    private JsonNode getJson(String user, String password, String url, String... kv) throws Exception {
        MvcResult result = list(user, password, url, kv).andExpect(status().isOk()).andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }

    private static List<String> codesOf(JsonNode items) {
        List<String> codes = new ArrayList<>();
        for (JsonNode item : items) {
            codes.add(item.get("code").asText());
        }
        return codes;
    }

    private List<String> preparingSqls() {
        return sqlAppender.list.stream()
                .map(ILoggingEvent::getFormattedMessage)
                .filter(message -> message.contains("==>  Preparing:"))
                .map(message -> message.substring(message.indexOf("Preparing:") + "Preparing:".length()).trim())
                .toList();
    }

    private List<String> sqlEvents() {
        return sqlAppender.list.stream()
                .map(ILoggingEvent::getFormattedMessage)
                .filter(message -> message.contains("Preparing:") || message.contains("Parameters:"))
                .toList();
    }

    private long countCandidateSql() {
        return sqlAppender.list.stream()
                .map(ILoggingEvent::getFormattedMessage)
                .filter(message -> message.contains("Preparing:")
                        && message.contains("FROM section_slot ss")
                        && message.contains("WHERE ss.section_id IN"))
                .count();
    }

    private void printSqlPhase(String title, List<String> sqls) {
        System.out.printf("%s count=%d%n", title, sqls.size());
        for (int i = 0; i < sqls.size(); i++) {
            System.out.printf("  [%d] %s%n", i + 1, sqls.get(i));
        }
    }

    private void printSqlEvents(String title) {
        System.out.printf("%s%n", title);
        for (String event : sqlEvents()) {
            System.out.printf("  %s%n", event);
        }
    }
}