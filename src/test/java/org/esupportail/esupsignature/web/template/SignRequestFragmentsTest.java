package org.esupportail.esupsignature.web.template;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.dto.page.user.signbook.SignBookLightDto;
import org.esupportail.esupsignature.dto.page.user.signrequest.AttachmentValidationStateDto;
import org.esupportail.esupsignature.dto.page.user.signrequest.ShowSignRequestDto;
import org.esupportail.esupsignature.dto.page.user.signrequest.SignRequestFullDto;
import org.esupportail.esupsignature.dto.projection.jpa.AttachmentProjectionDto;
import org.esupportail.esupsignature.dto.ui.global.UiGlobalPropertiesDto;
import org.esupportail.esupsignature.entity.Comment;
import org.esupportail.esupsignature.entity.SignRequest;
import org.esupportail.esupsignature.entity.User;
import org.esupportail.esupsignature.entity.enums.ArchiveStatus;
import org.esupportail.esupsignature.entity.enums.ExternalAuth;
import org.esupportail.esupsignature.entity.enums.SignRequestStatus;
import org.esupportail.esupsignature.entity.enums.SignType;
import org.esupportail.esupsignature.entity.enums.UserType;
import org.esupportail.esupsignature.service.*;
import org.esupportail.esupsignature.service.security.PreAuthorizeService;
import org.esupportail.esupsignature.service.security.otp.OtpService;
import org.esupportail.esupsignature.service.ui.UiFetchSignRequestService;
import org.esupportail.esupsignature.service.utils.sign.MobileSignTokenService;
import org.esupportail.esupsignature.web.controller.UserAndOtpSignRequestController;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.web.csrf.DefaultCsrfToken;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;
import org.thymeleaf.context.Context;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import static org.esupportail.esupsignature.web.template.RgaaLotOneTestSupport.translatedMessage;

class SignRequestFragmentsTest {
    private final SignRequestService requests = mock(SignRequestService.class);
    private final CommentService comments = mock(CommentService.class);
    private final SpringTemplateEngine engine = new SpringTemplateEngine();
    private UserAndOtpSignRequestController controller;

    @BeforeEach
    void setup() {
        LocaleContextHolder.setLocale(Locale.FRENCH);
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        engine.setTemplateResolver(resolver);
        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("i18n/messages");
        messages.setDefaultEncoding("UTF-8");
        messages.setFallbackToSystemLocale(false);
        engine.setTemplateEngineMessageSource(messages);
        controller = new UserAndOtpSignRequestController(requests, comments, mock(UserService.class),
                mock(GlobalProperties.class), mock(SignBookService.class), mock(UiFetchSignRequestService.class),
                mock(PreAuthorizeService.class), mock(MobileSignTokenService.class), mock(DataService.class), new ObjectMapper(), engine, mock(SignRequestCommentNotificationService.class));
    }

    @AfterEach
    void cleanup() {
        LocaleContextHolder.resetLocaleContext();
    }

    @Test
    void replayButtonIsVisibleOnlyForAuthorizedPendingRequestsInPendingBooks() {
        ShowSignRequestDto show = new ShowSignRequestDto();
        show.setCanReplayNotif(true);
        SignBookLightDto book = new SignBookLightDto();
        book.setStatus(SignRequestStatus.pending);
        show.setSignBookLight(book);
        ShowSignRequestDto.SignRequestLightDto request = new ShowSignRequestDto.SignRequestLightDto();
        Context context = new Context(Locale.FRENCH, Map.of("showSignRequest", show, "signRequestLight", request));
        String template = "user/signrequests/includes/show-sections";
        Set<String> selector = Set.of("#es-replay-notif");

        for (SignRequestStatus status : SignRequestStatus.values()) {
            request.setStatus(status);
            String html = engine.process(template, selector, context);
            assertEquals(status == SignRequestStatus.pending, html.contains("id=\"es-replay-notif\""), status.name());
        }

        request.setStatus(SignRequestStatus.pending);
        book.setStatus(SignRequestStatus.completed);
        assertFalse(engine.process(template, selector, context).contains("id=\"es-replay-notif\""));

        book.setStatus(SignRequestStatus.pending);
        show.setCanReplayNotif(false);
        assertFalse(engine.process(template, selector, context).contains("id=\"es-replay-notif\""));
    }

