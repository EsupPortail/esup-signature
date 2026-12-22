package org.esupportail.esupsignature.security;

import org.esupportail.esupsignature.ExpectedErrorLogsExtension;
import org.junit.jupiter.api.extension.RegisterExtension;

import jakarta.servlet.DispatcherType;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.params.provider.CsvSource;
import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.config.security.WebSecurityConfig;
import org.esupportail.esupsignature.config.security.WebSecurityProperties;
import org.esupportail.esupsignature.config.security.cas.CasJwtDecoder;
import org.esupportail.esupsignature.config.sms.SmsProperties;
import org.esupportail.esupsignature.service.security.LogoutHandlerImpl;
import org.esupportail.esupsignature.service.security.SecurityService;
import org.esupportail.esupsignature.service.security.oauth.OAuthAuthenticationSuccessHandler;
import org.esupportail.esupsignature.service.security.oauth.OidcUserSecurityServiceResolver;
import org.esupportail.esupsignature.service.security.su.SuAuthenticationFailureHandler;
import org.esupportail.esupsignature.service.security.su.SuAuthenticationSuccessHandler;
import org.esupportail.esupsignature.service.security.su.SwitchUserDetailsService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.webmvc.autoconfigure.DispatcherServletPath;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.core.context.SecurityContextImpl;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.web.authentication.session.RegisterSessionAuthenticationStrategy;
import org.springframework.security.core.session.SessionRegistryImpl;
import org.springframework.security.web.authentication.LoginUrlAuthenticationEntryPoint;
import org.springframework.test.context.TestConstructor;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.web.WebAppConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.web.savedrequest.SavedRequest;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringJUnitConfig(WebSecurityAuthorizationTest.TestConfiguration.class)
@WebAppConfiguration
@TestPropertySource(properties = {
        "server.error.path=/custom-error",
        "spring.security.oauth2.client.provider.cas.issuer-uri=https://cas.example.test"
})
@TestConstructor(autowireMode = TestConstructor.AutowireMode.ALL)
class WebSecurityAuthorizationTest {

    @RegisterExtension
    final ExpectedErrorLogsExtension expectedLogs = new ExpectedErrorLogsExtension(WebSecurityConfig.class);

    private final WebApplicationContext webApplicationContext;

