package org.esupportail.esupsignature.service;

import org.esupportail.esupsignature.entity.LiveWorkflow;
import org.esupportail.esupsignature.entity.Document;
import org.esupportail.esupsignature.entity.enums.ArchiveStatus;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.esupportail.esupsignature.entity.SignBook;
import org.esupportail.esupsignature.entity.SignRequest;
import org.esupportail.esupsignature.entity.enums.SignRequestStatus;
import org.esupportail.esupsignature.service.mail.MailService;
import org.esupportail.esupsignature.repository.SignRequestRepository;
import org.mockito.InOrder;

import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.context.support.ResourceBundleMessageSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class SignRequestTrashNotificationTest {
    private final SignRequestService service = mock(SignRequestService.class, CALLS_REAL_METHODS);
    private final MailService mail = mock(MailService.class);
    private final SignBook book = new SignBook();
    private final SignRequest request = new SignRequest();

    private final ResourceBundleMessageSource resourceBundleMessageSource = new ResourceBundleMessageSource();

    @BeforeEach
    void setUp() {
        resourceBundleMessageSource.setBasename("i18n/messages");
        resourceBundleMessageSource.setDefaultEncoding("UTF-8");
        ReflectionTestUtils.setField(service, "messageSource", resourceBundleMessageSource);
        ReflectionTestUtils.setField(service, "logService", mock(LogService.class));
        book.setId(42L);
        book.setStatus(SignRequestStatus.pending);
        book.setLiveWorkflow(new LiveWorkflow());
        request.setId(1L);
        request.setStatus(SignRequestStatus.pending);
        request.setParentSignBook(book);
        book.getSignRequests().add(request);
        ReflectionTestUtils.setField(service, "mailService", mail);
        doReturn(request).when(service).getById(1L);
        doReturn(true).when(service).isDeletetable(request, "creator");
        doReturn(null).when(service).updateStatus(anyLong(), any(), any(org.esupportail.esupsignature.entity.enums.BusinessActionType.class),
                anyString(), nullable(String.class), anyString(), isNull(), isNull(), isNull(), isNull(), anyString(), anyString());
    }

    @Test
    void directDeletionNotifiesAndRetainsBusinessStatus() throws Exception {
        assertThat(service.delete(1L, "creator")).isEqualTo(42L);
        assertThat(request.getDeleted()).isTrue();
        assertThat(request.getStatus()).isEqualTo(SignRequestStatus.pending);
        verify(mail).sendCancelledMail(book, "creator");
    }

    @Test
    void parapheurIsLoggedOnlyWhenItsLastDocumentIsTrashed() {
        LogService logService = mock(LogService.class);
        ReflectionTestUtils.setField(service, "logService", logService);
        request.setBusinessLogVersion(SignRequest.CURRENT_BUSINESS_LOG_VERSION);
        SignRequest secondRequest = new SignRequest();
        secondRequest.setId(2L);
        secondRequest.setStatus(SignRequestStatus.pending);
        secondRequest.setParentSignBook(book);
        book.getSignRequests().add(secondRequest);
        doReturn(secondRequest).when(service).getById(2L);
        doReturn(true).when(service).isDeletetable(secondRequest, "creator");

        service.delete(1L, "creator", false);
        assertThat(book.getDeleted()).isFalse();
        verifyNoInteractions(logService);

        service.delete(2L, "creator", false);
        assertThat(book.getDeleted()).isTrue();
        verify(logService).appendSignBookAction(book,
                org.esupportail.esupsignature.entity.enums.BusinessActionType.SIGN_BOOK_TRASHED,
                SignRequestStatus.pending, SignRequestStatus.pending,
                resourceBundleMessageSource.getMessage(
                        org.esupportail.esupsignature.entity.enums.BusinessActionType.SIGN_BOOK_TRASHED.getMessageKey(),
                        null, LocaleContextHolder.getLocale()),
                "", "SUCCESS", "creator", "creator");
        verifyNoMoreInteractions(logService);
    }

    @Test
    void completedRequestDoesNotNotify() {
        request.setStatus(SignRequestStatus.completed);
        service.delete(1L, "creator");
        verifyNoInteractions(mail);
    }

    @ParameterizedTest
    @CsvSource({"completed,archived", "exported,none"})
    void trashPreservesDocumentsForRestoration(SignRequestStatus status, ArchiveStatus archiveStatus) {
        request.setStatus(status);
        request.setArchiveStatus(archiveStatus);
        Document original = new Document();
        Document signed = new Document();
        request.getOriginalDocuments().add(original);
        request.getSignedDocuments().add(signed);
        request.setExportedDocumentURI("smb://archive/signed.pdf");

        service.delete(1L, "creator");

        assertThat(request.getDeleted()).isTrue();
        assertThat(request.getOriginalDocuments()).containsExactly(original);
        assertThat(request.getSignedDocuments()).containsExactly(signed);
        assertThat(request.getExportedDocumentURI()).isEqualTo("smb://archive/signed.pdf");
        assertThat(request.getStatus()).isEqualTo(status);
        assertThat(request.getArchiveStatus()).isEqualTo(archiveStatus);
    }

    @Test
    void definitiveDeletionCleansDraftsBeforeDeletingRequest() {
        RecipientService recipients = mock(RecipientService.class);
        SignRequestRepository repository = mock(SignRequestRepository.class);
        ReflectionTestUtils.setField(service, "recipientService", recipients);
        ReflectionTestUtils.setField(service, "signRequestRepository", repository);
        doNothing().when(service).deleteNexu(1L);
        when(repository.findByClonedFromId(1L)).thenReturn(List.of());

        assertThat(service.deleteDefinitive(1L, "creator", false)).isEqualTo(42L);

        InOrder order = inOrder(recipients, repository);
        order.verify(recipients).deleteDraftsBySignRequestId(1L);
        order.verify(repository).delete(request);
        verifyNoInteractions(mail);
    }

    @Test
    void draftAndTrashedRequestGoToDefinitiveDeletionWithoutMail() {
        doReturn(42L).when(service).deleteDefinitive(1L, "creator");
        request.setStatus(SignRequestStatus.draft);
        service.delete(1L, "creator");
        request.setStatus(SignRequestStatus.pending);
        request.setDeleted(true);
        service.delete(1L, "creator");
        verify(service, times(2)).deleteDefinitive(1L, "creator");
        verifyNoInteractions(mail);
    }
}
