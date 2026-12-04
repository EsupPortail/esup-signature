package org.esupportail.esupsignature.web.template;

import org.esupportail.esupsignature.dto.page.user.signbook.SignBookLightDto;
import org.esupportail.esupsignature.dto.page.user.signrequest.ShowSignRequestDto;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.thymeleaf.context.Context;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

import java.util.Locale;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class RgaaFragmentIdsTemplateTest {
    @Test
    void desktopAndMobileDocumentHeadersHaveDistinctIds() {
        SignBookLightDto signBook = new SignBookLightDto();
        signBook.setWorkflowName("Workflow");
        signBook.setEditable(false);
        ShowSignRequestDto request = new ShowSignRequestDto();
        request.setSignBookLight(signBook);
        Context context = new Context(Locale.FRENCH);
        context.setVariable("showSignRequest", request);
        StringBuilder html = new StringBuilder();
        for (String tabsId : new String[]{"ws-tabs", "ws-tabs-mobile"}) {
            context.setVariable("tabsId", tabsId);
            html.append(render("user/signrequests/includes/show-sections", ".es-breadcrumb-title", context));
            html.append(render("user/signrequests/includes/ws-tabs", ".es-add-doc-tab", context));
        }
        Document document = Jsoup.parse(html.toString());
        assertThat(document.select("[id]").eachAttr("id")).containsExactly(
                "es-id-workflow-name-ws-tabs", "es-id-add-doc-tab-ws-tabs",
                "es-id-workflow-name-ws-tabs-mobile", "es-id-add-doc-tab-ws-tabs-mobile");
    }

    @Test
    void signaturePanelAndBulkSigningUseASingleStatusEach() {
        Context context = new Context(Locale.FRENCH);
        context.setVariable("signRequest", new Object());
        String template = "fragments/signatures/sign-validation-modal";
        Document document = Jsoup.parse(render(template, "#es-id-signature-mode-message", context)
                + render(template, "#es-id-no-options", context));
        assertThat(document.select("[role=status]").eachAttr("id")).containsExactly("es-id-signature-mode-message");

        context.removeVariable("signRequest");
        document = Jsoup.parse(render(template, "#es-id-signature-mode-message", context)
                + render(template, "#es-id-no-options", context));
        assertThat(document.select("[role=status]").eachAttr("id")).containsExactly("es-id-no-options");
    }

    private String render(String template, String selector, Context context) {
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.setTemplateResolver(resolver);
        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("i18n/messages");
        messages.setDefaultEncoding("UTF-8");
        messages.setFallbackToSystemLocale(false);
        engine.setTemplateEngineMessageSource(messages);
        return engine.process(template, Set.of(selector), context);
    }
}
