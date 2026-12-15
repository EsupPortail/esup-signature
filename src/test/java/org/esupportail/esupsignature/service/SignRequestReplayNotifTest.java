package org.esupportail.esupsignature.service;

import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.entity.*;
import org.esupportail.esupsignature.dto.page.user.signbook.SignBookFullDto;
import org.esupportail.esupsignature.entity.enums.SignRequestStatus;
import org.esupportail.esupsignature.entity.enums.UserType;
import org.esupportail.esupsignature.repository.SignBookRepository;
import org.esupportail.esupsignature.service.security.otp.OtpService;
import org.esupportail.esupsignature.service.mail.MailService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.DefaultTransactionStatus;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class SignRequestReplayNotifTest {
    private final SignRequestService service = mock(SignRequestService.class, CALLS_REAL_METHODS);
    private final MailService mailService = mock(MailService.class);
    private final UserService userService = mock(UserService.class);
    private final SignBook book = new SignBook();
    private final SignRequest request = new SignRequest();
    private final LiveWorkflowStep step = new LiveWorkflowStep();
    private final User creator = new User();

    @BeforeEach
    void setUp() {
        GlobalProperties properties = new GlobalProperties();
        properties.setHoursBeforeRefreshNotif(24);
        ReflectionTestUtils.setField(service, "globalProperties", properties);
        ReflectionTestUtils.setField(service, "userService", userService);
        ReflectionTestUtils.setField(service, "mailService", mailService);
        creator.setEppn("creator");
        creator.setEmail("creator@example.org");
        request.setCreateBy(creator);
        request.setParentSignBook(book);
        request.setStatus(SignRequestStatus.pending);
        book.setStatus(SignRequestStatus.pending);
        book.setCreateDate(Date.from(Instant.now().minus(25, ChronoUnit.HOURS)));
        LiveWorkflow liveWorkflow = new LiveWorkflow();
        liveWorkflow.setCurrentStep(step);
        book.setLiveWorkflow(liveWorkflow);
        Recipient recipient = new Recipient();
        User signer = new User();
        signer.setEmail(creator.getEmail());
        recipient.setUser(signer);
        recipient.setSigned(false);
        step.getRecipients().add(recipient);
        SignBookRepository signBookRepository = mock(SignBookRepository.class);
        when(signBookRepository.findBySignRequestIdForUpdate(1L)).thenReturn(Optional.of(book));
        ReflectionTestUtils.setField(service, "signBookRepository", signBookRepository);
        doReturn(request).when(service).getById(1L);
    }

    private void prepareAutoReplay() {
        Workflow workflow = new Workflow();
        workflow.setNbDaysBeforeAutoReplay(2);
        book.getLiveWorkflow().setWorkflow(workflow);
        book.setUpdateDate(Date.from(Instant.now().minus(3, ChronoUnit.DAYS)));
        book.getSignRequests().add(request);
        SignBookRepository signBookRepository = mock(SignBookRepository.class);
        when(signBookRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(book));
        ReflectionTestUtils.setField(service, "signBookRepository", signBookRepository);
    }

    @Test
    void autoReplaySendsOncePerBookAndDoesNotRepeatAfterNotification() throws Exception {
        prepareAutoReplay();
        SignRequest secondRequest = new SignRequest();
        secondRequest.setStatus(SignRequestStatus.pending);
        book.getSignRequests().add(secondRequest);
        doAnswer(invocation -> {
            book.setLastNotifDate(new Date());
            return null;
        }).when(mailService).sendSignRequestReplayAlert(anyList(), eq(request));
        service.autoReplaySignBook(1L);
        service.autoReplaySignBook(1L);
        verify(mailService, times(1)).sendSignRequestReplayAlert(anyList(), eq(request));
    }

    @Test
    void autoReplayWaitsAfterRecentModificationOrNotification() throws Exception {
        prepareAutoReplay();
        Date oldDate = book.getUpdateDate();
        book.setLastNotifDate(new Date());
        service.autoReplaySignBook(1L);
        book.setLastNotifDate(oldDate);
        book.setUpdateDate(new Date());
        service.autoReplaySignBook(1L);
        verifyNoInteractions(mailService);
    }

    @Test
    void autoReplayExcludesExpiredAndFinishedBooks() throws Exception {
        prepareAutoReplay();
        book.setExpireDate(new Date());
        service.autoReplaySignBook(1L);
        book.setExpireDate(null);
        book.setStatus(SignRequestStatus.completed);
        service.autoReplaySignBook(1L);
        book.setStatus(SignRequestStatus.expired);
        service.autoReplaySignBook(1L);
        verifyNoInteractions(mailService);
    }

    @Test
    void autoReplayRequiresWorkflowAndPositiveDelay() throws Exception {
        prepareAutoReplay();
        Workflow workflow = book.getLiveWorkflow().getWorkflow();
        for (Integer days : java.util.Arrays.asList(null, 0, -1)) {
            workflow.setNbDaysBeforeAutoReplay(days);
            service.autoReplaySignBook(1L);
        }
        book.getLiveWorkflow().setWorkflow(null);
        service.autoReplaySignBook(1L);
        book.setLiveWorkflow(null);
        service.autoReplaySignBook(1L);
        verifyNoInteractions(mailService);
    }

    @Test
    void autoReplayUsesNotificationDateWhenModificationDateIsMissing() throws Exception {
        prepareAutoReplay();
        book.setUpdateDate(null);
        book.setLastNotifDate(Date.from(Instant.now().minus(3, ChronoUnit.DAYS)));
        book.setExpireDate(Date.from(Instant.now().plus(1, ChronoUnit.DAYS)));
        service.autoReplaySignBook(1L);
        verify(mailService).sendSignRequestReplayAlert(anyList(), eq(request));
    }

    @Test
    void autoReplaySkipsFinishedAndDeletedRequests() throws Exception {
        prepareAutoReplay();
        request.setStatus(SignRequestStatus.completed);
        service.autoReplaySignBook(1L);
        request.setStatus(SignRequestStatus.pending);
        request.setDeleted(true);
        service.autoReplaySignBook(1L);
        verifyNoInteractions(mailService);
    }

    @Test
    void autoReplayHandlesMissingDatesAndExcludesDeletedBooks() throws Exception {
        prepareAutoReplay();
        book.setUpdateDate(null);
        service.autoReplaySignBook(1L);
        book.setLastNotifDate(Date.from(Instant.now().minus(3, ChronoUnit.DAYS)));
        book.setDeleted(true);
        service.autoReplaySignBook(1L);
        verifyNoInteractions(mailService);
    }

    @Test
    void soleParticipantCannotReplayRegardlessOfDelay() throws Exception {
        step.getRecipients().getFirst().setUser(creator);
        assertThat(service.isSelfReplayBlocked(book, "creator")).isTrue();
        assertThat(service.canReplayNotifForSignBook(1L, null, "creator")).isFalse();
        assertUnavailable();
        book.setLastNotifDate(new Date());
        assertUnavailable();
    }

    @Test
    void participantCanReplayWhenStepHasOtherParticipants() throws Exception {
        Recipient participant = new Recipient();
        participant.setUser(creator);
        step.getRecipients().add(participant);
        assertThat(service.isReplayParticipant(book, "creator")).isTrue();
        assertThat(service.isSelfReplayBlocked(book, "creator")).isFalse();
        assertThat(service.replayNotif(1L, "creator")).isTrue();
        verify(mailService).sendSignRequestReplayAlert(List.of(creator.getEmail()), request);
    }

    @Test
    void displayedActionSendsOnlyToNotifiableRecipients() throws Exception {
        step.getRecipients().add(new Recipient());
        assertThat(isDisplayNotif("creator")).isTrue();
        assertThat(service.replayNotif(1L, "creator")).isTrue();
        verify(mailService).sendSignRequestReplayAlert(List.of(creator.getEmail()), request);
    }

    @Test
    void completedRequestInPendingBookCannotBeReplayed() throws Exception {
        request.setStatus(SignRequestStatus.completed);
        assertUnavailable();
    }

    @Test
    void noUnsignedRecipientCannotBeReplayed() throws Exception {
        step.getRecipients().getFirst().setSigned(true);
        assertUnavailable();
    }

    @Test
    void recipientWithoutEmailCannotBeReplayed() throws Exception {
        step.getRecipients().getFirst().getUser().setEmail(null);
        assertUnavailable();
    }

    @Test
    void recentReminderCannotBeReplayed() throws Exception {
        book.setLastNotifDate(new Date());
        assertUnavailable();
    }

    @Test
    void initialDelayAlsoAppliesBeforeFirstReminder() throws Exception {
        book.setCreateDate(new Date());
        assertUnavailable();
    }

    @Test
    void unrelatedUserCannotReplay() throws Exception {
        assertThat(service.canReplayNotif(request, "other")).isFalse();
        assertThat(isDisplayNotif("other")).isFalse();
        assertThat(service.replayNotif(1L, "other")).isFalse();
        verifyNoInteractions(mailService);
    }

    @Test
    void dashboardManagerCanReplayEvenWhenCreatorReplayIsDisabled() throws Exception {
        Workflow workflow = new Workflow();
        workflow.getDashboardRoles().add("ROLE_MANAGER");
        book.getLiveWorkflow().setWorkflow(workflow);
        User manager = new User();
        manager.setEmail("manager@example.org");
        manager.getRoles().add("ROLE_MANAGER");
        when(userService.getByEppn("manager")).thenReturn(manager);

        assertThat(service.canReplayNotif(request, "creator")).isFalse();
        assertThat(service.canReplayNotif(request, "manager")).isTrue();
        assertThat(isDisplayNotif("manager")).isTrue();
        assertThat(service.replayNotif(1L, "manager")).isTrue();
        verify(mailService).sendSignRequestReplayAlert(List.of(creator.getEmail()), request);
    }

    @Test
    void listSelectsPendingRequestsAndChecksEachCreator() {
        SignBookFullDto.SignRequestDocumentDto completed = new SignBookFullDto.SignRequestDocumentDto(
                1L, "Terminée", "completed", null, null, null, "creator");
        SignBookFullDto.SignRequestDocumentDto pending = new SignBookFullDto.SignRequestDocumentDto(
                2L, "En attente", "pending", null, null, null, "creator");
        SignBookFullDto.SignRequestDocumentDto other = new SignBookFullDto.SignRequestDocumentDto(
                3L, "Autre créateur", "pending", null, null, null, "other");
        SignBookFullDto dto = new SignBookFullDto();
        dto.setSignRequests(List.of(completed, pending, other));
        SignBookService books = mock(SignBookService.class, CALLS_REAL_METHODS);
        ReflectionTestUtils.setField(books, "signRequestService", service);

        ReflectionTestUtils.invokeMethod(books, "populateReplayEligibility", dto, book, "creator", creator);
        assertThat(dto.isDisplayNotif()).isTrue();
        assertThat(dto.getReplayableSignRequests()).containsExactly(pending);
        verify(service, never()).getById(anyLong());

        other.setCreateByEppn("creator");
        ReflectionTestUtils.invokeMethod(books, "populateReplayEligibility", dto, book, "creator", creator);
        assertThat(dto.getReplayableSignRequests()).containsExactly(pending, other);

        book.setLastNotifDate(new Date());
        ReflectionTestUtils.invokeMethod(books, "populateReplayEligibility", dto, book, "creator", creator);
        assertThat(dto.isDisplayNotif()).isFalse();
        assertThat(dto.getReplayableSignRequests()).isEmpty();
    }

    @Test
    void authorizationLoadsRequestAndReadsLazyAssociationsInsideTransaction() {
        AbstractPlatformTransactionManager transactionManager = new AbstractPlatformTransactionManager() {
            @Override
            protected Object doGetTransaction() { return new Object(); }
            @Override
            protected void doBegin(Object transaction, TransactionDefinition definition) { }
            @Override
            protected void doCommit(DefaultTransactionStatus status) { }
            @Override
            protected void doRollback(DefaultTransactionStatus status) { }
        };
        TransactionInterceptor interceptor = new TransactionInterceptor();
        interceptor.setTransactionManager(transactionManager);
        interceptor.setTransactionAttributeSource(new AnnotationTransactionAttributeSource());
        ProxyFactory factory = new ProxyFactory(service);
        factory.setProxyTargetClass(true);
        factory.addAdvice(interceptor);
        SignRequestService proxy = (SignRequestService) factory.getProxy();
        doAnswer(invocation -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isTrue();
            return request;
        }).when(service).getById(1L);
        SignBook lazyBook = mock(SignBook.class);
        request.setParentSignBook(lazyBook);
        when(lazyBook.getLiveWorkflow()).thenAnswer(invocation -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isTrue();
            return book.getLiveWorkflow();
        });

        assertThat(proxy.canReplayNotifById(1L, "creator")).isTrue();
        assertThat(proxy.canReplayNotifById(1L, "other")).isFalse();
        verify(lazyBook, atLeastOnce()).getLiveWorkflow();
        assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
    }

    @Test
    void restorationBypassesManualDelayAndDeduplicatesRecipients() throws Exception {
        book.setLastNotifDate(new Date());
        Recipient duplicate = new Recipient();
        duplicate.setUser(creator);
        step.getRecipients().add(duplicate);
        assertThat(isDisplayNotif("creator")).isFalse();
        service.sendReplayNotifications(request);
        verify(mailService, times(1)).sendSignRequestReplayAlert(List.of(creator.getEmail()), request);
    }

    @Test
    void restorationReusesOtpReminderForExternalRecipients() throws Exception {
        step.getRecipients().getFirst().setUser(creator);
        creator.setUserType(UserType.external);
        creator.setId(7L);
        book.setId(42L);
        OtpService otps = mock(OtpService.class);
        ReflectionTestUtils.setField(service, "otpService", otps);
        Otp otp = new Otp();
        when(otps.generateOtpForReplay(42L, 7L, creator.getPhone())).thenReturn(otp);
        service.sendReplayNotifications(request);
        verify(mailService).sendSignRequestReplayAlertOtp(otp, book);
        verify(mailService, never()).sendSignRequestReplayAlert(anyList(), any());
    }

    @Test
    void recentReminderOnlyBlocksInternalRecipientsOfCurrentStep() throws Exception {
        book.setLastNotifDate(new Date());
        book.setId(42L);
        User external = new User();
        external.setId(7L);
        external.setEmail("external@example.org");
        external.setUserType(UserType.external);
        Recipient recipient = new Recipient();
        recipient.setUser(external);
        LiveWorkflowStep future = new LiveWorkflowStep();
        future.getRecipients().add(recipient);
        book.getLiveWorkflow().getLiveWorkflowSteps().add(future);
        OtpService otpService = mock(OtpService.class);
        ReflectionTestUtils.setField(service, "otpService", otpService);

        assertUnavailable();
        verifyNoInteractions(otpService);

        future.getRecipients().clear();
        step.getRecipients().add(recipient);
        Otp otp = new Otp();
        when(otpService.generateOtpForReplay(42L, 7L, null)).thenReturn(otp);

        assertThat(isDisplayNotif("creator")).isTrue();
        assertThat(service.replayNotif(1L, "creator")).isTrue();
        verify(mailService).sendSignRequestReplayAlertOtp(otp, book);
        verify(mailService, never()).sendSignRequestReplayAlert(anyList(), any());
    }

    @Test
    void internalConfirmationLeavesExternalLinksForTheirOwnForms() throws Exception {
        User external = new User();
        external.setEmail("external@example.org");
        external.setUserType(UserType.external);
        Recipient recipient = new Recipient();
        recipient.setUser(external);
        step.getRecipients().add(recipient);
        OtpService otpService = mock(OtpService.class);
        ReflectionTestUtils.setField(service, "otpService", otpService);

        assertThat(service.replayNotif(1L, "creator", true)).isTrue();
        verify(mailService).sendSignRequestReplayAlert(List.of(creator.getEmail()), request);
        verifyNoInteractions(otpService);
    }

    @Test
    void externalLinkFromReplayRequiresAnAuthorizedPendingRequestFromTheSameBook() {
        book.setId(42L);
        assertThat(service.canReplayNotifForSignBook(1L, 42L, "creator")).isTrue();
        assertThat(service.canReplayNotifForSignBook(1L, 43L, "creator")).isFalse();
        assertThat(service.canReplayNotifForSignBook(1L, 42L, "other")).isFalse();
        request.setStatus(SignRequestStatus.completed);
        assertThat(service.canReplayNotifForSignBook(1L, 42L, "creator")).isFalse();
    }

    private boolean isDisplayNotif(String userEppn) {
        return service.isDisplayNotif(book, request.getStatus().name(), creator.getEppn(), userEppn,
                userService.getByEppn(userEppn));
    }

    private void assertUnavailable() throws Exception {
        assertThat(isDisplayNotif("creator")).isFalse();
        assertThat(service.replayNotif(1L, "creator")).isFalse();
        verifyNoInteractions(mailService);
    }
}
