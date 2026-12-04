package org.esupportail.esupsignature.web.controller.user;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.esupportail.esupsignature.dto.ws.WorkflowStepDto;
import org.esupportail.esupsignature.entity.Data;
import org.esupportail.esupsignature.entity.Form;
import org.esupportail.esupsignature.entity.SignBook;
import org.esupportail.esupsignature.service.DataService;
import org.esupportail.esupsignature.service.FormService;
import org.esupportail.esupsignature.service.SignBookService;
import org.esupportail.esupsignature.service.utils.pdf.PdfParameters;
import org.esupportail.esupsignature.service.utils.pdf.PdfService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class FormDocumentUploadTest {
    private final FormService formService = mock(FormService.class);
    private final DataService dataService = mock(DataService.class);
    private final SignBookService signBookService = mock(SignBookService.class);
    private final PdfService pdfService = mock(PdfService.class);
    private final Form form = new Form();
    private MockMvc mockMvc;
    private final byte[] document = "%PDF-uploaded".getBytes(StandardCharsets.UTF_8);

    @BeforeEach
    void setup() throws Exception {
        ResourceBundleMessageSource messageSource = new ResourceBundleMessageSource();
        messageSource.setBasename("i18n/messages");
        messageSource.setDefaultEncoding("UTF-8");
        DataController controller = new DataController(dataService, signBookService, formService,
                pdfService, new ObjectMapper(), messageSource);
        mockMvc = MockMvcBuilders.standaloneSetup(controller).build();
        form.setRequireDocumentUpload(true);
        when(formService.isFormAuthorized(anyString(), anyString(), eq(7L))).thenReturn(true);
        when(formService.getById(7L)).thenReturn(form);
        Data data = new Data();
        data.setId(8L);
        when(dataService.addData(eq(7L), anyString())).thenReturn(data);
        when(pdfService.getPdfParameters(any(InputStream.class), eq(1)))
                .thenReturn(new PdfParameters(595, 842, 0, 1));
        SignBook signBook = new SignBook();
        signBook.setId(9L);
        when(signBookService.sendForSign(eq(8L), anyList(), anyList(), isNull(), anyString(), anyString(),
                eq(false), isNull(), nullable(InputStream.class), eq("Convention"), eq(true), eq(true),
                isNull(), eq(false), isNull())).thenAnswer(invocation -> {
                    List<WorkflowStepDto> steps = invocation.getArgument(1);
                    org.junit.jupiter.api.Assertions.assertEquals(List.of("signer@example.org"), steps.get(0).getTargetEmails());
                    InputStream inputStream = invocation.getArgument(8);
                    if (Boolean.TRUE.equals(form.getRequireDocumentUpload())) {
                        assertArrayEquals(document, inputStream.readAllBytes());
                    } else {
                        org.junit.jupiter.api.Assertions.assertNull(inputStream);
                    }
                    return signBook;
                });
    }

    @Test
    void multipartUploadPreservesDocumentParticipantsAndTitle() throws Exception {
        mockMvc.perform(multipart("/user/datas/send-form/7")
                        .file(new MockMultipartFile("multipartFile", "document.pdf", "application/pdf", document))
                        .file(steps()).param("title", "Convention")
                        .flashAttr("userEppn", "user").flashAttr("authUserEppn", "user"))
                .andExpect(status().isOk()).andExpect(content().string("9"));
        verify(dataService).addData(7L, "user");
    }

    @Test
    void missingDocumentIsRejectedBeforeCreationIncludingLegacyJson() throws Exception {
        mockMvc.perform(post("/user/datas/send-form/7").contentType(MediaType.APPLICATION_JSON)
                        .content(steps().getBytes()).flashAttr("userEppn", "user").flashAttr("authUserEppn", "user"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(multipart("/user/datas/send-form/7").file(steps())
                        .flashAttr("userEppn", "user").flashAttr("authUserEppn", "user"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(dataService, signBookService);
    }

    @Test
    void invalidAndEmptyFilesAreRejectedBeforeCreation() throws Exception {
        when(pdfService.getPdfParameters(any(InputStream.class), eq(1))).thenReturn(null);
        for (byte[] bytes : List.of(new byte[0], document)) {
            mockMvc.perform(multipart("/user/datas/send-form/7").file(steps())
                            .file(new MockMultipartFile("multipartFile", "invalid.pdf", "application/pdf", bytes))
                            .flashAttr("userEppn", "user").flashAttr("authUserEppn", "user"))
                    .andExpect(status().isBadRequest());
        }
        verifyNoInteractions(dataService, signBookService);
    }

    @Test
    void disabledOptionKeepsLegacyJsonStartup() throws Exception {
        form.setRequireDocumentUpload(false);
        mockMvc.perform(post("/user/datas/send-form/7").contentType(MediaType.APPLICATION_JSON)
                        .content(steps().getBytes()).param("title", "Convention")
                        .flashAttr("userEppn", "user").flashAttr("authUserEppn", "user"))
                .andExpect(status().isOk()).andExpect(content().string("9"));
        verifyNoInteractions(pdfService);
    }

    @Test
    void unauthorizedUploadIsRejectedBeforeCreation() throws Exception {
        when(formService.isFormAuthorized(anyString(), anyString(), eq(7L))).thenReturn(false);
        mockMvc.perform(multipart("/user/datas/send-form/7").file(steps())
                        .file(new MockMultipartFile("multipartFile", document))
                        .flashAttr("userEppn", "user").flashAttr("authUserEppn", "user"))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(dataService, signBookService, pdfService);
    }

    private MockMultipartFile steps() {
        return new MockMultipartFile("steps", "steps.json", "application/json",
                "[{\"targetEmails\":[\"signer@example.org\"]}]".getBytes(StandardCharsets.UTF_8));
    }
}
