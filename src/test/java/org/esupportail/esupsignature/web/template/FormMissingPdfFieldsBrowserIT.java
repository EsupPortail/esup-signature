package org.esupportail.esupsignature.web.template;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import org.esupportail.esupsignature.entity.Field;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.thymeleaf.context.Context;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templateresolver.StringTemplateResolver;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

class FormMissingPdfFieldsBrowserIT {
    @ParameterizedTest
    @ValueSource(strings = {"missing", "valid", "unreadable"})
    void showsTheWarningOnlyForTheMissingFieldAndDistinguishesAnUnreadablePdf(String state) throws Exception {
        Document template = Jsoup.parse(Files.readString(Path.of("src/main/resources/templates/admin/forms/fields.html")));
        String fragment = template.select("#es-form-fields-missing-warning, #es-form-fields-check-warning").outerHtml()
                + "<table><tbody><tr th:each=\"field : ${fields}\">"
                + template.select("tbody td").first().outerHtml() + "</tr></tbody></table>";
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.setTemplateResolver(new StringTemplateResolver());
        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("i18n/messages");
        messages.setDefaultEncoding("UTF-8");
        messages.setFallbackToSystemLocale(false);
        engine.setTemplateEngineMessageSource(messages);
        Field present = new Field();
        present.setId(1L);
        present.setName("FORMADE1");
        Field missing = new Field();
        missing.setId(2L);
        missing.setName("FORMADE1_3");
        Context context = new Context(Locale.FRENCH);
        context.setVariable("fields", List.of(present, missing));
        List<String> missingFields = List.of();
        if ("missing".equals(state)) {
            missingFields = List.of("FORMADE1_3");
        }
        context.setVariable("missingPdfFields", missingFields);
        context.setVariable("pdfFieldsCheckFailed", "unreadable".equals(state));
        try (Playwright playwright = Playwright.create(); Browser browser = playwright.chromium().launch()) {
            Page page = browser.newPage();
            page.setContent(engine.process(fragment, context));
            assertThat(page.locator("#es-form-field-missing-1")).hasCount(0);
            if ("missing".equals(state)) {
                assertThat(page.locator("#es-form-field-missing-2")).hasText("Absent du PDF");
                assertThat(page.locator("#es-form-fields-missing-warning")).containsText("ne bloquera pas la signature");
            } else {
                assertThat(page.locator("#es-form-field-missing-2")).hasCount(0);
                assertThat(page.locator("#es-form-fields-missing-warning")).hasCount(0);
            }
            if ("unreadable".equals(state)) {
                assertThat(page.locator("#es-form-fields-check-warning")).containsText("Impossible de vérifier");
            } else {
                assertThat(page.locator("#es-form-fields-check-warning")).hasCount(0);
            }
        }
    }
}
