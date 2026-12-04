package org.esupportail.esupsignature.sedaexporter;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;

import static org.springframework.http.HttpStatus.UNAUTHORIZED;

@RestController
public class SedaExportController {

    private final SedaSipGenerator sedaSipGenerator;
    private final SedaExporterProperties properties;

    public SedaExportController(SedaSipGenerator sedaSipGenerator, SedaExporterProperties properties) {
        this.sedaSipGenerator = sedaSipGenerator;
        this.properties = properties;
    }

    @PostMapping(value = "/seda", consumes = MediaType.MULTIPART_FORM_DATA_VALUE, produces = "application/zip")
    public ResponseEntity<StreamingResponseBody> export(
            @RequestPart("data") SedaExportData data,
            @RequestPart("document") MultipartFile uploadedDocument,
            @RequestHeader(name = "X-Api-Key", required = false) String apiKey) throws Exception {
        checkApiKey(apiKey);
        if (!"1.0".equals(data.contractVersion())) {
            throw new IllegalArgumentException("Version du contrat d'export non prise en charge : "
                    + data.contractVersion());
        }
        if (data.documents() == null || data.documents().size() != 1) {
            throw new IllegalArgumentException("L'export SEDA attend exactement un document");
        }

        Path document = Files.createTempFile("seda-document-", suffix(data.documents().getFirst().fileName()));
        Path sip;
        try {
            try (InputStream inputStream = uploadedDocument.getInputStream()) {
                Files.copy(inputStream, document, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
            sip = sedaSipGenerator.generate(data, document);
        } catch (Exception e) {
            Files.deleteIfExists(document);
            throw e;
        }

        StreamingResponseBody body = outputStream -> {
            try {
                Files.copy(sip, outputStream);
            } finally {
                Files.deleteIfExists(sip);
                Files.deleteIfExists(document);
            }
        };
        String fileName = StringUtils.hasText(data.title())
                ? data.title() + ".zip"
                : "seda-" + data.signRequestId() + ".zip";
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType("application/zip"))
                .contentLength(Files.size(sip))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(fileName, StandardCharsets.UTF_8).build().toString())
                .body(body);
    }

    private String suffix(String fileName) {
        if (!StringUtils.hasText(fileName)) {
            return ".bin";
        }
        int extensionIndex = fileName.lastIndexOf('.');
        return extensionIndex >= 0 ? fileName.substring(extensionIndex) : ".bin";
    }

    private void checkApiKey(String apiKey) {
        if (!StringUtils.hasText(properties.apiKey()) || !StringUtils.hasText(apiKey)
                || !MessageDigest.isEqual(properties.apiKey().getBytes(StandardCharsets.UTF_8),
                apiKey.getBytes(StandardCharsets.UTF_8))) {
            throw new ResponseStatusException(UNAUTHORIZED);
        }
    }
}
