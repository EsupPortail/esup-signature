package org.esupportail.esupsignature.dto.ws;

import java.time.Instant;
import java.util.List;

public record SedaExportDataWsDto(
        String contractVersion,
        String sedaVersion,
        Instant generatedAt,
        Long signRequestId,
        String title,
        List<DocumentDto> documents,
        List<EventDto> events,
        ValidationDto validation
) {

    public SedaExportDataWsDto {
        documents = List.copyOf(documents);
        events = List.copyOf(events);
    }

    public record DocumentDto(
            Long id,
            String fileName,
            String mimeType,
            Long size,
            String contentPath
    ) {
    }

    public record EventDto(
            String identifier,
            String type,
            Instant date,
            String outcome,
            String actorIdentifier,
            String detail
    ) {
    }

    public record ValidationDto(
            String fileName,
            String mimeType,
            String diagnosticData,
            List<SignerDto> signers
    ) {

        public ValidationDto {
            signers = List.copyOf(signers);
        }
    }

    public record SignerDto(
            String signedBy,
            Instant bestSignatureTime
    ) {
    }
}
