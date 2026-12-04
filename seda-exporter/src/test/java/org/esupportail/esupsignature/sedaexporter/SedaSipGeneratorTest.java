package org.esupportail.esupsignature.sedaexporter;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SedaSipGeneratorTest {

    @TempDir
    Path tempDir;

    @Test
    void generatesSipFromExportData() throws Exception {
        Path document = tempDir.resolve("document signé.txt");
        Files.writeString(document, "contenu UTF-8 : élève", StandardCharsets.UTF_8);
        SedaExportData data = new SedaExportData(
                "1.0",
                "2.3",
                Instant.parse("2026-09-09T10:15:30Z"),
                42L,
                "Demande de test",
                List.of(new SedaExportData.DocumentData(
                        7L, document.getFileName().toString(), "text/plain", Files.size(document), "/document")),
                List.of(new SedaExportData.EventData(
                        "1", "signed", Instant.parse("2026-09-09T10:00:00Z"), "OK", "user@example.org", "Signé")),
                new SedaExportData.ValidationData(
                        "validation.xml", "application/xml", "<DiagnosticData/>", List.of())
        );

        Path sip = new SedaSipGenerator().generate(data, document);
        try (ZipFile zip = new ZipFile(sip.toFile())) {
            Set<String> entries = zip.stream().map(entry -> entry.getName()).collect(java.util.stream.Collectors.toSet());
            assertTrue(entries.stream().anyMatch(name -> name.equalsIgnoreCase("manifest.xml")));
            List<? extends ZipEntry> binaryEntries = zip.stream()
                    .filter(entry -> !entry.getName().equalsIgnoreCase("manifest.xml"))
                    .toList();
            assertEquals(2, binaryEntries.size());
            assertTrue(binaryEntries.stream().anyMatch(entry -> {
                try {
                    return "contenu UTF-8 : élève".equals(
                            new String(zip.getInputStream(entry).readAllBytes(), StandardCharsets.UTF_8));
                } catch (java.io.IOException e) {
                    throw new java.io.UncheckedIOException(e);
                }
            }));
        } finally {
            Files.deleteIfExists(sip);
        }
    }
}
