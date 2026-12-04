package org.esupportail.esupsignature.web.template;

import com.microsoft.playwright.*;
import com.microsoft.playwright.options.BoundingBox;
import org.junit.jupiter.api.*;
import org.esupportail.esupsignature.service.ChartsService;
import org.esupportail.esupsignature.dto.projection.chart.WorkflowDurationChartProjectionDto;
import static org.mockito.Mockito.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.context.i18n.LocaleContext;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletContext;
import org.thymeleaf.context.WebContext;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;
import org.thymeleaf.web.servlet.JakartaServletWebApplication;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.*;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.junit.jupiter.api.Assertions.*;

class AdminWorkflowChartsBrowserIT {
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

    @ParameterizedTest
    @CsvSource({"390, fr", "1440, fr", "390, en", "1440, en", "390, es", "1440, es"})
    void filtersSwapRealThymeleafFragmentsAndReinitializeCharts(int width, String language) throws Exception {
        List<String> errors = new ArrayList<>();
        List<String> queries = new ArrayList<>();
        LocaleContext previousLocaleContext = LocaleContextHolder.getLocaleContext();
        Locale ambientLocale = Locale.forLanguageTag(language);
        LocaleContextHolder.setLocale(ambientLocale);
        try (BrowserContext context = browser.newContext()) {
            Page page = context.newPage();
            page.onPageError(errors::add);
            page.route("http://charts.test/**", route -> {
                String url = route.request().url();
                if (url.contains("/admin/charts?")) {
                    queries.add(url);
                    assertEquals("true", route.request().headers().get("hx-request"));
                    boolean empty = url.contains("workflowType=code");
                    route.fulfill(new Route.FulfillOptions().setContentType("text/html; charset=UTF-8").setBody(fragment(empty)));
                } else {
                    route.fulfill(new Route.FulfillOptions().setContentType("text/html; charset=UTF-8")
                            .setBody("<!doctype html><html><body>" + fragment(false) + "</body></html>"));
                }
            });
            page.setViewportSize(width, 900);
            page.navigate("http://charts.test/");
            assertEquals(ambientLocale, LocaleContextHolder.getLocale());
            page.addStyleTag(new Page.AddStyleTagOptions().setContent(resource("bootstrap/dist/css/bootstrap.min.css")));
            page.addStyleTag(new Page.AddStyleTagOptions().setContent(Files.readString(Path.of("src/main/resources/static/css/style.css"))));
            page.addScriptTag(new Page.AddScriptTagOptions().setContent(resource("sortablejs/Sortable.min.js")));
            page.addScriptTag(new Page.AddScriptTagOptions().setContent(Files.readString(Path.of(
                    "src/main/resources/static/js/modules/bootstrap/AdminCardOrder.js"))));
            page.addScriptTag(new Page.AddScriptTagOptions().setContent(resource("echarts/dist/echarts.min.js")));
            page.addScriptTag(new Page.AddScriptTagOptions().setContent(Files.readString(Path.of("src/main/resources/static/js/modules/bootstrap/AdminChartsBootstrap.js"))));
            page.addScriptTag(new Page.AddScriptTagOptions().setContent(resource("htmx.org/dist/htmx.js")));
            assertThat(page.locator("#es-admin-workflow-duration-chart canvas")).isVisible();
            double startCenter = page.locator("#es-admin-workflow-duration-start").boundingBox().y
                    + page.locator("#es-admin-workflow-duration-start").boundingBox().height / 2;
            for (String id : List.of("es-admin-workflow-duration-end", "es-admin-charts-period-apply")) {
                assertEquals(startCenter, page.locator("#" + id).boundingBox().y
                        + page.locator("#" + id).boundingBox().height / 2, 2);
            }
            assertEquals("nowrap", page.locator("#es-admin-charts-period").evaluate("element => getComputedStyle(element).flexWrap"));
            double contentWidth = page.locator("#es-admin-charts-content").boundingBox().width;
            assertEquals(contentWidth, page.locator("#es-admin-charts-period").boundingBox().width, 2);
            Locator grid = page.locator("#es-admin-charts-grid");
            Locator firstCell = page.locator("#es-admin-signs-chart-cell");
            for (Locator cell : grid.locator(":scope > div").all()) {
                Locator controls = cell.locator("[id$='-controls']");
                assertThat(controls.locator("button")).hasCount(3);
                Locator exportButton = controls.locator("button[id$='-export']");
                assertThat(exportButton.locator(".fi-rr-file-csv")).hasCount(1);
                assertFalse(exportButton.getAttribute("title").isBlank());
                assertEquals(exportButton.getAttribute("title"), exportButton.getAttribute("aria-label"));
                assertEquals("", exportButton.textContent().trim());
                assertEquals(cell.locator("h2").boundingBox().y, controls.boundingBox().y, 2);
                assertEquals("nowrap", controls.evaluate("element => getComputedStyle(element).flexWrap"));
            }
            Locator firstCard = page.locator("#es-id-alert-admin-signature-statistics");
            assertEquals("0px", grid.evaluate("element => getComputedStyle(element).margin"));
            assertEquals(grid.boundingBox().x, firstCard.boundingBox().x, 1);
            assertEquals(firstCell.boundingBox().width, firstCard.boundingBox().width, 1);
            if (width >= 1200) {
                double columnGap = ((Number) grid.evaluate("element => parseFloat(getComputedStyle(element).columnGap)")).doubleValue();
                assertEquals((contentWidth - columnGap) / 2, firstCell.boundingBox().width, 2);
            } else {
                assertEquals(contentWidth, firstCell.boundingBox().width, 2);
            }
            for (String key : List.of("status", "archive", "signatureLevel")) {
                assertThat(page.locator("#es-admin-" + key + "-chart canvas")).isVisible();
                Download pieCsv = page.waitForDownload(() -> page.locator("#es-admin-" + key + "-export").click());
                assertTrue(Files.readString(pieCsv.path()).contains("Expiré"));
                assertTrue(Files.readString(pieCsv.path()).contains("7"));
            }
            assertEquals(contentWidth, page.locator("#es-admin-workflow-duration-cell").boundingBox().width, 2);
            assertThat(page.locator("#es-admin-workflow-duration-table")).hasCount(0);
            assertThat(page.locator("#es-admin-workflow-duration-metrics input")).hasCount(7);
            page.locator("#es-admin-workflow-metric-count").check();
            page.locator("#es-admin-workflow-metric-stepsMax").check();
            assertEquals(3, page.evaluate("() => echarts.getInstanceByDom(document.getElementById('es-admin-workflow-duration-chart')).getOption().series.length"));
            Download download = page.waitForDownload(() -> page.locator("#es-admin-workflow-duration-export").click());
            String csv = Files.readString(download.path());
            assertTrue(csv.contains("Scolarité"), csv);
            assertTrue(csv.contains("2026-09-01"), csv);
            assertTrue(csv.contains("27"), csv);
            assertTrue(csv.contains(RgaaLotOneTestSupport.translatedMessage("charts.workflowDuration.stepsMax")), csv);
            page.locator("#es-admin-workflow-metric-hours").uncheck();
            page.locator("#es-admin-workflow-metric-count").uncheck();
            page.locator("#es-admin-workflow-metric-stepsMax").uncheck();
            assertThat(page.locator("#es-admin-workflow-duration-no-metrics")).isVisible();
            assertThat(page.locator("#es-admin-workflow-duration-export")).isDisabled();
            page.locator("#es-admin-workflow-metric-days").check();
            Locator firstCardInOrder = grid.locator(":scope > div").first();
            Locator secondCard = grid.locator(":scope > div").nth(1);
            String secondCardId = secondCard.getAttribute("id");
            Locator dragHandle = firstCardInOrder.locator(".es-card-drag-handle");
            assertThat(dragHandle.locator(".fi-rr-grip-vertical")).hasCount(1);
            assertThat(firstCell.locator(".es-card-resize .fi-rr-expand")).hasCount(1);
            dragHandle.scrollIntoViewIfNeeded();
            BoundingBox source = dragHandle.boundingBox();
            BoundingBox target = secondCard.locator("h2").boundingBox();
            page.mouse().move(source.x + source.width / 2, source.y + source.height / 2);
            page.mouse().down();
            page.mouse().move(target.x + target.width / 2, target.y + target.height / 2,
                    new Mouse.MoveOptions().setSteps(20));
            assertThat(firstCardInOrder).hasAttribute("id", secondCardId);
            page.mouse().up();
            if (width >= 1200) {
                firstCell.locator(".es-card-resize").click();
                assertThat(firstCell.locator(".es-card-resize .fi-rr-compress")).hasCount(1);
                assertEquals(contentWidth, firstCell.boundingBox().width, 2);
            }

            page.evaluate("() => { window.previousChart = echarts.getInstanceByDom(document.getElementById('es-admin-workflow-duration-chart')); }");
            page.locator("#es-admin-workflow-duration-start").fill("2025-09-01");
            page.locator("#es-admin-workflow-duration-end").fill("2026-08-31");
            page.locator("#es-admin-workflow-duration-type").selectOption("system");
            page.locator("#es-admin-charts-period-apply").click();
            page.waitForFunction("() => window.previousChart.isDisposed() === true");
            assertThat(firstCardInOrder).hasAttribute("id", secondCardId);
            if (width >= 1200) {
                assertEquals(contentWidth, firstCell.boundingBox().width, 2);
                firstCell.locator(".es-card-resize").click();
                assertTrue(firstCell.boundingBox().width < contentWidth);
                assertThat(firstCell.locator(".es-card-resize .fi-rr-expand")).hasCount(1);
            }
            assertThat(page.locator("#es-admin-workflow-duration-chart canvas")).isVisible();
            assertThat(page.locator("#es-admin-workflow-metric-days")).isChecked();
            assertThat(page.locator("#es-admin-workflow-metric-hours")).not().isChecked();
            assertThat(page.locator("#es-id-signs-count canvas")).isVisible();
            assertThat(page.locator("#es-admin-status-chart canvas")).isVisible();
            assertThat(page.locator("#es-admin-archive-chart canvas")).isVisible();
            assertThat(page.locator("#es-admin-signatureLevel-chart canvas")).isVisible();
            assertThat(page.locator("input[name=startDate]")).hasCount(1);
            assertThat(page.locator("input[name=endDate]")).hasCount(1);
            assertTrue(queries.getFirst().contains("startDate=2025-09-01"));
            assertTrue(queries.getFirst().contains("endDate=2026-08-31"));
            assertTrue(queries.getFirst().contains("workflowType=system"));
            page.locator("#es-admin-workflow-duration-type").selectOption("code");
            page.locator("#es-admin-workflow-duration-apply").click();
            assertThat(page.locator("#es-admin-workflow-duration-empty")).isVisible();
            assertThat(page.locator("#es-admin-workflow-duration-chart")).hasCount(0);
            assertEquals(List.of(), errors);
            assertEquals(ambientLocale, LocaleContextHolder.getLocale());
        } finally {
            LocaleContextHolder.setLocaleContext(previousLocaleContext);
        }
    }

