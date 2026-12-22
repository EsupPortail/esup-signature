package org.esupportail.esupsignature.web.template;

import org.esupportail.esupsignature.dto.page.user.signbook.SignBookLightDto;
import org.esupportail.esupsignature.dto.page.user.signrequest.ShowSignRequestDto;
import org.esupportail.esupsignature.dto.page.user.signrequest.SignRequestFullDto;
import org.esupportail.esupsignature.entity.enums.ActionType;
import org.esupportail.esupsignature.entity.enums.SignRequestStatus;
import org.esupportail.esupsignature.entity.enums.SignType;
import org.esupportail.esupsignature.entity.enums.SignLevel;
import org.esupportail.esupsignature.entity.enums.UserType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletContext;
import org.thymeleaf.context.WebContext;
import org.thymeleaf.web.servlet.JakartaServletWebApplication;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class ExpiredStepsTemplateTest {

    @ParameterizedTest
    @CsvSource({"stepscard,expired,3", "stepscard,signed,2", "stepscard-light,expired,3", "stepscard-light,signed,2"})
    void onlyActuallySignedStepsAreGreenInAnExpiredBook(String template, SignRequestStatus requestStatus, int currentStep) {
        String html = render(template, requestStatus, currentStep, SignRequestStatus.expired, false);
        assertThat(stepClasses(html, 1)).contains("complete").doesNotContain("refused");
        assertThat(stepClasses(html, 2)).doesNotContain("complete", "active");
    }

    @ParameterizedTest
    @CsvSource({"stepscard,2", "stepscard,3", "stepscard-light,2", "stepscard-light,3"})
    void archivedDocumentKeepsTheRefusedStepRedEvenWhenTheStepPointerHasAdvanced(String template, int currentStep) {
        String html = render(template, SignRequestStatus.completed, currentStep, SignRequestStatus.refused, false);
        assertThat(stepClasses(html, 1)).contains("complete").doesNotContain("refused");
        assertThat(stepClasses(html, 2)).contains("refused").doesNotContain("complete", "active");
        Matcher icons = Pattern.compile("(?s)<div class=\"es-step-vertical-icon\">(.*?)</div>").matcher(html);
        assertThat(icons.find()).isTrue();
        assertThat(icons.group(1)).contains("fi-rr-check").doesNotContain("fi-rr-cross-small");
        assertThat(icons.find()).isTrue();
        assertThat(icons.group(1)).contains("fi-rr-cross-small").doesNotContain("fi-rr-check");
    }

    @Test
    void stepDeletionUsesTheStandardConfirmationModal() {
        String html = render("stepscard", SignRequestStatus.pending, 1, SignRequestStatus.pending, true);
        assertThat(html).contains("data-bs-target=\"#es-modal-warning-delete-step-0\"",
                "id=\"es-modal-warning-delete-step-0\"", "es-modal-confirmation",
                "stepsCard.deleteStepConfirm", "/user/signbooks/remove-live-step/7/0",
                "data-bs-dismiss=\"modal\"");
        assertThat(html).doesNotContain("js-confirm-submit", "data-confirm-message");
        assertThat(render("stepscard", SignRequestStatus.pending, 1, SignRequestStatus.pending, false))
                .doesNotContain("es-modal-warning-delete-step-");
    }

    @Test
    void signedStepKeepsItsCheckSeparateFromTheLevelBadges() {
        String html = render("stepscard", SignRequestStatus.signed, 2, SignRequestStatus.expired, false);
        Matcher icon = Pattern.compile("(?s)<div class=\"es-step-vertical-icon\">(.*?)</div>").matcher(html);
        assertThat(icon.find()).isTrue();
        assertThat(icon.group(1)).contains("fi fi-rr-check").doesNotContain("badge", "signlevel");
        assertThat(html).contains("class=\"visually-hidden\">", "fi-rr-attribution-pen", "fi-rr-badge-check");
    }

    @Test
    void pendingStepDisplaysBothLimitsAndAllowsEditingThem() {
        String html = render("stepscard", SignRequestStatus.pending, 1, SignRequestStatus.pending, true);
        assertThat(html).contains("fastSign.minimumLevelShort", "fastSign.maximumLevelShort", "text-bg-primary",
                "id=\"es-id-update-step-min-level-1\"", "id=\"es-id-update-step-max-level-1\"",
                "name=\"minSignLevel\"", "name=\"maxSignLevel\"", "/user/signbooks/update-recipients/7");
        assertThat(html).doesNotContain("fi-rr-angle-small-up", "fi-rr-angle-small-down");
        assertThat(html).contains("stepsCard.signedRecipientLocked", "id=\"es-resend-access-link-3\"",
                        "data-bs-target=\"#es-replay-notif-modal\"", "data-recipient-id=\"3\"")
                .doesNotContain("id=\"es-resend-access-link-1\"", "id=\"es-resend-access-link-confirm-3\"");
        Matcher recipientSelect = Pattern.compile("(?s)<select[^>]*id=\"es-id-recipients-emails-1\"[^>]*>(.*?)</select>").matcher(html);
        assertThat(recipientSelect.find()).isTrue();
        assertThat(recipientSelect.group(1)).contains("pending@example.org").doesNotContain("signer@example.org");
        assertThat(html).contains("id=\"es-id-recipients-emails-1\"", "for=\"es-id-recipients-emails-1\"",
                "id=\"es-id-recipients-emails-1-external-users\"", "id=\"es-id-recipients-emails-2-external-users\"");
        assertThat(html).contains("es-slim-select-simple es-sign-level-select", "data-html=\"&lt;span class=&quot;badge");
        assertThat(html).containsPattern("value=\"simple\"[^>]*selected=\"selected\"")
                .containsPattern("value=\"qualified\"[^>]*selected=\"selected\"");
    }

    @Test
    void onlyTheCurrentPendingStepOffersTheInternalReminderToAuthorizedUsers() {
        assertThat(render("stepscard", SignRequestStatus.pending, 1, SignRequestStatus.pending, true))
                .containsPattern("(?s)id=\"es-step-replay-internal-1\"[^>]*data-bs-target=\"#es-replay-notif-modal\"[^>]*data-internal-only=\"true\"")
                .doesNotContain("es-step-replay-internal-2");
        assertThat(render("stepscard", SignRequestStatus.pending, 1, SignRequestStatus.pending, false))
                .doesNotContain("es-step-replay-internal-");
        assertThat(render("stepscard", SignRequestStatus.pending, 1, SignRequestStatus.expired, true))
                .doesNotContain("es-step-replay-internal-");
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {true, false})
    void editingStepDisplaysItsCompletionRule(boolean allSignToComplete) {
        String html = render("stepscard", SignRequestStatus.pending, 1, SignRequestStatus.pending, true, allSignToComplete);
        assertThat(html).contains("id=\"es-id-all-sign-to-complete-div-1\"", "for=\"es-id-update-all-sign-to-complete-1\"", "fastSign.allMustSign");
        Matcher checkbox = Pattern.compile("<input[^>]*name=\"allSignToComplete\"[^>]*id=\"es-id-update-all-sign-to-complete-1\"[^>]*>").matcher(html);
        assertThat(checkbox.find()).isTrue();
        assertThat(checkbox.group().contains("checked=\"checked\"")).isEqualTo(allSignToComplete);
    }

    String render(String template, SignRequestStatus requestStatus, int currentStep, SignRequestStatus bookStatus, boolean editable) {
        return render(template, requestStatus, currentStep, bookStatus, editable, false);
    }

    String render(String template, SignRequestStatus requestStatus, int currentStep, SignRequestStatus bookStatus, boolean editable, boolean allSignToComplete) {
        ShowSignRequestDto show = mock(ShowSignRequestDto.class);
        SignBookLightDto book = new SignBookLightDto();
        book.setId(7L);
        book.setStatus(bookStatus);
        ShowSignRequestDto.SignRequestLightDto request = new ShowSignRequestDto.SignRequestLightDto();
        request.setId(42L);
        request.setStatus(requestStatus);
        SignRequestFullDto full = mock(SignRequestFullDto.class);
        when(full.getCurrentStepNumber()).thenReturn(currentStep);
        when(full.getUpdateAllowed()).thenReturn(editable);
        when(full.getManager()).thenReturn(editable);
        when(full.getNbSignRequests()).thenReturn(1);
        when(full.getHasDocumentsHistory()).thenReturn(true);
        when(show.getSignBookLight()).thenReturn(book);
        when(show.isCanReplayNotif()).thenReturn(editable);
        when(show.getWorkflow()).thenReturn(mock(ShowSignRequestDto.WorkflowMetaDto.class));
        ShowSignRequestDto.StepDto firstStep = step(1L);
        firstStep.setAllSignToComplete(allSignToComplete);
        if (editable) {
            firstStep.getRecipients().getFirst().setSigned(true);
            firstStep.getRecipients().getFirst().getUser().setUserType(UserType.external);
            ShowSignRequestDto.StepRecipientDto pending = recipient(3L);
            pending.getUser().setUserType(UserType.external);
            pending.getUser().setEmail("pending@example.org");
            ShowSignRequestDto.StepRecipientDto pendingInternal = recipient(4L);
            pendingInternal.getUser().setEmail("internal@example.org");
            firstStep.setRecipients(List.of(firstStep.getRecipients().getFirst(), pending, pendingInternal));
        }
        when(show.getSteps()).thenReturn(List.of(firstStep, step(2L)));
        when(show.getTargets()).thenReturn(List.of());
        when(show.getRecipientActions()).thenReturn(Map.of(
                1L, new ShowSignRequestDto.RecipientActionDto(ActionType.signed, new Date()),
                2L, new ShowSignRequestDto.RecipientActionDto(bookStatus == SignRequestStatus.refused ? ActionType.refused : ActionType.none, null)));

        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.setTemplateResolver(resolver);
        MockServletContext servletContext = new MockServletContext();
        WebContext context = new WebContext(JakartaServletWebApplication.buildApplication(servletContext)
                .buildExchange(new MockHttpServletRequest(servletContext), new MockHttpServletResponse()));
        context.setVariable("showSignRequest", show);
        context.setVariable("signRequestLight", request);
        context.setVariable("signRequestFull", full);
        return engine.process("user/signrequests/cards/" + template, Set.of(template), context);
    }

    @ParameterizedTest
    @CsvSource({"true,false", "false,true"})
    void completionRespectsWhetherAllRecipientsMustSign(boolean allSignToComplete, boolean expectedComplete) {
        ShowSignRequestDto.StepDto step = step(1L);
        step.setAllSignToComplete(allSignToComplete);
        step.setRecipients(List.of(recipient(1L), recipient(2L)));
        Map<Long, ShowSignRequestDto.RecipientActionDto> actions = Map.of(
                1L, new ShowSignRequestDto.RecipientActionDto(ActionType.signed, new Date()),
                2L, new ShowSignRequestDto.RecipientActionDto(ActionType.refused, new Date()));
        assertThat(step.isCompletedForSignRequest(actions)).isEqualTo(expectedComplete);
        assertThat(step.isCompletedForSignRequest(Map.of())).isFalse();
    }

    private ShowSignRequestDto.StepDto step(Long id) {
        ShowSignRequestDto.StepDto step = new ShowSignRequestDto.StepDto();
        step.setId(id);
        step.setAutoSign(false);
        step.setAllSignToComplete(true);
        step.setSignType(SignType.signature);
        step.setMinSignLevel(SignLevel.simple);
        step.setRecipients(List.of(recipient(id)));
        return step;
    }

    private ShowSignRequestDto.StepRecipientDto recipient(Long id) {
        ShowSignRequestDto.StepUserDto user = new ShowSignRequestDto.StepUserDto();
        user.setId(id);
        user.setEmail("signer@example.org");
        user.setUserType(UserType.ldap);
        return new ShowSignRequestDto.StepRecipientDto(id, user, false);
    }

    private String stepClasses(String html, int step) {
        Matcher tag = Pattern.compile("<div[^>]*id=\"liveStep-" + step + "\"[^>]*>").matcher(html);
        assertThat(tag.find()).isTrue();
        Matcher classes = Pattern.compile("class=\"([^\"]*)\"").matcher(tag.group());
        assertThat(classes.find()).isTrue();
        return classes.group(1);
    }
}
