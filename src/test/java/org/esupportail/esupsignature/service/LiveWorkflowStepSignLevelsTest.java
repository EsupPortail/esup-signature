package org.esupportail.esupsignature.service;

import org.esupportail.esupsignature.entity.LiveWorkflow;
import org.esupportail.esupsignature.entity.LiveWorkflowStep;
import org.esupportail.esupsignature.entity.SignBook;
import org.esupportail.esupsignature.entity.enums.SignLevel;
import org.esupportail.esupsignature.entity.enums.SignType;
import org.esupportail.esupsignature.exception.EsupSignatureException;
import org.esupportail.esupsignature.exception.EsupSignatureRuntimeException;
import org.esupportail.esupsignature.repository.SignBookRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.context.support.StaticMessageSource;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class LiveWorkflowStepSignLevelsTest {
    private final LiveWorkflowStep step = new LiveWorkflowStep();
    private final LiveWorkflow workflow = new LiveWorkflow();
    private final RecipientService recipientService = mock(RecipientService.class);
    private final LiveWorkflowStepService service = mock(LiveWorkflowStepService.class, CALLS_REAL_METHODS);

    LiveWorkflowStepSignLevelsTest() throws EsupSignatureException {
        step.setSignType(SignType.signature);
        step.setAutoSign(true);
        workflow.setLiveWorkflowSteps(List.of(step));
        workflow.setCurrentStep(step);
        SignBook book = new SignBook();
        book.setLiveWorkflow(workflow);
        SignBookRepository repository = mock(SignBookRepository.class);
        when(repository.findByIdForUpdate(7L)).thenReturn(Optional.of(book));
        ReflectionTestUtils.setField(service, "signBookRepository", repository);
        StaticMessageSource messages = new StaticMessageSource();
        messages.addMessage("stepsCard.invalidSignLevels", Locale.getDefault(), "invalid levels");
        ReflectionTestUtils.setField(service, "messageSource", messages);
        ReflectionTestUtils.setField(service, "recipientService", recipientService);
        when(recipientService.getAllRecipientsEmails(List.of())).thenReturn(List.of());
    }

    @ParameterizedTest
    @CsvSource({"simple,simple,advanced,qualified", "advanced,qualified,simple,simple", "simple,qualified,qualified,qualified"})
    void changesTheWholeRange(SignLevel oldMinimum, SignLevel oldMaximum, SignLevel minimum, SignLevel maximum) throws Exception {
        step.setMinSignLevel(oldMinimum);
        step.setMaxSignLevel(oldMaximum);
        service.replaceRecipientsToWorkflowStep(7L, 1, List.of(), "creator", minimum, maximum);
        assertThat(step.getMinSignLevel()).isEqualTo(minimum);
        assertThat(step.getMaxSignLevel()).isEqualTo(maximum);
    }

    @ParameterizedTest
    @CsvSource({"true,false", "false,true"})
    void changesWhetherAllRecipientsMustSign(boolean previous, boolean selected) throws Exception {
        workflow.setLiveWorkflowSteps(List.of(step, new LiveWorkflowStep()));
        step.setAllSignToComplete(previous);
        service.replaceRecipientsToWorkflowStep(7L, 1, List.of(), "creator", null, null, selected);
        assertThat(step.getAllSignToComplete()).isEqualTo(selected);
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {true, false})
    void preservesCompletionRuleWhenOmitted(boolean previous) throws Exception {
        workflow.setLiveWorkflowSteps(List.of(step, new LiveWorkflowStep()));
        step.setAllSignToComplete(previous);
        service.replaceRecipientsToWorkflowStep(7L, 1, List.of(), "creator");
        assertThat(step.getAllSignToComplete()).isEqualTo(previous);
    }

    @Test
    void rejectsAnInvertedRangeBeforeReplacingRecipients() throws Exception {
        assertThatThrownBy(() -> service.replaceRecipientsToWorkflowStep(7L, 1, List.of(), "creator", SignLevel.qualified, SignLevel.simple))
                .isInstanceOf(EsupSignatureException.class);
        verifyNoInteractions(recipientService);
        assertThat(step.getMaxSignLevel()).isEqualTo(SignLevel.qualified);
    }

    @Test
    void keepsTheRangeWhenTheExistingEndpointOmitsLevels() throws Exception {
        step.setMaxSignLevel(SignLevel.simple);
        service.replaceRecipientsToWorkflowStep(7L, 1, List.of(), "creator");
        assertThat(step.getMinSignLevel()).isEqualTo(SignLevel.simple);
        assertThat(step.getMaxSignLevel()).isEqualTo(SignLevel.simple);
    }

    @Test
    void throwsRuntimeExceptionWhenReplacementFindsNoRecipients() {
        step.setAutoSign(false);
        assertThatThrownBy(() -> service.replaceRecipientsToWorkflowStep(7L, 1, List.of(), "creator"))
                .isInstanceOf(EsupSignatureRuntimeException.class)
                .hasCauseInstanceOf(EsupSignatureException.class);
    }

    @Test
    void rejectsCertificateLevelsForVisa() throws Exception {
        step.setSignType(SignType.visa);
        assertThatThrownBy(() -> service.replaceRecipientsToWorkflowStep(7L, 1, List.of(), "creator", SignLevel.simple, SignLevel.advanced))
                .isInstanceOf(EsupSignatureException.class);
        verifyNoInteractions(recipientService);
    }
}