    @Test
    void replayModalExplainsInternalDelayAndAllowsExternalRecipients() {
        ShowSignRequestDto show = new ShowSignRequestDto();
        show.setCanReplayNotif(true);
        SignBookLightDto book = new SignBookLightDto();
        book.setId(7L);
        book.setStatus(SignRequestStatus.pending);
        show.setSignBookLight(book);
        ShowSignRequestDto.SignRequestLightDto request = new ShowSignRequestDto.SignRequestLightDto();
        request.setId(42L);
        request.setStatus(SignRequestStatus.pending);
        SignRequestFullDto full = new SignRequestFullDto();
        full.setCurrentStepNumber(1);
        ShowSignRequestDto.StepDto step = new ShowSignRequestDto.StepDto();
        ShowSignRequestDto.StepUserDto internal = new ShowSignRequestDto.StepUserDto();
        internal.setEmail("internal@example.org");
        ShowSignRequestDto.StepUserDto external = new ShowSignRequestDto.StepUserDto();
        external.setId(17L);
        external.setEmail("external@example.org");
        external.setUserType(UserType.external);
        ShowSignRequestDto.StepRecipientDto internalRecipient = new ShowSignRequestDto.StepRecipientDto(1L, internal, false);
        step.setRecipients(List.of(internalRecipient));
        show.setSteps(List.of(step));
        OtpService otpService = mock(OtpService.class);
        when(otpService.externalAuthOptions(7L)).thenReturn(List.of(ExternalAuth.sms, ExternalAuth.proconnect));
        when(otpService.selectedExternalAuths(7L, 17L, true)).thenReturn(List.of("sms"));
        Context context = new Context(Locale.FRENCH, Map.of("showSignRequest", show, "signRequestLight", request,
                "signRequestFull", full, "_csrf", new DefaultCsrfToken("X-CSRF-TOKEN", "_csrf", "token"),
                "enableSms", "EMAIL", "otpService", otpService,
                "globalProperties", UiGlobalPropertiesDto.fromGlobalProperties(new GlobalProperties())));
        String template = "user/signrequests/includes/modals/replay-notif-modal";

        String html = engine.process(template, context);
        assertTrue(html.contains("délai de 24 h"));
        assertFalse(html.contains("es-replay-notif-confirm"));

        step.setRecipients(List.of(internalRecipient, new ShowSignRequestDto.StepRecipientDto(2L, external, false)));
        html = engine.process(template, context);
        assertTrue(html.contains("délai de 24 h"));
        assertTrue(html.contains("id=\"es-resend-otp-methods-2\""));
        assertTrue(html.contains("value=\"sms\" selected=\"selected\""));
        assertTrue(html.contains("/user/signrequests/send-otp/7/17"));
        assertTrue(html.contains("form=\"es-replay-notif-external-2\""));
        assertFalse(html.contains("es-replay-notif-external border"));
        assertFalse(html.contains("es-replay-notif-confirm"));

        show.setInternalReplayAvailable(true);
        html = engine.process(template, context);
        String footer = html.substring(html.indexOf("id=\"es-replay-notif-footer\""));
        assertTrue(footer.contains("id=\"es-replay-notif-confirm\""));
        assertTrue(footer.contains("form=\"es-replay-notif-internal\""));
        assertTrue(html.contains("name=\"internalOnly\" value=\"true\""));

        show.setReplayParticipant(true);
        html = engine.process(template, context);
        assertTrue(html.contains("id=\"es-replay-notif-participant-warning\""));
        assertTrue(html.contains("id=\"es-replay-notif-confirm\""));
        show.setSelfReplayBlocked(true);
        show.setInternalReplayAvailable(false);
        html = engine.process(template, context);
        assertTrue(html.contains("id=\"es-replay-notif-self-blocked\""));
        assertFalse(html.contains("id=\"es-replay-notif-internal\""));
        assertFalse(html.contains("id=\"es-replay-notif-confirm\""));
        assertFalse(html.contains("id=\"es-replay-notif-external-2\""));

        full.setCurrentStepNumber(2);
        html = engine.process(template, context);
        assertTrue(html.contains("Aucune étape en cours"));
        assertFalse(html.contains("es-replay-notif-confirm"));
    }

