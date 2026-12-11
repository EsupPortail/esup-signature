package org.esupportail.esupsignature.web.template;

import com.microsoft.playwright.BrowserContext;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import com.microsoft.playwright.Browser;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import org.jsoup.Jsoup;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.core.io.ClassPathResource;
import org.thymeleaf.context.Context;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class SignBooksReportsBrowserIT {
    private static Playwright playwright;
    private static Browser browser;

    @BeforeAll
    static void startBrowser() {
        playwright = Playwright.create();
        browser = playwright.chromium().launch();
    }

    @AfterAll
    static void closeBrowser() {
        try {
            if (browser != null) browser.close();
        } finally {
            if (playwright != null) playwright.close();
        }
    }

    @Test
    void reportsNameIncludesVisibleCountOnDesktopAndMobile() throws Exception {
        ClassLoaderTemplateResolver classLoaderTemplateResolver = new ClassLoaderTemplateResolver();
        classLoaderTemplateResolver.setPrefix("templates/");
        classLoaderTemplateResolver.setSuffix(".html");
        SpringTemplateEngine springTemplateEngine = new SpringTemplateEngine();
        springTemplateEngine.setTemplateResolver(classLoaderTemplateResolver);
        ResourceBundleMessageSource resourceBundleMessageSource = new ResourceBundleMessageSource();
        resourceBundleMessageSource.setBasename("i18n/messages");
        resourceBundleMessageSource.setDefaultEncoding("UTF-8");
        resourceBundleMessageSource.setFallbackToSystemLocale(false);
        springTemplateEngine.setTemplateEngineMessageSource(resourceBundleMessageSource);
        String axe = new ClassPathResource("static/vendor/axe-core/axe.min.js")
                .getContentAsString(StandardCharsets.UTF_8);
        try (BrowserContext browserContext = browser.newContext(); Page page = browserContext.newPage()) {
            for (Locale locale : List.of(Locale.FRENCH, Locale.ENGLISH, Locale.forLanguageTag("es"))) {
                for (int count : List.of(0, 12)) {
                    Context context = new Context(locale);
                    context.setVariable("reportNumber", count);
                    String link = springTemplateEngine.process("user/signbooks/list", Set.of("#es-id-signbooks-reports-link"), context);
                    page.setContent(link);
                    page.addStyleTag(new Page.AddStyleTagOptions().setPath(Path.of("src/main/resources/static/css/bootstrap.min.css")));
                    page.addScriptTag(new Page.AddScriptTagOptions().setContent(axe));
                    String expectedName = resourceBundleMessageSource.getMessage("home.reports.short", null, locale)
                            + " " + resourceBundleMessageSource.getMessage("report.count", new Object[]{count}, locale);
                    for (int width : List.of(1920, 390, 320)) {
                        page.setViewportSize(width, 1080);
                        com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(page.locator("#es-id-signbooks-reports-link"))
                                .hasAccessibleName(expectedName);
                        assertThat(page.evaluate("""
                                async () => (await axe.run('#es-id-signbooks-reports-link', {
                                    runOnly: {type: 'rule', values: ['label-content-name-mismatch']}
                                })).violations
                                """)).as("%s, count=%s, width=%s", locale, count, width).isEqualTo(List.of());
                    }
                }
            }
            // Positive control: the former explicit name must still be rejected by axe.
            page.locator("#es-id-signbooks-reports-link").evaluate("""
                    link => {
                        link.removeAttribute('aria-labelledby');
                        link.setAttribute('aria-label', document.getElementById('es-id-signbooks-reports-label').textContent);
                    }
                    """);
            assertThat((List<?>) page.evaluate("""
                    async () => (await axe.run('#es-id-signbooks-reports-link', {
                        runOnly: {type: 'rule', values: ['label-content-name-mismatch']}
                    })).violations
                    """)).hasSize(1);
        }
    }

    @Test
    void massSignErrorStaysOnDashboardAndMarksReportsUntilRead() throws Exception {
        String template = Files.readString(Path.of("src/main/resources/templates/user/signbooks/list.html"));
        String navigation = Jsoup.parse(template).selectFirst("#es-id-breadcrumb").outerHtml();
        String controller = Files.readString(Path.of("src/main/resources/static/js/modules/ui/signbooks/ListSignBooksUi.js"))
                .replaceAll("(?m)^import .*;\\s*", "").replace("export class ListSignBooksUi", "window.ListSignBooksUi = class ListSignBooksUi");
        try (BrowserContext browserContext = browser.newContext();
             Page page = browserContext.newPage()) {
            page.route("http://reports.test/**", route -> route.fulfill(new com.microsoft.playwright.Route.FulfillOptions()
                    .setContentType("text/html").setBody("<body data-esup-user-id='42'>" + navigation + "</body>")));
            page.navigate("http://reports.test/user/signbooks");
            page.addStyleTag(new Page.AddStyleTagOptions().setPath(Path.of("src/main/resources/static/css/bootstrap.min.css")));
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(page.locator("#es-id-signbooks-reports-dirty")).not().isVisible();
            assertThat(page.locator("#es-id-signbooks-reports-link").getAttribute("class")).contains("btn-outline-secondary");
            assertThat(page.locator("#es-id-signbooks-reports-link").evaluate("element => getComputedStyle(element).opacity")).isEqualTo("1");
            assertThat(page.locator("label[for='es-id-signbooks-display-mode-switch']").getAttribute("class")).contains("btn-outline-secondary");
            page.locator("label[for='es-id-signbooks-display-mode-switch']").click();
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(page.locator("#es-id-signbooks-display-mode-switch")).isChecked();
            page.addScriptTag(new Page.AddScriptTagOptions().setContent(new ClassPathResource(
                    "static/vendor/bootstrap/dist/js/bootstrap.bundle.min.js")
                    .getContentAsString(StandardCharsets.UTF_8)));
            page.evaluate(controller);
            page.evaluate("""
                    async () => {
                        const modal = document.createElement('div');
                        modal.id = 'es-id-wait';
                        modal.className = 'modal';
                        modal.innerHTML = '<div class="modal-dialog"><div class="modal-content"></div></div>';
                        document.body.append(modal);
                        const input = document.createElement('input');
                        input.type = 'radio'; input.name = 'certType'; input.value = 'imageStamp'; input.checked = true;
                        document.body.append(input);
                        window.esupDialog = {alert({message}) {window.alertMessage = message.textContent}};
                        window.esupMessage = () => 'Report error';
                        window.fetch = async () => ({ok: false, status: 500,
                            headers: new Headers({'Content-Type': 'text/html'}), text: async () => 'error'});
                        document.getElementById('es-id-signbooks-reports-link').dataset.errorMessage = 'Report error';
                        window.ui = Object.create(ListSignBooksUi.prototype);
                        Object.assign(ui, {mode: 'user', csrf: {parameterName: '_csrf', token: 'test'},
                            reportsDirtyStorageKey: 'esup-signature.reports.unreadError.42',
                            ensureSealCertificateSelection() {}, reset() {},
                            certTypeInputs: [input]});
                        await ui.massSign(['1']);
                    }
                    """);
            assertThat(page.evaluate("() => window.$ === undefined && window.jQuery === undefined")).isEqualTo(true);
            assertThat(page.url()).endsWith("/user/signbooks");
            assertThat(page.locator("#es-id-signbooks-reports-link").getAttribute("href")).isEqualTo("/user/reports");
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(page.locator("#es-id-signbooks-reports-dirty")).isVisible();
            assertThat(page.evaluate("sessionStorage.getItem(ui.reportsDirtyStorageKey)")).isEqualTo("true");
            assertThat(page.evaluate("window.alertMessage")).isEqualTo("Report error");
            page.evaluate(Files.readString(Path.of("src/main/resources/static/js/modules/bootstrap/ReportsListBootstrap.js")));
            assertThat(page.evaluate("sessionStorage.getItem(ui.reportsDirtyStorageKey)")).isNull();
        }
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.setTemplateResolver(resolver);
        Context context = new Context(Locale.FRENCH);
        context.setVariable("reports", List.of());
        String reports = engine.process("user/reports/list", Set.of("#es-id-breadcrumb"), context);
        assertThat(Jsoup.parse(reports).selectFirst("#es-id-breadcrumb a").attr("href")).isEqualTo("/user/signbooks");
        assertThat(Jsoup.parse(reports).selectFirst("#es-id-breadcrumb").hasClass("ps-2")).isTrue();
    }
}
