package org.esupportail.esupsignature.web.template;

import org.esupportail.esupsignature.dto.validation.ValidationSignatureViewDto;
import org.esupportail.esupsignature.dto.page.user.signrequest.ShowSignRequestDto;
import org.junit.jupiter.api.Test;
import org.thymeleaf.context.Context;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

import java.util.Date;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class OriginalSignaturesTemplateTest {
    @Test
    void rendersNamesDatesAndTheThreeCompletedSignatureLevels() {
        String html = render(List.of(signature("SIMPLE", "Alice", null),
                signature("ADVANCED", "Bob", "ADESIG"),
                signature("ADVANCED", "Claire", "QESIG")));

        assertThat(html).contains("Alice", "Bob", "Claire", "02/10/2026",
                "bg-success-subtle text-success-emphasis", "text-bg-success",
                ">Simple</span>", ">Avancée</span>", ">Qualifiée</span>",
                "fi fi-rr-attribution-pen", "fi fi-rr-seal", "fi fi-rr-badge-check")
                .contains("class=\"visually-hidden\">Simple</span>")
                .doesNotContain("bg-success bg-opacity-50 text-dark", "text-bg-primary");
    }

    @Test
    void unknownQualificationUsesAShortCertificateBadge() {
        assertThat(render(List.of(signature("ADVANCED", "Alice", null))))
                .contains("bg-success-subtle text-success-emphasis", "fi fi-rr-seal", ">Certificat</span>")
                .doesNotContain(">Signature avancée ou qualifiée</span>", ">Qualifiée</span>");
    }

    @Test
    void hidesTheTableForAnUnsignedDocument() {
        assertThat(render(List.of())).doesNotContain("<table");
    }

    private String render(List<ValidationSignatureViewDto> signatures) {
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.setTemplateResolver(resolver);
        org.springframework.context.support.ResourceBundleMessageSource messages = new org.springframework.context.support.ResourceBundleMessageSource();
        messages.setBasename("i18n.messages");
        messages.setDefaultEncoding("UTF-8");
        messages.setFallbackToSystemLocale(false);
        engine.setTemplateEngineMessageSource(messages);
        ShowSignRequestDto dto = new ShowSignRequestDto();
        dto.setOriginalSignatures(signatures);
        Context context = new Context(java.util.Locale.FRENCH);
        context.setVariable("showSignRequest", dto);
        return engine.process("user/signrequests/cards/stepscard", Set.of("#es-id-original-signatures"), context);
    }

    private ValidationSignatureViewDto signature(String type, String signer, String qualification) {
        return new ValidationSignatureViewDto(type, signer, signer, null,
                Date.from(java.time.Instant.parse("2026-10-02T12:00:00Z")),
                "WARNING", null, null, null, qualification, null, null, null,
                null, null, null, List.of(), List.of());
    }
}
