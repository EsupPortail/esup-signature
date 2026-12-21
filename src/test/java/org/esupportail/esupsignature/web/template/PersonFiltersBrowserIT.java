package org.esupportail.esupsignature.web.template;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.Route;
import org.esupportail.esupsignature.dto.projection.jpa.UserProjectionDto;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.thymeleaf.context.Context;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class PersonFiltersBrowserIT {
    @Test
    void compactFiltersKeepSelectionAndSupportKeyboardSearchUnderCspInEveryScope() throws Exception {
        SpringTemplateEngine engine = templateEngine();
        UserProjectionDto alice = person("Alice", "alice");
        UserProjectionDto bob = person("Bob", "bob");
        String htmx = Files.readString(Path.of("node_modules/htmx.org/dist/htmx.min.js"));
        String bootstrap = Files.readString(Path.of("node_modules/bootstrap/dist/js/bootstrap.bundle.min.js"));
        String listClass = listClass();
        try (Playwright playwright = Playwright.create(); Browser browser = playwright.chromium().launch();
             BrowserContext browserContext = browser.newContext(); Page page = browserContext.newPage()) {
            List<String> pageErrors = new java.util.ArrayList<>();
            page.onPageError(pageErrors::add);
            for (String path : List.of("/user/signbooks", "/user/manage/workflow/42/signbooks", "/admin/signbooks")) {
                for (String kind : List.of("creator", "participant")) {
                    AtomicInteger searches = new AtomicInteger();
                    String id = "es-id-recipients-filter";
                    String parameter = "recipientsFilter";
                    String people = "participants";
                    String aliceValue = alice.getEmail();
                    String bobValue = bob.getEmail();
                    if (kind.equals("creator")) {
                        id = "es-id-creator-filter";
                        parameter = "creatorFilter";
                        people = "creators";
                        if (path.equals("/user/signbooks")) {
                            aliceValue = alice.getEppn();
                            bobValue = bob.getEppn();
                        }
                    }
                    String aliceQuery = parameter + "=" + URLEncoder.encode(aliceValue, StandardCharsets.UTF_8);
                    String bobQuery = parameter + "=" + URLEncoder.encode(bobValue, StandardCharsets.UTF_8);
                    Context context = new Context(Locale.FRENCH);
                    context.setVariable("participantSearchPath", path + "/participant-search");
                    context.setVariable("creatorSearchPath", path + "/creator-search");
                    context.setVariable("creatorEmail", !path.equals("/user/signbooks"));
                    context.setVariable(parameter, aliceValue);
                    context.setVariable(people, List.of(alice));
                    String template = "user/signbooks/includes/" + kind + "-filter";
                    String control = engine.process(template, Set.of("control"), context);
                    context.setVariable(people, List.of(alice, bob));
                    context.setVariable(parameter, bobValue);
                    String reloaded = engine.process(template, Set.of("control"), context);
                    context.setVariable(parameter, aliceValue);
                    String options = engine.process(template, Set.of("options"), context);
                    String endpoint = "/" + kind + "-search?";
                    page.route("http://signature.test/**", route -> {
                        String body = "<!doctype html><html><body>" + control + "</body></html>";
                        if (route.request().url().contains("/signbooks?" + bobQuery)) {
                            body = "<!doctype html><html><body>" + reloaded + "</body></html>";
                        }
                        if (route.request().url().contains(endpoint)) {
                            searches.incrementAndGet();
                            org.assertj.core.api.Assertions.assertThat(route.request().url()).contains(aliceQuery);
                            body = options;
                        }
                        route.fulfill(new Route.FulfillOptions().setContentType("text/html").setBody(body)
                                .setHeaders(java.util.Map.of("Content-Security-Policy",
                                        "default-src 'self'; script-src 'self' 'nonce-es-person-filter-test'; style-src 'self' 'unsafe-inline'; img-src 'self' data:; font-src 'self' data:")));
                    });
                    page.navigate("http://signature.test" + path + "?" + aliceQuery);
                    initialize(page, htmx, bootstrap, listClass);
                    assertThat(page.locator("input[type=search]:visible")).hasCount(0);
                    assertThat(page.locator("#" + id + "-label")).hasText("Alice Example");
                    assertEquals(false, page.evaluate("document.getElementById('" + id + "').slim != null"));
                    page.locator("#" + id + "-toggle").click();
                    assertThat(page.locator("input[type=search]:visible")).hasCount(1);
                    assertThat(page.locator("#" + id + "-search")).isFocused();
                    page.keyboard().press("Escape");
                    assertThat(page.locator("#" + id + "-menu")).isHidden();
                    assertThat(page.locator("#" + id + "-toggle")).isFocused();
                    page.locator("#" + id + "-toggle").click();
                    page.locator("#" + id + "-search").fill("Bo");
                    page.waitForTimeout(400);
                    assertEquals(0, searches.get());
                    page.locator("#" + id + "-search").fill("Bob");
                    assertThat(page.locator("#" + id + "-options button")).hasCount(3);
                    assertThat(page.locator("#" + id)).hasValue(aliceValue);
                    assertThat(page.locator("#" + id + "-label")).hasText("Alice Example");
                    org.assertj.core.api.Assertions.assertThat(pageErrors).isEmpty();
                    org.assertj.core.api.Assertions.assertThat((java.util.List<?>) page.evaluate("globalThis.esPolicyViolations")).isEmpty();
                    page.locator("#" + id + "-search").press("ArrowDown");
                    page.keyboard().press("ArrowDown");
                    page.keyboard().press("ArrowDown");
                    assertThat(page.locator("#" + id + "-options button").last()).isFocused();
                    page.keyboard().press("Enter");
                    page.waitForURL("**/signbooks?" + bobQuery);
                    assertEquals(1, searches.get());
                    initialize(page, htmx, bootstrap, listClass);
                    assertThat(page.locator("#" + id + "-label")).hasText("Bob Example");
                    assertThat(page.locator("#" + id)).hasValue(bobValue);
                    page.unrouteAll();
                }
            }
        }
    }

    @Test
    void headerFiltersKeepStatusDesignAndMatchTheTitleAndDateHeight() throws Exception {
        SpringTemplateEngine engine = templateEngine();
        Context context = new Context(Locale.FRENCH);
        context.setVariable("adminSignBooks", true);
        context.setVariable("filteredUserView", false);
        context.setVariable("workflowNames", List.of("Circuit"));
        context.setVariable("statuses", List.of(org.esupportail.esupsignature.entity.enums.SignRequestStatus.pending));
        context.setVariable("creators", List.of());
        context.setVariable("participants", List.of());
        context.setVariable("creatorSearchPath", "/admin/signbooks/creator-search");
        context.setVariable("participantSearchPath", "/admin/signbooks/participant-search");
        context.setVariable("id", "es-signbooks-updated-date");
        context.setVariable("filterName", "updateDateFilter");
        context.setVariable("operatorName", "updateDateOperator");
        context.setVariable("operatorValue", "equal");
        context.setVariable("sortField", "updateDate");
        context.setVariable("label", "Date");
        context.setVariable("signBooks", org.springframework.data.domain.Page.empty());
        String header = engine.process("user/signbooks/list", Set.of("#docTitleFilter"), context)
                + engine.process("user/signbooks/includes/date-filter", Set.of("controls"), context)
                + engine.process("user/signbooks/includes/creator-filter", Set.of("control"), context)
                + engine.process("user/signbooks/includes/participant-filter", Set.of("control"), context)
                + engine.process("user/signbooks/list", Set.of("#workflowFilter", "#es-signbooks-status-filter"), context);
        try (Playwright playwright = Playwright.create(); Browser browser = playwright.chromium().launch();
             BrowserContext browserContext = browser.newContext(); Page page = browserContext.newPage()) {
            page.setContent("<div id='es-id-list-sign-request-table'><table class='table'><thead><tr><th>" + header + "</th></tr></thead></table></div>");
            initialize(page, Files.readString(Path.of("node_modules/htmx.org/dist/htmx.min.js")),
                    Files.readString(Path.of("node_modules/bootstrap/dist/js/bootstrap.bundle.min.js")), listClass());
            page.addScriptTag(new Page.AddScriptTagOptions().setPath(Path.of("node_modules/slim-select/dist/slimselect.js")));
            page.addScriptTag(new Page.AddScriptTagOptions().setContent("globalThis.esupMessage = key => key;\n"
                    + Files.readString(Path.of("src/main/resources/static/js/modules/utils/SlimSelect.js")).replace("export function", "function")));
            page.evaluate("""
                    () => ['workflowFilter', 'es-signbooks-status-filter'].forEach(id => {
                        document.getElementById(id).testSlim = createSlimSelect({select: '#' + id});
                    })
                    """);
            for (int width : List.of(1400, 2500)) {
                page.setViewportSize(width, 1000);
                java.util.Map<?, ?> heights = (java.util.Map<?, ?>) page.evaluate("""
                        () => Object.fromEntries([
                            ['title', '#docTitleFilter'],
                            ['date', '#es-signbooks-updated-date-input-group'],
                            ['creator', '#es-id-creator-filter-toggle'],
                            ['participants', '#es-id-recipients-filter-toggle'],
                            ['workflow', '#workflowFilter + .ss-main'],
                            ['status', '#es-signbooks-status-filter + .ss-main']
                        ].map(([name, selector]) => [name, document.querySelector(selector).getBoundingClientRect().height]))
                        """);
                double reference = ((Number) heights.get("title")).doubleValue();
                for (java.util.Map.Entry<?, ?> height : heights.entrySet()) {
                    org.assertj.core.api.Assertions.assertThat(((Number) height.getValue()).doubleValue())
                            .as("%s at %s px: %s", height.getKey(), width, heights)
                            .isCloseTo(reference, org.assertj.core.data.Offset.offset(0.5));
                }
            }
            Object differences = page.evaluate("""
                    () => {
                        const differences = [];
                        const compare = (name, actual, reference, properties, pseudo = null) => {
                            actual.getAnimations().forEach(animation => animation.finish());
                            reference.getAnimations().forEach(animation => animation.finish());
                            const actualStyle = getComputedStyle(actual, pseudo);
                            const referenceStyle = getComputedStyle(reference, pseudo);
                            properties.forEach(property => {
                                if (actualStyle[property] !== referenceStyle[property]) {
                                    differences.push(name + '.' + property + ': ' + actualStyle[property] + ' / ' + referenceStyle[property]);
                                }
                            });
                        };
                        const status = document.getElementById('es-signbooks-status-filter').testSlim;
                        const referenceControl = status.render.main.main;
                        const referencePlaceholder = referenceControl.querySelector('.ss-placeholder');
                        ['es-id-creator-filter', 'es-id-recipients-filter'].forEach(id => {
                            const control = document.getElementById(id + '-toggle');
                            referenceControl.blur();
                            control.blur();
                            compare(id, control, referenceControl, ['height', 'padding', 'borderRadius', 'borderWidth', 'borderColor', 'backgroundColor', 'fontSize', 'fontWeight']);
                            compare(id + '.placeholder', document.getElementById(id + '-label'), referencePlaceholder,
                                ['color', 'fontSize', 'fontWeight', 'lineHeight', 'padding']);
                            status.open();
                            control.click();
                            const menu = document.getElementById(id + '-menu');
                            const referenceMenu = status.render.content.main;
                            compare(id + '.menu', menu, referenceMenu, ['padding', 'borderWidth', 'borderColor', 'backgroundColor', 'fontSize', 'fontWeight']);
                            compare(id + '.search', menu.querySelector('.ss-search input'), referenceMenu.querySelector('.ss-search input'),
                                ['padding', 'borderWidth', 'backgroundColor', 'fontSize', 'fontWeight', 'lineHeight']);
                            compare(id + '.searchPlaceholder', menu.querySelector('.ss-search input'), referenceMenu.querySelector('.ss-search input'), ['color'], '::placeholder');
                            compare(id + '.option', menu.querySelector('.ss-option'), referenceMenu.querySelector('.ss-option'),
                                ['minHeight', 'padding', 'color', 'backgroundColor', 'fontSize', 'fontWeight']);
                            bootstrap.Dropdown.getOrCreateInstance(control).hide();
                            status.close();
                            control.blur();
                        });
                        return differences;
                    }
                    """);
            org.assertj.core.api.Assertions.assertThat((java.util.List<?>) differences).isEmpty();
        }
    }

    private SpringTemplateEngine templateEngine() {
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.setTemplateResolver(resolver);
        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("i18n/messages");
        messages.setDefaultEncoding("UTF-8");
        engine.setTemplateEngineMessageSource(messages);
        return engine;
    }

    private String listClass() throws Exception {
        String source = Files.readString(Path.of("src/main/resources/static/js/modules/ui/signbooks/ListSignBooksUi.js"));
        return source.substring(source.indexOf("export class ListSignBooksUi"), source.indexOf("\ndocument.addEventListener('htmx:config"))
                .replace("export class", "class");
    }

    private void initialize(Page page, String htmx, String bootstrap, String listClass) throws Exception {
        addStyles(page);
        addScript(page, """
                globalThis.esPolicyViolations = [];
                document.addEventListener('securitypolicyviolation', event => esPolicyViolations.push(event.violatedDirective));
                """);
        addScript(page, bootstrap);
        addScript(page, htmx);
        page.evaluate("htmx.process(document.body)");
        addScript(page, listClass + """
                const list = Object.create(ListSignBooksUi.prototype);
                list.signbooksPath = window.location.pathname;
                list.initPersonFilters();
                """);
    }

    private void addScript(Page page, String content) {
        page.evaluate("""
                content => {
                    const script = document.createElement('script');
                    script.nonce = 'es-person-filter-test';
                    script.textContent = content;
                    document.head.append(script);
                }
                """, content);
    }

    private void addStyles(Page page) throws Exception {
        page.addStyleTag(new Page.AddStyleTagOptions().setPath(Path.of("node_modules/bootstrap/dist/css/bootstrap.min.css")));
        page.addStyleTag(new Page.AddStyleTagOptions().setPath(Path.of("node_modules/slim-select/dist/slimselect.css")));
        String app = Files.readString(Path.of("src/main/resources/static/css/app.css"));
        java.util.regex.Matcher imports = java.util.regex.Pattern.compile("@import \"([^?]+)\\?[^\"]+\";").matcher(app);
        while (imports.find()) {
            page.addStyleTag(new Page.AddStyleTagOptions().setPath(Path.of("src/main/resources/static/css", imports.group(1))));
        }
    }

    private UserProjectionDto person(String firstname, String eppn) {
        UserProjectionDto person = mock(UserProjectionDto.class);
        when(person.getFirstname()).thenReturn(firstname);
        when(person.getName()).thenReturn("Example");
        when(person.getEmail()).thenReturn(eppn + "@example.org");
        when(person.getEppn()).thenReturn(eppn);
        return person;
    }
}
