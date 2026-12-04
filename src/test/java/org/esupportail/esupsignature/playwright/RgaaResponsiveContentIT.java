package org.esupportail.esupsignature.playwright;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import com.microsoft.playwright.Browser;
import com.microsoft.playwright.FileChooser;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.Route;
import com.microsoft.playwright.options.BoundingBox;
import com.microsoft.playwright.options.FilePayload;
import org.esupportail.esupsignature.dto.page.user.signrequest.ShowSignRequestDto;
import org.esupportail.esupsignature.dto.page.user.signrequest.SignRequestFullDto;
import org.esupportail.esupsignature.dto.page.user.signrequest.SignRequestMessagesDto;
import org.esupportail.esupsignature.entity.User;
import org.esupportail.esupsignature.entity.enums.SignRequestStatus;
import org.esupportail.esupsignature.entity.enums.UserType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletContext;
import org.thymeleaf.context.Context;
import org.thymeleaf.context.WebContext;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;
import org.thymeleaf.web.servlet.JakartaServletWebApplication;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class RgaaResponsiveContentIT {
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

    private static Playwright playwright;
    private static Browser browser;
    private Page page;
    private SpringTemplateEngine engine;
    private final ResourceBundleMessageSource messages = new ResourceBundleMessageSource();

    @BeforeEach
    void setup() {
        messages.setBasename("i18n/messages");
        messages.setDefaultEncoding("UTF-8");
        messages.setFallbackToSystemLocale(false);
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        resolver.setCharacterEncoding("UTF-8");
        engine = new SpringTemplateEngine();
        engine.setTemplateResolver(resolver);
        engine.setTemplateEngineMessageSource(messages);
        page = browser.newPage();
    }

    @AfterEach
    void cleanup() {
        if (page != null) page.context().close();
    }

    @ParameterizedTest
    @ValueSource(ints = {320, 390, 1920})
    void settingsBreadcrumbKeepsItsFullLabelAvailableAtDoubleTextSize(int width) throws Exception {
        User user = new User();
        user.setUserType(UserType.ldap);
        user.setFirstname("Test");
        user.setName("User");
        Context context = new Context(Locale.FRENCH);
        context.setVariable("user", user);
        context.setVariable("authUser", user);
        String breadcrumb = engine.process("fragments/layout/page-user-settings", Set.of("#es-id-breadcrumb"), context);
        open(breadcrumb, "user-settings-page", width);
        for (String mode : List.of("normal", "spacing", "zoom")) {
            if (mode.equals("spacing")) {
                page.addStyleTag(new Page.AddStyleTagOptions().setContent(
                        "* {line-height:1.5!important;letter-spacing:.12em!important;word-spacing:.16em!important}"));
            } else if (mode.equals("zoom")) {
                open(breadcrumb, "user-settings-page", width);
                enlargeText();
            }
            String label = messages.getMessage("common.label.settings", null, Locale.FRENCH);
            assertThat(page.locator("#es-id-user-settings-breadcrumb-title").textContent()).isEqualTo(label);
            assertThat(page.locator("#es-id-user-settings-breadcrumb-title").locator("..").getAttribute("title")).isEqualTo(label);
            assertThat(page.locator("#es-id-user-settings-breadcrumb-title").evaluate(
                    "element => getComputedStyle(element).textOverflow")).isEqualTo("ellipsis");
            assertThat(page.locator("#es-id-user-settings-breadcrumb-title").evaluate(
                    "element => element.scrollHeight <= element.clientHeight + 1")).isEqualTo(true);
            BoundingBox bounds = page.locator("#es-id-user-settings-breadcrumb-title").boundingBox();
            assertThat(bounds.x).isGreaterThanOrEqualTo(0);
            assertThat(bounds.x + bounds.width).isLessThanOrEqualTo(width);
            screenshot("settings-" + width + "-" + mode);
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {320, 390})
    void nativeFileControlsStillOpenTheChooserAndAcceptFilesAtDoubleTextSize(int width) throws Exception {
        String controls = engine.process("user/users/update", Set.of("#es-id-vanilla-upload", "#es-id-input-group-file03",
                "label[for='es-id-input-group-file03']"), new Context(Locale.FRENCH));
        controls += engine.process("fragments/signatures/editor", Set.of("#es-id-vanilla-upload",
                "label[for='es-id-vanilla-upload']"), new Context(Locale.FRENCH));
        open("<div id=es-file-controls style='width:calc(100vw - 148px)'>" + controls + "</div>", "", width);
        enlargeText();
        for (String id : List.of("es-id-vanilla-upload", "es-id-input-group-file03")) {
            FilePayload file = new FilePayload("fixture.png", "image/png", new byte[]{1, 2, 3});
            String filename = "fixture.png";
            if (id.equals("es-id-input-group-file03")) {
                filename = "fixture.p12";
                file = new FilePayload(filename, "application/x-pkcs12", new byte[]{1, 2, 3});
            }
            FileChooser chooser = page.waitForFileChooser(() -> page.locator("#" + id).click());
            chooser.setFiles(file);
            assertThat(page.locator("#" + id).inputValue()).endsWith(filename);
        }
        screenshot("native-files-" + width + "-zoom");
    }

    @ParameterizedTest
    @CsvSource({"320, false", "390, false", "768, false", "838, false", "320, true", "390, true", "768, true"})
    void pdfCommandsRemainVisibleAndReachableByKeyboard(int width, boolean touch) throws Exception {
        if (touch) {
            page.context().close();
            page = browser.newPage(new Browser.NewPageOptions().setHasTouch(true));
        }
        ShowSignRequestDto.SignRequestLightDto request = new ShowSignRequestDto.SignRequestLightDto();
        request.setStatus(SignRequestStatus.pending);
        ShowSignRequestDto show = new ShowSignRequestDto();
        show.setViewedByCurrentUser(true);
        show.setToSignDocumentContentType("application/pdf");
        SignRequestFullDto full = new SignRequestFullDto();
        full.setSignable(true);
        MockServletContext servletContext = new MockServletContext();
        WebContext context = new WebContext(JakartaServletWebApplication.buildApplication(servletContext)
                .buildExchange(new MockHttpServletRequest(servletContext), new MockHttpServletResponse()), Locale.FRENCH);
        if (touch) {
            SignRequestMessagesDto documentMessages = new SignRequestMessagesDto();
            documentMessages.setReadable(true);
            documentMessages.setSignRequestId(42L);
            documentMessages.setMessages(List.of());
            context.setVariable("documentMessages", documentMessages);
            context.setVariable("messageProfile", "user");
            show.setUrlProfil("user");
            request.setId(42L);
        }
        context.setVariable("showSignRequest", show);
        context.setVariable("signRequestLight", request);
        context.setVariable("signRequestFull", full);
        String toolbar = engine.process("user/signrequests/includes/workspace", Set.of("document-tools"), context);
        open(toolbar, "es-signrequest-page", width);
        page.locator("#es-id-zoom").evaluate("element => element.textContent = '30'");
        page.locator("#es-id-page-count").evaluate("element => element.textContent = '1'");
        assertThat(page.locator("#es-id-tools").evaluate("element => element.scrollWidth <= element.clientWidth + 1")).isEqualTo(true);
        List<String> commands = new ArrayList<>();
        if (touch) {
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(page.locator("#es-id-prev")).isHidden();
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(page.locator("#es-id-end-button")).isHidden();
        } else {
            commands.add("es-id-prev");
        }
        commands.add("es-id-page-num");
        if (!touch) {
            commands.add("es-id-end-button");
        }
        commands.addAll(List.of("es-id-zoomout", "es-id-zoomin"));
        if (width >= 768) {
            commands.add("es-id-fullwidth");
        }
        commands.add("es-id-auto-rotate");
        page.locator("#" + commands.getFirst()).focus();
        for (String id : commands) {
            assertThat(page.evaluate("() => document.activeElement.id")).isEqualTo(id);
            if (touch) {
                BoundingBox target = page.locator("#" + id).boundingBox();
                assertThat(target.width).as(id).isGreaterThanOrEqualTo(44);
                assertThat(target.height).as(id).isEqualTo(30);
            }
            assertThat(page.locator("#" + id).evaluate("""
                    element => {
                        const bounds = element.closest('[role="toolbar"]').getBoundingClientRect();
                        const rect = element.getBoundingClientRect();
                        return rect.left >= bounds.left - 1 && rect.right <= bounds.right + 1;
                    }
                    """)).isEqualTo(true);
            page.keyboard().press("Tab");
        }
        assertThat(((Number) page.locator("#es-id-tools").evaluate("element => element.scrollLeft")).doubleValue()).isZero();
        if (touch) {
            assertThat(page.locator("#es-id-tools").boundingBox().height).isEqualTo(40);
            assertThat(page.locator("#es-id-tools").evaluate("""
                    toolbar => {
                        const buttons = Array.from(toolbar.querySelectorAll('button'))
                            .filter(button => button.offsetWidth > 0);
                        return buttons.slice(1).every((button, index) =>
                            button.getBoundingClientRect().left - buttons[index].getBoundingClientRect().right >= 8);
                    }
                    """)).isEqualTo(true);
        }
        if (touch && width == 320) {
            page.locator("#es-id-end-button").evaluate("button => button.classList.add('es-form-dirty-indicator')");
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(page.locator("#es-id-end-button")).isVisible();
            assertThat(page.locator("#es-id-tools").evaluate("element => element.scrollWidth <= element.clientWidth + 1")).isEqualTo(true);
        }
        screenshot("pdf-tools-" + width + "-touch-" + touch);
    }

    private void enlargeText() {
        page.evaluate("""
                () => {
                    const items = Array.from(document.querySelectorAll('*'))
                        .filter(element => element.matches('input, button') || Array.from(element.childNodes)
                            .some(node => node.nodeType === Node.TEXT_NODE && node.textContent.trim()))
                        .map(element => ({element, size:parseFloat(getComputedStyle(element).fontSize)}));
                    for (const item of items) item.element.style.setProperty('font-size', item.size * 2 + 'px', 'important');
                }
                """);
    }

    private void open(String content, String bodyClass, int width) {
        page.setViewportSize(width, 900);
        page.unrouteAll();
        page.route("http://layout.test/**", route -> {
            String path = URI.create(route.request().url()).getPath();
            if (path.equals("/")) {
                route.fulfill(new Route.FulfillOptions().setContentType("text/html; charset=utf-8").setBody(
                        "<!doctype html><html lang=fr><head><meta charset=utf-8><meta name=viewport content='width=device-width,initial-scale=1'>"
                                + "<link rel=stylesheet href=/bootstrap.css><link rel=stylesheet href=/css/app.css>"
                                + "<link rel=stylesheet href=/vendor/@flaticon/flaticon-uicons/css/regular/rounded.css></head>"
                                + "<body class='" + bodyClass + "'>" + content + "</body></html>"));
                return;
            }
            String resource = "static" + path;
            if (path.equals("/bootstrap.css")) resource = PlaywrightTestSupport.vendorResource("/vendor/bootstrap/dist/css/bootstrap.min.css");
            else if (path.startsWith("/vendor/")) resource = "static" + path;
            ClassPathResource file = new ClassPathResource(resource);
            try {
                if (!file.exists()) {
                    route.fulfill(new Route.FulfillOptions().setStatus(404));
                    return;
                }
                String contentType = "text/css";
                if (path.endsWith(".woff2")) contentType = "font/woff2";
                else if (path.endsWith(".ttf")) contentType = "font/ttf";
                route.fulfill(new Route.FulfillOptions().setContentType(contentType).setBodyBytes(file.getContentAsByteArray()));
            } catch (IOException exception) {
                throw new UncheckedIOException(exception);
            }
        });
        page.navigate("http://layout.test/");
        page.evaluate("() => document.fonts.ready.then(() => undefined)");
    }

    private void screenshot(String name) throws IOException {
        Path directory = Path.of("target/playwright-artifacts/rgaa-responsive");
        Files.createDirectories(directory);
        page.screenshot(new Page.ScreenshotOptions().setPath(directory.resolve(name + ".png")));
    }
}
