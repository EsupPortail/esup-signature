package org.esupportail.esupsignature.service;

import com.fasterxml.jackson.databind.json.JsonMapper;
import org.esupportail.esupsignature.dto.page.user.signbook.MassSignPreviewDto;
import org.esupportail.esupsignature.entity.*;
import org.esupportail.esupsignature.entity.enums.*;
import org.esupportail.esupsignature.service.utils.StepStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.util.ReflectionTestUtils;
import java.util.List;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class MassSignPreviewTest {
    private SignBookService signBookService;
    private SignRequestService signRequestService;
    private ReportService reportService;
    private SignWithService signWithService;
    private SignRequest kept;

    @BeforeEach
    void setup() {
        signBookService = mock(SignBookService.class, CALLS_REAL_METHODS);
        signRequestService = mock(SignRequestService.class);
        reportService = mock(ReportService.class);
        signWithService = mock(SignWithService.class);
        ReflectionTestUtils.setField(signBookService, "objectMapper", new JsonMapper());
        ReflectionTestUtils.setField(signBookService, "signRequestService", signRequestService);
        ReflectionTestUtils.setField(signBookService, "reportService", reportService);
        ReflectionTestUtils.setField(signBookService, "signWithService", signWithService);
        ResourceBundleMessageSource messageSource = new ResourceBundleMessageSource();
        messageSource.setBasename("i18n/messages");
        messageSource.setDefaultEncoding("UTF-8");
        ReflectionTestUtils.setField(signBookService, "messageSource", messageSource);
        User user = new User();
        user.setEppn("signer");
        Recipient recipient = new Recipient();
        recipient.setUser(user);
        SignBook excludedBook = mock(SignBook.class, RETURNS_DEEP_STUBS);
        SignBook keptBook = mock(SignBook.class, RETURNS_DEEP_STUBS);
        for (SignBook signBook : List.of(excludedBook, keptBook)) {
            when(signBook.getLiveWorkflow().getCurrentStep().getRecipients()).thenReturn(List.of(recipient));
            when(signBook.getLiveWorkflow().getCurrentStep().getSignType()).thenReturn(SignType.signature);
        }
        when(excludedBook.getId()).thenReturn(7L);
        when(keptBook.getId()).thenReturn(8L);
        when(excludedBook.getSubject()).thenReturn("Excluded book");
        when(keptBook.getSubject()).thenReturn("Kept book");
        SignRequest validSibling = request(1L, excludedBook);
        SignRequest invalid = request(2L, excludedBook);
        when(invalid.getStatus()).thenReturn(SignRequestStatus.completed);
        kept = request(3L, keptBook);
        when(excludedBook.getSignRequests()).thenReturn(List.of(validSibling, invalid));
        when(keptBook.getSignRequests()).thenReturn(List.of(kept));
        doReturn(true).when(signBookService).checkUserViewRights(eq("signer"), eq("signer"), anyLong());
        when(signWithService.getAuthorizedSignWiths(anyString(), any(SignRequest.class), anyBoolean()))
                .thenReturn(List.of(SignWith.values()));
        Report report = new Report();
        report.setId(42L);
        when(reportService.createReport("signer")).thenReturn(report);
    }

    private SignRequest request(Long id, SignBook signBook) {
        SignRequest signRequest = mock(SignRequest.class);
        when(signRequest.getId()).thenReturn(id);
        when(signRequest.getTitle()).thenReturn("Titre de la demande " + id);
        Document document = new Document();
        document.setFileName("document-" + id + ".pdf");
        when(signRequestService.getToSignDocuments(id)).thenReturn(List.of(document));
        when(signRequest.getParentSignBook()).thenReturn(signBook);
        when(signRequest.getStatus()).thenReturn(SignRequestStatus.pending);
        when(signRequestService.getById(id)).thenReturn(signRequest);
        when(signRequestService.getCurrentStepSignRequestParams(signRequest, "signer"))
                .thenReturn(List.of(new SignRequestParams()));
        return signRequest;
    }

    @ParameterizedTest
    @EnumSource(SignWith.class)
    void excludesWholeBookAndExecutesOnlyConfirmedValidBook(SignWith mode) throws Exception {
        MassSignPreviewDto preview = signBookService.previewMassSign("signer", "signer", "[1,3,1]", mode.name());
        assertThat(preview.getSignBooks()).hasSize(2);
        assertThat(preview.getSignBooks().get(0).isValid()).isFalse();
        assertThat(preview.getSignBooks().get(0).getSignRequests().get(1).getFailure()).isEqualTo(ReportStatus.badStatus);
        assertThat(preview.getValidIds()).containsExactly(3L);
        assertThat(preview.getSignBooks().get(1).getSignRequests().get(0).getFileNames()).containsExactly("document-3.pdf");
        verifyNoInteractions(reportService);
        verify(signBookService, never()).initSign(anyLong(), any(), any(), any(), any(), any(), any(), any(), any(), any(), anyBoolean());
        StepStatus status = StepStatus.completed;
        if (mode == SignWith.nexuCert) status = StepStatus.nexu_redirect;
        doReturn(status).when(signBookService).initSign(eq(3L), any(), any(), any(), any(), eq(mode.name()), any(), any(), any(), any(), anyBoolean());
        signBookService.initMassSign("signer", "signer", "[3]", new MockHttpSession(), null, mode.name(), null);
        verify(signBookService).initSign(eq(3L), any(), any(), any(), any(), eq(mode.name()), any(), any(), any(), any(), anyBoolean());
        verify(signBookService, never()).initSign(eq(1L), any(), any(), any(), any(), any(), any(), any(), any(), any(), anyBoolean());
        verify(signBookService, never()).initSign(eq(2L), any(), any(), any(), any(), any(), any(), any(), any(), any(), anyBoolean());
    }

    @ParameterizedTest
    @EnumSource(SignWith.class)
    void rechecksStatusAfterConfirmationWithoutStartingAnySignature(SignWith mode) throws Exception {
        assertThat(signBookService.previewMassSign("signer", "signer", "[3]", mode.name()).getValidIds()).containsExactly(3L);
        when(kept.getStatus()).thenReturn(SignRequestStatus.completed);
        assertThat(signBookService.initMassSign("signer", "signer", "[3]", new MockHttpSession(), null, mode.name(), null)).isNotBlank();
        verify(signBookService, never()).initSign(anyLong(), any(), any(), any(), any(), any(), any(), any(), any(), any(), anyBoolean());
        verify(reportService).addSignRequestToReport(42L, 3L, ReportStatus.badStatus, "signer");
    }

    @Test
    void previewWithoutModeListsDocumentsWithoutEvaluatingEligibility() throws Exception {
        MassSignPreviewDto preview = signBookService.previewMassSign("signer", "signer", "[1,3]", "");
        assertThat(preview.getSignBooks()).hasSize(2);
        assertThat(preview.getSignBooks().get(0).getSignRequests()).hasSize(2);
        assertThat(preview.getSignBooks().get(0).getSignRequests().get(1).getFailure()).isNull();
        verifyNoInteractions(signWithService);
    }

    @Test
    void rejectsInvisibleRequestsAndReportsNoValidIdsWhenAllBooksAreExcluded() throws Exception {
        assertThat(signBookService.previewMassSign("signer", "signer", "[1]", "nexuCert").getValidIds()).isEmpty();
        doReturn(false).when(signBookService).checkUserViewRights("signer", "signer", 8L);
        assertThatThrownBy(() -> signBookService.previewMassSign("signer", "signer", "[3]", "nexuCert"))
                .isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(reportService);
    }

    @Test
    void rejectsUnavailableModeAndExpiredRequests() throws Exception {
        when(signWithService.getAuthorizedSignWiths("signer", kept, false)).thenReturn(List.of(SignWith.userCert));
        MassSignPreviewDto preview = signBookService.previewMassSign("signer", "signer", "[3]", "nexuCert");
        assertThat(preview.getValidIds()).isEmpty();
        assertThat(preview.getSignBooks().get(0).getSignRequests().get(0).getFailure()).isEqualTo(ReportStatus.signTypeNotCompliant);
        when(kept.hasExpired()).thenReturn(true);
        assertThat(signBookService.previewMassSign("signer", "signer", "[3]", "userCert").getValidIds()).isEmpty();
    }
    @Test
    void nexuExcludesBooksWhoseStepDoesNotUseCertificateSignature() throws Exception {
        when(kept.getParentSignBook().getLiveWorkflow().getCurrentStep().getSignType()).thenReturn(SignType.visa);
        assertThat(signBookService.previewMassSign("signer", "signer", "[3]", "nexuCert").getValidIds()).isEmpty();
    }

    @Test
    void validatesVisaUsingItsEffectiveModeAndAllowsHiddenVisaWithoutPlacement() throws Exception {
        when(kept.getParentSignBook().getLiveWorkflow().getCurrentStep().getSignType()).thenReturn(SignType.visa);
        when(signRequestService.getCurrentStepSignRequestParams(kept, "signer")).thenReturn(List.of());
        assertThat(signBookService.previewMassSign("signer", "signer", "[3]", "userCert").getValidIds()).isEmpty();
        when(kept.getParentSignBook().getLiveWorkflow().getCurrentStep().getSignType()).thenReturn(SignType.hiddenVisa);
        assertThat(signBookService.previewMassSign("signer", "signer", "[3]", "imageStamp").getValidIds()).containsExactly(3L);
    }

    @Test
    void preservesRealFileNamesAndExtensionsForMultipleDocuments() throws Exception {
        Document contract = new Document();
        contract.setFileName("Contrat signé.PDF");
        Document attachment = new Document();
        attachment.setFileName("Annexe <validée> & détails.docx");
        when(signRequestService.getToSignDocuments(3L)).thenReturn(List.of(contract, attachment));
        MassSignPreviewDto preview = signBookService.previewMassSign("signer", "signer", "[3]", "userCert");
        assertThat(preview.getSignBooks().get(0).getSignRequests().get(0).getFileNames())
                .containsExactly("Contrat signé.PDF", "Annexe <validée> & détails.docx");
    }

}
