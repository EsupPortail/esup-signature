package org.esupportail.esupsignature.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.esupportail.esupsignature.entity.Report;
import org.esupportail.esupsignature.entity.enums.ReportStatus;
import org.springframework.context.MessageSource;
import org.springframework.mock.web.MockHttpSession;
import java.util.ArrayList;
import static org.mockito.Answers.RETURNS_DEEP_STUBS;
import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.config.sms.SmsProperties;
import org.esupportail.esupsignature.entity.Action;
import org.esupportail.esupsignature.entity.AuditTrail;
import org.esupportail.esupsignature.entity.LiveWorkflow;
import org.esupportail.esupsignature.entity.LiveWorkflowStep;
import org.esupportail.esupsignature.entity.Log;
import org.esupportail.esupsignature.entity.Otp;
import org.esupportail.esupsignature.entity.Recipient;
import org.esupportail.esupsignature.entity.SignBook;
import org.esupportail.esupsignature.entity.SignRequest;
import org.esupportail.esupsignature.entity.SignRequestParams;
import org.esupportail.esupsignature.entity.User;
import org.esupportail.esupsignature.entity.Workflow;
import org.esupportail.esupsignature.entity.WorkflowStep;
import org.esupportail.esupsignature.entity.enums.ArchiveStatus;
import org.esupportail.esupsignature.entity.enums.ExternalAuth;
import org.esupportail.esupsignature.entity.enums.SignRequestStatus;
import org.esupportail.esupsignature.entity.enums.SignType;
import org.esupportail.esupsignature.entity.enums.UiParams;
import org.esupportail.esupsignature.entity.enums.UserType;
import org.esupportail.esupsignature.dto.ws.RecipientWsDto;
import org.esupportail.esupsignature.exception.EsupSignatureRuntimeException;
import org.esupportail.esupsignature.repository.SignBookRepository;
import org.esupportail.esupsignature.service.event.AutoSignFailedEvent;
import org.esupportail.esupsignature.service.security.otp.OtpService;
import org.esupportail.esupsignature.service.utils.StepStatus;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.mockito.ArgumentCaptor;
import java.util.Date;
import java.time.LocalDate;
import java.time.ZoneId;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Answers.CALLS_REAL_METHODS;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SignBookServiceTest {

    @Test
    void massSignChecksEachDocumentWithoutAttachingStepParams() throws Exception {
        SignRequestService requestService = mock(SignRequestService.class);
        ReportService reports = mock(ReportService.class);
        SignBookService service = mock(SignBookService.class, CALLS_REAL_METHODS);
        ReflectionTestUtils.setField(service, "signRequestService", requestService);
        ReflectionTestUtils.setField(service, "reportService", reports);
        ReflectionTestUtils.setField(service, "messageSource", mock(MessageSource.class));
        ReflectionTestUtils.setField(service, "objectMapper", new ObjectMapper());
        SignRequest first = mock(SignRequest.class, RETURNS_DEEP_STUBS);
        SignRequest second = mock(SignRequest.class, RETURNS_DEEP_STUBS);
        User user = new User();
        user.setEppn("signer");
        Recipient recipient = new Recipient();
        recipient.setUser(user);
        for (SignRequest request : List.of(first, second)) {
            when(request.getStatus()).thenReturn(SignRequestStatus.pending);
            when(request.getParentSignBook().getLiveWorkflow().getCurrentStep().getRecipients()).thenReturn(List.of(recipient));
            when(request.getParentSignBook().getLiveWorkflow().getCurrentStep().getSignType()).thenReturn(SignType.visa);
        }
        when(first.getId()).thenReturn(1L);
        when(second.getId()).thenReturn(2L);
        when(first.getParentSignBook().getSignRequests()).thenReturn(List.of(first, second));
        when(requestService.getById(1L)).thenReturn(first);
        List<SignRequestParams> originalParams = new ArrayList<>();
        when(first.getSignRequestParams()).thenReturn(originalParams);
        when(requestService.getCurrentStepSignRequestParams(first, "signer")).thenReturn(List.of(new SignRequestParams()));
        when(requestService.getCurrentStepSignRequestParams(second, "signer")).thenReturn(List.of());
        Report report = new Report();
        report.setId(3L);
        when(reports.createReport("signer")).thenReturn(report);
        doReturn(StepStatus.completed).when(service)
                .initSign(1L, null, null, null, null, "imageStamp", null, null, "signer", "signer", false);

        service.initMassSign("signer", "signer", "[\"1\"]", new MockHttpSession(), null, "imageStamp", null);

        assertThat(originalParams).isEmpty();
        verify(service).initSign(1L, null, null, null, null, "imageStamp", null, null, "signer", "signer", false);
        verify(reports).addSignRequestToReport(3L, 1L, ReportStatus.signed);
        verify(reports).addSignRequestToReport(3L, 2L, ReportStatus.noSignField);
    }

    @Test
    void appliesColumnFiltersBeforePaginatingFollowedSignBooks() {
        User user = new User();
        User creator = new User();
        User recipient = new User();
        UserService userService = mock(UserService.class);
        when(userService.getByEppn("viewer")).thenReturn(user);
        when(userService.getByEppn("creator")).thenReturn(creator);
        when(userService.getUserByEmail("recipient@example.org")).thenReturn(recipient);
        SignBookRepository repository = mock(SignBookRepository.class);
        PageRequest pageable = PageRequest.of(1, 15);
        Page<SignBook> expected = Page.empty(pageable);
        when(repository.findByViewersContaining(eq(user), eq(recipient), eq("workflow"), eq("%contrat%"), eq(creator), any(Date.class), any(Date.class), eq(pageable)))
                .thenReturn(expected);
        SignBookService service = mock(SignBookService.class, CALLS_REAL_METHODS);
        ReflectionTestUtils.setField(service, "userService", userService);
        ReflectionTestUtils.setField(service, "signBookRepository", repository);

        Page<SignBook> result = service.getSignBooks("viewer", "viewer", "followByMe", "recipient@example.org", "workflow", "Contrat", "creator", "2026-11-02", pageable);

        assertThat(result).isSameAs(expected);
        ArgumentCaptor<Date> startDate = ArgumentCaptor.forClass(Date.class);
        ArgumentCaptor<Date> endDate = ArgumentCaptor.forClass(Date.class);
        verify(repository).findByViewersContaining(eq(user), eq(recipient), eq("workflow"), eq("%contrat%"), eq(creator), startDate.capture(), endDate.capture(), eq(pageable));
        LocalDate filterDate = LocalDate.of(2026, 11, 2);
        assertThat(startDate.getValue().toInstant().atZone(ZoneId.systemDefault()).toLocalDate()).isEqualTo(filterDate);
        assertThat(endDate.getValue().toInstant().atZone(ZoneId.systemDefault()).toLocalDate()).isEqualTo(filterDate);
        assertThat(startDate.getValue()).isBefore(endDate.getValue());
    }

    @Test
    void doesNotRefuseAgainAfterLockingAnAlreadyRefusedSignRequest() {
        SignRequest signRequest = new SignRequest();
        signRequest.setId(10L);
        signRequest.setStatus(SignRequestStatus.refused);
        SignBook signBook = new SignBook();
        signBook.setId(42L);
        signBook.getSignRequests().add(signRequest);

        SignBookRepository signBookRepository = mock(SignBookRepository.class);
        CommentService commentService = mock(CommentService.class);
        when(signBookRepository.findBySignRequestIdForUpdate(10L)).thenReturn(Optional.of(signBook));

        SignBookService service = mock(SignBookService.class, CALLS_REAL_METHODS);
        ReflectionTestUtils.setField(service, "signBookRepository", signBookRepository);
        ReflectionTestUtils.setField(service, "commentService", commentService);

        service.refuse(10L, "Déjà refusée", "user", "user");

        verify(signBookRepository).findBySignRequestIdForUpdate(10L);
        verify(commentService, never()).create(any(), any(), any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void forcesSmsAuthenticationWhenSmsIsOptionalGlobally() {
        GlobalProperties globalProperties = new GlobalProperties();
        globalProperties.setSmsRequired(false);
        SmsProperties smsProperties = new SmsProperties();
        smsProperties.setEnableSms(true);

        LiveWorkflow liveWorkflow = new LiveWorkflow();
        SignBook signBook = new SignBook();
        signBook.setId(42L);
        signBook.setLiveWorkflow(liveWorkflow);
        Otp otp = new Otp();
        otp.setSignBook(signBook);
        otp.setForceSms(true);

        SignBookService service = mock(SignBookService.class, CALLS_REAL_METHODS);
        ReflectionTestUtils.setField(service, "globalProperties", globalProperties);
        ReflectionTestUtils.setField(service, "smsProperties", smsProperties);
        doReturn(signBook).when(service).getById(42L);

        List<ExternalAuth> externalAuths = service.getExternalAuths(otp, List.of());

        assertThat(externalAuths).contains(ExternalAuth.sms).doesNotContain(ExternalAuth.open);
    }

    @Test
    void forcesSmsAuthenticationWhenWorkflowAllowsOpenAuthentication() {
        GlobalProperties globalProperties = new GlobalProperties();
        globalProperties.setSmsRequired(false);
        SmsProperties smsProperties = new SmsProperties();
        smsProperties.setEnableSms(true);

        Workflow workflow = new Workflow();
        workflow.setExternalAuths(Set.of(ExternalAuth.open));
        LiveWorkflow liveWorkflow = new LiveWorkflow();
        liveWorkflow.setWorkflow(workflow);
        SignBook signBook = new SignBook();
        signBook.setId(42L);
        signBook.setLiveWorkflow(liveWorkflow);
        Otp otp = new Otp();
        otp.setSignBook(signBook);
        otp.setForceSms(true);

        SignBookService service = mock(SignBookService.class, CALLS_REAL_METHODS);
        ReflectionTestUtils.setField(service, "globalProperties", globalProperties);
        ReflectionTestUtils.setField(service, "smsProperties", smsProperties);
        doReturn(signBook).when(service).getById(42L);

        List<ExternalAuth> externalAuths = service.getExternalAuths(otp, List.of());

        assertThat(externalAuths).contains(ExternalAuth.sms).doesNotContain(ExternalAuth.open);
    }

    @Test
    void addsSavedWorkflowToFavoritesOnceWhenItContainsSeveralSteps() {
        User user = new User();
        user.setEppn("creator");

        LiveWorkflow liveWorkflow = new LiveWorkflow();
        liveWorkflow.getLiveWorkflowSteps().add(new LiveWorkflowStep());
        liveWorkflow.getLiveWorkflowSteps().add(new LiveWorkflowStep());
        SignBook signBook = new SignBook();
        signBook.setLiveWorkflow(liveWorkflow);

        Workflow workflow = new Workflow();
        workflow.setId(42L);
        UserService userService = mock(UserService.class);
        WorkflowService workflowService = mock(WorkflowService.class);
        WorkflowStepService workflowStepService = mock(WorkflowStepService.class);
        when(userService.getByEppn("creator")).thenReturn(user);
        when(workflowService.createWorkflow("Circuit", "Circuit", user, null)).thenReturn(workflow);
        when(workflowStepService.createWorkflowStep(any(LiveWorkflowStep.class), any(RecipientWsDto[].class)))
                .thenReturn(new WorkflowStep());

        SignBookService service = mock(SignBookService.class, CALLS_REAL_METHODS);
        ReflectionTestUtils.setField(service, "userService", userService);
        ReflectionTestUtils.setField(service, "workflowService", workflowService);
        ReflectionTestUtils.setField(service, "workflowStepService", workflowStepService);
        doReturn(signBook).when(service).getById(10L);

        service.saveSignBookAsWorkflow(10L, "Circuit", "Circuit", "creator");

        verify(userService, times(1)).toggleFavorite("creator", 42L, UiParams.favoriteWorkflows);
    }

    @Test
    void dispatchesDetectedSignatureFieldsToSuccessiveStepsWithoutWorkflow() {
        SignRequestParams firstParam = signRequestParams(1, 10, 20);
        SignRequestParams secondParam = signRequestParams(2, 30, 40);
        secondParam.setSignDocumentNumber(7);

        LiveWorkflowStep firstStep = new LiveWorkflowStep();
        LiveWorkflowStep secondStep = new LiveWorkflowStep();
        LiveWorkflow liveWorkflow = new LiveWorkflow();
        liveWorkflow.getLiveWorkflowSteps().add(firstStep);

        SignBook signBook = new SignBook();
        signBook.setLiveWorkflow(liveWorkflow);
        SignRequest signRequest = new SignRequest();
        signRequest.setParentSignBook(signBook);
        signRequest.getSignRequestParams().add(firstParam);
        signRequest.getSignRequestParams().add(secondParam);
        signBook.getSignRequests().add(signRequest);

        SignBookService service = mock(SignBookService.class, CALLS_REAL_METHODS);
        ReflectionTestUtils.invokeMethod(service, "dispatchSignRequestParams", signRequest);

        assertThat(firstStep.getSignRequestParams()).containsExactly(firstParam);
        assertThat(secondParam.getSignDocumentNumber()).isEqualTo(7);

        liveWorkflow.getLiveWorkflowSteps().add(secondStep);
        ReflectionTestUtils.invokeMethod(service, "dispatchSignRequestParams", signRequest);

        assertThat(firstStep.getSignRequestParams()).containsExactly(firstParam);
        assertThat(secondStep.getSignRequestParams()).containsExactly(secondParam);
        assertThat(firstParam.getSignDocumentNumber()).isZero();
        assertThat(secondParam.getSignDocumentNumber()).isZero();
    }

    @Test
    void renewsOtpForTheUserFromTheExpiredLinkWhenSeveralExternalRecipientsExist() throws Exception {
        User firstExternalUser = externalUser(10L, "first@example.org", "+33111111111");
        User secondExternalUser = externalUser(20L, "second@example.org", "+33222222222");

        Recipient firstRecipient = recipient(100L, firstExternalUser);
        Recipient secondRecipient = recipient(200L, secondExternalUser);
        SignRequest signRequest = new SignRequest();
        signRequest.setArchiveStatus(ArchiveStatus.none);
        signRequest.setDeleted(false);
        LinkedHashMap<Recipient, Action> recipientActions = new LinkedHashMap<>();
        recipientActions.put(firstRecipient, new Action());
        recipientActions.put(secondRecipient, new Action());
        signRequest.setRecipientHasSigned(recipientActions);

        SignBook signBook = new SignBook();
        signBook.setId(42L);
        signBook.getSignRequests().add(signRequest);

        Otp expiredOtp = new Otp();
        expiredOtp.setUrlId("expired-link");
        expiredOtp.setSignBook(signBook);
        expiredOtp.setUser(secondExternalUser);
        expiredOtp.setSignature(true);

        Otp renewedOtp = new Otp();
        OtpService otpService = mock(OtpService.class);
        when(otpService.getOtpFromDatabase("expired-link")).thenReturn(expiredOtp);
        when(otpService.generateOtpForSignRequest(42L, 20L, "+33222222222", true)).thenReturn(renewedOtp);

        SignBookService service = mock(SignBookService.class, CALLS_REAL_METHODS);
        ReflectionTestUtils.setField(service, "otpService", otpService);

        assertThat(service.renewOtp("expired-link")).isSameAs(renewedOtp);
        verify(otpService).generateOtpForSignRequest(42L, 20L, "+33222222222", true);
        verify(otpService, never()).generateOtpForSignRequest(eq(42L), eq(10L), any(), eq(true));
    }

    @Test
    void deletesPreviousUsersOtpsWhenTransferringTheCurrentStep() {
        User previousUser = externalUser(10L, "previous@example.org", "+33111111111");
        User replacementUser = externalUser(20L, "replacement@example.org", "+33222222222");
        Recipient recipient = recipient(100L, previousUser);

        LiveWorkflowStep currentStep = new LiveWorkflowStep();
        currentStep.getRecipients().add(recipient);
        LiveWorkflow liveWorkflow = new LiveWorkflow();
        liveWorkflow.getLiveWorkflowSteps().add(currentStep);
        liveWorkflow.setCurrentStep(currentStep);

        SignRequest signRequest = new SignRequest();
        signRequest.setStatus(SignRequestStatus.pending);
        SignBook signBook = new SignBook();
        signBook.setId(42L);
        signBook.setLiveWorkflow(liveWorkflow);
        signBook.getSignRequests().add(signRequest);
        signBook.getTeam().add(previousUser);

        OtpService otpService = mock(OtpService.class);
        SignBookRepository signBookRepository = mock(SignBookRepository.class);
        when(signBookRepository.findByIdForUpdate(42L)).thenReturn(Optional.of(signBook));
        SignBookService service = mock(SignBookService.class, CALLS_REAL_METHODS);
        ReflectionTestUtils.setField(service, "otpService", otpService);
        ReflectionTestUtils.setField(service, "signBookRepository", signBookRepository);

        service.transfertSignRequest(42L, false, previousUser, replacementUser, false);

        verify(signBookRepository).findByIdForUpdate(42L);
        verify(otpService).deleteOtp(42L, previousUser);
        verify(otpService).generateOtpForSignRequest(42L, 20L, "+33222222222", true);
        assertThat(recipient.getUser()).isSameAs(replacementUser);
    }

    @Test
    void initializesAllSignRequestsBeforeAutoSigningSeveralDocuments() throws Exception {
        User systemUser = new User();
        systemUser.setId(1L);
        systemUser.setEppn("system");
        systemUser.setEmail("system");
        systemUser.setUserType(UserType.system);
        Recipient systemRecipient = recipient(10L, systemUser);

        LiveWorkflowStep autoSignStep = new LiveWorkflowStep();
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
        SignRequest firstSignRequest = signRequest(100L, signBook);
        SignRequest secondSignRequest = signRequest(200L, signBook);
        signBook.getSignRequests().add(firstSignRequest);
        signBook.getSignRequests().add(secondSignRequest);

        SignRequestService signRequestService = mock(SignRequestService.class);
        UserService userService = mock(UserService.class);
        LiveWorkflowStepService liveWorkflowStepService = mock(LiveWorkflowStepService.class);
        RecipientService recipientService = mock(RecipientService.class);
        SignRequestParamsService signRequestParamsService = mock(SignRequestParamsService.class);
        DataService dataService = mock(DataService.class);
        LogService logService = mock(LogService.class);
        when(userService.getSystemUser()).thenReturn(systemUser);
        when(userService.getByEppn("creator")).thenReturn(creator);
        when(userService.getSchedulerUser()).thenReturn(creator);
        when(recipientService.createRecipient(systemUser)).thenReturn(systemRecipient);
        doAnswer(invocation -> {
            LiveWorkflowStep step = invocation.getArgument(0);
            step.getRecipients().add(invocation.getArgument(1));
            return null;
        }).when(liveWorkflowStepService).addRecipient(autoSignStep, systemRecipient);
        when(signRequestService.pendingSignRequest(any(SignRequest.class), eq("creator"))).thenAnswer(invocation -> {
            SignRequest signRequest = invocation.getArgument(0);
            signRequest.setStatus(SignRequestStatus.pending);
            signRequest.getRecipientHasSigned().put(systemRecipient, new Action());
            return true;
        });
        when(signRequestService.isMoreWorkflowStep(signBook)).thenReturn(false);
        when(logService.create(any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any())).thenReturn(new Log());

        SignBookService service = mock(SignBookService.class, CALLS_REAL_METHODS);
        ReflectionTestUtils.setField(service, "signRequestService", signRequestService);
        ReflectionTestUtils.setField(service, "userService", userService);
        ReflectionTestUtils.setField(service, "liveWorkflowStepService", liveWorkflowStepService);
        ReflectionTestUtils.setField(service, "recipientService", recipientService);
        ReflectionTestUtils.setField(service, "signRequestParamsService", signRequestParamsService);
        ReflectionTestUtils.setField(service, "dataService", dataService);
        ReflectionTestUtils.setField(service, "logService", logService);

        service.pendingSignBook(signBook, null, "creator", "creator", false, false);

        InOrder inOrder = inOrder(signRequestService);
        inOrder.verify(signRequestService).pendingSignRequest(firstSignRequest, "creator");
        inOrder.verify(signRequestService).pendingSignRequest(secondSignRequest, "creator");
        inOrder.verify(signRequestService).sign(firstSignRequest, "", "sealCert", "default", null, null, "system", "system", null, "", false);
        inOrder.verify(signRequestService).sign(secondSignRequest, "", "sealCert", "default", null, null, "system", "system", null, "", false);
        assertThat(firstSignRequest.getRecipientHasSigned()).containsKey(systemRecipient);
        assertThat(secondSignRequest.getRecipientHasSigned()).containsKey(systemRecipient);
        assertThat(autoSignStep.getAutoSignStatus()).isTrue();
    }

    @Test
    void marksAutomaticStepAsFailedAndDoesNotRetryIt() throws Exception {
        User systemUser = new User();
        systemUser.setId(1L);
        systemUser.setEppn("system");
        systemUser.setEmail("system");
        Recipient systemRecipient = recipient(10L, systemUser);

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
        SignRequest signRequest = signRequest(100L, signBook);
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
                .when(signRequestService).sign(signRequest, "", "sealCert", "default", null, null, "system", "system", null, "", false);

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
        verify(signRequestService, times(1)).sign(signRequest, "", "sealCert", "default", null, null, "system", "system", null, "", false);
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
        Recipient systemRecipient = recipient(10L, systemUser);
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
        SignRequest signRequest = signRequest(100L, signBook);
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
        SignRequest signRequest = signRequest(100L, signBook);
        signRequest.setAuditTrail(new AuditTrail());
        signBook.getSignRequests().add(signRequest);

        SignRequestService signRequestService = mock(SignRequestService.class);
        UserService userService = mock(UserService.class);
        when(signRequestService.getById(100L)).thenReturn(signRequest);
        when(userService.getSignRequestParamsesFromJson("[]", "user")).thenReturn(List.of());
        when(signRequestService.sign(signRequest, "", "imageStamp", null, null, null,
                "user", "user", null, null, false)).thenAnswer(invocation -> {
            liveWorkflow.setCurrentStep(autoSignStep);
            return StepStatus.completed;
        });
        when(signRequestService.isCurrentStepCompleted(signRequest)).thenReturn(true);

        SignBookService service = mock(SignBookService.class, CALLS_REAL_METHODS);
        ReflectionTestUtils.setField(service, "globalProperties", new GlobalProperties());
        ReflectionTestUtils.setField(service, "signRequestService", signRequestService);
        ReflectionTestUtils.setField(service, "userService", userService);

        StepStatus stepStatus = service.initSign(100L, "[]", null, null, "", "imageStamp", null,
                null, "user", "user", false);

        assertThat(stepStatus).isEqualTo(StepStatus.completed);
        verify(service, never()).pendingSignBook(eq(signBook), isNull(), eq("user"), eq("user"), eq(false), eq(true));
    }

    @Test
    void keepsUserSignatureSuccessfulWhenNextAutomaticStepFails() throws Exception {
        SignBookService signBookService = mock(SignBookService.class);
        when(signBookService.initSign(100L, "[]", null, null, "", "imageStamp", null,
                null, "user", "user", false)).thenReturn(StepStatus.completed);
        doThrow(new EsupSignatureRuntimeException("automatic signature failed"))
                .when(signBookService).pendingAutoSignAfterUserSignature(100L, "user", "user");
        SignBookSigningService signingService = new SignBookSigningService(signBookService, mock(ObjectMapper.class));

        StepStatus stepStatus = signingService.initSign(100L, "[]", null, null, "", "imageStamp", null,
                null, "user", "user", false);

        assertThat(stepStatus).isEqualTo(StepStatus.completed);
        verify(signBookService).pendingAutoSignAfterUserSignature(100L, "user", "user");
    }

    @Test
    void startsWorkflowOwnStepsWhenCallerProvidesNoStep() throws Exception {
        User creator = new User();
        creator.setId(2L);
        creator.setEppn("creator");

        Workflow workflow = new Workflow();
        workflow.setId(7L);
        workflow.getWorkflowSteps().add(new WorkflowStep());
        LiveWorkflow liveWorkflow = new LiveWorkflow();
        liveWorkflow.setWorkflow(workflow);
        SignBook signBook = new SignBook();
        signBook.setId(42L);
        signBook.setCreateBy(creator);
        signBook.setStatus(SignRequestStatus.draft);
        signBook.setLiveWorkflow(liveWorkflow);
        signBook.getSignRequests().add(signRequest(100L, signBook));

        SignRequestService signRequestService = mock(SignRequestService.class);
        UserService userService = mock(UserService.class);
        WorkflowService workflowService = mock(WorkflowService.class);
        TargetService targetService = mock(TargetService.class);
        UserPropertieService userPropertieService = mock(UserPropertieService.class);
        DataService dataService = mock(DataService.class);
        LogService logService = mock(LogService.class);
        when(userService.getByEppn("creator")).thenReturn(creator);
        when(userService.getSchedulerUser()).thenReturn(creator);
        when(logService.create(any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any())).thenReturn(new Log());
        when(workflowService.computeWorkflow(workflow, List.of(), "creator", false)).thenReturn(workflow);
        LiveWorkflowStep importedStep = new LiveWorkflowStep();
        doAnswer(invocation -> {
            liveWorkflow.getLiveWorkflowSteps().add(importedStep);
            return null;
        }).when(workflowService).importWorkflow(signBook, workflow, List.of(), "creator");

        SignBookService service = mock(SignBookService.class, CALLS_REAL_METHODS);
        ReflectionTestUtils.setField(service, "signRequestService", signRequestService);
        ReflectionTestUtils.setField(service, "userService", userService);
        ReflectionTestUtils.setField(service, "workflowService", workflowService);
        ReflectionTestUtils.setField(service, "targetService", targetService);
        ReflectionTestUtils.setField(service, "userPropertieService", userPropertieService);
        ReflectionTestUtils.setField(service, "dataService", dataService);
        ReflectionTestUtils.setField(service, "logService", logService);
        doReturn(signBook).when(service).getById(42L);
        doNothing().when(service).pendingSignBook(signBook, null, "creator", "creator", false, true);

        service.initSignBookWorkflow(42L, List.of(), null, "creator", "creator", true, true);

        assertThat(signBook.getStatus()).isEqualTo(SignRequestStatus.draft);
        assertThat(liveWorkflow.getLiveWorkflowSteps()).containsExactly(importedStep);
        verify(service).pendingSignBook(signBook, null, "creator", "creator", false, true);
    }

    @Test
    void completesSignBookWhenNeitherCallerNorWorkflowProvidesAStep() throws Exception {
        User creator = new User();
        creator.setId(2L);
        creator.setEppn("creator");

        Workflow workflow = new Workflow();
        workflow.setId(7L);
        LiveWorkflow liveWorkflow = new LiveWorkflow();
        liveWorkflow.setWorkflow(workflow);
        SignBook signBook = new SignBook();
        signBook.setId(42L);
        signBook.setCreateBy(creator);
        signBook.setStatus(SignRequestStatus.draft);
        signBook.setLiveWorkflow(liveWorkflow);
        signBook.getSignRequests().add(signRequest(100L, signBook));

        SignRequestService signRequestService = mock(SignRequestService.class);
        UserService userService = mock(UserService.class);
        WorkflowService workflowService = mock(WorkflowService.class);
        DataService dataService = mock(DataService.class);
        LogService logService = mock(LogService.class);
        when(userService.getSchedulerUser()).thenReturn(creator);
        when(logService.create(any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any())).thenReturn(new Log());

        SignBookService service = mock(SignBookService.class, CALLS_REAL_METHODS);
        ReflectionTestUtils.setField(service, "signRequestService", signRequestService);
        ReflectionTestUtils.setField(service, "userService", userService);
        ReflectionTestUtils.setField(service, "workflowService", workflowService);
        ReflectionTestUtils.setField(service, "dataService", dataService);
        ReflectionTestUtils.setField(service, "logService", logService);
        doReturn(signBook).when(service).getById(42L);

        service.initSignBookWorkflow(42L, List.of(), null, "creator", "creator", true, true);

        assertThat(signBook.getStatus()).isEqualTo(SignRequestStatus.completed);
        verify(workflowService, never()).computeWorkflow(any(), any());
    }

    private SignRequestParams signRequestParams(int page, int x, int y) {
        SignRequestParams params = new SignRequestParams();
        params.setSignPageNumber(page);
        params.setxPos(x);
        params.setyPos(y);
        return params;
    }

    private SignRequest signRequest(Long id, SignBook signBook) {
        SignRequest signRequest = new SignRequest();
        signRequest.setId(id);
        signRequest.setStatus(SignRequestStatus.draft);
        signRequest.setParentSignBook(signBook);
        return signRequest;
    }

    private User externalUser(Long id, String email, String phone) {
        User user = new User();
        user.setId(id);
        user.setEmail(email);
        user.setPhone(phone);
        user.setUserType(UserType.external);
        return user;
    }

    private Recipient recipient(Long id, User user) {
        Recipient recipient = new Recipient();
        recipient.setId(id);
        recipient.setUser(user);
        return recipient;
    }
}