    private String fragment(boolean empty) {
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.setTemplateResolver(resolver);
        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("i18n/messages");
        messages.setFallbackToSystemLocale(false);
        messages.setDefaultEncoding("UTF-8");
        engine.setTemplateEngineMessageSource(messages);
        MockServletContext servlet = new MockServletContext();
        WebContext ctx = new WebContext(JakartaServletWebApplication.buildApplication(servlet)
                .buildExchange(new MockHttpServletRequest(servlet), new MockHttpServletResponse()), Locale.FRENCH);
        ctx.setVariable("startDate", LocalDate.of(2026, 9, 1));
        ctx.setVariable("endDate", LocalDate.of(2027, 8, 31));
        ctx.setVariable("workflowType", "all");
        ctx.setVariable("workflowDurationTotal", 27);
        String pie = "{\"legend\":{},\"series\":[{\"type\":\"pie\",\"data\":[{\"name\":\"Expiré\",\"value\":7}]}]}";
        ctx.setVariable("distributionCharts", Map.of("status", pie, "archive", pie, "signatureLevel", pie));
        ctx.setVariable("signsByYears", "{\"xAxis\":{\"type\":\"category\",\"data\":[\"2026\"]},\"yAxis\":{},\"series\":[{\"type\":\"bar\",\"name\":\"Documents\",\"data\":[27]}]}");
        WorkflowDurationChartProjectionDto duration = mock(WorkflowDurationChartProjectionDto.class);
        when(duration.getCircuit()).thenReturn("Circuit");
        when(duration.getTags()).thenReturn("Scolarité");
        when(duration.getDossiersReussis()).thenReturn(27L);
        when(duration.getDelaiMoyenHeures()).thenReturn(new java.math.BigDecimal("1.07"));
        when(duration.getDelaiMoyenJours()).thenReturn(new java.math.BigDecimal("0.04"));
        when(duration.getNbEtapesMin()).thenReturn(1L);
        when(duration.getNbEtapesMax()).thenReturn(3L);
        when(duration.getNbIntervenantsMin()).thenReturn(1L);
        when(duration.getNbIntervenantsMax()).thenReturn(4L);
        List<WorkflowDurationChartProjectionDto> rows = List.of(duration);
        if (empty) {
            rows = List.of();
        }
        LocaleContext previousLocaleContext = LocaleContextHolder.getLocaleContext();
        try {
            LocaleContextHolder.setLocale(ctx.getLocale());
            ctx.setVariable("workflowDurations", new ChartsService(null, null, null, messages, null).getWorkflowDurationChart(rows));
        } finally {
            LocaleContextHolder.setLocaleContext(previousLocaleContext);
        }
        ctx.setVariable("workflowDurationRows", rows);
        return engine.process("admin/charts", Set.of("chartsContent"), ctx);
    }

    private String resource(String path) throws Exception {
        try (java.io.InputStream stream = getClass().getClassLoader()
                .getResourceAsStream("static/vendor/" + path)) {
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
