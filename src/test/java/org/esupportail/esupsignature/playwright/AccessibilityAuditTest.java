package org.esupportail.esupsignature.playwright;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AccessibilityAuditTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void uiComparisonAcceptsUnfilteredCopiesButRejectsStaleContentAndVersions() {
        byte[] source = "import './ui.js?version=@resource.version@'; init();".getBytes(StandardCharsets.UTF_8);
        byte[] filtered = "import './ui.js?version=1.2'; init();".getBytes(StandardCharsets.UTF_8);
        byte[] cssSource = "@import 'ui.css?version=__resource.version__';".getBytes(StandardCharsets.UTF_8);
        byte[] cssFiltered = "@import 'ui.css?version=1.2';".getBytes(StandardCharsets.UTF_8);
        assertThat(AccessibilityAudit.uiResourceMatches(cssSource, cssFiltered, "static/ui.css", "1.2")).isTrue();
        assertThat(AccessibilityAudit.uiResourceMatches(cssSource, cssFiltered, "static/ui.css", "1.3")).isFalse();
        byte[] stale = "import './ui.js?version=1.2'; oldInit();".getBytes(StandardCharsets.UTF_8);
        assertThat(AccessibilityAudit.uiResourceMatches(source, source, "static/ui.js", "1.2")).isTrue();
        assertThat(AccessibilityAudit.uiResourceMatches(source, filtered, "static/ui.js", "1.2")).isTrue();
        assertThat(AccessibilityAudit.uiResourceMatches(source, stale, "static/ui.js", "1.2")).isFalse();
        assertThat(AccessibilityAudit.uiResourceMatches(source, filtered, "static/ui.js", "1.3")).isFalse();
        assertThat(AccessibilityAudit.uiResourceMatches(source, filtered, "templates/page.html", "1.2")).isFalse();
    }

    @Test
    void axeConfigurationCanSelectTagsRulesExclusionsAndBlockingImpacts(@TempDir Path directory) throws Exception {
        ObjectNode defaults = AccessibilityAudit.axeConfiguration("RGAAv4", null);
        assertThat(defaults.path("runOnly").path("values").get(0).asText()).isEqualTo("RGAAv4");
        assertThat(defaults.path("blockingImpacts").toString()).isEqualTo("[\"serious\",\"critical\"]");
        Path file = directory.resolve("axe.json");
        Files.writeString(file, """
                {"runOnly":{"type":"tag","values":["wcag2a","wcag21a"]},
                 "rules":{"bypass":{"enabled":false}},"exclude":["#es-widget"],"blockingImpacts":["critical"]}
                """);
        ObjectNode configured = AccessibilityAudit.axeConfiguration("RGAAv4", file);
        assertThat(configured.path("runOnly").path("values")).hasSize(2);
        assertThat(configured.path("rules").path("bypass").path("enabled").asBoolean()).isFalse();
        assertThat(configured.path("exclude").get(0).asText()).isEqualTo("#es-widget");
        assertThat(configured.path("blockingImpacts").toString()).isEqualTo("[\"critical\"]");
        for (String invalid : new String[]{"[]", "{\"unknown\":true}", "{\"blockingImpacts\":[\"error\"]}", "{\"exclude\":[null]}"}) {
            Files.writeString(file, invalid);
            assertThatThrownBy(() -> AccessibilityAudit.axeConfiguration("RGAAv4", file)).isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Test
    void onlyConfiguredViolationImpactsBlockWhileOtherFindingsRemainInTheReport() throws Exception {
        ObjectNode report = (ObjectNode) mapper.readTree("""
                {"axeConfiguration":{"blockingImpacts":["serious","critical"]},"scans":[{"results":{
                 "violations":[{"impact":"minor"},{"impact":"moderate"},{"impact":"serious"},{"impact":"critical"}],
                 "incomplete":[{"impact":"critical"}]}}]}
                """);
        String original = report.toString();
        assertThat(AccessibilityAudit.blockingViolations(report)).isEqualTo(2);
        assertThat(report.toString()).isEqualTo(original);
        report.withObject("/axeConfiguration").putArray("blockingImpacts").add("critical");
        assertThat(AccessibilityAudit.blockingViolations(report)).isEqualTo(1);
        report.withObject("/axeConfiguration").putArray("blockingImpacts");
        assertThat(AccessibilityAudit.blockingViolations(report)).isZero();
    }

    @Test
    void scopedAxePassesCannotBecomeGlobalRgaaSuccesses() throws Exception {
        ObjectNode report = (ObjectNode) mapper.readTree("""
                {"status":"completed","finishedAt":"2026-11-07T19:00:00Z",
                 "axeConfiguration":{"exclude":["#es-widget"],"blockingImpacts":["critical"]},
                 "scans":[{"state":"home-desktop","results":{"passes":[
                  {"id":"heading-order","tags":["RGAAv4","RGAA-9.1.1"],"nodes":[]}]}}]}
                """);
        ObjectNode details = AccessibilityAudit.publicDetails(report);
        assertThat(details.path("axeConfiguration")).isEqualTo(report.path("axeConfiguration"));
        assertThat(details.path("scans").get(0).path("criterionSignals").get(0).path("category").asText()).isEqualTo("incomplete");
    }

    @Test
    void layoutProofFindsNewClippingEvenWhenTheTotalCountDoesNotChange() throws Exception {
        ObjectNode scan = (ObjectNode) mapper.readTree("""
                {"probes":{"textSpacing":{
                  "before":{"clippedElements":[{"key":"#es-old","target":1}],"textElements":2},
                  "after":{"clippedElements":[{"key":"#es-new","target":2,"scrollWidth":300}],"textElements":2}
                }}}
                """);
        AccessibilityAudit.addPragmaticProbes(scan);
        JsonNode observation = scan.path("observations").get(0);
        assertThat(observation.path("id").asText()).isEqualTo("text-spacing-layout");
        assertThat(observation.path("suspect").asInt()).isEqualTo(1);
        assertThat(observation.path("targets").get(0).asInt()).isEqualTo(2);
        assertThat(observation.path("measurements").get(0).path("key").asText()).isEqualTo("#es-new");
    }

    @Test
    void publicSummaryGroupsPagesWithoutExportingTechnicalOrPersonalData() throws Exception {
        ObjectNode report = (ObjectNode) mapper.readTree("""
                {"status":"completed","rgaaVersion":"4.1.2","finishedAt":"2026-11-05T23:30:00Z","scans":[
                  {"state":"home-desktop","url":"http://localhost:7070/user?token=secret",
                   "results":{"testEngine":{"version":"4.13.0"},"testEnvironment":{"userAgent":"Chromium"},
                     "violations":[{"id":"color-contrast","tags":["wcag143","wcag2aa","private@example.org"],"nodes":[{"html":"private@example.org"}]}]}},
                  {"state":"home-mobile","results":{"violations":[{"id":"color-contrast"}]}},
                  {"state":"users-update-desktop","results":{"violations":[{"id":"color-contrast"}]}}
                ]}
                """);
        ObjectNode summary = AccessibilityAudit.publicSummary(report);
        assertThat(summary.path("date").asText()).isEqualTo("2026-11-06");
        assertThat(summary.path("finishedAt").asText()).isEqualTo("2026-11-05T23:30:00Z");
        assertThat(summary.path("rgaaVersion").asText()).isEqualTo("4.1.2");
        assertThat(summary.path("scanCount").asInt()).isEqualTo(3);
        assertThat(summary.path("pages").toString()).isEqualTo("[\"home\",\"users\"]");
        assertThat(summary.path("findings")).hasSize(1);
        assertThat(summary.path("findings").get(0).path("pages").toString()).isEqualTo("[\"home\",\"users\"]");
        assertThat(summary.toString()).doesNotContain("localhost", "secret", "private@example.org", "nodes");
        ((ObjectNode) report.path("scans").get(0)).putObject("probes")
                .put("tabSamples", 12).put("html", "private@example.org");
        ObjectNode details = AccessibilityAudit.publicDetails(report);
        assertThat(details.path("scans")).hasSize(3);
        assertThat(details.path("scans").get(0).path("violations").get(0).path("elementCount").asInt()).isEqualTo(1);
        assertThat(details.path("scans").get(0).path("violations").get(0).path("criteria").toString()).isEqualTo("[\"wcag143\"]");
        assertThat(details.path("scans").get(0).path("probes").path("tabSamples").asInt()).isEqualTo(12);
        assertThat(details.toString()).doesNotContain("localhost", "secret", "private@example.org", "\"nodes\":", "\"html\":");
    }

    @Test
    void suspiciousDomImagesHaveActionableTargetsWithoutBecomingAxeViolations() throws Exception {
        ObjectNode report = (ObjectNode) mapper.readTree("""
                {"status":"completed","rgaaVersion":"4.1.2","finishedAt":"2026-11-06T13:00:00Z",
                 "scans":[{"state":"login-desktop","results":{},"observations":[
                  {"criterion":"1.1","id":"image-name","observed":2,"suspect":1,
                   "targets":["#es-logo > svg:nth-of-type(1)"]}]}]}
                """);
        ObjectNode details = AccessibilityAudit.publicDetails(report);
        assertThat(details.path("score").path("violations").asInt()).isZero();
        assertThat(details.path("assessment").path("nonconform").asInt()).isZero();
        JsonNode finding = details.path("findings").get(0);
        assertThat(finding.path("category").asText()).isEqualTo("incomplete");
        assertThat(finding.path("source").asText()).isEqualTo("dom");
        assertThat(finding.path("criteria").get(0).asText()).isEqualTo("1.1");
        assertThat(finding.path("targets").get(0).asText()).isEqualTo("#es-logo > svg:nth-of-type(1)");
    }

    @Test
    void incompleteOrEmptyAuditsCannotReplaceThePublishedSummary() throws Exception {
        assertThatThrownBy(() -> AccessibilityAudit.publicSummary(mapper.readTree("{\"status\":\"in-progress\"}")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> AccessibilityAudit.publicSummary(mapper.readTree("{\"status\":\"completed\",\"scans\":[]}")))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aCleanAuditDoesNotRetainPreviousFindings() throws Exception {
        ObjectNode summary = AccessibilityAudit.publicSummary(mapper.readTree("""
                {"status":"completed","finishedAt":"2026-11-05T12:00:00Z",
                 "scans":[{"state":"login-desktop","results":{"violations":[]}}]}
                """));
        assertThat(summary.path("findings")).isEmpty();
    }
}
