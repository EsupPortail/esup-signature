package org.esupportail.esupsignature.service.export;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.entity.Action;
import org.esupportail.esupsignature.entity.Data;
import org.esupportail.esupsignature.entity.Form;
import org.esupportail.esupsignature.entity.LiveWorkflow;
import org.esupportail.esupsignature.entity.Recipient;
import org.esupportail.esupsignature.entity.SignBook;
import org.esupportail.esupsignature.entity.SignRequest;
import org.esupportail.esupsignature.entity.User;
import org.esupportail.esupsignature.entity.enums.ActionType;
import org.esupportail.esupsignature.entity.enums.SignRequestStatus;
import org.esupportail.esupsignature.repository.DataRepository;
import org.esupportail.esupsignature.repository.FormRepository;
import org.esupportail.esupsignature.service.DataService;
import org.esupportail.esupsignature.service.SignRequestService;
import org.esupportail.esupsignature.service.utils.WebUtilsService;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ExportDatesTest {

    @Test
    void formCompletionUsesTheWorkflowEndDateAndTheLastDatedSigner() {
        Date completedDate = new Date(1_725_193_800_000L);
        User creator = new User();
        creator.setEppn("creator");
        Form form = new Form();
        form.setId(42L);
        form.setFields(List.of());
        SignRequest first = request(1L, "first", new Date(completedDate.getTime() - 2_000));
        SignRequest last = request(2L, "last", new Date(completedDate.getTime() - 1_000));
        SignBook book = new SignBook();
        book.setLiveWorkflow(new LiveWorkflow());
        book.setSignRequests(List.of(first, last));
        book.setStatus(SignRequestStatus.completed);
        book.setEndDate(completedDate);
        Data data = new Data();
        data.setForm(form);
        data.setStatus(SignRequestStatus.completed);
        data.setCreateDate(new Date(completedDate.getTime() - 3_000));
        data.setCreateBy(creator);
        data.setSignBook(book);
        DataRepository repository = mock(DataRepository.class);
        when(repository.findByFormId(42L)).thenReturn(List.of(data));
        DataExportService service = new DataExportService(repository, mock(FormRepository.class),
                mock(SignRequestService.class), mock(DataService.class), mock(WebUtilsService.class));

        assertThat(service.getDatasToExport(form).getFirst())
                .containsEntry("form_completed_date", completedDate.toString())
                .containsEntry("form_completed_by", "last");
        book.setStatus(SignRequestStatus.refused);
        assertThat(service.getDatasToExport(form).getFirst()).containsEntry("form_completed_date", "");
    }

    @Test
    void aMissingCsvFieldDoesNotShiftDatesToAnotherColumn() throws Exception {
        WebUtilsService service = new WebUtilsService(null, new GlobalProperties());
        Map<String, String> first = new LinkedHashMap<>();
        first.put("sign_step_1_email", "signer@example.org");
        first.put("sign_step_1_date", "2026-01-02 00:00:00");
        Map<String, String> second = Map.of("sign_step_1_date", "2026-01-03 00:00:00");

        try (InputStream csv = service.mapListToCSV(List.of(first, second));
             CSVParser parser = CSVFormat.EXCEL.builder().setHeader().setSkipHeaderRecord(true).build()
                     .parse(new InputStreamReader(csv))) {
            CSVRecord record = parser.getRecords().get(1);
            assertThat(record.get("sign_step_1_email")).isEmpty();
            assertThat(record.get("sign_step_1_date")).isEqualTo("2026-01-03 00:00:00");
        }
    }

    private SignRequest request(Long id, String eppn, Date date) {
        User user = new User();
        user.setEppn(eppn);
        Recipient recipient = new Recipient();
        recipient.setUser(user);
        Action action = new Action();
        action.setActionType(ActionType.signed);
        action.setDate(date);
        SignRequest request = new SignRequest();
        request.setId(id);
        request.setStatus(SignRequestStatus.completed);
        request.setRecipientHasSigned(Map.of(recipient, action));
        return request;
    }
}
