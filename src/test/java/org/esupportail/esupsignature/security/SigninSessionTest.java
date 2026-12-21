package org.esupportail.esupsignature.security;

import nz.net.ultraq.thymeleaf.layoutdialect.LayoutDialect;
import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.config.security.CspNonce;
import org.esupportail.esupsignature.service.security.SecurityService;
import org.esupportail.esupsignature.service.security.cas.CasSecurityServiceImpl;
import org.esupportail.esupsignature.service.security.oauth.OidcUserSecurityServiceResolver;
import org.esupportail.esupsignature.web.IndexController;
import org.esupportail.esupsignature.web.I18nControllerAdvice;
import org.esupportail.esupsignature.service.I18nMessageService;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.ui.Model;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.security.web.savedrequest.SavedRequest;
import org.springframework.test.context.TestConstructor;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.test.context.web.WebAppConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.thymeleaf.extras.springsecurity6.dialect.SpringSecurityDialect;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.spring6.templateresolver.SpringResourceTemplateResolver;
import org.thymeleaf.spring6.view.ThymeleafViewResolver;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringJUnitConfig(SigninSessionTest.TestConfiguration.class)
@WebAppConfiguration
@TestConstructor(autowireMode = TestConstructor.AutowireMode.ALL)
class SigninSessionTest {
    private final WebApplicationContext webApplicationContext;
    private final List<SecurityService> securityServices = new ArrayList<>();
    private MockMvc mockMvc;

    SigninSessionTest(WebApplicationContext webApplicationContext) {
        this.webApplicationContext = webApplicationContext;
    }

    @BeforeEach
    void setup() {
        OidcUserSecurityServiceResolver resolver = mock(OidcUserSecurityServiceResolver.class);
        when(resolver.getConfiguredServices()).thenReturn(List.of());
        IndexController controller = new IndexController(new GlobalProperties(), null, securityServices,
                null, null, null, resolver, null, null, null);
        I18nMessageService i18nMessageService = mock(I18nMessageService.class);
        when(i18nMessageService.messages(org.mockito.ArgumentMatchers.any()))
                .thenReturn(Map.of("nav.status.disconnected", "disconnected-test"));
        mockMvc = MockMvcBuilders.standaloneSetup(controller, new CsrfProbeController())
                .setControllerAdvice(new I18nControllerAdvice(i18nMessageService))
                .addFilters((request, response, chain) -> {
                    request.getServletContext().setAttribute(WebApplicationContext.ROOT_WEB_APPLICATION_CONTEXT_ATTRIBUTE,
                            webApplicationContext);
                    chain.doFilter(request, response);
                })
                .setViewResolvers((viewName, locale) -> webApplicationContext.getBean(ThymeleafViewResolver.class)
                        .resolveViewName(viewName, locale))
                .apply(springSecurity(webApplicationContext.getBean(FilterChainProxy.class)))
                .build();
    }

    @Test
    void anonymousRootRendersWithoutCreatingASessionOrCookie() throws Exception {
        SecurityService securityService = mock(SecurityService.class);
        when(securityService.getTitle()).thenReturn("test-provider");
        when(securityService.getLoginUrl()).thenReturn("/login/test-provider");
        securityServices.add(securityService);
        for (int attempt = 0; attempt < 3; attempt++) {
            MvcResult result = mockMvc.perform(get("/"))
                    .andExpect(status().isOk()).andExpect(view().name("signin"))
                    .andExpect(header().doesNotExist("Set-Cookie")).andReturn();
            assertThat(result.getRequest().getSession(false)).isNull();
            assertThat(result.getResponse().getContentAsString())
                    .contains("es-id-signin-title", "/login/test-provider").doesNotContain("name=\"_csrf\"");
            Element script = Jsoup.parse(result.getResponse().getContentAsString())
                    .selectFirst("script#es-i18n-messages");
            assertThat(script).isNotNull();
            assertThat(script.attr("nonce")).isNotBlank();
            assertThat(CspNonce.get(result.getRequest())).isEqualTo(script.attr("nonce"));
            assertThat(script.data()).contains("disconnected-test").doesNotContain("Object.freeze(null)");
        }
    }

    @Test
    void existingLoginErrorAndSavedDestinationArePreserved() throws Exception {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute("errorMsg", "login-error-test");
        session.setAttribute("SPRING_SECURITY_SAVED_REQUEST", savedRequest("https://signature.test/user/signrequests"));
        MvcResult result = mockMvc.perform(get("/").session(session))
                .andExpect(status().isOk()).andExpect(model().attribute("redirect", "https://signature.test/user/signrequests"))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("login-error-test"))).andReturn();
        assertThat(result.getRequest().getSession(false)).isSameAs(session);
        assertThat(session.getAttribute("SPRING_SECURITY_SAVED_REQUEST")).isNotNull();
    }

    @Test
    void singleCasProviderKeepsSavedDestinationRedirect() throws Exception {
        securityServices.add(mock(CasSecurityServiceImpl.class));
        MockHttpSession session = new MockHttpSession();
        session.setAttribute("SPRING_SECURITY_SAVED_REQUEST", savedRequest("https://signature.test/user/signrequests"));
        mockMvc.perform(get("/").session(session)).andExpect(status().isFound())
                .andExpect(redirectedUrl("/login/casentry?redirect=https://signature.test/user/signrequests"));
    }

    @Test
    void authenticatedUserKeepsSavedDestinationRedirect() throws Exception {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute("SPRING_SECURITY_SAVED_REQUEST", savedRequest("https://signature.test/user/signrequests"));
        mockMvc.perform(get("/").session(session).with(user("test")))
                .andExpect(status().isFound()).andExpect(redirectedUrl("https://signature.test/user/signrequests"));
        mockMvc.perform(get("/").with(user("test")))
                .andExpect(status().isFound()).andExpect(redirectedUrl("/user"));
    }

    @Test
    void otherPagesStillReceiveSessionBackedCsrfTokens() throws Exception {
        MvcResult result = mockMvc.perform(get("/public/csrf-test"))
                .andExpect(status().isOk()).andReturn();
        assertThat(result.getRequest().getSession(false)).isNotNull();
        assertThat(result.getResponse().getContentAsString()).contains("name=\"_csrf\"");
    }

    @Controller
    static class CsrfProbeController {
        @GetMapping("/public/csrf-test")
        String csrf(Model model) {
            model.addAttribute("globalProperties", new GlobalProperties());
            return "fragments/layout/head :: resources";
        }
    }

    private SavedRequest savedRequest(String url) {
        SavedRequest savedRequest = mock(SavedRequest.class);
        when(savedRequest.getRedirectUrl()).thenReturn(url);
        return savedRequest;
    }

    @Configuration
    @Import(WebSecurityAuthorizationTest.TestConfiguration.class)
    static class TestConfiguration {
        @Bean
        ThymeleafViewResolver thymeleafViewResolver(WebApplicationContext webApplicationContext) {
            SpringResourceTemplateResolver resolver = new SpringResourceTemplateResolver();
            resolver.setApplicationContext(webApplicationContext);
            resolver.setPrefix("classpath:/templates/");
            resolver.setSuffix(".html");
            resolver.setCharacterEncoding("UTF-8");
            SpringTemplateEngine engine = new SpringTemplateEngine();
            engine.setTemplateResolver(resolver);
            engine.addDialect(new LayoutDialect());
            engine.addDialect(new SpringSecurityDialect());
            ThymeleafViewResolver viewResolver = new ThymeleafViewResolver();
            viewResolver.setTemplateEngine(engine);
            viewResolver.setCharacterEncoding("UTF-8");
            return viewResolver;
        }
    }
}
