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
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * D1-05 冻结与复验：
 * 1) 预置 E01 缺少两条候选 -> 首次冻结 409 并给出缺失清单，冻结标志不变；
 * 2) 补齐后再次冻结成功，学期阶段仍为 PREPARING；
 * 3) 冻结后创建新编码 E06 -> 409 TERM_FROZEN（用新编码才能区分「已冻结」与「编码重复」）；
 * 4) 冻结同时复核学生必修学分与学籍上限。
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class SectionFreezeTest {

    private static final String E06_BODY = """
            {
              "code": "E06",
              "courseId": "C202",
              "teacherId": "T11",
              "category": "ELECTIVE",
              "cohortId": null,
              "capacity": 30,
              "roomType": "NORMAL",
              "candidates": [
                {"slotId": "FRI-P3", "penalty": 0},
                {"slotId": "FRI-P4", "penalty": 1}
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
    @DisplayName("E01 缺候选时冻结失败并给出清单；补齐后冻结成功；冻结后新增 E06 被拒绝")
    void freezeFailsWhenE01MissingCandidatesThenSucceedsAfterRestoring() throws Exception {
        // 预置：删除 E01 的两条候选（独立副本中模拟缺失）
        int deleted = jdbcTemplate.update("""
                DELETE ss FROM section_slot ss
                JOIN section s ON s.id = ss.section_id
                JOIN term t ON t.id = s.term_id AND t.term_code = 'T26F'
                WHERE s.code = 'E01'
                """);
        System.out.printf("[D1-05] removed E01 candidates rows=%d%n", deleted);
        assertThat(deleted).isEqualTo(2);
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM section_slot", Integer.class)).isEqualTo(11);

        // 第一次冻结：应给出缺失清单，不改变冻结标志
        MvcResult first = freeze().andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("FREEZE_CHECK_FAILED"))
                .andExpect(jsonPath("$.issues.length()").value(1))
                .andExpect(jsonPath("$.issues[0].type").value("MISSING_CANDIDATE"))
                .andExpect(jsonPath("$.issues[0].target").value("E01"))
                .andReturn();
        System.out.printf("[D1-05] first freeze requestId=%s status=%d body=%s%n",
                first.getResponse().getHeader("X-Request-Id"), first.getResponse().getStatus(),
                first.getResponse().getContentAsString());
        assertThat(termFrozen()).isZero();
        assertThat(termPhase()).isEqualTo("PREPARING");

        // 补齐 E01 的两条候选（周二 P2 罚 0，周三 P2 罚 1）
        int restored = jdbcTemplate.update("""
                INSERT INTO section_slot (section_id, slot_id, penalty)
                SELECT s.id, sl.id, CASE sl.slot_code WHEN 'WED-P2' THEN 1 ELSE 0 END
                FROM term t
                JOIN section s ON s.term_id = t.id AND s.code = 'E01'
                JOIN slot sl ON sl.term_id = t.id AND sl.slot_code IN ('TUE-P2', 'WED-P2')
                WHERE t.term_code = 'T26F'
                """);
        assertThat(restored).isEqualTo(2);
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM section_slot", Integer.class)).isEqualTo(13);

        // 第二次冻结：成功，phase 仍为 PREPARING，frozen=1
        MvcResult second = freeze().andExpect(status().isOk())
                .andExpect(jsonPath("$.termCode").value("T26F"))
                .andExpect(jsonPath("$.phase").value("PREPARING"))
                .andExpect(jsonPath("$.frozen").value(true))
                .andExpect(jsonPath("$.sectionCount").value(12))
                .andExpect(jsonPath("$.studentCount").value(200))
                .andReturn();
        System.out.printf("[D1-05] second freeze requestId=%s status=%d body=%s%n",
                second.getResponse().getHeader("X-Request-Id"), second.getResponse().getStatus(),
                second.getResponse().getContentAsString());
        assertThat(termFrozen()).isEqualTo(1);
        assertThat(termPhase()).isEqualTo("PREPARING");

        // 冻结后用全新编码 E06 尝试创建：必须是 TERM_FROZEN 而不是编码重复
        MvcResult rejected = create(E06_BODY).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TERM_FROZEN"))
                .andReturn();
        System.out.printf("[D1-05] create E06 after freeze requestId=%s status=%d body=%s%n",
                rejected.getResponse().getHeader("X-Request-Id"), rejected.getResponse().getStatus(),
                rejected.getResponse().getContentAsString());
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM section WHERE code = 'E06'", Integer.class)).isZero();
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM section", Integer.class)).isEqualTo(12);
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM section_slot", Integer.class)).isEqualTo(13);

        // 冻结后已有教学班仍可查询
        Long e01Id = jdbcTemplate.queryForObject(
                "SELECT s.id FROM section s JOIN term t ON t.id = s.term_id "
                        + "WHERE t.term_code = 'T26F' AND s.code = 'E01'", Long.class);
        mockMvc.perform(get("/api/terms/T26F/sections/" + e01Id).with(httpBasic(adminUser, adminPassword)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("E01"))
                .andExpect(jsonPath("$.candidates.length()").value(2));

        // 重复冻结返回 409 TERM_FROZEN
        freeze().andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("TERM_FROZEN"));
    }

    @Test
    @DisplayName("E05 流程表：创建 E05 成功 -> 重复 E05 409 编码重复 -> 冻结 -> 新编码 E06 409 已冻结")
    void createE05DuplicateFreezeThenE06Rejected() throws Exception {
        MvcResult created = create(SectionCreateIntegrationTest.E05_BODY)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value("E05"))
                .andExpect(jsonPath("$.candidates.length()").value(2))
                .andReturn();
        long e05Id = objectMapper.readTree(created.getResponse().getContentAsString()).get("id").asLong();
        System.out.printf("[E05 flow] create E05 id=%d requestId=%s%n", e05Id,
                created.getResponse().getHeader("X-Request-Id"));
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM section", Integer.class)).isEqualTo(13);
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM section_slot", Integer.class)).isEqualTo(15);

        MvcResult duplicate = create(SectionCreateIntegrationTest.E05_BODY)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE_SECTION_CODE"))
                .andReturn();
        System.out.printf("[E05 flow] duplicate E05 requestId=%s status=%d body=%s%n",
                duplicate.getResponse().getHeader("X-Request-Id"), duplicate.getResponse().getStatus(),
                duplicate.getResponse().getContentAsString());
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM section WHERE code = 'E05'", Integer.class))
                .isEqualTo(1);

        MvcResult frozen = freeze().andExpect(status().isOk())
                .andExpect(jsonPath("$.frozen").value(true))
                .andExpect(jsonPath("$.phase").value("PREPARING"))
                .andReturn();
        System.out.printf("[E05 flow] freeze requestId=%s status=%d body=%s%n",
                frozen.getResponse().getHeader("X-Request-Id"), frozen.getResponse().getStatus(),
                frozen.getResponse().getContentAsString());
        assertThat(termFrozen()).isEqualTo(1);
        assertThat(termPhase()).isEqualTo("PREPARING");

        MvcResult rejectedE06 = create(E06_BODY)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TERM_FROZEN"))
                .andReturn();
        System.out.printf("[E05 flow] create E06 after freeze requestId=%s status=%d body=%s%n",
                rejectedE06.getResponse().getHeader("X-Request-Id"), rejectedE06.getResponse().getStatus(),
                rejectedE06.getResponse().getContentAsString());

        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM section WHERE code = 'E06'", Integer.class))
                .isZero();
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM section WHERE code = 'E05'", Integer.class))
                .isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM section", Integer.class)).isEqualTo(13);
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM section_slot", Integer.class)).isEqualTo(15);

        mockMvc.perform(get("/api/terms/T26F/sections/" + e05Id).with(httpBasic(adminUser, adminPassword)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("E05"))
                .andExpect(jsonPath("$.candidates.length()").value(2))
                .andExpect(jsonPath("$.candidates[0].slotCode").value("FRI-P1"))
                .andExpect(jsonPath("$.candidates[1].slotCode").value("FRI-P2"))
                .andExpect(jsonPath("$.candidates[1].penalty").value(2));
    }

    @Test
    @DisplayName("冻结校验：学生必修学分 + 已获学分超过学籍上限时给出 CREDIT_LIMIT_EXCEEDED")
    void freezeChecksStudentCreditLimit() throws Exception {
        int updated = jdbcTemplate.update("""
                UPDATE student_term st
                JOIN student s ON s.id = st.student_id
                JOIN term t ON t.id = st.term_id AND t.term_code = 'T26F'
                SET st.credit_limit = 2
                WHERE s.student_no = 'S001'
                """);
        assertThat(updated).isEqualTo(1);

        MvcResult result = freeze().andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("FREEZE_CHECK_FAILED"))
                .andReturn();
        JsonNode json = objectMapper.readTree(result.getResponse().getContentAsString());
        System.out.printf("[D1-05] credit limit freeze requestId=%s body=%s%n",
                result.getResponse().getHeader("X-Request-Id"), json);
        boolean found = false;
        for (JsonNode issue : json.get("issues")) {
            if ("CREDIT_LIMIT_EXCEEDED".equals(issue.get("type").asText())
                    && "S001".equals(issue.get("target").asText())) {
                found = true;
            }
        }
        assertThat(found).isTrue();
        assertThat(termFrozen()).isZero();
    }

    private org.springframework.test.web.servlet.ResultActions freeze() throws Exception {
        return mockMvc.perform(post("/api/terms/T26F/freeze")
                .with(httpBasic(adminUser, adminPassword)).with(csrf()));
    }

    private org.springframework.test.web.servlet.ResultActions create(String body) throws Exception {
        return mockMvc.perform(post("/api/terms/T26F/sections")
                .with(httpBasic(adminUser, adminPassword)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private int termFrozen() {
        Integer value = jdbcTemplate.queryForObject("SELECT frozen FROM term WHERE term_code = 'T26F'", Integer.class);
        return value == null ? 0 : value;
    }

    private String termPhase() {
        return jdbcTemplate.queryForObject("SELECT phase FROM term WHERE term_code = 'T26F'", String.class);
    }
}