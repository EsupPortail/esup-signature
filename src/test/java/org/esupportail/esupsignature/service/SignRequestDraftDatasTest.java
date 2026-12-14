package org.esupportail.esupsignature.service;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.slf4j.LoggerFactory;
import org.springframework.context.support.ResourceBundleMessageSource;

import org.esupportail.esupsignature.entity.*;
import org.esupportail.esupsignature.entity.enums.ActionType;
import org.esupportail.esupsignature.entity.enums.BusinessActionType;
import org.esupportail.esupsignature.entity.enums.SignRequestStatus;
import org.esupportail.esupsignature.entity.enums.SignType;
import org.esupportail.esupsignature.repository.SignBookRepository;
import org.esupportail.esupsignature.service.utils.pdf.PdfService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

import java.io.ByteArrayInputStream;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class SignRequestDraftDatasTest {

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {true, false})
    void distinguishesAnIntermediateStepFromDefinitiveCompletion(boolean hasNextStep) {
        SignBook signBook = request.getParentSignBook();
        signBook.getSignRequests().add(request);
        LiveWorkflow liveWorkflow = signBook.getLiveWorkflow();
        liveWorkflow.getLiveWorkflowSteps().add(liveWorkflow.getCurrentStep());
        if (hasNextStep) {
            liveWorkflow.getLiveWorkflowSteps().add(new LiveWorkflowStep());
        }
        Action action = new Action();
        action.setActionType(ActionType.signed);
        request.getRecipientHasSigned().put(recipient, action);
        ResourceBundleMessageSource messageSource = new ResourceBundleMessageSource();
        messageSource.setBasename("i18n/messages");
        messageSource.setDefaultEncoding("UTF-8");
        ReflectionTestUtils.setField(service, "messageSource", messageSource);
        doAnswer(invocation -> {
            SignRequestStatus status = invocation.getArgument(1);
            if (status != null) {
                request.setStatus(status);
            }
            return null;
        }).when(service).updateStatus(eq(42L), any(), any(BusinessActionType.class), anyString(),
                nullable(String.class), anyString(), nullable(Integer.class), nullable(Integer.class),
                nullable(Integer.class), nullable(Integer.class), anyString(), anyString());

        org.esupportail.esupsignature.service.utils.StepStatus result = service.applyEndOfSignRules(
                42L, "user@example.org", "user@example.org", SignType.signature, null);

        if (hasNextStep) {
            assertThat(result).isEqualTo(org.esupportail.esupsignature.service.utils.StepStatus.completed);
            verify(service).updateStatus(eq(42L), eq(SignRequestStatus.completed), eq(BusinessActionType.STEP_COMPLETED),
                    anyString(), isNull(), eq("SUCCESS"), isNull(), isNull(), isNull(), eq(1), anyString(), anyString());
            verify(service, never()).completeSignRequests(anyList(), anyString());
            assertThat(liveWorkflow.getCurrentStepNumber()).isEqualTo(2);
        } else {
            assertThat(result).isEqualTo(org.esupportail.esupsignature.service.utils.StepStatus.last_end);
            verify(service).updateStatus(eq(42L), eq(SignRequestStatus.completed), eq(BusinessActionType.REQUEST_COMPLETED),
                    anyString(), isNull(), eq("SUCCESS"), isNull(), isNull(), isNull(), isNull(), anyString(), anyString());
        }
    }

    private final SignRequestService service = mock(SignRequestService.class, CALLS_REAL_METHODS);
    private final SignRequest request = new SignRequest();
    private final Recipient recipient = new Recipient();
    private final DataService dataService = mock(DataService.class);
    private final RecipientService recipientService = mock(RecipientService.class);

    @BeforeEach
    void setUp() throws Exception {
        ResourceBundleMessageSource messageSource = new ResourceBundleMessageSource();
        messageSource.setBasename("i18n/messages");
        messageSource.setDefaultEncoding("UTF-8");
        ReflectionTestUtils.setField(service, "messageSource", messageSource);
        request.setId(42L);
        request.setStatus(SignRequestStatus.pending);
        User user = new User();
        user.setEppn("user@example.org");
        recipient.setUser(user);
        LiveWorkflowStep step = new LiveWorkflowStep();
        step.setAllSignToComplete(false);
        step.getRecipients().add(recipient);
        LiveWorkflow workflow = new LiveWorkflow();
        workflow.setCurrentStep(step);
        SignBook book = new SignBook();
        book.setLiveWorkflow(workflow);
        request.setParentSignBook(book);
        doReturn(request).when(service).getById(42L);

        SignBookRepository repository = mock(SignBookRepository.class);
        when(repository.findBySignRequestIdForUpdate(42L)).thenReturn(Optional.of(book));
        ReflectionTestUtils.setField(service, "signBookRepository", repository);
        ReflectionTestUtils.setField(service, "dataService", dataService);
        ReflectionTestUtils.setField(service, "recipientService", recipientService);
        doReturn(null).when(service).updateStatus(eq(42L), any(), any(BusinessActionType.class), anyString(),
                nullable(String.class), anyString(), nullable(Integer.class), nullable(Integer.class),
                nullable(Integer.class), nullable(Integer.class), anyString(), anyString());
        PdfService pdfService = mock(PdfService.class);
        ReflectionTestUtils.setField(service, "pdfService", pdfService);
        Field editable = new Field();
        editable.setName("name");
        editable.setEditable(true);
        Field readOnly = new Field();
        readOnly.setName("locked");
        when(pdfService.getAcroFormFields(any(byte[].class))).thenReturn(List.of(editable, readOnly));
        Document document = mock(Document.class);
        when(document.isPdf()).thenReturn(true);
        when(document.getInputStream()).thenAnswer(invocation -> new ByteArrayInputStream(new byte[0]));
        doReturn(List.of(document)).when(service).getToSignDocuments(42L);
    }

    @Test
    void savesAndRestoresOnlyEditableFieldsIncludingClearedValues() throws Exception {
        service.saveDraftDatas(42L, Map.of("name", "Alice", "locked", "changed", "unknown", "ignored"), "user@example.org");
        assertThat(service.getDraftDatas(request, "user@example.org")).containsExactlyEntriesOf(Map.of("name", "Alice"));
        DataDraft draft = recipient.getDataDrafts().get(0);
        service.saveDraftDatas(42L, Map.of("name", ""), "user@example.org");
        assertThat(recipient.getDataDrafts()).containsExactly(draft);
        assertThat(service.getDraftDatas(request, "user@example.org")).containsEntry("name", "");
    }

    @Test
    void isolatesDocumentsAndRecipientsAndDeletesOnlyTheSignedDocument() throws Exception {
        SignRequest otherRequest = new SignRequest();
        otherRequest.setId(43L);
        otherRequest.setParentSignBook(request.getParentSignBook());
        DataDraft otherDraft = new DataDraft();
        otherDraft.setSignRequest(otherRequest);
        otherDraft.setRecipient(recipient);
        otherDraft.getDatas().put("name", "Other document");
        recipient.getDataDrafts().add(otherDraft);
        service.saveDraftDatas(42L, Map.of("name", "Alice"), "user@example.org");

        assertThat(service.getDraftDatas(request, "other@example.org")).isEmpty();
        assertThat(service.getDraftDatas(otherRequest, "user@example.org")).containsEntry("name", "Other document");
        when(recipientService.validateRecipient(request, "user@example.org")).thenReturn(true);
        service.applyEndOfSignRules(42L, "user@example.org", "user@example.org", SignType.signature, null);
        assertThat(request.getParentSignBook().getUpdateDate()).isNotNull();
        assertThat(recipient.getDataDrafts()).containsExactly(otherDraft);
    }

    @Test
    void keepsTheDraftWhenSignatureCompletionFails() throws Exception {
        service.saveDraftDatas(42L, Map.of("name", "Alice"), "user@example.org");
        when(recipientService.validateRecipient(request, "user@example.org")).thenThrow(new IllegalStateException());
        assertThatThrownBy(() -> service.applyEndOfSignRules(42L, "user@example.org", "user@example.org", SignType.signature, null))
                .isInstanceOf(IllegalStateException.class);
        assertThat(service.getDraftDatas(request, "user@example.org")).containsEntry("name", "Alice");
    }

    @Test
    void refusesToRecreateADraftAfterSignature() {
        Action action = new Action();
        action.setActionType(ActionType.signed);
        request.getRecipientHasSigned().put(recipient, action);
        assertThatThrownBy(() -> service.saveDraftDatas(42L, Map.of("name", "Alice"), "user@example.org"))
                .isInstanceOf(ResponseStatusException.class);
        assertThat(recipient.getDataDrafts()).isEmpty();
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {true, false})
    void returnsConflictWhenRecipientIsNoLongerInTheCurrentStep(boolean hasCurrentStep) throws Exception {
        service.saveDraftDatas(42L, Map.of("name", "Alice"), "user@example.org");
        if (hasCurrentStep) {
            request.getParentSignBook().getLiveWorkflow().setCurrentStep(new LiveWorkflowStep());
        } else {
            request.getParentSignBook().getLiveWorkflow().setCurrentStep(null);
        }
        Logger logger = (Logger) LoggerFactory.getLogger(SignRequestService.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        try {
            assertThatThrownBy(() -> service.saveDraftDatas(42L, Map.of("name", "Changed"), "user@example.org"))
                    .isInstanceOfSatisfying(ResponseStatusException.class,
                            exception -> assertThat(exception.getStatusCode()).isEqualTo(org.springframework.http.HttpStatus.CONFLICT));
            assertThat(appender.list).singleElement().satisfies(event -> {
                assertThat(event.getLevel()).isEqualTo(Level.ERROR);
                assertThat(event.getFormattedMessage()).contains("409", "signRequestId=42", "userEppn=user@example.org");
                assertThat(event.getThrowableProxy()).isNull();
            });
        } finally {
            logger.detachAppender(appender);
            appender.stop();
        }
        assertThat(recipient.getDataDrafts()).hasSize(1);
        assertThat(recipient.getDataDrafts().get(0).getDatas()).containsEntry("name", "Alice");
    }

    @Test
    void leavesAssociatedFormsOnTheirExistingSavePath() {
        Data data = new Data();
        data.setForm(new Form());
        when(dataService.getBySignBook(request.getParentSignBook())).thenReturn(data);
        assertThatThrownBy(() -> service.saveDraftDatas(42L, Map.of("name", "Alice"), "user@example.org"))
                .isInstanceOf(ResponseStatusException.class);
        assertThat(recipient.getDataDrafts()).isEmpty();
    }

    @Test
    void removesAnEmptyDraft() throws Exception {
        service.saveDraftDatas(42L, Map.of("name", "Alice"), "user@example.org");
        service.saveDraftDatas(42L, Map.of(), "user@example.org");
        assertThat(recipient.getDataDrafts()).isEmpty();
    }
}
