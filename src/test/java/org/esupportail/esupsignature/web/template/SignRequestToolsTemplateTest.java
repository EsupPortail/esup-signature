package org.esupportail.esupsignature.web.template;

import org.esupportail.esupsignature.dto.page.user.signbook.SignBookLightDto;
import org.esupportail.esupsignature.dto.page.user.signbook.ResumeStepDto;
import org.esupportail.esupsignature.dto.page.user.signrequest.ShowSignRequestDto;
import org.esupportail.esupsignature.dto.page.user.signrequest.SignRequestFullDto;
import org.esupportail.esupsignature.entity.User;
import org.esupportail.esupsignature.entity.enums.SignRequestStatus;
import org.esupportail.esupsignature.entity.enums.UserType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletContext;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import org.thymeleaf.context.WebContext;
import org.thymeleaf.extras.springsecurity6.dialect.SpringSecurityDialect;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.spring6.expression.ThymeleafEvaluationContext;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;
import org.thymeleaf.web.servlet.JakartaServletWebApplication;

import java.util.Set;
import java.util.Locale;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.esupportail.esupsignature.web.template.RgaaLotOneTestSupport.translatedMessage;

class SignRequestToolsTemplateTest {

    @TestConfiguration
    @EnableWebSecurity
    static class SecurityConfiguration {
    }

    private AnnotationConfigWebApplicationContext applicationContext;
    private MockServletContext servletContext;

    @BeforeEach
    void setup() {
        servletContext = new MockServletContext();
        applicationContext = new AnnotationConfigWebApplicationContext();
        applicationContext.setServletContext(servletContext);
        applicationContext.register(SecurityConfiguration.class);
        applicationContext.refresh();
        applicationContext.getBeanFactory().registerSingleton("preAuthorizeService",
                org.mockito.Mockito.mock(org.esupportail.esupsignature.service.security.PreAuthorizeService.class));
        servletContext.setAttribute(WebApplicationContext.ROOT_WEB_APPLICATION_CONTEXT_ATTRIBUTE, applicationContext);
    }

