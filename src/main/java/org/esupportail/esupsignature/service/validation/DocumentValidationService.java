package org.esupportail.esupsignature.service.validation;

import eu.europa.esig.dss.validation.reports.Reports;
import org.esupportail.esupsignature.dto.mapper.ValidationSignatureViewMapper;
import org.esupportail.esupsignature.dto.validation.DocumentValidationResult;
import org.esupportail.esupsignature.dto.validation.SimpleSignatureIdentity;
import org.esupportail.esupsignature.dto.validation.SimpleSignatureProof;
import org.esupportail.esupsignature.dto.validation.SimpleSignatureValidationResult;
import org.esupportail.esupsignature.dto.validation.SimpleSignatureValidationStatus;
import org.esupportail.esupsignature.dto.validation.ValidationSignatureViewDto;
import org.esupportail.esupsignature.entity.AuditTrail;
import org.esupportail.esupsignature.exception.EsupSignatureRuntimeException;
import org.esupportail.esupsignature.service.utils.pdf.PdfService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

@Service
public class DocumentValidationService {
    private static final Logger logger = LoggerFactory.getLogger(DocumentValidationService.class);
    private final DssSignatureValidationService dssSignatureValidationService;
    private final SimpleSignatureValidationService simpleSignatureValidationService;
    private final PdfService pdfService;

    public DocumentValidationService(DssSignatureValidationService dssSignatureValidationService,
                                     SimpleSignatureValidationService simpleSignatureValidationService,
                                     PdfService pdfService) {
        this.dssSignatureValidationService = dssSignatureValidationService;
        this.simpleSignatureValidationService = simpleSignatureValidationService;
        this.pdfService = pdfService;
    }

    public Reports validateDssSignatures(byte[] bytes, InputStream detachedSignature) {
        return dssSignatureValidationService.validate(new ByteArrayInputStream(bytes), detachedSignature);
    }

    // Inventaire des signatures simples embarquées, sans vérification distante des preuves.
    public List<ValidationSignatureViewDto> listEmbeddedSignatures(byte[] bytes) {
        return listEmbeddedSignatures(bytes, validateDssSignatures(bytes, null));
    }

    // Le rapport fourni, même null, est réutilisé sans relancer DSS.
    public List<ValidationSignatureViewDto> listEmbeddedSignatures(byte[] bytes, Reports reports) {
        List<SimpleSignatureValidationResult> simpleSignatures = new ArrayList<>();
        for (SimpleSignatureProof proof : pdfService.readSimpleSignatureProofs(bytes)) {
            byte[] revision = proof.getRevisionLength() != null && proof.getRevisionLength() > 0 && proof.getRevisionLength() <= bytes.length
                    ? Arrays.copyOf(bytes, proof.getRevisionLength().intValue()) : bytes;
            SimpleSignatureIdentity identity = pdfService.readSimpleSignatureIdentity(revision, proof.getProofId());
            SimpleSignatureValidationResult signature = new SimpleSignatureValidationResult();
            signature.setProof(proof);
            signature.setSigner(identity != null && StringUtils.hasText(identity.getSigner())
                    ? identity.getSigner() : proof.getSigner());
            signature.setEmail(identity != null && StringUtils.hasText(identity.getEmail())
                    ? identity.getEmail() : proof.getEmail());
            signature.setStatus(SimpleSignatureValidationStatus.EMBEDDED_ONLY);
            simpleSignatures.add(signature);
        }
        return ValidationSignatureViewMapper.map(reports, simpleSignatures, null);
    }

    public DocumentValidationResult validate(byte[] bytes, InputStream detachedSignature,
                                             AuditTrail auditTrail, boolean includePdfA) throws IOException {
        Reports reports = validateDssSignatures(bytes, detachedSignature);
        boolean pdf = new String(bytes, 0, Math.min(bytes.length, 1024), StandardCharsets.ISO_8859_1).contains("%PDF-");
        return complete(bytes, reports, auditTrail, pdf, includePdfA);
    }

    // Le rapport DSS déjà calculé par la page de signature est réutilisé.
    public DocumentValidationResult complete(byte[] bytes, Reports reports, AuditTrail auditTrail,
                                             boolean pdf, boolean includePdfA) throws IOException {
        List<SimpleSignatureValidationResult> simpleSignatures = pdf
                ? simpleSignatureValidationService.validate(bytes) : List.of();
        DocumentValidationResult result = new DocumentValidationResult();
        result.setReports(reports);
        result.setSimpleSignatures(simpleSignatures);
        result.setSignatures(ValidationSignatureViewMapper.map(reports, simpleSignatures, auditTrail));
        if (pdf && includePdfA) {
            try {
                result.setPdfaReport(pdfService.checkPDFA(bytes, true));
            } catch (EsupSignatureRuntimeException exception) {
                logger.warn("PDF/A validation unavailable", exception);
                result.setPdfaReport(List.of());
            }
        }
        return result;
    }
}
