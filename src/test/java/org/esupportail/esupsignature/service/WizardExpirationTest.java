package org.esupportail.esupsignature.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.esupportail.esupsignature.dto.ws.WorkflowStepDto;
import org.esupportail.esupsignature.entity.LiveWorkflow;
import org.esupportail.esupsignature.entity.SignBook;
import org.esupportail.esupsignature.exception.EsupSignatureRuntimeException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.context.support.StaticMessageSource;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Answers.CALLS_REAL_METHODS;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class WizardExpirationTest {

    private final SignBook book = new SignBook();
    private final SignBookService service = mock(SignBookService.class, CALLS_REAL_METHODS);

    WizardExpirationTest() {
        book.setCreateDate(new Date(1700000000000L));
        book.setLiveWorkflow(new LiveWorkflow());
        doReturn(book).when(service).getById(7L);
        doReturn(book).when(service).updateSignBook(eq(7L), any(), any(), any());
        StaticMessageSource messages = new StaticMessageSource();
        messages.addMessage("wizard.expiration.dateRequired", Locale.FRENCH, "Date requise");
        messages.addMessage("wizard.expiration.invalidMode", Locale.FRENCH, "Mode invalide");
        ReflectionTestUtils.setField(service, "messageSource", messages);
    }

    @Test
    void customWizardSetsTheFixedDateReceivedFromTheBrowser() throws Exception {
        WorkflowStepDto step = new ObjectMapper().findAndRegisterModules().readValue(
                "{\"expirationMode\":\"date\",\"expireDate\":\"2026-10-12T14:30\"}", WorkflowStepDto.class);

        service.updateSignBookWithStep(7L, List.of(step));

        assertThat(book.getExpireDate()).isEqualTo(Date.from(
                LocalDateTime.of(2026, 10, 12, 14, 30).atZone(ZoneId.systemDefault()).toInstant()));
    }

    @Test
    void fastWizardAppliesExpirationBeforeStartingTheRequest() throws Exception {
        WorkflowStepDto step = new WorkflowStepDto();
        step.setExpirationMode("days");
        step.setNbDaysBeforeExpire(7);
        step.setRecipientsCCEmails(null);
        List<WorkflowStepDto> steps = List.of(step);
        doAnswer(invocation -> {
            Calendar expected = Calendar.getInstance();
            expected.setTime(book.getCreateDate());
            expected.add(Calendar.DAY_OF_MONTH, 7);
            assertThat(book.getExpireDate()).isEqualTo(expected.getTime());
            return Map.of();
        }).when(service).sendSignBook(book, true, null, steps, "user", "user", false);

        service.startFastSignBook(7L, true, steps, "user", "user", false, false, true);

        verify(service).sendSignBook(book, true, null, steps, "user", "user", false);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(ints = {-1, 0, 1, 12})
    void customWizardCalculatesDaysFromCreationOrDisablesExpiration(Integer days) {
        book.setExpireDate(new Date());
        WorkflowStepDto step = new WorkflowStepDto();
        step.setExpirationMode("days");
        step.setNbDaysBeforeExpire(days);

        service.updateSignBookWithStep(7L, List.of(step));

        if (days == null || days <= 0) {
            assertThat(book.getExpireDate()).isNull();
        } else {
            Calendar expected = Calendar.getInstance();
            expected.setTime(book.getCreateDate());
            expected.add(Calendar.DAY_OF_MONTH, days);
            assertThat(book.getExpireDate()).isEqualTo(expected.getTime());
        }
    }

    @Test
    void absenceOfExpirationSettingsPreservesTheDateAcrossWizardSteps() {
        Date date = new Date(1701000000000L);
        book.setExpireDate(date);
        WorkflowStepDto step = new WorkflowStepDto();
        service.updateSignBookWithStep(7L, List.of(step));
        assertThat(book.getExpireDate()).isEqualTo(date);
        step.setExpirationMode("none");
        service.updateSignBookWithStep(7L, List.of(step));
        assertThat(book.getExpireDate()).isNull();
    }

    @Test
    void rejectsMissingFixedDatesAndUnknownModes() {
        WorkflowStepDto step = new WorkflowStepDto();
        step.setExpirationMode("date");
        assertThatThrownBy(() -> service.updateSignBookWithStep(7L, List.of(step)))
                .isInstanceOf(EsupSignatureRuntimeException.class).hasMessage("Date requise");
        step.setExpirationMode("invalid");
        assertThatThrownBy(() -> service.updateSignBookWithStep(7L, List.of(step)))
                .isInstanceOf(EsupSignatureRuntimeException.class).hasMessage("Mode invalide");
    }
}
