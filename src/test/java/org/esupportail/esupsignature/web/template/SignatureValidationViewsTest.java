package org.esupportail.esupsignature.web.template;

import eu.europa.esig.dss.enumerations.Indication;
import eu.europa.esig.dss.simplereport.SimpleReport;
import eu.europa.esig.dss.validation.reports.Reports;
import org.esupportail.esupsignature.dto.validation.ValidationSignatureViewDto;
import org.esupportail.esupsignature.dto.mapper.ValidationSignatureViewMapper;
import org.esupportail.esupsignature.dto.page.user.signrequest.ShowSignRequestDto;
import org.esupportail.esupsignature.entity.AuditTrail;
import org.esupportail.esupsignature.entity.Log;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.thymeleaf.context.Context;
import org.thymeleaf.spring6.SpringTemplateEngine;
import nz.net.ultraq.thymeleaf.layoutdialect.LayoutDialect;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.esupportail.esupsignature.web.template.RgaaLotOneTestSupport.translatedMessage;
import static org.mockito.Mockito.*;

class SignatureValidationViewsTest {
    @Test
    void publicControlAndTheModalShowTheSameFailedDigitalValidation() {
        Reports reports = mock(Reports.class);
        SimpleReport simple = mock(SimpleReport.class);
        when(reports.getSimpleReport()).thenReturn(simple);
        when(simple.getSignatureIdList()).thenReturn(List.of("S-invalid"));
        when(simple.getIndication("S-invalid")).thenReturn(Indication.TOTAL_FAILED);
        when(simple.getSignedBy("S-invalid")).thenReturn("Alice Martin");
        List<ValidationSignatureViewDto> signatures = ValidationSignatureViewMapper.map(reports, List.of(), null);
        ShowSignRequestDto show = new ShowSignRequestDto();
        show.setViewRight(true);
        show.setValidationAvailable(true);
        show.setValidationSignatures(signatures);
        show.setLogs(List.of());
        show.setOriginalDocuments(List.of());
        show.setSignedDocuments(List.of());
        Context context = new Context(Locale.FRENCH);
        context.setVariable("showSignRequest", show);
        context.setVariable("validationSignatures", signatures);
        context.setVariable("validationAvailable", true);
        context.setVariable("auditTrailChecked", true);
        SpringTemplateEngine engine = engine();

        String modal = engine.process("user/signrequests/includes/details", Set.of("signRequestDetailsSummary"), context);
        String publicControl = engine.process("public/control", Set.of("control"), context);

        assertThat(modal).contains("Alice Martin", translatedMessage("validation.signature.digital.invalid"), "text-bg-danger");
        assertThat(publicControl).contains("Alice Martin", translatedMessage("validation.signature.digital.invalid"), "text-bg-danger");
        assertThat(publicControl).doesNotContain("Document reconnu", "Intégrité confirmée");
    }

    @Test
    void publicControlHidesAllDetailsAndAllowsRetryUntilTheHashMatches() {
        AuditTrail audit = new AuditTrail();
        audit.setDocumentName("confidential-document.pdf");
        ValidationSignatureViewDto signature = mock(ValidationSignatureViewDto.class);
        when(signature.getSigner()).thenReturn("Confidential signer");
        Context context = new Context(Locale.FRENCH);
        context.setVariable("token", "known-token");
        context.setVariable("auditTrailChecked", false);
        context.setVariable("error", true);
        context.setVariable("viewAccess", true);
        context.setVariable("auditTrail", audit);
        context.setVariable("logs", List.of(mock(Log.class)));
        context.setVariable("validationSignatures", List.of(signature));
        context.setVariable("pdfaReport", List.of("Confidential PDF/A report"));
        context.setVariable("_csrf", Map.of("parameterName", "_csrf", "token", "test"));

        String html = engine().process("public/control", Set.of("control"), context);

        assertThat(html).doesNotContain("confidential-document.pdf", "Confidential signer", "Confidential PDF/A report", "<table");
        assertThat(html).contains("multipartFile", "<form", "es-control-rewritten-help", "es-control-open-requests");
    }

    @Test
    void referenceMetadataDoesNotExposeAuditDetailsOrClaimIntegrity() {
        Context context = new Context(Locale.FRENCH);
        context.setVariable("token", "known-token");
        context.setVariable("auditTrailChecked", false);
        context.setVariable("referenceAvailable", true);
        context.setVariable("referenceDocumentName", "reference.pdf");
        context.setVariable("referenceDocumentChecksum", "reference-digest");
        org.esupportail.esupsignature.dto.audit.ReferenceSignatureDto signature = new org.esupportail.esupsignature.dto.audit.ReferenceSignatureDto();
        signature.setName("Martin");
        signature.setFirstname("Alice");
        signature.setEmail("alice@example.org");
        signature.setDate(new java.util.Date(0));
        context.setVariable("referenceSignatures", List.of(signature));
        context.setVariable("_csrf", Map.of("parameterName", "_csrf", "token", "test"));
        String html = engine().process("public/control", Set.of("control"), context);
        assertThat(html).contains("es-control-reference", "reference.pdf", "reference-digest", "Alice", "Martin", "alice@example.org", "1970")
                .doesNotContain("es-status-card--success", "es-control-login-link");
        context.setVariable("referenceAvailable", false);
        context.setVariable("controlLoginRequired", true);
        String anonymousHtml = engine().process("public/control", Set.of("control"), context);
        assertThat(anonymousHtml).contains("/public/control/known-token/login", "es-control-login-link")
                .doesNotContain("reference.pdf", "reference-digest", "Alice", "Martin", "alice@example.org", "1970");
    }

    @Test
    void internalPdfExportCanStillShowTheAuditWithoutAnUpload() {
        AuditTrail audit = new AuditTrail();
        audit.setDocumentName("exported-document.pdf");
        audit.setDocumentSize(123L);
        Context context = new Context(Locale.FRENCH);
        context.setVariable("generatePdf", true);
        context.setVariable("auditTrailChecked", true);
        context.setVariable("auditTrail", audit);
        context.setVariable("logs", List.of());

        String html = engine().process("public/control", Set.of("control"), context);

        assertThat(html).contains("exported-document.pdf");
        assertThat(html).doesNotContain("multipartFile");
    }

    private SpringTemplateEngine engine() {
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.addDialect(new LayoutDialect());
        engine.setTemplateResolver(resolver);
        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("i18n.messages");
        messages.setDefaultEncoding("UTF-8");
        messages.setFallbackToSystemLocale(false);
        engine.setTemplateEngineMessageSource(messages);
        return engine;
    }
}