    @AfterEach
    void cleanup() {
        SecurityContextHolder.clearContext();
        if (applicationContext != null) {
            applicationContext.close();
        }
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"ROLE_OTP", "ROLE_OTP_VIEWER"})
    void otpDownloadKeepsNavigationDownloadsAndProofReport(String role) {
        org.jsoup.nodes.Document html = org.jsoup.Jsoup.parse(renderOtpDownload(role, 42L));
        assertThat(html.select("a[href='otp/signrequests/43']")).isNotEmpty();
        assertThat(html.select("a[href='/ws-secure/global/get-last-file/42']")).isNotEmpty();
        assertThat(html.select("a[href='/ws-secure/global/get-last-files/7']")).isNotEmpty();
        assertThat(html.select("a[href='/ws-secure/global/get-last-file-report/42']")).isNotEmpty();
        assertThat(html.select("#es-id-infos-btn, #es-id-forward-btn, #es-id-add-spot-button")).isEmpty();
        assertThat(html.select("a[href='/public/control/document-token-42']")).isNotEmpty();
        assertThat(html.select("a[href^='/user/validation/document/']")).isEmpty();
        if ("ROLE_OTP_VIEWER".equals(role)) {
            assertThat(html.select("#es-id-help-start-button")).isEmpty();
        } else {
            assertThat(html.select("#es-id-help-start-button")).hasSize(1);
        }
        assertThat(html.selectFirst("#es-id-details-validation-link").attr("href"))
                .isEqualTo("/public/control/document-token-42");
    }

    @Test
    void internalSessionsKeepTheFullValidationPage() {
        org.jsoup.nodes.Document html = org.jsoup.Jsoup.parse(renderOtpDownload("ROLE_USER", 42L));
        assertThat(html.select("a[href='/user/validation/document/42']")).isNotEmpty();
        assertThat(html.select("a[href^='/public/control/']")).isEmpty();
        assertThat(html.selectFirst("#es-id-details-validation-link").attr("href"))
                .isEqualTo("/user/validation/document/42");
    }

    @Test
    void completedRequestIdentifiesAUserWhoSigned() {
        assertThat(render(true))
                .contains(translatedMessage("signRequestTools.signedByCurrentUser"))
                .doesNotContain(translatedMessage("signRequestTools.fullySigned"));
    }

    @Test
    void completedRequestUsesNeutralLabelForAUserWhoDidNotSign() {
        assertThat(render(false))
                .contains(translatedMessage("signRequestTools.fullySigned"))
                .doesNotContain(translatedMessage("signRequestTools.signedByCurrentUser"));
    }

    @Test
    void expiredRequestUsesExpirationLabelAndRefusalTools() {
        assertThat(render(false, SignRequestStatus.expired))
                .contains(translatedMessage("signRequestTools.expiredSignature"))
                .doesNotContain(translatedMessage("signRequestTools.fullySigned"), "downloadSignedDocument");
    }

    @Test
    void expiredRequestHidesSpotAdditionEvenForManager() {
        assertThat(render(false, SignRequestStatus.expired)).doesNotContain("id=\"es-id-add-spot-button\"");
    }

    @ParameterizedTest
    @EnumSource(value = SignRequestStatus.class, names = {"pending", "signed", "completed", "exported", "archived", "cleaned"})
    void expiredParentUsesRefusalAppearanceRegardlessOfDocumentStatus(SignRequestStatus status) {
        String expired = render(true, status, SignRequestStatus.expired);
        String refused = render(true, status, SignRequestStatus.refused);
        assertThat(expired).contains(translatedMessage("signRequestTools.expiredSignature"), "text-danger-emphasis")
                .doesNotContain("es-tools-completed-status", "text-success-emphasis", "es-tools-download", "pendingSignature", "es-id-signing-toolbar");
        assertThat(expired.replace(translatedMessage("signRequestTools.expiredSignature"), translatedMessage("signRequestTools.refusedSignature"))).isEqualTo(refused);
    }

    @Test
    void expiredRequestOffersResumeAsAPrimaryToolbarAction() {
        String html = render(false, SignRequestStatus.expired, SignRequestStatus.expired, true);
        assertThat(html).contains("id=\"es-id-nav-tools-actions\"", "id=\"es-id-resume-signbook-button\"",
                "btn btn-primary px-4 fw-bold", "Reprendre à une étape", "data-bs-target=\"#es-id-resume-signbook-modal\"");
        assertThat(html).containsPattern("(?s)id=\"es-id-nav-tools-actions\"[^>]*>\\s*<button[^>]*id=\"es-id-resume-signbook-button\"");
    }

    @Test
    void emailActionRespectsTheGlobalEnableFlag() {
        assertThat(render(false)).contains("id=\"es-transmit-email-button\"");
        assertThat(render(false, SignRequestStatus.completed, SignRequestStatus.completed, false, false))
                .doesNotContain("id=\"es-transmit-email-button\"");
    }

    @Test
    void pureObserverCanUnsubscribe() {
        assertThat(render(false, SignRequestStatus.completed, SignRequestStatus.completed, false, false, "ROLE_USER", null, true))
                .contains("id=\"es-id-unsubscribe\"", "Ne plus suivre cette demande", "method=\"post\"", "/user/signrequests/42/unsubscribe");
        assertThat(render(false)).doesNotContain("id=\"es-id-unsubscribe\"");
    }

    @Test
    void unsubscribeIsPlacedAfterTheUnchangedCommentTools() {
        org.jsoup.nodes.Document document = org.jsoup.Jsoup.parse(render(false, SignRequestStatus.pending,
                SignRequestStatus.pending, false, false, "ROLE_USER", null, true));
        org.jsoup.nodes.Element tools = document.getElementById("es-id-comments-tools");
        assertThat(tools).isNotNull();
        assertThat(tools.getElementById("es-id-comment-tools-buttons")).isNotNull();
        assertThat(tools.nextElementSibling().id()).isEqualTo("es-id-unsubscribe-form");
        assertThat(tools.getElementById("es-id-unsubscribe")).isNull();
    }

    @Test
    void otpObserverWithEditRightsSeesAnnotationTools() {
        String html = render(false, SignRequestStatus.pending, SignRequestStatus.pending,
                false, false, "ROLE_OTP_VIEWER", 42L);
        assertThat(html).contains("id=\"es-id-comments-tools\"", "id=\"es-id-add-comment-button\"");
    }

    private String render(boolean currentUserAsSigned) {
        return render(currentUserAsSigned, SignRequestStatus.completed);
    }

    private String render(boolean currentUserAsSigned, SignRequestStatus status) {
        return render(currentUserAsSigned, status, status);
    }

    private String render(boolean currentUserAsSigned, SignRequestStatus status, SignRequestStatus parentStatus) {
        return render(currentUserAsSigned, status, parentStatus, false);
    }

    private String render(boolean currentUserAsSigned, SignRequestStatus status, SignRequestStatus parentStatus, boolean resumeAllowed) {
        return render(currentUserAsSigned, status, parentStatus, resumeAllowed, true);
    }

    private String render(boolean currentUserAsSigned, SignRequestStatus status, SignRequestStatus parentStatus, boolean resumeAllowed, boolean enableSendByEmail) {
        return render(currentUserAsSigned, status, parentStatus, resumeAllowed, enableSendByEmail, "ROLE_USER", null);
    }

    String renderOtpDownload(String role, Long documentId) {
        return render(false, SignRequestStatus.completed, SignRequestStatus.completed, false, false, role, documentId);
    }

    private String render(boolean currentUserAsSigned, SignRequestStatus status, SignRequestStatus parentStatus,
                          boolean resumeAllowed, boolean enableSendByEmail, String role, Long documentId) {
        return render(currentUserAsSigned, status, parentStatus, resumeAllowed, enableSendByEmail, role, documentId, false);
    }

    private String render(boolean currentUserAsSigned, SignRequestStatus status, SignRequestStatus parentStatus,
                          boolean resumeAllowed, boolean enableSendByEmail, String role, Long documentId, boolean unsubscribeAllowed) {
        ShowSignRequestDto.SignRequestLightDto signRequest = new ShowSignRequestDto.SignRequestLightDto();
        signRequest.setId(42L);
        signRequest.setStatus(status);
        signRequest.setDeleted(false);
        signRequest.setLinks(List.of());
        signRequest.setCreateBy(new ShowSignRequestDto.SignRequestUserDto());
        if (documentId != null) {
            signRequest.setId(documentId);
        }
        signRequest.setToken("document-token-" + signRequest.getId());

        SignBookLightDto signBook = new SignBookLightDto();
        signBook.setId(7L);
        signBook.setStatus(parentStatus);
        signBook.setEditable(false);

        SignRequestFullDto signRequestFull = new SignRequestFullDto();
        signRequestFull.setSignable(false);
        signRequestFull.setEditable("ROLE_OTP_VIEWER".equals(role) && status == SignRequestStatus.pending);
        signRequestFull.setUpdateAllowed(false);
        signRequestFull.setManager(status == SignRequestStatus.expired || (unsubscribeAllowed && status == SignRequestStatus.pending));
        signRequestFull.setSpotAddAllowed(false);
        signRequestFull.setNbSignRequests(1);
        if (resumeAllowed) {
            signRequestFull.setResumeSteps(List.of(new ResumeStepDto(1, "Visa", null)));
        }

        ShowSignRequestDto showSignRequest = new ShowSignRequestDto();
        showSignRequest.setSignRequestLight(signRequest);
        showSignRequest.setSignBookLight(signBook);
        showSignRequest.setSignRequestFull(signRequestFull);
        showSignRequest.setCurrentUserAsSigned(currentUserAsSigned);
        showSignRequest.setToSignDocumentContentType("application/pdf");
        showSignRequest.setUrlProfil("user");
        showSignRequest.setWorkflow(new ShowSignRequestDto.WorkflowMetaDto());
        showSignRequest.setSignRequestTabs(List.of());

        if (documentId != null) {
            showSignRequest.setUrlProfil("otp");
            showSignRequest.setViewRight(true);
            showSignRequest.getWorkflow().setAuthorizeClone(false);
            showSignRequest.setAttachments(List.of());
            showSignRequest.setLastSignedDocumentContentType("application/pdf");
            showSignRequest.getWorkflow().setDownloadAllowed(true);
            showSignRequest.getWorkflow().setExternalCanReaderAttachments(true);
            signRequestFull.setNbSignRequests(2);
            ShowSignRequestDto.SignRequestTabDto first = new ShowSignRequestDto.SignRequestTabDto();
            first.setId(42L);
            first.setTitle("Document A");
            first.setStatus(SignRequestStatus.completed);
            ShowSignRequestDto.SignRequestTabDto second = new ShowSignRequestDto.SignRequestTabDto();
            second.setId(43L);
            second.setTitle("Document B");
            second.setStatus(SignRequestStatus.completed);
            showSignRequest.setSignRequestTabs(List.of(first, second));
        }

        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.setTemplateResolver(resolver);
        engine.addDialect(new SpringSecurityDialect());
        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("i18n/messages");
        messages.setDefaultEncoding("UTF-8");
        messages.setFallbackToSystemLocale(false);
        engine.setTemplateEngineMessageSource(messages);

        UsernamePasswordAuthenticationToken authentication = new UsernamePasswordAuthenticationToken(
                "template-test", null, List.of(new SimpleGrantedAuthority(role)));
        SecurityContextHolder.getContext().setAuthentication(authentication);
        MockHttpServletRequest servletRequest = new MockHttpServletRequest(servletContext);
        servletRequest.setUserPrincipal(authentication);
        WebContext context = new WebContext(JakartaServletWebApplication.buildApplication(servletContext)
                .buildExchange(servletRequest, new MockHttpServletResponse()), Locale.FRENCH);
        context.setVariable(ThymeleafEvaluationContext.THYMELEAF_EVALUATION_CONTEXT_CONTEXT_VARIABLE_NAME,
                new ThymeleafEvaluationContext(applicationContext, null));
        User user = new User();
        user.setUserType(UserType.ldap);
        if (documentId != null && !"ROLE_USER".equals(role)) {
            user.setUserType(UserType.external);
        }
        context.setVariable("unsubscribeAllowed", unsubscribeAllowed);
        context.setVariable("user", user);
        context.setVariable("showSignRequest", showSignRequest);
        context.setVariable("signRequestLight", signRequest);
        context.setVariable("signRequestFull", signRequestFull);
        org.esupportail.esupsignature.config.GlobalProperties globalProperties = new org.esupportail.esupsignature.config.GlobalProperties();
        globalProperties.setEnableSendByEmail(enableSendByEmail);
        globalProperties.setHideSendSignRequest(false);
        context.setVariable("globalProperties", org.esupportail.esupsignature.dto.ui.global.UiGlobalPropertiesDto.fromGlobalProperties(globalProperties));
        String rendered = engine.process("user/signrequests/includes/tools", Set.of("tools"), context);
        if (documentId != null) {
            context.setVariable("tabsId", "es-test-document-tabs");
            rendered += engine.process("user/signrequests/includes/ws-tabs", Set.of("ws-tabs"), context);
            rendered += engine.process("user/signrequests/includes/show-sections", Set.of("sign-buttons"), context);
            rendered += engine.process("user/signrequests/includes/details", Set.of("#es-id-details-validation-link"), context);
            rendered += engine.process("fragments/widgets/help-dialog", Set.of("#es-id-help-start-button"), context);
        }
        return rendered;
    }
}
