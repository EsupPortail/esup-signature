package org.esupportail.esupsignature.service;

import com.fasterxml.jackson.databind.json.JsonMapper;
import org.esupportail.esupsignature.entity.*;
import org.esupportail.esupsignature.entity.enums.*;
import org.esupportail.esupsignature.service.utils.StepStatus;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.context.i18n.LocaleContext;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class MassSignNexuTest {
    private LocaleContext localeContext;

    @BeforeEach
    void setLocale() {
        localeContext = LocaleContextHolder.getLocaleContext();
        LocaleContextHolder.setLocale(Locale.FRENCH);
    }

    @AfterEach
    void restoreLocale() {
        LocaleContextHolder.setLocaleContext(localeContext);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void cancelsValidRequestWhenAnotherRequestIsNotSignable(boolean invalidFirst) throws Exception {
        SignBookService signBookService = mock(SignBookService.class, CALLS_REAL_METHODS);
        SignRequestService signRequestService = mock(SignRequestService.class);
        ReportService reportService = mock(ReportService.class);
        ResourceBundleMessageSource messageSource = new ResourceBundleMessageSource();
        messageSource.setBasename("i18n/messages");
        messageSource.setDefaultEncoding("UTF-8");
        messageSource.setFallbackToSystemLocale(false);
        ReflectionTestUtils.setField(signBookService, "signRequestService", signRequestService);
        ReflectionTestUtils.setField(signBookService, "reportService", reportService);
        ReflectionTestUtils.setField(signBookService, "messageSource", messageSource);
        ReflectionTestUtils.setField(signBookService, "objectMapper", new JsonMapper());
        SignWithService signWithService = mock(SignWithService.class);
        when(signWithService.getAuthorizedSignWiths(anyString(), any(SignRequest.class), anyBoolean()))
                .thenReturn(List.of(SignWith.values()));
        ReflectionTestUtils.setField(signBookService, "signWithService", signWithService);
        User user = new User();
        user.setEppn("signer");
        Recipient recipient = new Recipient();
        recipient.setUser(user);
        SignRequest valid = mock(SignRequest.class, RETURNS_DEEP_STUBS);
        SignRequest invalid = mock(SignRequest.class, RETURNS_DEEP_STUBS);
        when(valid.getId()).thenReturn(1L);
        when(invalid.getId()).thenReturn(2L);
        for (SignRequest request : List.of(valid, invalid)) {
            when(request.getStatus()).thenReturn(SignRequestStatus.pending);
            when(request.getParentSignBook().getId()).thenReturn(7L);
            when(request.getParentSignBook().getLiveWorkflow().getCurrentStep().getSignType()).thenReturn(SignType.signature);
        }
        when(valid.getParentSignBook().getLiveWorkflow().getCurrentStep().getRecipients()).thenReturn(List.of(recipient));
        when(invalid.getParentSignBook().getLiveWorkflow().getCurrentStep().getRecipients()).thenReturn(List.of());
        List<SignRequest> requests = List.of(valid, invalid);
        if (invalidFirst) {
            requests = List.of(invalid, valid);
        }
        when(valid.getParentSignBook().getSignRequests()).thenReturn(requests);
        when(signRequestService.getById(1L)).thenReturn(valid);
        doReturn(true).when(signBookService).checkUserViewRights("signer", "signer", 7L);
        Report report = new Report();
        report.setId(3L);
        when(reportService.createReport("signer")).thenReturn(report);
        assertThat(signBookService.initMassSign("signer", "signer", "[\"1\"]", new MockHttpSession(),
                null, "nexuCert", null)).isEqualTo("La signature en masse a rencontré une erreur. Une des demandes présente un problème "
                        + "(vous n’êtes pas l’un des signataires de l’étape). Consultez les rapports de signature en masse pour en connaître le résultat.");
        verify(reportService).addSignRequestToReport(3L, 1L, ReportStatus.cancelled, "signer");
        verify(reportService).addSignRequestToReport(3L, 2L, ReportStatus.userNotInCurrentStep, "signer");
        verify(signBookService, never()).initSign(anyLong(), any(), any(), any(), any(), any(), any(), any(), any(), any(), anyBoolean());
        verify(reportService, never()).addSignRequestToReport(anyLong(), anyLong(), eq(ReportStatus.signed), anyString());

        verify(reportService, never()).delete(anyLong());

        // The same batch can start NexU once all requests are signable.
        when(invalid.getParentSignBook().getLiveWorkflow().getCurrentStep().getRecipients()).thenReturn(List.of(recipient));
        doReturn(StepStatus.nexu_redirect).when(signBookService).initSign(anyLong(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), anyBoolean());
        assertThat(signBookService.initMassSign("signer", "signer", "[\"1\"]", new MockHttpSession(),
                null, "nexuCert", null)).isEqualTo("initNexu");
        verify(reportService).delete(3L);
        verify(reportService, never()).addSignRequestToReport(anyLong(), anyLong(), eq(ReportStatus.signed), anyString());
    }
}
