package org.esupportail.esupsignature.service;

import org.esupportail.esupsignature.entity.Log;
import org.esupportail.esupsignature.entity.LiveWorkflow;
import org.esupportail.esupsignature.entity.SignBook;
import org.esupportail.esupsignature.entity.SignRequest;
import org.esupportail.esupsignature.entity.enums.BusinessActionType;
import org.esupportail.esupsignature.entity.enums.SignRequestStatus;
import org.esupportail.esupsignature.repository.LogRepository;
import org.esupportail.esupsignature.repository.SignBookRepository;
import org.esupportail.esupsignature.repository.SignRequestRepository;
import org.esupportail.esupsignature.service.mail.MailService;
import org.junit.jupiter.api.Test;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabase;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseBuilder;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class BusinessHistoryTransactionTest {
    @Test
    void historyCommitsWithTheOperationAndRollsBackOnFailure() throws Exception {
        EmbeddedDatabase database = new EmbeddedDatabaseBuilder().generateUniqueName(true)
                .setType(EmbeddedDatabaseType.HSQL).build();
        try {
            JdbcTemplate jdbcTemplate = new JdbcTemplate(database);
            jdbcTemplate.execute("CREATE TABLE history_test (event_type VARCHAR(255))");
            LogRepository logRepository = mock(LogRepository.class);
            AtomicBoolean failAfterSave = new AtomicBoolean(true);
            when(logRepository.save(any(Log.class))).thenAnswer(invocation -> {
                Log log = invocation.getArgument(0);
                jdbcTemplate.update("INSERT INTO history_test (event_type) VALUES (?)", log.getEventType());
                if (failAfterSave.get()) {
                    throw new IllegalStateException("Failure after history insertion");
                }
                return log;
            });
            LogService logService = new LogService(logRepository, mock(UserService.class),
                    mock(SignRequestRepository.class), mock(SignBookRepository.class), null);
            SignRequestService target = mock(SignRequestService.class, CALLS_REAL_METHODS);
            ReflectionTestUtils.setField(target, "logService", logService);
            SignRequest request = new SignRequest();
            request.setId(1L);
            request.setBusinessLogVersion(SignRequest.CURRENT_BUSINESS_LOG_VERSION);
            request.setStatus(SignRequestStatus.signed);
            request.setParentSignBook(new SignBook());
            doReturn(request).when(target).getById(1L);
            ProxyFactory proxyFactory = new ProxyFactory(target);
            proxyFactory.setProxyTargetClass(true);
            proxyFactory.addAdvice(new TransactionInterceptor(new DataSourceTransactionManager(database),
                    new AnnotationTransactionAttributeSource()));
            SignRequestService service = (SignRequestService) proxyFactory.getProxy();

            assertThatThrownBy(() -> service.completeSignRequests(List.of(request), "operator"))
                    .isInstanceOf(IllegalStateException.class);
            assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM history_test", Integer.class)).isZero();

            request.setStatus(SignRequestStatus.signed);
            failAfterSave.set(false);
            service.completeSignRequests(List.of(request), "operator");
            service.completeSignRequests(List.of(request), "operator");
            assertThat(jdbcTemplate.queryForList("SELECT event_type FROM history_test", String.class))
                    .containsExactly(BusinessActionType.REQUEST_COMPLETED.name());
            assertThat(request.getStatus()).isEqualTo(SignRequestStatus.completed);

            SignBook signBook = request.getParentSignBook();
            signBook.setId(42L);
            signBook.setStatus(SignRequestStatus.pending);
            signBook.setLiveWorkflow(new LiveWorkflow());
            signBook.getSignRequests().add(request);
            request.setStatus(SignRequestStatus.pending);
            doReturn(true).when(target).isDeletetable(request, "operator");
            org.springframework.context.support.ResourceBundleMessageSource messageSource = new org.springframework.context.support.ResourceBundleMessageSource();
            messageSource.setBasename("i18n/messages");
            messageSource.setDefaultEncoding("UTF-8");
            ReflectionTestUtils.setField(target, "messageSource", messageSource);
            MailService mailService = mock(MailService.class);
            ReflectionTestUtils.setField(target, "mailService", mailService);
            doThrow(new IllegalStateException("Failure after both trash events"))
                    .when(mailService).sendCancelledMail(signBook, "operator");
            assertThatThrownBy(() -> service.delete(1L, "operator")).isInstanceOf(IllegalStateException.class);
            assertThat(jdbcTemplate.queryForList("SELECT event_type FROM history_test", String.class))
                    .containsExactly(BusinessActionType.REQUEST_COMPLETED.name());

            request.setDeleted(false);
            signBook.setDeleted(false);
            doNothing().when(mailService).sendCancelledMail(signBook, "operator");
            service.delete(1L, "operator");
            assertThat(jdbcTemplate.queryForList("SELECT event_type FROM history_test", String.class))
                    .containsExactly(BusinessActionType.REQUEST_COMPLETED.name(),
                            BusinessActionType.REQUEST_TRASHED.name(), BusinessActionType.SIGN_BOOK_TRASHED.name());
        } finally {
            database.shutdown();
        }
    }

    @Test
    void parapheurCompletionIsNotLoggedTwice() {
        SignBookService service = mock(SignBookService.class, CALLS_REAL_METHODS);
        LogService logService = mock(LogService.class);
        ReflectionTestUtils.setField(service, "logService", logService);
        SignBook signBook = new SignBook();
        signBook.setStatus(SignRequestStatus.signed);
        for (int attempt = 0; attempt < 2; attempt++) {
            ReflectionTestUtils.invokeMethod(service, "updateStatus", signBook, SignRequestStatus.completed,
                    BusinessActionType.REQUEST_COMPLETED, "Completed", "SUCCESS", "", "operator", "operator");
        }
        verify(logService).appendSignBookAction(signBook, BusinessActionType.REQUEST_COMPLETED,
                SignRequestStatus.signed, SignRequestStatus.completed, "Completed", "", "SUCCESS", "operator", "operator");
        verifyNoMoreInteractions(logService);
    }
}
