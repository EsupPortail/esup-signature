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
import static org.junit.jupiter.api.Assertions.assertTrue;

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

    private void assertSubtleGraySkeleton(Page page, String selector) {
        assertEquals("0.5", page.locator(selector + " .es-skeleton")
                .evaluate("element => getComputedStyle(element).opacity"));
        assertTrue((Boolean) page.locator(selector + " .placeholder").first().evaluate("""
                element => {
                    const style = getComputedStyle(element);
                    const secondary = getComputedStyle(document.documentElement).getPropertyValue('--bs-secondary-rgb');
                    const expected = 'rgb(' + secondary.trim().split(',').map(value => value.trim()).join(', ') + ')';
                    return style.backgroundColor === expected && style.animationDuration === '3s'
                        && parseFloat(style.borderRadius) > 0;
                }
                """));
        // Bootstrap's glow ranges from .2 to .5; the shared .5 opacity softens it to .1–.25.
        for (int time : new int[]{0, 1500}) {
            double opacity = ((Number) page.locator(selector + " .placeholder").first().evaluate("""
                    (element, time) => {
                        const animation = element.getAnimations()[0];
                        animation.pause();
                        animation.currentTime = time;
                        return parseFloat(getComputedStyle(element).opacity)
                            * parseFloat(getComputedStyle(element.closest('.es-skeleton')).opacity);
                    }
                    """, time)).doubleValue();
            assertTrue(opacity >= 0.1 && opacity <= 0.25);
        }
    }

    private void assertCompactCenteredSkeleton(Page page, String selector) {
        com.microsoft.playwright.options.BoundingBox container = page.locator(selector + " .es-skeleton").boundingBox();
        com.microsoft.playwright.options.BoundingBox placeholder = page.locator(selector + " .placeholder").boundingBox();
        double rootFontSize = ((Number) page.evaluate("parseFloat(getComputedStyle(document.documentElement).fontSize)")).doubleValue();
        assertEquals(rootFontSize, placeholder.height, 0.1);
        assertEquals(container.y + container.height / 2, placeholder.y + placeholder.height / 2, 1);
    }

    @Test
    void allSkeletonsHaveTheSameThicknessRegardlessOfContainerFontSize() throws Exception {
        StringBuilder fixture = new StringBuilder(styles());
        for (String name : new String[]{"list", "bar", "userSelect", "tabs"}) {
            for (int size : new int[]{10, 14, 24, 32}) {
                fixture.append("<div id='es-context-").append(name).append(size)
                        .append("' class='position-relative' style='height:400px;font-size:")
                        .append(size).append("px'>");
                if (name.equals("tabs")) {
                    fixture.append("<ul>");
                }
                fixture.append(fragment(name, "es-uniform-" + name + size));
                if (name.equals("tabs")) {
                    fixture.append("</ul>");
                }
                fixture.append("</div>");
            }
        }
        try (Playwright playwright = Playwright.create(); Browser browser = playwright.chromium().launch()) {
            Page page = browser.newPage();
            page.setContent(fixture.toString());
            page.locator(".es-user-select-skeleton").evaluateAll("elements => elements.forEach(element => element.style.display = 'block')");
            assertThat(page.locator(".placeholder")).hasCount(72);
            for (int rootSize : new int[]{16, 20}) {
                page.evaluate("size => document.documentElement.style.fontSize = size + 'px'", rootSize);
                for (com.microsoft.playwright.Locator placeholder : page.locator(".placeholder").all()) {
                    assertEquals(rootSize, placeholder.boundingBox().height, 0.1);
                }
            }
        }
    }

    @Test
    void compactBarsStayCenteredInFilterCardsAndUserSelects() throws Exception {
        try (Playwright playwright = Playwright.create(); Browser browser = playwright.chromium().launch()) {
            Page page = browser.newPage();
            page.setContent(styles() + "<div id='es-forms-filter-card' class='p-2 border rounded' style='height:56px'>"
                    + fragment("bar", "es-filter-skeleton") + "</div>"
                    + "<div id='es-user-select-loading' class='position-relative' style='height:38px'>"
                    + fragment("userSelect", "es-user-skeleton") + "</div>");
            page.locator("#es-user-skeleton").evaluate("element => element.style.display = 'block'");
            assertCompactCenteredSkeleton(page, "#es-filter-skeleton");
            assertCompactCenteredSkeleton(page, "#es-user-skeleton");
        }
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
            assertSubtleGraySkeleton(page, "#es-home-search-skeleton");
            assertCompactCenteredSkeleton(page, "#es-home-search-skeleton");
            double height = page.locator("#es-id-breadcrumb").boundingBox().height;
            String homeUi = Files.readString(Path.of("src/main/resources/static/js/modules/ui/HomeUi.js"));
            String setHomeLoadingState = homeUi.substring(homeUi.indexOf("    setHomeLoadingState(isLoading) {"),
                    homeUi.indexOf("    async initialize() {"));
            page.evaluate("window.home = {" + setHomeLoadingState + "}; home.setHomeLoadingState(false)");
            assertThat(page.locator("#es-home-search-loader")).isHidden();
            assertThat(page.locator("#es-id-search-form")).isVisible();
            assertThat(page.locator("#es-id-home-search-root")).hasAttribute("aria-busy", "false");
            assertEquals(height, page.locator("#es-id-breadcrumb").boundingBox().height, 1);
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
            assertTrue((Boolean) page.locator(".placeholder").first()
                    .evaluate("element => parseFloat(getComputedStyle(element).borderRadius) > 0"));
            assertSubtleGraySkeleton(page, "#es-signbooks-skeleton");
            double paginationY = page.locator("#es-id-signbooks-pagination").boundingBox().y;
            page.locator("th").evaluate("element => element.style.height = '90px'");
            String listSignBooksUi = Files.readString(Path.of("src/main/resources/static/js/modules/ui/signbooks/ListSignBooksUi.js"));
            String finishInitialLoading = listSignBooksUi.substring(listSignBooksUi.indexOf("    finishInitialLoading() {"),
                    listSignBooksUi.indexOf("    initListeners() {"));
            page.evaluate("window.listUi = {initialLoadPending: true, listSignRequestTable: document.getElementById('es-id-list-sign-request-table'),"
                    + finishInitialLoading + "}; window.listUi.finishInitialLoading()");
            assertEquals("false", page.locator("#es-id-list-sign-request-table").getAttribute("aria-busy"));
            assertThat(page.locator("table")).isVisible();
            assertThat(page.locator("#es-signbooks-initial-loader")).isHidden();
            assertEquals(paginationY, page.locator("#es-id-signbooks-pagination").boundingBox().y);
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
            assertSubtleGraySkeleton(page, "#es-id-alert-home-signrequests-loading");
            String controller = Files.readString(Path.of("src/main/resources/static/js/modules/ui/signrequests/SignWorkspaceController.js"));
            String autocollapseTabs = controller.substring(controller.indexOf("    autocollapseTabs(tabs) {"),
                    controller.indexOf("    getBrowserZoom() {"));
            page.evaluate("window.workspace = {" + autocollapseTabs + "}");
            for (String id : new String[]{"ws-tabs", "ws-tabs-mobile"}) {
                String skeletonSelector = "#es-" + id + "-skeleton";
                assertThat(page.locator(skeletonSelector)).isVisible();
                assertThat(page.locator(skeletonSelector + " .placeholder")).hasCount(1);
                assertSubtleGraySkeleton(page, skeletonSelector);
                assertEquals(page.locator(skeletonSelector + " .es-skeleton").boundingBox().width,
                        page.locator(skeletonSelector + " .placeholder").boundingBox().width, 1.0);
                assertCompactCenteredSkeleton(page, skeletonSelector);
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
