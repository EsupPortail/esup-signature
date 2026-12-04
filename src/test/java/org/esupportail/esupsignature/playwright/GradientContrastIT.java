package org.esupportail.esupsignature.playwright;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.microsoft.playwright.Browser;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.ResourceBundle;

import static org.assertj.core.api.Assertions.assertThat;

class GradientContrastIT {
    @Test
    void opaqueGradientBoundsResolveOnlyProvenContrastAndRetainOriginalEvidence() throws Exception {
        String label = ResourceBundle.getBundle("i18n.messages", Locale.ROOT).getString("common.action.confirm");
        try (Playwright playwright = Playwright.create(); Browser browser = playwright.chromium().launch()) {
            Page page = browser.newPage();
            page.setContent("""
                    <!doctype html><html lang="fr"><head><style>
                    body {background:white;color:#212529}
                    p {background:linear-gradient(110deg, #f7faff 0%%, #e8eff9 100%%);padding:8px}
                    #es-dark {background:linear-gradient(90deg,#101010,#222);color:white}
                    #es-insufficient {color:#aaa}
                    #es-translucent {background:linear-gradient(90deg,rgba(255,255,255,.5),#e8eff9)}
                    #es-opacity {opacity:.5}
                    #es-layers {background-image:linear-gradient(90deg,#fff,#eee),linear-gradient(90deg,#eee,#fff)}
                    #es-pseudo::before {content:'';position:absolute;inset:0;background:white;opacity:.1;pointer-events:none}
                    #es-pseudo {position:relative}
                    #es-solid {background:white;color:#999}
                    </style></head><body>
                    <p id="es-light">%1$s</p><p id="es-dark">%1$s</p>
                    <p id="es-insufficient">%1$s</p><p id="es-translucent">%1$s</p>
                    <p id="es-opacity">%1$s</p><p id="es-layers">%1$s</p>
                    <p id="es-pseudo">%1$s</p><p id="es-solid">%1$s</p>
                    </body></html>
                    """.formatted(label));
            page.addScriptTag(new Page.AddScriptTagOptions().setContent(new ClassPathResource(
                    "static/vendor/axe-core/axe.min.js").getContentAsString(StandardCharsets.UTF_8)));
            JsonNode original = new ObjectMapper().valueToTree(page.evaluate(
                    "async () => await axe.run(document, {runOnly:['color-contrast']})"));
            assertThat(original.path("incomplete").toString()).contains("es-light", "es-dark", "bgGradient");
            JsonNode result = AccessibilityAudit.resolveGradientContrast(page, original);
            assertThat(result.path("gradientAssessments")).hasSize(2);
            assertThat(result.path("gradientAssessments").toString()).contains("es-light", "es-dark", "originalNode", "bgGradient");
            assertThat(result.path("incomplete").toString()).doesNotContain("es-light", "es-dark")
                    .contains("es-insufficient", "es-translucent", "es-opacity", "es-layers", "es-pseudo");
            assertThat(result.path("violations")).isEqualTo(original.path("violations"));
            assertThat(result.path("violations").toString()).contains("es-solid");
            for (JsonNode proof : result.path("gradientAssessments")) {
                assertThat(proof.path("lowerBoundRatio").asDouble()).isGreaterThanOrEqualTo(4.5);
            }
            JsonNode repeated = AccessibilityAudit.resolveGradientContrast(page, result);
            assertThat(repeated.path("gradientAssessments")).isEqualTo(result.path("gradientAssessments"));
            assertThat(repeated.path("incomplete")).isEqualTo(result.path("incomplete"));
            assertThat(repeated.path("violations")).isEqualTo(result.path("violations"));
        }
    }
}
