package com.example.scheduler.schedule;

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
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 任务 2 集成测试：真实 MySQL + MockMvc + ScheduleValidator。
 * 覆盖 D2-04、D2-06、试排接口 200 业务结果、字段定位、权限边界、顺序稳定性、SQL 分段计数与试排前后数据不变。
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ScheduleCheckIntegrationTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private TestDataReset testDataReset;
    @Autowired
    private ScheduleContextLoader contextLoader;
    @Autowired
    private ScheduleCheckService scheduleCheckService;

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

    // ------------------------------------------------------------------
    // HTTP 业务结果
    // ------------------------------------------------------------------

    @Test
    @DisplayName("合法试排：主线 E01 用 E201、E03 用 E102 同为周二 P2 -> 200 valid=true conflicts=[]，数据库不变")
    void validGroupReturns200WithEmptyConflicts() throws Exception {
        List<Map<String, Object>> before = snapshotTables();
        String body = """
                {"items":[
                  {"sectionId":"E01","slotId":"TUE-P2","roomId":"E201"},
                  {"sectionId":"E03","slotId":"TUE-P2","roomId":"E102"}
                ]}
                """;
        MvcResult result = postCheck(adminUser, adminPassword, body)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valid").value(true))
                .andExpect(jsonPath("$.conflicts.length()").value(0))
                .andReturn();
        System.out.printf("[D2-06][valid] status=%d requestId=%s body=%s%n",
                result.getResponse().getStatus(), result.getResponse().getHeader("X-Request-Id"),
                result.getResponse().getContentAsString());
        assertThat(snapshotTables()).isEqualTo(before);
    }

    @Test
    @DisplayName("D2-04 单条安排：E01 依次放 E102(ROOM_TYPE)、临时29座机房(ROOM_CAPACITY)、W201(通过)、TUE-P3(INVALID_ASSIGNMENT)")
    void d2_04_singleArrangementChecks() throws Exception {
        jdbcTemplate.update("INSERT INTO room (campus, room_no, room_type, capacity) VALUES ('东区','TEMP29','LAB',29)");
        List<Map<String, Object>> before = snapshotTables();

        MvcResult roomType = postCheck(adminUser, adminPassword, singleItem("E01", "TUE-P2", "E102"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valid").value(false))
                .andExpect(jsonPath("$.conflicts.length()").value(1))
                .andExpect(jsonPath("$.conflicts[0].code").value("ROOM_TYPE"))
                .andExpect(jsonPath("$.conflicts[0].sections[0]").value("E01"))
                .andExpect(jsonPath("$.conflicts[0].resource").value("E102"))
                .andReturn();
        System.out.printf("[D2-04][ROOM_TYPE] requestId=%s body=%s%n",
                roomType.getResponse().getHeader("X-Request-Id"), roomType.getResponse().getContentAsString());

        MvcResult capacity = postCheck(adminUser, adminPassword, singleItem("E01", "TUE-P2", "TEMP29"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valid").value(false))
                .andExpect(jsonPath("$.conflicts.length()").value(1))
                .andExpect(jsonPath("$.conflicts[0].code").value("ROOM_CAPACITY"))
                .andExpect(jsonPath("$.conflicts[0].resource").value("TEMP29"))
                .andReturn();
        System.out.printf("[D2-04][ROOM_CAPACITY] requestId=%s body=%s%n",
                capacity.getResponse().getHeader("X-Request-Id"), capacity.getResponse().getContentAsString());

        MvcResult pass = postCheck(adminUser, adminPassword, singleItem("E01", "TUE-P2", "W201"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valid").value(true))
                .andExpect(jsonPath("$.conflicts.length()").value(0))
                .andReturn();
        System.out.printf("[D2-04][PASS] requestId=%s body=%s%n",
                pass.getResponse().getHeader("X-Request-Id"), pass.getResponse().getContentAsString());

        MvcResult nonCandidate = postCheck(adminUser, adminPassword, singleItem("E01", "TUE-P3", "W201"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valid").value(false))
                .andExpect(jsonPath("$.conflicts.length()").value(1))
                .andExpect(jsonPath("$.conflicts[0].code").value("INVALID_ASSIGNMENT"))
                .andExpect(jsonPath("$.conflicts[0].sections[0]").value("E01"))
                .andExpect(jsonPath("$.conflicts[0].resource").value("TUE-P3"))
                .andReturn();
        System.out.printf("[D2-04][INVALID_ASSIGNMENT] requestId=%s body=%s%n",
                nonCandidate.getResponse().getHeader("X-Request-Id"), nonCandidate.getResponse().getContentAsString());

        // 除测试新增的 TEMP29 外，业务表（section/section_slot/slot/term/room 原有行）均未改变
        String ignored = "TEMP29";
        assertThat(withoutRoom(snapshotTables(), ignored)).isEqualTo(withoutRoom(before, ignored));
    }

    @Test
    @DisplayName("任务2示例：T09 副本中先交 E04 后交 E01 与倒序提交结果一致，只有一条 TRAVEL_GAP(20/30)")
    void travelGapVariant_orderStableAndBoundariesViaHttp() throws Exception {
        moveE04ToTeacherT09();
        String e04First = """
                {"items":[
                  {"sectionId":"E04","slotId":"TUE-P1","roomId":"W101"},
                  {"sectionId":"E01","slotId":"TUE-P2","roomId":"E201"}
                ]}
                """;
        String e01First = """
                {"items":[
                  {"sectionId":"E01","slotId":"TUE-P2","roomId":"E201"},
                  {"sectionId":"E04","slotId":"TUE-P1","roomId":"W101"}
                ]}
                """;
        MvcResult forward = postCheck(adminUser, adminPassword, e04First)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valid").value(false))
                .andExpect(jsonPath("$.conflicts.length()").value(1))
                .andExpect(jsonPath("$.conflicts[0].code").value("TRAVEL_GAP"))
                .andExpect(jsonPath("$.conflicts[0].sections[0]").value("E01"))
                .andExpect(jsonPath("$.conflicts[0].sections[1]").value("E04"))
                .andExpect(jsonPath("$.conflicts[0].resource").value("T09"))
                .andExpect(jsonPath("$.conflicts[0].actualMinutes").value(20))
                .andExpect(jsonPath("$.conflicts[0].requiredMinutes").value(30))
                .andReturn();
        MvcResult reversed = postCheck(adminUser, adminPassword, e01First)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valid").value(false))
                .andExpect(jsonPath("$.conflicts.length()").value(1))
                .andReturn();
        JsonNode forwardJson = objectMapper.readTree(forward.getResponse().getContentAsString());
        JsonNode reversedJson = objectMapper.readTree(reversed.getResponse().getContentAsString());
        assertThat(reversedJson).isEqualTo(forwardJson);
        System.out.printf("[D2-03][20min-forward] requestId=%s body=%s%n",
                forward.getResponse().getHeader("X-Request-Id"), forwardJson);
        System.out.printf("[D2-03][20min-reversed] requestId=%s body=%s%n",
                reversed.getResponse().getHeader("X-Request-Id"), reversedJson);

        // 09:31 -> 29 分钟：失败，仍差 1 分钟
        jdbcTemplate.update("UPDATE slot SET end_time = '09:31:00' WHERE slot_code = 'TUE-P1' "
                + "AND term_id = (SELECT id FROM term WHERE term_code = 'T26F')");
        MvcResult gap29 = postCheck(adminUser, adminPassword, e04First)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valid").value(false))
                .andExpect(jsonPath("$.conflicts.length()").value(1))
                .andExpect(jsonPath("$.conflicts[0].code").value("TRAVEL_GAP"))
                .andExpect(jsonPath("$.conflicts[0].actualMinutes").value(29))
                .andExpect(jsonPath("$.conflicts[0].requiredMinutes").value(30))
                .andReturn();
        System.out.printf("[D2-03][29min] requestId=%s body=%s%n",
                gap29.getResponse().getHeader("X-Request-Id"), gap29.getResponse().getContentAsString());

        // 09:30 -> 恰好 30 分钟：通过
        jdbcTemplate.update("UPDATE slot SET end_time = '09:30:00' WHERE slot_code = 'TUE-P1' "
                + "AND term_id = (SELECT id FROM term WHERE term_code = 'T26F')");
        MvcResult gap30 = postCheck(adminUser, adminPassword, e04First)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valid").value(true))
                .andExpect(jsonPath("$.conflicts.length()").value(0))
                .andReturn();
        System.out.printf("[D2-03][30min] requestId=%s body=%s%n",
                gap30.getResponse().getHeader("X-Request-Id"), gap30.getResponse().getContentAsString());

        // 改到不同日期（E01 周三 P2）不检查通勤：恢复 TUE-P1 09:40 仍通过
        jdbcTemplate.update("UPDATE slot SET end_time = '09:40:00' WHERE slot_code = 'TUE-P1' "
                + "AND term_id = (SELECT id FROM term WHERE term_code = 'T26F')");
        MvcResult differentDay = postCheck(adminUser, adminPassword, """
                {"items":[
                  {"sectionId":"E04","slotId":"TUE-P1","roomId":"W101"},
                  {"sectionId":"E01","slotId":"WED-P2","roomId":"E201"}
                ]}
                """)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valid").value(true))
                .andExpect(jsonPath("$.conflicts.length()").value(0))
                .andReturn();
        System.out.printf("[D2-03][different-day] requestId=%s body=%s%n",
                differentDay.getResponse().getHeader("X-Request-Id"), differentDay.getResponse().getContentAsString());
    }

    @Test
    @DisplayName("缺失字段定位：删除第二条 roomId -> 400 INVALID_FIELD，field=items[1].roomId；空 items -> field=items")
    void missingFieldLocatesSecondItem() throws Exception {
        String missingRoom = """
                {"items":[
                  {"sectionId":"E04","slotId":"TUE-P1","roomId":"W101"},
                  {"sectionId":"E01","slotId":"TUE-P2"}
                ]}
                """;
        MvcResult result = postCheck(adminUser, adminPassword, missingRoom)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_FIELD"))
                .andExpect(jsonPath("$.field").value("items[1].roomId"))
                .andReturn();
        System.out.printf("[D2-04][missing-field] status=%d requestId=%s body=%s%n",
                result.getResponse().getStatus(), result.getResponse().getHeader("X-Request-Id"),
                result.getResponse().getContentAsString());

        MvcResult empty = postCheck(adminUser, adminPassword, "{\"items\":[]}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_FIELD"))
                .andExpect(jsonPath("$.field").value("items"))
                .andReturn();
        System.out.printf("[D2-04][empty-items] status=%d requestId=%s body=%s%n",
                empty.getResponse().getStatus(), empty.getResponse().getHeader("X-Request-Id"),
                empty.getResponse().getContentAsString());
    }

    @Test
    @DisplayName("重复教学班与查不到编号：复制的 E01 报告同一班安排两次；E99 定位到原条目")
    void duplicateSectionAndMissingReference() throws Exception {
        MvcResult duplicate = postCheck(adminUser, adminPassword, """
                {"items":[
                  {"sectionId":"E01","slotId":"TUE-P2","roomId":"E201"},
                  {"sectionId":"E01","slotId":"TUE-P2","roomId":"E201"}
                ]}
                """)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valid").value(false))
                .andExpect(jsonPath("$.conflicts.length()").value(1))
                .andExpect(jsonPath("$.conflicts[0].code").value("INVALID_ASSIGNMENT"))
                .andExpect(jsonPath("$.conflicts[0].sections[0]").value("E01"))
                .andExpect(jsonPath("$.conflicts[0].resource").value("E01"))
                .andReturn();
        System.out.printf("[D2-04][duplicate-E01] requestId=%s body=%s%n",
                duplicate.getResponse().getHeader("X-Request-Id"), duplicate.getResponse().getContentAsString());

        // 自选反例：合法 E01 与一条可解析但不属于本学期的教学班 E99（缺失引用）一起提交
        MvcResult missing = postCheck(adminUser, adminPassword, """
                {"items":[
                  {"sectionId":"E01","slotId":"TUE-P2","roomId":"E201"},
                  {"sectionId":"E99","slotId":"TUE-P2","roomId":"W201"},
                  {"sectionId":"E03","slotId":"TUE-P2","roomId":"E102"}
                ]}
                """)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valid").value(false))
                .andExpect(jsonPath("$.conflicts.length()").value(1))
                .andExpect(jsonPath("$.conflicts[0].code").value("INVALID_ASSIGNMENT"))
                .andExpect(jsonPath("$.conflicts[0].sections[0]").value("E99"))
                .andExpect(jsonPath("$.conflicts[0].resource").value("E99"))
                .andReturn();
        System.out.printf("[D2-04][missing-ref-E99] requestId=%s body=%s%n",
                missing.getResponse().getHeader("X-Request-Id"), missing.getResponse().getContentAsString());
    }

    // ------------------------------------------------------------------
    // 权限
    // ------------------------------------------------------------------

    @Test
    @DisplayName("权限边界：教师/学生（即使伪造 role=ADMIN）403；匿名 401；admin 缺 CSRF 403；业务数据不变")
    void permissionBoundaryNoWrite() throws Exception {
        String body = singleItem("E01", "TUE-P2", "E201");
        List<Map<String, Object>> before = snapshotTables();

        MvcResult teacher = mockMvc.perform(post("/api/terms/T26F/schedule/check")
                        .with(httpBasic(teacherUser, teacherPassword)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"))
                .andReturn();
        MvcResult student = mockMvc.perform(post("/api/terms/T26F/schedule/check")
                        .with(httpBasic(studentUser, studentPassword)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"ADMIN\"," + body.substring(1)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"))
                .andReturn();
        MvcResult anonymous = mockMvc.perform(post("/api/terms/T26F/schedule/check")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isUnauthorized())
                .andReturn();
        MvcResult noCsrf = mockMvc.perform(post("/api/terms/T26F/schedule/check")
                        .with(httpBasic(adminUser, adminPassword))
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden())
                .andReturn();

        System.out.printf("[PERM][teacher] status=%d requestId=%s body=%s%n",
                teacher.getResponse().getStatus(), teacher.getResponse().getHeader("X-Request-Id"),
                teacher.getResponse().getContentAsString());
        System.out.printf("[PERM][student-spoof-role] status=%d requestId=%s body=%s%n",
                student.getResponse().getStatus(), student.getResponse().getHeader("X-Request-Id"),
                student.getResponse().getContentAsString());
        System.out.printf("[PERM][anonymous] status=%d%n", anonymous.getResponse().getStatus());
        System.out.printf("[PERM][admin-no-csrf] status=%d body=%s%n",
                noCsrf.getResponse().getStatus(), noCsrf.getResponse().getContentAsString());

        assertThat(snapshotTables()).isEqualTo(before);
    }

    // ------------------------------------------------------------------
    // D2-06 两种入口、SQL 分段计数、数据库核对
    // ------------------------------------------------------------------

    @Test
    @DisplayName("D2-06 逐项 checkAdd 与全量 checkAll 结果一致；加载后校验阶段 SQL 增量为 0；试排前后四表逐字段不变")
    void d2_06_twoEntriesSqlPhasesAndNoWrite() throws Exception {
        // ---- 第一组：合法条目（主线 E01/E03） ----
        List<Map<String, Object>> before = snapshotTables();
        List<Assignment> validItems = List.of(
                new Assignment("E01", "TUE-P2", "E201"),
                new Assignment("E03", "TUE-P2", "E102"));

        sqlAppender.list.clear();
        ScheduleContextLoader.LoadResult validLoaded = loadFor(validItems);
        long validLoadSql = sqlCount();
        sqlAppender.list.clear();
        List<Conflict> validSequential = runCheckAddSequence(validLoaded.context(), validItems);
        long validCheckAddSql = sqlCount();
        List<Conflict> validAll = ScheduleValidator.checkAll(validLoaded.context(), validItems);
        long validCheckAllSql = sqlCount();
        assertThat(validLoadSql).isPositive();
        assertThat(validCheckAddSql).isZero();
        assertThat(validCheckAllSql).isZero();
        assertThat(validSequential).isEmpty();
        assertThat(validAll).isEmpty();
        assertThat(validSequential).containsExactlyElementsOf(validAll);

        sqlAppender.list.clear();
        ScheduleCheckResult validService = scheduleCheckService.check("T26F",
                requestOf("E01", "TUE-P2", "E201", "E03", "TUE-P2", "E102"));
        long validServiceSql = sqlCount();
        assertThat(validService.valid()).isTrue();
        assertThat(validService.conflicts()).isEmpty();
        System.out.printf("[D2-06][valid-group] loadSql=%d serviceSql=%d checkAddSql=%d checkAllSql=%d valid=%s conflicts=%s%n",
                validLoadSql, validServiceSql, validCheckAddSql, validCheckAllSql, validService.valid(), validService.conflicts());

        // ---- 第二组：T09 副本冲突条目（E04 TUE-P1 W101 + E01 TUE-P2 E201） ----
        moveE04ToTeacherT09();
        List<Map<String, Object>> conflictBefore = snapshotTables();
        List<Assignment> conflictItems = List.of(
                new Assignment("E04", "TUE-P1", "W101"),
                new Assignment("E01", "TUE-P2", "E201"));

        sqlAppender.list.clear();
        ScheduleContextLoader.LoadResult conflictLoaded = loadFor(conflictItems);
        long conflictLoadSql = sqlCount();
        sqlAppender.list.clear();
        List<Conflict> conflictSequential = runCheckAddSequence(conflictLoaded.context(), conflictItems);
        long conflictCheckAddSql = sqlCount();
        List<Conflict> conflictAll = ScheduleValidator.checkAll(conflictLoaded.context(), conflictItems);
        long conflictCheckAllSql = sqlCount();
        assertThat(conflictSequential).hasSize(1);
        assertThat(conflictSequential).containsExactlyElementsOf(conflictAll);
        assertThat(conflictSequential.get(0).code()).isEqualTo(Conflict.TRAVEL_GAP);
        assertThat(conflictSequential.get(0).actualMinutes()).isEqualTo(20);
        assertThat(conflictCheckAddSql).isZero();
        assertThat(conflictCheckAllSql).isZero();

        sqlAppender.list.clear();
        ScheduleCheckResult conflictService = scheduleCheckService.check("T26F",
                requestOf("E04", "TUE-P1", "W101", "E01", "TUE-P2", "E201"));
        long conflictServiceSql = sqlCount();
        assertThat(conflictService.valid()).isFalse();
        assertThat(conflictService.conflicts()).containsExactlyElementsOf(conflictAll);
        assertThat(snapshotTables()).isEqualTo(conflictBefore);

        Map<String, Integer> counts = rowCounts();
        System.out.printf("[D2-06][conflict-group] loadSql=%d serviceSql=%d checkAddSql=%d checkAllSql=%d valid=%s conflicts=%s%n",
                conflictLoadSql, conflictServiceSql, conflictCheckAddSql, conflictCheckAllSql,
                conflictService.valid(), conflictService.conflicts());
        System.out.printf("[D2-06][sql-during-validator] checkAddSql=%d checkAllSql=%d (expected 0 / 0)%n",
                conflictCheckAddSql, conflictCheckAllSql);
        System.out.printf("[D2-06][db-before-after] database=%s rows=%s unchanged=%s%n",
                jdbcTemplate.queryForObject("SELECT DATABASE()", String.class), counts,
                snapshotTables().equals(conflictBefore));

        // 最终（重置前）主线恢复后与最初快照一致：整轮测试无任何业务表写入
        moveE04ToTeacherT12();
        assertThat(snapshotTables()).isEqualTo(before);
    }

    // ------------------------------------------------------------------
    // 辅助
    // ------------------------------------------------------------------

    private ResultActions postCheck(String user, String password, String body) throws Exception {
        return mockMvc.perform(post("/api/terms/T26F/schedule/check")
                .with(httpBasic(user, password)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private static String singleItem(String sectionId, String slotId, String roomId) {
        return "{\"items\":[{\"sectionId\":\"" + sectionId + "\",\"slotId\":\"" + slotId
                + "\",\"roomId\":\"" + roomId + "\"}]}";
    }

    private static ScheduleCheckRequest requestOf(String... triples) {
        List<ScheduleCheckItem> items = new ArrayList<>();
        for (int i = 0; i < triples.length; i += 3) {
            ScheduleCheckItem item = new ScheduleCheckItem();
            item.setSectionId(triples[i]);
            item.setSlotId(triples[i + 1]);
            item.setRoomId(triples[i + 2]);
            items.add(item);
        }
        ScheduleCheckRequest request = new ScheduleCheckRequest();
        request.setItems(items);
        return request;
    }

    private ScheduleContextLoader.LoadResult loadFor(List<Assignment> items) {
        Set<String> sectionCodes = new LinkedHashSet<>();
        Set<String> slotCodes = new LinkedHashSet<>();
        Set<String> roomCodes = new LinkedHashSet<>();
        for (Assignment item : items) {
            sectionCodes.add(item.sectionId());
            slotCodes.add(item.slotId());
            roomCodes.add(item.roomId());
        }
        return contextLoader.load("T26F", sectionCodes, slotCodes, roomCodes);
    }

    /** 先按顺序调用 checkAdd 并收集每步结果，再按统一规则去重排序。 */
    private static List<Conflict> runCheckAddSequence(ScheduleContext context, List<Assignment> items) {
        List<Assignment> placed = new ArrayList<>();
        List<Conflict> collected = new ArrayList<>();
        for (Assignment next : items) {
            collected.addAll(ScheduleValidator.checkAdd(context, placed, next));
            placed.add(next);
        }
        return Conflict.normalize(collected);
    }

    private long sqlCount() {
        return sqlAppender.list.stream()
                .map(ILoggingEvent::getFormattedMessage)
                .filter(message -> message.startsWith("==>  Preparing:") || message.startsWith("==>  Parameters:"))
                .filter(message -> message.startsWith("==>  Preparing:"))
                .count();
    }

    private void moveE04ToTeacherT09() {
        jdbcTemplate.update("UPDATE section SET teacher_id = (SELECT id FROM teacher WHERE teacher_no = 'T09') "
                + "WHERE code = 'E04' AND term_id = (SELECT id FROM term WHERE term_code = 'T26F')");
    }

    private void moveE04ToTeacherT12() {
        jdbcTemplate.update("UPDATE section SET teacher_id = (SELECT id FROM teacher WHERE teacher_no = 'T12') "
                + "WHERE code = 'E04' AND term_id = (SELECT id FROM term WHERE term_code = 'T26F')");
    }

    /** 四张业务表的逐行逐字段快照（按主键排序），用于核对试排/统计前后没有任何写入或更新。 */
    private List<Map<String, Object>> snapshotTables() {
        List<Map<String, Object>> snapshot = new ArrayList<>();
        snapshot.addAll(jdbcTemplate.queryForList("SELECT * FROM section ORDER BY id"));
        snapshot.addAll(jdbcTemplate.queryForList("SELECT * FROM section_slot ORDER BY id"));
        snapshot.addAll(jdbcTemplate.queryForList("SELECT * FROM slot ORDER BY id"));
        snapshot.addAll(jdbcTemplate.queryForList("SELECT * FROM room ORDER BY id"));
        return snapshot;
    }

    private static List<Map<String, Object>> withoutRoom(List<Map<String, Object>> snapshot, String roomNo) {
        List<Map<String, Object>> copy = new ArrayList<>();
        for (Map<String, Object> row : snapshot) {
            if (row.containsKey("room_no") && roomNo.equals(row.get("room_no"))) {
                continue;
            }
            copy.add(row);
        }
        return copy;
    }

    private Map<String, Integer> rowCounts() {
        Map<String, Integer> counts = new java.util.LinkedHashMap<>();
        for (String table : List.of("section", "section_slot", "slot", "room")) {
            counts.put(table, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class));
        }
        return counts;
    }
}