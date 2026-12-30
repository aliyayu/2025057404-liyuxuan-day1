package com.example.scheduler.config;

import com.example.scheduler.common.RequestIdFilter;
import com.example.scheduler.common.RestAccessDeniedHandler;
import com.example.scheduler.common.RestAuthenticationEntryPoint;
import jakarta.servlet.DispatcherType;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;
import org.springframework.security.web.csrf.HttpSessionCsrfTokenRepository;

/**
 * 安全配置：
 * - 本地三个测试账号：教务员 ADMIN、教师 TEACHER、学生 STUDENT，密码只从环境变量读取；
 * - HTTP Basic 认证，会话用于保存 CSRF 令牌（JSESSIONID）；
 * - /api/csrf 登录后可访问；教学班创建、详情和冻结接口仅允许 ADMIN；
 * - 角色由服务端根据登录账号确定，请求体中的 role 字段不参与鉴权。
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    /**
     * 让 RequestIdFilter 以最高优先级注册，确保它早于 Spring Security 过滤器链（顺序 -100）执行。
     */
    @Bean
    public FilterRegistrationBean<RequestIdFilter> requestIdFilterRegistration(RequestIdFilter filter) {
        FilterRegistrationBean<RequestIdFilter> registration = new FilterRegistrationBean<>(filter);
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE);
        registration.addUrlPatterns("/*");
        registration.setDispatcherTypes(DispatcherType.REQUEST, DispatcherType.ERROR);
        return registration;
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public UserDetailsService userDetailsService(
            PasswordEncoder passwordEncoder,
            @Value("${app.security.admin-username}") String adminUsername,
            @Value("${app.security.admin-password}") String adminPassword,
            @Value("${app.security.teacher-username}") String teacherUsername,
            @Value("${app.security.teacher-password}") String teacherPassword,
            @Value("${app.security.student-username}") String studentUsername,
            @Value("${app.security.student-password}") String studentPassword) {
        UserDetails admin = User.withUsername(adminUsername)
                .password(passwordEncoder.encode(adminPassword))
                .roles("ADMIN")
                .build();
        UserDetails teacher = User.withUsername(teacherUsername)
                .password(passwordEncoder.encode(teacherPassword))
                .roles("TEACHER")
                .build();
        UserDetails student = User.withUsername(studentUsername)
                .password(passwordEncoder.encode(studentPassword))
                .roles("STUDENT")
                .build();
        return new InMemoryUserDetailsManager(admin, teacher, student);
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http,
                                                   RestAuthenticationEntryPoint authenticationEntryPoint,
                                                   RestAccessDeniedHandler accessDeniedHandler) throws Exception {
        // 使用明文（非 XOR 掩码）CSRF 令牌处理器，客户端可直接把 /api/csrf 返回的 token 放入 X-CSRF-TOKEN 请求头
        CsrfTokenRequestAttributeHandler csrfTokenRequestHandler = new CsrfTokenRequestAttributeHandler();

        http
                .csrf(csrf -> csrf
                        .csrfTokenRepository(new HttpSessionCsrfTokenRepository())
                        .csrfTokenRequestHandler(csrfTokenRequestHandler))
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.IF_REQUIRED))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.GET, "/api/csrf").authenticated()
                        .requestMatchers(HttpMethod.POST, "/api/terms/*/schedule/check").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.POST, "/api/terms/*/solve").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.POST, "/api/terms/*/sections").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.GET, "/api/terms/*/sections").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.GET, "/api/terms/*/sections/*").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.POST, "/api/terms/*/freeze").hasRole("ADMIN")
                        .requestMatchers("/error").permitAll()
                        .anyRequest().denyAll())
                .httpBasic(basic -> basic.authenticationEntryPoint(authenticationEntryPoint))
                .formLogin(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .exceptionHandling(exception -> exception
                        .authenticationEntryPoint(authenticationEntryPoint)
                        .accessDeniedHandler(accessDeniedHandler));

        return http.build();
    }
}