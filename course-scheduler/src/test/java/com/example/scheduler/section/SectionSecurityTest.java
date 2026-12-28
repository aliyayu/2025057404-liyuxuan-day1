package com.example.scheduler.section;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.HashSet;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 任务 1：身份认证、CSRF 与角色边界（MockMvc 全过滤器链）。
 * - 匿名访问 /api/csrf 返回 401；
 * - 三个账号登录后均可获取令牌，headerName 为 X-CSRF-TOKEN；
 * - 同一份负容量请求体：教务员带令牌 400（进入参数校验），教师/学生带令牌 403（在权限检查阶段被拦）；
 * - 教务员缺令牌 403（CSRF 校验失败）；
 * - 请求体里的 role=ADMIN 不能提升权限。
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class SectionSecurityTest {

    private static final String CREATE_URL = "/api/terms/T26F/sections";
    private static final String SAME_NEGATIVE_BODY = "{\"capacity\": -1, \"role\": \"ADMIN\"}";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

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

    @Test
    @DisplayName("匿名访问 GET /api/csrf 返回 401，响应头与响应体的 requestId 一致")
    void anonymousCannotGetCsrfToken() throws Exception {
        MvcResult result = mockMvc.perform(get("/api/csrf"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().exists("X-Request-Id"))
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
                .andExpect(jsonPath("$.requestId").isNotEmpty())
                .andReturn();
        String headerRequestId = result.getResponse().getHeader("X-Request-Id");
        JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString());
        assertThat(body.get("requestId").asText()).isEqualTo(headerRequestId);
    }

    @Test
    @DisplayName("三个账号均可取得 CSRF 令牌，响应含 token 与 headerName=X-CSRF-TOKEN")
    void threeAccountsCanGetCsrfToken() throws Exception {
        Set<String> tokens = new HashSet<>();
        String[][] accounts = {
                {adminUser, adminPassword},
                {teacherUser, teacherPassword},
                {studentUser, studentPassword}
        };
        for (String[] account : accounts) {
            MvcResult result = mockMvc.perform(get("/api/csrf").with(httpBasic(account[0], account[1])))
                    .andExpect(status().isOk())
                    .andExpect(header().exists("X-Request-Id"))
                    .andExpect(jsonPath("$.token").isNotEmpty())
                    .andExpect(jsonPath("$.headerName").value("X-CSRF-TOKEN"))
                    .andReturn();
            JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString());
            tokens.add(body.get("token").asText());
            System.out.printf("[T1][csrf] user=%s status=%d requestId=%s headerName=%s tokenLength=%d%n",
                    account[0], result.getResponse().getStatus(),
                    result.getResponse().getHeader("X-Request-Id"),
                    body.get("headerName").asText(), body.get("token").asText().length());
        }
        assertThat(tokens).hasSize(3);
    }

    @Test
    @DisplayName("同一份负容量+role=ADMIN 请求体：admin 返回 400 capacity；T09 与 S001 返回 403")
    void sameRequestDifferentResponsesByAccount() throws Exception {
        // 教务员：有权限 + 有效令牌 -> 进入 MVC 参数校验 -> 400 INVALID_FIELD / capacity
        MvcResult admin = mockMvc.perform(post(CREATE_URL)
                        .with(httpBasic(adminUser, adminPassword)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(SAME_NEGATIVE_BODY))
                .andExpect(status().isBadRequest())
                .andExpect(header().exists("X-Request-Id"))
                .andExpect(jsonPath("$.code").value("INVALID_FIELD"))
                .andExpect(jsonPath("$.field").value("capacity"))
                .andExpect(jsonPath("$.message").value("容量必须大于零"))
                .andReturn();
        assertRequestIdConsistent(admin);
        System.out.printf("[T1][D1-04] admin negative capacity status=%d body=%s%n",
                admin.getResponse().getStatus(), admin.getResponse().getContentAsString());

        // 教师：即使请求体自称 ADMIN、令牌有效，也在授权阶段被拒绝 -> 403
        MvcResult teacher = mockMvc.perform(post(CREATE_URL)
                        .with(httpBasic(teacherUser, teacherPassword)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(SAME_NEGATIVE_BODY))
                .andExpect(status().isForbidden())
                .andExpect(header().exists("X-Request-Id"))
                .andExpect(jsonPath("$.code").value("FORBIDDEN"))
                .andExpect(jsonPath("$.field").doesNotExist())
                .andReturn();
        assertRequestIdConsistent(teacher);
        System.out.printf("[T1][D1-04] teacher negative capacity status=%d body=%s%n",
                teacher.getResponse().getStatus(), teacher.getResponse().getContentAsString());

        // 学生：请求体 role=ADMIN 不能提权 -> 403
        MvcResult student = mockMvc.perform(post(CREATE_URL)
                        .with(httpBasic(studentUser, studentPassword)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(SAME_NEGATIVE_BODY))
                .andExpect(status().isForbidden())
                .andExpect(header().exists("X-Request-Id"))
                .andExpect(jsonPath("$.code").value("FORBIDDEN"))
                .andReturn();
        assertRequestIdConsistent(student);
        System.out.printf("[T1][D1-04] student role=ADMIN status=%d body=%s%n",
                student.getResponse().getStatus(), student.getResponse().getContentAsString());

        Set<String> requestIds = Set.of(
                admin.getResponse().getHeader("X-Request-Id"),
                teacher.getResponse().getHeader("X-Request-Id"),
                student.getResponse().getHeader("X-Request-Id"));
        assertThat(requestIds).hasSize(3);
    }

    @Test
    @DisplayName("教务员有权限但缺少 CSRF 令牌返回 403（与角色不足的 403 原因不同）")
    void adminWithoutCsrfTokenIsForbidden() throws Exception {
        MvcResult result = mockMvc.perform(post(CREATE_URL)
                        .with(httpBasic(adminUser, adminPassword))
                        .contentType(MediaType.APPLICATION_JSON).content(SAME_NEGATIVE_BODY))
                .andExpect(status().isForbidden())
                .andExpect(header().exists("X-Request-Id"))
                .andExpect(jsonPath("$.code").value("FORBIDDEN"))
                .andExpect(jsonPath("$.message").value("CSRF 令牌缺失或无效"))
                .andReturn();
        assertRequestIdConsistent(result);
        System.out.printf("[T1][D1-04] admin without csrf status=%d body=%s%n",
                result.getResponse().getStatus(), result.getResponse().getContentAsString());
    }

    @Test
    @DisplayName("HTTP Basic 密码错误返回 401")
    void wrongPasswordReturns401() throws Exception {
        mockMvc.perform(get("/api/csrf").with(httpBasic(adminUser, "wrong-password")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    private void assertRequestIdConsistent(MvcResult result) throws Exception {
        String headerRequestId = result.getResponse().getHeader("X-Request-Id");
        JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString());
        assertThat(headerRequestId).isNotBlank();
        assertThat(body.get("requestId").asText()).isEqualTo(headerRequestId);
    }
}