    WebSecurityAuthorizationTest(WebApplicationContext webApplicationContext) {
        this.webApplicationContext = webApplicationContext;
    }

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext)
                .apply(springSecurity())
                .build();
    }

    @ParameterizedTest
    @CsvSource({
            "GET, /ws-jwt/signrequests",
            "GET, /ws-jwt/signrequests/get-last-file/42",
            "POST, /ws-jwt/signrequests/sign",
            "DELETE, /ws-jwt/signrequests/42"
    })
    void webSessionCannotReplaceJwt(String method, String path) throws Exception {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY,
                new SecurityContextImpl(new TestingAuthenticationToken("web-user", null, "ROLE_USER")));

        mockMvc.perform(request(HttpMethod.valueOf(method), path).session(session).with(csrf()))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(request(HttpMethod.valueOf(method), path).session(session).with(csrf())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer accepted-token"))
                .andExpect(status().isOk())
                .andExpect(content().string("jwt-user"));
    }

    @Test
    void explicitlyPublicRoutesRemainAccessibleWithoutAuthentication() throws Exception {
        List<String> paths = List.of(
                "/",
                "/logged-out",
                "/rgpd",
                "/plan-du-site",
                "/rgaa",
                "/robots.txt",
                "/robot.txt",
                "/public/security-test",
                "/otp-access/security-test",
                "/i18n/messages.js",
                "/css/security-test.css",
                "/images/security-test.svg",
                "/vendor/security-test.js",
                "/fonts/security-test.woff2",
                "/oauth2/authorization/security-test",
                "/login/oauth2/code/security-test",
                "/login/cas",
                "/denied/security-test",
                "/csp-report",
                "/custom-error",
                "/custom-error/oauth2",
                "/dss-client/api/security-test",
                "/dss-client/ws"
        );

        for (String path : paths) {
            mockMvc.perform(get(path))
                    .andExpect(status().isOk())
                    .andExpect(content().string("ok"));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"/api-docs", "/api-docs.yaml"})
    void openApiDocsAllowAnonymousReadsFromAnyOrigin(String path) throws Exception {
        mockMvc.perform(get(path))
                .andExpect(status().isOk())
                .andExpect(content().string("ok"));
        mockMvc.perform(get(path).header(HttpHeaders.ORIGIN, "https://editor.swagger.io"))
                .andExpect(status().isOk())
                .andExpect(content().string("ok"))
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "*"))
                .andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_CREDENTIALS));
        mockMvc.perform(options(path).header(HttpHeaders.ORIGIN, "https://reader.example")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "GET"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_METHODS, "GET"))
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "*"));
        mockMvc.perform(options(path).header(HttpHeaders.ORIGIN, "https://reader.example")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST"))
                .andExpect(status().isForbidden())
                .andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/api-docs/swagger-config", "/swagger-ui/index.html"})
    void swaggerUiRoutesRemainRestrictedToAdmins(String path) throws Exception {
        mockMvc.perform(get(path).header(HttpHeaders.ORIGIN, "https://editor.swagger.io"))
                .andExpect(status().is3xxRedirection())
                .andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN));
        mockMvc.perform(get(path).with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk());
    }

    @Test
    void monitoringRequiresAnAdministrator() throws Exception {
        mockMvc.perform(get("/admin/monitoring")).andExpect(status().is3xxRedirection());
        mockMvc.perform(get("/admin/monitoring").with(user("user").roles("USER")))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/admin/monitoring").with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk());
    }

    @Test
    void openApiCorsPolicyDoesNotApplyToOtherPublicRoutes() throws Exception {
        mockMvc.perform(get("/public/security-test").header(HttpHeaders.ORIGIN, "https://editor.swagger.io"))
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/sourceMap/assets/css/gdocs-overrides.css.map?continue",
            "/assets/app.js", "/assets/style.css", "/assets/font.woff2", "/assets/icon.svg"})
    void requestWithoutAcceptHeaderIsNotSaved(String path) throws Exception {
        MockHttpSession session = new MockHttpSession();

        mockMvc.perform(get(path).session(session))
                .andExpect(status().is3xxRedirection());

        assertThat(session.getAttribute("SPRING_SECURITY_SAVED_REQUEST")).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"*/*", "text/css", "application/javascript", "application/json", "image/png"})
    void nonHtmlRequestPreservesSavedPage(String mediaType) throws Exception {
        MockHttpSession session = new MockHttpSession();
        mockMvc.perform(get("/user/security-test").accept("text/html,application/xhtml+xml,image/avif,image/webp,*/*;q=0.8").session(session))
                .andExpect(status().is3xxRedirection());
        SavedRequest savedRequest = (SavedRequest) session.getAttribute("SPRING_SECURITY_SAVED_REQUEST");
        assertThat(savedRequest).isNotNull();
        assertThat(savedRequest.getRedirectUrl()).contains("/user/security-test");

        mockMvc.perform(get("/sourceMap/assets/css/gdocs-overrides.css.map?continue").accept(mediaType).session(session))
                .andExpect(status().is3xxRedirection());

        assertThat(session.getAttribute("SPRING_SECURITY_SAVED_REQUEST")).isSameAs(savedRequest);
    }

    @ParameterizedTest
    @ValueSource(strings = {"*/*", "text/css", "application/javascript", "application/json", "image/png"})
    void technicalAcceptHeaderDoesNotSaveRequest(String mediaType) throws Exception {
        MockHttpSession session = new MockHttpSession();
        mockMvc.perform(get("/security-test/unclassified").accept(mediaType).session(session))
                .andExpect(status().is3xxRedirection());
        assertThat(session.getAttribute("SPRING_SECURITY_SAVED_REQUEST")).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"text/html", "text/html,application/xhtml+xml,image/avif,image/webp,*/*;q=0.8"})
    void htmlNavigationIsSaved(String accept) throws Exception {
        MockHttpSession session = new MockHttpSession();
        mockMvc.perform(get("/user/security-test").accept(accept).session(session))
                .andExpect(status().is3xxRedirection());
        SavedRequest savedRequest = (SavedRequest) session.getAttribute("SPRING_SECURITY_SAVED_REQUEST");
        assertThat(savedRequest).isNotNull();
        assertThat(savedRequest.getRedirectUrl()).contains("/user/security-test");
    }

    @Test
    void htmxHtmlRequestDoesNotSaveDestination() throws Exception {
        MockHttpSession session = new MockHttpSession();
        mockMvc.perform(get("/user/security-test").accept("text/html")
                        .header("HX-Request", "true").session(session))
                .andExpect(status().is3xxRedirection());

        assertThat(session.getAttribute("SPRING_SECURITY_SAVED_REQUEST")).isNull();
    }

    @Test
    void htmxHtmlRequestPreservesSavedPage() throws Exception {
        MockHttpSession session = new MockHttpSession();
        mockMvc.perform(get("/user/security-test").accept("text/html").session(session))
                .andExpect(status().is3xxRedirection());
        SavedRequest savedRequest = (SavedRequest) session.getAttribute("SPRING_SECURITY_SAVED_REQUEST");
        assertThat(savedRequest).isNotNull();
        assertThat(savedRequest.getRedirectUrl()).contains("/user/security-test");

        mockMvc.perform(get("/security-test/unclassified").accept("text/html")
                        .header("HX-Request", "true").session(session))
                .andExpect(status().is3xxRedirection());

        assertThat(session.getAttribute("SPRING_SECURITY_SAVED_REQUEST")).isSameAs(savedRequest);
    }

    @Test
    void htmlPostIsNotSaved() throws Exception {
        MockHttpSession session = new MockHttpSession();
        mockMvc.perform(post("/user/security-test").accept("text/html").with(csrf()).session(session))
                .andExpect(status().is3xxRedirection());
        assertThat(session.getAttribute("SPRING_SECURITY_SAVED_REQUEST")).isNull();
    }

    @Test
    void configuredLoginEntryKeepsItsAuthenticationEntryPoint() throws Exception {
        mockMvc.perform(get("/login/security-test-entry"))
                .andExpect(status().is3xxRedirection());
    }

    @Test
    void errorDispatchRemainsAccessibleWithoutAuthentication() throws Exception {
        mockMvc.perform(get("/security-test/error-dispatch").with(request -> {
                    request.setDispatcherType(DispatcherType.ERROR);
                    return request;
                }))
                .andExpect(status().isOk())
                .andExpect(content().string("ok"));
    }

    @Test
    void unclassifiedRouteIsDeniedForAnonymousAndAuthenticatedUsers() throws Exception {
        mockMvc.perform(get("/security-test/unclassified"))
                .andExpect(status().is3xxRedirection());

        mockMvc.perform(get("/security-test/unclassified").with(user("user").roles("USER")))
                .andExpect(status().isForbidden());
    }

    @Test
    void roleProtectedRouteKeepsItsAuthorizationRule() throws Exception {
        mockMvc.perform(get("/user/security-test"))
                .andExpect(status().is3xxRedirection());

        mockMvc.perform(get("/user/security-test").with(user("user").roles("USER")))
                .andExpect(status().isOk())
                .andExpect(content().string("ok"));

        mockMvc.perform(get("/user/security-test").with(user("manager").roles("MANAGER")))
                .andExpect(status().isForbidden());
    }

    @Test
    void switchedUserCanExitWithCsrfToken() throws Exception {
        mockMvc.perform(post("/su-logout")
                        .with(user("target").roles("USER", "PREVIOUS_ADMINISTRATOR"))
                        .with(csrf()))
                .andExpect(status().isOk());
    }

    @Test
    void exitSwitchRemainsProtectedByAuthorityAndCsrf() throws Exception {
        mockMvc.perform(post("/su-logout").with(user("user").roles("USER")).with(csrf()))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/su-logout").with(user("admin").roles("ADMIN")).with(csrf()))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/su-logout")
                        .with(user("target").roles("USER", "PREVIOUS_ADMINISTRATOR")))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/su-logout")
                        .with(user("target").roles("USER", "PREVIOUS_ADMINISTRATOR")))
                .andExpect(status().isForbidden());
    }

    @Test
    void webServiceWithoutConfiguredIpAllowListRemainsDenied() throws Exception {
        mockMvc.perform(get("/ws/security-test"))
                .andExpect(status().isUnauthorized());
    }

    @ParameterizedTest
    @ValueSource(strings = {"/otp/security-test", "/ws-secure/security-test", "/nexu-sign/security-test"})
    void anonymousSessionCannotAccessOtpProtectedRoutes(String path) throws Exception {
        mockMvc.perform(get(path)).andExpect(status().is3xxRedirection());
    }

    @ParameterizedTest
    @ValueSource(strings = {"/otp/security-test", "/ws-secure/security-test", "/nexu-sign/security-test"})
    void verifiedOtpSessionCanAccessProtectedRoutes(String path) throws Exception {
        mockMvc.perform(get(path).with(user("external").roles("OTP")))
                .andExpect(status().isOk());
    }

    @ParameterizedTest
    @ValueSource(strings = {"/nexu-sign/get-data-to-sign", "/nexu-sign/sign-document",
            "/nexu-sign/error", "/nexu-sign/dss-client-sign"})
    void nexuPostsRequireCsrfForUserAndOtpSessions(String path) throws Exception {
        for (String role : List.of("USER", "OTP")) {
            mockMvc.perform(post(path).with(user("signer").roles(role)))
                    .andExpect(status().isForbidden());
            mockMvc.perform(post(path).with(user("signer").roles(role)).with(csrf()))
                    .andExpect(status().isOk());
        }
    }

    @ParameterizedTest
    @CsvSource({
            "GET, /otp/signrequests/42",
            "GET, /ws-secure/global/get-last-file/42",
            "POST, /otp/signrequests/42/messages",
            "POST, /otp/signrequests/postit/42",
            "PUT, /otp/signrequests/comment/42/update/7",
            "DELETE, /otp/signrequests/comment/42/delete/7"
    })
    void viewerCanReadAndWriteMessages(String method, String path) throws Exception {
        mockMvc.perform(request(HttpMethod.valueOf(method), path)
                        .with(user("viewer").roles("OTP_VIEWER")).with(csrf()))
                .andExpect(status().isOk());
    }

    @ParameterizedTest
    @ValueSource(strings = {"OTP", "OTP_VIEWER"})
    void observerCanUnsubscribeWithCsrf(String role) throws Exception {
        mockMvc.perform(post("/otp/signrequests/42/unsubscribe")
                        .with(user("observer").roles(role)).with(csrf()))
                .andExpect(status().isOk());
        mockMvc.perform(post("/otp/signrequests/42/unsubscribe")
                        .with(user("observer").roles(role)))
                .andExpect(status().isForbidden());
    }

    @ParameterizedTest
    @CsvSource({
            "GET, /user/security-test",
            "GET, /otp/users",
            "POST, /ws-secure/global/sign/42",
            "POST, /nexu-sign/sign-document",
            "POST, /otp/signrequests/refuse/42",
            "POST, /otp/signrequests/transfert/42",
            "POST, /otp/signrequests/add-attachment/42",
            "POST, /otp/signrequests/42/generate-mobile-token"
    })
    void viewerCannotUseSigningOrManagementRoutes(String method, String path) throws Exception {
        mockMvc.perform(request(HttpMethod.valueOf(method), path)
                        .with(user("viewer").roles("OTP_VIEWER")).with(csrf()))
                .andExpect(status().isForbidden());
    }

    @ParameterizedTest
    @ValueSource(strings = {"/otp/signrequests/signbook-redirect/7", "/otp/signrequests/42", "/otp/signrequests/43",
            "/ws-secure/global/get-last-file/42", "/ws-secure/global/get-last-files/7",
            "/ws-secure/global/get-last-file-report/42", "/ws-secure/global/get-last-file-inline/42",
            "/ws-secure/global/get-last-file-pdf/42", "/ws-secure/global/print-with-code/42",
            "/ws-secure/validation/short/42", "/ws-secure/validation/download-simple-report",
            "/ws-secure/validation/download-detailed-report", "/ws-secure/validation/download-diagnostic-data"})
    void downloadInvitationRoutesKeepTheSameAccessForBothOtpRoles(String path) throws Exception {
        for (String role : List.of("OTP", "OTP_VIEWER")) {
            mockMvc.perform(get(path).with(user("external").roles(role)))
                    .andExpect(status().isOk());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"OTP", "OTP_VIEWER"})
    void standaloneUserValidationPageRemainsUnavailableToOtpSessions(String role) throws Exception {
        mockMvc.perform(get("/user/validation/document/42").with(user("external").roles(role)))
                .andExpect(status().isForbidden());
    }

    @Configuration
    @EnableWebMvc
    @EnableWebSecurity
    @Import(WebSecurityConfig.class)
    static class TestConfiguration {

        @Bean
        GlobalProperties globalProperties() {
            return mock(GlobalProperties.class);
        }

        @Bean
        OAuthAuthenticationSuccessHandler oAuthAuthenticationSuccessHandler() {
            return mock(OAuthAuthenticationSuccessHandler.class);
        }

        @Bean
        WebSecurityProperties webSecurityProperties() {
            WebSecurityProperties properties = mock(WebSecurityProperties.class);
            when(properties.getCsvAccessAuthorizeMask()).thenReturn("192.0.2.0/24");
            return properties;
        }

        @Bean
        SessionRegistryImpl sessionRegistry() {
            return new SessionRegistryImpl();
        }

        @Bean
        RegisterSessionAuthenticationStrategy sessionAuthenticationStrategy(SessionRegistryImpl sessionRegistry) {
            return new RegisterSessionAuthenticationStrategy(sessionRegistry);
        }

        @Bean
        LogoutHandlerImpl logoutHandler() {
            return mock(LogoutHandlerImpl.class);
        }

        @Bean
        OidcUserSecurityServiceResolver oidcUserSecurityServiceResolver() {
            OidcUserSecurityServiceResolver resolver = mock(OidcUserSecurityServiceResolver.class);
            when(resolver.getConfiguredServices()).thenReturn(List.of());
            return resolver;
        }

        @Bean
        SuAuthenticationSuccessHandler suAuthenticationSuccessHandler() {
            return mock(SuAuthenticationSuccessHandler.class);
        }

        @Bean
        SuAuthenticationFailureHandler suAuthenticationFailureHandler() {
            return mock(SuAuthenticationFailureHandler.class);
        }

        @Bean
        SwitchUserDetailsService switchUserDetailsService() {
            return mock(SwitchUserDetailsService.class);
        }

        @Bean
        SmsProperties smsProperties() {
            return new SmsProperties();
        }

        @Bean
        SecurityService securityService() {
            SecurityService securityService = mock(SecurityService.class);
            when(securityService.getLoginUrl()).thenReturn("/login/security-test-entry");
            when(securityService.getAuthenticationEntryPoint())
                    .thenReturn(new LoginUrlAuthenticationEntryPoint("/security-test/identity-provider"));
            return securityService;
        }

        @Bean
        DispatcherServletPath dispatcherServletPath() {
            return () -> "";
        }

        @Bean
        CasJwtDecoder casJwtDecoder() {
            CasJwtDecoder decoder = mock(CasJwtDecoder.class);
            when(decoder.decode("accepted-token")).thenReturn(Jwt.withTokenValue("accepted-token")
                    .header("alg", "RS256").subject("jwt-user").build());
            return decoder;
        }

        @Bean
        SecurityProbeController securityProbeController() {
            return new SecurityProbeController();
        }
    }

    @RestController
    static class SecurityProbeController {
        @GetMapping({"/otp/signrequests/signbook-redirect/7", "/otp/signrequests/43",
                "/ws-secure/global/get-last-files/7", "/ws-secure/global/get-last-file-report/42",
                "/ws-secure/global/get-last-file-inline/42", "/ws-secure/global/get-last-file-pdf/42",
                "/ws-secure/global/print-with-code/42", "/ws-secure/validation/short/42",
                "/ws-secure/validation/download-simple-report", "/ws-secure/validation/download-detailed-report",
                "/ws-secure/validation/download-diagnostic-data"})
        String downloadProbe() {
            return "ok";
        }

        @RequestMapping({"/otp/signrequests/42/unsubscribe", "/otp/signrequests/42", "/ws-secure/global/get-last-file/42",
                "/otp/signrequests/42/messages", "/otp/signrequests/postit/42",
                "/otp/signrequests/comment/42/update/7", "/otp/signrequests/comment/42/delete/7"})
        String viewerProbe() {
            return "ok";
        }


        @GetMapping({"/ws-jwt/signrequests", "/ws-jwt/signrequests/get-last-file/42"})
        @PostMapping
        String jwtGet(java.security.Principal principal) {
            return principal.getName();
        }

        @PostMapping("/ws-jwt/signrequests/sign")
        @DeleteMapping
        String jwtPost(java.security.Principal principal) {
            return principal.getName();
        }

        @DeleteMapping("/ws-jwt/signrequests/42")
        String jwtDelete(java.security.Principal principal) {
            return principal.getName();
        }

        @PostMapping({"/nexu-sign/get-data-to-sign", "/nexu-sign/sign-document",
                "/nexu-sign/error", "/nexu-sign/dss-client-sign"})
        String nexuPost() {
            return "ok";
        }

        @PostMapping("/su-logout")
        String exitSwitch() {
            return "ok";
        }

        @GetMapping({
                "/",
                "/logged-out",
                "/rgpd",
                "/api-docs",
                "/api-docs.yaml",
                "/api-docs/swagger-config",
                "/swagger-ui/index.html",
                "/admin/monitoring",
                "/plan-du-site",
                "/rgaa",
                "/robots.txt",
                "/robot.txt",
                "/public/security-test",
                "/otp-access/security-test",
                "/otp/security-test",
                "/ws-secure/security-test",
                "/nexu-sign/security-test",
                "/i18n/messages.js",
                "/css/security-test.css",
                "/images/security-test.svg",
                "/vendor/security-test.js",
                "/fonts/security-test.woff2",
                "/oauth2/authorization/security-test",
                "/login/oauth2/code/security-test",
                "/login/cas",
                "/denied/security-test",
                "/csp-report",
                "/custom-error",
                "/custom-error/oauth2",
                "/dss-client/api/security-test",
                "/dss-client/ws",
                "/login/security-test-entry",
                "/security-test/error-dispatch",
                "/security-test/unclassified",
                "/user/security-test",
                "/ws/security-test"
        })
        String ok() {
            return "ok";
        }
    }
}
