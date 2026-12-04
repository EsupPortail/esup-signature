package org.esupportail.esupsignature.dss.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class XSLTServiceTest {

    @ParameterizedTest
    @CsvSource({
            "TOTAL_PASSED, fi-rr-check-circle",
            "PASSED, fi-rr-check-circle",
            "INDETERMINATE, fi-rr-exclamation",
            "FAILED, fi-rr-cross-circle",
            "TOTAL_FAILED, fi-rr-cross-circle"
    })
    void shouldRenderValidationStatusWithFlaticon(String indication, String icon) {
        String report = "<SimpleReport xmlns=\"http://dss.esig.europa.eu/validation/simple-report\">"
                + "<Signature Id=\"signature-1\"><Indication>" + indication + "</Indication></Signature>"
                + "</SimpleReport>";

        String html = new XSLTService().generateShortReport(report);

        assertThat(html).contains("fi " + icon, "fi fi-rr-clipboard")
                .doesNotContain("fa-", "class=\"fa ");
    }

    @Test
    void shouldAddCspNonceOnlyToDssSvgScript() {
        String svg = "<svg>"
                + "<script type=\"text/javascript\">document.getSignatureIds = function() {};</script>"
                + "<script type=\"text/javascript\">maliciousScript();</script>"
                + "</svg>";

        String protectedSvg = XSLTService.addScriptNonce(svg, "YWJjZGVmZ2hpamtsbW5vcHFy");

        assertEquals("<svg><script nonce=\"YWJjZGVmZ2hpamtsbW5vcHFy\" type=\"text/javascript\">"
                + "document.getSignatureIds = function() {};</script>"
                + "<script type=\"text/javascript\">maliciousScript();</script></svg>", protectedSvg);
    }

    @Test
    void shouldRejectInvalidCspNonce() {
        assertThrows(IllegalArgumentException.class,
                () -> XSLTService.addScriptNonce("<svg><script></script></svg>", "\" onload=\"alert(1)"));
    }
}
