package org.esupportail.esupsignature.service;

import org.esupportail.esupsignature.ExpectedErrorLogsExtension;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.esupportail.esupsignature.repository.SignRequestCommentReadStateRepository;
import org.esupportail.esupsignature.service.scheduler.ScheduledTaskService;
import org.esupportail.esupsignature.exception.EsupSignatureMailException;
import org.junit.jupiter.api.Test;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import java.util.List;
import java.util.Date;
import java.util.stream.LongStream;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class ScheduledTaskServiceSignRequestCommentsTest {

    @RegisterExtension
    final ExpectedErrorLogsExtension expectedLogs = new ExpectedErrorLogsExtension(ScheduledTaskService.class);
    @Test
    void isolatesFailuresInOneTransactionPerElementAndStillPurges() throws Exception {
        SignRequestCommentReadStateRepository signRequestCommentReadStateRepository = mock(SignRequestCommentReadStateRepository.class);
        SignRequestCommentNotificationService targetNotificationService = mock(SignRequestCommentNotificationService.class);
        CountingTransactionManager transactionManager = new CountingTransactionManager();
        ProxyFactory factory = new ProxyFactory(targetNotificationService);
        factory.addAdvice(new TransactionInterceptor(transactionManager, new AnnotationTransactionAttributeSource()));
        SignRequestCommentNotificationService signRequestCommentNotificationService = (SignRequestCommentNotificationService) factory.getProxy();
        when(signRequestCommentReadStateRepository.findIdsToNotify(eq(0L), any(), any())).thenReturn(List.of(1L, 2L));
        when(signRequestCommentReadStateRepository.findIdsToPurge(eq(0L), anyList(), any())).thenReturn(List.of(3L));
        doAnswer(invocation -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isTrue();
            throw new EsupSignatureMailException("SMTP unavailable");
        }).when(targetNotificationService).processNotification(eq(1L), any(Date.class));
        new ScheduledTaskService(null, null, null, null, null, null, null, null, null, null, signRequestCommentReadStateRepository, signRequestCommentNotificationService, null).notifySignRequestCommentsAndPurgeReadStates();
        verify(targetNotificationService).processNotification(eq(2L), any());
        verify(targetNotificationService).processNotification(eq(3L), any());
        assertThat(transactionManager.begins).isEqualTo(3);
        assertThat(transactionManager.commits).isEqualTo(2);
        assertThat(transactionManager.rollbacks).isEqualTo(1);
        assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
    }

    @Test
    void advancesThroughBatchesEvenWhenTheFirstBatchFails() throws Exception {
        SignRequestCommentReadStateRepository signRequestCommentReadStateRepository = mock(SignRequestCommentReadStateRepository.class);
        SignRequestCommentNotificationService signRequestCommentNotificationService = mock(SignRequestCommentNotificationService.class);
        when(signRequestCommentReadStateRepository.findIdsToNotify(eq(0L), any(), any())).thenReturn(LongStream.rangeClosed(1, 100).boxed().toList());
        when(signRequestCommentReadStateRepository.findIdsToNotify(eq(100L), any(), any())).thenReturn(List.of(101L));
        doThrow(new IllegalStateException("Unavailable")).when(signRequestCommentNotificationService).processNotification(eq(1L), any());
        new ScheduledTaskService(null, null, null, null, null, null, null, null, null, null, signRequestCommentReadStateRepository, signRequestCommentNotificationService, null).notifySignRequestCommentsAndPurgeReadStates();
        verify(signRequestCommentNotificationService).processNotification(eq(101L), any());
        verify(signRequestCommentReadStateRepository).findIdsToPurge(eq(0L), anyList(), any());
    }

    private static class CountingTransactionManager extends AbstractPlatformTransactionManager {
        private int begins;
        private int commits;
        private int rollbacks;

        @Override
        protected Object doGetTransaction() {
            return new Object();
        }

        @Override
        protected void doBegin(Object transaction, TransactionDefinition definition) {
            begins++;
        }

        @Override
        protected void doCommit(DefaultTransactionStatus status) {
            commits++;
        }

        @Override
        protected void doRollback(DefaultTransactionStatus status) {
            rollbacks++;
        }
    }
}