    @Test
    void documentOffersANativeSignatureLinkOnlyWhenInsertionIsAvailable() {
        SignRequestFullDto full = new SignRequestFullDto();
        full.setSignable(true);
        full.setCurrentSignType(SignType.signature);
        ShowSignRequestDto.SignRequestLightDto request = new ShowSignRequestDto.SignRequestLightDto();
        SignBookLightDto book = new SignBookLightDto();
        book.setStatus(SignRequestStatus.pending);
        ShowSignRequestDto show = new ShowSignRequestDto();
        show.setSignBookLight(book);
        Context context = new Context(Locale.FRENCH);
        context.setVariable("showSignRequest", show);
        context.setVariable("signRequestFull", full);
        context.setVariable("signRequestLight", request);
        context.setVariable("currentUri", "/user/signrequests/42?view=document");
        for (SignRequestStatus status : List.of(SignRequestStatus.pending, SignRequestStatus.refused, SignRequestStatus.expired)) {
            request.setStatus(status);
            String html = engine.process("user/signrequests/includes/workspace", Set.of("#es-id-document-signature-link"), context);
            assertEquals(status == SignRequestStatus.pending, html.contains(translatedMessage("signatureKeyboard.continueToSignature")));
            if (status == SignRequestStatus.pending) {
                assertTrue(html.contains("/user/signrequests/42?view=document#es-id-add-sign-button"));
            }
        }
        request.setStatus(SignRequestStatus.pending);
        book.setStatus(SignRequestStatus.expired);
        assertFalse(engine.process("user/signrequests/includes/workspace", Set.of("#es-id-document-signature-link"), context).contains("<a"));
        book.setStatus(SignRequestStatus.pending);
        full.setCurrentSignType(SignType.hiddenVisa);
        assertFalse(engine.process("user/signrequests/includes/workspace", Set.of("#es-id-document-signature-link"), context).contains("<a"));
        full.setCurrentSignType(SignType.signature);
        full.setSignable(false);
        assertFalse(engine.process("user/signrequests/includes/workspace", Set.of("#es-id-document-signature-link"), context).contains("<a"));
    }

    @Test
    void initialPdfLoaderIsVisibleOnlyForDocumentsThatCanBeRendered() {
        ShowSignRequestDto showSignRequest = new ShowSignRequestDto();
        showSignRequest.setToSignDocumentContentType("application/pdf");
        SignBookLightDto signBook = new SignBookLightDto();
        showSignRequest.setSignBookLight(signBook);
        Context context = new Context(Locale.FRENCH);
        context.setVariable("showSignRequest", showSignRequest);
        for (ArchiveStatus archiveStatus : ArchiveStatus.values()) {
            signBook.setArchiveStatus(archiveStatus);
            String html = engine.process("user/signrequests/includes/workspace", Set.of("#es-id-pdf-progress-bar"), context);
            assertEquals(archiveStatus != ArchiveStatus.cleaned, html.contains("es-progress-visible"));
            assertTrue(html.contains("aria-hidden=\"true\""));
            assertFalse(html.contains("aria-live"));
        }
    }

    @Test
    void pdfLoadingStatusRendersLocalizedLifecycleMessages() {
        String html = engine.process("user/signrequests/includes/workspace", Set.of("#es-id-pdf-loading-status"), new Context(Locale.FRENCH));
        assertTrue(html.contains("role=\"status\""));
        assertTrue(html.contains("data-loading=\"Chargement du document…\""));
        assertTrue(html.contains("data-complete=\"Document prêt à être consulté.\""));
        assertTrue(html.contains("data-page=\"Chargement de la page {0}/{1}\""));
        assertFalse(html.contains("th:attr"));
    }

    @Test
    void postitResponseEscapesUserContentAndOnlyOffersEditingToItsAuthor() throws Exception {
        User author = user("author");
        Comment comment = new Comment();
        comment.setId(20L);
        comment.setCreateBy(author);
        comment.setCreateDate(new Date(0));
        comment.setText("<img src=x onerror=alert(1)>");
        when(requests.addComment(anyLong(), anyString(), isNull(), isNull(), isNull(), isNull(), isNull(), anyString(), isNull(), anyString(), anyString(), anyBoolean())).thenReturn(20L);
        when(comments.getById(20L)).thenReturn(comment);
        String editable = (String) body(controller.postit("author", "author", 10L, comment.getText(), "yellow", false, new ExtendedModelMap(), request("/user/signrequests/postit/10"))).get("postitHtml");
        assertTrue(editable.contains("&lt;img"));
        assertFalse(editable.contains("<img"));
        assertTrue(editable.contains("es-id-postit-editor-20"));
        assertTrue(editable.contains("data-es-postit-id=\"20\""));
        String readOnly = (String) body(controller.postit("viewer", "viewer", 10L, comment.getText(), "yellow", false, new ExtendedModelMap(), request("/user/signrequests/postit/10"))).get("postitHtml");
        assertFalse(readOnly.contains("postit-save-ajax"));
        assertFalse(readOnly.contains("postit-delete-ajax"));
    }

