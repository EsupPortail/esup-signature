package org.esupportail.esupsignature.web.template;

import com.microsoft.playwright.BrowserContext;
import org.esupportail.esupsignature.playwright.PlaywrightTestSupport;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import com.microsoft.playwright.Browser;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.Route;
import org.jsoup.Jsoup;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class ForcedSignatureAppearanceBrowserIT {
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


    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(ints = {720, 900})
    void visualEditorShowsDrawingAndQrCodeTogetherAndStopsPollingOnClose(int viewportHeight) throws IOException {
        org.jsoup.nodes.Document template = Jsoup.parse(Files.readString(Path.of(
                "src/main/resources/templates/user/signrequests/includes/modals/show-modals.html")));
        org.jsoup.nodes.Element editor = template.getElementById("es-id-add-sign-image");
        org.jsoup.nodes.Document shared = Jsoup.parse(Files.readString(Path.of(
                "src/main/resources/templates/fragments/signatures/editor.html")));
        shared.getElementById("es-id-my-signs").remove();
        org.jsoup.nodes.Element include = editor.selectFirst("[th:replace]");
        include.before(shared.getElementById("es-id-signature-tools"));
        include.before(shared.getElementById("es-id-signature-gallery"));
        include.remove();
        editor.attr("data-sign-request-id", "10");
        editor.select(".row.g-3").remove();
        editor.getElementById("firstname").attr("value", "Alice");
        editor.getElementById("name").attr("value", "Signer");
        editor.getElementById("es-id-signrequest-sign-images-json").text("[]");
        org.springframework.context.support.ResourceBundleMessageSource messages = new org.springframework.context.support.ResourceBundleMessageSource();
        messages.setBasename("i18n/messages");
        messages.setFallbackToSystemLocale(false);
        messages.setDefaultEncoding("UTF-8");
        for (org.jsoup.nodes.Element element : editor.select("[th:text]")) {
            String expression = element.attr("th:text");
            if (expression.startsWith("#{")) {
                element.text(messages.getMessage(expression.substring(2, expression.length() - 1), null, java.util.Locale.FRENCH));
            }
        }
        String html = "<div id='es-id-navbar-user-signatures-content'></div><meta name='_csrf' content='test-token'><meta name='_csrf_header' content='X-CSRF-TOKEN'>" + editor.outerHtml()
                + Files.readString(Path.of("src/main/resources/templates/fragments/signatures/flow-templates.html"))
                + signatureEditorTemplates();
        try (BrowserContext browserContext = browser.newContext()) {
            Page page = browserContext.newPage();
            page.setViewportSize(1280, viewportHeight);
            page.route("http://signature.test/**", route -> {
                String path = URI.create(route.request().url()).getPath();
                try {
                    if (path.startsWith("/js/")) {
                        route.fulfill(new Route.FulfillOptions().setContentType("text/javascript")
                                .setBody(Files.readString(Path.of("src/main/resources/static" + path))
                                        .replace("@resource.version@", PlaywrightTestSupport.resourceVersion())));
                    } else if (path.equals("/qr.png")) {
                        route.fulfill(new Route.FulfillOptions().setContentType("image/png").setBodyBytes(
                                java.util.Base64.getDecoder().decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+a9uoAAAAASUVORK5CYII=")));
                    } else if (path.startsWith("/vendor/")) {
                        route.fulfill(new Route.FulfillOptions().setContentType("text/javascript").setBody(new ClassPathResource(
                                PlaywrightTestSupport.vendorResource(path))
                                .getContentAsString(StandardCharsets.UTF_8)));
                    } else {
                        route.fulfill(new Route.FulfillOptions().setContentType("text/html").setBody(html));
                    }
                } catch (IOException exception) {
                    throw new IllegalStateException(exception);
                }
            });
            page.navigate("http://signature.test/");
            assertThat(page.evaluate("typeof window.jQuery")).isEqualTo("undefined");
            assertThat(page.evaluate("typeof window.$")).isEqualTo("undefined");

            assertThat(page.evaluate("typeof window.$")).isEqualTo("undefined");
            assertThat(page.evaluate("typeof window.jQuery")).isEqualTo("undefined");
            page.addStyleTag(new Page.AddStyleTagOptions().setContent(new ClassPathResource(
                    "static/vendor/bootstrap/dist/css/bootstrap.min.css").getContentAsString(StandardCharsets.UTF_8)));
            for (String stylesheet : List.of("layout.css", "style.css")) {
                page.addStyleTag(new Page.AddStyleTagOptions().setContent(Files.readString(
                        Path.of("src/main/resources/static/css/" + stylesheet))));
            }
            page.addScriptTag(new Page.AddScriptTagOptions().setContent(new ClassPathResource(
                    "static/vendor/bootstrap/dist/js/bootstrap.bundle.min.js").getContentAsString(StandardCharsets.UTF_8)));
            page.evaluate("""
                    async () => {
                        const {UserUi} = await import('/js/modules/ui/users/UserUi.js?version=@resource.version@');
                        window.mobileStatusChecks = 0;
                        window.userUi = {refreshSignaturePadLayout() {}, resetSignatureModal() {},
                            applyMobileSignaturePreview(image) {
                                window.mobilePreviewsReceived = (window.mobilePreviewsReceived || 0) + 1;
                                document.getElementById('es-id-sign-image-base64').value = image;
                                this.userSignaturePad.setCanvasBackground(image);
                            },
                            userSignaturePad: {
                                setDrawingLocked(value) {window.drawingLocked = value;},
                                setCanvasBackground(value) {
                                    document.getElementById('es-id-canvas').style.backgroundImage = value ? `url("${value}")` : '';
                                },
                                loadImage(value) {
                                    this.signImageBase64Val = value;
                                    this.setCanvasBackground(value);
                                    document.getElementById('es-id-sign-image-base64').value = value;
                                    this.setDrawingLocked(true);
                                },
                                hidePlaceholder() {}, showPlaceholder() {},
                                signaturePad: {isEmpty() {return true;}}
                            }};
                        document.getElementById('es-id-erase').addEventListener('click', () => {
                            document.getElementById('es-id-sign-image-base64').value = '';
                            window.userUi.userSignaturePad.setCanvasBackground('');
                            window.userUi.userSignaturePad.signImageBase64Val = null;
                        });
                        window.confirmedSelections = [];
                        document.addEventListener('userParamsPrepared', event => {
                            event.stopImmediatePropagation();
                            window.confirmedSelections.push({...event.detail.form.dataset});
                        });
                        window.fetch = async url => {
                            if (url.endsWith('/generate-mobile-token')) {
                                return {ok: true, json: async () => ({token: 'test', qrcodeUrl: '/qr.png', url: '/mobile/test'})};
                            }
                            if (url.endsWith('/preview')) {
                                return {ok: true, json: async () => ({success: true,
                                    signImageBase64: 'data:image/png;base64,dGVzdA==', signatureSource: 'draw'})};
                            }
                            window.mobileStatusChecks++;
                            return {ok: true, json: async () => ({previewAvailable: !!window.mobilePreviewTimestamp,
                                previewTimestamp: window.mobilePreviewTimestamp})};
                        };
                        window.userUi.refreshImportedSignaturePreview = UserUi.prototype.refreshImportedSignaturePreview;
                        document.getElementById('es-id-draw-tab').addEventListener('shown.bs.tab', () => window.userUi.refreshImportedSignaturePreview());
                        document.getElementById('es-id-reset-upload').addEventListener('click', () => {
                            document.getElementById('es-id-erase').click();
                            document.getElementById('es-id-vanilla-upload').focus();
                        });
                        await import('/js/modules/signrequests/SignRequestSignImage.js?version=@resource.version@');
                        document.dispatchEvent(new CustomEvent('userSignatureUpdated', {detail: {
                            signImageIds: [1,2,3,4,5,6,7,8,9], signImages: []
                        }}));
                        const modal = document.getElementById('es-id-add-sign-image');
                        await new Promise(resolve => {
                            modal.addEventListener('shown.bs.modal', resolve, {once: true});
                            bootstrap.Modal.getOrCreateInstance(modal).show();
                        });
                    }
                    """.replace("@resource.version@", PlaywrightTestSupport.resourceVersion()));
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(page.locator("#es-id-generate-signature-qrcode-btn")).isVisible();
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(page.locator("#es-id-draw-on-mobile-btn")).not().isVisible();
            page.locator("#es-id-generate-signature-qrcode-btn").click();
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(page.locator("#es-id-draw-on-mobile-btn")).isVisible();
            page.waitForFunction("() => !document.getElementById('es-id-sign-request-qrcode-image').classList.contains('d-none')");
            assertThat(page.locator("#es-id-sign-pad").getAttribute("class")).doesNotContain("d-none");
            assertThat(page.locator("#es-id-sign-request-mobile-sign-modal").count()).isZero();
            assertThat(page.locator("#es-id-sign-tabs button").first().getAttribute("id")).isEqualTo("es-id-draw-tab");
            assertThat(page.locator("#es-id-add-new-sign-btn").count()).isZero();
            assertThat(page.locator("#es-id-sign-request-mobile-sign-url").count()).isZero();
            assertThat(page.locator("#carouselSign2 .carousel-item").count()).isEqualTo(3);
            assertThat(page.locator("#carouselSign").getAttribute("data-bs-ride")).isNull();
            assertThat(page.locator("#carouselSign").getAttribute("data-bs-interval")).isEqualTo("false");
            assertThat(page.locator("#carouselSign").getAttribute("data-bs-wrap")).isEqualTo("false");
            assertThat(page.locator("#carouselSign").boundingBox().height).isEqualTo(100);
            assertThat(page.locator("#carouselSign2 .carousel-item.active .sign-with-image-btn").count()).isEqualTo(4);
            assertThat(page.locator("#carouselSign2 .carousel-item.active .delete-sign-btn").evaluateAll("""
                    buttons => buttons.length > 0 && buttons.every(button => {
                        const card = button.parentElement;
                        const trash = button.getBoundingClientRect();
                        return trash.left >= card.querySelector('img').getBoundingClientRect().right
                            && trash.left - card.querySelector('img').getBoundingClientRect().right <= 16;
                    })
                    """)).isEqualTo(true);
            assertThat(page.evaluate("() => [...document.querySelectorAll('#carouselSign2 .carousel-item.active .sign-with-image-btn')].map(button => button.dataset.signImageNumber)")).isEqualTo(List.of("999998", "999997", "0", "1"));
            assertThat(page.evaluate("""
                    () => {
                        const pad = document.getElementById('es-id-sign-pad').getBoundingClientRect();
                        const canvas = document.getElementById('es-id-canvas').getBoundingClientRect();
                        const qr = document.getElementById('es-id-sign-request-mobile-sign-modal-qr').getBoundingClientRect();
                        const content = document.querySelector('#es-id-add-sign-image .modal-content').getBoundingClientRect();
                        const local = document.getElementById('es-id-local-signature-editor').getBoundingClientRect();
                        const image = document.getElementById('es-id-sign-request-qrcode-image').getBoundingClientRect();
                        return {
                            qrSize: Math.abs(image.width - 290) < 1 && Math.abs(image.height - 290) < 1,
                            qrCentered: Math.abs(image.left + image.width / 2 - qr.left - qr.width / 2) < 1,
                            canvasSize: Math.abs(canvas.width - 600) < 1 && Math.abs(canvas.height - 300) < 1,
                            padFits: pad.width <= local.width,
                            padRatio: Math.abs(pad.height / pad.width - 0.5) < 0.01,
                            actionsBelowEditors: document.getElementById('es-id-erase').getBoundingClientRect().top >= pad.bottom
                                && document.getElementById('es-id-draw-on-mobile-btn').getBoundingClientRect().top >= document.getElementById('es-id-signature-qrcode-frame').getBoundingClientRect().bottom,
                            methodsSideBySide: pad.right <= qr.left,
                            modalFits: content.bottom <= window.innerHeight && content.left >= 0 && content.right <= window.innerWidth
                        };
                    }
                    """)).isEqualTo(java.util.Map.of("qrSize", true, "qrCentered", true,
                            "canvasSize", true, "padFits", true, "padRatio", true,
                            "actionsBelowEditors", true, "methodsSideBySide", true, "modalFits", true));
            assertThat(page.evaluate("""
                    () => {
                        const qr = document.getElementById('es-id-sign-request-mobile-sign-modal-qr');
                        // A centered modal can move when the status increases its height.
                        // Check the QR position relative to the drawing area inside that modal.
                        const pad = document.getElementById('es-id-sign-pad');
                        const previousTop = qr.getBoundingClientRect().top - pad.getBoundingClientRect().top;
                        const status = document.getElementById('es-id-sign-request-mobile-sign-modal-status');
                        status.textContent = document.querySelector('#es-id-add-sign-image .modal-title').textContent;
                        status.classList.remove('d-none');
                        const save = document.getElementById('saveButton');
                        const checks = {
                            statusParent: status.parentElement.id === 'es-id-sign-tabs-content',
                            actionsParent: save.parentElement.id === 'es-id-signature-validation-actions',
                            rightAligned: Math.abs(save.getBoundingClientRect().right - save.parentElement.getBoundingClientRect().right) < 1,
                            statusAboveActions: status.getBoundingClientRect().bottom <= save.getBoundingClientRect().top,
                            qrAlignmentUnchanged: Math.abs(qr.getBoundingClientRect().top - pad.getBoundingClientRect().top - previousTop) < 1,
                            smallPadding: Number.parseFloat(getComputedStyle(status).paddingTop) <= 4
                        };
                        status.classList.add('d-none');
                        return checks;
                    }
                    """)).isEqualTo(Map.of("statusParent", true, "actionsParent", true, "rightAligned", true,
                    "statusAboveActions", true, "qrAlignmentUnchanged", true, "smallPadding", true));
            assertThat(page.locator("#es-id-draw-pane #es-id-modal-signatures-container").count()).isZero();
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(page.locator("#es-id-signature-gallery")).isVisible();
            page.locator("#carouselSign2 .carousel-control-next").click();
            page.waitForFunction("() => document.querySelector('#carouselSign2 .carousel-item.active .sign-with-image-btn').dataset.signImageNumber === '2'");
            page.locator("#carouselSign2 .carousel-item.active .sign-with-image-btn").first().click();
            assertThat(page.locator("#carouselSign2 input:checked").count()).isEqualTo(1);
            assertThat(page.locator("#carouselSign2 .carousel-item.active .sign-with-image-btn").first().getAttribute("class"))
                    .contains("border-primary").doesNotContain("w-100");
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(page.locator("#saveButton")).isEnabled();
            assertThat(page.locator("#es-id-sign-pad").getAttribute("class")).contains("opacity-50", "pe-none");
            assertThat(page.evaluate("window.drawingLocked")).isEqualTo(true);
            assertThat(page.evaluate("window.confirmedSelections.length")).isEqualTo(0);
            assertThat(page.locator("#es-id-canvas").evaluate("canvas => canvas.style.backgroundImage"))
                    .asString().contains("/ws-secure/ui/signatures/3");
            page.locator("#carouselSign2 .carousel-item.active .sign-with-image-btn").first().click();
            assertThat(page.locator("#carouselSign2 input:checked").count()).isZero();
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(page.locator("#saveButton")).isDisabled();
            assertThat(page.evaluate("window.drawingLocked")).isEqualTo(false);
            assertThat(page.locator("#es-id-canvas").evaluate("canvas => canvas.style.backgroundImage")).isEqualTo("");
            page.locator("#carouselSign2 .carousel-item.active .sign-with-image-btn").first().click();
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(page.locator("#carouselSign2 .carousel-item.active input").first()).isVisible();
            assertThat(page.evaluate("""
                    () => {
                        const input = document.querySelector('#carouselSign2 .carousel-item.active input');
                        return input.getBoundingClientRect().right <= input.nextElementSibling.getBoundingClientRect().left;
                    }
                    """)).isEqualTo(true);
            page.locator("#carouselSign2 .carousel-item.active input").first().click();
            page.waitForFunction("() => document.querySelectorAll('#carouselSign2 input:checked').length === 0");
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(page.locator("#saveButton")).isDisabled();
            page.locator("#carouselSign2 .carousel-item.active input").first().click();
            page.locator("#carouselSign2 .carousel-item.active .sign-with-image-btn").nth(1).click();
            assertThat(page.locator("#carouselSign2 input:checked").count()).isEqualTo(1);
            page.locator("#saveButton").click();
            assertThat(page.evaluate("window.confirmedSelections[0].selectionMode")).isEqualTo("existing");
            assertThat(page.evaluate("window.confirmedSelections[0].selectedSignImageNumber")).isEqualTo("3");
            page.locator("#es-id-draw-tab").click();
            page.locator("#es-id-erase").click();
            assertThat(page.locator("#carouselSign2 input:checked").count()).isZero();
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(page.locator("#saveButton")).isDisabled();
            assertThat(page.evaluate("window.drawingLocked")).isEqualTo(false);
            page.evaluate("window.mobilePreviewTimestamp = 1");
            page.waitForFunction("() => window.mobilePreviewsReceived === 1");
            page.locator("#es-id-erase").click();
            page.waitForTimeout(2300);
            assertThat(page.evaluate("window.mobilePreviewsReceived")).isEqualTo(1);
            assertThat(page.locator("#es-id-sign-image-base64").inputValue()).isEmpty();
            assertThat(page.locator("#es-id-canvas").evaluate("canvas => canvas.style.backgroundImage")).isEqualTo("");
            page.evaluate("window.mobilePreviewTimestamp = 2");
            page.waitForFunction("() => window.mobilePreviewsReceived === 2");
            page.addScriptTag(new Page.AddScriptTagOptions().setContent(new ClassPathResource(
                    "static/vendor/croppie/croppie.min.js").getContentAsString(StandardCharsets.UTF_8)));
            page.evaluate("""
                    async () => {
                        const {UserSignatureCrop} = await import('/js/modules/ui/users/UserSignatureCrop.js?version=@resource.version@');
                        window.userUi.userSignatureCrop = new UserSignatureCrop();
                        window.userUi.userSignatureCrop.addEventListener('updated', () => window.userUi.refreshImportedSignaturePreview());
                        bootstrap.Tab.getOrCreateInstance(document.getElementById('es-id-upload-tab')).show();
                    }
                    """.replace("@resource.version@", PlaywrightTestSupport.resourceVersion()));
            java.awt.image.BufferedImage upload = new java.awt.image.BufferedImage(600, 300, java.awt.image.BufferedImage.TYPE_INT_RGB);
            java.io.ByteArrayOutputStream uploadBytes = new java.io.ByteArrayOutputStream();
            javax.imageio.ImageIO.write(upload, "PNG", uploadBytes);
            com.microsoft.playwright.options.FilePayload file = new com.microsoft.playwright.options.FilePayload("signature.png", "image/png", uploadBytes.toByteArray());
            page.setInputFiles("#es-id-vanilla-upload", file);
            page.waitForFunction("() => !!window.userUi.userSignatureCrop.signImageBase64");
            assertThat(page.locator("#es-id-sign-pad").evaluate("pad => pad.style.display")).isNotEqualTo("none");
            page.locator("#es-id-draw-tab").click();
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(page.locator("#es-id-sign-pad")).isVisible();
            assertThat(page.locator("#es-id-sign-pad").getAttribute("class")).contains("opacity-50", "pe-none");
            assertThat(page.evaluate("window.drawingLocked")).isEqualTo(true);
            assertThat(page.evaluate("""
                    () => document.getElementById('es-id-sign-image-base64').value === window.userUi.userSignatureCrop.signImageBase64
                        && document.getElementById('es-id-canvas').style.backgroundImage.includes(window.userUi.userSignatureCrop.signImageBase64)
                    """)).isEqualTo(true);
            page.locator("#es-id-upload-tab").click();
            page.evaluate("""
                    () => {
                        const crop = window.userUi.userSignatureCrop;
                        const getResult = crop.getResult;
                        crop.getResult = () => new Promise(resolve => {window.resolveStaleCrop = resolve;});
                        crop.update();
                        crop.getResult = getResult;
                    }
                    """);
            page.locator("#es-id-reset-upload").click();
            page.evaluate("window.resolveStaleCrop('data:image/png;base64,stale')");
            assertThat(page.locator("#es-id-vanilla-upload").inputValue()).isEmpty();
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(page.locator("#es-id-vanilla-upload")).isEnabled();
            assertThat(page.locator("#es-id-sign-image-base64").inputValue()).isEmpty();
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(page.locator("#es-id-crop-div")).not().isVisible();
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(page.locator("#saveButton")).isDisabled();
            page.setInputFiles("#es-id-vanilla-upload", file);
            page.waitForFunction("() => !!window.userUi.userSignatureCrop.signImageBase64");
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(page.locator("#es-id-crop-div")).isVisible();
            page.locator("#es-id-reset-upload").click();
            page.locator("#es-id-draw-tab").click();
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(page.locator("#es-id-sign-pad")).isVisible();
            assertThat(page.locator("#es-id-sign-pad").getAttribute("class")).doesNotContain("opacity-50", "pe-none");
            assertThat(page.evaluate("window.drawingLocked")).isEqualTo(false);
            page.setViewportSize(800, viewportHeight);
            assertThat(page.evaluate("""
                    () => {
                        const pad = document.getElementById('es-id-sign-pad').getBoundingClientRect();
                        const local = document.getElementById('es-id-local-signature-editor').getBoundingClientRect();
                        return pad.width <= 602 && pad.width <= local.width
                            && Math.abs(pad.height / pad.width - 0.5) < 0.01;
                    }
                    """)).isEqualTo(true);
            page.evaluate("bootstrap.Modal.getInstance(document.getElementById('es-id-add-sign-image')).hide()");
            Object checks = page.evaluate("window.mobileStatusChecks");
            page.waitForTimeout(2200);
            assertThat(page.evaluate("window.mobileStatusChecks")).isEqualTo(checks);
            assertThat(page.evaluate("""
                    () => {
                        const pad = document.getElementById('es-id-sign-pad');
                        const label = document.getElementById('es-id-sign-pad-label');
                        document.body.append(pad, label);
                        const crop = window.userUi.userSignatureCrop;
                        crop.loadImage('data:image/png;base64,dGVzdA==');
                        const hidden = pad.style.display === 'none' && label.style.display === 'none';
                        crop.reset();
                        return hidden && pad.style.display === '' && label.style.display === '';
                    }
                    """)).isEqualTo(true);
        }
    }

    private String signatureEditorTemplates() throws IOException {
        org.jsoup.nodes.Document templates = Jsoup.parse(Files.readString(Path.of(
                "src/main/resources/templates/fragments/signatures/editor-templates.html")));
        org.jsoup.nodes.Element carousel = templates.selectFirst("[th:fragment^='carousel(']").clone();
        carousel.select("[th:replace]").remove();
        templates.getElementById("es-id-signature-carousel-template").html(carousel.html());
        org.jsoup.nodes.Element thumbnail = templates.selectFirst("[th:fragment^='thumbnail(']").clone();
        thumbnail.select(".es-signature-default-choice, span[th:if]").remove();
        thumbnail.children().first().addClass("w-25");
        templates.getElementById("es-id-signature-thumbnail-template").html(thumbnail.html());
        return templates.selectFirst("[th:fragment='templates']").html();
    }

    @Test
    void forcedAppearanceOverridesPreferencesAndDraftsWithoutChangingPlacementOrStorage() throws IOException {
        String templates = Files.readString(Path.of("src/main/resources/templates/fragments/signatures/placement-templates.html"));
        String tools = Jsoup.parse(Files.readString(Path.of("src/main/resources/templates/user/signrequests/includes/workspace.html")))
                .getElementById("es-id-cross-tools_x").outerHtml();
        String html = "<div id='es-id-pdf' style='position:relative;width:800px;height:1000px'>"
                + "<div id='es-id-page_1' class='es-pdf-page' page-num='1' style='width:800px;height:1000px'></div></div>"
                + "<div id='es-id-add-sign-image'></div>" + tools + templates;
        try (BrowserContext browserContext = browser.newContext()) {
            Page page = browserContext.newPage();
            page.route("http://signature.test/**", route -> {
                String path = URI.create(route.request().url()).getPath();
                try {
                    String body = html;
                    if (path.startsWith("/js/")) {
                        body = Files.readString(Path.of("src/main/resources/static" + path));
                    } else if (path.startsWith("/vendor/")) {
                        body = new ClassPathResource(PlaywrightTestSupport.vendorResource(path)).getContentAsString(StandardCharsets.UTF_8);
                    }
                    route.fulfill(new Route.FulfillOptions().setBody(body)
                            .setContentType(path.equals("/") ? "text/html" : "text/javascript"));
                } catch (IOException exception) {
                    throw new IllegalStateException(exception);
                }
            });
            page.navigate("http://signature.test/");
            assertThat(page.evaluate("typeof window.jQuery")).isEqualTo("undefined");
            assertThat(page.evaluate("typeof window.$")).isEqualTo("undefined");

            for (String asset : List.of("static/vendor/konva/konva.min.js",
                    "static/vendor/moment/moment.js")) {
                page.addScriptTag(new Page.AddScriptTagOptions().setContent(
                        new ClassPathResource(asset).getContentAsString(StandardCharsets.UTF_8)));
            }
            page.addScriptTag(new Page.AddScriptTagOptions().setContent(Files.readString(Path.of("target/classes/static/js/modules/utils/PlacementInteractions.js"))));
            page.evaluate("""
                    async () => {
                        const {SignRequestParams} = await import('/js/prototypes/SignRequestParams.js?version=@resource.version@');
                        window.SignRequestParams = SignRequestParams;
                        const {SignPlacementController} = await import('/js/modules/ui/signrequests/SignPlacementController.js?version=@resource.version@');
                        window.SignPlacementController = SignPlacementController;
                        localStorage.setItem('extraName', 'false');
                        localStorage.setItem('extraDate', 'false');
                        localStorage.setItem('addWatermark', 'false');
                        sessionStorage.setItem('favoriteSignRequestParams', JSON.stringify({extraText: 'Favorite', signImageNumber: 7}));
                    }
                    """.replace("@resource.version@", PlaywrightTestSupport.resourceVersion()));
            for (Map<String, Boolean> scenario : List.of(
                    Map.of("extras", true, "restore", true), Map.of("extras", false, "restore", true),
                    Map.of("extras", true, "restore", false), Map.of("extras", false, "restore", false))) {
                boolean extras = scenario.get("extras");
                page.evaluate("() => document.querySelectorAll('.es-cross').forEach(element => element.remove())");
                Map<String, Object> result = (Map<String, Object>) page.evaluate("""
                        async ({extras, restore}) => {
                            const before = JSON.stringify({...localStorage});
                            const forced = {addWatermark: true, addExtra: extras, extraType: extras,
                                extraName: extras, extraDate: extras, extraText: extras ? 'Required' : '', extraOnTop: true};
                            const config = {forceSignRequestParams: forced};
                            const controller = Object.assign(Object.create(SignPlacementController.prototype), {signatureUiConfig: config});
                            const model = controller.buildInitialSignRequestParamsModel({xPos: 50, yPos: 60,
                                signScale: 0.5, extraText: 'Draft', addImage: false}, 0, false);
                            const placement = new SignRequestParams(false, model, extras ? 1 : 2, 1, 1,
                                'Alice', 'Alice', restore, true, false, false, null, false, [], 0, {}, 'signature', config, 10, restore ? model : null);
                            window.placement = placement;
                            placement.signImages = Array(2).fill(document.createElement('canvas').toDataURL('image/jpeg').split(',')[1]);
                            await placement.changeSignImage(0);
                            const cross = placement.cross;
                            const imageVisible = cross.style.backgroundImage.includes(placement.signImages[0]);
                            const initialImageSize = cross.style.backgroundSize.split(' ')[0];
                            const expectedInitialWidth = (placement.signWidth - placement.extraWidth) * placement.currentScale;
                            const initialScale = placement.currentScale;
                            const zoomScale = initialScale * 1.5;
                            placement.updateScale(zoomScale);
                            const expectedZoomWidth = placement.signWidth * zoomScale / (placement.extraOnTop ? 1 : 2);
                            const zoomImageSize = cross.style.backgroundSize.split(' ')[0];
                            placement.updateScale(initialScale);
                            const state = () => JSON.stringify([placement.addWatermark, placement.addExtra,
                                placement.extraType, placement.extraName, placement.extraDate, placement.extraText]);
                            const appearance = state();
                            const images = [];
                            const changeImage = placement.changeSignImage.bind(placement);
                            placement.changeSignImage = (image, preserveSize) => { images.push(image); return changeImage(image, preserveSize); };
                            document.querySelector('#es-id-sign-next-image_' + placement.id)?.click();
                            document.querySelector('#es-id-sign-prev-image_' + placement.id)?.click();
                            let drawingStarted = false;
                            placement.userUI = {};
                            window.bootstrap = {Modal: {getOrCreateInstance: () => ({show: () => { drawingStarted = true; }})}};
                            document.querySelector('#es-id-mobile-canvas-btn_' + placement.id)?.click();
                            const geometry = JSON.stringify([placement.xPos, placement.yPos, placement.signWidth, placement.signHeight, placement.signScale]);
                            document.dispatchEvent(new CustomEvent('userSignatureSelected', {detail: {
                                selectedSignImageNumber: 1, signImages: placement.signImages
                            }}));
                            await new Promise(resolve => setTimeout(resolve, 50));
                            if (geometry !== JSON.stringify([placement.xPos, placement.yPos, placement.signWidth, placement.signHeight, placement.signScale])) {
                                throw new Error('Visual replacement changed placement geometry');
                            }
                            document.getElementById('es-id-add-sign-image').dispatchEvent(new Event('hidden.bs.modal'));
                            document.dispatchEvent(new CustomEvent('userSignatureSelected', {detail: {
                                selectedSignImageNumber: 0, signImages: placement.signImages
                            }}));
                            for (const tool of ['watermark', 'sign-extra', 'sign-image', 'extra-type', 'extra-name', 'extra-date', 'extra-text']) {
                                document.querySelector('#es-id-' + tool + '_' + placement.id)?.dispatchEvent(new MouseEvent('click', {bubbles: true, cancelable: true}));
                            }
                            return {watermark: placement.addWatermark, extra: placement.addExtra,
                                type: placement.extraType, name: placement.extraName, date: placement.extraDate,
                                text: placement.extraText, image: placement.addImage,
                                x: placement.xPos, y: placement.yPos,
                                unchanged: appearance === state(), storageUnchanged: before === JSON.stringify({...localStorage}),
                                readonly: placement.textareaExtra.readOnly,
                                imageChanges: images.join(','), drawingStarted, imageVisible,
                                initialImageSize, expectedInitialWidth, zoomImageSize, expectedZoomWidth,
                                imageToolsVisible: ['sign-next-image', 'sign-prev-image', 'mobile-canvas-btn'].every(tool => {
                                    const button = document.getElementById('es-id-' + tool + '_' + placement.id);
                                    return button != null && button.style.display !== 'none';
                                }),
                                toolsHidden: getComputedStyle(document.getElementById('es-id-extra-tools_' + placement.id)).display === 'none'};
                        }
                        """, scenario);
                assertThat(result).containsEntry("watermark", true).containsEntry("extra", extras)
                        .containsEntry("type", extras).containsEntry("name", extras).containsEntry("date", extras)
                        .containsEntry("text", extras ? "Required" : "").containsEntry("image", true)
                        .containsEntry("x", 50).containsEntry("y", 60)
                        .containsEntry("unchanged", true).containsEntry("storageUnchanged", true)
                        .containsEntry("readonly", true).containsEntry("toolsHidden", true)
                        .containsEntry("imageChanges", "1,0,1").containsEntry("drawingStarted", true)
                        .containsEntry("imageToolsVisible", true).containsEntry("imageVisible", true);
                assertThat(result.get("initialImageSize")).isEqualTo(result.get("expectedInitialWidth") + "px");
                assertThat(result.get("zoomImageSize")).isEqualTo(result.get("expectedZoomWidth") + "px");
            }
            assertThat(page.evaluate("""
                    () => {
                        const placement = window.placement;
                        placement.signatureUiConfig = null;
                        placement.firstLaunch = false;
                        document.querySelector('#es-id-watermark_' + placement.id)?.dispatchEvent(new MouseEvent('click', {bubbles: true, cancelable: true}));
                        return localStorage.getItem('addWatermark') === String(placement.addWatermark);
                    }
                    """)).isEqualTo(true);
        }
    }
}
