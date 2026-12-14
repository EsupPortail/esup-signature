package org.esupportail.esupsignature.service;

import org.esupportail.esupsignature.ExpectedErrorLogsExtension;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.esupportail.esupsignature.entity.*;
import org.esupportail.esupsignature.entity.enums.*;
import org.esupportail.esupsignature.exception.EsupSignatureRuntimeException;
import org.esupportail.esupsignature.repository.SignBookRepository;
import org.esupportail.esupsignature.service.utils.pdf.PdfService;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.io.ByteArrayInputStream;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class SignBookResumeTest {

    @RegisterExtension
    final ExpectedErrorLogsExtension expectedLogs = new ExpectedErrorLogsExtension(SignBookService.class);
    private final SignBookService service = mock(SignBookService.class, CALLS_REAL_METHODS);
    private final SignBookRepository books = mock(SignBookRepository.class);
    private final SignRequestService requests = mock(SignRequestService.class);
    private final DocumentService documents = mock(DocumentService.class);
    private final UserService users = mock(UserService.class);
    private final DataService datas = mock(DataService.class);
    private final LogService logs = mock(LogService.class);
    private final CommentService comments = mock(CommentService.class);
    private final PdfService pdfs = mock(PdfService.class, CALLS_REAL_METHODS);
    private final SignBook book = new SignBook();
    private final User creator = user("creator");
    private final List<LiveWorkflowStep> steps = new ArrayList<>();
    private byte[] first;
    private byte[] second;

    @BeforeEach
    void setup() throws Exception {
        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("i18n/messages");
        messages.setDefaultEncoding("UTF-8");
        ReflectionTestUtils.setField(service, "messageSource", messages);
        ReflectionTestUtils.setField(service, "signBookRepository", books);
        ReflectionTestUtils.setField(service, "signRequestService", requests);
        ReflectionTestUtils.setField(service, "documentService", documents);
        ReflectionTestUtils.setField(service, "userService", users);
        ReflectionTestUtils.setField(service, "dataService", datas);
        ReflectionTestUtils.setField(service, "logService", logs);
        ReflectionTestUtils.setField(service, "commentService", comments);
        ReflectionTestUtils.setField(service, "pdfService", pdfs);
        book.setId(1L);
        book.setCreateBy(creator);
        book.setStatus(SignRequestStatus.refused);
        book.setDeleted(false);
        book.setEndDate(new Date());
        LiveWorkflow live = new LiveWorkflow();
        Workflow workflow = new Workflow();
        workflow.setNbDaysBeforeExpire(5);
        live.setWorkflow(workflow);
        for (long id = 10; id <= 30; id += 10) {
            LiveWorkflowStep step = new LiveWorkflowStep();
            step.setId(id);
            step.setSignType(SignType.signature);
            step.setDescription("step" + id);
            step.setAutoSignStatus(true);
            Recipient recipient = new Recipient();
            recipient.setId(id);
            recipient.setUser(user("recipient" + id));
            recipient.setSigned(true);
            step.getRecipients().add(recipient);
            steps.add(step);
        }
        live.setLiveWorkflowSteps(steps);
        live.setCurrentStep(steps.get(2));
        book.setLiveWorkflow(live);
        byte[] original = PdfResumeTest.original();
        first = PdfResumeTest.addLayer(original, "layer_10");
        second = PdfResumeTest.addLayer(first, "layer_20");
        for (long id = 100; id <= 101; id++) {
            SignRequest request = new SignRequest();
            request.setId(id);
            request.setParentSignBook(book);
            request.setCreateBy(creator);
            request.setDeleted(false);
            request.setStatus(SignRequestStatus.refused);
            request.getOriginalDocuments().add(document(original));
            request.getSignedDocuments().add(document(second));
            for (LiveWorkflowStep step : steps) {
                Action action = new Action();
                action.setActionType(step.getId() == 30L ? ActionType.refused : ActionType.signed);
                action.setDate(new Date());
                action.setUserIp("127.0.0.1");
                request.getRecipientHasSigned().put(step.getRecipients().get(0), action);
            }
            book.getSignRequests().add(request);
        }
        when(books.findByIdForUpdate(1L)).thenReturn(Optional.of(book));
        when(users.getByEppn("creator")).thenReturn(creator);
        when(documents.addSignedFile(any(), any(), anyString(), anyString(), any())).thenAnswer(invocation -> {
            SignRequest request = invocation.getArgument(0);
            Document restored = document(invocation.getArgument(1, java.io.InputStream.class).readAllBytes());
            request.getSignedDocuments().add(restored);
            return restored;
        });
        doAnswer(invocation -> {
            book.setStatus(SignRequestStatus.pending);
            book.getSignRequests().forEach(request -> request.setStatus(SignRequestStatus.pending));
            return null;
        }).when(service).pendingSignBook(eq(book), any(), anyString(), anyString(), eq(true), eq(false));
        TransactionSynchronizationManager.initSynchronization();
    }

    @AfterEach
    void cleanup() { TransactionSynchronizationManager.clearSynchronization(); }

    @ParameterizedTest
    @EnumSource(SignRequestStatus.class)
    void restrictsEligibilityToRefusedOrExpired(SignRequestStatus status) {
        book.setStatus(status);
        assertEquals(status == SignRequestStatus.refused || status == SignRequestStatus.expired,
                service.canResumeSignBook(book, "creator"));
    }

    @Test
    void allowsManagersOfMultiDocumentBooksButNotAnAdministratorAlone() {
        User manager = user("manager");
        manager.getRoles().add("ROLE_ADMIN");
        when(users.getByEppn("manager")).thenReturn(manager);
        assertFalse(service.canResumeSignBook(book, "manager"));
        book.getLiveWorkflow().getWorkflow().getManagers().add(manager.getEmail());
        assertTrue(service.canResumeSignBook(book, "manager"));
        book.setArchiveStatus(ArchiveStatus.archived);
        assertTrue(service.canResumeSignBook(book, "manager"));
        book.setArchiveStatus(ArchiveStatus.cleaned);
        assertFalse(service.canResumeSignBook(book, "manager"));
    }

    @Test
    void resumesAnAutomaticallyArchivedRefusalAndClearsTheOldActiveExportReference() {
        book.setArchiveStatus(ArchiveStatus.archived);
        for (SignRequest request : book.getSignRequests()) {
            request.setStatus(SignRequestStatus.completed);
            request.setArchiveStatus(ArchiveStatus.archived);
            request.setExportedDocumentURI("file:///archive/old-document.pdf");
            request.setCleanDocumentsHistoryDate(new Date());
        }
        assertTrue(service.getResumeSteps(book, "creator").get(1).isAvailable());
        service.resumeSignBook(1L, 2, null, "creator", 101L);
        assertEquals(ArchiveStatus.none, book.getArchiveStatus());
        assertEquals(SignRequestStatus.pending, book.getStatus());
        for (SignRequest request : book.getSignRequests()) {
            assertEquals(ArchiveStatus.none, request.getArchiveStatus());
            assertNull(request.getExportedDocumentURI());
            assertNull(request.getCleanDocumentsHistoryDate());
            assertEquals(2, request.getSignedDocuments().size());
        }
        verify(documents, never()).delete(any(Document.class));
    }

    @Test
    void restoresAllDocumentsPreservesHistoryAndOnlyResetsAffectedDecisions() throws Exception {
        assertEquals(101L, service.resumeSignBook(1L, 2, "  reprise  ", "creator", 101L));
        assertEquals(steps.get(1), book.getLiveWorkflow().getCurrentStep());
        assertNull(book.getEndDate());
        assertNotNull(book.getUpdateDate());
        assertTrue(book.getExpireDate().after(new Date()));
        assertEquals(Boolean.TRUE, steps.get(0).getAutoSignStatus());
        assertNull(steps.get(1).getAutoSignStatus());
        for (SignRequest request : book.getSignRequests()) {
            assertEquals(Set.of("layer_10"), pdfs.getApplicationLayerNames(request.getLastSignedDocument().getInputStream().readAllBytes()));
            assertEquals(2, request.getSignedDocuments().size());
            assertArrayEquals(second, request.getSignedDocuments().get(0).getInputStream().readAllBytes());
            assertEquals(ActionType.signed, request.getRecipientHasSigned().get(steps.get(0).getRecipients().get(0)).getActionType());
            Action reset = request.getRecipientHasSigned().get(steps.get(1).getRecipients().get(0));
            assertEquals(ActionType.none, reset.getActionType());
            assertNull(reset.getDate());
            assertNull(reset.getUserIp());
            verify(comments).create(eq(request.getId()), eq("reprise"), isNull(), isNull(), isNull(), isNull(), eq(true), isNull(), eq("creator"));
            verify(requests).updateStatus(eq(request.getId()), eq(SignRequestStatus.draft), eq(BusinessActionType.STEP_CHANGED),
                    anyString(), eq("reprise"), eq("SUCCESS"), isNull(), isNull(), isNull(), eq(2), eq("creator"), eq("creator"));
        }
        verify(requests, never()).sendResumeNotifications(any(), any(), any());
        TransactionSynchronizationManager.getSynchronizations().forEach(synchronization -> synchronization.afterCommit());
        verify(requests).sendResumeNotifications(1L, 20L, "creator");
        assertThrows(AccessDeniedException.class, () -> service.resumeSignBook(1L, 2, null, "creator", null));
    }

    @Test
    void permitsALaterCertificateButRejectsEarlierOrUnidentifiedCertificates() throws Exception {
        byte[] certified = PdfResumeTest.addCertificate(second);
        book.getSignRequests().get(0).getSignedDocuments().add(document(certified));
        Log certificate = new Log();
        certificate.setSignLevel("advanced");
        certificate.setStepNumber(3);
        when(logs.getFullBySignRequest(100L)).thenReturn(List.of(certificate));
        assertTrue(service.getResumeSteps(book, "creator").get(1).isAvailable());
        certificate.setStepNumber(1);
        assertFalse(service.getResumeSteps(book, "creator").get(1).isAvailable());
        certificate.setStepNumber(null);
        assertFalse(service.getResumeSteps(book, "creator").get(1).isAvailable());
        verifyNoInteractions(documents, comments);
    }

    @Test
    void usesAnOlderUnsignedDocumentWhenTheLatestPdfHasNoUsefulRevision() throws Exception {
        try (org.apache.pdfbox.pdmodel.PDDocument pdf = org.apache.pdfbox.Loader.loadPDF(second)) {
            java.io.ByteArrayOutputStream output = new java.io.ByteArrayOutputStream();
            pdf.save(output);
            SignRequest request = book.getSignRequests().get(0);
            request.getSignedDocuments().clear();
            request.getSignedDocuments().add(document(first));
            request.getSignedDocuments().add(document(output.toByteArray()));
            assertTrue(service.getResumeSteps(book, "creator").get(1).isAvailable());
            request.getSignedDocuments().remove(0);
            assertFalse(service.getResumeSteps(book, "creator").get(1).isAvailable());
        }
    }

    @Test
    void refusesUnavailableRevisionsFormsAndPendingSignaturesWithoutMutation() {
        when(requests.hasSignatureInProgress(101L)).thenReturn(true);
        assertThrows(EsupSignatureRuntimeException.class, () -> service.resumeSignBook(1L, 2, null, "creator", null));
        when(requests.hasSignatureInProgress(101L)).thenReturn(false);
        Data data = new Data();
        data.getDatas().put("unrecoverable", "value");
        when(datas.getBySignBookForUpdate(book)).thenReturn(data);
        assertThrows(EsupSignatureRuntimeException.class, () -> service.resumeSignBook(1L, 2, null, "creator", null));
        assertThrows(EsupSignatureRuntimeException.class, () -> service.resumeSignBook(1L, 0, null, "creator", null));
        assertThrows(EsupSignatureRuntimeException.class, () -> service.resumeSignBook(1L, 4, null, "creator", null));
        assertEquals(SignRequestStatus.refused, book.getStatus());
        verifyNoInteractions(documents, comments);
    }

    @Test
    void resumesWithObsoleteFieldsWhileRestoringTheFieldsPresentInThePdf() throws Exception {
        Data data = new Data();
        data.getDatas().put("FORMADE1", "newer-value");
        data.getDatas().put("FORMADE1_3", "stored-value");
        when(datas.getBySignBookForUpdate(book)).thenReturn(data);
        Field field = new Field();
        field.setName("FORMADE1");
        field.setDefaultValue("restored-value");
        doReturn(List.of(field)).when(pdfs).getAcroFormFields(any(byte[].class));

        service.resumeSignBook(1L, 2, null, "creator", null);

        assertEquals("restored-value", data.getDatas().get("FORMADE1"));
        assertEquals("stored-value", data.getDatas().get("FORMADE1_3"));
        assertEquals(SignRequestStatus.pending, data.getStatus());
        assertEquals(SignRequestStatus.pending, book.getStatus());
    }

    @Test
    void rejectsSignedDocumentsWhoseApplicationLayersHaveDisappeared() throws Exception {
        book.getSignRequests().get(0).getSignedDocuments().clear();
        book.getSignRequests().get(0).getSignedDocuments().add(document(PdfResumeTest.original()));
        assertThrows(EsupSignatureRuntimeException.class, () -> service.resumeSignBook(1L, 2, null, "creator", null));
        verifyNoInteractions(documents, comments);
    }

    @Test
    void keepsTheResumedStateIfNotificationsFailAfterCommit() {
        service.resumeSignBook(1L, 2, null, "creator", null);
        doThrow(new IllegalStateException("mail failure")).when(requests).sendResumeNotifications(1L, 20L, "creator");
        assertThrows(org.esupportail.esupsignature.exception.EsupSignatureMailException.class, () ->
                TransactionSynchronizationManager.getSynchronizations().get(0).afterCommit());
        assertEquals(SignRequestStatus.pending, book.getStatus());
    }

    @Test
    void clearsExpiredDeadlineWhenNoDelayExistsAndAllowsAnEmptyComment() {
        book.setStatus(SignRequestStatus.expired);
        book.setExpireDate(new Date(0));
        book.getLiveWorkflow().setWorkflow(null);
        service.resumeSignBook(1L, 1, " ", "creator", null);
        assertNull(book.getExpireDate());
        verifyNoInteractions(comments);
    }

    private static User user(String eppn) {
        User user = new User();
        user.setEppn(eppn);
        user.setEmail(eppn + "@example.org");
        user.setUserType(UserType.ldap);
        return user;
    }

    private static Document document(byte[] bytes) {
        Document document = mock(Document.class);
        when(document.getInputStream()).thenAnswer(invocation -> new ByteArrayInputStream(bytes));
        when(document.getFileName()).thenReturn("document.pdf");
        when(document.isPdf()).thenReturn(true);
        return document;
    }
}
