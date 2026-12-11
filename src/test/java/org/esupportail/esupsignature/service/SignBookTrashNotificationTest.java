package org.esupportail.esupsignature.service;

import org.esupportail.esupsignature.entity.*;
import org.esupportail.esupsignature.entity.enums.SignRequestStatus;
import org.esupportail.esupsignature.service.mail.MailService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class SignBookTrashNotificationTest {
    private final SignBookService service = mock(SignBookService.class, CALLS_REAL_METHODS);
    private final SignRequestService requests = mock(SignRequestService.class);
    private final MailService mail = mock(MailService.class);
    private final SignBook book = new SignBook();

    @BeforeEach
    void setUp() {
        book.setId(42L);
        book.setStatus(SignRequestStatus.pending);
        book.setLiveWorkflow(new LiveWorkflow());
        addRequest(1L, SignRequestStatus.completed);
        addRequest(2L, SignRequestStatus.pending);
        addRequest(3L, SignRequestStatus.pending);
        ReflectionTestUtils.setField(service, "signRequestService", requests);
        ReflectionTestUtils.setField(service, "mailService", mail);
        doReturn(book).when(service).getById(42L);
    }

    @Test
    void sendsOneNotificationForSeveralDocuments() throws Exception {
        assertThat(service.delete(42L, "creator")).isFalse();
        verify(requests).delete(1L, "creator", false);
        verify(requests).delete(2L, "creator", false);
        verify(requests).delete(3L, "creator", false);
        verify(mail).sendCancelledMail(book, "creator");
    }

    @Test
    void deletingBookSkipsDocumentsAlreadyInTrash() {
        book.getSignRequests().get(0).setDeleted(true);

        service.delete(42L, "creator");

        verify(requests, never()).delete(1L, "creator", false);
        verify(requests).delete(2L, "creator", false);
        verify(requests).delete(3L, "creator", false);
        assertThat(book.getSignRequests()).hasSize(3);
    }

    @Test
    void completedBookDoesNotSendNotification() {
        book.setStatus(SignRequestStatus.completed);
        service.delete(42L, "creator");
        verifyNoInteractions(mail);
    }

    @Test
    void definitiveDeletionDoesNotSendNotification() {
        book.setDeleted(true);
        doReturn(true).when(service).deleteDefinitive(42L, "creator");
        assertThat(service.delete(42L, "creator")).isTrue();
        verifyNoInteractions(mail, requests);
    }

    @Test
    void restorationDoesNotReplayNotifications() throws Exception {
        book.setDeleted(true);
        book.getSignRequests().forEach(request -> request.setDeleted(true));

        service.restore(42L, "creator");

        assertThat(book.getDeleted()).isFalse();
        assertThat(book.getSignRequests()).allMatch(request -> !request.getDeleted());
        verify(requests, never()).sendReplayNotifications(any());
        verifyNoInteractions(mail);
    }

    @Test
    void completedOrAlreadyRestoredBookDoesNotReplay() throws Exception {
        service.restore(42L, "creator");
        book.setStatus(SignRequestStatus.completed);
        book.getSignRequests().forEach(request -> request.setDeleted(true));
        service.restore(42L, "creator");
        verify(requests, never()).sendReplayNotifications(any());
    }

    private void addRequest(Long id, SignRequestStatus status) {
        SignRequest request = new SignRequest();
        request.setId(id);
        request.setStatus(status);
        request.setParentSignBook(book);
        book.getSignRequests().add(request);
    }
}
