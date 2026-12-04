package org.esupportail.esupsignature.web.ws;

import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.entity.Data;
import org.esupportail.esupsignature.entity.Form;
import org.esupportail.esupsignature.entity.User;
import org.esupportail.esupsignature.entity.Workflow;
import org.esupportail.esupsignature.entity.enums.SignRequestStatus;
import org.esupportail.esupsignature.repository.DataRepository;
import org.esupportail.esupsignature.repository.FormRepository;
import org.esupportail.esupsignature.service.DataService;
import org.esupportail.esupsignature.service.SignRequestService;
import org.esupportail.esupsignature.service.export.DataExportService;
import org.esupportail.esupsignature.service.export.WorkflowExportService;
import org.esupportail.esupsignature.service.utils.WebUtilsService;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.Date;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ExportWsControllerTest {

    @Test
    void csvAndJsonUseOnlyTheSelectedFormVersionsEvenWhenTheWorkflowIsShared() throws Exception {
        FormRepository forms = mock(FormRepository.class);
        DataRepository data = mock(DataRepository.class);
        Workflow workflow = new Workflow();
        workflow.setId(40L);
        Form first = form(1L, "requested", workflow);
        Form second = form(2L, "requested", workflow);
        Form other = form(3L, "other-form", workflow);
        when(forms.findFormByNameAndDeletedIsNullOrDeletedIsFalse("requested")).thenReturn(List.of(first, second));
        when(forms.findByWorkflowIdEquals(40L)).thenReturn(List.of(other, first, second));
        when(data.findByFormId(1L)).thenReturn(List.of(submission(first, "first-author")));
        when(data.findByFormId(2L)).thenReturn(List.of(submission(second, "second-author")));
        when(data.findByFormId(3L)).thenReturn(List.of(submission(other, "other-author")));
        DataExportService exports = new DataExportService(data, forms, mock(SignRequestService.class), mock(DataService.class),
                new WebUtilsService(new MockHttpServletRequest(), mock(GlobalProperties.class)));
        ExportWsController controller = new ExportWsController(forms, exports, mock(WorkflowExportService.class));

        MockHttpServletResponse response = new MockHttpServletResponse();
        assertThat(controller.getFormDatasCsv("requested", null, response).getStatusCode().value()).isEqualTo(200);
        assertThat(response.getContentAsString()).contains("first-author", "second-author").doesNotContain("other-author");
        assertThat(controller.getFormDatasJson("requested", null))
                .extracting(row -> row.get("form_create_by")).containsExactly("first-author", "second-author");
    }

    private Form form(Long id, String name, Workflow workflow) {
        Form form = new Form();
        form.setId(id);
        form.setName(name);
        form.setWorkflow(workflow);
        return form;
    }

    private Data submission(Form form, String author) {
        User user = new User();
        user.setEppn(author);
        Data data = new Data();
        data.setForm(form);
        data.setCreateBy(user);
        data.setCreateDate(new Date());
        data.setStatus(SignRequestStatus.pending);
        return data;
    }
}
