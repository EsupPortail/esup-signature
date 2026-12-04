package org.esupportail.esupsignature.web.wssecure;

import eu.europa.esig.dss.enumerations.MimeTypeEnum;
import eu.europa.esig.dss.utils.Utils;
import eu.europa.esig.dss.validation.reports.Reports;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.esupportail.esupsignature.service.validation.DocumentValidationService;
import org.esupportail.esupsignature.config.security.CspNonce;
import org.esupportail.esupsignature.dss.service.FOPService;
import org.esupportail.esupsignature.dss.service.XSLTService;
import org.esupportail.esupsignature.exception.EsupSignatureException;
import org.esupportail.esupsignature.service.SignRequestService;
import org.esupportail.esupsignature.dto.validation.ValidationSignatureViewDto;
import org.esupportail.esupsignature.dto.validation.DocumentValidationResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.context.i18n.LocaleContextHolder;
import org.thymeleaf.TemplateEngine;
import org.thymeleaf.context.Context;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.List;
import java.util.Set;

@RestController
@RequestMapping("/ws-secure/validation")
public class ValidationWsSecureController {

    private static final Logger logger = LoggerFactory.getLogger(ValidationWsSecureController.class);

    protected static final String XML_SIMPLE_REPORT_ATTRIBUTE = "simpleReportXml";
    protected static final String XML_SIMPLE_CERTIFICATE_REPORT_ATTRIBUTE = "simpleCertificateReportXml";
    protected static final String XML_DETAILED_REPORT_ATTRIBUTE = "detailedReportXml";
    protected static final String XML_DIAGNOSTIC_DATA_ATTRIBUTE = "diagnosticDataXml";

    private final XSLTService xsltService;
    private final FOPService fopService;
    private final DocumentValidationService documentValidationService;
    private final SignRequestService signRequestService;
    private final TemplateEngine templateEngine;

    public ValidationWsSecureController(XSLTService xsltService, FOPService fopService, DocumentValidationService documentValidationService, SignRequestService signRequestService, TemplateEngine templateEngine) {
        this.xsltService = xsltService;
        this.fopService = fopService;
        this.documentValidationService = documentValidationService;
        this.signRequestService = signRequestService;
        this.templateEngine = templateEngine;
    }

    @GetMapping(value = "/short/{id}")
    @ResponseBody
    @PreAuthorize("@preAuthorizeService.signRequestView(#id, #userEppn, #authUserEppn)")
    public String shortValidateDocument(@PathVariable(name="id") long id, @ModelAttribute("userEppn") String userEppn,
                                        @ModelAttribute("authUserEppn") String authUserEppn) throws IOException {
        try (InputStream inputStream = signRequestService.getToValidateFile(id)) {
            if (inputStream == null) {
                return null;
            }
            byte[] bytes = inputStream.readAllBytes();
            DocumentValidationResult validation = documentValidationService.validate(bytes, null, null, false);
            Reports reports = validation.getReports();
            List<ValidationSignatureViewDto> signatures = validation.getSignatures();
            if (signatures.isEmpty()) {
                return null;
            }
            Context context = new Context(LocaleContextHolder.getLocale());
            context.setVariable("simpleSignatures", signatures.stream()
                    .filter(signature -> "SIMPLE".equals(signature.getType())).toList());
            context.setVariable("signatureCount", signatures.size());
            context.setVariable("signatureIssue", signatures.stream()
                    .anyMatch(signature -> !"SUCCESS".equals(signature.getStatus())));
            context.setVariable("digitalReport", reports != null && !reports.getSimpleReport().getSignatureIdList().isEmpty()
                    ? xsltService.generateShortReport(reports.getXmlSimpleReport()) : null);
            return templateEngine.process("user/signrequests/includes/short-signature-report", Set.of("report"), context);
        }
    }

    @RequestMapping(value = "/download-simple-report")
    public void downloadSimpleReport(HttpSession session, HttpServletResponse response) throws EsupSignatureException {
        final String simpleReport = (String) session.getAttribute(XML_SIMPLE_REPORT_ATTRIBUTE);
        final String simpleCertificateReport = (String) session.getAttribute(XML_SIMPLE_CERTIFICATE_REPORT_ATTRIBUTE);
        if (Utils.isStringNotEmpty(simpleReport)) {
            try {
                response.setContentType(MimeTypeEnum.PDF.getMimeTypeString());
                response.setHeader("Content-Disposition", "attachment; filename=DSS-Simple-report.pdf");
                fopService.generateSimpleReport(simpleReport, response.getOutputStream());
            } catch (Exception e) {
                logger.error("An error occurred while generating pdf for simple report : " + e.getMessage(), e);
            }
        } else if (Utils.isStringNotEmpty(simpleCertificateReport)) {
            try {
                response.setContentType(MimeTypeEnum.PDF.getMimeTypeString());
                response.setHeader("Content-Disposition", "attachment; filename=DSS-Simple-certificate-report.pdf");
                fopService.generateSimpleCertificateReport(simpleCertificateReport, response.getOutputStream());
            } catch (Exception e) {
                logger.error("An error occurred while generating pdf for simple certificate report : " + e.getMessage(), e);
            }
        } else {
            throw new EsupSignatureException("Simple report not found");
        }
    }

    @RequestMapping(value = "/download-detailed-report")
    public void downloadDetailedReport(HttpSession session, HttpServletResponse response) throws EsupSignatureException {
        final String detailedReport = (String) session.getAttribute(XML_DETAILED_REPORT_ATTRIBUTE);
        if (detailedReport == null) {
            throw new EsupSignatureException("Detailed report not found");
        }
        try {
            response.setContentType(MimeTypeEnum.PDF.getMimeTypeString());
            response.setHeader("Content-Disposition", "attachment; filename=DSS-Detailed-report.pdf");
            fopService.generateDetailedReport(detailedReport, response.getOutputStream());
        } catch (Exception e) {
            logger.error("An error occurred while generating pdf for detailed report : " + e.getMessage(), e);
        }
    }

    @RequestMapping(value = "/download-diagnostic-data")
    public void downloadDiagnosticData(HttpSession session, HttpServletResponse response) throws EsupSignatureException {
        String diagnosticData = (String) session.getAttribute(XML_DIAGNOSTIC_DATA_ATTRIBUTE);
        if (diagnosticData == null) {
            throw new EsupSignatureException("Diagnostic data not found");
        }

        try (InputStream is = new ByteArrayInputStream(diagnosticData.getBytes());
             OutputStream os = response.getOutputStream()) {
            response.setContentType(MimeTypeEnum.XML.getMimeTypeString());
            response.setHeader("Content-Disposition", "attachment; filename=DSS-Diagnostic-data.xml");
            Utils.copy(is, os);

        } catch (IOException e) {
            logger.error("An error occurred while downloading diagnostic data : " + e.getMessage(), e);
        }
    }

    @RequestMapping(value = "/diag-data.svg")
    public @ResponseBody ResponseEntity<String> downloadSVG(HttpSession session, HttpServletRequest request) throws EsupSignatureException {
        String diagnosticData = (String) session.getAttribute(XML_DIAGNOSTIC_DATA_ATTRIBUTE);
        if (diagnosticData == null) {
            throw new EsupSignatureException("Diagnostic data not found");
        }

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.valueOf(MimeTypeEnum.SVG.getMimeTypeString()));
        String scriptNonce = CspNonce.create(request);
        ResponseEntity<String> svgEntity = new ResponseEntity<>(xsltService.generateSVG(diagnosticData, scriptNonce), headers,
                HttpStatus.OK);
        return svgEntity;
    }
}
