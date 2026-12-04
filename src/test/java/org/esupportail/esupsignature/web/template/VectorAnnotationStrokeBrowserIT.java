package org.esupportail.esupsignature.web.template;

import com.microsoft.playwright.*;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.*;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.entity.*;
import org.esupportail.esupsignature.entity.enums.SignType;
import org.esupportail.esupsignature.service.LogService;
import org.esupportail.esupsignature.service.utils.pdf.PdfService;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

class VectorAnnotationStrokeBrowserIT {
    private static Playwright playwright;
    private static Browser browser;

    @BeforeAll
    static void openBrowser() {
        playwright = Playwright.create();
        browser = playwright.chromium().launch();
    }

    @AfterAll
    static void closeBrowser() {
        if (browser != null) browser.close();
        if (playwright != null) playwright.close();
    }

    @ParameterizedTest
    @ValueSource(ints = {-1, -2, -3, -4})
    void svgAndPdfAgreeForThinAndThickContoursAndStretchedMinus(int imageNumber) throws Exception {
        try (Page page = browser.newPage(new Browser.NewPageOptions().setDeviceScaleFactor(4).setViewportSize(600, 400))) {
            List<String> errors = new ArrayList<>();
            page.onPageError(errors::add);
            page.route("http://vector.test/**", route -> {
                String path = java.net.URI.create(route.request().url()).getPath();
                try {
                    if (path.equals("/")) {
                        route.fulfill(new Route.FulfillOptions().setContentType("text/html").setBody("""
                                <body style="margin:0;background:rgb(200,220,240)">
                                <svg id="es-test-vector" xmlns="http://www.w3.org/2000/svg" fill="black" style="position:absolute;left:20px;top:20px;overflow:visible"></svg>
                                <script type="module">
                                  import {renderVectorAnnotation} from '/js/modules/ui/signrequests/VectorAnnotationRenderer.js';
                                  window.renderAnnotation = renderVectorAnnotation;
                                </script>
                                """));
                    } else {
                        String type = "text/javascript";
                        if (path.endsWith(".svg")) type = "image/svg+xml";
                        route.fulfill(new Route.FulfillOptions().setContentType(type)
                                .setBody(Files.readString(Path.of("target/classes/static" + path))));
                    }
                } catch (Exception exception) {
                    throw new IllegalStateException(exception);
                }
            });
            page.navigate("http://vector.test/");
            page.waitForFunction("window.renderAnnotation != null");
            int[] widths = {8, 20, 40, 50, 80};
            if (imageNumber == -4) widths = new int[]{40, 300};
            for (int width : widths) {
                int height = width;
                if (imageNumber == -4) height = 20;
                int previousArea = -1;
                for (Float thickness : new Float[]{0.5f, 2f, 4f, 16f, 64f, null}) {
                    Map<String, Object> input = new HashMap<>();
                    input.put("image", imageNumber);
                    input.put("width", width);
                    input.put("height", height);
                    input.put("thickness", null);
                    if (thickness != null) input.put("thickness", thickness.doubleValue());
                    page.evaluate("""
                            input => {
                                const svg = document.getElementById('es-test-vector');
                                svg.setAttribute('width', input.width);
                                svg.setAttribute('height', input.height);
                                renderAnnotation(svg, input.image, input.width, input.height, input.thickness);
                            }
                            """, input);
                    page.waitForFunction("[...document.querySelectorAll('#es-test-vector use')].every(shape => shape.getBBox().width > 0)");
                    BufferedImage full = ImageIO.read(new ByteArrayInputStream(page.screenshot(
                            new Page.ScreenshotOptions().setClip(0, 0, width + 40, height + 40))));
                    for (int y = 0; y < full.getHeight(); y++) {
                        for (int x = 0; x < full.getWidth(); x++) {
                            if (isInk(full, x, y)) {
                                assertTrue(x >= 87 && x < (20 + width - 2) * 4 + 1
                                        && y >= 87 && y < (20 + height - 2) * 4 + 1,
                                        "painted contour must keep its 2px margin inside the SVG");
                            }
                        }
                    }
                    BufferedImage svg = full.getSubimage(80, 80, width * 4, height * 4);
                    if (imageNumber == -1 && width == 50 && thickness != null && thickness == 64f) {
                        Path preview = Path.of("target/playwright-artifacts/check-maximum-thickness.png");
                        Files.createDirectories(preview.getParent());
                        ImageIO.write(svg, "png", preview.toFile());
                    }
                    BufferedImage pdf = renderPdf(imageNumber, width, height, thickness);
                    assertEquals(pdf.getWidth(), svg.getWidth());
                    assertEquals(pdf.getHeight(), svg.getHeight());
                    assertCloseInk(svg, pdf);
                    int area = inkArea(svg);
                    if (thickness != null && previousArea >= 0) assertTrue(area >= previousArea, "increasing thickness must add ink");
                    previousArea = area;
                    if (imageNumber == -3) {
                        assertEquals(0xffc8dcf0, svg.getRGB(svg.getWidth() / 2, svg.getHeight() / 2));
                        assertEquals(0xffc8dcf0, pdf.getRGB(pdf.getWidth() / 2, pdf.getHeight() / 2));
                    }
                }
            }
            assertEquals(List.of(), errors);
        }
    }

