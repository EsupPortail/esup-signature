package org.esupportail.esupsignature.sedaexporter;

import java.time.Instant;
import java.util.List;

public record SedaExportData(
        String contractVersion,
        String sedaVersion,
        Instant generatedAt,
        Long signRequestId,
        String title,
        List<DocumentData> documents,
        List<EventData> events,
        ValidationData validation
) {

    public record DocumentData(Long id, String fileName, String mimeType, Long size, String contentPath) {
    }

    public record EventData(String identifier, String type, Instant date, String outcome,
                            String actorIdentifier, String detail) {
    }

    public record ValidationData(String fileName, String mimeType, String diagnosticData, List<SignerData> signers) {
    }

    public record SignerData(String signedBy, Instant bestSignatureTime) {
    }
}
