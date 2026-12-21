package org.esupportail.esupsignature.service;

import org.esupportail.esupsignature.entity.*;
import org.esupportail.esupsignature.entity.enums.SignRequestStatus;
import org.esupportail.esupsignature.entity.enums.UserType;
import org.esupportail.esupsignature.exception.EsupSignatureMailException;
import org.esupportail.esupsignature.repository.*;
import org.esupportail.esupsignature.service.mail.MailService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class SignRequestCommentNotificationServiceTest {
    @Mock private SignRequestCommentReadStateRepository signRequestCommentReadStateRepository;
    @Mock private SignRequestRepository signRequestRepository;
    @Mock private CommentRepository commentRepository;
    @Mock private MailService mailService;
    @Mock private org.esupportail.esupsignature.service.security.otp.OtpService otpService;
    @Mock private UserService userService;
    private SignRequestCommentNotificationService service;
    private SignRequest signRequest;
    private SignBook signBook;
    private User recipientUser;
    private User senderUser;
    private SignRequestCommentReadState signRequestCommentReadState;

    @BeforeEach
    void setup() {
        service = new SignRequestCommentNotificationService(signRequestCommentReadStateRepository, signRequestRepository, commentRepository, mailService, userService, otpService);
        recipientUser = user(1L);
        senderUser = user(2L);
        signBook = new SignBook();
        signBook.setCreateBy(recipientUser);
        signBook.setStatus(SignRequestStatus.pending);
        signRequest = new SignRequest();
        signRequest.setId(42L);
        signRequest.setParentSignBook(signBook);
        signRequestCommentReadState = new SignRequestCommentReadState();
        signRequestCommentReadState.setId(7L);
        signRequestCommentReadState.setSignRequest(signRequest);
        signRequestCommentReadState.setUser(recipientUser);
        signRequestCommentReadState.setLastAcknowledgedCommentId(10L);
        signRequestCommentReadState.setNotificationDueAt(new Date(0));
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
    void externalObserverDigestOnlyAdvancesAfterOtpMailDelivery(boolean sent) {
        prepareProcess();
        recipientUser.setUserType(UserType.external);
        signBook.setCreateBy(senderUser);
        signBook.getViewers().add(recipientUser);
        signBook.getTeam().add(recipientUser);
        when(commentRepository.findConversationAfter(42L, 10L)).thenReturn(List.of(
                comment(11L, senderUser), comment(12L, recipientUser), comment(13L, senderUser)));
        when(otpService.sendViewerNotification(signBook, recipientUser, "discussion")).thenReturn(sent);

        service.processNotification(7L, new Date());

        verify(otpService).sendViewerNotification(signBook, recipientUser, "discussion");
        verify(mailService, never()).sendDocumentMessages(any(), any(), any());
        if (sent) {
            assertThat(signRequestCommentReadState.getLastAcknowledgedCommentId()).isEqualTo(13L);
            assertThat(signRequestCommentReadState.getNotificationDueAt()).isNull();
        } else {
            assertThat(signRequestCommentReadState.getLastAcknowledgedCommentId()).isEqualTo(10L);
            assertThat(signRequestCommentReadState.getNotificationDueAt()).isEqualTo(new Date(0));
        }
    }

    @Test
    void removedExternalObserverDoesNotReceiveQueuedMessagesEvenIfStillInTheTeam() {
        prepareProcess();
        recipientUser.setUserType(UserType.external);
        signBook.setCreateBy(senderUser);
        signBook.getTeam().add(recipientUser);

        service.processNotification(7L, new Date());

        verify(signRequestCommentReadStateRepository).delete(signRequestCommentReadState);
        verifyNoInteractions(otpService, mailService, commentRepository);
    }

    @Test
    void externalObserverForceSendsImmediatelyUsingTheOtpMail() {
        recipientUser.setUserType(UserType.external);
        signBook.getViewers().add(recipientUser);
        signBook.getTeam().add(recipientUser);
        when(userService.getByEppn("senderUser")).thenReturn(senderUser);
        when(mailService.getPostitRecipients(signBook, senderUser, true)).thenReturn(Set.of(recipientUser));
        when(signRequestCommentReadStateRepository.findBySignRequestIdAndUserId(42L, 1L))
                .thenReturn(Optional.of(signRequestCommentReadState));
        when(commentRepository.findConversationAfter(42L, 10L)).thenReturn(List.of(comment(11L, senderUser)));
        when(otpService.sendViewerNotification(signBook, recipientUser, "discussion")).thenReturn(true);

        service.queueNotification(signRequest, comment(11L, senderUser), "senderUser", true);

        verify(otpService).sendViewerNotification(signBook, recipientUser, "discussion");
        assertThat(signRequestCommentReadState.getLastAcknowledgedCommentId()).isEqualTo(11L);
        assertThat(signRequestCommentReadState.getNotificationDueAt()).isNull();
    }

    @Test
    void queuedExternalMessagesDoNotGenerateOtpBeforeTheDeadline() {
        prepareProcess();
        recipientUser.setUserType(UserType.external);
        signBook.getViewers().add(recipientUser);
        signRequestCommentReadState.setNotificationDueAt(new Date(Long.MAX_VALUE));

        service.processNotification(7L, new Date());

        verifyNoInteractions(otpService, mailService, commentRepository);
    }

    @Test
    void queuesOnlyNewMessagesWithoutPostponingTheDeadline() throws Exception {
        when(userService.getByEppn("senderUser")).thenReturn(senderUser);
        when(mailService.getPostitRecipients(signBook, senderUser, false)).thenReturn(Set.of(recipientUser));
        when(signRequestCommentReadStateRepository.findBySignRequestIdAndUserId(42L, 1L)).thenReturn(Optional.empty());
        when(signRequestCommentReadStateRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        long before = System.currentTimeMillis();
        service.queueNotification(signRequest, comment(20L, senderUser), "senderUser", false);
        org.mockito.ArgumentCaptor<SignRequestCommentReadState> created = org.mockito.ArgumentCaptor.forClass(SignRequestCommentReadState.class);
        verify(signRequestCommentReadStateRepository).save(created.capture());
        SignRequestCommentReadState queued = created.getValue();
        assertThat(queued.getLastAcknowledgedCommentId()).isEqualTo(19L);
        assertThat(queued.getNotificationDueAt().getTime()).isBetween(before + 600000, System.currentTimeMillis() + 600000);
        Date due = queued.getNotificationDueAt();
        when(signRequestCommentReadStateRepository.findBySignRequestIdAndUserId(42L, 1L)).thenReturn(Optional.of(queued));
        service.queueNotification(signRequest, comment(21L, senderUser), "senderUser", false);
        assertThat(queued.getNotificationDueAt()).isEqualTo(due);
        verify(mailService, never()).sendDocumentMessages(any(), any(), any());
    }

    @Test
    void acknowledgesMonotonicallyAndCancelsMailWhenNothingRemains() {
        when(signRequestRepository.findByIdForUpdate(42L)).thenReturn(Optional.of(signRequest));
        when(commentRepository.isConversationComment(42L, 15L)).thenReturn(true);
        when(commentRepository.isConversationComment(42L, 12L)).thenReturn(true);
        when(userService.getByEppn("recipientUser")).thenReturn(recipientUser);
        when(signRequestCommentReadStateRepository.findBySignRequestIdAndUserId(42L, 1L)).thenReturn(Optional.of(signRequestCommentReadState));
        when(commentRepository.findConversationAfter(42L, 15L)).thenReturn(List.of(comment(16L, recipientUser)));
        service.acknowledgeMessages(42L, "recipientUser", 15L);
        service.acknowledgeMessages(42L, "recipientUser", 12L);
        assertThat(signRequestCommentReadState.getLastAcknowledgedCommentId()).isEqualTo(15L);
        assertThat(signRequestCommentReadState.getNotificationDueAt()).isNull();
        verifyNoInteractions(mailService);
    }

    @Test
    void rejectsAcknowledgementFromAnotherDocument() {
        when(signRequestRepository.findByIdForUpdate(42L)).thenReturn(Optional.of(signRequest));
        assertThatThrownBy(() -> service.acknowledgeMessages(42L, "recipientUser", 999L)).isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(signRequestCommentReadStateRepository, userService);
    }

    @Test
    void sendsOneDigestAndAdvancesOnlyAfterSuccessfulDelivery() throws Exception {
        prepareProcess();
        Comment first = comment(11L, senderUser);
        Comment last = comment(13L, senderUser);
        when(commentRepository.findConversationAfter(42L, 10L)).thenReturn(List.of(first, comment(12L, recipientUser), last));
        when(mailService.sendDocumentMessages(signRequest, recipientUser, List.of(first, last))).thenReturn(true);
        service.processNotification(7L, new Date());
        assertThat(signRequestCommentReadState.getLastAcknowledgedCommentId()).isEqualTo(13L);
        assertThat(signRequestCommentReadState.getNotificationDueAt()).isNull();
        verify(signRequestCommentReadStateRepository, never()).delete(any());
    }

    @Test
    void retainsCursorAndDeadlineWhenSendingFails() throws Exception {
        prepareProcess();
        when(commentRepository.findConversationAfter(42L, 10L)).thenReturn(List.of(comment(11L, senderUser)));
        when(mailService.sendDocumentMessages(any(), any(), any())).thenThrow(new EsupSignatureMailException("SMTP unavailable"));
        assertThatThrownBy(() -> service.processNotification(7L, new Date())).isInstanceOf(EsupSignatureMailException.class);
        assertThat(signRequestCommentReadState.getLastAcknowledgedCommentId()).isEqualTo(10L);
        assertThat(signRequestCommentReadState.getNotificationDueAt()).isEqualTo(new Date(0));
        verify(signRequestCommentReadStateRepository, never()).delete(any());
    }

    @Test
    void retainsPendingNotificationWhenMailIsNotConfiguredEvenAfterCircuitEnd() throws Exception {
        prepareProcess();
        signBook.setStatus(SignRequestStatus.completed);
        when(commentRepository.findConversationAfter(42L, 10L)).thenReturn(List.of(comment(11L, senderUser)));
        service.processNotification(7L, new Date());
        assertThat(signRequestCommentReadState.getLastAcknowledgedCommentId()).isEqualTo(10L);
        assertThat(signRequestCommentReadState.getNotificationDueAt()).isNotNull();
        verify(signRequestCommentReadStateRepository, never()).delete(any());
    }

    @Test
    void sendsFinalMessagesBeforePurgingTheFinishedCircuit() throws Exception {
        prepareProcess();
        signBook.setStatus(SignRequestStatus.refused);
        when(commentRepository.findConversationAfter(42L, 10L)).thenReturn(List.of(comment(11L, senderUser)));
        when(mailService.sendDocumentMessages(any(), any(), any())).thenReturn(true);
        service.processNotification(7L, new Date());
        org.mockito.InOrder order = inOrder(mailService, signRequestCommentReadStateRepository);
        order.verify(mailService).sendDocumentMessages(any(), any(), any());
        order.verify(signRequestCommentReadStateRepository).delete(signRequestCommentReadState);
    }

    @Test
    void doesNotSendOrPurgeBeforeTheDeadline() throws Exception {
        prepareProcess();
        signBook.setStatus(SignRequestStatus.completed);
        signRequestCommentReadState.setNotificationDueAt(new Date(Long.MAX_VALUE));
        service.processNotification(7L, new Date());
        verifyNoInteractions(mailService, commentRepository);
        verify(signRequestCommentReadStateRepository, never()).delete(any());
    }

    @Test
    void purgesFinishedAcknowledgedDiscussions() throws Exception {
        prepareProcess();
        signBook.setStatus(SignRequestStatus.completed);
        signRequestCommentReadState.setNotificationDueAt(null);
        service.processNotification(7L, new Date());
        verify(signRequestCommentReadStateRepository).delete(signRequestCommentReadState);
        verifyNoInteractions(mailService, commentRepository);
    }

    @Test
    void cancelsNotificationsWhenTheRecipientLosesAccess() throws Exception {
        prepareProcess();
        signBook.setCreateBy(senderUser);
        service.processNotification(7L, new Date());
        verify(signRequestCommentReadStateRepository).delete(signRequestCommentReadState);
        verifyNoInteractions(mailService, commentRepository);
    }

    @Test
    void explicitForceSendsTheDigestImmediatelyAndAcknowledgesIt() throws Exception {
        when(userService.getByEppn("senderUser")).thenReturn(senderUser);
        when(mailService.getPostitRecipients(signBook, senderUser, true)).thenReturn(Set.of(recipientUser));
        when(signRequestCommentReadStateRepository.findBySignRequestIdAndUserId(42L, 1L)).thenReturn(Optional.of(signRequestCommentReadState));
        when(commentRepository.findConversationAfter(42L, 10L)).thenReturn(List.of(comment(11L, senderUser), comment(12L, senderUser)));
        when(mailService.sendDocumentMessages(any(), any(), any())).thenReturn(true);
        service.queueNotification(signRequest, comment(12L, senderUser), "senderUser", true);
        assertThat(signRequestCommentReadState.getLastAcknowledgedCommentId()).isEqualTo(12L);
        assertThat(signRequestCommentReadState.getNotificationDueAt()).isNull();
    }

    private void prepareProcess() {
        when(signRequestCommentReadStateRepository.findSignRequestId(7L)).thenReturn(Optional.of(42L));
        when(signRequestRepository.findByIdForUpdate(42L)).thenReturn(Optional.of(signRequest));
        when(signRequestCommentReadStateRepository.findById(7L)).thenReturn(Optional.of(signRequestCommentReadState));
    }

    private User user(Long id) {
        User user = new User();
        user.setId(id);
        user.setUserType(UserType.ldap);
        return user;
    }

    private Comment comment(Long id, User author) {
        Comment comment = new Comment();
        comment.setId(id);
        comment.setCreateBy(author);
        return comment;
    }
}
