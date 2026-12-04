package org.esupportail.esupsignature.service.utils.pdf;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType0Font;
import org.apache.pdfbox.text.PDFTextStripper;
import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.entity.LiveWorkflow;
import org.esupportail.esupsignature.entity.LiveWorkflowStep;
import org.esupportail.esupsignature.entity.SignBook;
import org.esupportail.esupsignature.entity.SignRequest;
import org.esupportail.esupsignature.entity.SignRequestParams;
import org.esupportail.esupsignature.entity.User;
import org.esupportail.esupsignature.entity.enums.SignType;
import org.esupportail.esupsignature.service.LogService;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Date;
import java.util.HexFormat;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class TextAnnotationLayoutTest {
    @Test
    void sharedFixturesUseTheSameLinesAndHeight() throws Exception {
        JsonNode fixtures = new ObjectMapper().readTree(Path.of("src/test/resources/pdf/text-annotation-layout.json").toFile());
        try (PDDocument document = new PDDocument(); InputStream stream = Files.newInputStream(fontPath())) {
            PDType0Font font = PDType0Font.load(document, stream);
            for (JsonNode fixture : fixtures) {
                List<String> expected = new ArrayList<>();
                fixture.get("lines").forEach(line -> expected.add(line.asText()));
                List<String> actual = TextAnnotationLayout.wrap(fixture.get("text").asText(),
                        fixture.get("fontSize").asDouble(), fixture.get("width").asDouble(), font);
                assertThat(actual).as(fixture.get("name").asText()).isEqualTo(expected);
                assertThat(TextAnnotationLayout.height(actual.size(), fixture.get("fontSize").asDouble()))
                        .isEqualTo(Math.ceil(expected.size() * fixture.get("fontSize").asDouble() * 1.2 + 2));
            }
            assertThatThrownBy(() -> TextAnnotationLayout.wrap("W", 16, 3, font)).isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> TextAnnotationLayout.wrap("😀", 16, 160, font)).isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Test
    void everyBrowserAdvanceMatchesPdfBoxAndTheBundledFont() throws Exception {
        String source = Files.readString(Path.of("src/main/resources/static/js/modules/ui/signrequests/LiberationSansWidths.js"));
        String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(fontPath())));
        assertThat(source).contains("// SHA-256: " + hash);
        String json = source.substring(source.indexOf('{'), source.lastIndexOf('}') + 1).replaceAll(",\\s*}", "}");
        JsonNode widths = new ObjectMapper().readTree(json);
        assertThat(widths.size()).isGreaterThan(2000);
        try (PDDocument document = new PDDocument(); InputStream stream = Files.newInputStream(fontPath())) {
            PDType0Font font = PDType0Font.load(document, stream);
            Iterator<Map.Entry<String, JsonNode>> fields = widths.fields();
            while (fields.hasNext()) {
                Map.Entry<String, JsonNode> entry = fields.next();
                int codePoint = Integer.parseInt(entry.getKey());
                assertThat(entry.getValue().asInt()).as("U+%04X", codePoint)
                        .isEqualTo(Math.round(font.getStringWidth(new String(Character.toChars(codePoint)))));
            }
        }
    }

    @Test
    void stampsWrappedTextAndItsFullMetadataRectangleWithoutChangingTheSource() throws Exception {
        GlobalProperties properties = new GlobalProperties();
        properties.setRootUrl("https://signature.example.org");
        LogService logs = mock(LogService.class);
        when(logs.getIp()).thenReturn("127.0.0.1");
        PdfService service = new PdfService(null, null, properties, logs, null);
        LiveWorkflowStep step = new LiveWorkflowStep();
        step.setId(12L);
        step.setSignType(SignType.signature);
        step.setMultiSign(true);
        LiveWorkflow workflow = new LiveWorkflow();
        workflow.setCurrentStep(step);
        workflow.setLiveWorkflowSteps(List.of(step));
        SignBook book = new SignBook();
        book.setLiveWorkflow(workflow);
        SignRequest request = new SignRequest();
        request.setParentSignBook(book);
        request.setToken("request-token");
        User user = new User();
        user.setFirstname("Alice");
        user.setName("Example");
        user.setEmail("alice@example.org");
        byte[] original;
        try (PDDocument document = new PDDocument(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            document.addPage(new PDPage());
            document.save(output);
            original = output.toByteArray();
        }
        SignRequestParams params = new SignRequestParams();
        params.setTextPart("alpha beta gamma\nNext");
        params.setFontSize(16);
        params.setSignScale(0.5f);
        params.setSignWidth(170);
        // Height is derived from the wrapped source, even when an old client supplied another height.
        params.setSignHeight(40);
        params.setxPos(20);
        params.setyPos(30);
        params.setSignPageNumber(1);
        params.setSignImageNumber(0);
        params.setAddImage(false);
        params.setAddExtra(false);
        byte[] stamped = service.stampImagesIncrementally(original, request, List.of(params), user,
                new Date(123456789L), false, "layer_12", "proof-id", properties.getRootUrl());
        try (PDDocument document = Loader.loadPDF(stamped)) {
            assertThat(new PDFTextStripper().getText(document))
                    .isEqualTo("alpha beta \ngamma\nNext\n");
            PDRectangle rectangle = document.getPage(0).getAnnotations().get(0).getRectangle();
            assertThat(rectangle.getWidth()).isEqualTo(85);
            assertThat(rectangle.getHeight()).isEqualTo((float) TextAnnotationLayout.height(3, 16));
        }
        assertThat(params.getTextPart()).isEqualTo("alpha beta gamma\nNext");
    }

    private static Path fontPath() {
        return Path.of("src/main/resources/static/fonts/LiberationSans-Regular.ttf");
    }
}
