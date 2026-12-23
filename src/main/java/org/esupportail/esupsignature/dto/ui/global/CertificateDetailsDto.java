package org.esupportail.esupsignature.dto.ui.global;

import eu.europa.esig.dss.model.x509.CertificateToken;
import eu.europa.esig.dss.simplecertificatereport.SimpleCertificateReport;

public class CertificateDetailsDto {
    private CertificateToken certificateToken;
    private CertificateToken[] certificateChain;
    private SimpleCertificateReport certificateReport;

    public CertificateToken getCertificateToken() {
        return certificateToken;
    }

    public void setCertificateToken(CertificateToken certificateToken) {
        this.certificateToken = certificateToken;
    }

    public CertificateToken[] getCertificateChain() {
        return certificateChain;
    }

    public void setCertificateChain(CertificateToken[] certificateChain) {
        this.certificateChain = certificateChain;
    }

    public SimpleCertificateReport getCertificateReport() {
        return certificateReport;
    }

    public void setCertificateReport(SimpleCertificateReport certificateReport) {
        this.certificateReport = certificateReport;
    }
}
