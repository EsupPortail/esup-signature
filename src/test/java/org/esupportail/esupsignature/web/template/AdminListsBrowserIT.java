package org.esupportail.esupsignature.web.template;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import com.microsoft.playwright.*;
import org.esupportail.esupsignature.dto.mapper.UiAdminFormMapper;
import org.esupportail.esupsignature.dto.mapper.UiAdminWorkflowMapper;
import org.esupportail.esupsignature.dto.page.admin.AdminWorkflowListViewDto;
import org.esupportail.esupsignature.entity.Form;
import org.esupportail.esupsignature.entity.Workflow;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.thymeleaf.context.Context;
import org.thymeleaf.spring6.SpringTemplateEngine;
import nz.net.ultraq.thymeleaf.layoutdialect.LayoutDialect;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.esupportail.esupsignature.service.TagService;

class AdminListsBrowserIT {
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

    private static final String LONG_NAME = "Circuit avec un nom très long ".repeat(12);

    @ParameterizedTest
    @ValueSource(strings = {"workflows", "forms"})
    void tablesSortFilterAndKeepUniformRows(String kind) throws Exception {
        Document template = Jsoup.parse(Files.readString(Path.of("src/main/resources/templates/admin", kind, "list.html")));
        String filterCard = "#es-" + kind + "-filter-card";
        assertEquals(1, template.select(filterCard + ".border.rounded.bg-body.p-2 > #es-id-" + kind + "-list-filters.input-group").size());
        assertEquals(1, template.select(filterCard + " + #es-id-" + kind + "-list-scroll").size());
        String tableId = "es-id-" + kind + "-list-table";
        String fixture = fixture(kind);
        List<String> errors = new ArrayList<>();
        try (BrowserContext browserContext = browser.newContext()) {
            Page page = browserContext.newPage();
            page.setViewportSize(1920, 1080);
            page.onPageError(errors::add);
            serve(page, fixture);
            page.navigate("http://signature.test/");
            page.waitForFunction("() => window.tableReady === true");
            assertThat(page.locator("#es-id-" + kind + "-list-content")).hasAttribute("aria-busy", "false");
            assertThat(page.locator("#es-" + kind + "-initial-loader")).isHidden();
            Locator rows = page.locator("#" + tableId + " > tbody > tr");
            assertThat(rows.first().locator("td").nth(1)).hasAttribute("title", LONG_NAME);
            assertEquals(rows.first().boundingBox().height, rows.last().boundingBox().height, 1);
            for (Locator button : page.locator("#" + tableId + " .js-sort-column").all()) {
                button.click();
                assertThat(button.locator("xpath=ancestor::th[1]")).hasAttribute("aria-sort", "ascending");
                button.click();
                assertThat(button.locator("xpath=ancestor::th[1]")).hasAttribute("aria-sort", "descending");
            }
            page.locator("#es-id-" + kind + "-sort-identifier").click();
            assertThat(rows.first().locator("td input").first()).hasValue("2");
            page.locator("#es-id-" + kind + "-sort-identifier").click();
            assertThat(rows.first().locator("td input").first()).hasValue("10");
            page.locator("#es-id-" + kind + "-sort-featured").click();
            assertThat(rows.first().locator("td input").first()).hasValue("10");
            if (kind.equals("workflows")) {
                page.locator("#es-id-workflows-sort-createdAt").click();
                assertThat(rows.first().locator("td input").first()).hasValue("2");
                assertTrue((Boolean) page.locator("#es-id-workflows-steps-0")
                        .evaluate("element => element.scrollHeight > element.clientHeight"));
            } else {
                assertThat(page.locator("#es-id-forms-row-0 td").nth(3).locator("a")).hasAttribute("title", LONG_NAME);
                Locator actions = page.locator("#es-id-forms-actions-1");
                assertThat(actions.locator("a[download]"))
                        .hasAttribute("href", "/admin/export/form/Autre/datas/csv");
                assertThat(actions.locator("a[target='_blank']"))
                        .hasAttribute("href", "/admin/export/form/Autre/datas/json");
            }
            page.locator("#es-id-" + kind + "-search-name").fill("introuvable");
            assertThat(page.locator("#" + tableId + " > tbody > tr:visible")).hasCount(0);
            page.locator("#es-id-" + kind + "-search-name").fill("circuit");
            assertThat(page.locator("#" + tableId + " > tbody > tr:visible")).hasCount(1);
            page.locator("#es-id-" + kind + "-search-name").clear();
            String iconClass = "fi-rr-diagram-project";
            int[] visibleColumns = {2, 3, 4, 6, 8, 10};
            if (kind.equals("forms")) {
                iconClass = "fi-rr-poll-h";
                visibleColumns = new int[]{2, 3, 4, 5, 7, 12};
            }
            Locator nameIcon = rows.first().locator("td").nth(1).locator("i." + iconClass);
            assertThat(nameIcon).isVisible();
            page.evaluate("() => document.fonts.ready");
            assertTrue((Boolean) nameIcon.evaluate("""
                    element => {
                        const style = getComputedStyle(element, '::before');
                        return style.content !== 'none' && style.content !== 'normal'
                            && document.fonts.check('20px ' + style.fontFamily);
                    }
                    """));
            int[] viewportWidths = {360, 640, 820, 1100, 1280, 1600};
            for (int index = 0; index < viewportWidths.length; index++) {
                page.setViewportSize(viewportWidths[index], 900);
                assertThat(page.locator("#" + tableId + " thead th:visible")).hasCount(visibleColumns[index]);
                assertThat(rows.first().locator("td:visible")).hasCount(visibleColumns[index]);
                assertThat(page.locator("#es-id-" + kind + "-header-name")).isVisible();
                Locator nameCell = rows.first().locator("td").nth(1);
                assertThat(nameCell).isVisible();
                assertThat(nameCell.locator("i")).isVisible();
                for (Locator cell : rows.first().locator("td:visible").all()) {
                    assertTrue(nameCell.boundingBox().width >= cell.boundingBox().width - 1);
                }
                assertEquals(rows.first().boundingBox().height, rows.last().boundingBox().height, 1);
                assertTrue((Boolean) page.evaluate("() => document.documentElement.scrollWidth <= window.innerWidth"), kind + " at " + viewportWidths[index]);
            }
            assertEquals(List.of(), errors);
        }
    }

