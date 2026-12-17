package org.esupportail.esupsignature.web.template;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import org.esupportail.esupsignature.service.I18nMessageService;
import org.esupportail.esupsignature.web.I18nControllerAdvice;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletContext;
import org.thymeleaf.context.WebContext;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;
import org.thymeleaf.web.servlet.JakartaServletWebApplication;

import static org.assertj.core.api.Assertions.assertThat;

class I18nMessagesBrowserIT {

    @ParameterizedTest
    @CsvSource({"fr, Annuler", "en, Cancel"})
    void initializesMessagesInHtmlBeforeConsumersWithoutAnI18nRequest(String language, String cancelLabel) {
        Locale locale = Locale.forLanguageTag(language);
        ResourceBundleMessageSource messageSource = new ResourceBundleMessageSource();
        messageSource.setBasename("i18n/messages");
        messageSource.setDefaultEncoding("UTF-8");
        messageSource.setFallbackToSystemLocale(false);
        I18nControllerAdvice advice = new I18nControllerAdvice(new I18nMessageService(messageSource));
        Map<String, String> messages = advice.messages(locale);
        String specialValue = "</script><script>globalThis.injected = true</script>\"'&\n";
        messages.put("fixture.special", specialValue);

        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.setTemplateResolver(resolver);
        MockServletContext servletContext = new MockServletContext();
        MockHttpServletRequest request = new MockHttpServletRequest(servletContext);
        String nonce = advice.scriptNonce(request);
        assertThat(advice.scriptNonce(request)).isEqualTo(nonce);
        WebContext context = new WebContext(JakartaServletWebApplication.buildApplication(servletContext)
                .buildExchange(request, new MockHttpServletResponse()), locale);
        context.setVariable("esupMessages", messages);
        context.setVariable("i18nScriptNonce", nonce);
        context.setVariable("resourceVersion", "test");
        Document document = Jsoup.parse(engine.process("fragments/layout/scripts", Set.of("common"), context));
        assertThat(document.select("script[src*='/i18n/messages.js']")).isEmpty();
        assertThat(document.select("script#es-i18n-messages")).hasSize(1);
        String inlineScript = document.selectFirst("#es-i18n-messages").outerHtml();

        try (Playwright playwright = Playwright.create();
             Browser browser = playwright.chromium().launch(new BrowserType.LaunchOptions().setHeadless(true));
             Page page = browser.newPage()) {
            List<String> errors = new ArrayList<>();
            List<String> requests = new ArrayList<>();
            page.onPageError(errors::add);
            page.onRequest(resourceRequest -> requests.add(resourceRequest.url()));
            page.setContent("<meta http-equiv=\"Content-Security-Policy\" content=\"script-src 'nonce-" + nonce + "'\">"
                    + inlineScript + "<script nonce=\"" + nonce + "\">globalThis.initialLabel = globalThis.esupMessage('common.action.cancel');</script>");
            assertThat(page.evaluate("globalThis.initialLabel")).isEqualTo(cancelLabel);
            assertThat(page.evaluate("globalThis.esupLocale")).isEqualTo(language);
            assertThat(page.evaluate("globalThis.esupMessage('fixture.special')")).isEqualTo(specialValue);
            assertThat(page.evaluate("globalThis.esupMessage('unknown')")).isEqualTo("unknown");
            assertThat(page.evaluate("globalThis.esupMessage('unknown', 'fallback')")).isEqualTo("fallback");
            assertThat(page.evaluate("Object.isFrozen(globalThis.esupMessages)")).isEqualTo(true);
            assertThat(page.evaluate("globalThis.injected === undefined")).isEqualTo(true);
            assertThat(errors).isEmpty();
            assertThat(requests).isEmpty();
        }
    }
}
