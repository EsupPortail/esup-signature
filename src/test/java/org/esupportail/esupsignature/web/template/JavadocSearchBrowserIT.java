package org.esupportail.esupsignature.web.template;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.Route;
import com.microsoft.playwright.options.WaitUntilState;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.condition.EnabledOnJre;
import org.junit.jupiter.api.condition.JRE;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JavadocSearchBrowserIT {
    private static final Path DOCS = Path.of("docs").toAbsolutePath();
    private static final String SERVICE = "org/esupportail/esupsignature/service/SignRequestService.html";
    private static Playwright playwright;
    private static Browser browser;
    private Page page;
    private Path documentation = DOCS;
    private final List<String> errors = new ArrayList<>();
    private final List<String> jqueryRequests = new ArrayList<>();

    @BeforeAll
    static void startBrowser() {
        playwright = Playwright.create();
        browser = playwright.chromium().launch(new BrowserType.LaunchOptions().setHeadless(true));
    }

    @AfterAll
    static void stopBrowser() {
        browser.close();
        playwright.close();
    }

    @BeforeEach
    void openBrowser() {
        page = browser.newPage();
        page.onPageError(errors::add);
        page.onRequest(request -> {
            if (request.url().toLowerCase(java.util.Locale.ROOT).contains("jquery")) jqueryRequests.add(request.url());
        });
        page.route("http://javadoc.test/**", this::serve);
    }

    @AfterEach
    void closeBrowser() {
        try {
            assertEquals(true, page.evaluate("() => window.$ === undefined && window.jQuery === undefined"));
            assertEquals(List.of(), errors);
            assertEquals(List.of(), jqueryRequests);
        } finally {
            page.context().close();
        }
    }

    private void serve(Route route) {
        try {
            String path = URI.create(route.request().url()).getPath();
            if (path.equals("/")) path = "/index.html";
            Path file = documentation.resolve(path.substring(1)).normalize();
            assertTrue(file.startsWith(documentation));
            assertTrue(Files.isRegularFile(file), file.toString());
            String type = "text/html; charset=utf-8";
            if (path.endsWith(".js")) type = "text/javascript; charset=utf-8";
            else if (path.endsWith(".css")) type = "text/css; charset=utf-8";
            else if (path.endsWith(".svg")) type = "image/svg+xml";
            else if (path.endsWith(".woff")) type = "font/woff";
            else if (path.endsWith(".woff2")) type = "font/woff2";
            route.fulfill(new Route.FulfillOptions().setContentType(type).setBodyBytes(Files.readAllBytes(file)));
        } catch (java.io.IOException exception) {
            throw new IllegalStateException(exception);
        }
    }

    @Test
    void everyGeneratedPageHasNativeAssetsAndNoRemovedResourceReferences() throws Exception {
        int pages = 0;
        try (Stream<Path> paths = Files.walk(DOCS)) {
            for (Path file : paths.filter(path -> path.toString().endsWith(".html")).toList()) {
                String html = Files.readString(file);
                assertFalse(html.toLowerCase(java.util.Locale.ROOT).contains("jquery"), file.toString());
                for (Element asset : Jsoup.parse(html).select("script[src], link[rel=stylesheet]")) {
                    String url = asset.attr("src");
                    if (url.isEmpty()) url = asset.attr("href");
                    if (url.startsWith("https:") || url.startsWith("http:")) continue;
                    assertTrue(Files.isRegularFile(file.getParent().resolve(url)), file + " -> " + url);
                }
                pages++;
            }
        }
        assertTrue(pages > 1400);
        assertFalse(Files.readString(DOCS.resolve("resource-files/stylesheet.css")).contains(".ui-menu-item-wrapper"));
        for (String name : List.of("search.js", "search-page.js", "search-native.css")) {
            String folder = "script-files";
            if (name.endsWith(".css")) folder = "resource-files";
            assertEquals(Files.readString(Path.of("src/main/javadoc", name)), Files.readString(DOCS.resolve(folder).resolve(name)));
        }
        for (String name : List.of("script-files/jquery-3.7.1.min.js", "script-files/jquery-ui.min.js",
                "resource-files/jquery-ui.min.css", "legal/jquery.md", "legal/jqueryUI.md")) {
            assertFalse(Files.exists(DOCS.resolve(name)));
        }
    }

    @Test
    @EnabledOnJre(JRE.JAVA_25)
    void freshJdkGenerationKeepsModuleAndTagSearchAfterNativePreparation(@TempDir Path temporary) throws Exception {
        Path source = temporary.resolve("sources");
        for (String module : List.of("esup.docs.one", "esup.docs.two")) {
            String packageName = "example.one";
            if (module.endsWith("two")) packageName = "example.two";
            Path directory = source.resolve(module).resolve(packageName.replace('.', '/'));
            Files.createDirectories(directory);
            Files.writeString(source.resolve(module).resolve("module-info.java"), "module " + module + " { exports " + packageName + "; }");
            Files.writeString(directory.resolve("SignatureExample.java"), "package " + packageName
                    + "; /** {@index fixture-token} */ public class SignatureExample { public void sign() {} }");
        }
        documentation = temporary.resolve("apidocs");
        Path log = temporary.resolve("generation.log");
        Process generation = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "javadoc").toString(),
                "-quiet", "-Xdoclint:none", "--module-source-path", source.toString(), "--module", "esup.docs.one,esup.docs.two",
                "-d", documentation.toString()).redirectErrorStream(true).redirectOutput(log.toFile()).start();
        assertTrue(generation.waitFor(60, java.util.concurrent.TimeUnit.SECONDS));
        assertEquals(0, generation.exitValue(), Files.readString(log));
        Process preparation = new ProcessBuilder("python3", "src/main/javadoc/prepare.py", documentation.toString())
                .redirectErrorStream(true).redirectOutput(log.toFile()).start();
        assertTrue(preparation.waitFor(30, java.util.concurrent.TimeUnit.SECONDS));
        assertEquals(0, preparation.exitValue(), Files.readString(log));
        assertFalse(Files.readString(documentation.resolve("resource-files/stylesheet.css")).contains(".ui-menu-item-wrapper"));
        page.navigate("http://javadoc.test/index.html");
        page.waitForFunction("() => Boolean(indexFilesLoaded())");
        assertEquals(true, page.evaluate("""
                () => new Promise(resolve => doSearch({term: 'SignatureExample', module: 'esup.docs.one'}, items => {
                    resolve(items.length >= 2 && items.every(item => getURL(item.indexItem, item.category).startsWith('esup.docs.one/')));
                }))
                """));
        page.navigate("http://javadoc.test/search.html?q=fixture-token");
        assertThat(page.locator(".search-result-link")).hasCount(2);
        page.locator(".search-result-link").first().click();
        page.waitForURL("**/SignatureExample.html#fixture-token");
        assertThat(page.locator("#fixture-token")).isVisible();
    }

    @ParameterizedTest
    @ValueSource(ints = {390, 1400})
    void suggestionsKeepRankingHighlightKeyboardAndNestedClassNavigation(int width) {
        page.setViewportSize(width, 900);
        page.navigate("http://javadoc.test/index.html");
        Locator input = page.locator("#search-input");
        assertThat(input).isEnabled();
        page.waitForFunction("() => Boolean(indexFilesLoaded())");
        input.fill("SignRequestService");
        Locator menu = page.locator("#es-doc-search-results");
        assertThat(menu).isVisible();
        assertThat(menu.locator("a[href$='" + SERVICE + "']")).isVisible();
        assertEquals("SignRequestService", String.join("", menu.locator("a[href$='" + SERVICE + "'] .result-highlight").allTextContents()));
        assertThat(menu.locator("[aria-selected=true]")).hasCSS("background-color", "rgb(248, 152, 29)");
        assertEquals(true, menu.evaluate("e => {const r=e.getBoundingClientRect(); return r.left >= 0 && r.right <= innerWidth;}"));
        String first = input.getAttribute("aria-activedescendant");
        input.press("ArrowDown");
        assertFalse(first.equals(input.getAttribute("aria-activedescendant")));
        input.press("ArrowUp");
        assertEquals(first, input.getAttribute("aria-activedescendant"));
        input.press("Enter");
        page.waitForURL("**/" + SERVICE);
        assertThat(page.locator("h1.title")).containsText("SignRequestService");
        page.locator("#search-input").fill("OtpService");
        assertThat(page.locator("#es-doc-search-results .result-item").first()).isVisible();
        String nested = page.locator("#es-doc-search-results .result-item a").first().getAttribute("href");
        assertTrue(nested.startsWith("../../../../"));
        page.locator("#reset-search").click();
        assertThat(page.locator("#search-input")).isEmpty();
        assertThat(page.locator("#es-doc-search-results")).isHidden();
        page.locator("#search-input").fill("OtpService");
        page.locator("#es-doc-search-results .result-item a").first().click();
        page.waitForURL("**/OtpService.html");
        if (width == 390) page.locator("#navbar-toggle-button").click();
        page.locator("#navbar-top-firstrow a").filter(new Locator.FilterOptions().setHasText("Overview")).click();
        page.waitForURL("**/index.html");
    }

    @Test
    void searchPageKeepsCategoryTabsKeyboardLinksAndDirectQueryState() {
        page.navigate("http://javadoc.test/search.html?q=SignRequest&c=members");
        Locator input = page.locator("#page-search-input");
        assertThat(input).hasValue("SignRequest");
        Locator members = page.locator("#result-tab-members");
        assertThat(members).hasClass("page-search-header active-table-tab");
        assertThat(page.locator(".search-result-link").first()).isVisible();
        members.focus();
        members.press("ArrowLeft");
        assertThat(page.locator("#result-tab-types")).isFocused();
        assertTrue(page.url().contains("c=types"));
        page.keyboard().press("ArrowDown");
        Locator selected = page.locator(".search-result-link.selected");
        assertThat(selected).isFocused();
        String target = selected.getAttribute("href");
        page.keyboard().press("Enter");
        page.waitForURL("http://javadoc.test/" + target);
    }

    @Test
    void packageResultsKeepPackageTreeAndSearchShortcutNavigation() {
        page.navigate("http://javadoc.test/search.html?q=org.esupportail.esupsignature.service&c=packages");
        assertThat(page.locator("#es-doc-search-table-packages")).isVisible();
        assertThat(page.locator("#result-tab-packages")).hasCount(0);
        page.locator(".search-result-link[href='org/esupportail/esupsignature/service/package-summary.html']").click();
        page.waitForURL("**/service/package-summary.html");
        page.locator("#navbar-top-firstrow a").filter(new Locator.FilterOptions().setHasText("Tree")).click();
        page.waitForURL("**/service/package-tree.html");
        page.keyboard().press("/");
        assertThat(page.locator("#search-input")).isFocused();
        assertThat(page.locator("#search-input")).isEmpty();
    }

    @Test
    void emptySearchEscapingResetUrlTemplateAndFirstResultRedirectWork() {
        page.navigate("http://javadoc.test/search.html?q=notfound%26other%3Dvalue");
        assertThat(page.locator("#page-search-input")).hasValue("notfound&other=value");
        assertThat(page.locator("#page-search-notify")).hasText("No results found");
        assertEquals("notfound&other=value", page.evaluate("new URLSearchParams(location.search).get('q')"));
        page.locator("#page-search-reset").click();
        assertThat(page.locator("#page-search-notify")).hasText("Enter a search term");
        assertThat(page.locator("#result-section")).isHidden();
        assertEquals("http://javadoc.test/search.html", page.url());
        page.locator("#page-search-expand").click();
        page.locator("#search-redirect").check();
        assertThat(page.locator("#page-search-link")).hasText("http://javadoc.test/search.html?q=%s&r=1");
        page.navigate("http://javadoc.test/search.html?q=SignRequestService&r=1");
        page.waitForURL("**/" + SERVICE);
    }

    @Test
    void documentationAlsoSearchesAndNavigatesDirectlyFromLocalFiles() {
        page.navigate(DOCS.resolve("search.html").toUri() + "?q=SignRequestService");
        Locator result = page.locator(".search-result-link[href='" + SERVICE + "']");
        assertThat(result).isVisible();
        result.click();
        page.waitForURL(DOCS.resolve(SERVICE).toUri().toString());
        assertThat(page.locator("h1.title")).containsText("SignRequestService");
    }

    @Test
    void loadingIndexesRefreshesTheCurrentSuggestionWithoutStaleResults() throws Exception {
        AtomicReference<Route> pending = new AtomicReference<>();
        page.route("**/type-search-index.js", pending::set);
        page.navigate("http://javadoc.test/index.html", new Page.NavigateOptions().setWaitUntil(WaitUntilState.DOMCONTENTLOADED));
        page.waitForCondition(() -> pending.get() != null);
        page.locator("#search-input").fill("SignRequestService");
        assertThat(page.locator("#es-doc-search-results")).containsText("Loading search index...");
        pending.get().fulfill(new Route.FulfillOptions().setContentType("text/javascript").setBody(Files.readString(DOCS.resolve("type-search-index.js"))));
        assertThat(page.locator("#es-doc-search-results a[href$='" + SERVICE + "']")).isVisible();
        page.locator("#search-input").fill("NoSuchTypeUniqueToken");
        assertThat(page.locator("#es-doc-search-results")).containsText("No results found");
        page.locator("#search-input").press("Escape");
        assertThat(page.locator("#es-doc-search-results")).isHidden();
    }
}
