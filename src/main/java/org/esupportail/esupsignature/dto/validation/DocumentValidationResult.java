package org.esupportail.esupsignature.dto.validation;

import eu.europa.esig.dss.validation.reports.Reports;

import java.util.List;

public class DocumentValidationResult {
    private Reports reports;
    private List<ValidationSignatureViewDto> signatures = List.of();
    private List<String> pdfaReport;
    private List<SimpleSignatureValidationResult> simpleSignatures = List.of();

    public boolean isValidationAvailable() {
        return reports != null || signatures.stream().anyMatch(signature -> !"AUDIT_ONLY".equals(signature.getStatusDetail()));
    }

    public Reports getReports() { return reports; }
    public void setReports(Reports reports) { this.reports = reports; }
    public List<ValidationSignatureViewDto> getSignatures() { return signatures; }
    public void setSignatures(List<ValidationSignatureViewDto> signatures) { this.signatures = signatures; }
    public List<SimpleSignatureValidationResult> getSimpleSignatures() { return simpleSignatures; }
    public void setSimpleSignatures(List<SimpleSignatureValidationResult> simpleSignatures) { this.simpleSignatures = simpleSignatures; }
    public List<String> getPdfaReport() { return pdfaReport; }
    public void setPdfaReport(List<String> pdfaReport) { this.pdfaReport = pdfaReport; }
}
