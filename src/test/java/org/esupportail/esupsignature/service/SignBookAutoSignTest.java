package org.esupportail.esupsignature.service;

import org.esupportail.esupsignature.ExpectedErrorLogsExtension;
import org.junit.jupiter.api.extension.RegisterExtension;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.entity.AuditTrail;
import org.esupportail.esupsignature.entity.Document;
import org.esupportail.esupsignature.entity.LiveWorkflow;
import org.esupportail.esupsignature.entity.LiveWorkflowStep;
import org.esupportail.esupsignature.entity.Recipient;
import org.esupportail.esupsignature.entity.SignBook;
import org.esupportail.esupsignature.entity.SignRequest;
import org.esupportail.esupsignature.entity.User;
import org.esupportail.esupsignature.entity.enums.SignRequestStatus;
import org.esupportail.esupsignature.entity.enums.SignType;
import org.esupportail.esupsignature.exception.EsupSignatureRuntimeException;
import org.esupportail.esupsignature.exception.EsupSignatureRestException;
import org.springframework.context.support.StaticMessageSource;
import org.springframework.context.i18n.LocaleContextHolder;

import static org.junit.jupiter.api.Assertions.assertThrows;
import org.esupportail.esupsignature.repository.SignBookRepository;
import org.esupportail.esupsignature.service.event.AutoSignFailedEvent;
import org.esupportail.esupsignature.service.utils.StepStatus;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Answers.CALLS_REAL_METHODS;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SignBookAutoSignTest {

    @RegisterExtension
    final ExpectedErrorLogsExtension expectedLogs = new ExpectedErrorLogsExtension(
            SignBookSigningService.class, SignBookService.class);

    @Test
    void marksAutomaticStepAsFailedAndDoesNotRetryIt() throws Exception {
        User systemUser = new User();
        systemUser.setId(1L);
        systemUser.setEppn("system");
        systemUser.setEmail("system");
        Recipient systemRecipient = new Recipient();
        systemRecipient.setId(10L);
        systemRecipient.setUser(systemUser);

        LiveWorkflowStep autoSignStep = new LiveWorkflowStep();
        autoSignStep.setId(20L);
        autoSignStep.setAutoSign(true);
        LiveWorkflow liveWorkflow = new LiveWorkflow();
        liveWorkflow.getLiveWorkflowSteps().add(autoSignStep);
        liveWorkflow.setCurrentStep(autoSignStep);

        User creator = new User();
        creator.setId(2L);
        creator.setEppn("creator");
        SignBook signBook = new SignBook();
        signBook.setId(42L);
        signBook.setCreateBy(creator);
        signBook.setStatus(SignRequestStatus.draft);
        signBook.setLiveWorkflow(liveWorkflow);
        SignRequest signRequest = new SignRequest();
        signRequest.setId(100L);
        signRequest.setStatus(SignRequestStatus.draft);
        signRequest.setParentSignBook(signBook);
        signBook.getSignRequests().add(signRequest);

        SignRequestService signRequestService = mock(SignRequestService.class);
        UserService userService = mock(UserService.class);
        LiveWorkflowStepService liveWorkflowStepService = mock(LiveWorkflowStepService.class);
        RecipientService recipientService = mock(RecipientService.class);
        SignRequestParamsService signRequestParamsService = mock(SignRequestParamsService.class);
        ApplicationEventPublisher applicationEventPublisher = mock(ApplicationEventPublisher.class);
        when(userService.getSystemUser()).thenReturn(systemUser);
        when(userService.getByEppn("creator")).thenReturn(creator);
        when(recipientService.createRecipient(systemUser)).thenReturn(systemRecipient);
        doAnswer(invocation -> {
            autoSignStep.getRecipients().add(invocation.getArgument(1));
            return null;
        }).when(liveWorkflowStepService).addRecipient(autoSignStep, systemRecipient);
        when(signRequestService.pendingSignRequest(signRequest, "creator")).thenAnswer(invocation -> {
            signRequest.setStatus(SignRequestStatus.pending);
            return true;
        });
        doThrow(new EsupSignatureRuntimeException("cachet indisponible"))
                .when(signRequestService).sign(signRequest, "", "sealCert", "default", null, null,
                        "system", "system", null, "", false);

        SignBookService service = mock(SignBookService.class, CALLS_REAL_METHODS);
        ReflectionTestUtils.setField(service, "signRequestService", signRequestService);
        ReflectionTestUtils.setField(service, "userService", userService);
        ReflectionTestUtils.setField(service, "liveWorkflowStepService", liveWorkflowStepService);
        ReflectionTestUtils.setField(service, "recipientService", recipientService);
        ReflectionTestUtils.setField(service, "signRequestParamsService", signRequestParamsService);
        ReflectionTestUtils.setField(service, "applicationEventPublisher", applicationEventPublisher);

        service.pendingSignBook(signBook, null, "creator", "creator", false, false);
        service.pendingSignBook(signBook, null, "creator", "creator", false, false);

        assertThat(autoSignStep.getAutoSignStatus()).isFalse();
        verify(signRequestService, times(1)).sign(signRequest, "", "sealCert", "default", null, null,
                "system", "system", null, "", false);
        verify(applicationEventPublisher).publishEvent(any(AutoSignFailedEvent.class));
        verify(service, never()).refuse(any(), any(), any(), any());
    }

    @Test
    void resetsFailedAutomaticStepBeforeRetryingIt() {
        LiveWorkflowStep autoSignStep = new LiveWorkflowStep();
        autoSignStep.setId(20L);
        autoSignStep.setAutoSign(true);
        autoSignStep.setAutoSignStatus(false);
        LiveWorkflow liveWorkflow = new LiveWorkflow();
        liveWorkflow.getLiveWorkflowSteps().add(autoSignStep);
        liveWorkflow.setCurrentStep(autoSignStep);
        SignBook signBook = new SignBook();
        signBook.setId(42L);
        signBook.setLiveWorkflow(liveWorkflow);

        SignBookRepository signBookRepository = mock(SignBookRepository.class);
        when(signBookRepository.findByIdForUpdate(42L)).thenReturn(Optional.of(signBook));
        SignBookService service = mock(SignBookService.class, CALLS_REAL_METHODS);
        ReflectionTestUtils.setField(service, "signBookRepository", signBookRepository);
        doAnswer(invocation -> {
            assertThat(autoSignStep.getAutoSignStatus()).isNull();
            autoSignStep.setAutoSignStatus(true);
            return null;
        }).when(service).pendingSignBook(eq(signBook), isNull(), eq("manager"), eq("manager"), eq(false), eq(false));

        boolean success = service.resetAutoSignStatus(42L, 20L, "manager");

        assertThat(success).isTrue();
        verify(service).pendingSignBook(signBook, null, "manager", "manager", false, false);
    }

    @Test
    void startsTheFinalHumanStepAfterAnAutomaticStep() throws Exception {
        User systemUser = new User();
        systemUser.setId(1L);
        systemUser.setEppn("system");
        Recipient systemRecipient = new Recipient();
        systemRecipient.setUser(systemUser);
        User creator = new User();
        creator.setId(2L);
        creator.setEppn("creator");

        LiveWorkflowStep autoSignStep = new LiveWorkflowStep();
        autoSignStep.setId(20L);
        autoSignStep.setAutoSign(true);
        LiveWorkflowStep humanStep = new LiveWorkflowStep();
        humanStep.setId(21L);
        humanStep.setAutoSign(false);
        LiveWorkflow liveWorkflow = new LiveWorkflow();
        liveWorkflow.getLiveWorkflowSteps().add(autoSignStep);
        liveWorkflow.getLiveWorkflowSteps().add(humanStep);
        liveWorkflow.setCurrentStep(autoSignStep);

        SignBook signBook = new SignBook();
        signBook.setId(42L);
        signBook.setCreateBy(creator);
        signBook.setStatus(SignRequestStatus.draft);
        signBook.setLiveWorkflow(liveWorkflow);
        SignRequest signRequest = new SignRequest();
        signRequest.setId(100L);
        signRequest.setStatus(SignRequestStatus.draft);
        signRequest.setParentSignBook(signBook);
        signBook.getSignRequests().add(signRequest);

        SignRequestService signRequestService = mock(SignRequestService.class);
        UserService userService = mock(UserService.class);
        LiveWorkflowStepService liveWorkflowStepService = mock(LiveWorkflowStepService.class);
        RecipientService recipientService = mock(RecipientService.class);
        SignRequestParamsService signRequestParamsService = mock(SignRequestParamsService.class);
        when(userService.getSystemUser()).thenReturn(systemUser);
        when(userService.getByEppn("creator")).thenReturn(creator);
        when(recipientService.createRecipient(systemUser)).thenReturn(systemRecipient);
        doAnswer(invocation -> {
            autoSignStep.getRecipients().add(invocation.getArgument(1));
            return null;
        }).when(liveWorkflowStepService).addRecipient(autoSignStep, systemRecipient);
        when(signRequestService.pendingSignRequest(signRequest, "creator")).thenAnswer(invocation -> {
            if(liveWorkflow.getCurrentStep().equals(autoSignStep)) {
                signRequest.setStatus(SignRequestStatus.pending);
                return true;
            }
            return false;
        });
        when(signRequestService.sign(signRequest, "", "sealCert", "default", null, null,
                "system", "system", null, "", false)).thenAnswer(invocation -> {
            liveWorkflow.setCurrentStep(humanStep);
            signBook.setStatus(SignRequestStatus.pending);
            return StepStatus.completed;
        });

        SignBookService service = mock(SignBookService.class, CALLS_REAL_METHODS);
        ReflectionTestUtils.setField(service, "signRequestService", signRequestService);
        ReflectionTestUtils.setField(service, "userService", userService);
        ReflectionTestUtils.setField(service, "liveWorkflowStepService", liveWorkflowStepService);
        ReflectionTestUtils.setField(service, "recipientService", recipientService);
        ReflectionTestUtils.setField(service, "signRequestParamsService", signRequestParamsService);

        service.pendingSignBook(signBook, null, "creator", "creator", false, false);

        assertThat(liveWorkflow.getCurrentStep()).isSameAs(humanStep);
        assertThat(autoSignStep.getAutoSignStatus()).isTrue();
        verify(signRequestService, times(2)).pendingSignRequest(signRequest, "creator");
        verify(signRequestService, never()).completeSignRequests(any(), any());
    }

    @Test
    void keepsUserSignatureSuccessfulWhenNextAutomaticStepFails() throws Exception {
        SignBookService signBookService = mock(SignBookService.class);
        when(signBookService.initSign(100L, "[]", null, null, "", "imageStamp", null,
                null, "user", "user", false)).thenReturn(StepStatus.completed);
        doThrow(new EsupSignatureRuntimeException("automatic signature failed"))
                .when(signBookService).pendingAutoSignAfterUserSignature(100L, "user", "user");
        SignBookSigningService signingService = new SignBookSigningService(signBookService, mock(ObjectMapper.class), new StaticMessageSource());

        StepStatus stepStatus = signingService.initSign(100L, "[]", null, null, "", "imageStamp", null,
                null, "user", "user", false);

        assertThat(stepStatus).isEqualTo(StepStatus.completed);
        verify(signBookService).pendingAutoSignAfterUserSignature(100L, "user", "user");
    }

    @Test
    void doesNotStartAutomaticStepWhenManualSignatureRestCallFails() throws Exception {
        SignBookService signBookService = mock(SignBookService.class);
        when(signBookService.initSign(100L, "[]", null, null, "", "imageStamp", null,
                null, "user", "user", false)).thenThrow(new EsupSignatureRestException("REST failed"));
        StaticMessageSource messageSource = new StaticMessageSource();
        messageSource.addMessage("signature.rest.cancelled", LocaleContextHolder.getLocale(), "Signature cancelled");
        SignBookSigningService signingService = new SignBookSigningService(signBookService, mock(ObjectMapper.class), messageSource);

        EsupSignatureRuntimeException exception = assertThrows(EsupSignatureRuntimeException.class,
                () -> signingService.initSign(100L, "[]", null, null, "", "imageStamp", null,
                        null, "user", "user", false));

        assertThat(exception.getMessage()).isEqualTo("Signature cancelled");
        verify(signBookService, never()).pendingAutoSignAfterUserSignature(any(), any(), any());
    }

    @Test
    void returnsUserMessageAndSkipsAutomaticStepsWhenMassSignatureRestCallFails() throws Exception {
        SignBookService signBookService = mock(SignBookService.class);
        when(signBookService.initMassSign("user", "user", "[\"100\"]", null, "", "imageStamp", null))
                .thenThrow(new EsupSignatureRestException("REST failed"));
        StaticMessageSource messageSource = new StaticMessageSource();
        messageSource.addMessage("signature.rest.cancelled", LocaleContextHolder.getLocale(), "Signature cancelled");
        SignBookSigningService signingService = new SignBookSigningService(signBookService, new ObjectMapper(), messageSource);

        assertThat(signingService.initMassSign("user", "user", "[\"100\"]", null, "", "imageStamp", null))
                .isEqualTo("Signature cancelled");
        verify(signBookService, never()).pendingAutoSignAfterUserSignature(any(), any(), any());
    }

    @Test
    void doesNotStartAutomaticStepsWhenMassSignatureReturnsAnError() throws Exception {
        SignBookService signBookService = mock(SignBookService.class);
        when(signBookService.initMassSign("user", "user", "[\"100\"]", null, "", "imageStamp", null))
                .thenReturn("signature failed");
        SignBookSigningService signingService = new SignBookSigningService(signBookService, new ObjectMapper(), new StaticMessageSource());

        assertThat(signingService.initMassSign("user", "user", "[\"100\"]", null, "", "imageStamp", null))
                .isEqualTo("signature failed");
        verify(signBookService, never()).pendingAutoSignAfterUserSignature(any(), any(), any());
    }

    @Test
    void leavesNextAutomaticStepForASeparateTransaction() throws Exception {
        LiveWorkflowStep userStep = new LiveWorkflowStep();
        userStep.setSignType(SignType.signature);
        LiveWorkflowStep autoSignStep = new LiveWorkflowStep();
        autoSignStep.setAutoSign(true);
        autoSignStep.setSignType(SignType.signature);
        LiveWorkflow liveWorkflow = new LiveWorkflow();
        liveWorkflow.getLiveWorkflowSteps().add(userStep);
        liveWorkflow.getLiveWorkflowSteps().add(autoSignStep);
        liveWorkflow.setCurrentStep(userStep);
        SignBook signBook = new SignBook();
        signBook.setId(42L);
        signBook.setLiveWorkflow(liveWorkflow);
        SignRequest signRequest = new SignRequest();
        signRequest.setId(100L);
        signRequest.setStatus(SignRequestStatus.pending);
        signRequest.setParentSignBook(signBook);
        signRequest.setAuditTrail(new AuditTrail());
        signBook.getSignRequests().add(signRequest);

        SignRequestService signRequestService = mock(SignRequestService.class);
        UserService userService = mock(UserService.class);
        Document document = new Document();
        document.setContentType("application/pdf");
        when(signRequestService.getById(100L)).thenReturn(signRequest);
        when(signRequestService.getToSignDocuments(100L)).thenReturn(List.of(document));
        when(userService.getSignRequestParamsesFromJson("[]", "user")).thenReturn(List.of());
        when(signRequestService.sign(signRequest, "", "imageStamp", null, null, null,
                "user", "user", null, null, false)).thenAnswer(invocation -> {
            liveWorkflow.setCurrentStep(autoSignStep);
            return StepStatus.completed;
        });
        when(signRequestService.isCurrentStepCompleted(signRequest)).thenReturn(true);

        SignBookRepository signBookRepository = mock(SignBookRepository.class);
        when(signBookRepository.findBySignRequestIdForUpdate(100L)).thenReturn(Optional.of(signBook));
        SignBookService service = mock(SignBookService.class, CALLS_REAL_METHODS);
        ReflectionTestUtils.setField(service, "signBookRepository", signBookRepository);
        ReflectionTestUtils.setField(service, "globalProperties", new GlobalProperties());
        ReflectionTestUtils.setField(service, "signRequestService", signRequestService);
        ReflectionTestUtils.setField(service, "userService", userService);

        StepStatus stepStatus = service.initSign(100L, "[]", null, null, "", "imageStamp", null,
                null, "user", "user", false);

        assertThat(stepStatus).isEqualTo(StepStatus.completed);
        verify(service, never()).pendingSignBook(eq(signBook), isNull(), eq("user"), eq("user"), eq(false), eq(true));
    }
}
