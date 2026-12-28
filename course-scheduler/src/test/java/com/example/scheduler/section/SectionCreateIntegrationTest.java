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

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 任务 3 步骤 1-3：事务保存教学班与候选、按学期回查详情、重复编码返回 409。
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class SectionCreateIntegrationTest {

    /** E05 示例请求（业务编码）：计算机网络，T11，选修，30 人，普通教室，周五 P1/P2 两个候选，罚分 0/2 */
    static final String E05_BODY = """
            {
              "code": "E05",
              "courseId": "C202",
              "teacherId": "T11",
              "category": "ELECTIVE",
              "cohortId": null,
              "capacity": 30,
              "roomType": "NORMAL",
              "candidates": [
                {"slotId": "FRI-P1", "penalty": 0},
                {"slotId": "FRI-P2", "penalty": 2}
              ]
            }
            """;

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
    @DisplayName("创建 E05：201 返回主键，库中 12→13 班、13→15 候选；按主键回查两条候选及罚分")
    void createE05ThenQueryDetail() throws Exception {
        MvcResult created = createSection(adminUser, adminPassword, E05_BODY)
                .andExpect(status().isCreated())
                .andExpect(header().exists("X-Request-Id"))
                .andExpect(header().string("Location", org.hamcrest.Matchers.containsString("/api/terms/T26F/sections/")))
                .andExpect(jsonPath("$.code").value("E05"))
                .andExpect(jsonPath("$.termCode").value("T26F"))
                .andExpect(jsonPath("$.category").value("ELECTIVE"))
                .andExpect(jsonPath("$.cohortCode").doesNotExist())
                .andExpect(jsonPath("$.takenCount").value(0))
                .andExpect(jsonPath("$.capacity").value(30))
                .andExpect(jsonPath("$.roomType").value("NORMAL"))
                .andExpect(jsonPath("$.candidates.length()").value(2))
                .andExpect(jsonPath("$.candidates[0].slotCode").value("FRI-P1"))
                .andExpect(jsonPath("$.candidates[0].penalty").value(0))
                .andExpect(jsonPath("$.candidates[1].slotCode").value("FRI-P2"))
                .andExpect(jsonPath("$.candidates[1].penalty").value(2))
                .andReturn();
        long sectionId = objectMapper.readTree(created.getResponse().getContentAsString()).get("id").asLong();
        System.out.printf("[T3][create] E05 created id=%d requestId=%s body=%s%n",
                sectionId, created.getResponse().getHeader("X-Request-Id"),
                created.getResponse().getContentAsString());

        assertThat(countRows("section")).isEqualTo(13);
        assertThat(countRows("section_slot")).isEqualTo(15);

        MvcResult detail = mockMvc.perform(get("/api/terms/T26F/sections/" + sectionId)
                        .with(httpBasic(adminUser, adminPassword)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(sectionId))
                .andExpect(jsonPath("$.code").value("E05"))
                .andExpect(jsonPath("$.courseCode").value("C202"))
                .andExpect(jsonPath("$.courseName").value("计算机网络"))
                .andExpect(jsonPath("$.teacherNo").value("T11"))
                .andExpect(jsonPath("$.candidates.length()").value(2))
                .andExpect(jsonPath("$.candidates[0].slotCode").value("FRI-P1"))
                .andExpect(jsonPath("$.candidates[0].dayOfWeek").value(5))
                .andExpect(jsonPath("$.candidates[0].periodCode").value("P1"))
                .andExpect(jsonPath("$.candidates[0].startTime").value("08:00"))
                .andExpect(jsonPath("$.candidates[0].endTime").value("09:40"))
                .andExpect(jsonPath("$.candidates[0].penalty").value(0))
                .andExpect(jsonPath("$.candidates[1].slotCode").value("FRI-P2"))
                .andExpect(jsonPath("$.candidates[1].penalty").value(2))
                .andReturn();
        System.out.printf("[T3][detail] GET T26F/sections/%d status=%d body=%s%n",
                sectionId, detail.getResponse().getStatus(), detail.getResponse().getContentAsString());

        // 保持主键不变，只把学期改成 T26S，读不到本学期的 E05
        MvcResult otherTerm = mockMvc.perform(get("/api/terms/T26S/sections/" + sectionId)
                        .with(httpBasic(adminUser, adminPassword)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("SECTION_NOT_FOUND"))
                .andReturn();
        System.out.printf("[T3][detail] GET T26S/sections/%d status=%d body=%s%n",
                sectionId, otherTerm.getResponse().getStatus(), otherTerm.getResponse().getContentAsString());
    }

    @Test
    @DisplayName("同一学期重复编码 E05 返回 409 DUPLICATE_SECTION_CODE，库中仍只有一份 E05")
    void duplicateCodeReturns409() throws Exception {
        createSection(adminUser, adminPassword, E05_BODY).andExpect(status().isCreated());

        MvcResult duplicate = createSection(adminUser, adminPassword, E05_BODY)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE_SECTION_CODE"))
                .andExpect(jsonPath("$.requestId").isNotEmpty())
                .andReturn();
        System.out.printf("[T3][duplicate] second E05 status=%d requestId=%s body=%s%n",
                duplicate.getResponse().getStatus(), duplicate.getResponse().getHeader("X-Request-Id"),
                duplicate.getResponse().getContentAsString());

        assertThat(countRows("section")).isEqualTo(13);
        assertThat(countRows("section_slot")).isEqualTo(15);
        assertThat(countSql("SELECT COUNT(*) FROM section s JOIN term t ON t.id = s.term_id "
                + "WHERE t.term_code = 'T26F' AND s.code = 'E05'")).isEqualTo(1);
    }

    @Test
    @DisplayName("基线副本 E01 详情：两条候选 周二P2(罚0)、周三P2(罚1)，与任务 2 预期一致")
    void baselineE01DetailMatchesSpec() throws Exception {
        Long e01Id = jdbcTemplate.queryForObject(
                "SELECT s.id FROM section s JOIN term t ON t.id = s.term_id "
                        + "WHERE t.term_code = 'T26F' AND s.code = 'E01'", Long.class);
        MvcResult detail = mockMvc.perform(get("/api/terms/T26F/sections/" + e01Id)
                        .with(httpBasic(adminUser, adminPassword)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("E01"))
                .andExpect(jsonPath("$.courseCode").value("C201"))
                .andExpect(jsonPath("$.teacherNo").value("T09"))
                .andExpect(jsonPath("$.cohortCode").doesNotExist())
                .andExpect(jsonPath("$.candidates.length()").value(2))
                .andExpect(jsonPath("$.candidates[0].slotCode").value("TUE-P2"))
                .andExpect(jsonPath("$.candidates[0].dayOfWeek").value(2))
                .andExpect(jsonPath("$.candidates[0].periodCode").value("P2"))
                .andExpect(jsonPath("$.candidates[0].penalty").value(0))
                .andExpect(jsonPath("$.candidates[1].slotCode").value("WED-P2"))
                .andExpect(jsonPath("$.candidates[1].dayOfWeek").value(3))
                .andExpect(jsonPath("$.candidates[1].periodCode").value("P2"))
                .andExpect(jsonPath("$.candidates[1].penalty").value(1))
                .andReturn();
        JsonNode body = objectMapper.readTree(detail.getResponse().getContentAsString());
        System.out.printf("[T2/T3][E01 detail] database=%s e01Id=%d body=%s%n",
                jdbcTemplate.queryForObject("SELECT DATABASE()", String.class), e01Id, body);
    }

    private org.springframework.test.web.servlet.ResultActions createSection(String user, String password, String body)
            throws Exception {
        return mockMvc.perform(post("/api/terms/T26F/sections")
                .with(httpBasic(user, password)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private int countRows(String table) {
        return countSql("SELECT COUNT(*) FROM " + table);
    }

    private int countSql(String sql) {
        Integer value = jdbcTemplate.queryForObject(sql, Integer.class);
        return value == null ? 0 : value;
    }
}