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
 * D1-04 权限与字段校验 + 个人边界用例。
 * 每轮只改一个条件，核对响应中的 code/field 以及数据库行数没有新增。
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class SectionValidationTest {

    private static final String CREATE_URL = "/api/terms/T26F/sections";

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

    @BeforeEach
    void setUp() {
        testDataReset.resetToMainFixture();
    }

    @AfterEach
    void tearDown() {
        testDataReset.resetToMainFixture();
    }

    @Test
    @DisplayName("admin 容量 -1：400 INVALID_FIELD，field=capacity，无新增")
    void negativeCapacityRejected() throws Exception {
        String body = body("E05", "C202", "T11", "ELECTIVE", "null", -1,
                "[{\"slotId\":\"FRI-P1\",\"penalty\":0}]");
        MvcResult result = perform(adminUser, adminPassword, CREATE_URL, body);
        System.out.printf("[D1-04] admin capacity=-1 status=%d requestId=%s body=%s%n",
                result.getResponse().getStatus(), result.getResponse().getHeader("X-Request-Id"),
                result.getResponse().getContentAsString());
        JsonNode json = json(result);
        assertThat(result.getResponse().getStatus()).isEqualTo(400);
        assertThat(json.get("code").asText()).isEqualTo("INVALID_FIELD");
        assertThat(json.get("field").asText()).isEqualTo("capacity");
        assertThat(json.get("message").asText()).isEqualTo("容量必须大于零");
        assertCounts(12, 13);
    }

    @Test
    @DisplayName("admin 必修班 cohortId=null：400 REQUIRED_COHORT_MISSING，field=cohortId，无新增")
    void requiredWithoutCohortRejected() throws Exception {
        String body = body("M09", "C101", "T01", "REQUIRED", "null", 30,
                "[{\"slotId\":\"FRI-P1\",\"penalty\":0}]");
        MvcResult result = perform(adminUser, adminPassword, CREATE_URL, body);
        System.out.printf("[D1-04] REQUIRED cohort=null status=%d requestId=%s body=%s%n",
                result.getResponse().getStatus(), result.getResponse().getHeader("X-Request-Id"),
                result.getResponse().getContentAsString());
        JsonNode json = json(result);
        assertThat(result.getResponse().getStatus()).isEqualTo(400);
        assertThat(json.get("code").asText()).isEqualTo("REQUIRED_COHORT_MISSING");
        assertThat(json.get("field").asText()).isEqualTo("cohortId");
        assertCounts(12, 13);
    }

    @Test
    @DisplayName("admin 选修班绑定 G01：400 ELECTIVE_COHORT_FORBIDDEN，field=cohortId，无新增")
    void electiveWithCohortRejected() throws Exception {
        String body = body("E05", "C202", "T11", "ELECTIVE", "\"G01\"", 30,
                "[{\"slotId\":\"FRI-P1\",\"penalty\":0}]");
        MvcResult result = perform(adminUser, adminPassword, CREATE_URL, body);
        System.out.printf("[D1-04] ELECTIVE cohort=G01 status=%d requestId=%s body=%s%n",
                result.getResponse().getStatus(), result.getResponse().getHeader("X-Request-Id"),
                result.getResponse().getContentAsString());
        JsonNode json = json(result);
        assertThat(result.getResponse().getStatus()).isEqualTo(400);
        assertThat(json.get("code").asText()).isEqualTo("ELECTIVE_COHORT_FORBIDDEN");
        assertThat(json.get("field").asText()).isEqualTo("cohortId");
        assertCounts(12, 13);
    }

    @Test
    @DisplayName("教师 T09、学生 S001 提交合法 E05：403 FORBIDDEN，无新增")
    void teacherAndStudentForbidden() throws Exception {
        String validBody = SectionCreateIntegrationTest.E05_BODY;
        MvcResult teacher = perform(teacherUser, teacherPassword, CREATE_URL, validBody);
        MvcResult student = perform(studentUser, studentPassword, CREATE_URL, validBody);
        System.out.printf("[D1-04] T09 valid E05 status=%d body=%s%n",
                teacher.getResponse().getStatus(), teacher.getResponse().getContentAsString());
        System.out.printf("[D1-04] S001 valid E05 status=%d body=%s%n",
                student.getResponse().getStatus(), student.getResponse().getContentAsString());
        assertThat(teacher.getResponse().getStatus()).isEqualTo(403);
        assertThat(json(teacher).get("code").asText()).isEqualTo("FORBIDDEN");
        assertThat(student.getResponse().getStatus()).isEqualTo(403);
        assertThat(json(student).get("code").asText()).isEqualTo("FORBIDDEN");
        assertCounts(12, 13);
    }

    @Test
    @DisplayName("个人边界：必修班容量 24 < 行政班 25 人被拒；容量恰好等于 25 允许创建")
    void requiredCapacityBoundary() throws Exception {
        String tooSmall = body("M09", "C101", "T01", "REQUIRED", "\"G01\"", 24,
                "[{\"slotId\":\"FRI-P1\",\"penalty\":0}]");
        MvcResult rejected = perform(adminUser, adminPassword, CREATE_URL, tooSmall);
        System.out.printf("[boundary] REQUIRED capacity=24 status=%d requestId=%s body=%s%n",
                rejected.getResponse().getStatus(), rejected.getResponse().getHeader("X-Request-Id"),
                rejected.getResponse().getContentAsString());
        assertThat(rejected.getResponse().getStatus()).isEqualTo(400);
        assertThat(json(rejected).get("code").asText()).isEqualTo("CAPACITY_BELOW_COHORT_SIZE");
        assertThat(json(rejected).get("field").asText()).isEqualTo("capacity");
        assertCounts(12, 13);

        String equalToCohort = body("M09", "C101", "T01", "REQUIRED", "\"G01\"", 25,
                "[{\"slotId\":\"FRI-P1\",\"penalty\":0}]");
        MvcResult accepted = perform(adminUser, adminPassword, CREATE_URL, equalToCohort);
        System.out.printf("[boundary] REQUIRED capacity=25 status=%d requestId=%s body=%s%n",
                accepted.getResponse().getStatus(), accepted.getResponse().getHeader("X-Request-Id"),
                accepted.getResponse().getContentAsString());
        assertThat(accepted.getResponse().getStatus()).isEqualTo(201);
        JsonNode created = json(accepted);
        assertThat(created.get("category").asText()).isEqualTo("REQUIRED");
        assertThat(created.get("cohortCode").asText()).isEqualTo("G01");
        assertThat(created.get("capacity").asInt()).isEqualTo(25);
        assertThat(created.get("takenCount").asInt()).isZero();
        assertCounts(13, 14);
    }

    @Test
    @DisplayName("候选时段重复：400 DUPLICATE_CANDIDATE，定位 candidates[1].slotId")
    void duplicateCandidatesRejected() throws Exception {
        String body = body("E05", "C202", "T11", "ELECTIVE", "null", 30,
                "[{\"slotId\":\"FRI-P1\",\"penalty\":0},{\"slotId\":\"FRI-P1\",\"penalty\":2}]");
        MvcResult result = perform(adminUser, adminPassword, CREATE_URL, body);
        System.out.printf("[boundary] duplicate candidates status=%d body=%s%n",
                result.getResponse().getStatus(), result.getResponse().getContentAsString());
        assertThat(result.getResponse().getStatus()).isEqualTo(400);
        assertThat(json(result).get("code").asText()).isEqualTo("DUPLICATE_CANDIDATE");
        assertThat(json(result).get("field").asText()).isEqualTo("candidates[1].slotId");
        assertCounts(12, 13);
    }

    @Test
    @DisplayName("候选罚分为 -1：400 INVALID_FIELD，定位 candidates[0].penalty")
    void negativePenaltyRejected() throws Exception {
        String body = body("E05", "C202", "T11", "ELECTIVE", "null", 30,
                "[{\"slotId\":\"FRI-P1\",\"penalty\":-1}]");
        MvcResult result = perform(adminUser, adminPassword, CREATE_URL, body);
        System.out.printf("[boundary] penalty=-1 status=%d body=%s%n",
                result.getResponse().getStatus(), result.getResponse().getContentAsString());
        assertThat(result.getResponse().getStatus()).isEqualTo(400);
        assertThat(json(result).get("code").asText()).isEqualTo("INVALID_FIELD");
        assertThat(json(result).get("field").asText()).isEqualTo("candidates[0].penalty");
        assertThat(json(result).get("message").asText()).isEqualTo("罚分不能为负数");
        assertCounts(12, 13);
    }

    @Test
    @DisplayName("候选列表为空：400 INVALID_FIELD，field=candidates")
    void emptyCandidatesRejected() throws Exception {
        String body = body("E05", "C202", "T11", "ELECTIVE", "null", 30, "[]");
        MvcResult result = perform(adminUser, adminPassword, CREATE_URL, body);
        System.out.printf("[boundary] empty candidates status=%d body=%s%n",
                result.getResponse().getStatus(), result.getResponse().getContentAsString());
        assertThat(result.getResponse().getStatus()).isEqualTo(400);
        assertThat(json(result).get("code").asText()).isEqualTo("INVALID_FIELD");
        assertThat(json(result).get("field").asText()).isEqualTo("candidates");
        assertCounts(12, 13);
    }

    @Test
    @DisplayName("候选时段不存在：400 INVALID_CANDIDATE_SLOT，定位 candidates[0].slotId")
    void unknownSlotRejected() throws Exception {
        String body = body("E05", "C202", "T11", "ELECTIVE", "null", 30,
                "[{\"slotId\":\"SUN-P1\",\"penalty\":0}]");
        MvcResult result = perform(adminUser, adminPassword, CREATE_URL, body);
        System.out.printf("[boundary] unknown slot status=%d body=%s%n",
                result.getResponse().getStatus(), result.getResponse().getContentAsString());
        assertThat(result.getResponse().getStatus()).isEqualTo(400);
        assertThat(json(result).get("code").asText()).isEqualTo("INVALID_CANDIDATE_SLOT");
        assertThat(json(result).get("field").asText()).isEqualTo("candidates[0].slotId");
        assertCounts(12, 13);
    }

    @Test
    @DisplayName("学期不存在：404 TERM_NOT_FOUND")
    void unknownTermReturns404() throws Exception {
        MvcResult result = perform(adminUser, adminPassword, "/api/terms/T99X/sections",
                SectionCreateIntegrationTest.E05_BODY);
        System.out.printf("[boundary] unknown term status=%d body=%s%n",
                result.getResponse().getStatus(), result.getResponse().getContentAsString());
        assertThat(result.getResponse().getStatus()).isEqualTo(404);
        assertThat(json(result).get("code").asText()).isEqualTo("TERM_NOT_FOUND");
    }

    private String body(String code, String courseId, String teacherId, String category,
                        String cohortIdJson, int capacity, String candidatesJson) {
        return """
                {"code":"%s","courseId":"%s","teacherId":"%s","category":"%s","cohortId":%s,"capacity":%d,"roomType":"NORMAL","candidates":%s}
                """.formatted(code, courseId, teacherId, category, cohortIdJson, capacity, candidatesJson);
    }

    private MvcResult perform(String user, String password, String url, String body) throws Exception {
        return mockMvc.perform(post(url)
                        .with(httpBasic(user, password)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andReturn();
    }

    private JsonNode json(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }

    private void assertCounts(int expectedSections, int expectedCandidates) {
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM section", Integer.class))
                .isEqualTo(expectedSections);
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM section_slot", Integer.class))
                .isEqualTo(expectedCandidates);
    }
}