    @Test
    void attachmentResponseUsesOtpRoutesAndCsrfAndPreservesRemovalRules() throws Exception {
        when(requests.canAddAttachment(10L, "recipient")).thenReturn(true);
        AttachmentProjectionDto attachment = mock(AttachmentProjectionDto.class);
        when(attachment.getId()).thenReturn(20L);
        when(attachment.getFileName()).thenReturn("<img>.pdf");
        when(attachment.getCreateByEppn()).thenReturn("recipient");
        when(attachment.getCreateByFirstname()).thenReturn("Alice");
        when(requests.getAttachmentProjections(10L)).thenReturn(List.of(), List.of(attachment));
        when(requests.getLinks(10L)).thenReturn(List.of());
        when(requests.addAttachement(isNull(), isNull(), eq(10L), eq("recipient"))).thenReturn(true);
        when(requests.getAttachmentValidationState(10L)).thenReturn(new AttachmentValidationStateDto(false, false));
        SignRequest signRequest = new SignRequest();
        signRequest.setCreateBy(user("owner"));
        signRequest.setStatus(SignRequestStatus.pending);
        when(requests.getById(10L)).thenReturn(signRequest);
        Map<?, ?> response = body(controller.addAttachement("recipient", "recipient", 10L, null, null, new RedirectAttributesModelMap(), request("/otp/signrequests/add-attachment/10")));
        String html = (String) response.get("attachmentsHtml");
        assertTrue(html.contains("&lt;img&gt;.pdf"));
        assertTrue(html.contains("/otp/signrequests/remove-attachment/10/20"));
        assertTrue(html.contains("name=\"_csrf\" value=\"test-token\""));
        when(requests.canAddAttachment(10L, "recipient")).thenReturn(false);
        when(requests.getAttachmentProjections(10L)).thenReturn(List.of(), List.of(attachment));
        String forbidden = (String) body(controller.addAttachement("recipient", "recipient", 10L, null, null, new RedirectAttributesModelMap(), request("/otp/signrequests/add-attachment/10"))).get("attachmentsHtml");
        assertFalse(forbidden.contains("js-remove-attachment-form"));
        assertTrue(forbidden.contains("js-open-attachment-preview"));
        when(requests.canAddAttachment(10L, "recipient")).thenReturn(true);
        signRequest.setStatus(SignRequestStatus.completed);
        when(requests.getAttachmentProjections(10L)).thenReturn(List.of(), List.of(attachment));
        String locked = (String) body(controller.addAttachement("recipient", "recipient", 10L, null, null, new RedirectAttributesModelMap(), request("/otp/signrequests/add-attachment/10"))).get("attachmentsHtml");
        assertFalse(locked.contains("js-remove-attachment-form"));
    }

    @Test
    void deletingALinkRendersNewIndexesAndPreservesCsrf() {
        when(requests.canAddAttachment(10L, "owner")).thenReturn(true);
        when(requests.getLinks(10L)).thenReturn(List.of("https://example.org/?q=<test>"));
        when(requests.getAttachmentValidationState(10L)).thenReturn(new AttachmentValidationStateDto(false, true));
        String html = (String) body(controller.removeLink("owner", "owner", 10L, 1, new RedirectAttributesModelMap(), request("/user/signrequests/remove-link/10/1"))).get("linksHtml");
        assertTrue(html.contains("/user/signrequests/remove-link/10/0"));
        assertTrue(html.contains("&lt;test&gt;"));
        assertTrue(html.contains("test-token"));
        when(requests.canAddAttachment(10L, "owner")).thenReturn(false);
        String forbidden = (String) body(controller.removeLink("owner", "owner", 10L, 1, new RedirectAttributesModelMap(), request("/user/signrequests/remove-link/10/1"))).get("linksHtml");
        assertFalse(forbidden.contains("js-remove-link-form"));
        assertTrue(forbidden.contains("https://example.org/"));
    }

    @Test
    void sharedStatusPreservesDeletedAndRefusedTooltips() {
        Context context = new Context(Locale.FRENCH);
        context.setVariable("signBookLight", Map.of("status", "completed", "deleted", true));
        String deleted = engine.process("fragments/signbooks/status", Set.of("status"), context);
        assertTrue(deleted.contains("Avant suppression : Terminé"), deleted);
        assertTrue(deleted.contains("bg-danger text-white"));
        context.setVariable("signBookLight", Map.of("status", "refused", "deleted", false));
        context.setVariable("refusedCommentTitle", "Refus <explication>");
        String refused = engine.process("fragments/signbooks/status", Set.of("status"), context);
        assertTrue(refused.contains("title=\"Refus &lt;explication&gt;\""));
        assertTrue(refused.contains("fi-rr-cross-circle"));
    }

    private User user(String eppn) {
        User user = new User();
        user.setEppn(eppn);
        user.setFirstname("Alice");
        user.setName("<Test>");
        return user;
    }

    private MockHttpServletRequest request(String path) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRequestURI(path);
        request.addHeader("X-Requested-With", "XMLHttpRequest");
        request.setAttribute("_csrf", new DefaultCsrfToken("X-CSRF-TOKEN", "_csrf", "test-token"));
        return request;
    }

    private Map<?, ?> body(Object response) {
        ResponseEntity<?> entity = (ResponseEntity<?>) response;
        assertEquals(200, entity.getStatusCode().value());
        return (Map<?, ?>) entity.getBody();
    }
}
