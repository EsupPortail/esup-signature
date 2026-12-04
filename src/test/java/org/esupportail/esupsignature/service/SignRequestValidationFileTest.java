package org.esupportail.esupsignature.service;

import org.esupportail.esupsignature.entity.Document;
import org.esupportail.esupsignature.entity.SignRequest;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class SignRequestValidationFileTest {
    @Test
    void anUnsignedSingleDocumentCanBeCheckedThroughTheSameRoute() throws Exception {
        byte[] bytes = new byte[]{1, 2, 3};
        Document original = mock(Document.class);
        when(original.isPdf()).thenReturn(true);
        when(original.getInputStream()).thenReturn(new ByteArrayInputStream(bytes));
        SignRequest request = new SignRequest();
        request.setOriginalDocuments(List.of(original));
        SignRequestService service = mock(SignRequestService.class, CALLS_REAL_METHODS);
        doReturn(request).when(service).getById(42L);

        try (InputStream input = service.getToValidateFile(42L)) {
            assertThat(input.readAllBytes()).isEqualTo(bytes);
        }
        assertThat(service.isToValidateFilePdf(42L)).isTrue();
    }

    @Test
    void doesNotChooseAnArbitraryOriginalWhenSeveralDocumentsRemainUnsigned() throws Exception {
        SignRequest request = new SignRequest();
        request.setOriginalDocuments(List.of(mock(Document.class), mock(Document.class)));
        SignRequestService service = mock(SignRequestService.class, CALLS_REAL_METHODS);
        doReturn(request).when(service).getById(42L);

        assertThat(service.getToValidateFile(42L)).isNull();
        assertThat(service.isToValidateFilePdf(42L)).isFalse();
    }
}
