package org.esupportail.esupsignature.service.export;

import eu.europa.esig.dss.simplereport.SimpleReport;
import eu.europa.esig.dss.validation.reports.Reports;
import org.esupportail.esupsignature.service.validation.DssSignatureValidationService;
import org.esupportail.esupsignature.dto.ws.SedaExportDataWsDto;
import org.esupportail.esupsignature.entity.Document;
import org.esupportail.esupsignature.entity.Log;
import org.esupportail.esupsignature.entity.SignRequest;
import org.esupportail.esupsignature.exception.EsupSignatureRuntimeException;
import org.esupportail.esupsignature.repository.LogRepository;
import org.esupportail.esupsignature.service.SignRequestService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.io.InputStream;
import java.time.Clock;
import java.time.Instant;
import java.util.List;

@Service
public class DefaultSedaExportDataProvider implements SedaExportDataProvider {

    static final String CONTRACT_VERSION = "1.0";
    static final String SEDA_VERSION = "2.3";

    private final SignRequestService signRequestService;
    private final LogRepository logRepository;
    private final DssSignatureValidationService validationService;
    private final Clock clock;

    public DefaultSedaExportDataProvider(SignRequestService signRequestService, LogRepository logRepository,
                                         DssSignatureValidationService validationService, Clock clock) {
        this.signRequestService = signRequestService;
        this.logRepository = logRepository;
        this.validationService = validationService;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public SedaExportDataWsDto buildExportData(Long signRequestId) {
        SignRequest signRequest = signRequestService.getById(signRequestId);
        if (signRequest == null) {
            throw new EsupSignatureRuntimeException("Demande de signature introuvable : " + signRequestId);
        }

        Document document = signRequest.getLastSignedDocument();
        if (document == null) {
            throw new EsupSignatureRuntimeException("Aucun document exportable pour la demande : " + signRequestId);
        }

        SedaExportDataWsDto.DocumentDto documentDto = new SedaExportDataWsDto.DocumentDto(
                document.getId(),
                document.getFileName(),
                document.getContentType(),
                document.getSize(),
                "/ws/signrequests/get-last-file/" + signRequestId
        );

        List<SedaExportDataWsDto.EventDto> events = logRepository.findBySignRequestId(signRequestId).stream()
                .map(this::toEventDto)
                .toList();

        return new SedaExportDataWsDto(
                CONTRACT_VERSION,
                SEDA_VERSION,
                clock.instant(),
                signRequest.getId(),
                signRequest.getTitle(),
                List.of(documentDto),
                events,
                buildValidation(document)
        );
    }

    private SedaExportDataWsDto.EventDto toEventDto(Log log) {
        return new SedaExportDataWsDto.EventDto(
                log.getId() != null ? log.getId().toString() : null,
                log.getFinalStatus(),
                toInstant(log.getLogDate()),
                log.getReturnCode(),
                log.getEppn(),
                log.getComment()
        );
    }

    private SedaExportDataWsDto.ValidationDto buildValidation(Document document) {
        try (InputStream inputStream = document.getInputStream()) {
            Reports reports = validationService.validate(inputStream, null);
            if (reports == null) {
                return null;
            }

            SimpleReport simpleReport = reports.getXmlSimpleReport() != null ? reports.getSimpleReport() : null;
            List<SedaExportDataWsDto.SignerDto> signers = simpleReport == null
                    ? List.of()
                    : simpleReport.getSignatureIdList().stream()
                    .map(signatureId -> new SedaExportDataWsDto.SignerDto(
                            simpleReport.getSignedBy(signatureId),
                            toInstant(simpleReport.getBestSignatureTime(signatureId))))
                    .toList();

            return new SedaExportDataWsDto.ValidationDto(
                    "validation.xml",
                    "application/xml",
                    reports.getXmlDiagnosticData(),
                    signers
            );
        } catch (IOException e) {
            throw new EsupSignatureRuntimeException("Impossible de lire le document à valider", e);
        }
    }

    private Instant toInstant(java.util.Date date) {
        return date != null ? date.toInstant() : null;
    }
}
