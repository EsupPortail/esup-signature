package org.esupportail.esupsignature.service.utils;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletResponse;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

class WebUtilsFileResponseTest {
    private final WebUtilsService webUtilsService = new WebUtilsService(null, null);

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"text/html", "text/html; charset=UTF-8", "application/xhtml+xml", "image/svg+xml",
            "application/xml", "text/xml", "application/octet-stream", "application/unknown", "", "invalid"})
    void unsupportedContentIsDownloadedWithoutMimeSniffing(String contentType) throws Exception {
        MockHttpServletResponse response = copy(contentType, "inline");
        assertThat(response.getContentType()).isEqualTo("application/octet-stream");
        assertThat(response.getHeader("Content-Disposition")).startsWith("attachment;");
        assertThat(response.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(response.getContentAsString()).isEqualTo("document content");
    }

    @ParameterizedTest
    @ValueSource(strings = {"application/pdf", "image/png", "image/jpeg", "image/gif", "image/webp", "image/bmp",
            "text/plain", "text/plain; charset=UTF-8", "APPLICATION/PDF"})
    void supportedPreviewTypesRemainInline(String contentType) throws Exception {
        MockHttpServletResponse response = copy(contentType, "inline");
        assertThat(response.getContentType()).isEqualTo(contentType);
        assertThat(response.getHeader("Content-Disposition")).startsWith("inline;");
        assertThat(response.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
    }

    @Test
    void explicitDownloadRemainsAnAttachmentWithAnEncodedFilename() throws Exception {
        MockHttpServletResponse response = copy("application/pdf", "attachment");
        assertThat(response.getContentType()).isEqualTo("application/pdf");
        assertThat(response.getHeader("Content-Disposition")).isEqualTo("attachment; filename=document%20name.pdf");
    }

    private MockHttpServletResponse copy(String contentType, String disposition) throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        webUtilsService.copyFileStreamToHttpResponse("document name.pdf", contentType, disposition,
                new ByteArrayInputStream("document content".getBytes(StandardCharsets.UTF_8)), response);
        return response;
    }
}
