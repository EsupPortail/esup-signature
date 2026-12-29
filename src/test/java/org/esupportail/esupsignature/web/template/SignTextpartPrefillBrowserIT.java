package org.esupportail.esupsignature.web.template;

import com.microsoft.playwright.*;
import org.esupportail.esupsignature.playwright.PlaywrightTestSupport;
import org.esupportail.esupsignature.dto.ui.global.SignTextpartPrefillDto;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.thymeleaf.context.WebContext;
import org.thymeleaf.web.servlet.JakartaServletWebApplication;
import org.springframework.mock.web.MockServletContext;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.esupportail.esupsignature.web.template.RgaaLotOneTestSupport.translatedMessage;
import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

class SignTextpartPrefillBrowserIT {
    @Test
    void realTemplateInsertsSeparateLinesPreservesSelectionAndDispatchesInput() throws Exception {
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.setTemplateResolver(resolver);
        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("i18n/messages");
        messages.setDefaultEncoding("UTF-8");
        messages.setFallbackToSystemLocale(false);
        engine.setTemplateEngineMessageSource(messages);
        MockServletContext servlet = new MockServletContext();
        WebContext context = new WebContext(JakartaServletWebApplication.buildApplication(servlet)
                .buildExchange(new MockHttpServletRequest(servlet), new MockHttpServletResponse()), Locale.FRENCH);
        Map<String, SignTextpartPrefillDto> values = new LinkedHashMap<>();
        values.put("title", value("Director"));
        values.put("department", value("Research"));
        values.put("missing", value(null));
        values.forEach((key, property) -> property.setId(key));
        SignTextpartPrefillDto custom = value("Informatique");
        custom.setId("custom_service");
        custom.setLabel("Service [équipe]");
        custom.setEditable(true);
        custom.setProfileFallbackEnabled(true);
        values.put("custom:Service [équipe]", custom);
        context.setVariable("signTextpartPrefills", values);
        String templates = engine.process("fragments/signatures/placement-templates", Set.of("templates"), context);
        try (Playwright playwright = Playwright.create(); Browser browser = playwright.chromium().launch()) {
            Page page = browser.newPage();
            java.util.List<String> pageErrors = new java.util.ArrayList<>();
            page.onPageError(pageErrors::add);
            page.route("http://prefill.test/**", route -> {
                String path = java.net.URI.create(route.request().url()).getPath();
                try {
                    if (path.equals("/")) {
                        route.fulfill(new Route.FulfillOptions().setContentType("text/html; charset=UTF-8").setBody(
                                "<textarea id='es-test-textpart'></textarea><div id='es-test-toolbar'></div>" + templates));
                    } else if (path.endsWith(".ttf")) {
                        route.fulfill(new Route.FulfillOptions().setContentType("font/ttf")
                                .setBodyBytes(Files.readAllBytes(Path.of("src/main/resources/static" + path))));
                    } else if (path.endsWith(".svg")) {
                        route.fulfill(new Route.FulfillOptions().setContentType("image/svg+xml")
                                .setBody(Files.readString(Path.of("target/classes/static" + path))));
                    } else if (path.startsWith("/vendor/")) {
                        route.fulfill(new Route.FulfillOptions().setContentType("text/javascript")
                                .setBody(new org.springframework.core.io.ClassPathResource(PlaywrightTestSupport.vendorResource(path))
                                        .getContentAsString(java.nio.charset.StandardCharsets.UTF_8)));
                    } else {
                        route.fulfill(new Route.FulfillOptions().setContentType("text/javascript")
                                .setBody(Files.readString(Path.of("target/classes/static" + path))));
                    }
                } catch (Exception exception) {
                    throw new IllegalStateException(exception);
                }
            });
            page.navigate("http://prefill.test/");
            com.fasterxml.jackson.databind.JsonNode fixtures = new com.fasterxml.jackson.databind.ObjectMapper()
                    .readTree(Path.of("src/test/resources/pdf/text-annotation-layout.json").toFile());
            try (org.apache.pdfbox.pdmodel.PDDocument pdf = new org.apache.pdfbox.pdmodel.PDDocument();
                 java.io.InputStream fontStream = Files.newInputStream(Path.of("src/main/resources/static/fonts/LiberationSans-Regular.ttf"))) {
                org.apache.pdfbox.pdmodel.font.PDFont font = org.apache.pdfbox.pdmodel.font.PDType0Font.load(pdf, fontStream);
                for (com.fasterxml.jackson.databind.JsonNode fixture : fixtures) {
                    Map<String, Object> arguments = Map.of("text", fixture.get("text").asText(),
                            "fontSize", fixture.get("fontSize").asDouble(), "width", fixture.get("width").asDouble());
                    Object browserLines = page.evaluate("""
                        async input => {
                            const {layoutTextAnnotation} = await import('/js/modules/ui/signrequests/TextAnnotationLayout.js?version=@resource.version@');
                            return layoutTextAnnotation(input.text, input.fontSize, input.width).lines;
                        }
                        """.replace("@resource.version@", PlaywrightTestSupport.resourceVersion()), arguments);
                    assertThat(browserLines).as(fixture.get("name").asText()).isEqualTo(
                            org.esupportail.esupsignature.service.utils.pdf.TextAnnotationLayout.wrap(fixture.get("text").asText(),
                                    fixture.get("fontSize").asDouble(), fixture.get("width").asDouble(), font));
                }
            }

            page.evaluate("""
                async () => {
                    const {createPrefillSelect} = await import('/js/modules/ui/signrequests/SignTextpartPrefill.js?version=@resource.version@');
                    const textarea = document.getElementById('es-test-textpart');
                    window.inputCount = 0;
                    textarea.addEventListener('input', () => window.inputCount++);
                    document.getElementById('es-test-toolbar').append(createPrefillSelect(textarea.id, 'test', () => {}));
                }
                """.replace("@resource.version@", PlaywrightTestSupport.resourceVersion()));
            assertThat(page.locator("#es-sign-textpart-prefill-test-select")).hasAccessibleName("Insérer une information");
            assertThat(page.locator("#es-sign-textpart-prefill-test-select option")).hasText(new String[] {
                    "Insérer une information", "Mon affectation — Director", "Mon affectation — Research", "Service [équipe] — Informatique"});
            assertThat(page.locator("#es-sign-textpart-prefill-test i")).hasCount(0);
            page.locator("#es-sign-textpart-prefill-test-select").selectOption("title");
            page.locator("#es-sign-textpart-prefill-test-select").selectOption("department");
            assertThat(page.locator("#es-test-textpart")).hasValue("Director\nResearch");
            page.evaluate("""
                () => {
                    const textarea = document.getElementById('es-test-textpart');
                    textarea.value = 'Before OLD After';
                    textarea.setSelectionRange(7, 10);
                }
                """);
            page.locator("#es-sign-textpart-prefill-test-select").selectOption("title");
            assertThat(page.locator("#es-test-textpart")).hasValue("Before \nDirector\n After");
            assertThat(page.evaluate("window.inputCount")).isEqualTo(3);
            assertThat(page.locator("#es-sign-textpart-prefill-test-select")).hasValue("");
            assertThat(page.locator("#es-test-textpart")).isFocused();

            for (String asset : java.util.List.of("static/vendor/konva/konva.min.js", "static/vendor/moment/moment.js")) {
                page.addScriptTag(new Page.AddScriptTagOptions().setContent(new org.springframework.core.io.ClassPathResource(asset)
                        .getContentAsString(java.nio.charset.StandardCharsets.UTF_8)));
            }
            page.addScriptTag(new Page.AddScriptTagOptions().setContent(Files.readString(Path.of("target/classes/static/js/modules/utils/PlacementInteractions.js"))));
            String bootstrapCss = new org.springframework.core.io.ClassPathResource(
                    "static/vendor/bootstrap/dist/css/bootstrap.min.css").getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
            String tools = org.jsoup.Jsoup.parse(Files.readString(Path.of(
                    "src/main/resources/templates/user/signrequests/includes/workspace.html")))
                    .getElementById("es-id-cross-tools_x").outerHtml();
            page.setContent("<div id='es-id-pdf' style='position:relative;width:800px;height:1000px'>"
                    + "<div id='es-id-page_1' class='es-pdf-page' page-num='1' style='width:800px;height:1000px'></div></div>"
                    + "<div id='es-id-add-sign-image'></div>" + tools + templates);
            page.addStyleTag(new Page.AddStyleTagOptions().setContent(bootstrapCss));
            page.addStyleTag(new Page.AddStyleTagOptions().setContent(Files.readString(Path.of("target/classes/static/css/layout.css"))));
            page.addStyleTag(new Page.AddStyleTagOptions().setContent(Files.readString(Path.of("src/main/resources/static/css/style.css"))));
            page.addStyleTag(new Page.AddStyleTagOptions().setContent("@font-face {font-family: 'LiberationSans-Regular'; src: url('/fonts/LiberationSans-Regular.ttf')}"));
            page.evaluate("document.fonts.load(\"16px LiberationSans-Regular\")");
            page.evaluate("""
                async () => {
                    const {SignRequestParams} = await import('/js/prototypes/SignRequestParams.js?version=@resource.version@');
                    const image = document.createElement('canvas');
                    image.width = 200;
                    image.height = 100;
                    window.testSignImages = [image.toDataURL('image/png').split(',')[1]];
                    window.createTestSignature = (id, model) => new SignRequestParams(false, model, id, 1, 1,
                        'Alice', 'Alice', false, true, false, false, null, false, window.testSignImages, 0, {}, 'signature', {}, 10, null);
                }
                """.replace("@resource.version@", PlaywrightTestSupport.resourceVersion()));
            page.evaluate("""
                () => {
                    sessionStorage.setItem('favoriteSignRequestParams', JSON.stringify({extraText: '', addExtra: false,
                        extraType: false, extraName: false, extraDate: false}));
                    window.freshPlacement = window.createTestSignature(32, {xPos: 50, yPos: 60,
                        extraType: false, extraName: false, extraDate: false, extraText: '', addExtra: false, addImage: true});
                    document.getElementById('es-id-extra-tools_32').classList.remove('d-none');
                }
                """);
            assertThat(page.locator("#es-id-text-extra_32")).hasCount(0);
            assertThat(page.locator("#es-sign-textpart-prefill-32-select")).hasCount(0);
            page.locator("#es-id-extra-text_32").click();
            assertThat(page.locator("#es-id-text-extra_32")).isVisible();
            assertThat(page.evaluate("window.freshPlacement.isExtraText")).isEqualTo(true);
            assertThat(page.locator("#es-sign-textpart-prefill-32-select")).isHidden();
            page.locator("#es-id-text-extra_32").click();
            assertThat(page.locator("#es-id-extra-tools_32")).isHidden();
            assertThat(page.locator("#es-id-display-more-tools_32")).hasAttribute("aria-expanded", "false");
            page.locator("#es-id-display-more-tools_32").click();
            assertThat(page.locator("#es-id-extra-tools_32")).isVisible();
            assertThat(page.locator("#es-id-display-more-tools_32")).hasAttribute("aria-expanded", "true");
            page.locator("#es-id-text-extra_32").click();
            assertThat(page.locator("#es-id-extra-tools_32")).isHidden();
            assertThat(page.locator("#es-id-display-more-tools_32")).hasAttribute("aria-expanded", "false");
            page.locator("#es-sign-textpart-prefill-32-select").selectOption("title");
            assertThat(page.locator("#es-id-text-extra_32")).hasValue("Director");
            page.locator("#es-sign-textpart-prefill-32-select").selectOption("department");
            assertThat(page.locator("#es-id-text-extra_32")).hasValue("Director\nResearch");
            assertThat(page.evaluate("window.freshPlacement.extraText")).isEqualTo("Director\nResearch");
            page.locator("#es-sign-textpart-prefill-32-select").focus();
            page.keyboard().press("ArrowDown");
            assertThat(page.locator("#es-id-text-extra_32")).hasValue("Director\nResearch\nDirector");
            assertThat(page.locator("#es-sign-textpart-prefill-32-select")).hasValue("");
            page.locator("#es-sign-textpart-prefill-32-select").selectOption("custom:Service [équipe]");
            assertThat(page.locator("#es-id-text-extra_32")).hasValue("Director\nResearch\nDirector\nInformatique");
            page.evaluate("window.freshPlacement.cross.remove()");
            page.evaluate("""
                () => {
                    sessionStorage.removeItem('favoriteSignRequestParams');
                    window.freshPlacement = window.createTestSignature(34, {xPos: 50, yPos: 60,
                        extraType: false, extraName: false, extraDate: false, extraText: 'Only text', addExtra: true, addImage: false});
                }
                """);
            assertThat(page.evaluate("window.freshPlacement.addImage")).isEqualTo(false);
            assertThat(page.locator("#es-id-text-extra_34")).isVisible();
            assertThat(page.locator("#es-sign-textpart-prefill-34-select")).isHidden();
            page.locator("#es-id-text-extra_34").focus();
            assertThat(page.locator("#es-sign-textpart-prefill-34-select")).isVisible();
            page.keyboard().press("Tab");
            assertThat(page.locator("#es-sign-textpart-prefill-34-select")).isFocused();
            assertThat(page.locator("#es-sign-textpart-prefill-34-select")).isVisible();
            page.keyboard().press("Shift+Tab");
            assertThat(page.locator("#es-id-text-extra_34")).isFocused();
            page.locator("#es-id-sign-drop_34").focus();
            assertThat(page.locator("#es-sign-textpart-prefill-34-select")).isHidden();
            page.locator("#es-id-text-extra_34").focus();
            assertThat(page.locator("#es-id-extra-tools_34 #es-sign-textpart-prefill-34-select")).hasCount(0);
            page.locator("#es-sign-textpart-prefill-34-select").selectOption("title");
            assertThat(page.locator("#es-id-text-extra_34")).hasValue("Only text\nDirector");
            assertThat(page.evaluate("""
                () => {
                    const field = document.getElementById('es-id-text-extra_34').getBoundingClientRect();
                    const prefill = document.getElementById('es-sign-textpart-prefill-34').getBoundingClientRect();
                    const selectElement = document.getElementById('es-sign-textpart-prefill-34-select');
                    const select = selectElement.getBoundingClientRect();
                    const marginTop = parseFloat(getComputedStyle(selectElement).marginTop) * select.height / selectElement.offsetHeight;
                    return Math.abs(prefill.top - field.bottom) <= 1 && Math.abs(prefill.left - field.left) <= 1
                        && Math.abs(prefill.top + marginTop - select.top) <= 0.1 && Math.abs(prefill.bottom - select.bottom) <= 0.1;
                }
                """)).isEqualTo(true);
            page.evaluate("window.freshPlacement.cross.remove()");
            page.evaluate("""
                async () => {
                    const {SignRequestParams} = await import('/js/prototypes/SignRequestParams.js?version=@resource.version@');
                    const model = {xPos: 50, yPos: 60, extraName: true, extraDate: true,
                        extraText: 'Existing', addExtra: true, addImage: true, signScale: 1};
                    window.realPlacement = new SignRequestParams(false, model, 31, 1, 1, 'Alice',
                        'Alice', true, true, false, false, null, false, window.testSignImages, 0, {}, 'signature', {}, 10, model);
                    window.realPlacement.tools.classList.remove('d-none');
                    document.getElementById('es-id-extra-tools_31').classList.remove('d-none');
                }
                """.replace("@resource.version@", PlaywrightTestSupport.resourceVersion()));
            page.evaluate("""
                () => {
                    for (const [flag, tool] of [['extraName', 'extra-name'], ['extraDate', 'extra-date'], ['extraType', 'extra-type']]) {
                        if (window.realPlacement[flag]) document.getElementById('es-id-' + tool + '_31').click();
                    }
                }
                """);
            assertThat(page.evaluate("window.realPlacement.isExtraText")).isEqualTo(true);
            assertThat(page.locator("#es-id-sign-extra-on-top_31")).isEnabled();
            assertThat(page.locator("#es-id-sign-extra-right_31")).isEnabled();
            page.locator("#es-id-sign-extra-right_31").click();
            assertThat(page.evaluate("window.realPlacement.extraOnTop")).isEqualTo(false);
            page.locator("#es-id-extra-text_31").click();
            assertThat(page.evaluate("window.realPlacement.isExtraText")).isEqualTo(false);
            assertThat(page.locator("#es-sign-textpart-prefill-31-select")).isHidden();
            assertThat(page.locator("#es-id-sign-extra-on-top_31")).isDisabled();
            assertThat(page.locator("#es-id-sign-extra-right_31")).isDisabled();
            page.locator("#es-id-extra-text_31").click();
            assertThat(page.locator("#es-id-sign-extra-on-top_31")).isEnabled();
            assertThat(page.locator("#es-id-sign-extra-right_31")).isEnabled();
            page.locator("#es-id-sign-extra-on-top_31").click();
            assertThat(page.evaluate("window.realPlacement.extraOnTop")).isEqualTo(true);
            page.evaluate("document.getElementById('es-id-extra-name_31').click(); document.getElementById('es-id-extra-date_31').click()");
            page.locator("#es-id-text-extra_31").focus();
            assertThat(page.locator("#es-sign-textpart-prefill-31-select")).isVisible();
            page.locator("#es-sign-textpart-prefill-31-select").selectOption("title");
            assertThat(page.locator("#es-id-text-extra_31")).hasValue("Existing\nDirector");
            assertThat(page.evaluate("window.realPlacement.extraText")).isEqualTo("Existing\nDirector");
            page.evaluate("""
                async () => {
                    const {SignRequestParams} = await import('/js/prototypes/SignRequestParams.js?version=@resource.version@');
                    const signatureFontSize = window.realPlacement.fontSize;
                    const signatureTextSize = getComputedStyle(document.getElementById('es-id-text-extra_31')).fontSize;
                    const inserted = new SignRequestParams(false, null, 41, 1, 1,
                        'Alice', 'Alice', false, false, false, false, null, false, window.testSignImages, 0, {},
                        'signature', {defaultFontSize: 14}, 10, null);
                    inserted.turnToText();
                    window.insertedTextFontSize = inserted.fontSize;
                    window.insertedTextRenderedFontSize = getComputedStyle(inserted.textareaPart).fontSize;
                    inserted.cross.remove();
                    const snapshot = {fontSize: 11, textPart: 'Existing', signWidth: 160, signHeight: 30, signScale: 1};
                    const restored = new SignRequestParams(false, snapshot, 42, 1, 1,
                        'Alice', 'Alice', false, false, false, false, null, false, window.testSignImages, 0, {},
                        'signature', {defaultFontSize: 14}, 10, snapshot);
                    restored.turnToText(snapshot);
                    window.restoredTextFontSize = restored.fontSize;
                    window.restoredTextRenderedFontSize = getComputedStyle(restored.textareaPart).fontSize;
                    restored.cross.remove();
                    window.signatureTextSizeUnchanged = window.realPlacement.fontSize === signatureFontSize
                        && getComputedStyle(document.getElementById('es-id-text-extra_31')).fontSize === signatureTextSize;
                    // Keep the 16px reference size for the PDF/browser rendering comparison below.
                    window.annotation = new SignRequestParams(false, null, 33, 1, 1,
                        'Alice', 'Alice', false, false, false, false, null, false, window.testSignImages, 0, {},
                        'signature', {defaultFontSize: 22}, 10, null);
                    window.annotation.turnToText();
                }
                """.replace("@resource.version@", PlaywrightTestSupport.resourceVersion()));
            assertThat(page.evaluate("window.insertedTextFontSize")).isEqualTo(10);
            assertThat(page.evaluate("window.insertedTextRenderedFontSize")).isEqualTo("10px");
            assertThat(page.evaluate("window.restoredTextFontSize")).isEqualTo(11);
            assertThat(page.evaluate("window.restoredTextRenderedFontSize")).isEqualTo("11px");
            assertThat(page.evaluate("window.signatureTextSizeUnchanged")).isEqualTo(true);
            assertThat(page.locator("#es-id-text-part_33")).hasCount(1);
            assertThat(page.locator("#es-sign-textpart-prefill-33-select")).isHidden();
            page.locator("#es-id-text-part_33").focus();
            assertThat(page.locator("#es-sign-textpart-prefill-33-select")).isVisible();
            page.locator("#es-sign-textpart-prefill-33-select").selectOption("department");
            assertThat(page.evaluate("window.annotation.textPart")).isEqualTo("Research");
            assertThat(page.evaluate("""
                () => {
                    const field = document.getElementById('es-id-text-part_33').getBoundingClientRect();
                    const prefill = document.getElementById('es-sign-textpart-prefill-33').getBoundingClientRect();
                    const cross = window.annotation.cross;
                    const height = cross.offsetHeight;
                    document.getElementById('es-sign-textpart-prefill-33').classList.add('d-none');
                    const unchanged = height === cross.offsetHeight;
                    document.getElementById('es-sign-textpart-prefill-33').classList.remove('d-none');
                    return unchanged && Math.abs(prefill.top - field.bottom) <= 1;
                }
                """)).isEqualTo(true);
            page.evaluate("window.annotation.lock()");
            assertThat(page.locator("#es-sign-textpart-prefill-33-select")).isHidden();
            assertThat(page.locator("#es-id-text-part_33")).not().isFocused();
            page.locator("#es-id-cross_33").click();
            page.evaluate("window.textCopyCount = 0; window.annotation.addEventListener('clipboard', request => {window.textCopyCount++; request.handled = true;})");
            page.keyboard().press("Control+c");
            assertThat(page.evaluate("window.textCopyCount")).isEqualTo(1);
            assertThat(page.locator("#es-id-text-part_33")).not().isFocused();
            assertThat(page.locator("#es-id-cross_33")).isFocused();
            assertThat(page.evaluate("""
                    () => Konva.stages.find(stage => stage.container().parentElement?.id === 'es-id-cross_33')
                        .findOne('Transformer').enabledAnchors().includes('middle-right')
                    """)).isEqualTo(true);
            page.locator("#es-id-cross_33").click();
            assertThat(page.locator("#es-id-text-part_33")).isFocused();
            page.keyboard().press("Control+c");
            assertThat(page.evaluate("window.textCopyCount")).isEqualTo(1);
            page.locator("#es-id-text-part_33").fill("First line\nSecond line\n");
            assertThat(page.evaluate("window.annotation.textPart")).isEqualTo("First line\nSecond line\n");
            try (org.apache.pdfbox.pdmodel.PDDocument document = new org.apache.pdfbox.pdmodel.PDDocument();
                 java.io.InputStream fontStream = Files.newInputStream(Path.of("src/main/resources/static/fonts/LiberationSans-Regular.ttf"))) {
                org.apache.pdfbox.pdmodel.font.PDFont font = org.apache.pdfbox.pdmodel.font.PDType0Font.load(document, fontStream);
                double fontSize = ((Number) page.evaluate("window.annotation.fontSize")).doubleValue();
                double pdfWidth = Math.max(font.getStringWidth("First line"), font.getStringWidth("Second line")) / 1000 * fontSize;
                assertThat(((Number) page.evaluate("window.annotation.signWidth")).doubleValue()).isGreaterThan(pdfWidth + 2);
                page.locator("#es-id-text-part_33").evaluate("element => element.blur()");
                java.awt.image.BufferedImage browserText = javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(
                        page.locator("#es-id-text-part_33").screenshot()));
                org.apache.pdfbox.pdmodel.PDPage pdfPage = new org.apache.pdfbox.pdmodel.PDPage(
                        new org.apache.pdfbox.pdmodel.common.PDRectangle(browserText.getWidth(), browserText.getHeight()));
                document.addPage(pdfPage);
                try (org.apache.pdfbox.pdmodel.PDPageContentStream stream = new org.apache.pdfbox.pdmodel.PDPageContentStream(document, pdfPage)) {
                    stream.beginText();
                    stream.setFont(font, (float) fontSize);
                    stream.newLineAtOffset(1, browserText.getHeight() - (float) fontSize - 1);
                    stream.showText("First line");
                    stream.newLineAtOffset(0, -(float) fontSize * 1.2f);
                    stream.showText("Second line");
                    stream.endText();
                }
                int[] browserBounds = textInkBounds(browserText);
                int[] pdfBounds = textInkBounds(new org.apache.pdfbox.rendering.PDFRenderer(document).renderImage(0));
                for (int coordinate = 0; coordinate < browserBounds.length; coordinate++) {
                    assertThat(Math.abs(browserBounds[coordinate] - pdfBounds[coordinate])).isLessThanOrEqualTo(2);
                }

            }
            double textHeight = ((Number) page.evaluate("window.annotation.signHeight")).doubleValue();
            page.locator("#es-id-text-part_33").fill("x".repeat(2000));
            assertThat(page.locator("#es-id-text-part_33")).hasValue("First line\nSecond line\n");
            assertThat(((Number) page.evaluate("window.annotation.signHeight")).doubleValue()).isEqualTo(textHeight);
            page.evaluate("window.annotation.lock()");
            page.locator("#es-id-cross_33").click();
            page.waitForFunction("() => Konva.stages.find(stage => stage.container().parentElement?.id === 'es-id-cross_33').findOne('Transformer').resizeEnabled()");
            page.evaluate("document.querySelectorAll('.es-cross').forEach(element => { if (element.id !== 'es-id-cross_33') element.style.display = 'none'; })");
            com.microsoft.playwright.options.BoundingBox handle = anchorBounds(page, "es-id-cross_33", "middle-right");
            Map<?, ?> nativeHit = (Map<?, ?>) page.evaluate("""
                    point => {
                        const element = document.getElementById('es-id-cross_33');
                        const stage = Konva.stages.find(stage => stage.container().parentElement === element);
                        const bounds = stage.container().getBoundingClientRect();
                        const position = {x: (point.x - bounds.left) * stage.width() / bounds.width,
                            y: (point.y - bounds.top) * stage.height() / bounds.height};
                        const anchor = stage.findOne('.middle-right');
                        const hit = stage.getIntersection(position);
                        return {resize: stage.findOne('Transformer').resizeEnabled(),
                            anchorListening: anchor.listening(), layerListening: stage.getLayers()[0].listening(),
                            anchor: anchor.name(), hit: hit?.name() ?? null, position};
                    }
                    """, Map.of("x", handle.x + handle.width / 2,
                            "y", handle.y + handle.height / 2));
            assertThat(nativeHit.get("resize")).isEqualTo(true);
            assertThat(nativeHit.get("hit")).isEqualTo(nativeHit.get("anchor"));
            double oldWidth = ((Number) page.evaluate("window.annotation.signWidth")).doubleValue();
            page.mouse().move(handle.x + handle.width / 2, handle.y + handle.height / 2);
            page.mouse().down();
            page.mouse().move(handle.x + handle.width / 2 + 60, handle.y + handle.height / 2, new com.microsoft.playwright.Mouse.MoveOptions().setSteps(5));
            page.mouse().up();
            assertThat(((Number) page.evaluate("window.annotation.signWidth")).doubleValue()).isGreaterThan(oldWidth + 40);
            assertThat(((Number) page.evaluate("window.annotation.signHeight")).doubleValue()).isEqualTo(textHeight);
            for (double zoom : new double[]{0.8, 1.25, 1.75}) {
                page.evaluate("zoom => { document.body.style.zoom = zoom; window.annotation.changeSignSize(null); }", zoom);
                assertThat(((Number) page.evaluate("window.annotation.signHeight")).doubleValue()).isEqualTo(textHeight);
                assertThat(page.locator("#es-id-text-part_33")).hasAttribute("wrap", "off");
            }
            page.evaluate("document.body.style.zoom = 1");
            page.locator("#es-id-text-part_33").focus();
            page.locator("#es-id-text-part_33").fill("alpha beta gamma delta epsilon");
            page.evaluate("window.annotation.lock()");
            page.locator("#es-id-cross_33").click();
            page.waitForFunction("() => Konva.stages.find(stage => stage.container().parentElement?.id === 'es-id-cross_33').findOne('Transformer').resizeEnabled()");
            com.microsoft.playwright.options.BoundingBox shrinkHandle = anchorBounds(page, "es-id-cross_33", "middle-right");
            page.mouse().move(shrinkHandle.x + shrinkHandle.width / 2, shrinkHandle.y + shrinkHandle.height / 2);
            page.mouse().down();
            page.mouse().move(shrinkHandle.x + shrinkHandle.width / 2 - 130, shrinkHandle.y + shrinkHandle.height / 2,
                    new com.microsoft.playwright.Mouse.MoveOptions().setSteps(5));
            page.mouse().up();
            assertThat(page.evaluate("window.annotation.textPart")).isEqualTo("alpha beta gamma delta epsilon");
            assertThat(page.locator("#es-id-text-part_33").inputValue()).contains("\n");
            assertThat(((Number) page.evaluate("window.annotation.signHeight")).doubleValue()).isGreaterThan(40);
            page.evaluate("""
                () => {
                    const field = document.getElementById('es-id-text-part_33');
                    field.focus();
                    field.select();
                    const clipboard = new DataTransfer();
                    field.dispatchEvent(new ClipboardEvent('copy', {clipboardData: clipboard, bubbles: true, cancelable: true}));
                    window.copiedAnnotationText = clipboard.getData('text/plain');
                    const cursor = field.value.indexOf('\\n') + 1;
                    const sourceCursor = window.annotation.textPart.indexOf(' ', window.annotation.textPart.indexOf(' ') + 1) + 1;
                    window.expectedAfterBackspace = window.annotation.textPart.slice(0, sourceCursor - 1)
                        + window.annotation.textPart.slice(sourceCursor);
                    field.setSelectionRange(cursor, cursor);
                }
                """);
            assertThat(page.evaluate("window.copiedAnnotationText")).isEqualTo("alpha beta gamma delta epsilon");
            page.locator("#es-id-text-part_33").press("Backspace");
            assertThat(page.evaluate("window.annotation.textPart")).isEqualTo(page.evaluate("window.expectedAfterBackspace"));

            page.locator("#es-id-text-part_33").focus();
            page.locator("#es-id-text-part_33").press("End");
            page.keyboard().insertText("!");
            assertThat((String) page.evaluate("window.annotation.textPart")).doesNotContain("\n").contains("!");
            page.evaluate("window.annotation.lock()");
            page.locator("#es-id-cross_33").click();
            page.waitForFunction("() => Konva.stages.find(stage => stage.container().parentElement?.id === 'es-id-cross_33').findOne('Transformer').resizeEnabled()");
            com.microsoft.playwright.options.BoundingBox growHandle = anchorBounds(page, "es-id-cross_33", "middle-right");
            page.mouse().move(growHandle.x + growHandle.width / 2, growHandle.y + growHandle.height / 2);
            page.mouse().down();
            page.mouse().move(growHandle.x + growHandle.width / 2 + 250, growHandle.y + growHandle.height / 2,
                    new com.microsoft.playwright.Mouse.MoveOptions().setSteps(5));
            page.mouse().up();
            assertThat(page.locator("#es-id-text-part_33").inputValue()).doesNotContain("\n");

            com.microsoft.playwright.options.BoundingBox westHandle = anchorBounds(page, "es-id-cross_33", "middle-left");
            page.mouse().move(westHandle.x + westHandle.width / 2, westHandle.y + westHandle.height / 2);
            page.mouse().down();
            page.mouse().move(0, westHandle.y + westHandle.height / 2, new com.microsoft.playwright.Mouse.MoveOptions().setSteps(5));
            page.mouse().up();
            assertThat(page.evaluate("""
                () => {
                    const text = window.annotation.cross.getBoundingClientRect();
                    const page = document.getElementById('es-id-page_1').getBoundingClientRect();
                    return text.left >= page.left && text.right <= page.right
                        && text.top >= page.top && text.bottom <= page.bottom;
                }
                """)).isEqualTo(true);

            com.microsoft.playwright.options.BoundingBox textBox = page.locator("#es-id-cross_33").boundingBox();
            page.mouse().move(textBox.x + textBox.width / 2, textBox.y + textBox.height / 2);
            page.mouse().down();
            page.mouse().move(-100, -100, new com.microsoft.playwright.Mouse.MoveOptions().setSteps(5));
            page.mouse().up();
            assertThat(page.evaluate("window.annotation.xPos")).isEqualTo(0);
            assertThat(page.evaluate("window.annotation.yPos")).isEqualTo(0);
            page.evaluate("window.annotation.cross.click()");
            page.locator("#es-id-text-part_33").focus();
            assertThat(page.locator("#es-sign-textpart-prefill-33-select")).isVisible();
            assertThat(page.evaluate("""
                () => {
                    const edgeText = new window.annotation.constructor(false, null, 35, 1, 1,
                        'Alice', 'Alice', false, false, false, false, null, false, window.testSignImages, 0, {}, 'signature', {}, 10, null);
                    Object.assign(edgeText.cross.style, {left: '790px', top: '990px'});
                    edgeText.turnToText();
                    const text = edgeText.cross.getBoundingClientRect();
                    const page = document.getElementById('es-id-page_1').getBoundingClientRect();
                    const fits = text.left >= page.left && text.right <= page.right
                        && text.top >= page.top && text.bottom <= page.bottom;
                    edgeText.cross.remove();
                    return fits;
                }
                """)).isEqualTo(true);
            page.setViewportSize(1280, 2200);
            page.evaluate("""
                () => {
                    const secondPage = document.createElement('div');
                    secondPage.id = 'es-id-page_2';
                    secondPage.className = 'es-pdf-page';
                    secondPage.setAttribute('page-num', '2');
                    Object.assign(secondPage.style, {position: 'absolute', top: '1020px', width: '800px', height: '1000px'});
                    document.getElementById('es-id-pdf').append(secondPage);
                    document.getElementById('es-id-pdf').style.height = '2020px';
                    window.annotation.textareaPart.blur();
                    window.annotation.textareaPart.style.pointerEvents = 'none';
                }
                """);
            for (int mode : new int[]{-5, 0, -1, -2, -3, -4}) {
                page.evaluate("""
                    mode => {
                        window.transferAnnotation = window.annotation;
                        if (mode !== -5) {
                            const model = {xPos: 200, yPos: 240, signWidth: 80, signHeight: 40, signScale: 1,
                                signImageNumber: mode, addExtra: false, addImage: true, extraText: ''};
                            window.transferAnnotation = new window.annotation.constructor(false, model, 38, 1, 1,
                                'Alice', 'Alice', false, false, false, false, null, false, window.testSignImages, 0, {}, 'signature', {}, 10, null);
                            transferAnnotation.restorePlacementAppearance(model);
                            transferAnnotation.activatePlacement();
                            window.annotation.cross.style.display = 'none';
                        }
                    }
                    """, mode);
                String crossSelector = "#es-id-cross_33";
                if (mode != -5) {
                    crossSelector = "#es-id-cross_38";
                }
                for (int targetPage : new int[]{2, 1}) {
                    com.microsoft.playwright.options.BoundingBox source = page.locator(crossSelector).boundingBox();
                    com.microsoft.playwright.options.BoundingBox destination = page.locator("#es-id-page_" + targetPage).boundingBox();
                    page.mouse().move(source.x + source.width / 2, source.y + source.height / 2);
                    page.mouse().down();
                    page.mouse().move(destination.x + 200, destination.y + 200,
                            new com.microsoft.playwright.Mouse.MoveOptions().setSteps(15));
                    page.mouse().up();
                    assertThat(page.locator(crossSelector)).hasAttribute("page", String.valueOf(targetPage));
                    assertThat(((Number) page.evaluate("window.transferAnnotation.signPageNumber")).intValue()).isEqualTo(targetPage);
                    assertThat(((Number) page.evaluate("window.transferAnnotation.yPos")).doubleValue()).isBetween(0.0, 300.0);
                }
                assertThat(page.evaluate("window.transferAnnotation.inside")).isEqualTo(true);
                if (mode == 0) {
                    page.evaluate("window.transferAnnotation.cross.style.width = '900px'");
                    com.microsoft.playwright.options.BoundingBox oversized = page.locator(crossSelector).boundingBox();
                    page.mouse().move(oversized.x + 30, oversized.y + oversized.height / 2);
                    page.mouse().down();
                    page.mouse().move(oversized.x + 80, oversized.y + oversized.height / 2,
                            new com.microsoft.playwright.Mouse.MoveOptions().setSteps(5));
                    page.mouse().up();
                    assertThat(page.evaluate("window.transferAnnotation.inside")).isEqualTo(false);
                    assertThat(page.evaluate("window.transferAnnotation.cross.style.backgroundColor"))
                            .isEqualTo("var(--color-rgba-255-151-151-05)");
                }
                if (mode != -5) {
                    page.evaluate("transferAnnotation.destroy(); transferAnnotation.cross.remove(); window.annotation.cross.style.display = ''");
                }
            }
            page.evaluate("document.getElementById('es-id-page_2').remove(); document.getElementById('es-id-pdf').style.height = '1000px'");
            page.setViewportSize(1280, 720);
            page.evaluate("""
                () => {
                    document.querySelectorAll('.es-cross').forEach(element => element.style.display = 'none');
                    const model = {xPos: 200, yPos: 240, signWidth: 20, signHeight: 20, signScale: 1,
                        signImageNumber: -1, addExtra: false, addImage: false, extraText: ''};
                    window.checkAnnotation = new window.annotation.constructor(false, model, 36, 1, 1,
                        'Alice', 'Alice', false, false, false, false, null, false, window.testSignImages, 0, {}, 'signature', {}, 10, null);
                    checkAnnotation.restorePlacementAppearance(model);
                    checkAnnotation.activatePlacement();
                }
                """);
            for (int gesture = 0; gesture < 3; gesture++) {
                com.microsoft.playwright.options.BoundingBox check = page.locator("#es-id-cross_36").boundingBox();
                double pointerX = check.x + check.width / 2;
                double pointerY = check.y + check.height / 2;
                page.mouse().move(pointerX, pointerY);
                page.mouse().down();
                for (int motion = 1; motion <= 8; motion++) {
                    page.mouse().move(pointerX + motion * 3, pointerY + motion * 2);
                    com.microsoft.playwright.options.BoundingBox moved = page.locator("#es-id-cross_36").boundingBox();
                    org.junit.jupiter.api.Assertions.assertEquals(check.x + motion * 3, moved.x, 0.75);
                    org.junit.jupiter.api.Assertions.assertEquals(check.y + motion * 2, moved.y, 0.75);
                    org.junit.jupiter.api.Assertions.assertEquals(check.width, moved.width, 0.1);
                    org.junit.jupiter.api.Assertions.assertEquals(check.height, moved.height, 0.1);
                }
                page.mouse().up();
                assertThat(page.evaluate("checkAnnotation.signWidth")).isEqualTo(20);
                assertThat(page.evaluate("checkAnnotation.signHeight")).isEqualTo(20);
            }
            page.evaluate("""
                async () => {
                    document.querySelectorAll('.es-cross').forEach(element => element.style.display = 'none');
                    const model = {xPos: 200, yPos: 240, signWidth: 200, signHeight: 100, signScale: 1,
                        signImageNumber: 0, addExtra: true, addImage: true, extraText: 'Existing',
                        extraType: false, extraName: false, extraDate: false};
                    window.dragSignature = new window.annotation.constructor(false, model, 37, 1, 1,
                        'Alice', 'Alice', true, true, false, false, null, false, window.testSignImages, 0, {}, 'signature', {}, 10, model);
                    await dragSignature.changeSignImage(0);
                    dragSignature.restorePlacementAppearance(model);
                    dragSignature.activatePlacement();
                }
                """);
            assertThat(page.evaluate("""
                async () => {
                    const {SignPlacementController} = await import('/js/modules/ui/signrequests/SignPlacementController.js?version=@resource.version@');
                    const placements = [annotation, dragSignature, checkAnnotation];
                    const controller = Object.assign(Object.create(SignPlacementController.prototype), {
                        signRequestParamses: new Map(placements.map(item => [item.id, item]))
                    });
                    for (const scale of [0.5, 0.75, 1, 1.25, 1.5]) {
                        const page = document.getElementById('es-id-page_1');
                        page.style.width = `${800 * scale}px`;
                        page.style.height = `${1000 * scale}px`;
                        for (const item of placements) {
                            item.cross.style.display = '';
                            item.xPos = 201;
                            item.yPos = 241;
                            item.updateScale(scale);
                            item.restorePlacementAppearance({signWidth: item.signWidth / item.signScale,
                                signHeight: item.signHeight / item.signScale});
                            item.lock();
                        }
                        const geometry = () => placements.map(item => {
                            const rect = item.cross.getBoundingClientRect();
                            return [rect.x, rect.y, rect.width, rect.height];
                        });
                        const before = JSON.stringify(geometry());
                        // Moving another SRP schedules a draft save for every placement.
                        controller.buildDraftSignRequestParams();
                        controller.buildDraftSignRequestParams();
                        if (before !== JSON.stringify(geometry())) return false;
                    }
                    for (const item of placements) {
                        item.updateScale(1);
                        item.cross.style.display = 'none';
                    }
                    dragSignature.cross.style.display = '';
                    dragSignature.activatePlacement();
                    return true;
                }
                """.replace("@resource.version@", PlaywrightTestSupport.resourceVersion()))).isEqualTo(true);
            for (double signatureScale : new double[]{0.5, 1, 1.5}) {
                page.evaluate("""
                    scale => {
                        const page = document.getElementById('es-id-page_1');
                        page.style.width = `${800 * scale}px`;
                        page.style.height = `${1000 * scale}px`;
                        const pdf = document.getElementById('es-id-pdf');
                        pdf.style.height = `${1000 * scale}px`;
                        pdf.style.alignItems = 'center';
                        if (scale > 1) pdf.style.alignItems = 'flex-start';
                        dragSignature.updateScale(scale);
                    }
                    """, signatureScale);
                for (int gesture = 0; gesture < 3; gesture++) {
                    com.microsoft.playwright.options.BoundingBox signature = page.locator("#es-id-cross_37").boundingBox();
                    double pointerX = signature.x + signature.width / 3;
                    double pointerY = signature.y + signature.height / 3;
                    page.mouse().move(pointerX, pointerY);
                    page.mouse().down();
                    for (int motion = 1; motion <= 8; motion++) {
                        page.mouse().move(pointerX + motion * 3, pointerY + motion * 2);
                        com.microsoft.playwright.options.BoundingBox moved = page.locator("#es-id-cross_37").boundingBox();
                        org.junit.jupiter.api.Assertions.assertEquals(signature.x + motion * 3, moved.x, 0.75);
                        org.junit.jupiter.api.Assertions.assertEquals(signature.y + motion * 2, moved.y, 0.75);
                        org.junit.jupiter.api.Assertions.assertEquals(signature.width, moved.width, 0.1);
                        org.junit.jupiter.api.Assertions.assertEquals(signature.height, moved.height, 0.1);
                    }
                    page.mouse().up();
                }
            }
            page.evaluate("""
                () => {
                    document.querySelectorAll('.es-cross').forEach(element => element.style.display = 'none');
                    const model = {xPos: 200, yPos: 240, signWidth: 40, signHeight: 20, signScale: 0.25,
                        signImageNumber: -4, addExtra: false, addImage: false, extraText: ''};
                    window.lineAnnotation = new window.annotation.constructor(false, model, 39, 1, 1,
                        'Alice', 'Alice', false, false, false, false, null, false, window.testSignImages, 0, {}, 'signature', {}, 10, null);
                    lineAnnotation.restorePlacementAppearance(model);
                    lineAnnotation.activatePlacement();
                }
                """);
            com.microsoft.playwright.options.BoundingBox line = page.locator("#es-id-cross_39").boundingBox();
            com.microsoft.playwright.options.BoundingBox lineHandle = anchorBounds(page, "es-id-cross_39", "middle-right");
            page.mouse().move(lineHandle.x + lineHandle.width / 2, lineHandle.y + lineHandle.height / 2);
            page.mouse().down();
            page.mouse().move(lineHandle.x + lineHandle.width / 2 + 250, lineHandle.y + lineHandle.height / 2,
                    new Mouse.MoveOptions().setSteps(16));
            page.mouse().up();
            com.microsoft.playwright.options.BoundingBox stretchedLine = page.locator("#es-id-cross_39").boundingBox();
            org.junit.jupiter.api.Assertions.assertEquals(line.width + 250, stretchedLine.width, 0.75);
            org.junit.jupiter.api.Assertions.assertEquals(line.height, stretchedLine.height, 0.1);
            org.junit.jupiter.api.Assertions.assertEquals(1, ((Number) page.evaluate("lineAnnotation.getAnnotationStrokeWidth()")).doubleValue(), 0.001);
            assertThat(page.locator("#es-id-vector-thicker_39")).isDisabled();
            page.evaluate("lineAnnotation.setAnnotationStrokeWidth(1000)");
            org.junit.jupiter.api.Assertions.assertEquals(1, ((Number) page.evaluate("lineAnnotation.getAnnotationStrokeWidth()")).doubleValue(), 0.001);
            org.junit.jupiter.api.Assertions.assertEquals(line.height, page.locator("#es-id-cross_39").boundingBox().height, 0.1,
                    "increasing thickness must respect the existing height of the line");
            assertThat(page.locator("#es-id-vector-thicker_39")).isDisabled();
            page.evaluate("""
                () => {
                    lineAnnotation.restorePlacementAppearance({signWidth: lineAnnotation.signWidth / lineAnnotation.signScale,
                        signHeight: 80, strokeWidth: null});
                }
                """);
            assertThat(page.locator("#es-id-vector-thicker_39")).isEnabled();
            assertThat(page.locator("#es-id-vector-thickness_39")).hasCount(0);
            page.locator("#es-id-vector-thicker_39").hover();
            com.microsoft.playwright.options.BoundingBox thickerBefore = page.locator("#es-id-vector-thicker_39").boundingBox();
            page.locator("#es-id-vector-thicker_39").click();
            com.microsoft.playwright.options.BoundingBox thickerAfter = page.locator("#es-id-vector-thicker_39").boundingBox();
            org.junit.jupiter.api.Assertions.assertEquals(thickerBefore.x, thickerAfter.x, 0.1,
                    "changing the counter must not move the plus button horizontally");
            org.junit.jupiter.api.Assertions.assertEquals(thickerBefore.y, thickerAfter.y, 0.1,
                    "changing thickness must not move the plus button vertically");
            com.microsoft.playwright.options.BoundingBox thinner = page.locator("#es-id-vector-thinner_39").boundingBox();
            org.junit.jupiter.api.Assertions.assertTrue(thickerAfter.x - thinner.x - thinner.width <= 1,
                    "thickness buttons must remain adjacent");
            org.junit.jupiter.api.Assertions.assertEquals(2.5, ((Number) page.evaluate("lineAnnotation.strokeWidth")).doubleValue(), 0.001);
            assertThat(page.evaluate("lineAnnotation.signHeight >= lineAnnotation.strokeWidth + 4")).isEqualTo(true);
            assertThat(page.evaluate("""
                async () => {
                    const {SignPlacementController} = await import('/js/modules/ui/signrequests/SignPlacementController.js?version=@resource.version@');
                    const snapshot = SignPlacementController.prototype.buildSignRequestParamsSnapshot.call({}, lineAnnotation);
                    const restored = new window.annotation.constructor(false, snapshot, 40, 1, 1,
                        'Alice', 'Alice', false, false, false, false, null, false, window.testSignImages, 0, {}, 'signature', {}, 10, null);
                    restored.restorePlacementAppearance(snapshot);
                    const result = snapshot.strokeWidth === 2.5 && restored.strokeWidth === 2.5;
                    restored.cross.remove();
                    return result;
                }
                """.replace("@resource.version@", PlaywrightTestSupport.resourceVersion()))).isEqualTo(true);
            page.locator("#es-id-vector-thinner_39").click();
            org.junit.jupiter.api.Assertions.assertEquals(2, ((Number) page.evaluate("lineAnnotation.strokeWidth")).doubleValue(), 0.001);
            for (int click = 0; click < 6; click++) {
                com.microsoft.playwright.options.BoundingBox before = page.locator("#es-id-vector-thicker_39").boundingBox();
                page.locator("#es-id-vector-thicker_39").click();
                com.microsoft.playwright.options.BoundingBox after = page.locator("#es-id-vector-thicker_39").boundingBox();
                org.junit.jupiter.api.Assertions.assertEquals(before.x, after.x, 0.1);
                org.junit.jupiter.api.Assertions.assertEquals(before.y, after.y, 0.1);
            }
            page.evaluate("lineAnnotation.setAnnotationStrokeWidth(1000)");
            assertThat(page.locator("#es-id-vector-thicker_39")).isDisabled();
            com.microsoft.playwright.options.BoundingBox limitBox = page.locator("#es-id-cross_39").boundingBox();
            page.evaluate("lineAnnotation.setAnnotationStrokeWidth(2000)");
            com.microsoft.playwright.options.BoundingBox sameBox = page.locator("#es-id-cross_39").boundingBox();
            org.junit.jupiter.api.Assertions.assertEquals(limitBox.height, sameBox.height, 0.1);
            org.junit.jupiter.api.Assertions.assertEquals(limitBox.y, sameBox.y, 0.1);
            page.evaluate("lineAnnotation.setAnnotationStrokeWidth(0.001)");
            assertThat(page.locator("#es-id-vector-thinner_39")).isDisabled();
            assertThat(page.locator("#es-id-vector-thicker_39")).isEnabled();
            page.evaluate("""
                () => {
                    lineAnnotation.strokeWidth = 64;
                    lineAnnotation.restorePlacementAppearance({signWidth: 40, signHeight: 20, strokeWidth: 64});
                }
                """);
            assertThat(page.locator("#es-id-vector-thicker_39")).isDisabled();
            org.junit.jupiter.api.Assertions.assertEquals(1, ((Number) page.evaluate("lineAnnotation.getAnnotationStrokeWidth()")).doubleValue(), 0.001);
            for (int image : new int[]{-1, -2, -3}) {
                for (int size : new int[]{8, 20, 80}) {
                    for (int scale : new int[]{1, 2}) {
                        page.evaluate("""
                            input => {
                                const model = {xPos: 200, yPos: 240, signWidth: input.size, signHeight: input.size,
                                    signScale: input.scale, signImageNumber: input.image,
                                    addExtra: false, addImage: false, extraText: ''};
                                window.vector = new window.annotation.constructor(false, model, 38, 1, 1,
                                    'Alice', 'Alice', false, false, false, false, null, false, window.testSignImages, 0, {}, 'signature', {}, 10, null);
                                vector.restorePlacementAppearance(model);
                            }
                            """, Map.of("image", image, "size", size, "scale", scale));
                        page.waitForFunction("document.getElementById('es-id-vector-annotation_38').firstElementChild.getBBox().width > 0");
                        assertThat(page.evaluate("""
                            image => {
                                const svg = document.getElementById('es-id-vector-annotation_38');
                                const box = svg.firstElementChild.getBBox();
                                const width = svg.viewBox.baseVal.width;
                                const height = svg.viewBox.baseVal.height;
                                const margins = [box.x, width - box.x - box.width, box.y, height - box.y - box.height];
                                let ratio = 1;
                                if (image === -1) ratio = 300 / 205;
                                if (image === -4) ratio = 300 / 26;
                                return margins.every(margin => margin >= 1.99)
                                    && Math.abs(Math.min(...margins) - 2) < 0.01
                                    && Math.abs(box.width / box.height - ratio) < 0.01;
                            }
                            """, image)).isEqualTo(true);
                        page.evaluate("vector.cross.remove()");
                    }
                }
            }
            page.evaluate("""
                () => {
                    document.querySelectorAll('.es-cross').forEach(element => element.style.display = 'none');
                    const model = {xPos: 80, yPos: 100, extraType: true, extraName: true, extraDate: true,
                        extraText: 'Signature', addExtra: true, addImage: true, signScale: 1};
                    window.alignedSignature = new window.annotation.constructor(false, model, 41, 1, 1,
                        'David Lemaignent', 'David Lemaignent', true, true, false, false, null, false,
                        window.testSignImages, 0, {}, 'signature', {}, 10, model);
                }
                """);
            for (String layout : new String[]{"top", "right"}) {
                String layoutButton = "es-id-sign-extra-on-top_41";
                if (layout.equals("right")) layoutButton = "es-id-sign-extra-right_41";
                page.evaluate("id => document.getElementById(id).click()", layoutButton);
                for (double scale : new double[]{0.5, 1, 1.5}) {
                    page.evaluate("scale => alignedSignature.updateScale(scale)", scale);
                    for (boolean locked : new boolean[]{false, true}) {
                        page.evaluate("locked => { if (locked) alignedSignature.lock(); else alignedSignature.activatePlacement(); }", locked);
                        assertExtraLinesAligned(page);
                    }
                }
                page.evaluate("alignedSignature.updateScale(1); alignedSignature.activatePlacement()");
                com.microsoft.playwright.options.BoundingBox resize = anchorBounds(page, "es-id-cross_41", "bottom-right");
                page.mouse().move(resize.x + resize.width / 2, resize.y + resize.height / 2);
                page.mouse().down();
                page.mouse().move(resize.x + resize.width / 2 + 30, resize.y + resize.height / 2 + 20,
                        new Mouse.MoveOptions().setSteps(8));
                page.mouse().up();
                assertExtraLinesAligned(page);
                page.evaluate("document.getElementById('es-id-pdf').style.zoom = '1.25'");
                assertExtraLinesAligned(page);
                page.evaluate("document.getElementById('es-id-pdf').style.zoom = ''");
            }
            org.esupportail.esupsignature.entity.WorkflowStep step = new org.esupportail.esupsignature.entity.WorkflowStep();
            step.setId(77L);
            org.esupportail.esupsignature.entity.SignRequestParams forced = new org.esupportail.esupsignature.entity.SignRequestParams();
            forced.setExtraText("Fixed text");
            step.setForceSignRequestParams(forced);
            context.setVariable("workflowStep", step);
            page.setContent(engine.process("admin/workflows/cards/forced-signature-params", Set.of("forced-signature-params"), context));
            assertThat(page.locator("#es-id-step-forced-signature-text-77")).hasValue("Fixed text");
            assertThat(page.locator("[id^='es-sign-textpart-prefill-']")).hasCount(0);
            SignTextpartPrefillDto title = values.get("title");
            SignTextpartPrefillDto department = values.get("department");
            title.setLabel("Mon affectation");
            department.setLabel("Nom");
            title.setProfileFallbackEnabled(true);
            department.setProfileFallbackEnabled(true);
            department.setEditable(true);
            String profile = engine.process("user/users/includes/personal-properties", Set.of("section"), context);
            java.util.concurrent.atomic.AtomicInteger rowCounter = new java.util.concurrent.atomic.AtomicInteger();
            java.util.concurrent.atomic.AtomicInteger saveCounter = new java.util.concurrent.atomic.AtomicInteger();
            java.util.concurrent.atomic.AtomicReference<String> submitted = new java.util.concurrent.atomic.AtomicReference<>();
            page.route("**/user/users/personal-properties**", route -> {
                if (route.request().method().equals("GET")) {
                    context.setVariable("rowId", "draft-" + rowCounter.incrementAndGet());
                    route.fulfill(new Route.FulfillOptions().setContentType("text/html; charset=UTF-8")
                            .setBody(engine.process("user/users/includes/personal-properties", Set.of("new-row"), context)));
                } else {
                    submitted.set(java.net.URLDecoder.decode(route.request().postData(), java.nio.charset.StandardCharsets.UTF_8));
                    if (saveCounter.incrementAndGet() == 1) {
                        context.setVariable("personalPropertiesError", "Erreur de validation");
                        route.fulfill(new Route.FulfillOptions().setContentType("text/html; charset=UTF-8")
                                .setHeaders(Map.of("HX-Retarget", "#es-personal-properties-status", "HX-Reswap", "innerHTML"))
                                .setBody(engine.process("user/users/includes/personal-properties", Set.of("error"), context)));
                    } else {
                        context.setVariable("personalPropertiesSaved", true);
                        route.fulfill(new Route.FulfillOptions().setContentType("text/html; charset=UTF-8")
                                .setBody(engine.process("user/users/includes/personal-properties", Set.of("section"), context)));
                    }
                }
            });
            page.setContent(profile);
            page.evaluate("""
                async () => {
                    const {initPersonalProperties} = await import('/js/modules/ui/users/UserPersonalProperties.js?version=@resource.version@');
                    const {htmx} = await import('/js/modules/utils/Htmx.js?version=@resource.version@');
                    initPersonalProperties();
                    htmx.process(document.body);
                }
                """.replace("@resource.version@", PlaywrightTestSupport.resourceVersion()));
            assertThat(page.locator("#es-personal-properties-section h2")).hasText(messages.getMessage("user.settings.personal.properties", null, Locale.FRENCH));
            assertThat(page.locator("#es-personal-properties-rows > tr")).hasCount(4);
            assertThat(page.locator("#es-personal-property-title")).hasValue("Director");
            assertThat(page.locator("#es-personal-property-title")).isDisabled();
            assertThat(page.locator("#es-personal-property-department")).isEditable();
            page.locator("#es-personal-property-department").fill("Mathematics");
            page.locator("#es-personal-property-custom_service").fill("Support");
            page.locator("#es-personal-property-add").click();
            assertThat(page.locator("input[name=newLabels]")).hasCount(1);
            page.locator("input[name=newLabels]").nth(0).fill("Fonction, service");
            assertThat(page.evaluate("document.getElementById('es-personal-properties-form').checkValidity()")).isEqualTo(false);
            page.locator("input[name=newValues]").nth(0).fill("Responsable formation");
            page.locator("#es-personal-property-add").click();
            assertThat(page.locator("input[name=newLabels]")).hasCount(2);
            page.locator("input[name=newLabels]").nth(1).fill("Site");
            page.locator("input[name=newValues]").nth(1).fill("Paris");
            page.locator("#es-personal-property-add").click();
            assertThat(page.locator("input[name=newLabels]")).hasCount(3);
            page.locator("[data-remove-personal-property-row]").last().click();
            assertThat(page.locator("input[name=newLabels]")).hasCount(2);
            assertThat(page.locator("#es-personal-property-department")).hasValue("Mathematics");
            assertThat(page.evaluate("document.getElementById('es-personal-properties-form').checkValidity()")).isEqualTo(true);
            page.locator("#es-personal-properties-save").click();
            assertThat(page.locator("#es-personal-properties-status")).hasText("Erreur de validation");
            assertThat(page.locator("input[name=newLabels]")).hasCount(2);
            assertThat(page.locator("input[name=newLabels]").nth(0)).hasValue("Fonction, service");
            assertThat(submitted.get()).contains("personalProperties[department]=Mathematics",
                    "personalProperties[custom:Service [équipe]]=Support", "newLabels=Fonction, service",
                    "newLabels=Site", "newValues=Responsable formation", "newValues=Paris")
                    .doesNotContain("personalProperties[title]");
            page.locator("#es-personal-properties-save").click();
            assertThat(page.locator("#es-personal-properties-status")).hasText(translatedMessage("user.properties.saved"));
            assertThat(page.locator("input[name=newLabels]")).hasCount(0);
            title.setEditable(true);
            page.setContent(engine.process("user/users/includes/personal-properties", Set.of("section"), context));
            assertThat(page.locator("#es-personal-property-title")).isEditable();
            title.setEditable(false);
            title.setAvailable(false);
            page.setContent(engine.process("user/users/includes/personal-properties", Set.of("section"), context));
            assertThat(page.locator("#es-personal-property-title")).isDisabled();
            assertThat(page.locator("#es-personal-property-help-title")).isVisible();
            title.setProfileFallbackEnabled(false);
            department.setProfileFallbackEnabled(false);
            assertThat(engine.process("user/users/includes/personal-properties", Set.of("section"), context))
                    .contains("es-personal-property-add", "es-personal-property-title");
            title.setAvailable(false);
            department.setAvailable(false);
            custom.setAvailable(false);
            page.setContent("<textarea id='es-empty-prefill-target'></textarea>" + engine.process(
                    "fragments/signatures/placement-templates", Set.of("templates"), context));
            page.evaluate("""
                async () => {
                    const {createPrefillSelect} = await import('/js/modules/ui/signrequests/SignTextpartPrefill.js?version=@resource.version@');
                    document.body.append(createPrefillSelect('es-empty-prefill-target', 'empty', () => {}));
                }
                """.replace("@resource.version@", PlaywrightTestSupport.resourceVersion()));
            assertThat(page.locator("#es-sign-textpart-prefill-empty-select")).isDisabled();
            assertThat(page.locator("#es-sign-textpart-prefill-empty-select option")).hasCount(1);
            context.setVariable("signTextpartPrefills", Map.of());
            assertThat(engine.process("fragments/signatures/placement-templates", Set.of("templates"), context))
                    .doesNotContain("es-sign-textpart-prefill-template");
            assertThat(page.evaluate("typeof window.jQuery")).isEqualTo("undefined");
            assertThat(page.evaluate("typeof window.$")).isEqualTo("undefined");
            assertThat(pageErrors).isEmpty();
        }
    }

    private void assertExtraLinesAligned(Page page) {
        assertThat(page.evaluate("""
            () => {
                const field = document.getElementById('es-id-text-extra_41');
                const style = getComputedStyle(field);
                const fieldRect = field.getBoundingClientRect();
                const ratio = fieldRect.width / field.offsetWidth;
                const origin = fieldRect.left + (parseFloat(style.paddingLeft) + parseFloat(style.borderLeftWidth)) * ratio;
                const labels = [...document.querySelectorAll('#es-id-div-extra_41 [data-sign-line-text]')]
                    .filter(element => element.getClientRects().length > 0 && element.textContent.trim());
                return labels.length >= 2 && labels.every(element => {
                    const range = document.createRange();
                    range.selectNodeContents(element);
                    return Math.abs(range.getBoundingClientRect().left - origin) < 0.1;
                });
            }
            """)).isEqualTo(true);
    }

    private SignTextpartPrefillDto value(String text) {
        SignTextpartPrefillDto value = new SignTextpartPrefillDto();
        value.setValue(text);
        value.setAvailable(true);
        value.setLabel("Mon affectation");
        return value;
    }

    private com.microsoft.playwright.options.BoundingBox anchorBounds(Page page, String elementId, String anchorName) {
        Map<?, ?> bounds = (Map<?, ?>) page.evaluate("""
                ({elementId, anchorName}) => {
                    const element = document.getElementById(elementId);
                    const stage = Konva.stages.find(stage => stage.container().parentElement === element);
                    const anchorBounds = stage.findOne('.' + anchorName).getClientRect({relativeTo: stage});
                    const stageBounds = stage.container().getBoundingClientRect();
                    const scaleX = stageBounds.width / stage.width();
                    const scaleY = stageBounds.height / stage.height();
                    return {x: stageBounds.left + anchorBounds.x * scaleX,
                        y: stageBounds.top + anchorBounds.y * scaleY,
                        width: anchorBounds.width * scaleX, height: anchorBounds.height * scaleY};
                }
                """, Map.of("elementId", elementId, "anchorName", anchorName));
        com.microsoft.playwright.options.BoundingBox result = new com.microsoft.playwright.options.BoundingBox();
        result.x = ((Number) bounds.get("x")).doubleValue();
        result.y = ((Number) bounds.get("y")).doubleValue();
        result.width = ((Number) bounds.get("width")).doubleValue();
        result.height = ((Number) bounds.get("height")).doubleValue();
        return result;
    }

    private static int[] textInkBounds(java.awt.image.BufferedImage image) {
        int[] bounds = {image.getWidth(), image.getHeight(), -1, -1};
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                java.awt.Color color = new java.awt.Color(image.getRGB(x, y));
                if (color.getRed() < 80 && color.getGreen() < 80 && color.getBlue() < 80) {
                    bounds[0] = Math.min(bounds[0], x);
                    bounds[1] = Math.min(bounds[1], y);
                    bounds[2] = Math.max(bounds[2], x);
                    bounds[3] = Math.max(bounds[3], y);
                }
            }
        }
        assertThat(bounds[2]).isGreaterThanOrEqualTo(0);
        return bounds;
    }

}
