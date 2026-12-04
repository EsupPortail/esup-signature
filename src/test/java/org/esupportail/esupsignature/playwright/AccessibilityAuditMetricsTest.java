package org.esupportail.esupsignature.playwright;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AccessibilityAuditMetricsTest {

    @Test
    void skipLinkConsistencyNeedsWorkingEvidenceOnDifferentPagesOfTheSameFormat() throws Exception {
        ObjectMapper mapper = new ObjectMapper();
        ObjectNode report = (ObjectNode) mapper.readTree("""
                {"scans":[
                  {"state":"home-desktop","viewportWidth":1920,"probes":{"skipLink":{"complete":true,"signature":"A:0","x":8,"y":8}}},
                  {"state":"users-desktop","viewportWidth":1920,"probes":{"skipLink":{"complete":true,"signature":"A:0","x":8,"y":8}}},
                  {"state":"home-mobile","viewportWidth":390,"probes":{"skipLink":{"complete":false}}}
                ]}
                """);
        AccessibilityAuditMetrics.addSkipLinkConsistency(report);
        assertThat(report.path("scans").get(0).path("automaticTests").get(0).path("test").asText()).isEqualTo("12.7.2");
        assertThat(report.path("scans").get(1).path("automaticTests")).hasSize(1);
        assertThat(report.path("scans").get(2).has("automaticTests")).isFalse();
        ObjectNode second = (ObjectNode) report.path("scans").get(1);
        second.withObject("/probes/skipLink").put("complete", false);
        for (JsonNode scan : report.path("scans")) ((ObjectNode) scan).remove("automaticTests");
        AccessibilityAuditMetrics.addSkipLinkConsistency(report);
        assertThat(report.path("scans").get(0).has("automaticTests")).isFalse();
        second.withObject("/probes/skipLink").put("complete", true).put("signature", "A:1");
        AccessibilityAuditMetrics.addSkipLinkConsistency(report);
        assertThat(report.path("scans").get(0).has("automaticTests")).isFalse();
    }

    @Test
    void ruleStateCountsAreExclusiveEvenWhenAxeReturnsMixedNodeResults() throws Exception {
        JsonNode report = new ObjectMapper().readTree("""
                {"scans":[{"results":{
                  "passes":[{"id":"good"},{"id":"mixed"},{"id":"uncertain"}],
                  "violations":[{"id":"mixed"}],"incomplete":[{"id":"mixed"},{"id":"uncertain"}]}},
                  {"results":{"passes":[{"id":"mixed"}]}}]}
                """);
        JsonNode score = AccessibilityAuditMetrics.score(report);
        assertThat(score.path("total").asInt()).isEqualTo(4);
        assertThat(score.path("passes").asInt()).isEqualTo(2);
        assertThat(score.path("violations").asInt()).isEqualTo(1);
        assertThat(score.path("incomplete").asInt()).isEqualTo(1);
        assertThat(score.path("method").asText()).isEqualTo("axe-rule-state-v2");
        assertThat(score.path("rawCounts").path("passes").asInt()).isEqualTo(4);
    }

    @Test
    void completeTechnicalTestsAppearInCoverageWithoutChangingTheAxeScore() throws Exception {
        JsonNode report = new ObjectMapper().readTree("""
                {"scans":[{"state":"home-desktop","results":{},"automaticTests":[
                  {"test":"8.1.1","status":"conform"},{"test":"8.1.2","status":"conform"},
                  {"test":"8.1.3","status":"conform"},{"test":"999.1.1","status":"conform"}]}]}
                """);
        JsonNode entry = criterion(AccessibilityAuditMetrics.coverage(report), "8.1");
        assertThat(entry.path("testsWithSignals")).hasSize(3);
        assertThat(entry.path("status").asText()).isEqualTo("partial");
        assertThat(AccessibilityAuditMetrics.score(report).path("available").asBoolean()).isFalse();
    }

    @Test
    void preparedObservationsAreNotConfusedWithSuccessfulTestsOrUnimplementedChecks() throws Exception {
        JsonNode report = new ObjectMapper().readTree("""
                {"scans":[{"state":"home-desktop","results":{},"observations":[
                    {"criterion":"12.2","id":"navigation-consistency-review","observed":0,"suspect":0}]}]}
                """);
        JsonNode entry = criterion(AccessibilityAuditMetrics.coverage(report), "12.2");
        assertThat(entry.path("status").asText()).isEqualTo("assisted");
        assertThat(entry.path("passes").asInt()).isZero();
        assertThat(entry.path("testsWithSignals")).isEmpty();
        assertThat(AccessibilityAuditMetrics.score(report).path("available").asBoolean()).isFalse();
    }

    @Test
    void sourceDoctypeChecksDoNotTrustBrowserParserRepairs() {
        assertThat(AccessibilityAuditMetrics.html5SourceTests("\uFEFF <!--fixture-->\n<!DOCTYPE html>\n<html lang=\"fr\">"))
                .containsExactly("8.1.2", "8.1.3");
        assertThat(AccessibilityAuditMetrics.html5SourceTests("<html><!doctype html>")).isEmpty();
        assertThat(AccessibilityAuditMetrics.html5SourceTests("<!doctype html PUBLIC \"\"><html>")).isEmpty();
        assertThat(AccessibilityAuditMetrics.html5SourceTests("<html><script>const x='<!doctype html>';</script>")).isEmpty();
        assertThat(AccessibilityAuditMetrics.html5SourceTests("<!--><html><!-- --> <!doctype html><html>")).isEmpty();
    }

    @Test
    void aSingleFailingOrUncertainNodePreventsAnAutomaticSuccess() throws Exception {
        JsonNode mixed = new ObjectMapper().readTree("""
                {"passes":[{"id":"link-name"}], "violations":[{"id":"link-name"}],
                 "incomplete":[{"id":"link-name"}]}
                """);
        assertThat(AccessibilityAuditMetrics.ruleVerdict(mixed, "link-name")).isEqualTo("nonconform");
        ((ObjectNode) mixed).remove("violations");
        assertThat(AccessibilityAuditMetrics.ruleVerdict(mixed, "link-name")).isEqualTo("pending");
        ((ObjectNode) mixed).remove("incomplete");
        assertThat(AccessibilityAuditMetrics.ruleVerdict(mixed, "link-name")).isEqualTo("conform");
        assertThat(AccessibilityAuditMetrics.ruleVerdict(mixed, "unobserved")).isEqualTo("pending");
    }

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void changingTheConfiguredVersionRequiresUpdatingTheCatalog() throws Exception {
        JsonNode catalog = mapper.readTree("{\"version\":\"4.1.2\"}");
        AccessibilityAuditMetrics.validateCatalogVersion(catalog, "4.1.2");
        assertThatThrownBy(() -> AccessibilityAuditMetrics.validateCatalogVersion(catalog, "5.0"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void indeterminateResultsRemainInTheDenominatorAndInapplicableRulesAreExcluded() throws Exception {
        ObjectNode score = AccessibilityAuditMetrics.score(mapper.readTree("""
                {"scans":[{"results":{"passes":[{},{}],"violations":[{}],"incomplete":[{}],"inapplicable":[{},{},{}]}}]}
                """));
        assertThat(score.path("total").asInt()).isEqualTo(4);
        assertThat(score.path("percent").decimalValue()).isEqualByComparingTo("50.0");
    }

    @Test
    void missingEvaluationsDoNotProduceOneHundredPercentAndRoundingIsStable() throws Exception {
        ObjectNode empty = AccessibilityAuditMetrics.score(mapper.readTree("{\"scans\":[]}"));
        assertThat(empty.path("available").asBoolean()).isFalse();
        assertThat(empty.path("percent").isNull()).isTrue();
        ObjectNode rounded = AccessibilityAuditMetrics.score(mapper.readTree("""
                {"scans":[{"results":{"passes":[{}],"violations":[{},{}]}}]}
                """));
        assertThat(rounded.path("percent").decimalValue()).isEqualByComparingTo("33.3");
    }

    @Test
    void coverageKeepsAllCriteriaAndAggregatesFailuresAcrossPagesWithoutDoubleCountingTags() throws Exception {
        ObjectNode coverage = AccessibilityAuditMetrics.coverage(mapper.readTree("""
                {"scans":[
                  {"state":"home-desktop","results":{
                    "passes":[{"tags":["RGAA-1.1.1","RGAA-1.1.2"]},{"tags":["RGAA-8.5.1"]},{"tags":["RGAA-8.2.999"]}],
                    "incomplete":[{"tags":["RGAA-3.2.1"]}],
                    "inapplicable":[{"tags":["RGAA-2.1.1"]}]}},
                  {"state":"users-update-mobile","results":{"violations":[{"tags":["RGAA-1.1.1"]},{"tags":["RGAA-7.1.1"]}]}}
                ]}
                """));
        assertThat(coverage.path("criteria")).hasSize(106);
        assertThat(coverage.path("counts").path("issue").asInt()).isEqualTo(2);
        assertThat(coverage.path("counts").path("uncertain").asInt()).isEqualTo(1);
        assertThat(coverage.path("counts").path("partial").asInt()).isEqualTo(1);
        assertThat(coverage.path("counts").path("additional").asInt()
                + coverage.path("counts").path("judgment").asInt()).isEqualTo(102);
        assertThat(coverage.path("counts").path("absent").asInt()).isZero();
        int testCount = 0;
        for (JsonNode criterion : coverage.path("criteria")) {
            testCount += criterion.path("testCount").asInt();
            if ("1.1".equals(criterion.path("id").asText())) {
                assertThat(criterion.path("passes").asInt()).isEqualTo(1);
                assertThat(criterion.path("testsWithSignals")).hasSize(2);
                assertThat(criterion.path("pages")).hasSize(2);
            }
        }
        assertThat(testCount).isEqualTo(258);
    }

    @Test
    void absenceRequiresACompleteInventoryForEveryState() throws Exception {
        ObjectNode report = (ObjectNode) mapper.readTree("""
                {"scans":[{"state":"home-desktop","results":{},
                 "probes":{"inventory":{"complete":true,"frames":0,"temporalMedia":0}}}]}
                """);
        ObjectNode coverage = AccessibilityAuditMetrics.coverage(report);
        assertThat(criterion(coverage, "2.1").path("status").asText()).isEqualTo("absent");
        assertThat(criterion(coverage, "4.3").path("status").asText()).isEqualTo("absent");
        assertThat(criterion(coverage, "4.8").path("status").asText()).isEqualTo("judgment");
        ((ObjectNode) report.path("scans").get(0).path("probes").path("inventory")).put("complete", false);
        assertThat(criterion(AccessibilityAuditMetrics.coverage(report), "2.1").path("status").asText()).isEqualTo("additional");
        ((ObjectNode) report.path("scans").get(0).path("probes").path("inventory")).put("complete", true).put("frames", 1);
        assertThat(criterion(AccessibilityAuditMetrics.coverage(report), "2.1").path("status").asText()).isEqualTo("additional");
    }

    @Test
    void browserEvidenceIsMappedWithoutChangingTheAxeSuccessRate() throws Exception {
        JsonNode report = mapper.readTree("""
                {"scans":[{"state":"home-narrow","viewportWidth":320,"results":{"passes":[{}]},"probes":{
                  "doctypePresent":true,"focusedSamples":12,"focusStyleSamples":10,"reverseSamples":12,
                  "distinctTargets":5,"horizontalOverflowPixels":0,
                  "textSpacing":{"before":{"clipped":0,"overflow":0},"after":{"clipped":2,"overflow":0}},
                  "textZoom":{"before":{"clipped":0,"overflow":0},"after":{"clipped":0,"overflow":0}}
                }}]}
                """);
        ObjectNode coverage = AccessibilityAuditMetrics.coverage(report);
        assertThat(criterion(coverage, "8.1").path("status").asText()).isEqualTo("partial");
        assertThat(criterion(coverage, "10.7").path("status").asText()).isEqualTo("uncertain");
        assertThat(criterion(coverage, "10.11").path("status").asText()).isEqualTo("partial");
        assertThat(criterion(coverage, "10.12").path("status").asText()).isEqualTo("uncertain");
        assertThat(criterion(coverage, "10.4").path("sources").toString()).contains("browser");
        assertThat(AccessibilityAuditMetrics.score(report).path("percent").decimalValue()).isEqualByComparingTo("100.0");
    }

    private JsonNode criterion(JsonNode coverage, String id) {
        for (JsonNode criterion : coverage.path("criteria")) {
            if (id.equals(criterion.path("id").asText())) {
                return criterion;
            }
        }
        throw new AssertionError(id);
    }
}
