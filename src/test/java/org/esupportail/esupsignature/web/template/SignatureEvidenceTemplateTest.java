package org.esupportail.esupsignature.web.template;

import org.esupportail.esupsignature.dto.mapper.SignatureEvidenceViewMapper;
import org.esupportail.esupsignature.entity.AuditStep;
import org.esupportail.esupsignature.entity.AuditTrail;
import org.esupportail.esupsignature.entity.Log;
import org.junit.jupiter.api.Test;
import org.thymeleaf.context.Context;
import org.thymeleaf.spring6.SpringTemplateEngine;
import nz.net.ultraq.thymeleaf.layoutdialect.LayoutDialect;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

import java.util.List;
import java.util.Set;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class SignatureEvidenceTemplateTest {

    @Test
    void doesNotInferQualificationFromSignatureCount() throws Exception {
        String template = Files.readString(Path.of(
                "src/main/resources/templates/user/signrequests/includes/details.html"));

        assertThat(template).doesNotContain("une signature électronique qualifiée (eIDAS)");
    }

    @Test
    void doesNotTreatRecordedSignatureEvidenceAsAValidSignature() {
        AuditStep step = new AuditStep();
        step.setEventId("event-1");
        step.setEventVersion(2);
        step.setSignId("S-C22CEFE196FF4617D0AD890A3A88E155308A3CB82CE9E716D5AD8BA5B3F7F970");
        step.setSignLevel("qualified");
        step.setPage(3);
        step.setPosX(120);
        step.setPosY(240);
        AuditTrail trail = new AuditTrail();
        trail.setDocumentCheckSum("digest");
        trail.getAuditSteps().add(step);
        Log log = new Log();
        log.setEventId("event-1");
        log.setStepNumber(2);

        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.addDialect(new LayoutDialect());
        engine.setTemplateResolver(resolver);
        org.springframework.context.support.ResourceBundleMessageSource messages = new org.springframework.context.support.ResourceBundleMessageSource();
        messages.setBasename("i18n.messages");
        messages.setDefaultEncoding("UTF-8");
        messages.setFallbackToSystemLocale(false);
        engine.setTemplateEngineMessageSource(messages);
        Context context = new Context(java.util.Locale.FRENCH);
        context.setVariable("auditTrail", trail);
        context.setVariable("signatureEvidences", SignatureEvidenceViewMapper.map(trail, List.of(log)));
        context.setVariable("validationSignatures", org.esupportail.esupsignature.dto.mapper.ValidationSignatureViewMapper.map(null, List.of(), trail));
        context.setVariable("validationAvailable", false);
        context.setVariable("auditTrailChecked", true);
        context.setVariable("viewAccess", true);
        context.setVariable("logs", List.of());
        context.setVariable("usersHasRefused", List.of());
        context.setVariable("signRequest", null);

        String html = engine.process("public/control", Set.of("control"), context);

        assertThat(html)
                .contains("Contrôle de validité indisponible", "text-bg-warning")
                .doesNotContain("Le document n’a pas été modifié depuis sa signature.");
    }
}
