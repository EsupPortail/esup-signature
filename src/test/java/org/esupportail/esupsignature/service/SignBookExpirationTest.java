package org.esupportail.esupsignature.service;

import org.esupportail.esupsignature.ExpectedErrorLogsExtension;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.entity.Data;
import org.esupportail.esupsignature.entity.LiveWorkflow;
import org.esupportail.esupsignature.entity.SignBook;
import org.esupportail.esupsignature.entity.SignRequest;
import org.esupportail.esupsignature.entity.User;
import org.esupportail.esupsignature.entity.enums.BusinessActionType;
import org.esupportail.esupsignature.entity.enums.SignRequestStatus;
import org.esupportail.esupsignature.repository.SignBookRepository;
import org.esupportail.esupsignature.service.mail.MailService;
import org.esupportail.esupsignature.service.scheduler.ScheduledTaskService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.context.support.StaticMessageSource;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Answers.CALLS_REAL_METHODS;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class SignBookExpirationTest {

    @RegisterExtension
    final ExpectedErrorLogsExtension expectedLogs = new ExpectedErrorLogsExtension(ScheduledTaskService.class);

    private final SignBookRepository repository = mock(SignBookRepository.class);
    private final SignRequestService requestService = mock(SignRequestService.class);
    private final DataService dataService = mock(DataService.class);
    private final org.esupportail.esupsignature.service.security.otp.OtpService otpService =
            mock(org.esupportail.esupsignature.service.security.otp.OtpService.class);
    private final MailService mailService = mock(MailService.class);
    private final SignBookService service = mock(SignBookService.class, CALLS_REAL_METHODS);
    private final SignBook signBook = new SignBook();

    SignBookExpirationTest() {
        signBook.setId(7L);
        signBook.setStatus(SignRequestStatus.pending);
        signBook.setDeleted(false);
        signBook.setExpireDate(new Date(System.currentTimeMillis() - 60000));
        LiveWorkflow workflow = mock(LiveWorkflow.class);
        when(workflow.getCurrentStepNumber()).thenReturn(1);
        when(workflow.getTargets()).thenReturn(java.util.Set.of());
        signBook.setLiveWorkflow(workflow);
        when(repository.findByIdForUpdate(7L)).thenReturn(Optional.of(signBook));
        StaticMessageSource messages = new StaticMessageSource();
        messages.addMessage("signbook.expiration.comment", Locale.FRENCH, "Échéance dépassée");
        messages.addMessage("signbook.expiration.comment", Locale.ENGLISH, "Deadline passed");
        GlobalProperties globalProperties = new GlobalProperties();
        globalProperties.setDefaultLanguage(Locale.ENGLISH);
        ReflectionTestUtils.setField(service, "globalProperties", globalProperties);
        messages.addMessage("signbook.status.expired", Locale.FRENCH, "Expirée");
        ReflectionTestUtils.setField(service, "signBookRepository", repository);
        ReflectionTestUtils.setField(service, "signRequestService", requestService);
        ReflectionTestUtils.setField(service, "messageSource", messages);
        ReflectionTestUtils.setField(service, "dataService", dataService);
        ReflectionTestUtils.setField(service, "mailService", mailService);
        ReflectionTestUtils.setField(service, "otpService", otpService);
        ReflectionTestUtils.setField(service, "commentService", mock(CommentService.class));
        ReflectionTestUtils.setField(service, "logService", mock(LogService.class));
    }

    @Test
    void expiresPendingDocumentsAndDataOnceWhilePreservingFinishedDocuments() {
        SignRequest pending = request(42L, SignRequestStatus.pending);
        SignRequest completed = request(43L, SignRequestStatus.completed);
        SignRequest signed = request(44L, SignRequestStatus.signed);
        SignRequest refused = request(45L, SignRequestStatus.refused);
        signBook.getSignRequests().addAll(List.of(pending, completed, signed, refused));
        Data data = new Data();
        when(dataService.getBySignBook(signBook)).thenReturn(data);
        doAnswer(invocation -> {
            pending.setStatus(invocation.getArgument(1));
            return null;
        }).when(requestService).updateStatus(eq(42L), eq(SignRequestStatus.expired),
                eq(BusinessActionType.REQUEST_REFUSED), anyString(), isNull(), eq("SUCCESS"),
                isNull(), isNull(), isNull(), eq(1), eq("scheduler"), eq("scheduler"));

        service.expire(7L, "scheduler");
        service.expire(7L, "scheduler");

        assertThat(signBook.getStatus()).isEqualTo(SignRequestStatus.expired);
        assertThat(signBook.getEndDate()).isNotNull();
        assertThat(signBook.getUpdateDate()).isEqualTo(signBook.getEndDate());
        assertThat(data.getStatus()).isEqualTo(SignRequestStatus.expired);
        assertThat(pending.getStatus()).isEqualTo(SignRequestStatus.expired);
        assertThat(completed.getStatus()).isEqualTo(SignRequestStatus.completed);
        assertThat(signed.getStatus()).isEqualTo(SignRequestStatus.signed);
        assertThat(refused.getStatus()).isEqualTo(SignRequestStatus.refused);
        verify(requestService).updateStatus(eq(42L), eq(SignRequestStatus.expired),
                eq(BusinessActionType.REQUEST_REFUSED), anyString(), isNull(), eq("SUCCESS"),
                isNull(), isNull(), isNull(), eq(1), eq("scheduler"), eq("scheduler"));
        verify(otpService).sendRefusedNotifications(signBook, "Deadline passed", "scheduler");
        verifyNoMoreInteractions(requestService, mailService);
        verify(repository, times(2)).findByIdForUpdate(7L);
    }

    @Test
    void ignoresAbsentOrFutureDeadlineAndDeletedRequests() {
        signBook.setExpireDate(null);
        service.expire(7L, "scheduler");
        signBook.setExpireDate(new Date(System.currentTimeMillis() + 60000));
        service.expire(7L, "scheduler");
        signBook.setExpireDate(new Date(0));
        signBook.setDeleted(true);
        service.expire(7L, "scheduler");

        assertThat(signBook.getStatus()).isEqualTo(SignRequestStatus.pending);
        assertThat(signBook.getEndDate()).isNull();
        verifyNoInteractions(requestService, dataService, mailService);
    }

    @ParameterizedTest
    @EnumSource(value = SignRequestStatus.class, names = "pending", mode = EnumSource.Mode.EXCLUDE)
    void ignoresRequestsThatAreNoLongerPending(SignRequestStatus status) {
        signBook.setStatus(status);
        SignRequestStatus initialStatus = signBook.getStatus();
        service.expire(7L, "scheduler");
        assertThat(signBook.getStatus()).isEqualTo(initialStatus);
        verifyNoInteractions(requestService, dataService, mailService);
    }

    @Test
    void schedulerContinuesAfterAnExpirationFailure() {
        SignBookService bookService = mock(SignBookService.class);
        UserService userService = mock(UserService.class);
        User scheduler = new User();
        scheduler.setEppn("scheduler");
        when(userService.getSchedulerUser()).thenReturn(scheduler);
        when(repository.findIdsToExpire(any(Date.class))).thenReturn(List.of(7L, 8L));
        doThrow(new IllegalStateException("failure")).when(bookService).expire(7L, "scheduler");
        ScheduledTaskService tasks = new ScheduledTaskService(null, repository, bookService,
                null, null, userService, null, null, null, null, null, null, null);

        tasks.expireSignBooks();

        verify(bookService).expire(7L, "scheduler");
        verify(bookService).expire(8L, "scheduler");
    }

    @Test
    void completedStepAndRefusalGuardRecognizeExpiredRequests() {
        SignRequest expired = request(42L, SignRequestStatus.expired);
        signBook.getSignRequests().add(expired);
        SignRequestService actualService = mock(SignRequestService.class, CALLS_REAL_METHODS);
        assertThat(actualService.isCurrentStepCompleted(expired)).isTrue();
        actualService.completeSignRequests(List.of(expired), "scheduler");
        assertThat(expired.getStatus()).isEqualTo(SignRequestStatus.expired);
        when(repository.findBySignRequestIdForUpdate(42L)).thenReturn(Optional.of(signBook));
        service.refuse(42L, "Refus", "user", "user");
        assertThat(expired.getStatus()).isEqualTo(SignRequestStatus.expired);
        verifyNoInteractions(requestService, mailService);
    }

    private SignRequest request(Long id, SignRequestStatus status) {
        SignRequest request = new SignRequest();
        request.setId(id);
        request.setStatus(status);
        request.setParentSignBook(signBook);
        return request;
    }
}
