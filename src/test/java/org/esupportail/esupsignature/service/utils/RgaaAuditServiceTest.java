package org.esupportail.esupsignature.service.utils;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.info.BuildProperties;
import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RgaaAuditServiceTest {
    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({
            "0, 0, 0, 0, noncompliant",
            "50, 50, 0, 0, noncompliant",
            "49, 51, 0, 1, noncompliant",
            "49999, 50001, 0, 1, noncompliant",
            "50, 50, 0, 1, partial",
            "39, 0, 34, 35, partial",
            "99, 0, 1, 1, partial",
            "100, 0, 0, 1, compliant"
    })
    void declarationStatusUsesConfirmedCriteriaAndUnroundedThreshold(int conform, int nonconform, int pending,
                                                                   int scans, String expected) {
        ObjectNode assessment = new ObjectMapper().createObjectNode().put("conform", conform)
                .put("nonconform", nonconform).put("pending", pending).put("scanCount", scans);
        assertThat(RgaaAuditService.declarationStatus(assessment)).isEqualTo(expected);
    }

    @Test
    void packagedReviewsAreUsedUntilAdministrationCreatesAnExternalStore() throws Exception {
        RgaaAuditService service = new RgaaAuditService(mapper, null, directory.toString());
        ObjectNode packaged;
        try (InputStream input = new ClassPathResource("accessibility/rgaa/4.1.2/reviews.json").getInputStream()) {
            packaged = RgaaEarlCodec.decode(mapper.readTree(input), "reviews");
        }
        assertThat(packaged.path("reviews").size()).isPositive();
        assertThat(RgaaEarlCodec.decode(service.exportReviews(), "reviews")).isEqualTo(packaged);
        Path file = directory.resolve("4.1.2/reviews.json");
        assertThat(Files.exists(file)).isFalse();

        ObjectNode report = report();
        RgaaAuditService editable = new RgaaAuditService(mapper, null, directory.toString()) {
            @Override
            public JsonNode automaticReport() {
                return report;
            }
        };
        save(editable, "8.5", "conform");
        ObjectNode external = RgaaEarlCodec.decode(mapper.readTree(file.toFile()), "reviews");
        assertThat(external.path("reviews").path("home-desktop:8.5").path("tests")
                .path("8.5.1").path("evidence").asText()).isEqualTo("proof");
        assertThat(external.path("reviews").size()).isGreaterThanOrEqualTo(packaged.path("reviews").size());
        assertThat(RgaaEarlCodec.decode(service.exportReviews(), "reviews")).isEqualTo(external);
    }

    @Test
    void externalReviewsTakePriorityEvenWhenEmptyOrInvalid() throws Exception {
        RgaaAuditService service = new RgaaAuditService(mapper, null, directory.toString());
        Path file = directory.resolve("4.1.2/reviews.json");
        Files.createDirectories(file.getParent());
        Files.writeString(file, "{\"formatVersion\":1,\"rgaaVersion\":\"4.1.2\",\"reviews\":{}}");
        assertThat(RgaaEarlCodec.decode(service.exportReviews(), "reviews").path("reviews")).isEmpty();
        Files.writeString(file, "{}");
        assertThatThrownBy(service::exportReviews).isInstanceOf(IOException.class)
                .hasMessage("rgaa.admin.error.storage");
    }

    @Test
    void declarationStatusRefreshesWhenReviewsChange(@TempDir Path directory) throws Exception {
        ObjectMapper mapper = new ObjectMapper();
        RgaaAuditService service = org.mockito.Mockito.spy(new RgaaAuditService(mapper, null, directory.toString()));
        org.mockito.Mockito.doReturn(
                mapper.createObjectNode().put("scanCount", 1).put("conform", 49).put("pending", 51),
                mapper.createObjectNode().put("scanCount", 1).put("conform", 50).put("pending", 50))
                .when(service).assessment();
        assertThat(service.declarationStatus()).isEqualTo("noncompliant");
        assertThat(service.declarationStatus()).isEqualTo("noncompliant");
        org.mockito.Mockito.verify(service, org.mockito.Mockito.times(1)).assessment();
        Path file = directory.resolve(service.version()).resolve("reviews.json");
        Files.createDirectories(file.getParent());
        Files.writeString(file, "{}");
        assertThat(service.declarationStatus()).isEqualTo("partial");
    }

    @Test
    void auditAndReviewDatesKeepTimesInBothDisplayModes() throws Exception {
        ObjectNode report = report();
        report.put("finishedAt", "2026-11-09T13:16:39Z");
        RgaaAuditService service = service(report, "4.1.2");
        service.saveCell("home", "8.6.1", cellValues(service, "home", "8.6.1", "conform"), "admin");
        JsonNode summary = service.assessment();
        assertThat(summary.path("automaticAuditDate").asText()).isEqualTo("2026-11-09T13:16:39Z");
        assertThat(summary.path("automaticAuditDateLabel").asText()).isEqualTo(
                java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")
                        .withZone(java.time.ZoneId.systemDefault()).format(java.time.Instant.parse("2026-11-09T13:16:39Z")));
        assertThat(summary.path("manualAuditDate").asText()).contains("T");
        assertThat(summary.path("manualAuditDateLabel").asText()).matches("\\d{2}/\\d{2}/\\d{4} \\d{2}:\\d{2}");
        assertThat(service.matrix(true).path("summary").path("manualAuditDateLabel"))
                .isEqualTo(summary.path("manualAuditDateLabel"));
        report.remove("finishedAt");
        assertThat(service.assessment().path("automaticAuditDateLabel").asText()).isEqualTo(report.path("date").asText());
    }

    @Test
    void catalogVersionIsUsedWhenBuildMetadataIsAbsent() throws Exception {
        Properties blankVersion = new Properties();
        blankVersion.setProperty("rgaa.version", " ");
        for (BuildProperties build : new BuildProperties[]{null, new BuildProperties(new Properties()),
                new BuildProperties(blankVersion)}) {
            RgaaAuditService service = new RgaaAuditService(mapper, build, directory.toString());
            assertThat(service.version()).isEqualTo(service.catalog().path("version").asText()).isEqualTo("4.1.2");
            // Reading an absent review store also validates the version used in its path.
            assertThat(RgaaEarlCodec.decode(service.exportReviews(), "reviews").path("rgaaVersion").asText())
                    .isEqualTo("4.1.2");
        }
    }

    @Test
    void buildVersionRemainsAuthoritativeWhenPresent() throws Exception {
        Properties properties = new Properties();
        properties.setProperty("rgaa.version", "4.2");
        RgaaAuditService service = new RgaaAuditService(mapper, new BuildProperties(properties), directory.toString());
        assertThat(service.version()).isEqualTo("4.2");
    }

    @Test
    void observationReviewIgnoresLegacyDomNoiseButReopensOnRelevantMeasurements() throws Exception {
        ObjectNode report = report();
        ObjectNode scan = (ObjectNode) report.path("scans").get(0);
        scan.put("page", "home");
        ObjectNode observation = scan.putArray("observations").addObject()
                .put("id", "session-timeout-review").put("observed", 1).put("suspect", 0).put("complete", false);
        RgaaAuditService service = service(report, "4.1.2");
        service.saveCell("home", "13.1.4", cellValues(service, "home", "13.1.4", "conform"), "admin");
        scan.put("uiHash", "new-css").put("contentHash", "new-content").put("accessibilityContrast", true);
        scan.withObject("/probes/testFingerprints").put("13.1.4", "old-global-hash-changed");
        scan.withObject("/probes").put("testFingerprintScheme", "semantic-v1");
        observation.putArray("targets").add("#unrelated-layout-change");
        scan.withArray("observations").addObject().put("id", "text-contrast-review").put("suspect", 10);
        assertThat(service.cell("home", "13.1.4").path("manualApplied").asBoolean()).isTrue();
        JsonNode decision = RgaaEarlCodec.decode(service.exportReviews(), "reviews")
                .path("reviews").path("home-desktop:13.1").path("tests").path("13.1.4");
        assertThat(decision.path("fingerprintScheme").asText()).isEqualTo("test-v2");
        assertThat(decision.path("fingerprintScope").asText()).isEqualTo("observations-v1");
        observation.put("observed", 2);
        assertThat(service.cell("home", "13.1.4").path("manualApplied").asBoolean()).isFalse();
    }

    @Test
    void scopedReviewSurvivesUnrelatedChangesButExpiresWhenItsElementsChange() throws Exception {
        ObjectNode report = report();
        ObjectNode scan = (ObjectNode) report.path("scans").get(0);
        scan.put("page", "home");
        scan.withObject("/probes/testFingerprints").put("8.6.1", "title-proof");
        scan.withObject("/probes").put("testFingerprintScheme", "semantic-v1");
        RgaaAuditService service = service(report, "4.1.2");
        service.saveCell("home", "8.6.1", cellValues(service, "home", "8.6.1", "conform"), "admin");
        scan.put("uiHash", "unrelated-css-change");
        scan.withObject("/timings").put("axeMs", 1234);
        scan.withObject("/probes/testFingerprints").put("1.1.1", "other-images");
        assertThat(service.cell("home", "8.6.1").path("manualApplied").asBoolean()).isTrue();
        assertThat(service.cell("home", "8.6.1").path("status").asText()).isEqualTo("conform");
        scan.withObject("/probes/testFingerprints").put("8.6.1", "changed-title");
        assertThat(service.cell("home", "8.6.1").path("manualApplied").asBoolean()).isFalse();
        assertThat(service.cell("home", "8.6.1").path("status").asText()).isEqualTo("pending");
    }

    @Test
    void unrelatedButtonsDoNotMakeAbsentFieldsOrOptionGroupsApplicable() throws Exception {
        ObjectNode report = report();
        ObjectNode scan = (ObjectNode) report.path("scans").get(0);
        scan.withObject("/probes/inventory").put("complete", true).put("forms", 4);
        ObjectNode inventory = scan.withObject("/probes/testInventory");
        RgaaAuditService service = service(report, "4.1.2");
        for (String test : new String[]{"11.1.3", "11.2.6", "11.3.1", "11.3.2", "11.4.1", "11.4.2", "11.4.3",
                "11.8.1", "11.8.3", "11.9.1", "11.10.1", "11.10.2", "11.10.3", "11.10.4", "11.10.5",
                "11.10.6", "11.10.7", "11.11.1", "11.11.2", "11.13.1"}) {
            // Missing measurements and present subjects must still require judgment.
            assertThat(service.testAssessment(scan, test).path("status").asText()).isEqualTo("pending");
            inventory.put(test, 0);
            assertThat(service.testAssessment(scan, test).path("status").asText()).isEqualTo("inapplicable");
            inventory.put(test, 1);
            assertThat(service.testAssessment(scan, test).path("status").asText()).isEqualTo("pending");
            inventory.remove(test);
        }
        inventory.put("11.8.3", 0);
        scan.withObject("/probes/inventory").put("complete", false);
        assertThat(service.testAssessment(scan, "11.8.3").path("status").asText()).isEqualTo("pending");
        scan.withObject("/probes/inventory").put("complete", true);
        scan.withArray("criterionSignals").addObject().put("rule", "fixture-failure").put("category", "violations")
                .putArray("tests").add("11.8.3");
        assertThat(service.testAssessment(scan, "11.8.3").path("status").asText()).isEqualTo("nonconform");
    }

    @Test
    void layoutAndFocusHeuristicsRequireReviewInsteadOfDeclaringFailure() throws Exception {
        ObjectNode report = report();
        ObjectNode scan = (ObjectNode) report.path("scans").get(0);
        RgaaAuditService service = service(report, "4.1.2");
        for (String[] mapping : new String[][]{{"10.4.1", "text-zoom-layout"}, {"10.7.1", "focus-appearance"},
                {"10.11.1", "reflow-layout"}, {"10.12.1", "text-spacing-layout"}}) {
            ObjectNode observation = scan.putArray("observations").addObject().put("id", mapping[1])
                    .put("complete", true).put("observed", 1).put("suspect", 1);
            assertThat(service.testAssessment(scan, mapping[0]).path("status").asText()).isEqualTo("pending");
            observation.put("suspect", 0);
            assertThat(service.testAssessment(scan, mapping[0]).path("status").asText()).isEqualTo("conform");
        }
    }

    @Test
    void unqualifiedSvgIsAnActionableDeductionWithContextInTheCompactExport() throws Exception {
        ObjectNode report = report();
        report.put("axeVersion", "4.14.0").put("auditId", "svg-fixture");
        report.putObject("axeConfiguration").putArray("blockingImpacts").add("critical");
        report.put("blockingViolations", 0);
        ObjectNode scan = (ObjectNode) report.path("scans").get(0);
        scan.put("contentHash", "content").put("uiHash", "ui").put("applicationVersion", "test");
        ObjectNode proof = scan.putArray("observations").addObject().put("id", "svg-qualification")
                .put("observed", 1).put("suspect", 1).put("complete", true).put("failureComplete", true);
        proof.putArray("targets").add("#es-vector");
        ObjectNode raw = mapper.createObjectNode().put("status", "completed").put("rgaaVersion", "4.1.2").put("auditId", "svg-fixture");
        ObjectNode rawScan = scan.deepCopy();
        raw.putArray("scans").add(rawScan);
        ObjectNode results = rawScan.putObject("results");
        results.putObject("testEngine").put("version", "4.14.0");
        ObjectNode node = results.putArray("domEvidence").addObject().put("id", "svg-qualification").putArray("nodes").addObject()
                .put("html", "<svg id=\"es-vector\"></svg>").put("parentHtml", "<button aria-label=\"Ouvrir\">...</button>")
                .put("controlName", "Ouvrir").put("reason", "svg-unqualified").put("confidence", "medium");
        node.putArray("target").add("#es-vector");
        Path file = directory.resolve("svg-audit.json");
        mapper.writeValue(file.toFile(), raw);
        RgaaAuditService service = service(report, "4.1.2");
        ObjectNode decision = service.testAssessment(scan, "1.1.5");
        assertThat(decision.path("status").asText()).isEqualTo("nonconform");
        assertThat(decision.path("deduction").asText()).isEqualTo("pragmatic");
        ObjectNode compact = service.compactCorrection(service.exportCorrection(file));
        assertThat(compact.path("data").path("axeConfiguration")).isEqualTo(report.path("axeConfiguration"));
        assertThat(compact.path("data").path("blockingViolations").asInt(-1)).isZero();
        JsonNode snippet = compact.path("data").path("diagnostics").path("d1").path("snippets").get(0);
        assertThat(snippet.path("html").asText()).contains("es-vector");
        assertThat(snippet.path("controlName").asText()).isEqualTo("Ouvrir");
        assertThat(snippet.path("explanation").asText()).doesNotStartWith("rgaa.reason.");
        proof.put("suspect", 0);
        assertThat(service.testAssessment(scan, "1.1.5").path("status").asText()).isEqualTo("conform");
        proof.put("observed", 0);
        assertThat(service.testAssessment(scan, "1.1.5").path("status").asText()).isEqualTo("inapplicable");
    }

    @Test
    void missingPrerequisiteRemovesRelevanceWorkButDoesNotHidePresenceFailures() throws Exception {
        ObjectNode report = report();
        ObjectNode scan = (ObjectNode) report.path("scans").get(0);
        scan.putArray("observations").addObject().put("id", "document-title").put("observed", 1).put("suspect", 1);
        scan.putArray("automaticTests").addObject().put("test", "8.5.1").put("status", "nonconform");
        RgaaAuditService service = service(report, "4.1.2");
        assertThat(service.testAssessment(scan, "8.5.1").path("status").asText()).isEqualTo("nonconform");
        ObjectNode relevance = service.testAssessment(scan, "8.6.1");
        assertThat(relevance.path("status").asText()).isEqualTo("inapplicable");
        assertThat(relevance.path("prerequisite").asText()).isEqualTo("document-title");
        ((ObjectNode) scan.path("observations").get(0)).put("suspect", 0);
        assertThat(service.testAssessment(scan, "8.6.1").path("status").asText()).isEqualTo("pending");
        scan.withArray("criterionSignals").addObject().put("rule", "relevance-failure").put("category", "violations")
                .putArray("tests").add("8.6.1");
        ((ObjectNode) scan.path("observations").get(0)).put("suspect", 1);
        assertThat(service.testAssessment(scan, "8.6.1").path("status").asText()).isEqualTo("nonconform");
    }

    @Test
    void linkedNonApplicabilityFollowsHumanEvidenceWithoutOverwritingChildAnswers() throws Exception {
        ObjectNode report = report();
        ObjectNode scan = (ObjectNode) report.path("scans").get(0);
        scan.put("page", "home");
        scan.withObject("/probes").put("testFingerprintScheme", "semantic-v1");
        scan.withObject("/probes/testFingerprints").put("8.6.1", "original-title");
        RgaaAuditService service = service(report, "4.1.2");
        Map<String, String> staleChild = cellValues(service, "home", "8.6.1", "conform");
        save(service, "8.5", "inapplicable");
        assertThatThrownBy(() -> service.saveCell("home", "8.6.1", staleChild, "admin"))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("rgaa.admin.error.conflict");
        String original = service.exportReviews().toString();
        assertThat(service.cell("home", "8.6.1").path("status").asText()).isEqualTo("inapplicable");
        ObjectNode exported = RgaaEarlCodec.decode(service.exportCorrection(), "correction");
        boolean found = false;
        for (JsonNode result : exported.path("scans").get(0).path("testAssessments")) {
            if ("8.6.1".equals(result.path("test").asText())) {
                found = true;
                assertThat(result.path("status").asText()).isEqualTo("inapplicable");
                assertThat(result.path("sourceReviews").get(0).asText()).isEqualTo("8.5.1");
                assertThat(result.path("manualApplied").asBoolean()).isTrue();
            }
        }
        assertThat(found).isTrue();
        assertThat(service.exportReviews().toString()).isEqualTo(original);
        service.saveCell("home", "8.6.1", cellValues(service, "home", "8.6.1", "pending"), "admin");
        assertThat(service.cell("home", "8.6.1").path("status").asText()).isEqualTo("pending");
        service.saveCell("home", "8.6.1", cellValues(service, "home", "8.6.1", "conform"), "admin");
        assertThat(service.cell("home", "8.6.1").path("status").asText()).isEqualTo("conform");
        scan.withObject("/probes/testFingerprints").put("8.6.1", "changed-title");
        assertThat(service.cell("home", "8.6.1").path("status").asText()).isEqualTo("pending");
    }

    @Test
    void dependencyCyclesAndLegacyConclusionsCannotInventNewAbsences() throws Exception {
        ObjectNode report = report();
        ObjectNode scan = (ObjectNode) report.path("scans").get(0);
        scan.putArray("testAssessments").addObject().put("test", "8.5.1").put("status", "inapplicable");
        RgaaAuditService service = service(report, "4.1.2");
        assertThat(service.testAssessment(scan, "8.5.1").path("basis").asText()).isEqualTo("legacy");
        assertThat(service.testAssessment(scan, "8.6.1").path("status").asText()).isEqualTo("pending");
        ((ObjectNode) service.catalog().path("automationPolicy").path("tests").path("8.5.1"))
                .putArray("requires").add("8.6.1");
        scan.putArray("observations");
        assertThat(service.testAssessment(scan, "8.6.1").path("status").asText()).isEqualTo("pending");
        ObjectNode historical = service.testAssessment(scan, "8.5.1");
        assertThat(historical.path("status").asText()).isEqualTo("pending");
        assertThat(historical.path("causes").toString()).contains("historical-recheck");
    }

    @Test
    void automaticDependenciesRequireEveryParentAndRetainCurrentFailures() throws Exception {
        ObjectNode report = report();
        ObjectNode scan = (ObjectNode) report.path("scans").get(0);
        scan.putArray("automaticTests").addObject().put("test", "8.5.1").put("status", "inapplicable");
        RgaaAuditService service = service(report, "4.1.2");
        assertThat(service.testAssessment(scan, "8.6.1").path("status").asText()).isEqualTo("inapplicable");
        ObjectNode child = (ObjectNode) service.catalog().path("automationPolicy").path("tests").path("8.6.1");
        child.withArray("requires").add("8.3.1");
        assertThat(service.testAssessment(scan, "8.6.1").path("status").asText()).isEqualTo("pending");
        scan.withArray("automaticTests").addObject().put("test", "8.3.1").put("status", "inapplicable");
        assertThat(service.testAssessment(scan, "8.6.1").path("status").asText()).isEqualTo("inapplicable");
        scan.withArray("automaticTests").addObject().put("test", "8.6.1").put("status", "nonconform");
        assertThat(service.testAssessment(scan, "8.6.1").path("status").asText()).isEqualTo("nonconform");
    }

    @Test
    void practicalDeductionsProduceActionableFailuresAndExplicitPartialSuccesses() throws Exception {
        ObjectNode report = report();
        ObjectNode scan = (ObjectNode) report.path("scans").get(0);
        scan.putObject("probes").putObject("inventory").put("complete", true);
        ObjectNode observation = scan.putArray("observations").addObject().put("id", "visible-field-name")
                .put("complete", true).put("failureComplete", true).put("observed", 1).put("suspect", 1);
        observation.putArray("targets").add("#es-name");
        RgaaAuditService service = service(report, "4.1.2");
        assertThat(service.testAssessment(scan, "11.2.5").path("status").asText()).isEqualTo("nonconform");
        JsonNode finding = service.findings(report).get(0);
        assertThat(finding.path("category").asText()).isEqualTo("violations");
        assertThat(finding.path("reviewOnly").asBoolean()).isFalse();
        assertThat(finding.path("tests").toString()).contains("11.2.5");
        assertThat(finding.path("targets").get(0).asText()).isEqualTo("#es-name");
        observation.put("suspect", 0);
        ObjectNode result = service.testAssessment(scan, "11.2.5");
        assertThat(result.path("status").asText()).isEqualTo("conform");
        assertThat(result.path("coverage").asText()).isEqualTo("partial");
        assertThat(result.path("deduction").asText()).isEqualTo("pragmatic");
        ((ObjectNode) scan.path("probes").path("inventory")).put("complete", false);
        assertThat(service.testAssessment(scan, "11.2.5").path("status").asText()).isEqualTo("conform");
        observation.put("complete", false);
        assertThat(service.testAssessment(scan, "11.2.5").path("status").asText()).isEqualTo("pending");
        ObjectNode axeFailure = scan.putArray("criterionSignals").addObject().put("rule", "label-content-name-mismatch")
                .put("category", "violations");
        axeFailure.putArray("tests").add("11.2.5");
        result = service.testAssessment(scan, "11.2.5");
        assertThat(result.path("status").asText()).isEqualTo("nonconform");
        assertThat(result.has("deduction")).isFalse();
    }

    @TempDir
    Path directory;
    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void aBlockedSkipLinkRetainsTheExactCauseWithoutInventingANonconformity() throws Exception {
        ObjectNode report = report();
        ObjectNode scan = (ObjectNode) report.path("scans").get(0);
        scan.putArray("automaticTests").addObject().put("test", "12.7.1").put("status", "pending")
                .put("check", "functional-skip-link").put("reason", "skip-hidden");
        ObjectNode assessment = service(report, "4.1.2").testAssessment(scan, "12.7.1");
        assertThat(assessment.path("status").asText()).isEqualTo("pending");
        assertThat(assessment.path("causes").get(0).path("code").asText()).isEqualTo("skip-hidden");
        assertThat(assessment.path("causes").get(0).path("rule").asText()).isEqualTo("functional-skip-link");
        assertThat(assessment.path("causes").get(0).path("message").asText()).doesNotStartWith("rgaa.cause.");
    }

    @Test
    void reviewObservationsLocateWorkWithoutInventingCoverageOrConformance() throws Exception {
        ObjectNode report = report();
        ObjectNode scan = (ObjectNode) report.path("scans").get(0);
        ObjectNode observation = scan.putArray("observations").addObject().put("id", "color-information-review")
                .put("criterion", "3.1").put("complete", false).put("observed", 2).put("suspect", 0);
        observation.putArray("candidates").add("#es-message");
        RgaaAuditService service = service(report, "4.1.2");
        ObjectNode result = service.testAssessment(scan, "3.1.1");
        assertThat(result.path("status").asText()).isEqualTo("pending");
        assertThat(result.path("coverage").asText()).isEqualTo("none");
        assertThat(result.path("reviewRequired").asBoolean()).isTrue();
        JsonNode finding = service.findings(report).get(0);
        assertThat(finding.path("targets").get(0).asText()).isEqualTo("#es-message");
        assertThat(finding.path("reviewOnly").asBoolean()).isTrue();
        assertThat(finding.path("tests").toString()).contains("3.1.1");
        observation.put("observed", 0);
        assertThat(service.testAssessment(scan, "3.1.1").path("status").asText()).isEqualTo("pending");
        for (JsonNode criterion : service.catalog().path("criteria")) {
            for (JsonNode test : criterion.path("tests")) {
                assertThat(service.catalog().path("automationPolicy").path("tests").path(test.asText()).isEmpty())
                        .as(test.asText()).isFalse();
            }
        }
    }

    @Test
    void newDeductionsRequireCompleteEvidenceAndKeepExceptionsOpen() throws Exception {
        ObjectNode report = report();
        ObjectNode scan = (ObjectNode) report.path("scans").get(0);
        scan.putObject("probes").putObject("inventory").put("complete", true);
        ObjectNode observation = scan.putArray("observations").addObject().put("id", "visible-link-name")
                .put("complete", true).put("observed", 2).put("suspect", 0);
        RgaaAuditService service = service(report, "4.1.2");
        assertThat(service.testAssessment(scan, "6.1.5").path("status").asText()).isEqualTo("conform");
        for (JsonNode row : service.reference().path("tests")) {
            if ("6.1.5".equals(row.path("id").asText())) {
                assertThat(row.path("full").asBoolean()).isTrue();
                assertThat(row.path("manual").asBoolean()).isTrue();
            }
        }
        observation.put("suspect", 1);
        assertThat(service.testAssessment(scan, "6.1.5").path("status").asText()).isEqualTo("pending");
        observation.put("failureComplete", true);
        assertThat(service.testAssessment(scan, "6.1.5").path("status").asText()).isEqualTo("nonconform");
        observation.remove("failureComplete");
        observation.put("suspect", 0).put("complete", false);
        assertThat(service.testAssessment(scan, "6.1.5").path("status").asText()).isEqualTo("pending");
        observation.put("id", "refresh-delay").put("complete", true);
        assertThat(service.testAssessment(scan, "13.1.1").path("status").asText()).isEqualTo("conform");
        observation.put("suspect", 1);
        assertThat(service.testAssessment(scan, "13.1.1").path("status").asText()).isEqualTo("pending");
        observation.put("observed", 0).put("suspect", 0);
        assertThat(service.testAssessment(scan, "13.1.1").path("status").asText()).isEqualTo("inapplicable");
        observation.put("id", "presentation-only-elements").put("observed", 1).put("suspect", 1)
                .put("complete", false).put("failureComplete", true);
        assertThat(service.testAssessment(scan, "8.9.1").path("status").asText()).isEqualTo("nonconform");
        observation.put("observed", 0).put("suspect", 0);
        assertThat(service.testAssessment(scan, "8.9.1").path("status").asText()).isEqualTo("pending");
        scan.withObject("/probes").putObject("testInventory").put("6.1.4", 0);
        assertThat(service.testAssessment(scan, "6.1.4").path("status").asText()).isEqualTo("inapplicable");
        scan.withObject("/probes/inventory").put("complete", false);
        assertThat(service.testAssessment(scan, "6.1.4").path("status").asText()).isEqualTo("pending");
    }

    @Test
    void correctionExportKeepsSourceLayersUsesTheSameFusionAndDoesNotModifyReviewsOrSnapshot() throws Exception {
        ObjectNode report = report();
        ObjectNode scan = (ObjectNode) report.path("scans").get(0);
        scan.put("page", "home");
        scan.putArray("automaticTests").addObject().put("test", "8.5.1").put("status", "conform");
        RgaaAuditService service = service(report, "4.1.2");
        service.saveCell("home", "8.6.1", cellValues(service, "home", "8.6.1", "nonconform"), "admin");
        assertThat(service.cell("home", "8.6.1").path("manualApplied").asBoolean()).isTrue();
        assertThat(service.cell("home", "8.6.1").path("reviewReason").asText()).isNotBlank();
        JsonNode reviewedCriterion = null;
        for (JsonNode row : service.assessment().path("criteria")) {
            if ("8.6".equals(row.path("id").asText())) {
                reviewedCriterion = row;
            }
        }
        assertThat(reviewedCriterion).isNotNull();
        assertThat(reviewedCriterion.path("manualApplied").asBoolean()).isTrue();
        assertThat(reviewedCriterion.path("reviewReason").asText())
                .isEqualTo(service.cell("home", "8.6.1").path("reviewReason").asText());
        service.saveCell("home", "8.3.1", cellValues(service, "home", "8.3.1", "conform"), "admin");
        ObjectNode manual = RgaaEarlCodec.decode(service.exportReviews(), "reviews");
        ((ObjectNode) manual.path("reviews").path("home-desktop:8.3").path("tests").path("8.3.1")).put("fingerprint", "obsolete");
        Path reviews = directory.resolve("4.1.2/reviews.json");
        mapper.writeValue(reviews.toFile(), RgaaEarlCodec.encode(manual, "reviews"));
        byte[] originalReviews = Files.readAllBytes(reviews);
        ObjectNode automaticSummary = service.automaticAssessment(report);
        automaticSummary.put("manualAuditDate", service.assessment().path("manualAuditDate").asText());
        automaticSummary.put("manualAuditDateLabel", service.assessment().path("manualAuditDateLabel").asText());
        assertThat(service.matrix(true).path("summary")).isEqualTo(automaticSummary);
        assertThat(service.assessment().path("manualAuditDate").asText()).isNotBlank();
        assertThat(service.assessment().path("automaticAuditDate").asText()).isEqualTo(report.path("date").asText());
        assertThat(service.cell("home", "8.6.1", true).path("manualApplied").asBoolean()).isFalse();
        assertThat(service.cell("home", "8.6.1", true).path("readOnly").asBoolean()).isTrue();
        assertThat(service.cell("home", "8.6.1", true).path("status").asText()).isEqualTo("pending");
        assertThat(Files.readAllBytes(reviews)).isEqualTo(originalReviews);

        String originalSnapshot = report.toString();
        ObjectNode earl = service.exportCorrection(directory.resolve("missing.json"));
        String completeExport = earl.toString();
        ObjectNode compact = service.compactCorrection(earl);
        assertThat(compact.path("app:kind").asText()).isEqualTo("correction-compact");
        assertThat(compact.path("@graph")).hasSize(1);
        assertThat(compact.path("@graph").get(0).path("earl:result").path("earl:info").asText()).isNotBlank();
        assertThat(compact.path("@graph").get(0).has("dct:source")).isFalse();
        assertThat(compact.path("data").path("confirmedFailures")).hasSize(1);
        assertThat(compact.path("data").path("toReview")).isEmpty();
        assertThat(compact.path("data").path("omittedReviewTasks").asInt()).isPositive();
        assertThat(compact.path("data").path("reviewBacklog")).isNotEmpty();
        assertThat(compact.path("data").path("causes")).isNotEmpty();
        for (JsonNode task : compact.path("data").path("reviewBacklog")) {
            assertThat(compact.path("data").path("reference").has(task.path("test").asText())).isTrue();
            for (JsonNode occurrence : task.path("occurrences")) {
                assertThat(occurrence.path("causes")).isNotEmpty();
                for (JsonNode id : occurrence.path("causes")) {
                    assertThat(compact.path("data").path("causes").has(id.asText())).isTrue();
                }
            }
        }
        assertThat(compact.path("data").path("completeAudit").asBoolean()).isFalse();
        assertThat(compact.path("data").has("scans")).isFalse();
        assertThat(compact.path("data").has("manual")).isFalse();
        assertThat(compact.path("data").path("assessment").has("criteria")).isFalse();
        assertThat(compact.toString().length()).isLessThan(completeExport.length() / 2);
        assertThat(earl.toString()).isEqualTo(completeExport);
        ObjectNode exported = RgaaEarlCodec.decode(earl, "correction");
        assertThat(earl.path("app:kind").asText()).isEqualTo("correction");
        assertThat(earl.path("@graph").findValuesAsText("app:layer")).contains("effective", "automatic", "manual");
        assertThat(earl.path("@graph").findValuesAsText("@id")).contains("earl:semiAuto");
        JsonNode effective = exported.path("scans").get(0).path("testAssessments");
        Map<String, JsonNode> tests = new LinkedHashMap<>();
        for (JsonNode test : effective) tests.put(test.path("test").asText(), test);
        assertThat(tests.get("8.6.1").path("status").asText()).isEqualTo("nonconform");
        assertThat(tests.get("8.6.1").path("manualApplied").asBoolean()).isTrue();
        assertThat(tests.get("8.3.1").path("status").asText()).isEqualTo("pending");
        assertThat(tests.get("8.3.1").path("reviewCurrent").asBoolean()).isFalse();
        assertThat(exported.path("manual").path("reviews").path("home-desktop:8.3").path("tests").path("8.3.1")
                .path("status").asText()).isEqualTo("conform");
        assertThat(exported.path("confirmedFailures")).hasSize(1);
        assertThat(exported.path("confirmedFailures").get(0).path("test").asText()).isEqualTo("8.6.1");
        assertThat(exported.path("confirmedFailures").get(0).path("needsLocalization").asBoolean()).isTrue();
        assertThat(exported.path("reference").path("tests").get(0).path("testText").asText()).contains("image");
        assertThat(exported.path("rawEvidence").path("availability").asText()).isEqualTo("missing");
        for (String count : new String[]{"conform", "nonconform", "inapplicable", "pending"}) {
            assertThat(exported.path("assessment").path(count)).isEqualTo(service.assessment().path(count));
        }
        assertThat(Files.readAllBytes(reviews)).isEqualTo(originalReviews);
        assertThat(report.toString()).isEqualTo(originalSnapshot);
    }

    @Test
    void correctionExportIncludesOnlyRawEvidenceMatchingTheLoadedSnapshot() throws Exception {
        ObjectNode report = report();
        report.put("axeVersion", "4.14.0").put("auditId", "fixture-audit");
        ObjectNode scan = (ObjectNode) report.path("scans").get(0);
        scan.put("contentHash", "content").put("uiHash", "ui").put("applicationVersion", "test");
        scan.putArray("observations");
        scan.putArray("automaticTests");
        scan.putArray("criterionSignals").addObject().put("category", "violations").put("rule", "color-contrast")
                .put("criterion", "3.2").putArray("tests").add("3.2.1");
        ObjectNode violation = scan.putArray("violations").addObject().put("id", "color-contrast").put("elementCount", 1);
        violation.putArray("tests").add("3.2.1");
        violation.putArray("targets").add("#es-fix");
        ObjectNode raw = mapper.createObjectNode().put("status", "completed").put("rgaaVersion", "4.1.2").put("auditId", "fixture-audit");
        ObjectNode rawScan = scan.deepCopy();
        raw.putArray("scans").add(rawScan);
        ObjectNode results = rawScan.putObject("results");
        results.putObject("testEngine").put("version", "4.14.0");
        results.putArray("violations").addObject().put("id", "color-contrast").putArray("nodes")
                .addObject().put("html", "<button id=\"es-fix\">Fix</button>").put("failureSummary", "Insufficient contrast")
                .putArray("target").add("#es-fix");
        Path file = directory.resolve("audit.json");
        mapper.writeValue(file.toFile(), raw);
        RgaaAuditService service = service(report, "4.1.2");
        ObjectNode complete = service.exportCorrection(file);
        ObjectNode compact = service.compactCorrection(complete);
        JsonNode compactData = compact.path("data");
        assertThat(compactData.path("diagnostics").path("d1").path("snippets").get(0).path("html").asText()).contains("es-fix");
        assertThat(compactData.path("rawEvidence").has("scans")).isFalse();
        String diagnosticId = compactData.path("confirmedFailures").get(0).path("diagnostics").get(0).asText();
        assertThat(compactData.path("diagnostics").has(diagnosticId)).isTrue();
        ((com.fasterxml.jackson.databind.node.ArrayNode) complete.path("data").path("confirmedFailures"))
                .add(complete.path("data").path("confirmedFailures").get(0).deepCopy());
        assertThat(service.compactCorrection(complete).path("data").path("diagnostics")).hasSize(compactData.path("diagnostics").size());
        ObjectNode exported = RgaaEarlCodec.decode(service.exportCorrection(file), "correction");
        assertThat(exported.path("rawEvidence").path("availability").asText()).isEqualTo("included");
        assertThat(exported.path("rawEvidence").path("scans").path("home-desktop").path("violations").get(0)
                .path("nodes").get(0).path("html").asText()).contains("es-fix");
        assertThat(exported.path("confirmedFailures").get(0).path("needsLocalization").asBoolean()).isFalse();
        rawScan.put("contentHash", "different");
        mapper.writeValue(file.toFile(), raw);
        exported = RgaaEarlCodec.decode(service.exportCorrection(file), "correction");
        assertThat(exported.path("rawEvidence").path("availability").asText()).isEqualTo("mismatch");
        assertThat(exported.path("rawEvidence").has("scans")).isFalse();
        rawScan.put("contentHash", "content");
        raw.put("auditId", "another-audit");
        mapper.writeValue(file.toFile(), raw);
        assertThat(RgaaEarlCodec.decode(service.exportCorrection(file), "correction").path("rawEvidence")
                .path("availability").asText()).isEqualTo("mismatch");
        Files.writeString(file, "{");
        assertThat(RgaaEarlCodec.decode(service.exportCorrection(file), "correction").path("rawEvidence")
                .path("availability").asText()).isEqualTo("unreadable");
    }

    @Test
    void partialProofCanFailWithoutClaimingCompleteCoverageAndSummaryAbsenceRequiresClassification() throws Exception {
        ObjectNode report = report();
        ObjectNode scan = (ObjectNode) report.path("scans").get(0);
        scan.withObject("/probes/inventory").put("complete", true).put("tables", 2);
        ObjectNode headers = scan.putArray("observations").addObject().put("id", "table-cell-headers")
                .put("observed", 2).put("suspect", 1).put("complete", false);
        ObjectNode summaries = scan.withArray("observations").addObject().put("id", "complex-table-summary-exists")
                .put("observed", 0).put("suspect", 0).put("complete", false);
        RgaaAuditService service = service(report, "4.1.2");
        assertThat(service.testAssessment(scan, "5.7.4").path("status").asText()).isEqualTo("pending");
        headers.put("failureComplete", true);
        assertThat(service.testAssessment(scan, "5.7.4").path("status").asText()).isEqualTo("nonconform");
        assertThat(service.testAssessment(scan, "5.2.1").path("status").asText()).isEqualTo("pending");
        summaries.put("complete", true);
        assertThat(service.testAssessment(scan, "5.2.1").path("status").asText()).isEqualTo("inapplicable");
        summaries.put("observed", 1);
        assertThat(service.testAssessment(scan, "5.2.1").path("status").asText()).isEqualTo("pending");
    }

    @Test
    void absenceOfSummariesDoesNotHideTheFailureOfTheirRequiredPresence() throws Exception {
        ObjectNode report = report();
        ObjectNode scan = (ObjectNode) report.path("scans").get(0);
        scan.withObject("/probes/inventory").put("complete", true).put("tables", 1);
        scan.putArray("observations").addObject().put("id", "complex-table-summary")
                .put("observed", 1).put("suspect", 1).put("complete", true).put("failureComplete", true);
        scan.withArray("observations").addObject().put("id", "complex-table-summary-exists")
                .put("observed", 0).put("suspect", 0).put("complete", true);
        RgaaAuditService service = service(report, "4.1.2");
        assertThat(service.testAssessment(scan, "5.1.1").path("status").asText()).isEqualTo("nonconform");
        assertThat(service.testAssessment(scan, "5.2.1").path("status").asText()).isEqualTo("inapplicable");
        assertThat(service.assessment().path("nonconform").asInt()).isEqualTo(1);
    }

    @Test
    void semanticSignalsDoNotAutomaticallyPassOrFailTheTest() throws Exception {
        ObjectNode report = report();
        ObjectNode scan = (ObjectNode) report.path("scans").get(0);
        scan.withObject("/probes/inventory").put("complete", true);
        scan.putArray("observations").addObject().put("id", "positive-tabindex").put("observed", 1).put("suspect", 1);
        ObjectNode heading = scan.withArray("observations").addObject().put("id", "heading-name")
                .put("observed", 1).put("suspect", 1).put("complete", false);
        RgaaAuditService service = service(report, "4.1.2");
        assertThat(service.testAssessment(scan, "12.8.1").path("status").asText()).isEqualTo("pending");
        assertThat(service.testAssessment(scan, "9.1.2").path("status").asText()).isEqualTo("pending");
        heading.put("failureComplete", true);
        assertThat(service.testAssessment(scan, "9.1.2").path("status").asText()).isEqualTo("nonconform");
        heading.put("complete", true).put("suspect", 0);
        assertThat(service.testAssessment(scan, "9.1.2").path("status").asText()).isEqualTo("pending");
        ObjectNode structure = scan.withArray("observations").addObject().put("id", "document-region-structure")
                .put("observed", 1).put("suspect", 0).put("complete", true).put("failureComplete", true);
        assertThat(service.testAssessment(scan, "9.2.1").path("status").asText()).isEqualTo("pending");
        structure.put("suspect", 1);
        assertThat(service.testAssessment(scan, "9.2.1").path("status").asText()).isEqualTo("nonconform");
    }

    @Test
    void referenceListsEveryOfficialTestAndSeparatesPartialCompleteAndPlannedChecks() throws Exception {
        RgaaAuditService service = service(report(), "4.1.2");
        JsonNode reference = service.reference();
        assertThat(reference.path("total").asInt()).isEqualTo(258);
        Map<String, JsonNode> tests = new LinkedHashMap<>();
        for (JsonNode test : reference.path("tests")) {
            assertThat(tests.put(test.path("id").asText(), test)).isNull();
            assertThat(test.path("manualKey").asText()).doesNotEndWith("general");
        }
        assertThat(tests.get("8.2.1").path("custom").asBoolean()).isTrue();
        assertThat(tests.get("8.2.1").path("full").asBoolean()).isFalse();
        assertThat(tests.get("8.2.1").path("plannedKey").asText()).endsWith("htmlValidation");
        assertThat(tests.get("10.1.1").path("full").asBoolean()).isTrue();
        assertThat(tests.get("8.4.1").path("axe").asBoolean()).isTrue();
        assertThat(tests.get("8.4.1").path("manual").asBoolean()).isTrue();
        assertThat(tests.get("13.12.1").path("axe").asBoolean()).isFalse();
        assertThat(tests.get("1.6.4").path("absenceSubjects").get(0).asText()).endsWith("imageButtons");
        assertThat(tests.get("8.5.1").path("methods").get(0).asText()).endsWith("title-presence");
    }

    @Test
    void aSubcriterionIsOkOnlyWhenConformOrInapplicableInEveryState() throws Exception {
        ObjectNode report = report();
        ObjectNode desktop = (ObjectNode) report.path("scans").get(0);
        desktop.putArray("automaticTests").addObject().put("test", "1.1.1").put("status", "conform");
        desktop.withArray("automaticTests").addObject().put("test", "1.1.2").put("status", "inapplicable");
        desktop.withArray("automaticTests").addObject().put("test", "1.1.3").put("status", "conform");
        desktop.withArray("automaticTests").addObject().put("test", "1.1.4").put("status", "conform");
        ObjectNode mobile = desktop.deepCopy().put("state", "home-mobile");
        mobile.putArray("automaticTests").addObject().put("test", "1.1.1").put("status", "inapplicable");
        mobile.withArray("automaticTests").addObject().put("test", "1.1.2").put("status", "conform");
        mobile.withArray("automaticTests").addObject().put("test", "1.1.3").put("status", "nonconform");
        report.withArray("scans").add(mobile);
        JsonNode criterion = service(report, "4.1.2").assessment().path("criteria").get(0);
        assertThat(criterion.path("id").asText()).isEqualTo("1.1");
        assertThat(criterion.path("okTests").asInt()).isEqualTo(2);
        assertThat(criterion.path("testCount").asInt()).isEqualTo(8);
        assertThat(criterion.path("status").asText()).isEqualTo("nonconform");
        report.putArray("scans");
        assertThat(service(report, "4.1.2").assessment().path("criteria").get(0).path("okTests").asInt()).isZero();
    }

    @Test
    void legacyReviewsAreMigratedOnSaveWithTheirOriginalFileBackedUp() throws Exception {
        RgaaAuditService service = service(report(), "4.1.2");
        save(service, "8.5", "conform");
        ObjectNode legacy = RgaaEarlCodec.decode(service.exportReviews(), "reviews");
        Path file = directory.resolve("4.1.2/reviews.json");
        mapper.writeValue(file.toFile(), legacy);
        assertThat(service.editor("home-desktop", "8.5").path("review").path("tests")
                .path("8.5.1").path("status").asText()).isEqualTo("conform");
        save(service, "8.3", "nonconform");
        JsonNode migrated = mapper.readTree(file.toFile());
        assertThat(migrated.path("app:kind").asText()).isEqualTo("reviews");
        assertThat(RgaaEarlCodec.decode(migrated, "reviews").path("reviews").path("home-desktop:8.5"))
                .isEqualTo(legacy.path("reviews").path("home-desktop:8.5"));
        assertThat(mapper.readTree(file.resolveSibling("reviews.json.bak").toFile())).isEqualTo(legacy);
    }

    @Test
    void anInProgressResourceCopyCannotReplaceTheSnapshotUsedByPublicPages() throws Exception {
        Path reportFile = directory.resolve("packaged-report.json");
        ObjectNode report = report();
        report.put("scanCount", 1);
        mapper.writeValue(reportFile.toFile(), report);
        java.net.URL resource = reportFile.toUri().toURL();
        ClassLoader original = Thread.currentThread().getContextClassLoader();
        ClassLoader fixtureLoader = new ClassLoader(original) {
            @Override
            public java.net.URL getResource(String name) {
                if ("accessibility/audit-details.json".equals(name)) {
                    return resource;
                }
                return super.getResource(name);
            }
        };
        try {
            Thread.currentThread().setContextClassLoader(fixtureLoader);
            Properties properties = new Properties();
            properties.setProperty("rgaa.version", "4.1.2");
            RgaaAuditService service = new RgaaAuditService(mapper, new BuildProperties(properties), directory.toString());
            assertThat(service.assessment().path("scanCount").asInt()).isEqualTo(1);
            Files.writeString(reportFile, "");
            assertThat(service.assessment().path("scanCount").asInt()).isEqualTo(1);
            assertThat(service.publicSummary().path("scanCount").asInt()).isEqualTo(1);
            assertThatThrownBy(() -> new RgaaAuditService(mapper, new BuildProperties(properties), directory.toString()).assessment())
                    .isInstanceOf(IOException.class);
        } finally {
            Thread.currentThread().setContextClassLoader(original);
        }
    }

    @Test
    void missingAutomaticObservationsNeverEraseManualEvidence() throws Exception {
        ObjectNode report = report();
        RgaaAuditService service = service(report, "4.1.2");
        save(service, "8.5", "conform");
        report.withArray("scans").get(0).withObject("/probes").put("changed", true);
        JsonNode edited = service.editor("home-desktop", "8.5");
        assertThat(edited.path("review").path("tests").path("8.5.1").path("evidence").asText()).isEqualTo("proof");
        assertThat(edited.path("review").path("stale").asBoolean()).isTrue();
        assertThat(edited.path("summary").path("available").asBoolean()).isFalse();
        assertThat(RgaaEarlCodec.decode(service.exportReviews(), "reviews").path("reviews")).hasSize(1);
    }

    @Test
    void concurrentEditorsCannotOverwriteEachOtherAndLastSnapshotIsBackedUp() throws Exception {
        RgaaAuditService service = service(report(), "4.1.2");
        String revision = service.editor("home-desktop", "8.5").path("revision").asText();
        save(service, "8.5", "conform");
        assertThatThrownBy(() -> service.save("home-desktop", "8.5", revision, values(service, "8.5", "nonconform"), "other"))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("rgaa.admin.error.conflict");
        save(service, "8.3", "nonconform");
        assertThat(RgaaEarlCodec.decode(service.exportReviews(), "reviews").path("reviews")).hasSize(2);
        assertThat(RgaaEarlCodec.decode(mapper.readTree(directory.resolve("4.1.2/reviews.json.bak").toFile()), "reviews").path("reviews")).hasSize(1);
    }

    @Test
    void savingAnotherCriterionDoesNotInvalidateAnOpenIndependentForm() throws Exception {
        RgaaAuditService service = service(report(), "4.1.2");
        String revision = service.editor("home-desktop", "8.5").path("revision").asText();
        save(service, "8.3", "conform");
        service.save("home-desktop", "8.5", revision, values(service, "8.5", "conform"), "admin");
        assertThat(RgaaEarlCodec.decode(service.exportReviews(), "reviews").path("reviews")).hasSize(2);
    }

    @Test
    void proofEnvironmentKnownStateAndKnownCriterionAreRequired() throws Exception {
        RgaaAuditService service = service(report(), "4.1.2");
        assertThatThrownBy(() -> service.save("home-desktop", "8.5", "", Map.of("status.8.5.1", "conform"), "admin"))
                .hasMessage("rgaa.admin.error.evidence");
        assertThatThrownBy(() -> service.save("../../outside", "8.5", "", Map.of(), "admin"))
                .hasMessage("rgaa.admin.error.state");
        assertThatThrownBy(() -> service.save("home-desktop", "999.1", "", Map.of(), "admin"))
                .hasMessage("rgaa.admin.error.criterion");
        assertThat(RgaaEarlCodec.decode(service.exportReviews(), "reviews").path("reviews")).isEmpty();
    }

    @Test
    void completeAutomaticTestVerdictsDoNotRequireInventedManualEvidence() throws Exception {
        ObjectNode report = report();
        ((ObjectNode) report.path("scans").get(0)).putArray("automaticTests").addObject()
                .put("test", "8.5.1").put("status", "conform");
        RgaaAuditService service = service(report, "4.1.2");
        JsonNode editor = service.editor("home-desktop", "8.5");
        assertThat(editor.path("review").path("tests").path("8.5.1").path("automaticStatus").asText()).isEqualTo("conform");
        assertThat(editor.path("summary").path("conform").asInt()).isEqualTo(1);
        assertThat(RgaaEarlCodec.decode(service.exportReviews(), "reviews").path("reviews")).isEmpty();
    }

    @Test
    void oneAutomaticFailureDeterminesTheCriterionWithoutRequiringEveryOtherTest() throws Exception {
        ObjectNode report = report();
        ObjectNode mobile = ((ObjectNode) report.path("scans").get(0)).deepCopy().put("state", "home-mobile");
        report.withArray("scans").add(mobile);
        mobile.putArray("criterionSignals").addObject()
                .put("criterion", "1.1").put("category", "violations");
        JsonNode editor = service(report, "4.1.2").editor(null, "1.1");
        JsonNode summary = editor.path("summary");
        assertThat(editor.path("state").asText()).isEqualTo("home-mobile");
        assertThat(summary.path("nonconform").asInt()).isEqualTo(1);
        assertThat(summary.path("pending").asInt()).isEqualTo(105);
        assertThat(summary.path("available").asBoolean()).isFalse();
    }

    @Test
    void commonDecisionCoversViewportsButPreservesExistingEvidenceAndOtherScreens() throws Exception {
        ObjectNode report = report();
        ObjectNode base = (ObjectNode) report.path("scans").get(0);
        report.withArray("scans").add(base.deepCopy().put("state", "home-mobile"));
        report.withArray("scans").add(base.deepCopy().put("state", "home-narrow"));
        report.withArray("scans").add(base.deepCopy().put("state", "home-upload-dialog-desktop"));
        RgaaAuditService service = service(report, "4.1.2");
        Map<String, String> mobile = values(service, "8.5", "nonconform");
        mobile.put("observationRevision", service.editor("home-mobile", "8.5").path("observationRevision").asText());
        service.save("home-mobile", "8.5", service.editor("home-mobile", "8.5").path("revision").asText(), mobile, "first");
        JsonNode old = RgaaEarlCodec.decode(service.exportReviews(), "reviews").path("reviews").path("home-mobile:8.5").deepCopy();
        JsonNode editor = service.editor("home-desktop", "8.5");
        Map<String, String> values = new LinkedHashMap<>();
        values.put("mode", "quick");
        values.put("quickStatus", "conform");
        values.put("quickEvidence", "shared proof");
        values.put("environment", "all three viewports checked");
        values.put("confirmed", "true");
        values.put("scope", "page");
        values.put("scopeRevision", editor.path("scopeRevision").asText());
        values.put("observationRevision", editor.path("observationRevision").asText());
        service.save("home-desktop", "8.5", editor.path("revision").asText(), values, "second");
        JsonNode reviews = RgaaEarlCodec.decode(service.exportReviews(), "reviews").path("reviews");
        assertThat(reviews).hasSize(3);
        assertThat(reviews.path("home-mobile:8.5")).isEqualTo(old);
        assertThat(reviews.path("home-narrow:8.5").path("tests").path("8.5.1").path("evidence").asText()).isEqualTo("shared proof");
        assertThat(reviews.has("home-upload-dialog-desktop:8.5")).isFalse();
        assertThat(service.editor(null, null).path("summary").path("nonconform").asInt()).isEqualTo(1);
    }

    @Test
    void quickFailureRecordsOnlyTheIdentifiedFailingTest() throws Exception {
        RgaaAuditService service = service(report(), "4.1.2");
        JsonNode editor = service.editor("home-desktop", "1.1");
        Map<String, String> values = new LinkedHashMap<>();
        values.put("mode", "quick");
        values.put("quickStatus", "nonconform");
        values.put("quickEvidence", "image without alternative");
        values.put("environment", "Chromium");
        values.put("confirmed", "true");
        values.put("failedTest", "1.1.1");
        values.put("observationRevision", editor.path("observationRevision").asText());
        service.save("home-desktop", "1.1", editor.path("revision").asText(), values, "admin");
        JsonNode tests = RgaaEarlCodec.decode(service.exportReviews(), "reviews").path("reviews").path("home-desktop:1.1").path("tests");
        assertThat(tests.path("1.1.1").path("status").asText()).isEqualTo("nonconform");
        assertThat(tests.path("1.1.2").path("status").asText()).isEqualTo("pending");
        assertThat(service.editor(null, null).path("summary").path("nonconform").asInt()).isEqualTo(1);
        values.remove("confirmed");
        assertThatThrownBy(() -> service.save("home-desktop", "1.1", editor.path("revision").asText(), values, "admin"))
                .hasMessage("rgaa.admin.error.confirm");
    }

    @Test
    void corruptFilesAreNeverReplacedAndReferenceUpgradesKeepOldEvidence() throws Exception {
        RgaaAuditService service = service(report(), "4.1.2");
        save(service, "8.5", "conform");
        assertThat(RgaaEarlCodec.decode(service(report(), "5.0").exportReviews(), "reviews").path("reviews")).isEmpty();
        Path file = directory.resolve("4.1.2/reviews.json");
        Files.writeString(file, "broken-json");
        assertThatThrownBy(() -> save(service, "8.5", "conform")).isInstanceOf(IOException.class);
        assertThat(Files.readString(file)).isEqualTo("broken-json");
    }

    @Test
    void criterionRateRequiresEveryTestAndRejectsContradictoryAutomaticViolations() throws Exception {
        ObjectNode report = report();
        RgaaAuditService service = service(report, "4.1.2");
        for (JsonNode criterion : service.catalog().path("criteria")) {
            save(service, criterion.path("id").asText(), "conform");
        }
        assertThat(service.editor(null, null).path("summary").path("percent").asDouble()).isEqualTo(100);
        save(service, "8.5", "nonconform");
        save(service, "8.3", "inapplicable");
        JsonNode summary = service.editor(null, null).path("summary");
        assertThat(summary.path("percent").asDouble()).isEqualTo(99);
        assertThat(summary.path("conform").asInt()).isEqualTo(104);
        assertThat(summary.path("nonconform").asInt()).isEqualTo(1);
        assertThat(summary.path("inapplicable").asInt()).isEqualTo(1);
        save(service, "8.6", "pending");
        JsonNode provisional = service.assessment();
        assertThat(provisional.path("available").asBoolean()).isFalse();
        assertThat(provisional.path("pending").asInt()).isEqualTo(1);
        assertThat(provisional.path("conform").asInt()).isEqualTo(103);
        assertThat(provisional.path("percent").asDouble()).isEqualTo(98.1);

        ((ObjectNode) report.path("scans").get(0)).putArray("criterionSignals").addObject()
                .put("criterion", "8.5").put("category", "violations");
        save(service, "8.5", "conform");
        assertThat(service.editor(null, null).path("summary").path("available").asBoolean()).isFalse();
    }

    @Test
    void imageRulesAreMappedToTestsAndOneFailureCannotBeHiddenBySuccess() throws Exception {
        ObjectNode report = report();
        ObjectNode scan = (ObjectNode) report.path("scans").get(0);
        scan.withObject("/probes/inventory").put("complete", true).put("roleImageTitleOnly", 0);
        scan.withObject("/probes/testInventory").put("1.1.1", 2);
        scan.putArray("criterionSignals").addObject().put("rule", "image-alt").put("category", "passes")
                .putArray("tests").add("1.1.1");
        scan.withArray("criterionSignals").addObject().put("rule", "role-img-alt").put("category", "inapplicable")
                .putArray("tests").add("1.1.1");
        RgaaAuditService service = service(report, "4.1.2");
        assertThat(service.testAssessment(scan, "1.1.1").path("status").asText()).isEqualTo("conform");
        assertThat(service.testAssessment(scan, "1.3.1").path("status").asText()).isEqualTo("pending");
        scan.withArray("criterionSignals").addObject().put("rule", "image-alt").put("category", "violations")
                .put("criterion", "1.1").putArray("tests").add("1.1.1");
        assertThat(service.testAssessment(scan, "1.1.1").path("status").asText()).isEqualTo("nonconform");
        assertThat(service.editor(null, "1.1").path("summary").path("nonconform").asInt()).isEqualTo(1);
    }

    @Test
    void componentAbsenceNeedsAnExplicitZeroAndACompleteInventory() throws Exception {
        ObjectNode report = report();
        ObjectNode scan = (ObjectNode) report.path("scans").get(0);
        RgaaAuditService service = service(report, "4.1.2");
        scan.withObject("/probes/inventory").put("complete", true).put("temporalMedia", 0);
        assertThat(service.testAssessment(scan, "4.1.1").path("status").asText()).isEqualTo("inapplicable");
        assertThat(service.testAssessment(scan, "1.1.2").path("status").asText()).isEqualTo("pending");
        scan.withObject("/probes/testInventory").put("1.1.2", 0);
        assertThat(service.testAssessment(scan, "1.1.2").path("status").asText()).isEqualTo("inapplicable");
        scan.withObject("/probes/inventory").put("complete", false);
        assertThat(service.testAssessment(scan, "1.1.2").path("status").asText()).isEqualTo("pending");
    }

    @Test
    void anotherImageDoesNotMakeImageButtonTestsApplicable() throws Exception {
        ObjectNode report = report();
        ObjectNode scan = (ObjectNode) report.path("scans").get(0);
        scan.withObject("/probes/inventory").put("complete", true).put("images", 4);
        ObjectNode counts = scan.withObject("/probes/testInventory");
        RgaaAuditService service = service(report, "4.1.2");
        for (String test : new String[]{"1.5.2", "1.6.4", "1.7.2", "1.8.2"}) {
            counts.remove("1.1.3");
            assertThat(service.testAssessment(scan, test).path("status").asText()).isEqualTo("pending");
            counts.put("1.1.3", "0");
            assertThat(service.testAssessment(scan, test).path("status").asText()).isEqualTo("pending");
            counts.put("1.1.3", 1);
            assertThat(service.testAssessment(scan, test).path("status").asText()).isEqualTo("pending");
            counts.put("1.1.3", 0);
            assertThat(service.testAssessment(scan, test).path("status").asText()).isEqualTo("inapplicable");
            scan.withObject("/probes/inventory").put("complete", false);
            assertThat(service.testAssessment(scan, test).path("status").asText()).isEqualTo("pending");
            scan.withObject("/probes/inventory").put("complete", true);
        }
    }

    @Test
    void absenceRequiresEveryPossibleSubjectToBeAbsent() throws Exception {
        ObjectNode report = report();
        ObjectNode scan = (ObjectNode) report.path("scans").get(0);
        ObjectNode inventory = scan.withObject("/probes/inventory").put("complete", true).put("temporalMedia", 0);
        ObjectNode counts = scan.withObject("/probes/testInventory").put("1.1.1", 0);
        RgaaAuditService service = service(report, "4.1.2");
        assertThat(service.testAssessment(scan, "4.13.1").path("status").asText()).isEqualTo("pending");
        inventory.put("nonTemporalMedia", 1);
        assertThat(service.testAssessment(scan, "4.13.1").path("status").asText()).isEqualTo("pending");
        inventory.put("nonTemporalMedia", 0);
        assertThat(service.testAssessment(scan, "4.13.1").path("status").asText()).isEqualTo("inapplicable");
        assertThat(service.testAssessment(scan, "4.13.2").path("status").asText()).isEqualTo("inapplicable");
        assertThat(service.testAssessment(scan, "1.9.1").path("status").asText()).isEqualTo("pending");
        counts.put("1.1.3", 1);
        assertThat(service.testAssessment(scan, "1.9.1").path("status").asText()).isEqualTo("pending");
        counts.put("1.1.3", 0);
        assertThat(service.testAssessment(scan, "1.9.1").path("status").asText()).isEqualTo("inapplicable");
    }

    @Test
    void storedConclusionsAreRecomputedFromEvidenceWithoutMutatingTheSnapshot() throws Exception {
        ObjectNode report = report();
        ObjectNode scan = (ObjectNode) report.path("scans").get(0);
        scan.withObject("/probes/inventory").put("complete", true).put("temporalMedia", 0);
        ObjectNode stored = scan.putArray("testAssessments").addObject()
                .put("test", "3.1.5").put("status", "pending").put("coverage", "none");
        RgaaAuditService service = service(report, "4.1.2");
        String original = scan.toString();
        assertThat(service.testAssessment(scan, "3.1.5").path("status").asText()).isEqualTo("inapplicable");
        assertThat(scan.toString()).isEqualTo(original);
        for (String status : new String[]{"conform", "nonconform", "inapplicable"}) {
            stored.put("status", status);
            assertThat(service.testAssessment(scan, "3.1.5").path("status").asText()).isEqualTo("inapplicable");
        }
        stored.put("status", "pending");
        scan.putArray("criterionSignals").addObject().put("category", "violations").put("rule", "test-failure")
                .putArray("tests").add("3.1.5");
        assertThat(service.testAssessment(scan, "3.1.5").path("status").asText()).isEqualTo("nonconform");
        scan.putArray("criterionSignals");
        scan.putArray("automaticTests").addObject().put("test", "3.1.5").put("status", "nonconform");
        assertThat(service.testAssessment(scan, "3.1.5").path("status").asText()).isEqualTo("nonconform");
    }

    @Test
    void newAbsenceRulesPreserveHumanAnswersAndTheirFingerprints() throws Exception {
        ObjectNode report = report();
        ObjectNode scan = (ObjectNode) report.path("scans").get(0);
        scan.put("page", "home");
        scan.withObject("/probes/inventory").put("complete", true).put("images", 1);
        scan.withObject("/probes/testInventory").put("1.1.3", 0);
        RgaaAuditService service = service(report, "4.1.2");
        ObjectNode policy = (ObjectNode) service.catalog().path("automationPolicy").path("tests").path("1.6.4");
        JsonNode absence = policy.remove("absence");
        service.saveCell("home", "1.6.4", cellValues(service, "home", "1.6.4", "conform"), "admin");
        JsonNode reviews = service.exportReviews();
        policy.set("absence", absence);
        assertThat(service.testAssessment(scan, "1.6.4").path("status").asText()).isEqualTo("inapplicable");
        assertThat(service.cell("home", "1.6.4").path("status").asText()).isEqualTo("conform");
        assertThat(service.exportReviews()).isEqualTo(reviews);
        for (String status : new String[]{"nonconform", "pending"}) {
            service.saveCell("home", "1.6.4", cellValues(service, "home", "1.6.4", status), "admin");
            assertThat(service.cell("home", "1.6.4").path("status").asText()).isEqualTo(status);
        }
    }

    @Test
    void packagedObservationsAllowOnlyExpectedReevaluationsWithoutChangingTheSnapshot() throws Exception {
        try (InputStream input = new ClassPathResource("accessibility/audit-details.json").getInputStream()) {
            ObjectNode report = RgaaEarlCodec.decode(mapper.readTree(input), "details");
            String original = report.toString();
            RgaaAuditService service = service(report, "4.1.2");
            int evaluated = 0;
            for (JsonNode scan : report.path("scans")) {
                for (JsonNode assessment : scan.path("testAssessments")) {
                    String previous = assessment.path("status").asText();
                    String current = service.testAssessment(scan, assessment.path("test").asText()).path("status").asText();
                    if ("pending".equals(current)) {
                        JsonNode causes = service.testAssessment(scan, assessment.path("test").asText()).path("causes");
                        assertThat(causes).as(scan.path("state").asText() + ":" + assessment.path("test").asText()).isNotEmpty();
                        for (JsonNode reason : causes) {
                            assertThat(reason.path("message").asText()).isNotBlank().doesNotStartWith("rgaa.cause.");
                        }
                    }
                    evaluated++;
                    if (!previous.equals(current)) {
                        if ("nonconform".equals(previous)) {
                            assertThat(assessment.path("test").asText()).isIn("10.4.1", "10.7.1", "10.11.1", "10.12.1");
                            assertThat(current).isEqualTo("pending");
                        } else if ("inapplicable".equals(previous)) {
                            assertThat(assessment.path("test").asText()).isEqualTo("4.10.1");
                            assertThat(current).isEqualTo("pending");
                        } else {
                            assertThat(previous).isEqualTo("pending");
                            assertThat(current).isIn("inapplicable", "nonconform");
                        }
                    }
                }
            }
            assertThat(evaluated).isPositive();
            assertThat(report.toString()).isEqualTo(original);
        }
    }

    @Test
    void aProvenDuplicateFailsTheTestEvenWhenAxeOrTheSnapshotPassed() throws Exception {
        ObjectNode report = report();
        ObjectNode scan = (ObjectNode) report.path("scans").get(0);
        scan.putArray("testAssessments").addObject().put("test", "8.2.1").put("status", "conform");
        scan.putArray("criterionSignals").addObject().put("rule", "duplicate-id-aria").put("category", "passes")
                .putArray("tests").add("8.2.1");
        ObjectNode observation = scan.putArray("observations").addObject().put("id", "duplicate-id")
                .put("observed", 4).put("suspect", 2);
        RgaaAuditService service = service(report, "4.1.2");
        assertThat(service.testAssessment(scan, "8.2.1").path("status").asText()).isEqualTo("nonconform");
        scan.putArray("testAssessments");
        observation.put("suspect", 0);
        assertThat(service.testAssessment(scan, "8.2.1").path("status").asText()).isEqualTo("pending");
    }

    @Test
    void aCompleteStructuralObservationCanPassFailOrEstablishNonApplicability() throws Exception {
        ObjectNode report = report();
        ObjectNode scan = (ObjectNode) report.path("scans").get(0);
        ObjectNode inventory = scan.withObject("/probes/inventory").put("complete", true).put("forms", 3);
        RgaaAuditService service = service(report, "4.1.2");
        Map<String, String> checks = Map.of("11.1.1", "field-label", "11.1.2", "label-association",
                "11.8.2", "option-group-label");
        for (Map.Entry<String, String> check : checks.entrySet()) {
            String test = check.getKey();
            ObjectNode observation = scan.putArray("observations").addObject().put("id", check.getValue())
                    .put("observed", 2).put("suspect", 0);
            assertThat(service.testAssessment(scan, test).path("status").asText()).isEqualTo("pending");
            observation.put("complete", true);
            assertThat(service.testAssessment(scan, test).path("status").asText()).isEqualTo("conform");
            observation.put("suspect", 1);
            assertThat(service.testAssessment(scan, test).path("status").asText()).isEqualTo("nonconform");
            observation.put("observed", 0).put("suspect", 0);
            assertThat(service.testAssessment(scan, test).path("status").asText()).isEqualTo("inapplicable");
            inventory.put("complete", false);
            assertThat(service.testAssessment(scan, test).path("status").asText()).isEqualTo("pending");
            observation.put("observed", 2).put("suspect", 1);
            assertThat(service.testAssessment(scan, test).path("status").asText()).isEqualTo("nonconform");
            inventory.put("complete", true);
        }
    }

    @Test
    void soundNeedsMoreThanAnEmptyMediaInventoryAndRefreshAbsenceNeedsExplicitCounts() throws Exception {
        ObjectNode report = report();
        ObjectNode scan = (ObjectNode) report.path("scans").get(0);
        scan.withObject("/probes/inventory").put("complete", true).put("temporalMedia", 0);
        scan.putArray("testAssessments").addObject().put("test", "4.10.1").put("status", "inapplicable")
                .put("coverage", "absence");
        RgaaAuditService service = service(report, "4.1.2");
        assertThat(service.testAssessment(scan, "4.10.1").path("status").asText()).isEqualTo("pending");
        ObjectNode observation = scan.putArray("observations").addObject().put("id", "timed-refresh").put("suspect", 0);
        assertThat(service.testAssessment(scan, "13.1.2").path("status").asText()).isEqualTo("pending");
        observation.put("observed", 0);
        assertThat(service.testAssessment(scan, "13.1.2").path("status").asText()).isEqualTo("inapplicable");
        observation.put("observed", 1);
        assertThat(service.testAssessment(scan, "13.1.2").path("status").asText()).isEqualTo("pending");
    }

    @Test
    void absenceOfForbiddenPresentationMarkupPassesRatherThanBeingInapplicable() throws Exception {
        ObjectNode report = report();
        ObjectNode scan = (ObjectNode) report.path("scans").get(0);
        scan.withObject("/probes/inventory").put("complete", true);
        ObjectNode observation = scan.putArray("observations").addObject().put("id", "presentation-tags-complete")
                .put("observed", 0).put("suspect", 0).put("complete", true);
        RgaaAuditService service = service(report, "4.1.2");
        assertThat(service.testAssessment(scan, "10.1.1").path("status").asText()).isEqualTo("conform");
        observation.put("observed", 1).put("suspect", 1);
        assertThat(service.testAssessment(scan, "10.1.1").path("status").asText()).isEqualTo("nonconform");
    }

    @Test
    void onlyEquivalentContentChecksAreGroupedAcrossFormatsOfTheSameScreen() throws Exception {
        ObjectNode report = report();
        ObjectNode desktop = (ObjectNode) report.path("scans").get(0);
        for (int index = 1; index <= 8; index++) {
            desktop.withObject("/probes/reviewHashes").put("1.1." + index, "same-content-and-visibility");
        }
        desktop.withObject("/probes/inventory").put("complete", true);
        ObjectNode mobile = desktop.deepCopy().put("state", "home-mobile");
        report.withArray("scans").add(mobile);
        RgaaAuditService service = service(report, "4.1.2");
        JsonNode summary = service.editor(null, null).path("summary");
        JsonNode image = summary.path("criteria").get(0);
        assertThat(image.path("remainingTests").asInt()).isEqualTo(8);
        assertThat(image.path("remainingStateTests").asInt()).isEqualTo(16);
        assertThat(summary.path("remainingTests").asInt()).isLessThan(summary.path("remainingStateTests").asInt());
        mobile.withObject("/probes/reviewHashes").put("1.1.1", "different-visibility");
        assertThat(service.editor(null, null).path("summary").path("criteria").get(0).path("remainingTests").asInt()).isEqualTo(9);
        mobile.withObject("/probes/reviewHashes").put("1.1.1", "same-content-and-visibility");
        mobile.put("state", "users-update-mobile");
        assertThat(service.editor(null, null).path("summary").path("criteria").get(0).path("remainingTests").asInt()).isEqualTo(16);
    }

    private ObjectNode report() throws IOException {
        return (ObjectNode) mapper.readTree("""
                {"rgaaVersion":"4.1.2","scans":[{"state":"home-desktop","viewportWidth":1920}]}
                """);
    }

    @Test
    void matrixDecisionsAggregateAllFormatsAndPreserveOtherTestsAndPages() throws Exception {
        ObjectNode report = report();
        ObjectNode home = (ObjectNode) report.path("scans").get(0);
        home.put("page", "home");
        home.withObject("/probes").put("testFingerprintScheme", "semantic-v1");
        home.withObject("/probes/testFingerprints").put("8.5.1", "original-title");
        report.withArray("scans").add(home.deepCopy().put("state", "home-mobile"));
        report.withArray("scans").add(home.deepCopy().put("state", "login-desktop").put("page", "login"));
        RgaaAuditService service = service(report, "4.1.2");
        Map<String, String> values = cellValues(service, "home", "8.5.1", "conform");
        service.saveCell("home", "8.5.1", values, "admin");
        assertThat(service.cell("home", "8.5.1").path("status").asText()).isEqualTo("conform");
        assertThat(service.cell("login", "8.5.1").path("status").asText()).isEqualTo("pending");
        assertThat(RgaaEarlCodec.decode(service.exportReviews(), "reviews").path("reviews")).hasSize(2);
        assertThatThrownBy(() -> service.saveCell("home", "8.5.1", values, "other"))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("rgaa.admin.error.conflict");
        service.saveCell("login", "8.5.1", cellValues(service, "login", "8.5.1", "conform"), "admin");
        service.saveCell("home", "8.6.1", cellValues(service, "home", "8.6.1", "nonconform"), "admin");
        assertThat(service.cell("home", "8.5.1").path("status").asText()).isEqualTo("conform");
        assertThat(service.matrix().path("pages")).hasSize(2);
        for (JsonNode criterion : service.assessment().path("criteria")) {
            if ("8.5".equals(criterion.path("id").asText())) {
                assertThat(criterion.path("status").asText()).isEqualTo("conform");
            }
        }
        home.withObject("/probes/testFingerprints").put("8.5.1", "changed-title");
        service.saveCell("home", "8.6.1", cellValues(service, "home", "8.6.1", "conform"), "admin");
        assertThat(service.cell("home", "8.5.1").path("status").asText()).isEqualTo("pending");
        assertThat(RgaaEarlCodec.decode(service.exportReviews(), "reviews").toString()).contains("matrix proof");
    }

    @Test
    void matrixCannotHideAutomaticFailuresAndNonApplicabilityRemainsEditable() throws Exception {
        ObjectNode report = report();
        ObjectNode home = (ObjectNode) report.path("scans").get(0);
        home.put("page", "home");
        home.putArray("automaticTests").addObject().put("test", "8.5.1").put("status", "nonconform");
        RgaaAuditService service = service(report, "4.1.2");
        assertThat(service.cell("home", "8.5.1").path("status").asText()).isEqualTo("nonconform");
        assertThatThrownBy(() -> service.saveCell("home", "8.5.1", cellValues(service, "home", "8.5.1", "conform"), "admin"))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("rgaa.matrix.error.automatic");
        service.saveCell("home", "8.6.1", cellValues(service, "home", "8.6.1", "inapplicable"), "admin");
        assertThat(service.cell("home", "8.6.1").path("status").asText()).isEqualTo("inapplicable");
        service.saveCell("home", "8.6.1", cellValues(service, "home", "8.6.1", "pending"), "admin");
        assertThat(service.cell("home", "8.6.1").path("status").asText()).isEqualTo("pending");
    }

    private Map<String, String> cellValues(RgaaAuditService service, String page, String test, String status) throws IOException {
        Map<String, String> values = new LinkedHashMap<>();
        values.put("revision", service.cell(page, test).path("revision").asText());
        values.put("status", status);
        values.put("evidence", "matrix proof");
        values.put("environment", "Firefox + NVDA");
        values.put("confirmed", "true");
        return values;
    }

    @Test
    void selectedPagesIncludeEveryFormatAndNeverUpdateUnselectedPages() throws Exception {
        ObjectNode report = report();
        ObjectNode first = (ObjectNode) report.path("scans").get(0);
        first.put("page", "home");
        report.withArray("scans").add(first.deepCopy().put("state", "users-desktop").put("page", "users"));
        report.withArray("scans").add(first.deepCopy().put("state", "users-mobile").put("page", "users"));
        RgaaAuditService service = service(report, "4.1.2");
        Map<String, String> values = values(service, "8.5", "nonconform");
        values.put("scope", "pages");
        values.put("scopeRevision", service.editor("home-desktop", "8.5").path("scopeRevision").asText());
        values.put("selectedPages", "[]");
        assertThatThrownBy(() -> service.save("home-desktop", "8.5", service.editor("home-desktop", "8.5").path("revision").asText(), values, "admin"))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("rgaa.admin.error.pages");
        values.put("selectedPages", "[\"users\"]");
        service.save("home-desktop", "8.5", service.editor("home-desktop", "8.5").path("revision").asText(), values, "admin");
        assertThat(RgaaEarlCodec.decode(service.exportReviews(), "reviews").path("reviews")).hasSize(2);
        assertThat(RgaaEarlCodec.decode(service.exportReviews(), "reviews").path("reviews").has("home-desktop:8.5")).isFalse();
        assertThat(RgaaEarlCodec.decode(service.exportReviews(), "reviews").path("reviews").has("users-mobile:8.5")).isTrue();
    }

    @Test
    void componentDiagnosticsAreReadOnlyAndLegacyEvidenceIsPreserved() throws Exception {
        RgaaAuditService service = service(componentReport(), "4.1.2");
        JsonNode groups = service.editor(null, "1.1").path("components");
        assertThat(service.editor("home-desktop", "1.1").path("components")).isEqualTo(groups);
        assertThat(groups).hasSize(3);
        assertThat(groups.get(0).path("occurrences")).hasSize(3);
        assertThat(groups.get(0).path("target").asText()).isEqualTo("#es-signature-canvas");
        ObjectNode store = RgaaEarlCodec.decode(service.exportReviews(), "reviews");
        store.putObject("components").putObject(groups.get(0).path("id").asText())
                .put("status", "nonconform").put("evidence", "archived proof");
        Files.createDirectories(directory.resolve("4.1.2"));
        mapper.writeValue(directory.resolve("4.1.2/reviews.json").toFile(), store);
        assertThat(service.assessment().path("criteria").get(0).path("status").asText()).isEqualTo("pending");
        assertThatThrownBy(() -> service.save("home-desktop", "1.1", "", Map.of("mode", "component"), "admin"))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("rgaa.admin.error.status");
        save(service, "8.5", "conform");
        assertThat(RgaaEarlCodec.decode(service.exportReviews(), "reviews").path("components").toString()).contains("archived proof");
    }

    private ObjectNode componentReport() throws IOException {
        ObjectNode report = report();
        ObjectNode first = (ObjectNode) report.path("scans").get(0);
        first.putArray("incomplete").addObject().put("id", "image-name").put("source", "dom")
                .putArray("rgaaCriteria").add("1.1");
        ObjectNode observation = (ObjectNode) first.path("incomplete").get(0);
        observation.putArray("targets").add("#es-signature-canvas").add("main > svg:nth-of-type(1)");
        report.withArray("scans").add(first.deepCopy().put("state", "home-mobile"));
        report.withArray("scans").add(first.deepCopy().put("state", "users-update-desktop"));
        return report;
    }

    private RgaaAuditService service(ObjectNode report, String version) throws IOException {
        // Synthetic audits must remain independent of the decisions shipped with the application.
        Path file = directory.resolve(version).resolve("reviews.json");
        if (!Files.exists(file)) {
            Files.createDirectories(file.getParent());
            ObjectNode store = mapper.createObjectNode().put("formatVersion", 1).put("rgaaVersion", version);
            store.putObject("reviews");
            mapper.writeValue(file.toFile(), store);
        }
        Properties properties = new Properties();
        properties.setProperty("rgaa.version", version);
        return new RgaaAuditService(mapper, new BuildProperties(properties), directory.toString()) {
            @Override
            public JsonNode automaticReport() {
                return report;
            }
        };
    }

    private Map<String, String> values(RgaaAuditService service, String id, String status) throws IOException {
        Map<String, String> values = new LinkedHashMap<>();
        values.put("observationRevision", service.editor("home-desktop", id).path("observationRevision").asText());
        values.put("environment", "Firefox + NVDA, fixture");
        for (JsonNode criterion : service.catalog().path("criteria")) {
            if (id.equals(criterion.path("id").asText())) {
                for (JsonNode test : criterion.path("tests")) {
                    values.put("status." + test.asText(), status);
                    values.put("evidence." + test.asText(), "proof");
                }
            }
        }
        return values;
    }

    private void save(RgaaAuditService service, String criterion, String status) throws IOException {
        service.save("home-desktop", criterion, service.editor("home-desktop", criterion).path("revision").asText(),
                values(service, criterion, status), "admin");
    }
}
