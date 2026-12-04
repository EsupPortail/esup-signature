package org.esupportail.esupsignature.web.template;

import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.entity.Otp;
import org.esupportail.esupsignature.entity.SignBook;
import org.esupportail.esupsignature.entity.User;
import org.esupportail.esupsignature.entity.enums.ExternalAuth;
import org.esupportail.esupsignature.entity.enums.SignRequestStatus;
import org.esupportail.esupsignature.service.SignBookService;
import org.esupportail.esupsignature.service.UserService;
import org.esupportail.esupsignature.service.security.otp.OtpService;
import org.esupportail.esupsignature.web.controller.otp.OtpAccessController;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.esupportail.esupsignature.service.security.OidcOtpSecurityService;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletContext;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;
import org.thymeleaf.context.WebContext;
import org.thymeleaf.extras.springsecurity6.dialect.SpringSecurityDialect;
import org.thymeleaf.spring6.SpringTemplateEngine;
import nz.net.ultraq.thymeleaf.layoutdialect.LayoutDialect;
import org.thymeleaf.spring6.expression.ThymeleafEvaluationContext;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;
import org.thymeleaf.web.servlet.JakartaServletWebApplication;

import java.util.List;
import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;
import static org.esupportail.esupsignature.web.template.RgaaLotOneTestSupport.translatedMessage;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class OtpSigninTemplateTest {

    @Configuration
    @EnableWebSecurity
    static class SecurityConfiguration {
    }


    @AfterEach
    void clearAuthentication() {
        SecurityContextHolder.clearContext();
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void rendersOnlyAllowedMethodsAndKeepsRequestAnonymous(boolean pin) {
        GlobalProperties properties = new GlobalProperties();
        properties.setSmsRequired(false);
        OtpService otpService = mock(OtpService.class);
        SignBookService signBookService = mock(SignBookService.class);
        User user = new User();
        user.setFirstname("Firstname");
        user.setName("Name");
        user.setEmail("external@example.org");
        SignBook signBook = new SignBook();
        signBook.setStatus(SignRequestStatus.pending);
        signBook.setSubject("Document");
        signBook.setCreateBy(user);
        Otp otp = new Otp();
        otp.setUser(user);
        otp.setSignBook(signBook);
        when(otpService.getAndCheckOtpFromDatabase("link")).thenReturn(otp);
        when(otpService.getDeliveryChannel(otp)).thenReturn("EMAIL");
        List<OidcOtpSecurityService> providers = List.of();
        ClientRegistrationRepository registrations = mock(ClientRegistrationRepository.class);
        if (pin) {
            when(signBookService.getExternalAuths(otp, List.of())).thenReturn(List.of(ExternalAuth.sms));
        } else {
            OidcOtpSecurityService provider = mock(OidcOtpSecurityService.class);
            when(provider.getCode()).thenReturn("franceconnect");
            when(provider.getExternalAuth()).thenReturn(ExternalAuth.franceconnect);
            when(provider.getTitle()).thenReturn("FranceConnect");
            when(registrations.findByRegistrationId("franceconnect")).thenReturn(mock(ClientRegistration.class));
            providers = List.of(provider);
            otp.setAllowedExternalAuths("franceconnect");
            when(signBookService.getExternalAuths(otp, providers)).thenReturn(List.of(ExternalAuth.franceconnect));
        }
        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("i18n/messages");
        messages.setDefaultEncoding("UTF-8");
        messages.setFallbackToSystemLocale(false);
        OtpAccessController controller = new OtpAccessController(properties, otpService, signBookService,
                mock(UserService.class), List.copyOf(providers), registrations, messages);
        MockServletContext servletContext = new MockServletContext();
        MockHttpServletRequest request = new MockHttpServletRequest(servletContext);
        ExtendedModelMap model = new ExtendedModelMap();
        String view = controller.signin("link", model, request, new RedirectAttributesModelMap());

        try (AnnotationConfigWebApplicationContext applicationContext = new AnnotationConfigWebApplicationContext()) {
            applicationContext.setServletContext(servletContext);
            applicationContext.register(SecurityConfiguration.class);
            applicationContext.refresh();
            servletContext.setAttribute(WebApplicationContext.ROOT_WEB_APPLICATION_CONTEXT_ATTRIBUTE, applicationContext);
            ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
            resolver.setPrefix("templates/");
            resolver.setSuffix(".html");
            SpringTemplateEngine engine = new SpringTemplateEngine();
            engine.addDialect(new LayoutDialect());
            engine.setTemplateResolver(resolver);
            engine.setTemplateEngineMessageSource(messages);
            engine.addDialect(new SpringSecurityDialect());
            WebContext context = new WebContext(JakartaServletWebApplication.buildApplication(servletContext)
                    .buildExchange(request, new MockHttpServletResponse()), Locale.FRENCH, model);
            context.setVariable(ThymeleafEvaluationContext.THYMELEAF_EVALUATION_CONTEXT_CONTEXT_VARIABLE_NAME,
                    new ThymeleafEvaluationContext(applicationContext, null));

            String html = engine.process(view, context);

            assertThat(SecurityContextHolder.getContext().getAuthentication()).isInstanceOf(AnonymousAuthenticationToken.class);
            assertThat(html).doesNotContain("link-disconnect2");
            if (pin) {
                org.jsoup.nodes.Document document = org.jsoup.Jsoup.parse(html);
                assertThat(document.getElementById("es-id-otp-prefix").text()).isEqualTo("000 -");
                assertThat(document.getElementById("es-id-otp-prefix").hasClass("invisible")).isTrue();
                assertThat(document.getElementById("es-id-otp-prefix-help").text()).isEqualTo(translatedMessage("otp.pin.prefixHelp"));
                assertThat(document.getElementById("es-id-otp-prefix").parent())
                        .isEqualTo(document.getElementById("es-id-otp-password").parent());
                assertThat(document.getElementById("es-id-otp-password").attr("maxlength")).isEqualTo("6");
                assertThat(html).contains("es-id-otp-send-code", "es-id-otp-password").doesNotContain("es-id-otp-provider-franceconnect");
            } else {
                assertThat(html).contains("es-id-otp-provider-franceconnect", "/oauth2/authorization/franceconnect?otp=link")
                        .doesNotContain("es-id-otp-send-code", "es-id-otp-password", "es-id-otp-separator");
            }
        }
    }
}
