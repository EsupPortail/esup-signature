package org.esupportail.esupsignature.service;

import org.esupportail.esupsignature.repository.WorkflowRepository;

import org.springframework.context.MessageSource;
import com.fasterxml.jackson.databind.json.JsonMapper;
import org.springframework.mock.web.MockHttpSession;
import org.esupportail.esupsignature.service.utils.StepStatus;
import org.esupportail.esupsignature.entity.enums.SignType;
import org.esupportail.esupsignature.entity.enums.ReportStatus;
import java.util.ArrayList;
import java.time.ZoneId;
import java.time.LocalDate;
import java.util.Date;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.esupportail.esupsignature.repository.SignBookRepository;
import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.config.sms.SmsProperties;
import org.esupportail.esupsignature.entity.*;
import org.esupportail.esupsignature.entity.enums.ArchiveStatus;
import org.esupportail.esupsignature.entity.enums.ExternalAuth;
import org.esupportail.esupsignature.entity.enums.SignRequestStatus;
import org.esupportail.esupsignature.entity.enums.UiParams;
import org.esupportail.esupsignature.entity.enums.UserType;
import org.esupportail.esupsignature.dto.ws.RecipientWsDto;
import org.esupportail.esupsignature.dto.ws.ComputedWorkflowDto;
import org.esupportail.esupsignature.service.security.otp.OtpService;
import org.esupportail.esupsignature.dto.page.user.signbook.SignBookDateFilters;
import org.esupportail.esupsignature.dto.page.user.signbook.SignBookFullDto;
import org.esupportail.esupsignature.dto.projection.jpa.StepSignLevelProjection;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Answers.CALLS_REAL_METHODS;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class SignBookServiceTest {

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({
            "pending, true, false, true, true", "completed, true, false, true, true",
            "exported, true, false, true, true", "draft, true, false, false, false",
            "uploading, true, false, false, false", "pending, false, false, false, false",
            "pending, false, true, false, true", "completed, false, true, false, true",
            "exported, false, true, false, true", "draft, false, true, false, false",
            "uploading, false, true, false, false", "pending, true, true, true, true"
    })
    void addingExternalObserverAfterCreationCanSendAccessMailWhenCreationNotificationsAreDisabled(
            SignRequestStatus status, boolean enabled, boolean afterCreation,
            boolean expectedInternal, boolean expectedExternal) {
        SignBookService service = mock(SignBookService.class, CALLS_REAL_METHODS);
        UserService userService = mock(UserService.class);
        OtpService otpService = mock(OtpService.class);
        GlobalProperties properties = new GlobalProperties();
        properties.setSendCreationMailToViewers(enabled);
        ReflectionTestUtils.setField(service, "userService", userService);
        ReflectionTestUtils.setField(service, "otpService", otpService);
        ReflectionTestUtils.setField(service, "globalProperties", properties);
        SignBook book = new SignBook();
        book.setId(42L);
        book.setStatus(status);
        book.setLiveWorkflow(new LiveWorkflow());
        book.setCreateBy(new User());
        doReturn(book).when(service).getById(42L);
        User internal = new User();
        internal.setId(1L);
        internal.setEppn("internal");
        internal.setEmail("internal@example.org");
        internal.setUserType(UserType.ldap);
        User external = new User();
        external.setId(2L);
        external.setEppn("external");
        external.setEmail("external@example.org");
        external.setUserType(UserType.external);
        for (User user : List.of(internal, external)) {
            when(userService.getUserByEmail(user.getEmail())).thenReturn(user);
            when(userService.getByEppn(user.getEppn())).thenReturn(user);
        }

        for (int attempt = 0; attempt < 2; attempt++) {
            if (afterCreation) {
                service.addViewers(42L, List.of(internal.getEmail(), external.getEmail()), true);
            } else {
                service.addViewers(42L, List.of(internal.getEmail(), external.getEmail()));
            }
        }

        if (expectedInternal) {
            verify(otpService).sendViewerNotifications(book, List.of(internal.getEmail()));
        } else {
            verify(otpService, never()).sendViewerNotifications(book, List.of(internal.getEmail()));
        }
        if (expectedExternal) {
            verify(otpService).sendViewerNotifications(book, List.of(external.getEmail()));
        } else {
            verify(otpService, never()).sendViewerNotifications(book, List.of(external.getEmail()));
        }
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
    void startingCircuitInvitesExternalObserversAfterItBecomesPending(boolean notify) throws Exception {
        SignBookService service = mock(SignBookService.class, CALLS_REAL_METHODS);
        SignRequestService signRequestService = mock(SignRequestService.class);
        UserService userService = mock(UserService.class);
        OtpService otpService = mock(OtpService.class);
        org.esupportail.esupsignature.service.mail.MailService mailService =
                mock(org.esupportail.esupsignature.service.mail.MailService.class);
        ReflectionTestUtils.setField(service, "signRequestService", signRequestService);
        ReflectionTestUtils.setField(service, "userService", userService);
        ReflectionTestUtils.setField(service, "otpService", otpService);
        ReflectionTestUtils.setField(service, "mailService", mailService);
        ReflectionTestUtils.setField(service, "logService", mock(LogService.class));
        User creator = new User();
        creator.setId(1L);
        when(userService.getByEppn("creator")).thenReturn(creator);
        SignBook book = new SignBook();
        book.setId(42L);
        book.setStatus(SignRequestStatus.draft);
        LiveWorkflow workflow = new LiveWorkflow();
        workflow.setCurrentStep(new LiveWorkflowStep());
        book.setLiveWorkflow(workflow);
        SignRequest request = new SignRequest();
        request.setStatus(SignRequestStatus.draft);
        book.getSignRequests().add(request);
        when(signRequestService.pendingSignRequest(request, "creator")).thenReturn(true);
        doAnswer(invocation -> {
            assertThat(book.getStatus()).isEqualTo(SignRequestStatus.pending);
            return null;
        }).when(otpService).sendExternalViewerOtps(book, null);

        service.pendingSignBook(book, null, "creator", "creator", false, notify);

        if (notify) {
            verify(mailService).sendCCAlert(book, null);
            verify(otpService).sendExternalViewerOtps(book, null);
        } else {
            verify(mailService, never()).sendCCAlert(any(), any());
            verify(otpService, never()).sendExternalViewerOtps(any(), any());
        }
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
    void resumeInvitesObserversOnlyForTheCurrentPendingStep(boolean currentStep) {
        SignRequestService service = mock(SignRequestService.class, CALLS_REAL_METHODS);
        SignBookRepository signBookRepository = mock(SignBookRepository.class);
        OtpService otpService = mock(OtpService.class);
        org.esupportail.esupsignature.service.mail.MailService mailService =
                mock(org.esupportail.esupsignature.service.mail.MailService.class);
        ReflectionTestUtils.setField(service, "signBookRepository", signBookRepository);
        ReflectionTestUtils.setField(service, "otpService", otpService);
        ReflectionTestUtils.setField(service, "mailService", mailService);
        ReflectionTestUtils.setField(service, "dataService", mock(DataService.class));
        SignBook book = new SignBook();
        book.setId(42L);
        book.setStatus(SignRequestStatus.pending);
        LiveWorkflow workflow = new LiveWorkflow();
        LiveWorkflowStep step = new LiveWorkflowStep();
        step.setId(10L);
        workflow.setCurrentStep(step);
        book.setLiveWorkflow(workflow);
        when(signBookRepository.findByIdForUpdate(42L)).thenReturn(Optional.of(book));
        Long stepId = 11L;
        if (currentStep) {
            stepId = 10L;
        }

        service.sendResumeNotifications(42L, stepId, "creator");

        if (currentStep) {
            verify(otpService).sendViewerNotifications(book, null);
        } else {
            verifyNoInteractions(otpService, mailService);
        }
    }

    @Test
    void viewerSessionIsRestrictedToItsInvitationAndCannotSign() {
        SignBookService service = mock(SignBookService.class, CALLS_REAL_METHODS);
        OtpService otpService = mock(OtpService.class);
        ReflectionTestUtils.setField(service, "otpService", otpService);
        org.springframework.mock.web.MockHttpServletRequest request = new org.springframework.mock.web.MockHttpServletRequest();
        request.getSession().setAttribute(OtpService.AUTHENTICATED_OTP_URL, "viewer-link");
        org.springframework.web.context.request.RequestContextHolder.setRequestAttributes(
                new org.springframework.web.context.request.ServletRequestAttributes(request));
        org.springframework.security.core.context.SecurityContextHolder.getContext().setAuthentication(
                new org.springframework.security.authentication.TestingAuthenticationToken("viewer", null, "ROLE_OTP_VIEWER"));
        when(otpService.isAuthenticatedLinkAllowed("viewer-link", 42L, false)).thenReturn(true);
        try {
            assertThat(service.allowsOtpSession(42L, false)).isTrue();
            assertThat(service.allowsOtpSession(43L, false)).isFalse();
            assertThat(service.allowsOtpSession(42L, true)).isFalse();
            when(otpService.isAuthenticatedLinkAllowed("viewer-link", 42L, false)).thenReturn(false);
            assertThat(service.allowsOtpSession(42L, false)).isFalse();
            verify(otpService, never()).isAuthenticatedLinkAllowed(any(), any(), eq(true));
        } finally {
            org.springframework.web.context.request.RequestContextHolder.resetRequestAttributes();
            org.springframework.security.core.context.SecurityContextHolder.clearContext();
        }
    }

    @Test
    void wizardTagParametersCannotModifyFinishedRequests() {
        SignBook signBook = new SignBook();
        signBook.setStatus(org.esupportail.esupsignature.entity.enums.SignRequestStatus.completed);
        SignBookService service = mock(SignBookService.class, CALLS_REAL_METHODS);
        doReturn(signBook).when(service).getById(1L);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.createSelfSignBook(1L, "owner", true, List.of(2L)))
                .hasMessage("signbooks.tags.error.readOnly");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.startFastSignBook(1L, false, List.of(), "owner", "owner", true, false, false, true, List.of(2L)))
                .hasMessage("signbooks.tags.error.readOnly");
        assertThat(signBook.getTags()).isEmpty();
    }

    @Test
    void requestTagUpdatesValidateBeforeReplacingAssociationsAndRejectFinishedRequests() {
        SignBook signBook = new SignBook();
        signBook.setStatus(org.esupportail.esupsignature.entity.enums.SignRequestStatus.draft);
        org.esupportail.esupsignature.entity.Tag existing = new org.esupportail.esupsignature.entity.Tag("Existing", "blue");
        signBook.getTags().add(existing);
        TagService tagService = mock(TagService.class);
        when(tagService.resolveRequestTags(signBook, List.of(9L))).thenThrow(new IllegalArgumentException("signbooks.tags.error.forbidden"));
        SignBookService service = mock(SignBookService.class, CALLS_REAL_METHODS);
        doReturn(signBook).when(service).getById(1L);
        ReflectionTestUtils.setField(service, "tagService", tagService);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.updateSignBook(1L, "Changed", "", List.of(), true, List.of(9L)))
                .hasMessage("signbooks.tags.error.forbidden");
        assertThat(signBook.getTags()).containsExactly(existing);
        assertThat(signBook.getSubject()).isNull();
        verify(service, never()).updateSignBook(1L, "Changed", "", List.of());
        signBook.setStatus(org.esupportail.esupsignature.entity.enums.SignRequestStatus.completed);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.updateSignBook(1L, "Changed", "", List.of(), true, List.of()))
                .hasMessage("signbooks.tags.error.readOnly");
        assertThat(signBook.getTags()).containsExactly(existing);
    }

    @Test
    void standaloneTagBranchesAreAppliedByTheAuthorizedPageQuery() {
        User user = new User();
        UserService userService = mock(UserService.class);
        when(userService.getByEppn("owner")).thenReturn(user);
        SignBookRepository repository = mock(SignBookRepository.class);
        PageRequest pageable = PageRequest.of(0, 1);
        when(repository.findCompleted(eq(user), any(), any(), eq(SignBookDateFilters.NONE), eq(pageable), eq(true), eq(List.of(-1L)), eq(List.of(2L, 4L)), eq(2))).thenReturn(Page.empty(pageable));
        SignBookService service = mock(SignBookService.class, CALLS_REAL_METHODS);
        ReflectionTestUtils.setField(service, "userService", userService);
        ReflectionTestUtils.setField(service, "workflowRepository", mock(WorkflowRepository.class));
        ReflectionTestUtils.setField(service, "signBookRepository", repository);
        ReflectionTestUtils.setField(service, "logService", mock(LogService.class));
        assertThat(service.getSignBookListItems("owner", "owner", "completed", null, null, null, null, null, "equal", SignBookDateFilters.NONE, pageable, List.of(List.of(2L), List.of(4L)))).isEmpty();
        verify(repository).findCompleted(eq(user), any(), any(), eq(SignBookDateFilters.NONE), eq(pageable), eq(true), eq(List.of(-1L)), eq(List.of(2L, 4L)), eq(2));
    }

    @Test
    void managerTagFiltersOnlyCheckTheManagedWorkflow() {
        Tag tag = new Tag("CRM", "blue");
        tag.setId(2L);
        Workflow workflow = new Workflow();
        workflow.setId(42L);
        workflow.setTags(List.of(tag));
        WorkflowRepository repository = mock(WorkflowRepository.class);
        when(repository.findByIdInWithTags(Set.of(42L))).thenReturn(List.of(workflow));
        SignBookService service = mock(SignBookService.class, CALLS_REAL_METHODS);
        ReflectionTestUtils.setField(service, "workflowRepository", repository);
        ReflectionTestUtils.setField(service, "logService", mock(LogService.class));
        PageRequest pageable = PageRequest.of(1, 10);
        doReturn(Page.empty(pageable)).when(service).getSignBooksForManagers(null, null, 42L,
                null, null, null, "equal", SignBookDateFilters.NONE, pageable, "manager", true);

        assertThat(service.getSignBooksForManagersListItems(null, null, 42L, null, null, null,
                "equal", SignBookDateFilters.NONE, pageable, "manager", true, List.of(List.of(2L), List.of(3L)))).isEmpty();
        verify(service, never()).getSignBooksForManagers(null, null, 42L,
                null, null, null, "equal", SignBookDateFilters.NONE, pageable, "manager", true);

        assertThat(service.getSignBooksForManagersListItems(null, null, 42L, null, null, null,
                "equal", SignBookDateFilters.NONE, pageable, "manager", true, List.of(List.of(1L, 2L)))).isEmpty();
        verify(service).getSignBooksForManagers(null, null, 42L,
                null, null, null, "equal", SignBookDateFilters.NONE, pageable, "manager", true);
        verify(repository, times(2)).findByIdInWithTags(Set.of(42L));
        verifyNoMoreInteractions(repository);
    }

    @Test
    void tagColumnFiltersIntersectBranchesBeforeQueryingTheAuthorizedPage() {
        User user = new User();
        UserService userService = mock(UserService.class);
        when(userService.getByEppn("owner")).thenReturn(user);
        WorkflowRepository workflowRepository = mock(WorkflowRepository.class);
        when(workflowRepository.findIdsByTagIds(List.of(2L, 3L))).thenReturn(List.of(10L, 11L));
        when(workflowRepository.findIdsByTagIds(List.of(4L))).thenReturn(List.of(11L, 12L));
        SignBookRepository signBookRepository = mock(SignBookRepository.class);
        PageRequest pageable = PageRequest.of(1, 10);
        when(signBookRepository.findCompleted(eq(user), any(), any(), eq(SignBookDateFilters.NONE), eq(pageable), eq(true), eq(List.of(11L)), eq(List.of(2L, 3L, 4L)), eq(2))).thenReturn(Page.empty(pageable));
        SignBookService signBookService = mock(SignBookService.class, CALLS_REAL_METHODS);
        ReflectionTestUtils.setField(signBookService, "userService", userService);
        ReflectionTestUtils.setField(signBookService, "workflowRepository", workflowRepository);
        ReflectionTestUtils.setField(signBookService, "signBookRepository", signBookRepository);
        ReflectionTestUtils.setField(signBookService, "logService", mock(LogService.class));
        assertThat(signBookService.getSignBookListItems("owner", "owner", "completed", null, null, null, null, null, "equal", SignBookDateFilters.NONE, pageable, List.of(List.of(2L, 3L), List.of(4L)))).isEmpty();
        verify(signBookRepository).findCompleted(eq(user), any(), any(), eq(SignBookDateFilters.NONE), eq(pageable), eq(true), eq(List.of(11L)), eq(List.of(2L, 3L, 4L)), eq(2));
        clearInvocations(signBookRepository);
        assertThat(signBookService.getSignBookListItems("owner", "owner", "completed", null, null, null, null, null, "equal", SignBookDateFilters.NONE, pageable, List.of(List.of()))).isEmpty();
        verifyNoInteractions(signBookRepository);
    }

    @Test
    void signatureLevelsAreLoadedOnceForThePageAndOnlyAssignedToSignedSteps() {
        LogService logs = mock(LogService.class);
        SignBookService service = mock(SignBookService.class, CALLS_REAL_METHODS);
        ReflectionTestUtils.setField(service, "logService", logs);
        SignBookFullDto first = new SignBookFullDto();
        first.setId(10L);
        first.setSignRequestCount(1);
        SignBookFullDto second = new SignBookFullDto();
        second.setId(20L);
        second.setSignRequestCount(1);
        SignBookFullDto.ParticipantDto recipient = new SignBookFullDto.ParticipantDto("user@example.org", "User", "signed");
        SignBookFullDto.ParticipantStepDto signed = new SignBookFullDto.ParticipantStepDto(1, List.of(recipient));
        SignBookFullDto.ParticipantStepDto pending = new SignBookFullDto.ParticipantStepDto(2, List.of(new SignBookFullDto.ParticipantDto("other@example.org", "Other", "pending")));
        first.setParticipantSteps(List.of(signed, pending));
        second.setParticipantSteps(List.of(new SignBookFullDto.ParticipantStepDto(1, List.of(recipient))));
        StepSignLevelProjection level = mock(StepSignLevelProjection.class);
        when(level.getSignBookId()).thenReturn(10L);
        when(level.getStepNumber()).thenReturn(1);
        when(level.getWithCertificate()).thenReturn(true);
        when(logs.getStepSignLevels(List.of(10L, 20L))).thenReturn(List.of(level));

        SignBookFullDto multipleDocuments = new SignBookFullDto();
        multipleDocuments.setId(30L);
        multipleDocuments.setSignRequestCount(2);
        multipleDocuments.setParticipantSteps(List.of(new SignBookFullDto.ParticipantStepDto(1, List.of(recipient))));

        ReflectionTestUtils.invokeMethod(service, "populateStepSignLevels", List.of(first, second, multipleDocuments));

        verify(logs, times(1)).getStepSignLevels(List.of(10L, 20L));
        assertThat(signed.getSignLevels()).containsExactly("advanced");
        assertThat(multipleDocuments.getParticipantSteps().get(0).getSignLevels()).isEmpty();
        assertThat(pending.getSignLevels()).isEmpty();
        assertThat(second.getParticipantSteps().get(0).getSignLevels()).isEmpty();
    }

    @Test
    void massSignChecksTheWholeSelectionBeforeCreatingTheReport() {
        SignRequestService requests = mock(SignRequestService.class);
        ReportService reports = mock(ReportService.class);
        SignBookService service = mock(SignBookService.class, CALLS_REAL_METHODS);
        ReflectionTestUtils.setField(service, "signRequestService", requests);
        ReflectionTestUtils.setField(service, "reportService", reports);
        ReflectionTestUtils.setField(service, "objectMapper", new JsonMapper());

        SignRequest first = mock(SignRequest.class, RETURNS_DEEP_STUBS);
        SignRequest second = mock(SignRequest.class, RETURNS_DEEP_STUBS);
        when(requests.getById(1L)).thenReturn(first);
        when(requests.getById(2L)).thenReturn(second);
        when(first.getParentSignBook().getId()).thenReturn(7L);
        when(second.getParentSignBook().getId()).thenReturn(8L);
        doReturn(true).when(service).checkUserViewRights("signer", "signer", 7L);
        doReturn(false).when(service).checkUserViewRights("signer", "signer", 8L);

        assertThatThrownBy(() -> service.initMassSign("signer", "signer", "[\"1\",\"2\"]",
                new MockHttpSession(), null, "imageStamp", null)).isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(reports);
    }

    @Test
    void massSignChecksEachDocumentWithoutAttachingStepParams() throws Exception {
        SignRequestService requestService = mock(SignRequestService.class);
        ReportService reportService = mock(ReportService.class);
        MessageSource messages = mock(MessageSource.class);
        SignBookService service = mock(SignBookService.class, CALLS_REAL_METHODS);
        ReflectionTestUtils.setField(service, "signRequestService", requestService);
        ReflectionTestUtils.setField(service, "reportService", reportService);
        ReflectionTestUtils.setField(service, "messageSource", messages);
        ReflectionTestUtils.setField(service, "objectMapper", new JsonMapper());

        SignRequest first = mock(SignRequest.class, RETURNS_DEEP_STUBS);
        SignRequest second = mock(SignRequest.class, RETURNS_DEEP_STUBS);
        User user = new User();
        user.setEppn("signer");
        Recipient recipient = new Recipient();
        recipient.setUser(user);
        for (SignRequest request : List.of(first, second)) {
            when(request.getStatus()).thenReturn(SignRequestStatus.pending);
            when(request.getParentSignBook().getLiveWorkflow().getCurrentStep().getRecipients()).thenReturn(List.of(recipient));
            when(request.getParentSignBook().getLiveWorkflow().getCurrentStep().getSignType())
                    .thenReturn(SignType.visa);
        }
        when(first.getId()).thenReturn(1L);
        when(second.getId()).thenReturn(2L);
        when(first.getParentSignBook().getId()).thenReturn(7L);
        when(first.getParentSignBook().getSignRequests()).thenReturn(List.of(first, second));
        doReturn(true).when(service).checkUserViewRights("signer", "signer", 7L);
        when(requestService.getById(1L)).thenReturn(first);
        List<SignRequestParams> originalParams = new java.util.ArrayList<>();
        when(first.getSignRequestParams()).thenReturn(originalParams);
        when(requestService.getCurrentStepSignRequestParams(first, "signer")).thenReturn(List.of(new SignRequestParams()));
        when(requestService.getCurrentStepSignRequestParams(second, "signer")).thenReturn(List.of());
        Report report = new Report();
        report.setId(3L);
        when(reportService.createReport("signer")).thenReturn(report);

        service.initMassSign("signer", "signer", "[\"1\"]", new MockHttpSession(), null, "imageStamp", null);

        assertThat(originalParams).isEmpty();
        verify(service, never()).initSign(anyLong(), any(), any(), any(), any(), any(), any(), any(), any(), any(), anyBoolean());
        verify(reportService).addSignRequestToReport(3L, 1L, ReportStatus.cancelled, "signer");
        verify(reportService).addSignRequestToReport(3L, 2L, ReportStatus.noSignField, "signer");
    }

    @Test
    void massSignLogsAndPreservesSpecificReason() throws Exception {
        SignBookService service = mock(SignBookService.class, CALLS_REAL_METHODS);
        SignRequestService signRequestService = mock(SignRequestService.class);
        ReportService reportService = mock(ReportService.class);
        MessageSource messageSource = mock(MessageSource.class);
        ReflectionTestUtils.setField(service, "signRequestService", signRequestService);
        ReflectionTestUtils.setField(service, "reportService", reportService);
        ReflectionTestUtils.setField(service, "messageSource", messageSource);
        ReflectionTestUtils.setField(service, "objectMapper", new JsonMapper());
        SignRequest signRequest = mock(SignRequest.class, RETURNS_DEEP_STUBS);
        when(signRequest.getStatus()).thenReturn(SignRequestStatus.pending);
        when(signRequest.getParentSignBook().getId()).thenReturn(7L);
        when(signRequest.getParentSignBook().getSignRequests()).thenReturn(List.of(signRequest));
        when(signRequest.getParentSignBook().getLiveWorkflow().getCurrentStep().getRecipients()).thenReturn(List.of());
        when(signRequestService.getById(1L)).thenReturn(signRequest);
        doReturn(true).when(service).checkUserViewRights("signer", "signer", 7L);
        Report report = new Report();
        report.setId(3L);
        when(reportService.createReport("signer")).thenReturn(report);
        when(messageSource.getMessage("report.massSign.userNotInCurrentStep", null, java.util.Locale.FRENCH))
                .thenReturn("User not in current step");
        ch.qos.logback.classic.Logger logger = (ch.qos.logback.classic.Logger)
                org.slf4j.LoggerFactory.getLogger(SignBookService.class);
        ch.qos.logback.core.read.ListAppender<ch.qos.logback.classic.spi.ILoggingEvent> listAppender =
                new ch.qos.logback.core.read.ListAppender<>();
        listAppender.start();
        logger.addAppender(listAppender);
        try {
            assertThat(service.initMassSign("signer", "signer", "[\"1\"]", new MockHttpSession(),
                    "secret-password", "nexuCert", null)).isEqualTo("User not in current step");
            assertThat(listAppender.list).anySatisfy(event -> {
                assertThat(event.getLevel()).isEqualTo(ch.qos.logback.classic.Level.WARN);
                assertThat(event.getFormattedMessage()).contains("reportId=3", "signWith=nexuCert",
                        "stepStatuses=[]", "reason=User not in current step")
                        .doesNotContain("secret-password");
            });
        } finally {
            logger.detachAppender(listAppender);
            listAppender.stop();
        }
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
        when(repository.findByViewersContaining(eq(user), eq(recipient), eq("workflow"), eq("%contrat%"), eq(creator), any(Date.class), any(Date.class), eq(SignBookDateFilters.NONE), eq(pageable), eq(false), eq(List.of(-1L)), eq(List.of(-1L)), eq(0)))
                .thenReturn(expected);
        SignBookService service = mock(SignBookService.class, CALLS_REAL_METHODS);
        ReflectionTestUtils.setField(service, "userService", userService);
        ReflectionTestUtils.setField(service, "signBookRepository", repository);

        Page<SignBook> result = service.getSignBooks("viewer", "viewer", "followByMe", "recipient@example.org", "workflow", "Contrat", "creator", "2026-11-02", pageable);

        assertThat(result).isSameAs(expected);
        ArgumentCaptor<Date> startDate = ArgumentCaptor.forClass(Date.class);
        ArgumentCaptor<Date> endDate = ArgumentCaptor.forClass(Date.class);
        verify(repository).findByViewersContaining(eq(user), eq(recipient), eq("workflow"), eq("%contrat%"), eq(creator), startDate.capture(), endDate.capture(), eq(SignBookDateFilters.NONE), eq(pageable), eq(false), eq(List.of(-1L)), eq(List.of(-1L)), eq(0));
        LocalDate filterDate = LocalDate.of(2026, 11, 2);
        assertThat(startDate.getValue().toInstant().atZone(ZoneId.systemDefault()).toLocalDate()).isEqualTo(filterDate);
        assertThat(endDate.getValue().toInstant().atZone(ZoneId.systemDefault()).toLocalDate()).isEqualTo(filterDate);
        assertThat(startDate.getValue()).isBefore(endDate.getValue());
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
    void ignoresRepeatedRefusalAfterLockingSignBook() {
        SignRequest signRequest = new SignRequest();
        signRequest.setId(42L);
        signRequest.setStatus(SignRequestStatus.refused);
        SignBook signBook = new SignBook();
        signBook.getSignRequests().add(signRequest);

        SignBookRepository signBookRepository = mock(SignBookRepository.class);
        when(signBookRepository.findBySignRequestIdForUpdate(42L)).thenReturn(Optional.of(signBook));
        SignBookService service = mock(SignBookService.class, CALLS_REAL_METHODS);
        ReflectionTestUtils.setField(service, "signBookRepository", signBookRepository);

        service.refuse(42L, "Déjà refusée", "user", "user");

        verify(signBookRepository).findBySignRequestIdForUpdate(42L);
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
        when(otpService.renewOtp(expiredOtp)).thenReturn(renewedOtp);

        SignBookService service = mock(SignBookService.class, CALLS_REAL_METHODS);
        ReflectionTestUtils.setField(service, "otpService", otpService);

        assertThat(service.renewOtp("expired-link")).isSameAs(renewedOtp);
        verify(otpService).renewOtp(expiredOtp);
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
        SignRequest signRequest = new SignRequest();
        signRequest.setId(100L);
        signRequest.setStatus(SignRequestStatus.draft);
        signRequest.setParentSignBook(signBook);
        signBook.getSignRequests().add(signRequest);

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
        ComputedWorkflowDto computedWorkflowDto = new ComputedWorkflowDto();
        when(workflowService.computeWorkflow(workflow, List.of(), "creator", false)).thenReturn(computedWorkflowDto);
        LiveWorkflowStep importedStep = new LiveWorkflowStep();
        doAnswer(invocation -> {
            liveWorkflow.getLiveWorkflowSteps().add(importedStep);
            return null;
        }).when(workflowService).importWorkflow(signBook, computedWorkflowDto, List.of(), "creator");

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
        SignRequest signRequest = new SignRequest();
        signRequest.setId(100L);
        signRequest.setStatus(SignRequestStatus.draft);
        signRequest.setParentSignBook(signBook);
        signBook.getSignRequests().add(signRequest);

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
