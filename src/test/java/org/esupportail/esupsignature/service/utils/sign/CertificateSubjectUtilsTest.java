package org.esupportail.esupsignature.service.utils.sign;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class CertificateSubjectUtilsTest {
    @Test
    void separatesAttributesWithoutSplittingCommasInsideValues() {
        assertThat(CertificateSubjectUtils.getDistinguishedNameLines("CN=Université,O=Rouen,C=FR"))
                .containsExactly("CN=Université", "O=Rouen", "C=FR");
        assertThat(CertificateSubjectUtils.getDistinguishedNameLines("CN=Doe\\, Jane,O=Université"))
                .containsExactly("CN=Doe\\, Jane", "O=Université");
        assertThat(CertificateSubjectUtils.getDistinguishedNameLines("CN=\"Doe, Jane\",O=Université"))
                .containsExactly("CN=Doe\\, Jane", "O=Université");
    }

    @Test
    void handlesMissingAndLegacyNamesWithoutLosingTheirContent() {
        assertThat(CertificateSubjectUtils.getDistinguishedNameLines(null)).isEmpty();
        assertThat(CertificateSubjectUtils.getDistinguishedNameLines(" ")).isEmpty();
        assertThat(CertificateSubjectUtils.getDistinguishedNameLines("legacy.p12")).containsExactly("legacy.p12");
    }
}