    private String resourceContentType(String path) {
        if (path.endsWith(".woff2")) {
            return "font/woff2";
        }
        if (path.endsWith(".js")) {
            return "text/javascript";
        }
        return "text/css";
    }

    @ParameterizedTest
    @ValueSource(strings = {"workflows", "forms"})
    void skeletonWaitsForFiltersAndPreservesTableLayout(String kind) throws Exception {
        String tableId = "es-id-" + kind + "-list-table";
        String contentId = "es-id-" + kind + "-list-content";
        String html = fixture(kind, true)
                .replace("import '/js/modules/bootstrap/AdminListBootstrap.js';", "");
        try (BrowserContext browserContext = browser.newContext()) {
            Page page = browserContext.newPage();
            serve(page, html);
            page.navigate("http://signature.test/");
            page.waitForFunction("() => window.tableReady === true");
            String script = Files.readString(Path.of("src/main/resources/static/js/modules/bootstrap/AdminListBootstrap.js"));
            page.evaluate(script);
            assertThat(page.locator("#" + contentId)).hasAttribute("aria-busy", "true");
            assertThat(page.locator("#" + tableId)).isHidden();
            assertThat(page.locator("#es-" + kind + "-skeleton")).isVisible();
            assertThat(page.locator("#es-" + kind + "-skeleton .placeholder")).hasCount(15);
            Locator filterCard = page.locator("#es-" + kind + "-filter-card");
            Locator filterSkeleton = page.locator("#es-" + kind + "-filters-skeleton");
            assertThat(filterSkeleton).isVisible();
            assertThat(filterSkeleton.locator(".placeholder")).hasCount(1);
            double filterHeight = filterCard.boundingBox().height;
            assertTrue(filterHeight <= 56, "The native multiple select must not enlarge the loading card");
            double height = page.locator("#es-id-" + kind + "-list-scroll").boundingBox().height;
            page.evaluate("""
                    async () => {
                        const {initSelectTags} = await import('/js/modules/utils/SelectTags.js');
                        initSelectTags(document.getElementById('es-id-tags'));
                    }
                    """);
            assertThat(page.locator("#" + contentId)).hasAttribute("aria-busy", "false");
            assertThat(page.locator("#" + tableId)).isVisible();
            assertThat(filterSkeleton).isHidden();
            assertThat(page.locator("#es-id-" + kind + "-list-filters")).isVisible();
            assertEquals(filterHeight, filterCard.boundingBox().height, 1);
            assertThat(page.locator("#es-" + kind + "-initial-loader")).isHidden();
            assertEquals(height, page.locator("#es-id-" + kind + "-list-scroll").boundingBox().height, 1);
        }
    }

    private void serve(Page page, String fixture) {
        page.route("http://signature.test/**", route -> {
            String path = java.net.URI.create(route.request().url()).getPath();
            try {
                if (path.equals("/")) {
                    route.fulfill(new Route.FulfillOptions().setContentType("text/html").setBody(fixture));
                } else if (path.startsWith("/vendor/")) {
                    try (InputStream stream = getClass().getClassLoader().getResourceAsStream("static" + path)) {
                        route.fulfill(new Route.FulfillOptions().setContentType(resourceContentType(path)).setBodyBytes(stream.readAllBytes()));
                    }
                } else {
                    String contentType = "text/javascript";
                    if (path.endsWith(".css")) {
                        contentType = "text/css";
                    }
                    route.fulfill(new Route.FulfillOptions().setContentType(contentType)
                            .setBodyBytes(Files.readAllBytes(Path.of("src/main/resources/static" + path))));
                }
            } catch (Exception exception) {
                throw new IllegalStateException(path, exception);
            }
        });
    }

