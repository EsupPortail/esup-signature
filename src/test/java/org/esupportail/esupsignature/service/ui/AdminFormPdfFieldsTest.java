package org.esupportail.esupsignature.service.ui;

import org.esupportail.esupsignature.ExpectedErrorLogsExtension;
import org.esupportail.esupsignature.dto.mapper.UiAdminFormMapper;
import org.esupportail.esupsignature.dto.page.admin.AdminFormDetailViewDto;
import org.esupportail.esupsignature.entity.Form;
import org.esupportail.esupsignature.entity.Field;
import org.esupportail.esupsignature.entity.Document;
import org.esupportail.esupsignature.service.utils.pdf.PdfService;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.interactive.form.PDAcroForm;
import org.apache.pdfbox.pdmodel.interactive.form.PDTextField;
import org.esupportail.esupsignature.service.FormService;
import org.esupportail.esupsignature.service.interfaces.prefill.PreFillService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.IOException;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class AdminFormPdfFieldsTest {
    @RegisterExtension
    final ExpectedErrorLogsExtension expectedLogs = new ExpectedErrorLogsExtension(UiFetchService.class);

    @Test
    void checksTheTemplateWithTheSameNameNormalizationAsSigningWithoutChangingTheConfiguration() throws Exception {
        byte[] bytes;
        try (PDDocument pdf = new PDDocument(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            pdf.addPage(new PDPage());
            PDAcroForm acroForm = new PDAcroForm(pdf);
            pdf.getDocumentCatalog().setAcroForm(acroForm);
            PDTextField text = new PDTextField(acroForm);
            text.setPartialName("FORMADE1#metadata");
            acroForm.getFields().add(text);
            pdf.save(output);
            bytes = output.toByteArray();
        }
        FormService service = mock(FormService.class, CALLS_REAL_METHODS);
        ReflectionTestUtils.setField(service, "pdfService", mock(PdfService.class, CALLS_REAL_METHODS));
        Form form = new Form();
        Field present = new Field();
        present.setName("FORMADE1");
        Field missing = new Field();
        missing.setName("FORMADE1_3");
        form.setFields(List.of(present, missing));
        assertThat(service.getMissingPdfFields(form)).isEmpty();
        Document document = mock(Document.class);
        when(document.getId()).thenReturn(7L);
        when(document.isPdf()).thenReturn(true);
        when(document.getInputStream()).thenAnswer(invocation -> new ByteArrayInputStream(bytes));
        form.setDocument(document);

        assertThat(service.getMissingPdfFields(form)).containsExactly("FORMADE1_3");
        assertThat(form.getFields()).containsExactly(present, missing);
    }

    @Test
    void exposesMissingFieldsAndDistinguishesAnUnreadableTemplate() throws Exception {
        UiFetchService service = mock(UiFetchService.class, CALLS_REAL_METHODS);
        FormService formService = mock(FormService.class);
        Form form = new Form();
        form.setId(7L);
        ReflectionTestUtils.setField(service, "formService", formService);
        ReflectionTestUtils.setField(service, "preFillService", mock(PreFillService.class));
        ReflectionTestUtils.setField(service, "uiAdminFormMapper", new UiAdminFormMapper(null));
        when(formService.getById(7L)).thenReturn(form);
        when(formService.getMissingPdfFields(form)).thenReturn(List.of("FORMADE1_3"));

        AdminFormDetailViewDto view = service.buildAdminFormFieldsView("admin", 7L);
        assertThat(view.getMissingPdfFields()).containsExactly("FORMADE1_3");
        assertThat(view.isPdfFieldsCheckFailed()).isFalse();

        when(formService.getMissingPdfFields(form)).thenThrow(new IOException());
        view = service.buildAdminFormFieldsView("manager", 7L);
        assertThat(view.getMissingPdfFields()).isEmpty();
        assertThat(view.isPdfFieldsCheckFailed()).isTrue();
    }
}
