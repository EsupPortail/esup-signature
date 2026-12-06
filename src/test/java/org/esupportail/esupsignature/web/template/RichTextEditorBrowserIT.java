package org.esupportail.esupsignature.web.template;

import com.microsoft.playwright.*;
import org.esupportail.esupsignature.playwright.PlaywrightTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.thymeleaf.context.Context;

import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

class RichTextEditorBrowserIT {
    @Test
    void editsAndSubmitsHtmlWithVersionedCdnModules() throws Exception {
        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("i18n/messages");
        messages.setDefaultEncoding("UTF-8");
        messages.setFallbackToSystemLocale(false);
        String html = ContentLayoutTestSupport.render("""
                <!doctype html><html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1">
                <link rel="stylesheet" href="/vendor/bootstrap/dist/css/bootstrap.min.css">
                <link rel="stylesheet" href="/vendor/@flaticon/flaticon-uicons/css/regular/rounded.css">
                <link rel="stylesheet" href="/css/rich-text-editor.css">
                <script src="/vendor/bootstrap/dist/js/bootstrap.bundle.min.js"></script>
                </head><body class="p-3">
                <form id="es-test-form">
                <th:block th:replace="~{fragments/widgets/rich-text-editor :: toolbar('es-test-message')}"></th:block>
                <textarea id="es-test-message" class="es-rich-text" name="message" required></textarea>
                <button id="es-test-save" type="submit">Save</button>
                </form>
                <script type="module" nonce="editor-test">
                import {initRichTextEditors} from '/js/modules/ui/RichTextEditor.js';
                import {attachDirtyIndicator} from '/js/modules/ui/DirtyIndicator.js';
                if (window.savedMessage) {
                    document.getElementById('es-test-message').value = window.savedMessage;
                }
                await initRichTextEditors();
                await initRichTextEditors();
                const form = document.getElementById('es-test-form');
                attachDirtyIndicator({form, saveButton: document.getElementById('es-test-save')});
                form.addEventListener('submit', event => {
                    event.preventDefault();
                    window.submitted = new FormData(form).get('message');
                });
                </script></body></html>
                """, new Context(Locale.FRENCH), Map.of(), messages);
        String moduleSource = Files.readString(Path.of("target/classes/static/js/modules/ui/Tiptap.js"));
        assertThat(moduleSource).contains("/vendor/tiptap/tiptap.js?version=").doesNotContain("@resource.version@", "https://");
        String tiptapUrl = moduleSource.substring(moduleSource.indexOf("'") + 1, moduleSource.lastIndexOf("'"));
        List<String> errors = new ArrayList<>();
        List<String> externalRequests = new ArrayList<>();
        List<String> tiptapRequests = new ArrayList<>();
        try (Playwright playwright = Playwright.create();
             Browser browser = playwright.chromium().launch(new BrowserType.LaunchOptions().setHeadless(true));
             Page page = browser.newPage(new Browser.NewPageOptions().setIgnoreHTTPSErrors(true))) {
            page.onPageError(errors::add);
            page.route("**/*", route -> {
                URI uri = URI.create(route.request().url());
                if (!"editor.test".equals(uri.getHost())) {
                    externalRequests.add(uri.toString());
                    route.abort();
                    return;
                }
                if (uri.getPath().equals("/")) {
                    route.fulfill(new Route.FulfillOptions().setContentType("text/html").setHeaders(Map.of("Content-Security-Policy", "script-src 'self' 'nonce-editor-test'; style-src 'self' 'unsafe-inline'; img-src 'self' data: https:; frame-src https://www.youtube-nocookie.com https://player.vimeo.com")).setBody(html));
                    return;
                }
                if (uri.getPath().startsWith("/vendor/")) {
                    if (uri.getPath().equals("/vendor/tiptap/tiptap.js")) {
                        tiptapRequests.add(uri.toString());
                    }
                    try (java.io.InputStream stream = getClass().getClassLoader().getResourceAsStream(
                            PlaywrightTestSupport.vendorResource(uri.getPath()))) {
                        String contentType = "application/octet-stream";
                        if (uri.getPath().endsWith(".css")) {
                            contentType = "text/css";
                        } else if (uri.getPath().endsWith(".js")) {
                            contentType = "text/javascript";
                        }
                        route.fulfill(new Route.FulfillOptions().setContentType(contentType).setBodyBytes(stream.readAllBytes()));
                    } catch (Exception exception) {
                        throw new RuntimeException(exception);
                    }
                    return;
                }
                Path file = Path.of("target/classes/static" + uri.getPath());
                try {
                    String contentType = "text/javascript";
                    if (file.toString().endsWith(".css")) {
                        contentType = "text/css";
                    }
                    route.fulfill(new Route.FulfillOptions().setContentType(contentType).setBody(Files.readString(file)));
                } catch (Exception exception) {
                    throw new RuntimeException(exception);
                }
            });
            page.navigate("http://editor.test/");
            page.setDefaultTimeout(15000);
            Locator editor = page.locator("#es-test-message-editor .tiptap");
            assertThat(editor).hasCount(1);
            assertThat(editor).isVisible();
            page.onceDialog(Dialog::accept);
            page.locator("#es-test-save").click();
            assertThat(page.evaluate("window.submitted")).isNull();
            page.locator("[data-command=bold]").click();
            editor.pressSequentially("Bonjour");
            assertThat(page.locator("#es-test-save")).hasClass("es-form-dirty-indicator");
            assertThat(page.locator("#es-test-message")).hasValue("<p><strong>Bonjour</strong></p>");
            page.locator("#es-test-message-alignment-toggle").click();
            page.locator("[data-command=center]").click();
            assertThat(page.locator("[data-command=center]")).hasAttribute("aria-pressed", "true");
            assertThat(page.locator("#es-test-message")).hasValue("<p style=\"text-align: center;\"><strong>Bonjour</strong></p>");
            editor.press("ControlOrMeta+a");
            page.locator("#es-test-message-colors-toggle").click();
            assertThat(page.locator("[data-command=color]")).isVisible();
            page.locator("[data-command=color]").evaluate("element => { element.value = '#ff0000'; element.dispatchEvent(new Event('change', {bubbles:true})); }");
            page.keyboard().press("Escape");
            page.locator("#es-test-message-links-toggle").click();
            page.onceDialog(dialog -> dialog.accept("https://example.org/"));
            page.locator("[data-command=link]").click();
            assertThat(editor.locator("a")).hasAttribute("href", "https://example.org/");
            assertThat(page.locator("#es-test-message")).hasValue(java.util.regex.Pattern.compile(".*color: rgb\\(255, 0, 0\\).*", java.util.regex.Pattern.DOTALL));
            page.locator("#es-test-save").click();
            assertThat(page.locator("#es-test-save")).not().hasClass("es-form-dirty-indicator");
            assertThat(page.evaluate("window.submitted").toString()).contains("Bonjour", "<strong>", "text-align");
            editor.press("ControlOrMeta+End");
            editor.press("Enter");
            page.onDialog(dialog -> dialog.accept("2"));
            page.locator("#es-test-message-table-toggle").click();
            page.locator("[data-command=table][data-value=insertTable]").click();
            assertThat(editor.locator("table tr")).hasCount(2);
            page.locator("[data-command=undo]").click();
            assertThat(editor.locator("table")).hasCount(0);
            page.locator("[data-command=redo]").click();
            assertThat(editor.locator("table")).hasCount(1);
            editor.press("ControlOrMeta+End");
            editor.press("ArrowDown");
            java.io.ByteArrayOutputStream imageBytes = new java.io.ByteArrayOutputStream();
            javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(240, 120, java.awt.image.BufferedImage.TYPE_INT_RGB), "png", imageBytes);
            page.locator("#es-test-message-image-file").setInputFiles(new com.microsoft.playwright.options.FilePayload(
                    "image.png", "image/png", imageBytes.toByteArray()));
            assertThat(editor.locator("img")).hasCount(1);
            Locator image = editor.locator("img");
            image.click();
            assertThat(editor.locator("[data-resize-handle]")).hasCount(4);
            Locator handle = editor.locator("[data-resize-handle=bottom-right]");
            assertThat(handle).isVisible();
            com.microsoft.playwright.options.BoundingBox before = image.boundingBox();
            com.microsoft.playwright.options.BoundingBox grip = handle.boundingBox();
            page.mouse().move(grip.x + grip.width / 2, grip.y + grip.height / 2);
            page.mouse().down();
            page.mouse().move(grip.x + grip.width / 2 + 80, grip.y + grip.height / 2 + 20,
                    new Mouse.MoveOptions().setSteps(8));
            page.mouse().up();
            assertThat(page.locator("#es-test-message")).hasValue(java.util.regex.Pattern.compile(".*width=\"[0-9.]+\".*height=\"[0-9.]+\".*", java.util.regex.Pattern.DOTALL));
            com.microsoft.playwright.options.BoundingBox resized = image.boundingBox();
            assertThat(resized.width).isGreaterThan(before.width);
            assertThat(resized.width / resized.height).isCloseTo(2, org.assertj.core.data.Offset.offset(0.03));
            page.locator("#es-test-save").click();
            String saved = page.evaluate("window.submitted").toString();
            String sanitized = new org.esupportail.esupsignature.service.security.HtmlSanitizerService().sanitize(saved);
            org.jsoup.nodes.Element savedImage = org.jsoup.Jsoup.parse(sanitized).selectFirst("img");
            assertThat(Double.parseDouble(savedImage.attr("width"))).isCloseTo(resized.width, org.assertj.core.data.Offset.offset(1.0));
            assertThat(Double.parseDouble(savedImage.attr("height"))).isCloseTo(resized.height, org.assertj.core.data.Offset.offset(1.0));
            assertThat(sanitized).doesNotContain("data-resize");
            page.addInitScript("window.savedMessage = " + new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(sanitized));
            page.reload();
            assertThat(image).isVisible();
            assertThat(image.boundingBox().width).isCloseTo(resized.width, org.assertj.core.data.Offset.offset(1.0));
            assertThat(image.boundingBox().height).isCloseTo(resized.height, org.assertj.core.data.Offset.offset(1.0));
            assertThat(page.locator("#es-test-message")).hasValue(java.util.regex.Pattern.compile(".*data:image/png;base64,.*", java.util.regex.Pattern.DOTALL));
            assertThat(tiptapRequests).isNotEmpty().allMatch(url -> url.equals("http://editor.test" + tiptapUrl));
            Locator toolbar = page.locator("#es-test-message-toolbar");
            assertThat(toolbar.locator("button[data-bs-toggle=dropdown]")).hasCount(7);
            assertThat(toolbar.locator("button[data-bs-toggle=dropdown] i[aria-hidden=true]")).hasCount(7);
            assertThat(toolbar.locator("button[data-command=bold]")).hasAttribute("aria-label", "Gras");
            assertThat(toolbar.locator("button[data-command=bold]")).hasText("");
            assertThat(toolbar.locator("button[data-command=undo]")).hasAttribute("aria-label", "Annuler");
            assertThat(toolbar.locator("button[data-command=undo]").getAttribute("title")).isNull();
            page.evaluate("document.fonts.ready");
            assertThat(page.evaluate("document.fonts.check('16px uicons-regular-rounded')")).isEqualTo(true);
            assertThat(toolbar.boundingBox().height).isLessThan(70);
            Path screenshots = Path.of("target/playwright-artifacts/rich-text-editor");
            Files.createDirectories(screenshots);
            page.screenshot(new Page.ScreenshotOptions().setPath(screenshots.resolve("desktop.png")));
            page.setViewportSize(390, 844);
            assertThat(page.evaluate("document.documentElement.scrollWidth <= window.innerWidth")).isEqualTo(true);
            assertThat(image.boundingBox().width / image.boundingBox().height).isCloseTo(2, org.assertj.core.data.Offset.offset(0.03));
            editor.locator("p").first().click();
            page.locator("#es-test-message-style-toggle").click();
            page.locator("[data-command=style][data-value=heading2]").click();
            assertThat(editor.locator("h2")).hasCount(1);
            assertThat(editor).isFocused();
            page.locator("#es-test-message-insert-toggle").focus();
            page.keyboard().press("Enter");
            assertThat(page.locator("[data-command=imageFile]")).isVisible();
            page.keyboard().press("Escape");
            assertThat(page.locator("#es-test-message-insert-toggle")).isFocused();
            page.screenshot(new Page.ScreenshotOptions().setPath(screenshots.resolve("mobile.png")));
            assertThat(errors).isEmpty();
            assertThat(externalRequests).isEmpty();
            page.route("**/Tiptap.js*", Route::abort);
            page.reload();
            assertThat(page.locator("#es-test-message-load-error")).hasCount(1);
            assertThat(page.locator("#es-test-message-load-error")).isVisible();
            assertThat(page.locator("#es-test-message")).isVisible();
            assertThat(page.locator("#es-test-message-editor")).hasCount(0);
        }
    }
}
