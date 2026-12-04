package org.esupportail.esupsignature.web.template;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.thymeleaf.context.Context;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templateresolver.StringTemplateResolver;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Date;
import java.util.Locale;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class TemplateTitlesTest {

    @ParameterizedTest
    @ValueSource(strings = {"fr", "en", "es"})
    void controlsDescribeTheirActualActionInBothTitleAndAccessibleName(String language) throws Exception {
        Locale locale = Locale.forLanguageTag(language);
        Context context = new Context(locale);
        context.setVariable("workflow", Map.of("id", 1, "description", "Circuit <A> & B"));
        context.setVariable("workflowRole", "admin");
        context.setVariable("wsAccessToken", Map.of("id", 1));
        String[][] controls = {
                {"user/signbooks/list.html", "#es-id-select-all-button", "slimSelect.selectAll"},
                {"user/signbooks/list.html", "#es-id-un-select-all-button", "slimSelect.unselectAll"},
                {"admin/workflows/list.html", "a[th:href*='/workflows/update/']", "adminForm.editSettings"},
                {"admin/workflows/list.html", "a[th:href*='/workflows/steps/']", "adminWorkflow.editSteps"},
                {"admin/ws-access-token/list.html", "a[data-bs-toggle=modal]", "adminForm.editSettings"},
                {"user/validation/form.html", "#es-id-clear-file-btn", "validation.clearFile"},
                {"user/validation/form.html", "#es-id-clear-signature-btn", "validation.clearFile"},
                {"user/validation/form.html", "#es-id-upload", "common.action.send"},
                {"admin/forms/includes/tools.html", "#es-id-prev", "signRequestTools.previousPage"},
                {"admin/forms/includes/tools.html", "#es-id-next", "signRequestTools.nextPage"},
                {"fragments/layout/nav.html", "#es-id-link-su", "nav.leaveImpersonation"}
        };
        ResourceBundleMessageSource messages = messages();
        for (String[] control : controls) {
            Element element = render(control[0], control[1], context);
            String expected = messages.getMessage(control[2], null, locale);
            assertThat(element.attr("title")).as(control[0] + " " + control[1]).isEqualTo(expected);
            assertThat(element.attr("aria-label")).isEqualTo(expected);
        }
        Element upload = render("user/validation/form.html", "#es-id-upload", context);
        assertThat(upload.val()).isEqualTo(messages.getMessage("common.action.send", null, locale));
    }

    @ParameterizedTest
    @ValueSource(strings = {"fr", "en", "es"})
    void dynamicTitlesPreserveTheirParametersAndEscapeMarkup(String language) throws Exception {
        Locale locale = Locale.forLanguageTag(language);
        Context context = new Context(locale);
        String name = "Circuit <A> & B";
        context.setVariable("workflow", Map.of("id", 1, "description", name));
        context.setVariable("showSignRequest", Map.of("signBookLight", Map.of("workflowName", name)));
        context.setVariable("suUser", Map.of("firstname", "Anne <A>", "name", "Martin & B"));
        context.setVariable("recipientAction", Map.of("date", new Date(0)));
        ResourceBundleMessageSource messages = messages();
        Element folder = render("user/signrequests/includes/show-sections.html", ".es-document-folder", context);
        assertThat(folder.attr("title")).isEqualTo(messages.getMessage("signRequestSidebar.currentFolder", new Object[]{name}, locale));
        Element actions = render("admin/workflows/list.html", "button[th:id*=menu-toggle_]", context);
        assertThat(actions.attr("title")).isEqualTo(messages.getMessage("adminForm.actionsFor", new Object[]{name}, locale));
        assertThat(actions.attr("aria-label")).isEqualTo(actions.attr("title"));
        Element delegate = render("fragments/layout/nav.html", "button[th:title*=nav.delegateTo]", context);
        assertThat(delegate.attr("title")).isEqualTo(messages.getMessage("nav.delegateTo", new Object[]{"Anne <A>", "Martin & B"}, locale));
        assertThat(delegate.attr("aria-label")).isEqualTo(delegate.attr("title"));
        Element signed = render("user/signrequests/cards/stepscard-light.html", "i[th:title*=stepsCard.signedAt]", context);
        assertThat(signed.attr("title")).isEqualTo(messages.getMessage("stepsCard.signedAt", new Object[]{new java.text.SimpleDateFormat("dd/MM/yyyy HH:mm", locale).format(new Date(0))}, locale));
    }

    private Element render(String template, String selector, Context context) throws Exception {
        Element element = Jsoup.parse(Files.readString(Path.of("src/main/resources/templates", template))).selectFirst(selector);
        assertThat(element).as(template + " " + selector).isNotNull();
        // Render the actual title-bearing element without unrelated page fixtures.
        Element fragment = element.clone();
        fragment.empty();
        for (org.jsoup.nodes.Attribute attribute : element.attributes()) {
            if (!attribute.getKey().equals("th:title") && !attribute.getKey().equals("th:aria-label") && !attribute.getKey().equals("th:value")) {
                fragment.removeAttr(attribute.getKey());
            }
        }
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.setTemplateResolver(new StringTemplateResolver());
        engine.setTemplateEngineMessageSource(messages());
        return Jsoup.parse(engine.process(fragment.outerHtml(), context)).selectFirst(element.tagName());
    }

    private ResourceBundleMessageSource messages() {
        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("i18n/messages");
        messages.setDefaultEncoding("UTF-8");
        messages.setFallbackToSystemLocale(false);
        return messages;
    }
}
