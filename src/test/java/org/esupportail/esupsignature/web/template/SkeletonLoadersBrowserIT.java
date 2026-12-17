package org.esupportail.esupsignature.web.template;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.options.ReducedMotion;
import org.junit.jupiter.api.Test;
import org.thymeleaf.TemplateEngine;
import org.thymeleaf.context.Context;
import org.thymeleaf.templateresolver.FileTemplateResolver;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Set;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;

class SkeletonLoadersBrowserIT {
    private String fragment(String name, String id) {
        FileTemplateResolver fileTemplateResolver = new FileTemplateResolver();
        fileTemplateResolver.setPrefix("src/main/resources/templates/");
        fileTemplateResolver.setSuffix(".html");
        TemplateEngine templateEngine = new TemplateEngine();
        templateEngine.setTemplateResolver(fileTemplateResolver);
        Context context = new Context(Locale.FRENCH);
        context.setVariable("id", id);
        return templateEngine.process("fragments/widgets/skeleton", Set.of(name), context);
    }

    private String styles() throws Exception {
        return "<style>" + Files.readString(Path.of("target/classes/static/vendor/bootstrap/dist/css/bootstrap.min.css"))
                + Files.readString(Path.of("src/main/resources/static/css/layout.css"))
                + Files.readString(Path.of("src/main/resources/static/css/overrides.css")) + "</style>";
    }

    @Test
    void homeSearchShowsSkeletonWithoutHidingItsBackgroundOrChangingHeight() throws Exception {
        org.jsoup.nodes.Document template = org.jsoup.Jsoup.parse(Files.readString(Path.of("src/main/resources/templates/user/home/index.html")));
        org.jsoup.nodes.Element breadcrumb = template.getElementById("es-id-breadcrumb").clone().empty();
        org.jsoup.nodes.Element root = template.getElementById("es-id-home-search-root").clone().empty();
        org.jsoup.nodes.Element loader = template.getElementById("es-home-search-loader").clone().empty();
        loader.append(fragment("bar", "es-home-search-skeleton"));
        root.appendChild(loader);
        root.appendChild(template.getElementById("es-id-search-form").clone());
        breadcrumb.appendChild(root);
        try (Playwright playwright = Playwright.create(); Browser browser = playwright.chromium().launch()) {
            Page page = browser.newPage();
            page.setContent("<style>" + Files.readString(Path.of("src/main/resources/static/css/style.css"))
                    + "</style>" + styles() + "<body class='es-home-page home-loading'>" + breadcrumb.outerHtml() + "</body>");
            assertThat(page.locator("#es-id-breadcrumb")).isVisible();
            assertThat(page.locator("#es-home-search-skeleton")).isVisible();
            assertThat(page.locator("#es-id-search-form")).isHidden();
            String homeUi = Files.readString(Path.of("src/main/resources/static/js/modules/ui/HomeUi.js"));
            String setHomeLoadingState = homeUi.substring(homeUi.indexOf("    setHomeLoadingState(isLoading) {"),
                    homeUi.indexOf("    async initialize() {"));
            page.evaluate("window.home = {" + setHomeLoadingState + "}; home.setHomeLoadingState(false)");
            assertThat(page.locator("#es-home-search-loader")).isHidden();
            assertThat(page.locator("#es-id-search-form")).isVisible();
            assertThat(page.locator("#es-id-home-search-root")).hasAttribute("aria-busy", "false");
        }
    }