    private BufferedImage renderPdf(int imageNumber, int width, int height, Float thickness) throws Exception {
        byte[] source;
        try (PDDocument document = new PDDocument(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            PDPage page = new PDPage(new PDRectangle(400, 400));
            document.addPage(page);
            try (PDPageContentStream stream = new PDPageContentStream(document, page)) {
                stream.setNonStrokingColor(new Color(200, 220, 240));
                stream.addRect(0, 0, 400, 400);
                stream.fill();
            }
            document.save(output);
            source = output.toByteArray();
        }
        LiveWorkflowStep step = new LiveWorkflowStep();
        step.setSignType(SignType.signature);
        LiveWorkflow workflow = new LiveWorkflow();
        workflow.setCurrentStep(step);
        SignBook book = new SignBook();
        book.setLiveWorkflow(workflow);
        SignRequest request = new SignRequest();
        request.setParentSignBook(book);
        SignRequestParams params = new SignRequestParams();
        params.setSignImageNumber(imageNumber);
        params.setSignWidth(width);
        params.setSignHeight(height);
        params.setSignScale(1f);
        params.setxPos(20);
        params.setyPos(20);
        params.setStrokeWidth(thickness);
        PdfService service = new PdfService(null, null, new GlobalProperties(), mock(LogService.class), null);
        byte[] stamped = service.stampImagesIncrementally(source, request, List.of(params), new User(), new Date(), false, "layer", null, null);
        try (PDDocument document = Loader.loadPDF(stamped)) {
            return new PDFRenderer(document).renderImageWithDPI(0, 288).getSubimage(80, 80, width * 4, height * 4);
        }
    }

    private int inkArea(BufferedImage image) {
        int area = 0;
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                if (isInk(image, x, y)) area++;
            }
        }
        return area;
    }

    private boolean isInk(BufferedImage image, int x, int y) {
        return ((image.getRGB(x, y) >> 16) & 255) < 128;
    }

    private void assertCloseInk(BufferedImage first, BufferedImage second) {
        for (BufferedImage[] pair : new BufferedImage[][]{{first, second}, {second, first}}) {
            int missing = 0;
            int area = inkArea(pair[0]);
            assertTrue(area > 0);
            for (int y = 0; y < first.getHeight(); y++) {
                for (int x = 0; x < first.getWidth(); x++) {
                    if (!isInk(pair[0], x, y)) continue;
                    boolean found = false;
                    for (int dy = -1; dy <= 1; dy++) {
                        for (int dx = -1; dx <= 1; dx++) {
                            if (x + dx >= 0 && x + dx < second.getWidth() && y + dy >= 0 && y + dy < second.getHeight()
                                    && isInk(pair[1], x + dx, y + dy)) found = true;
                        }
                    }
                    if (!found) missing++;
                }
            }
            assertTrue(missing < area * 0.02, "SVG/PDF contours differ: " + missing + " pixels out of " + area);
        }
    }
}
