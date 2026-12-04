package org.esupportail.esupsignature.service.utils.pdf;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.entity.LiveWorkflow;
import org.esupportail.esupsignature.entity.LiveWorkflowStep;
import org.esupportail.esupsignature.entity.SignBook;
import org.esupportail.esupsignature.entity.SignRequest;
import org.esupportail.esupsignature.entity.SignRequestParams;
import org.esupportail.esupsignature.entity.User;
import org.esupportail.esupsignature.entity.enums.SignType;
import org.esupportail.esupsignature.service.LogService;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.Date;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.Mockito.mock;

class VectorAnnotationRenderingTest {
    @ParameterizedTest
    @ValueSource(ints = {-1, -2, -3, -4})
    void flaticonProportionsAndMinimumMarginSurviveResizingAndCoordinateConversion(int signImageNumber) throws Exception {
        byte[] source;
        try (PDDocument document = new PDDocument(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            document.addPage(new PDPage(new PDRectangle(300, 300)));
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

        for (float[] scenario : new float[][]{{8, 1, 1}, {20, 1, 1}, {80, 1, 1}, {20, 2, 1}, {20, 1, 0.75f}}) {
            int size = Math.round(scenario[0]);
            float scale = scenario[1];
            float fixFactor = scenario[2];
            GlobalProperties properties = new GlobalProperties();
            properties.setFixFactor(fixFactor);
            PdfService service = new PdfService(null, null, properties, mock(LogService.class), null);
            SignRequestParams params = new SignRequestParams();
            params.setSignImageNumber(signImageNumber);
            params.setSignWidth(size);
            params.setSignHeight(size);
            params.setSignScale(scale);
            params.setxPos(20);
            params.setyPos(20);
            byte[] stamped = service.stampImagesIncrementally(source, request, List.of(params),
                    new User(), new Date(), false, "layer", null, null);
            try (PDDocument document = Loader.loadPDF(stamped)) {
                PDFRenderer renderer = new PDFRenderer(document);
                renderer.setRenderingHints(new RenderingHints(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE));
                BufferedImage image = renderer.renderImageWithDPI(0, 288);
                int origin = Math.round(20 * fixFactor * 4);
                int side = Math.round(size * scale * fixFactor * 4);
                int[] ink = inkBounds(image.getSubimage(origin, origin, side, side));
                int expectedMargin = Math.round(2 * fixFactor * 4);
                assertThat(ink[0]).as("left margin, shape %s, size %s, scale %s", signImageNumber, size, scale)
                        .isCloseTo(expectedMargin, within(1));
                assertThat(side - 1 - ink[2]).as("right margin, shape %s", signImageNumber)
                        .isCloseTo(expectedMargin, within(1));
                float ratio = 1;
                if (signImageNumber == -1) ratio = 205f / 300;
                int expectedHeight = Math.round((side - expectedMargin * 2) * ratio);
                if (signImageNumber == -4) expectedHeight = Math.round(2 * fixFactor * 4);
                assertThat(ink[3] - ink[1] + 1).as("Flaticon aspect ratio, shape %s", signImageNumber)
                        .isCloseTo(expectedHeight, within(2));
                assertThat(ink[1]).as("centered vertical margin, shape %s", signImageNumber)
                        .isCloseTo(Math.round((side - expectedHeight) / 2f), within(1));
                assertThat(ink[1]).isGreaterThanOrEqualTo(expectedMargin - 1);
                assertThat(side - 1 - ink[3]).isGreaterThanOrEqualTo(expectedMargin - 1);
                if (signImageNumber == -3) assertThat(image.getRGB(origin + side / 2, origin + side / 2)).isEqualTo(0xffffffff);
            }
        }
    }

    private int[] inkBounds(BufferedImage image) {
        int[] bounds = {image.getWidth(), image.getHeight(), -1, -1};
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                if (((image.getRGB(x, y) >> 16) & 255) < 128) {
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
