package org.esupportail.esupsignature.web.template;

import com.microsoft.playwright.BrowserContext;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import com.microsoft.playwright.Browser;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ManageChartBrowserIT {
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
    @ValueSource(ints = {390, 1440})
    void chartOpensOutsideTheScrollableActionBar(int viewportWidth) throws Exception {
        Document template = Jsoup.parse(Files.readString(Path.of("src/main/resources/templates/user/manage/includes/signbooks-tools.html")));
        Element button = template.selectFirst("#es-manage-chart-toggle").clone();
        Document sharedPage = Jsoup.parse(Files.readString(Path.of("src/main/resources/templates/user/signbooks/list.html")));
        Element actionBar = sharedPage.selectFirst("#es-id-sign-buttons");
        assertTrue(actionBar.select("ul").stream().anyMatch(element ->
                element.attr("th:replace").contains("signbooks-tools :: tools")));
        Element modal = template.selectFirst("#es-manage-chart-detail").clone();
        String config = "{\"animation\":false,\"series\":[{\"type\":\"pie\",\"data\":[{\"name\":\"Pending\",\"value\":2},{\"name\":\"Completed\",\"value\":3}]}]}";
        button.selectFirst("#es-manage-chart").attr("data-chart-config", config);
        modal.selectFirst("#es-manage-chart-big").attr("data-chart-config", config);
        List<String> errors = new ArrayList<>();
        try (BrowserContext browserContext = browser.newContext()) {
            Page page = browserContext.newPage();
            page.setViewportSize(viewportWidth, 900);
            page.onPageError(errors::add);
            page.setContent("<!doctype html><html><head></head><body><div id='es-id-sign-buttons' style='width:68px;height:200px;overflow-y:auto'>"
                    + button.outerHtml() + "</div>" + modal.outerHtml() + "</body></html>");
            page.addStyleTag(new Page.AddStyleTagOptions().setContent(resource("bootstrap/dist/css/bootstrap.min.css")));
            page.addScriptTag(new Page.AddScriptTagOptions().setContent(resource("bootstrap/dist/js/bootstrap.bundle.min.js")));
            page.addScriptTag(new Page.AddScriptTagOptions().setContent(resource("echarts/dist/echarts.min.js")));
            page.addScriptTag(new Page.AddScriptTagOptions().setContent(Files.readString(Path.of("src/main/resources/static/js/modules/bootstrap/ManageDetailsBootstrap.js"))));
            assertThat(page.locator("#es-manage-chart-detail")).isHidden();
            page.locator("#es-manage-chart").click();
            assertThat(page.locator("#es-manage-chart-detail")).isVisible();
            page.waitForFunction("() => echarts.getInstanceByDom(document.getElementById('es-manage-chart-big'))?.getWidth() > 0");
            assertTrue(page.locator("#es-manage-chart-big").boundingBox().width > 200);
            page.locator("#es-manage-chart-detail .btn-close").click();
            assertThat(page.locator("#es-manage-chart-detail")).isHidden();
            page.locator("#es-manage-chart").click();
            assertThat(page.locator("#es-manage-chart-detail")).isVisible();
            assertEquals(List.of(), errors);
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {390, 1440})
    void adminChartsRenderAndResize(int viewportWidth) throws Exception {
        Element annual = Jsoup.parse(Files.readString(Path.of("src/main/resources/templates/admin/charts.html")))
                .selectFirst("#es-id-signs-count").clone();
        annual.attr("style", "width:100%;height:400px").attr("data-chart-config",
                "{\"xAxis\":{\"type\":\"category\",\"data\":[\"2025\"]},\"yAxis\":{},\"series\":[{\"type\":\"line\",\"data\":[3]},{\"type\":\"bar\",\"data\":[2]}]}");
        annual.attr("data-category-label", "Année").attr("data-export-filename", "activite.csv");
        Element export = Jsoup.parse(Files.readString(Path.of("src/main/resources/templates/admin/charts.html")))
                .selectFirst("#es-admin-signs-export").clone();
        Element duration = Jsoup.parse(Files.readString(Path.of("src/main/resources/templates/admin/charts.html")))
                .selectFirst("#es-admin-workflow-duration-chart").clone();
        duration.attr("data-chart-config", "{\"xAxis\":{\"type\":\"value\"},\"yAxis\":{\"type\":\"category\",\"data\":[\"Circuit\"]},\"tooltip\":{},\"series\":[{\"type\":\"bar\",\"data\":[{\"value\":1.07,\"dossiersReussis\":27,\"delaiMoyenJours\":0.04}]}]}");
        duration.attr("data-tags-label", "Tags");
        Element status = Jsoup.parse(Files.readString(Path.of("src/main/resources/templates/admin/workflows/update.html")))
                .selectFirst("#es-id-workflow-status-chart").clone();
        status.attr("data-chart-config", "{\"series\":[{\"type\":\"pie\",\"data\":[{\"value\":3,\"name\":\"Pending\"}]}]}");
        List<String> errors = new ArrayList<>();
        try (BrowserContext browserContext = browser.newContext()) {
            Page page = browserContext.newPage();
            page.setViewportSize(viewportWidth, 900);
            page.onPageError(errors::add);
            page.setContent("<!doctype html><html><body>" + export.outerHtml() + annual.outerHtml() + status.outerHtml() + duration.outerHtml() + "</body></html>");
            page.addScriptTag(new Page.AddScriptTagOptions().setContent(resource("echarts/dist/echarts.min.js")));
            page.addScriptTag(new Page.AddScriptTagOptions().setContent(Files.readString(Path.of("src/main/resources/static/js/modules/bootstrap/AdminChartsBootstrap.js"))));
            assertThat(page.locator("#es-id-signs-count canvas")).isVisible();
            com.microsoft.playwright.Download download = page.waitForDownload(() -> page.locator("#es-admin-signs-export").click());
            assertEquals("activite.csv", download.suggestedFilename());
            assertTrue(Files.readString(download.path()).contains("2025"));
            assertThat(page.locator("#es-id-workflow-status-chart canvas")).isVisible();
            assertThat(page.locator("#es-admin-workflow-duration-chart canvas")).isVisible();
            assertEquals("CircuitHeures : 1.07Tags : Scolarité", page.evaluate("""
                    () => {
                        const chart = echarts.getInstanceByDom(document.getElementById('es-admin-workflow-duration-chart'));
                        return chart.getOption().tooltip[0].formatter({name: 'Circuit', seriesName: 'Heures', value: 1.07,
                            data: {tags: 'Scolarité'}}).textContent;
                    }
                    """));
            page.setViewportSize(600, 900);
            page.waitForFunction("() => echarts.getInstanceByDom(document.getElementById('es-id-signs-count')).getWidth() === document.getElementById('es-id-signs-count').clientWidth");
            assertEquals(List.of(), errors);
        }
    }

    private String resource(String path) throws Exception {
        try (InputStream stream = getClass().getClassLoader().getResourceAsStream("static/vendor/" + path)) {
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
