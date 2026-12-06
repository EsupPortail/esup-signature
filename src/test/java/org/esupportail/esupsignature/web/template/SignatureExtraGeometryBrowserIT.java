package org.esupportail.esupsignature.web.template;

import com.microsoft.playwright.*;
import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.entity.SignRequestParams;
import org.esupportail.esupsignature.entity.User;
import org.esupportail.esupsignature.entity.enums.SignType;
import org.esupportail.esupsignature.playwright.PlaywrightTestSupport;
import org.esupportail.esupsignature.service.utils.file.FileService;
import org.jsoup.Jsoup;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.*;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.Date;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class SignatureExtraGeometryBrowserIT {
    @Test
    void transitionsRestoreImageGeometryAndMatchBackendImagePixels() throws IOException {
        BufferedImage source = new BufferedImage(200, 100, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = source.createGraphics();
        graphics.setColor(new Color(20, 100, 180));
        graphics.fillRect(0, 0, 200, 100);
        graphics.dispose();
        ByteArrayOutputStream encoded = new ByteArrayOutputStream();
        ImageIO.write(source, "png", encoded);
        byte[] sourceBytes = encoded.toByteArray();
        String tools = Jsoup.parse(Files.readString(Path.of("src/main/resources/templates/user/signrequests/includes/workspace.html")))
                .getElementById("es-id-cross-tools_x").outerHtml();
        String html = "<div id='es-id-pdf' style='position:relative;width:800px;height:1000px'>"
                + "<div id='es-id-page_1' class='es-pdf-page' page-num='1' style='width:800px;height:1000px'></div></div>"
                + "<div id='es-id-add-sign-image'></div>" + tools
                + Files.readString(Path.of("src/main/resources/templates/fragments/signatures/placement-templates.html"));
        try (Playwright playwright = Playwright.create(); Browser browser = playwright.chromium().launch();
             BrowserContext context = browser.newContext()) {
            Page page = context.newPage();
            page.route("http://signature.test/**", route -> {
                String path = URI.create(route.request().url()).getPath();
                try {
                    if (path.startsWith("/fonts/")) {
                        route.fulfill(new Route.FulfillOptions().setBodyBytes(Files.readAllBytes(Path.of("src/main/resources/static" + path))));
                        return;
                    }
                    String body = html;
                    String contentType = "text/html";
                    if (path.startsWith("/js/")) {
                        body = Files.readString(Path.of("target/classes/static" + path));
                        contentType = "text/javascript";
                    } else if (path.startsWith("/vendor/")) {
                        body = new ClassPathResource(PlaywrightTestSupport.vendorResource(path)).getContentAsString(StandardCharsets.UTF_8);
                        contentType = "text/javascript";
                    }
                    route.fulfill(new Route.FulfillOptions().setBody(body).setContentType(contentType));
                } catch (IOException exception) {
                    throw new UncheckedIOException(exception);
                }
            });
            page.navigate("http://signature.test/");

            page.addStyleTag(new Page.AddStyleTagOptions().setContent(new ClassPathResource(
                    "static/vendor/bootstrap/dist/css/bootstrap.min.css").getContentAsString(StandardCharsets.UTF_8)));
            page.addStyleTag(new Page.AddStyleTagOptions().setContent(Files.readString(Path.of("src/main/resources/static/css/style.css"))));
            page.addStyleTag(new Page.AddStyleTagOptions().setContent("""
                    @font-face {font-family:'LiberationSans-Regular';src:url('/fonts/LiberationSans-Regular.ttf')}
                    .es-cross {outline:0;border-radius:0;transition:none;background-color:transparent}
                    .es-cross-tools, .es-extra-tools, .es-placement-interaction, canvas {visibility:hidden}
                    .es-sign-textarea {background:transparent!important}
                    """));
            for (String asset : List.of("static/vendor/konva/konva.min.js", "static/vendor/moment/moment.js")) {
                page.addScriptTag(new Page.AddScriptTagOptions().setContent(new ClassPathResource(asset).getContentAsString(StandardCharsets.UTF_8)));
            }
            page.addScriptTag(new Page.AddScriptTagOptions().setContent(Files.readString(Path.of("target/classes/static/js/modules/utils/PlacementInteractions.js"))));
            page.evaluate("""
                    async image => {
                        await document.fonts.load('12px LiberationSans-Regular');
                        const {SignRequestParams} = await import('/js/prototypes/SignRequestParams.js?version=@resource.version@');
                        window.createPlacement = (extras, scale = 1) => {
                            if (window.placement) window.placement.cross.remove();
                            const model = {xPos:50, yPos:60, signScale:scale, addExtra:extras, addImage:true,
                                extraOnTop:true, extraType:extras, extraName:extras, extraDate:false, extraText:''};
                            window.placement = new SignRequestParams(false, model, 31, 1, 1, 'Alice', 'Alice',
                                true, true, false, false, null, false, [image], 0, {}, 'signature',
                                {defaultFontSize:12, signatureExtraLineHeightFactor:1.5}, 10, model);
                            placement.tools.classList.add('d-none');
                        };
                        localStorage.clear();
                        createPlacement(false);
                    }
                    """.replace("@resource.version@", PlaywrightTestSupport.resourceVersion()), Base64.getEncoder().encodeToString(sourceBytes));
            // No explicit image reload: restoration itself must retain the base height.
            assertThat(((Number) page.evaluate("placement.signHeight")).doubleValue()).isEqualTo(100);
            for (double signatureScale : new double[]{0.5, 1, 1.5}) {
                page.evaluate("scale => createPlacement(true, scale)", signatureScale);
                page.evaluate("async () => await placement.changeSignImage(0)");
                double initialHeight = ((Number) page.evaluate("placement.signHeight")).doubleValue();
                for (double zoom : new double[]{0.75, 1.5, 1}) {
                    page.evaluate("zoom => placement.updateScale(zoom)", zoom);
                    assertThat(((Number) page.evaluate("placement.signHeight")).doubleValue()).isEqualTo(initialHeight);
                    assertThat(((Number) page.evaluate("parseFloat(placement.canvas.style.height)")).doubleValue())
                            .isEqualTo(100 * signatureScale * zoom);
                }
                for (int repeat = 0; repeat < 3; repeat++) {
                    page.evaluate("""
                            () => {
                                document.getElementById('es-id-sign-extra-right_31').click();
                                document.getElementById('es-id-sign-extra-on-top_31').click();
                                document.getElementById('es-id-extra-type_31').click();
                                document.getElementById('es-id-extra-name_31').click();
                            }
                            """);
                    assertThat(((Number) page.evaluate("placement.signHeight")).doubleValue()).isEqualTo(100 * signatureScale);
                    assertThat(page.evaluate("placement.extraHeight")).isEqualTo(0);
                    page.evaluate("""
                            () => {
                                document.getElementById('es-id-extra-type_31').click();
                                document.getElementById('es-id-extra-name_31').click();
                            }
                            """);
                    assertThat(((Number) page.evaluate("placement.signHeight")).doubleValue()).isEqualTo(initialHeight);
                }
            }
            for (String extraText : List.of("", "Director")) {
                page.evaluate("""
                        async text => {
                            createPlacement(true);
                            await placement.changeSignImage(0);
                            if (text) {
                                document.getElementById('es-id-extra-text_31').click();
                                placement.textareaExtra.value = text;
                                placement.textareaExtra.dispatchEvent(new Event('input', {bubbles:true}));
                            }
                        }
                        """, extraText);
                GlobalProperties properties = new GlobalProperties();
                properties.setSignatureImageDpi(100);
                properties.setDefaultFontSize(12);
                properties.setSignatureExtraLineHeightFactor(1.5f);
                SignRequestParams params = new SignRequestParams();
                params.setAddExtra(true);
                params.setExtraOnTop(true);
                params.setExtraType(true);
                params.setExtraName(true);
                params.setExtraDate(false);
                params.setExtraText(extraText);
                params.setSignScale(1f);
                User user = new User();
                user.setFirstname("Alice");
                user.setName("");
                BufferedImage backend;
                try (InputStream rendered = new FileService(properties).addTextToImage(new ByteArrayInputStream(sourceBytes),
                        params, SignType.signature, user, new Date(), false)) {
                    backend = ImageIO.read(rendered);
                }
                BufferedImage frontend = ImageIO.read(new ByteArrayInputStream(page.locator("#es-id-cross_31").screenshot()));
                assertThat(frontend.getWidth()).isEqualTo(backend.getWidth());
                assertThat(frontend.getHeight()).isBetween(backend.getHeight() - 2, backend.getHeight() + 2);
                // Compare every image pixel, aligning the bottom edge. Text antialiasing
                // differs between Chromium and Java2D and is not an exact-pixel contract.
                int differentPixels = 0;
                for (int y = 0; y < 100; y++) {
                    for (int x = 0; x < 200; x++) {
                        if (frontend.getRGB(x, frontend.getHeight() - 100 + y)
                                != backend.getRGB(x, backend.getHeight() - 100 + y)) differentPixels++;
                    }
                }
                Path artifacts = Path.of("target/playwright-artifacts/signature-extra");
                Files.createDirectories(artifacts);
                String suffix = "fixed";
                if (!extraText.isEmpty()) suffix = "free-text";
                ImageIO.write(frontend, "png", artifacts.resolve("frontend-" + suffix + ".png").toFile());
                ImageIO.write(backend, "png", artifacts.resolve("backend-" + suffix + ".png").toFile());
                assertThat(differentPixels).as("image pixels differing between frontend and backend").isZero();
                assertTextPixelsMatch(frontend, backend);
                assertTextPixelsMatch(backend, frontend);
            }
        }
    }
    private void assertTextPixelsMatch(BufferedImage source, BufferedImage reference) {
        int unmatchedPixels = 0;
        for (int y = 0; y < source.getHeight() - 100; y++) {
            for (int x = 0; x < source.getWidth(); x++) {
                if (isInk(source.getRGB(x, y))) {
                    boolean matched = false;
                    for (int dy = -2; dy <= 2; dy++) {
                        for (int dx = -2; dx <= 2; dx++) {
                            int referenceX = x + dx;
                            int referenceY = y + dy;
                            if (referenceX >= 0 && referenceX < reference.getWidth()
                                    && referenceY >= 0 && referenceY < reference.getHeight() - 100
                                    && isInk(reference.getRGB(referenceX, referenceY))) matched = true;
                        }
                    }
                    if (!matched) unmatchedPixels++;
                }
            }
        }
        assertThat(unmatchedPixels).as("text pixels without matching ink within two pixels").isZero();
    }

    private boolean isInk(int pixel) {
        return (pixel >>> 24) > 127 && (pixel & 0x00ffffff) < 0x808080;
    }

}