    private String fixture(String kind) throws Exception {
        return fixture(kind, false);
    }

    private String fixture(String kind, boolean includeFilters) throws Exception {
        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("i18n/messages");
        messages.setFallbackToSystemLocale(false);
        messages.setDefaultEncoding("UTF-8");
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.addDialect(new LayoutDialect());
        engine.setTemplateResolver(resolver);
        engine.setTemplateEngineMessageSource(messages);
        Context context = new Context(Locale.FRENCH);
        context.setVariable("workflowRole", "admin");
        Workflow first = new Workflow();
        first.setId(2L);
        first.setDescription(LONG_NAME);
        first.setCreateDate(Date.from(Instant.parse("2024-12-31T12:00:00Z")));
        first.setIsFeatured(true);
        Workflow second = new Workflow();
        second.setId(10L);
        second.setDescription("Autre");
        second.setCreateDate(Date.from(Instant.parse("2025-01-01T12:00:00Z")));
        if (kind.equals("workflows")) {
            UiAdminWorkflowMapper mapper = new UiAdminWorkflowMapper(new TagService(null));
            AdminWorkflowListViewDto.RowDto firstRow = mapper.toAdminWorkflowRowDto(first, java.util.Map.of());
            AdminWorkflowListViewDto.StepDto step = new AdminWorkflowListViewDto.StepDto();
            step.setUsers(List.of());
            step.setChangeable(true);
            firstRow.setWorkflowSteps(List.of(step, step, step, step, step, step));
            context.setVariable("workflows", List.of(firstRow, mapper.toAdminWorkflowRowDto(second, java.util.Map.of())));
        } else {
            Form firstForm = new Form();
            firstForm.setId(2L);
            firstForm.setName(LONG_NAME);
            firstForm.setTitle(LONG_NAME);
            firstForm.setWorkflow(first);
            firstForm.setIsFeatured(true);
            Form secondForm = new Form();
            secondForm.setId(10L);
            secondForm.setName("Autre");
            secondForm.setTitle("Autre");
            UiAdminFormMapper mapper = new UiAdminFormMapper(new TagService(null));
            context.setVariable("forms", List.of(mapper.toAdminFormRowDto(firstForm), mapper.toAdminFormRowDto(secondForm)));
        }
        String filters = "";
        if (includeFilters) {
            List<java.util.Map<String, Object>> tags = new ArrayList<>();
            for (long index = 1; index <= 8; index++) {
                tags.add(java.util.Map.of("id", index, "name", "Tag " + index, "color", "#777777"));
            }
            context.setVariable("allTags", tags);
            context.setVariable("selectedTagIds", Set.of());
            context.setVariable("displayWorkflowType", "all");
            Document template = Jsoup.parse(Files.readString(Path.of("src/main/resources/templates/admin", kind, "list.html")));
            org.jsoup.nodes.Element filterCard = template.selectFirst("#es-" + kind + "-filter-card").clone().empty();
            filterCard.removeAttr("th:if");
            filterCard.append(engine.process("admin/" + kind + "/list", Set.of("#es-" + kind + "-filters-loader"), context));
            filterCard.append(engine.process("admin/" + kind + "/list", Set.of("#es-id-" + kind + "-list-filters"), context));
            filters = filterCard.outerHtml();
        }
        return "<!doctype html><html lang=\"fr\"><head><meta charset=\"UTF-8\">"
                + "<link rel=\"stylesheet\" href=\"/vendor/bootstrap/dist/css/bootstrap.min.css\">"
                + "<link rel=\"stylesheet\" href=\"/vendor/@flaticon/flaticon-uicons/css/thin/rounded.css\">"
                + "<link rel=\"stylesheet\" href=\"/vendor/@flaticon/flaticon-uicons/css/regular/rounded.css\">"
                + "<link rel=\"stylesheet\" href=\"/vendor/slim-select/dist/slimselect.css\">"
                + "<script src=\"/vendor/slim-select/dist/slimselect.js\"></script>"
                + "<script>window.esupMessage = key => key;</script>"
                + "<link rel=\"stylesheet\" href=\"/css/layout.css\">"
                + "<link rel=\"stylesheet\" href=\"/css/overrides.css\"></head><body>"
                + "<div id=\"es-id-" + kind + "-list-content\" class=\"es-admin-list-loading\" aria-busy=\"true\">"
                + filters
                + engine.process("admin/" + kind + "/list", Set.of("#es-id-" + kind + "-list-scroll"), context)
                + "</div>"
                + engine.process("fragments/widgets/tags", Set.of("templates"), context)
                + "<script type=\"module\">import '/js/modules/bootstrap/AdminListBootstrap.js';"
                + "window.tableReady = true;</script></body></html>";
    }
}
