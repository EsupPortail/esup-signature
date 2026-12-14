package org.esupportail.esupsignature.service;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.interactive.form.*;
import org.esupportail.esupsignature.entity.Field;
import org.esupportail.esupsignature.entity.enums.FieldType;
import org.esupportail.esupsignature.service.utils.pdf.PdfService;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;

class PdfAcroFormFieldsTest {

    @Test
    void exposesPdfFieldsThroughTheExistingFormDefaults() throws Exception {
        byte[] bytes;
        try (PDDocument document = new PDDocument(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            document.addPage(new PDPage());
            PDAcroForm form = new PDAcroForm(document);
            document.getDocumentCatalog().setAcroForm(form);
            PDTextField text = new PDTextField(form);
            text.setPartialName("name");
            text.getCOSObject().setString(org.apache.pdfbox.cos.COSName.V, "Original");
            PDCheckBox checkbox = new PDCheckBox(form);
            checkbox.setPartialName("checkbox");
            checkbox.setReadOnly(true);
            PDSignatureField signature = new PDSignatureField(form);
            signature.setPartialName("signature");
            form.getFields().addAll(List.of(text, checkbox, signature));
            document.save(output);
            bytes = output.toByteArray();
        }
        PdfService service = mock(PdfService.class, CALLS_REAL_METHODS);
        List<Field> fields = service.getAcroFormFields(bytes);
        assertThat(fields).extracting(Field::getName).containsExactly("name", "checkbox");
        assertThat(fields.get(0).getDefaultValue()).isEqualTo("Original");
        assertThat(fields.get(0).getEditable()).isTrue();
        assertThat(fields.get(1).getType()).isEqualTo(FieldType.checkbox);
        assertThat(fields.get(1).getDefaultValue()).isEqualTo("off");
        assertThat(fields.get(1).getEditable()).isFalse();
        assertThat(service.getMissingFormFieldNames(bytes, List.of("name", "checkbox", "FORMADE1_3", "signature")))
                .containsExactly("FORMADE1_3", "signature");
    }
}
