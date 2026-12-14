package org.esupportail.esupsignature.service;

import org.esupportail.esupsignature.entity.*;
import org.esupportail.esupsignature.entity.enums.ArchiveStatus;
import org.esupportail.esupsignature.entity.enums.SignRequestStatus;
import org.esupportail.esupsignature.repository.LogRepository;
import org.esupportail.esupsignature.repository.SignRequestRepository;
import org.esupportail.esupsignature.service.mail.MailService;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.Arguments;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import javax.sql.rowset.serial.SerialBlob;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class SignBookTrashRoundTripTest {
    static Stream<Arguments> scenarios() {
        List<Arguments> scenarios = new ArrayList<>();
        for (SignRequestStatus status : List.of(SignRequestStatus.pending, SignRequestStatus.completed,
                SignRequestStatus.exported, SignRequestStatus.refused, SignRequestStatus.expired)) {
            for (boolean structured : List.of(false, true)) {
                for (boolean direct : List.of(false, true)) {
                    scenarios.add(Arguments.of(status, structured, direct));
                }
            }
        }
        return scenarios.stream();
    }

    @ParameterizedTest
    @MethodSource("scenarios")
    void trashAndRestorePreserveBusinessData(SignRequestStatus status, boolean structured, boolean direct) throws Exception {
        SignBook signBook = fixture(status, structured);
        SignBook expected = fixture(status, structured);
        SignRequest signRequest = signBook.getSignRequests().get(0);
        SignRequestService signRequestService = mock(SignRequestService.class, CALLS_REAL_METHODS);
        SignBookService signBookService = mock(SignBookService.class, CALLS_REAL_METHODS);
        LogService logService = mock(LogService.class, CALLS_REAL_METHODS);
        LogRepository logRepository = mock(LogRepository.class);
        SignRequestRepository signRequestRepository = mock(SignRequestRepository.class);
        MailService mailService = mock(MailService.class);
        ReflectionTestUtils.setField(signRequestService, "logService", logService);
        org.springframework.context.support.ResourceBundleMessageSource messageSource = new org.springframework.context.support.ResourceBundleMessageSource();
        messageSource.setBasename("i18n/messages");
        messageSource.setDefaultEncoding("UTF-8");
        ReflectionTestUtils.setField(signRequestService, "messageSource", messageSource);
        ReflectionTestUtils.setField(signRequestService, "mailService", mailService);
        ReflectionTestUtils.setField(signBookService, "signRequestService", signRequestService);
        ReflectionTestUtils.setField(signBookService, "mailService", mailService);
        ReflectionTestUtils.setField(logService, "logRepository", logRepository);
        ReflectionTestUtils.setField(logService, "signRequestRepository", signRequestRepository);
        ReflectionTestUtils.setField(logService, "userService", mock(UserService.class));
        when(signRequestRepository.findById(1L)).thenReturn(Optional.of(signRequest));
        doReturn(signRequest).when(signRequestService).getById(1L);
        doReturn(true).when(signRequestService).isDeletetable(signRequest, "creator");
        doReturn(signBook).when(signBookService).getById(42L);

        if (direct) {
            signRequestService.delete(1L, "creator");
        } else {
            signBookService.delete(42L, "creator");
        }
        assertThat(signRequest.getDeleted()).isTrue();
        assertThat(signBook.getDeleted()).isTrue();
        assertPreserved(signBook, expected);

        signBookService.restore(42L, "creator");

        assertThat(signRequest.getDeleted()).isFalse();
        assertThat(signBook.getDeleted()).isFalse();
        assertThat(signBook.getDeleteDate()).isNull();
        assertPreserved(signBook, expected);
        ArgumentCaptor<Log> logArgumentCaptor = ArgumentCaptor.forClass(Log.class);
        verify(logRepository, times(3)).save(logArgumentCaptor.capture());
        assertThat(logArgumentCaptor.getAllValues().get(0).getSignRequestId()).isEqualTo(1L);
        assertThat(logArgumentCaptor.getAllValues().get(1).getSignRequestId()).isEqualTo(42L);
        if (structured) {
            assertThat(logArgumentCaptor.getAllValues().get(0).getScopeType()).isEqualTo("SIGN_REQUEST");
            assertThat(logArgumentCaptor.getAllValues().get(1).getScopeType()).isEqualTo("SIGN_BOOK");
            assertThat(logArgumentCaptor.getAllValues().get(1).getEventType()).isEqualTo("SIGN_BOOK_TRASHED");
        }
        assertThat(logArgumentCaptor.getAllValues()).allSatisfy(log -> {
            assertThat(log.getInitialStatus()).isEqualTo(status.name());
            assertThat(log.getFinalStatus()).isEqualTo(status.name());
        });
        verify(signRequestService, never()).sendReplayNotifications(any());
        verify(signRequestService, never()).deleteDefinitive(anyLong(), anyString());
    }

    private void assertPreserved(SignBook actual, SignBook expected) throws Exception {
        assertThat(actual).usingRecursiveComparison().ignoringAllOverriddenEquals()
                .ignoringFieldsMatchingRegexes(".*deleted", ".*deleteDate", ".*updateBy", ".*binaryFile", ".*transientInputStream")
                .isEqualTo(expected);
        SignRequest signRequest = actual.getSignRequests().get(0);
        assertThat(signRequest.getOriginalDocuments().get(0).getBigFile().getBinaryFile().getBytes(1, 3))
                .containsExactly(1, 2, 3);
        assertThat(signRequest.getSignedDocuments().get(0).getBigFile().getBinaryFile().getBytes(1, 3))
                .containsExactly(4, 5, 6);
    }

    private SignBook fixture(SignRequestStatus status, boolean structured) throws Exception {
        SignBook signBook = new SignBook();
        signBook.setId(42L);
        signBook.setSubject("Subject");
        signBook.setDescription("Description");
        signBook.setStatus(status);
        signBook.setArchiveStatus(ArchiveStatus.archived);
        signBook.setCreateDate(new Date(1000));
        signBook.setExpireDate(new Date(2000));
        signBook.setUpdateDate(new Date(1500));
        signBook.setUpdateBy("previous-editor");
        User user = new User();
        user.setEppn("creator");
        signBook.setCreateBy(user);
        LiveWorkflow liveWorkflow = new LiveWorkflow();
        liveWorkflow.setTitle("Workflow");
        liveWorkflow.setWorkflow(new Workflow());
        liveWorkflow.getLiveWorkflowSteps().add(new LiveWorkflowStep());
        liveWorkflow.setCurrentStep(liveWorkflow.getLiveWorkflowSteps().get(0));
        signBook.setLiveWorkflow(liveWorkflow);
        signBook.getTags().add(new Tag());
        SignRequest signRequest = new SignRequest();
        signRequest.setId(1L);
        signRequest.setToken("token");
        signRequest.setTitle("Document");
        signRequest.setStatus(status);
        signRequest.setArchiveStatus(ArchiveStatus.archived);
        if (structured) {
            signRequest.setBusinessLogVersion(SignRequest.CURRENT_BUSINESS_LOG_VERSION);
        }
        signRequest.setCreateBy(user);
        signRequest.setCreateDate(new Date(1000));
        signRequest.setExportedDocumentURI("smb://archive/signed.pdf");
        Document original = new Document();
        original.setFileName("original.pdf");
        original.getBigFile().setBinaryFile(new SerialBlob(new byte[]{1, 2, 3}));
        signRequest.getOriginalDocuments().add(original);
        Document signed = new Document();
        signed.setFileName("signed.pdf");
        signed.getBigFile().setBinaryFile(new SerialBlob(new byte[]{4, 5, 6}));
        signRequest.getSignedDocuments().add(signed);
        signRequest.getAttachments().add(new Document());
        signRequest.setDocumentsHistory(new Document());
        signRequest.getComments().add(new Comment());
        signRequest.getSignRequestParams().add(new SignRequestParams());
        signRequest.getLinks().add("https://example.org");
        signRequest.getViewedBy().add(user);
        Recipient recipient = new Recipient();
        recipient.setId(5L);
        signRequest.getRecipientHasSigned().put(recipient, new Action());
        signRequest.setAuditTrail(new AuditTrail());
        signRequest.setParentSignBook(signBook);
        signBook.getSignRequests().add(signRequest);
        return signBook;
    }
}
