package org.esupportail.esupsignature.service.mail;

import org.esupportail.esupsignature.ExpectedErrorLogsExtension;
import org.esupportail.esupsignature.entity.User;
import org.esupportail.esupsignature.entity.enums.UserType;
import org.esupportail.esupsignature.exception.EsupSignatureMailException;
import org.esupportail.esupsignature.repository.UserRepository;
import org.esupportail.esupsignature.service.SignBookService;
import org.esupportail.esupsignature.service.UserService;
import org.esupportail.esupsignature.service.scheduler.ScheduledTaskService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.data.domain.Pageable;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.LongStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.*;

class EmailAlertServiceTest {

    @RegisterExtension
    final ExpectedErrorLogsExtension expectedLogs = new ExpectedErrorLogsExtension(ScheduledTaskService.class);

    private final UserRepository userRepository = mock(UserRepository.class);
    private final UserService userService = mock(UserService.class);
    private final SignBookService signBookService = mock(SignBookService.class);
    private final CountingTransactionManager countingTransactionManager = new CountingTransactionManager();
    private EmailAlertService emailAlertService;

    @BeforeEach
    void setUp() {
        ProxyFactory proxyFactory = new ProxyFactory(new EmailAlertService(userRepository, userService, signBookService));
        proxyFactory.addAdvice(new TransactionInterceptor(countingTransactionManager, new AnnotationTransactionAttributeSource()));
        emailAlertService = (EmailAlertService) proxyFactory.getProxy();
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 100, 200, 235})
    void scansIdsInBoundedBatchesAndClosesEachUserTransaction(int count) {
        List<Long> userIds = LongStream.rangeClosed(1, count).map(id -> id * 2).boxed().toList();
        when(userRepository.findIdsForEmailAlerts(anyLong(), any())).thenAnswer(invocation -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            assertThat(countingTransactionManager.current.get()).isNull();
            long lastProcessedId = invocation.getArgument(0);
            Pageable pageable = invocation.getArgument(1);
            assertThat(pageable.getPageNumber()).isZero();
            assertThat(pageable.getPageSize()).isEqualTo(100);
            return userIds.stream().filter(id -> id > lastProcessedId).limit(pageable.getPageSize()).toList();
        });
        when(userRepository.findById(anyLong())).thenAnswer(invocation -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isTrue();
            return Optional.empty();
        });

        scheduler().sendAllEmailAlerts();

        for (Long userId : userIds) {
            verify(userRepository).findById(userId);
        }
        verify(userRepository, times(count)).findById(anyLong());
        verify(userRepository, times(count / 100 + 1)).findIdsForEmailAlerts(anyLong(), any());
        verify(userService, never()).getAllUsers();
        assertThat(countingTransactionManager.begins).isEqualTo(count);
        assertThat(countingTransactionManager.commits).isEqualTo(count);
        assertThat(countingTransactionManager.rollbacks).isZero();
        assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
    }

    @Test
    void mailFailureRollsBackOnlyItsUserAndDoesNotBlockFollowingUsers() throws Exception {
        when(userRepository.findIdsForEmailAlerts(anyLong(), any())).thenReturn(List.of(1L, 2L, 3L));
        List<Integer> transactionIds = new ArrayList<>();
        for (long id = 1; id <= 3; id++) {
            eligibleUser(id, UserType.ldap, "user@example.org");
        }
        when(userService.checkEmailAlert(any())).thenAnswer(invocation -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isTrue();
            transactionIds.add(countingTransactionManager.current.get().id);
            return true;
        });
        doAnswer(invocation -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isTrue();
            if ("user2".equals(invocation.getArgument(0))) {
                throw new EsupSignatureMailException("mail failure");
            }
            return null;
        }).when(signBookService).sendEmailAlertSummary(any());

        scheduler().sendAllEmailAlerts();

        verify(signBookService).sendEmailAlertSummary("user1");
        verify(signBookService).sendEmailAlertSummary("user2");
        verify(signBookService).sendEmailAlertSummary("user3");
        assertThat(transactionIds).containsExactly(1, 2, 3);
        assertThat(countingTransactionManager.commits).isEqualTo(2);
        assertThat(countingTransactionManager.rollbacks).isEqualTo(1);
        assertThat(countingTransactionManager.current.get()).isNull();
    }

    @Test
    void suspendsAnExistingTransactionAndRestoresItAfterTheUser() {
        eligibleUser(1L, UserType.ldap, "user@example.org");
        new TransactionTemplate(countingTransactionManager).executeWithoutResult(status -> {
            TransactionState outer = countingTransactionManager.current.get();
            when(userService.checkEmailAlert(any())).thenAnswer(invocation -> {
                assertThat(countingTransactionManager.current.get()).isNotSameAs(outer);
                assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isTrue();
                return true;
            });
            emailAlertService.sendIfDue(1L);
            assertThat(countingTransactionManager.current.get()).isSameAs(outer);
        });
        assertThat(countingTransactionManager.begins).isEqualTo(2);
        assertThat(countingTransactionManager.commits).isEqualTo(2);
        assertThat(countingTransactionManager.current.get()).isNull();
    }

    @ParameterizedTest
    @EnumSource(value = UserType.class, names = {"ldap", "shib", "oidc"})
    void sendsDueAlertsForSupportedUsers(UserType userType) throws Exception {
        eligibleUser(1L, userType, "user@example.org");
        when(userService.checkEmailAlert(any())).thenReturn(true);
        emailAlertService.sendIfDue(1L);
        verify(signBookService).sendEmailAlertSummary("user1");
    }

    @ParameterizedTest
    @EnumSource(value = UserType.class, names = {"external", "system", "group"})
    void skipsExcludedUserTypes(UserType userType) {
        eligibleUser(1L, userType, "user@example.org");
        emailAlertService.sendIfDue(1L);
        verifyNoInteractions(signBookService, userService);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "\t"})
    void skipsMissingOrBlankEmail(String email) {
        eligibleUser(1L, UserType.ldap, email);
        emailAlertService.sendIfDue(1L);
        verifyNoInteractions(signBookService, userService);
    }

    @Test
    void skipsMissingUsersAndUsersWithoutType() {
        emailAlertService.sendIfDue(1L);
        eligibleUser(2L, null, "user@example.org");
        emailAlertService.sendIfDue(2L);
        verifyNoInteractions(signBookService, userService);
    }

    @Test
    void doesNotSendAnAlertBeforeItIsDue() {
        eligibleUser(1L, UserType.ldap, "user@example.org");
        emailAlertService.sendIfDue(1L);
        verify(userService).checkEmailAlert(any());
        verifyNoInteractions(signBookService);
    }

    private void eligibleUser(long id, UserType userType, String email) {
        User user = new User();
        user.setId(id);
        user.setUserType(userType);
        user.setEmail(email);
        user.setEppn("user" + id);
        when(userRepository.findById(id)).thenReturn(Optional.of(user));
    }

    private ScheduledTaskService scheduler() {
        return new ScheduledTaskService(null, null, null, null, null, null, null, null, null, null,
                null, null, emailAlertService);
    }

    private static class TransactionState {
        private boolean active;
        private int id;
    }

    private static class TransactionObject {
        private TransactionState transactionState;
    }

    private static class CountingTransactionManager extends AbstractPlatformTransactionManager {
        private final ThreadLocal<TransactionState> current = new ThreadLocal<>();
        private int begins;
        private int commits;
        private int rollbacks;

        @Override
        protected Object doGetTransaction() {
            TransactionObject transactionObject = new TransactionObject();
            transactionObject.transactionState = current.get();
            return transactionObject;
        }

        @Override
        protected boolean isExistingTransaction(Object transaction) {
            TransactionState transactionState = ((TransactionObject) transaction).transactionState;
            return transactionState != null && transactionState.active;
        }

        @Override
        protected void doBegin(Object transaction, TransactionDefinition definition) {
            TransactionState transactionState = new TransactionState();
            ((TransactionObject) transaction).transactionState = transactionState;
            transactionState.active = true;
            transactionState.id = ++begins;
            current.set(transactionState);
        }

        @Override
        protected Object doSuspend(Object transaction) {
            TransactionObject transactionObject = (TransactionObject) transaction;
            TransactionState suspended = transactionObject.transactionState;
            transactionObject.transactionState = null;
            current.remove();
            return suspended;
        }

        @Override
        protected void doResume(Object transaction, Object suspendedResources) {
            ((TransactionObject) transaction).transactionState = (TransactionState) suspendedResources;
            current.set((TransactionState) suspendedResources);
        }

        @Override
        protected void doCommit(DefaultTransactionStatus status) {
            commits++;
        }

        @Override
        protected void doRollback(DefaultTransactionStatus status) {
            rollbacks++;
        }

        @Override
        protected void doCleanupAfterCompletion(Object transaction) {
            ((TransactionObject) transaction).transactionState.active = false;
            current.remove();
        }
    }
}
