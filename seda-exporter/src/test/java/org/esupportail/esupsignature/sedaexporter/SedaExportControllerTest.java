package org.esupportail.esupsignature.sedaexporter;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class SedaExportControllerTest {

    @Test
    void acceptsDataAndDocumentInOneMultipartRequest() throws Exception {
        SedaSipGenerator generator = mock(SedaSipGenerator.class);
        Path sip = Files.createTempFile("seda-controller-test-", ".zip");
        Files.write(sip, new byte[]{1, 2, 3});
        when(generator.generate(any(SedaExportData.class), any())).thenReturn(sip);
        SedaExportController controller = new SedaExportController(generator, new SedaExporterProperties("secret"));
        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(controller).build();

        SedaExportData data = new SedaExportData(
                "1.0", "2.3", Instant.parse("2026-09-09T10:15:30Z"), 12L, "Test",
                List.of(new SedaExportData.DocumentData(1L, "document.pdf", "application/pdf", 3L, "/unused")),
                List.of(), null);
        byte[] json = new ObjectMapper().findAndRegisterModules().writeValueAsBytes(data);

        MvcResult result = mockMvc.perform(multipart("/seda")
                        .file(new MockMultipartFile("data", "", "application/json", json))
                        .file(new MockMultipartFile("document", "document.pdf", "application/pdf", new byte[]{4, 5, 6}))
                        .header("X-Api-Key", "secret"))
                .andExpect(status().isOk())
                .andExpect(request().asyncStarted())
                .andReturn();

        mockMvc.perform(asyncDispatch(result))
                .andExpect(status().isOk())
                .andExpect(content().bytes(new byte[]{1, 2, 3}));
        verify(generator).generate(eq(data), any());
    }
}
