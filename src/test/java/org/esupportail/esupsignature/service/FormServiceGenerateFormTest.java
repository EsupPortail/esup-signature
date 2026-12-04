package org.esupportail.esupsignature.service;

import org.esupportail.esupsignature.entity.Form;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.*;

class FormServiceGenerateFormTest {

    @Test
    void createsFormWithoutDocumentWhenFileIsEmpty() throws Exception {
        verifyCreationWithoutDocument(new MockMultipartFile("multipartFile", new byte[0]));
    }

    @Test
    void createsFormWithoutDocumentWhenFileIsAbsent() throws Exception {
        verifyCreationWithoutDocument(null);
    }

    private void verifyCreationWithoutDocument(MultipartFile file) throws Exception {
        DocumentService documentService = mock(DocumentService.class);
        FormService service = spy(new FormService(null, null, null, null, null, null,
                documentService, null, null, null, null, null, null, null, null));
        Form expected = new Form();
        doReturn(expected).when(service).createForm(null, "name", "title", 1L, "none",
                null, false, null, null, "user", null);

        Form actual = service.generateForm(file, "name", "title", 1L, "none",
                null, false, "user", null);

        assertSame(expected, actual);
        verify(service).createForm(null, "name", "title", 1L, "none",
                null, false, null, null, "user", null);
        verifyNoInteractions(documentService);
        verify(service, never()).updateSignRequestParams(any(), any());
    }
}
