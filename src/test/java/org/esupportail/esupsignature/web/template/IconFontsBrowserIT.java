package org.esupportail.esupsignature.web.template;

import org.esupportail.esupsignature.playwright.PlaywrightTestSupport;
import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.Route;
import com.microsoft.playwright.options.WaitUntilState;
import org.jsoup.Jsoup;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletContext;
import org.thymeleaf.TemplateEngine;
import org.thymeleaf.context.WebContext;
import org.thymeleaf.templateresolver.FileTemplateResolver;
import org.thymeleaf.web.servlet.JakartaServletWebApplication;

import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class IconFontsBrowserIT {
    private String resources(boolean solid) {
        return resources("icons", solid);
    }

    private String resources(String template, boolean solid) {
        FileTemplateResolver resolver = new FileTemplateResolver();
        resolver.setPrefix("src/main/resources/templates/");
        resolver.setSuffix(".html");
        TemplateEngine engine = new TemplateEngine();
        engine.setTemplateResolver(resolver);
        MockServletContext servlet = new MockServletContext();
        MockHttpServletRequest request = new MockHttpServletRequest(servlet, "GET", "/");
        WebContext context = new WebContext(JakartaServletWebApplication.buildApplication(servlet)
                .buildExchange(request, new MockHttpServletResponse()));
        context.setVariable("versionApp", "test");
        context.setVariable("resourceVersion", PlaywrightTestSupport.resourceVersion());
        context.setVariable("solid", solid);
        return engine.process("fragments/layout/" + template, Set.of("resources"), context);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void onlyCommonIconsArePreloadedAndAllFamiliesLoadWithSameOriginCsp(boolean solid) throws Exception {
        String links = resources(solid);
        int expected = 2;
        if (solid) {
            expected = 3;
        }
        assertEquals(2, Jsoup.parse(links).select("link[rel=preload][as=font][type=font/woff2][crossorigin=anonymous]").size());
        String body = "<i class='fi fi-tr-paper-plane-launch'></i><i class='fi fi-rr-home'></i>";
        if (solid) {
            body += "<i class='fi fi-sr-home'></i>";
        }
        assertFontLoading(links, expected, body, "uicons-thin-rounded", ".fi-tr-paper-plane-launch", true);
    }

    @Test
    void lexendWeightsLoadOnDemandWithSameOriginCsp() throws Exception {
        String links = resources("fonts", false);
        assertEquals(0, Jsoup.parse(links).select("link[rel=preload]").size());
        StringBuilder body = new StringBuilder();
        for (int weight : new int[]{400, 500, 600, 700}) {
            body.append("<span class='sample' style='font-family:Lexend; font-weight:")
                    .append(weight).append("'>Lexend</span>");
        }
        assertFontLoading(links, 4, body.toString(), "Lexend", ".sample", false);
    }

    @Test
    void lexendRegularLoadsWithoutRequestingUnusedWeights() throws Exception {
        String links = resources("fonts", false)
                + "<link rel='stylesheet' href='/css/app.css'>";
        assertFontLoading(links, 1, "<span class='sample'>Lexend</span>",
                "Lexend", ".sample", false);
    }

    @Test
    void onlyCommonIconsRemainPreloadedInEveryPageHead() throws Exception {
        for (String name : List.of("head", "head-full", "head-lite")) {
            String template = Files.readString(Path.of("src/main/resources/templates/fragments/layout/" + name + ".html"));
            int icons = template.indexOf("fragments/layout/icons :: resources");
            int fonts = template.indexOf("fragments/layout/fonts :: resources");
            assertTrue(icons >= 0 && fonts > icons, name);
        }
        String links = resources(false) + resources("fonts", false);
        assertEquals(2, Jsoup.parse(links).select("link[rel=preload][as=font][crossorigin=anonymous]").size());
        StringBuilder body = new StringBuilder("<i class='fi fi-tr-paper-plane-launch'></i><i class='fi fi-rr-home'></i>");
        for (int weight : new int[]{400, 500, 600, 700}) {
            body.append("<span style='font-family:Lexend; font-weight:")
                    .append(weight).append("'>Lexend</span>");
        }
        assertFontLoading(links, 6, body.toString(), "uicons-thin-rounded", ".fi-tr-paper-plane-launch", true);
    }

    private void assertFontLoading(String links, int expected, String body, String family, String selector, boolean pseudo) throws Exception {
        String html = "<html><head><meta http-equiv='Content-Security-Policy' content=\"default-src 'self'; style-src 'self' 'unsafe-inline'; font-src 'self'\">"
                + links + "</head><body>" + body;
        html += "</body></html>";
        String fixture = html;
        List<Route> fonts = new ArrayList<>();
        Map<String, Integer> requests = new HashMap<>();
        List<String> errors = new ArrayList<>();
        try (Playwright playwright = Playwright.create(); Browser browser = playwright.chromium().launch();
             BrowserContext browserContext = browser.newContext()) {
            Page page = browserContext.newPage();
            page.onConsoleMessage(message -> {
                if (message.type().equals("error")) {
                    errors.add(message.text());
                }
            });
            page.route("http://signature.test/**", route -> {
                String path = URI.create(route.request().url()).getPath();
                try {
                    if (path.equals("/")) {
                        route.fulfill(new Route.FulfillOptions().setContentType("text/html").setBody(fixture));
                    } else if ((path.endsWith(".woff2") || path.endsWith(".ttf"))) {
                        requests.merge(path, 1, Integer::sum);
                        fonts.add(route);
                    } else {
                        Path file = Path.of("src/main/resources/static" + path);
                        if (path.startsWith("/vendor/")) {
                            file = Path.of("target/classes/static" + path);
                        }
                        route.fulfill(new Route.FulfillOptions().setContentType("text/css").setBodyBytes(Files.readAllBytes(file)));
                    }
                } catch (Exception exception) {
                    throw new IllegalStateException(path, exception);
                }
            });
            page.navigate("http://signature.test/", new Page.NavigateOptions().setWaitUntil(WaitUntilState.DOMCONTENTLOADED));
            page.waitForFunction("expected => Array.from(document.fonts).filter(font => font.status === 'loading' && font.display === 'block').length === expected", expected);
            assertEquals(expected, page.evaluate("() => Array.from(document.fonts).filter(font => font.status === 'loading' && font.display === 'block').length"));
            page.waitForCondition(() -> fonts.size() == expected);
            for (Route route : fonts) {
                String path = URI.create(route.request().url()).getPath();
                String contentType = "font/woff2";
                if (path.endsWith(".ttf")) {
                    contentType = "font/ttf";
                }
                route.fulfill(new Route.FulfillOptions().setContentType(contentType)
                        .setBodyBytes(Files.readAllBytes(Path.of("target/classes/static" + path))));
            }
            page.evaluate("() => document.fonts.ready");
            assertEquals(expected, requests.size());
            assertTrue(requests.values().stream().allMatch(count -> count == 1));
            assertEquals(true, page.evaluate("family => document.fonts.check('16px ' + family)", family));
            String expression = "element => getComputedStyle(element).fontFamily";
            if (pseudo) {
                expression = "element => getComputedStyle(element, '::before').fontFamily";
            }
            assertEquals(family, page.locator(selector).first().evaluate(expression).toString()
                    .split(",")[0].replace("\"", "").trim());
            assertEquals(List.of(), errors);
        }
    }
}