    @Test
    void tableSkeletonPreservesPaginationAndSupportsReducedMotion() throws Exception {
        try (Playwright playwright = Playwright.create(); Browser browser = playwright.chromium().launch()) {
            Page page = browser.newPage();
            page.setContent(styles() + """
                    <body class="signbooks-list-page signbooks-list-loading">
                    <main class="d-flex flex-column" style="height: 600px">
                    <div id="es-id-list-sign-request-table" aria-busy="true" class="position-relative flex-fill signbooks-table-loading-shell">
                    <div id="es-signbooks-initial-loader" class="position-absolute top-0 start-0 w-100 h-100 overflow-hidden">
                    """ + fragment("list", "es-signbooks-skeleton") + """
                    </div><table class="table"><thead><tr><th>Title</th></tr></thead>
                    <tbody><tr><td>Document</td></tr></tbody></table></div>
                    <div id="es-id-signbooks-pagination">1 / 2</div></main></body>
                    """);
            assertThat(page.locator("table")).isHidden();
            assertThat(page.locator("#es-signbooks-skeleton")).isVisible();
            assertThat(page.locator(".placeholder")).hasCount(15);
            assertEquals("true", page.locator(".es-skeleton").getAttribute("aria-hidden"));
            assertEquals("placeholder-glow", page.locator(".placeholder").first()
                    .evaluate("element => getComputedStyle(element).animationName"));

            page.locator("th").evaluate("element => element.style.height = '90px'");
            String listSignBooksUi = Files.readString(Path.of("src/main/resources/static/js/modules/ui/signbooks/ListSignBooksUi.js"));
            String finishInitialLoading = listSignBooksUi.substring(listSignBooksUi.indexOf("    finishInitialLoading() {"),
                    listSignBooksUi.indexOf("    initListeners() {"));
            page.evaluate("window.listUi = {initialLoadPending: true, listSignRequestTable: document.getElementById('es-id-list-sign-request-table'),"
                    + finishInitialLoading + "}; window.listUi.finishInitialLoading()");
            assertEquals("false", page.locator("#es-id-list-sign-request-table").getAttribute("aria-busy"));
            assertThat(page.locator("table")).isVisible();
            assertThat(page.locator("#es-signbooks-initial-loader")).isHidden();
            page.emulateMedia(new Page.EmulateMediaOptions().setReducedMotion(ReducedMotion.REDUCE));
            assertEquals("none", page.locator(".placeholder").first()
                    .evaluate("element => getComputedStyle(element).animationName"));
        }
    }

    @Test
    void homeAndBothTabBarsShareRoundedSkeletons() throws Exception {
        try (Playwright playwright = Playwright.create(); Browser browser = playwright.chromium().launch()) {
            Page page = browser.newPage();
            page.setContent(styles() + fragment("list", "es-id-alert-home-signrequests-loading")
                    + "<ul id='ws-tabs' class='es-signrequest-workspace-header es-tabs-loading' style='height:60px'>"
                    + fragment("tabs", "es-ws-tabs-skeleton") + "<li class='file-tab' data-es-tab-index='0' style='width:100px'>Document</li><li class='file-tab' data-es-tab-index='1' style='width:100px'>Document</li></ul>"
                    + "<ul id='ws-tabs-mobile' class='es-signrequest-workspace-header es-tabs-calculating' style='height:60px'>"
                    + fragment("tabs", "es-ws-tabs-mobile-skeleton") + "<li class='file-tab' data-es-tab-index='0' style='width:100px'>Document</li><li class='file-tab' data-es-tab-index='1' style='width:100px'>Document</li></ul>");
            assertThat(page.locator("#es-id-alert-home-signrequests-loading")).isVisible();
            String controller = Files.readString(Path.of("src/main/resources/static/js/modules/ui/signrequests/SignWorkspaceController.js"));
            String autocollapseTabs = controller.substring(controller.indexOf("    autocollapseTabs(tabs) {"),
                    controller.indexOf("    getBrowserZoom() {"));
            page.evaluate("window.workspace = {" + autocollapseTabs + "}");
            for (String id : new String[]{"ws-tabs", "ws-tabs-mobile"}) {
                String skeletonSelector = "#es-" + id + "-skeleton";
                assertThat(page.locator(skeletonSelector)).isVisible();
                assertThat(page.locator(skeletonSelector + " .placeholder")).hasCount(1);
                    assertThat(page.locator("#" + id + " > li:not(.es-skeleton-tabs)").first()).isHidden();
                page.locator("#" + id).evaluate("tabs => window.workspace.autocollapseTabs(tabs)");
                assertEquals("false", page.locator("#" + id).getAttribute("aria-busy"));
                assertThat(page.locator("#" + id + " > .file-tab:not(.es-tab-overflow-hidden)")).hasCount(2);
                assertThat(page.locator("#es-" + id + "-skeleton")).isHidden();
                assertThat(page.locator("#" + id + " > li:not(.es-skeleton-tabs)").first()).isVisible();
            }
            assertEquals(0, page.locator("[id]").evaluateAll("elements => elements.length - new Set(elements.map(element => element.id)).size"));
        }
    }
}
