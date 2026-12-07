package org.esupportail.esupsignature.service.utils;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.io.InputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RgaaEarlCodecTest {
    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void obsoleteLibraryEvidenceIsExplicitlyHistoricalAndAgreesWithEarlAssertions() throws Exception {
        ObjectNode document;
        try (InputStream input = new ClassPathResource("accessibility/rgaa/4.1.2/reviews.json").getInputStream()) {
            document = (ObjectNode) mapper.readTree(input);
        }
        ObjectNode decoded = RgaaEarlCodec.decode(document, "reviews");
        int historicalEvidenceCount = 0;
        for (JsonNode assertion : document.path("@graph")) {
            String evidence = assertion.path("earl:result").path("earl:info").asText();
            if (!evidence.toLowerCase(java.util.Locale.ROOT).contains("jquery")) {
                continue;
            }
            historicalEvidenceCount++;
            String[] parts = evidence.split("Constat historique conservé", 2);
            assertThat(parts).hasSize(2);
            assertThat(parts[0]).startsWith("Relecture documentaire du 30/11/2026 : ")
                    .contains("Aucun nouveau scan ni renouvellement des conclusions, dates ou empreintes d'audit.")
                    .doesNotContainIgnoringCase("jquery").doesNotContain("touch-punch");
            assertThat(parts[1]).startsWith(" (avant suppression des anciennes bibliothèques ; ne décrit pas le code actuel) : ");
            String state = assertion.path("earl:subject").path("dct:identifier").asText();
            String test = assertion.path("earl:test").path("dct:identifier").asText();
            String criterion = test.substring(0, test.lastIndexOf('.'));
            JsonNode saved = document.path("data").path("reviews").path(state + ":" + criterion).path("tests").path(test);
            assertThat(saved.path("evidence").asText()).isEqualTo(evidence);
            assertThat(saved.path("fingerprint").asText()).isNotBlank();
            assertThat(decoded.path("reviews").path(state + ":" + criterion).path("tests").path(test)
                    .path("evidence").asText()).isEqualTo(evidence);
            if ("10.13.1".equals(test)) {
                assertThat(parts[0]).contains("bootstrap.Tooltip", "Échap", "pe-none", "reste à vérifier");
                assertThat(assertion.path("earl:result").path("earl:outcome").path("@id").asText())
                        .isEqualTo("earl:untested");
            } else {
                assertThat(assertion.path("earl:result").path("earl:outcome").path("@id").asText())
                        .isEqualTo("earl:inapplicable");
                if ("13.10.1".equals(test)) {
                    assertThat(parts[0]).contains("Konva", "SignaturePad", "touches[0]", "13.10.2");
                } else {
                    assertThat(test).isIn("10.13.2", "10.13.3");
                    assertThat(parts[0]).contains("bootstrap.Tooltip", "data-es-high-contrast", "MutationObserver");
                }
            }
        }
        assertThat(historicalEvidenceCount).isEqualTo(128);
        assertThat(RgaaEarlCodec.decode(RgaaEarlCodec.encode(decoded, "reviews"), "reviews"))
                .isEqualTo(decoded);
    }

    @Test
    void correctionPreservesThreeLayersAndRejectsMissingOrMislabelledAssertions() throws Exception {
        ObjectNode data = report();
        data.put("exportedAt", "2026-11-07T12:00:00Z");
        data.set("automatic", report());
        data.set("manual", mapper.readTree("""
                {"rgaaVersion":"4.1.2","formatVersion":1,"reviews":{"home-desktop:1.1":{
                "reviewer":"auditor","tests":{"1.1.1":{"status":"nonconform","evidence":"proof"}}}}}
                """));
        ((ObjectNode) data.path("scans").get(0).path("testAssessments").get(0))
                .put("status", "nonconform").put("manualApplied", true).put("reviewPresent", true);
        ObjectNode document = RgaaEarlCodec.encode(data, "correction");
        assertThat(document.path("@graph")).hasSize(3);
        assertThat(document.path("@graph").get(0).path("earl:mode").path("@id").asText()).isEqualTo("earl:semiAuto");
        assertThat(RgaaEarlCodec.decode(document, "correction")).isEqualTo(data);
        ObjectNode missing = document.deepCopy();
        ((ArrayNode) missing.path("@graph")).remove(1);
        assertThatThrownBy(() -> RgaaEarlCodec.decode(missing, "correction")).isInstanceOf(IOException.class);
        ObjectNode wrongMode = document.deepCopy();
        ((ObjectNode) wrongMode.path("@graph").get(0).path("earl:mode")).put("@id", "earl:automatic");
        assertThatThrownBy(() -> RgaaEarlCodec.decode(wrongMode, "correction")).isInstanceOf(IOException.class);
        ObjectNode duplicate = document.deepCopy();
        ((ObjectNode) duplicate.path("@graph").get(1)).put("@id", duplicate.path("@graph").get(0).path("@id").asText());
        assertThatThrownBy(() -> RgaaEarlCodec.decode(duplicate, "correction")).isInstanceOf(IOException.class);
    }

    @Test
    void packagedReportsRoundTripWithoutChangingScanFingerprintsOrCounts() throws Exception {
        for (String kind : new String[]{"details", "summary"}) {
            try (InputStream input = new ClassPathResource("accessibility/audit-" + kind + ".json").getInputStream()) {
                ObjectNode original = RgaaEarlCodec.decode(mapper.readTree(input), kind);
                ObjectNode earl = RgaaEarlCodec.encode(original, kind);
                ObjectNode decoded = RgaaEarlCodec.decode(mapper.readTree(mapper.writeValueAsBytes(earl)), kind);
                assertThat(decoded).isEqualTo(original);
                assertThat(decoded.path("scans").toString()).isEqualTo(original.path("scans").toString());
                assertThat(earl.path("@graph")).isNotEmpty();
                assertThat(earl.path("@context").path("data").path("@type").asText()).isEqualTo("@json");
            }
        }
    }

    @Test
    void allFiveEarlOutcomesDistinguishAbsentControlsFromPartialControls() throws Exception {
        ObjectNode report = report();
        ArrayNode tests = (ArrayNode) report.path("scans").get(0).path("testAssessments");
        tests.addObject().put("test", "1.1.2").put("status", "nonconform").put("coverage", "partial");
        tests.addObject().put("test", "1.1.3").put("status", "inapplicable").put("coverage", "absence");
        tests.addObject().put("test", "1.1.4").put("status", "pending").put("coverage", "none");
        tests.addObject().put("test", "1.1.5").put("status", "pending").put("coverage", "partial");
        ObjectNode earl = RgaaEarlCodec.encode(report, "details");
        assertThat(earl.path("@graph").findValuesAsText("@id"))
                .contains("earl:passed", "earl:failed", "earl:inapplicable", "earl:untested", "earl:cantTell");
        assertThat(RgaaEarlCodec.decode(earl, "details")).isEqualTo(report);
    }

    @Test
    void earlOutcomeIsTheAuthoritativeTestResultUsedByTheEvaluator() throws Exception {
        ObjectNode earl = RgaaEarlCodec.encode(report(), "details");
        ((ObjectNode) earl.path("@graph").get(0).path("earl:result").path("earl:outcome")).put("@id", "earl:failed");
        ObjectNode decoded = RgaaEarlCodec.decode(earl, "details");
        RgaaAuditService service = new RgaaAuditService(mapper, null, "target/unused-earl-reviews");
        assertThat(service.testAssessment(decoded.path("scans").get(0), "1.1.1").path("status").asText())
                .isEqualTo("nonconform");
        assertThat(service.automaticAssessment(decoded).path("nonconform").asInt()).isEqualTo(1);
    }

    @Test
    void manualAssertionsRetainProofsAuthorsDatesAndArchivedMetadata() throws Exception {
        ObjectNode store = (ObjectNode) mapper.readTree("""
                {"formatVersion":1,"rgaaVersion":"4.1.2","components":{"archive":"proof"},"reviews":{
                  "home-desktop:8.5":{"reviewer":"auditor","updatedAt":"2026-11-06T12:00:00Z",
                    "environment":"Firefox / NVDA","fingerprint":"digest","tests":{
                      "8.5.1":{"status":"conform","evidence":"verified title"}}}}}
                """);
        ObjectNode earl = RgaaEarlCodec.encode(store, "reviews");
        JsonNode assertion = earl.path("@graph").get(0);
        assertThat(assertion.path("earl:mode").path("@id").asText()).isEqualTo("earl:manual");
        assertThat(assertion.path("earl:result").path("earl:info").asText()).isEqualTo("verified title");
        assertThat(assertion.path("earl:assertedBy").path("dct:title").asText()).isEqualTo("auditor");
        assertThat(earl.path("data").path("reviews").path("home-desktop:8.5").path("tests").path("8.5.1").has("status"))
                .isFalse();
        assertThat(RgaaEarlCodec.decode(earl, "reviews")).isEqualTo(store);
    }

    @Test
    void corruptOrAmbiguousEarlCannotSilentlyEraseOrReplaceDecisions() throws Exception {
        ObjectNode valid = RgaaEarlCodec.encode(report(), "details");
        ObjectNode missing = valid.deepCopy();
        ((ArrayNode) missing.path("@graph")).removeAll();
        assertThatThrownBy(() -> RgaaEarlCodec.decode(missing, "details")).isInstanceOf(IOException.class);
        ObjectNode duplicate = valid.deepCopy();
        ((ArrayNode) duplicate.path("@graph")).add(duplicate.path("@graph").get(0).deepCopy());
        assertThatThrownBy(() -> RgaaEarlCodec.decode(duplicate, "details")).isInstanceOf(IOException.class);
        ObjectNode unknown = valid.deepCopy();
        ((ObjectNode) unknown.path("@graph").get(0).path("earl:result").path("earl:outcome")).put("@id", "earl:unknown");
        assertThatThrownBy(() -> RgaaEarlCodec.decode(unknown, "details")).isInstanceOf(IOException.class);
        ObjectNode wrongMode = valid.deepCopy();
        ((ObjectNode) wrongMode.path("@graph").get(0).path("earl:mode")).put("@id", "earl:manual");
        assertThatThrownBy(() -> RgaaEarlCodec.decode(wrongMode, "details")).isInstanceOf(IOException.class);
        ObjectNode wrongVersion = valid.deepCopy();
        ((ObjectNode) wrongVersion.path("@graph").get(0)).put("app:rgaaVersion", "5.0");
        assertThatThrownBy(() -> RgaaEarlCodec.decode(wrongVersion, "details")).isInstanceOf(IOException.class);
        assertThatThrownBy(() -> RgaaEarlCodec.decode(valid, "reviews")).isInstanceOf(IOException.class);
        ObjectNode future = valid.deepCopy().put("app:profileVersion", 2);
        assertThatThrownBy(() -> RgaaEarlCodec.decode(future, "details")).isInstanceOf(IOException.class);
    }

    private ObjectNode report() throws IOException {
        return (ObjectNode) mapper.readTree("""
                {"rgaaVersion":"4.1.2","scans":[{"state":"home-desktop","page":"home","testAssessments":[
                  {"status":"conform","coverage":"complete","rules":["image-alt"],"test":"1.1.1"}]}]}
                """);
    }
}
