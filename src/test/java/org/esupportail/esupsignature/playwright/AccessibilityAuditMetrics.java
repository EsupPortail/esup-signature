package org.esupportail.esupsignature.playwright;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.PropertiesLoaderUtils;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/** Indicators of automated observations, never a global RGAA conformance rate. */
class AccessibilityAuditMetrics {

    static void addSkipLinkConsistency(JsonNode report) {
        Map<Integer, java.util.List<JsonNode>> formats = new LinkedHashMap<>();
        for (JsonNode scan : report.path("scans")) {
            formats.computeIfAbsent(scan.path("viewportWidth").asInt(), width -> new java.util.ArrayList<>()).add(scan);
        }
        for (java.util.List<JsonNode> scans : formats.values()) {
            boolean complete = scans.get(0).path("viewportWidth").asInt() > 0;
            Set<String> pages = new LinkedHashSet<>();
            JsonNode first = scans.get(0).path("probes").path("skipLink");
            for (JsonNode scan : scans) {
                pages.add(scan.path("state").asText().split("-", 2)[0]);
                JsonNode link = scan.path("probes").path("skipLink");
                complete &= link.path("complete").asBoolean() && !link.path("signature").asText().isBlank()
                        && first.path("signature").asText().equals(link.path("signature").asText())
                        && link.path("x").isIntegralNumber() && link.path("y").isIntegralNumber()
                        && Math.abs(first.path("x").asInt() - link.path("x").asInt()) <= 2
                        && Math.abs(first.path("y").asInt() - link.path("y").asInt()) <= 2;
            }
            if (complete && pages.size() > 1) {
                for (JsonNode scan : scans) {
                    ((ObjectNode) scan).withArray("automaticTests").addObject().put("test", "12.7.2")
                            .put("status", "conform").put("check", "consistent-skip-link");
                }
            }
        }
    }

    static Set<String> html5SourceTests(String source) {
        Set<String> tests = new LinkedHashSet<>();
        String prefix = "(?is)\\A\\x{FEFF}?\\s*(?:<!--[^<>]*-->\\s*)*<!doctype\\s+html\\s*>";
        if (Pattern.compile(prefix).matcher(source).find()) {
            tests.add("8.1.2");
            if (Pattern.compile(prefix + "(?:\\s|<!--[^<>]*-->)*<html(?:\\s|>)").matcher(source).find()) {
                tests.add("8.1.3");
            }
        }
        return tests;
    }

    static String ruleVerdict(JsonNode results, String ruleId) {
        for (String category : List.of("violations", "incomplete", "passes")) {
            for (JsonNode result : results.path(category)) {
                if (ruleId.equals(result.path("id").asText())) {
                    if ("violations".equals(category)) {
                        return "nonconform";
                    }
                    if ("passes".equals(category)) {
                        return "conform";
                    }
                    return "pending";
                }
            }
        }
        return "pending";
    }

    static String buildProperty(String key) throws IOException {
        String value = PropertiesLoaderUtils.loadProperties(new ClassPathResource("META-INF/build-info.properties"))
                .getProperty("build." + key);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException(AccessibilityAudit.message("version.missing") + key);
        }
        return value;
    }

    static void validateCatalogVersion(JsonNode catalog, String expectedVersion) {
        if (!expectedVersion.equals(catalog.path("version").asText())) {
            throw new IllegalArgumentException(AccessibilityAudit.message("version.mismatch")
                    + expectedVersion + " / " + catalog.path("version").asText());
        }
    }

    static ObjectNode score(JsonNode report) {
        ObjectNode score = new ObjectMapper().createObjectNode();
        Map<String, Integer> counts = new LinkedHashMap<>();
        ObjectNode raw = score.putObject("rawCounts");
        for (String category : List.of("passes", "violations", "incomplete")) {
            counts.put(category, 0);
            int count = 0;
            for (JsonNode scan : report.path("scans")) {
                count += scan.path("results").path(category).size();
            }
            raw.put(category, count);
        }
        for (JsonNode scan : report.path("scans")) {
            for (String outcome : ruleOutcomes(scan.path("results")).values()) {
                counts.put(outcome, counts.get(outcome) + 1);
            }
        }
        int total = 0;
        for (String category : List.of("passes", "violations", "incomplete")) {
            int count = counts.get(category);
            score.put(category, count);
            total += count;
        }
        score.put("total", total);
        score.put("available", total > 0);
        score.put("method", "axe-rule-state-v2");
        if (total > 0) {
            score.put("percent", BigDecimal.valueOf(score.path("passes").asInt()).multiply(BigDecimal.valueOf(100))
                    .divide(BigDecimal.valueOf(total), 1, RoundingMode.HALF_UP));
        } else {
            score.putNull("percent");
        }
        return score;
    }

    private static Map<String, String> ruleOutcomes(JsonNode results) {
        Map<String, String> outcomes = new LinkedHashMap<>();
        // A rule can appear in several categories because its nodes have different results.
        // Replace success by uncertainty, and uncertainty by failure, for this same state.
        for (String category : List.of("passes", "incomplete", "violations")) {
            int index = 0;
            for (JsonNode rule : results.path(category)) {
                String id = rule.path("id").asText();
                if (id.isBlank()) {
                    id = "unidentified/" + category + "/" + index;
                }
                outcomes.put(id, category);
                index++;
            }
        }
        return outcomes;
    }

    static int passedRuleCount(JsonNode results) {
        int count = 0;
        for (String outcome : ruleOutcomes(results).values()) {
            if ("passes".equals(outcome)) {
                count++;
            }
        }
        return count;
    }

    static ObjectNode coverage(JsonNode report) throws IOException {
        ObjectMapper mapper = new ObjectMapper();
        JsonNode catalog;
        try (InputStream input = new ClassPathResource("accessibility/rgaa/criteria.json").getInputStream()) {
            catalog = mapper.readTree(input);
        }
        validateCatalogVersion(catalog, buildProperty("rgaa.version"));
        ObjectNode coverage = mapper.createObjectNode();
        coverage.put("version", catalog.path("version").asText());
        ArrayNode criteria = coverage.putArray("criteria");
        Map<String, ObjectNode> entries = new LinkedHashMap<>();
        Map<String, JsonNode> policies = new LinkedHashMap<>();
        Set<String> officialTests = new LinkedHashSet<>();
        Set<String> assisted = new LinkedHashSet<>();
        for (JsonNode criterion : catalog.path("criteria")) {
            for (JsonNode test : criterion.path("tests")) {
                officialTests.add(test.asText());
            }
            ObjectNode entry = criteria.addObject();
            String id = criterion.path("id").asText();
            policies.put(id, criterion);
            entry.put("id", id);
            entry.put("testCount", criterion.path("tests").size());
            entry.putArray("testsWithSignals");
            entry.putArray("pages");
            entry.putArray("sources");
            for (String category : List.of("passes", "violations", "incomplete")) {
                entry.put(category, 0);
            }
            entries.put(id, entry);
        }
        for (JsonNode scan : report.path("scans")) {
            String page = scan.path("state").asText().split("-", 2)[0];
            for (String category : List.of("passes", "violations", "incomplete")) {
                for (JsonNode rule : scan.path("results").path(category)) {
                    Set<String> mappedCriteria = new LinkedHashSet<>();
                    for (JsonNode tag : rule.path("tags")) {
                        String test = tag.asText();
                        if (test.matches("RGAA-[0-9]+\\.[0-9]+\\.[0-9]+")) {
                            String id = test.substring(5, test.lastIndexOf('.'));
                            if (entries.containsKey(id) && officialTests.contains(test.substring(5))) {
                                ObjectNode entry = entries.get(id);
                                addUnique((ArrayNode) entry.path("testsWithSignals"), test.substring(5));
                                addUnique((ArrayNode) entry.path("pages"), page);
                                addUnique((ArrayNode) entry.path("sources"), "axe");
                                mappedCriteria.add(id);
                            }
                        }
                    }
                    for (String id : mappedCriteria) {
                        ObjectNode entry = entries.get(id);
                        entry.put(category, entry.path(category).asInt() + 1);
                    }
                }
            }
            JsonNode probes = scan.path("probes");
            Set<String> technicalChecks = Set.of("image-name", "decorative-image", "frame-title", "video-caption-track",
                    "autoplay-sound", "media-controls", "table-caption", "table-headers", "header-association",
                    "layout-table-structure", "link-name", "interactive-semantics", "mouse-only-handler", "html-doctype",
                    "duplicate-id", "document-language", "document-title", "text-direction", "heading-name",
                    "landmark-structure", "list-structure", "inline-link-distinction", "hidden-focusable", "hover-keyboard-review",
                    "field-label", "fieldset-legend", "invalid-field-feedback", "autocomplete-purpose", "skip-link-target",
                    "positive-tabindex", "timed-refresh", "interface-border-contrast");
            for (JsonNode observation : scan.path("observations")) {
                if (entries.containsKey(observation.path("criterion").asText())) {
                    String id = observation.path("criterion").asText();
                    assisted.add(id);
                    addUnique((ArrayNode) entries.get(id).path("sources"), "browser");
                    addUnique((ArrayNode) entries.get(id).path("pages"), page);
                }
                if (technicalChecks.contains(observation.path("id").asText()) && observation.path("observed").asInt() > 0) {
                    addProbe(entries, observation.path("criterion").asText(), null, page,
                            observation.path("suspect").asInt() == 0);
                }
            }
            if (probes.isObject()) {
                if (probes.path("stylesDisabled").has("lostText")) {
                    addProbe(entries, "10.2", "10.2.1", page, probes.path("stylesDisabled").path("lostText").asInt() == 0);
                }
                if (probes.has("doctypePresent")) {
                    addProbe(entries, "8.1", "8.1.1", page, probes.path("doctypePresent").asBoolean());
                }
                if (probes.has("focusedSamples")) {
                    addProbe(entries, "10.7", "10.7.1", page,
                            probes.path("focusedSamples").asInt() > 0
                                    && probes.path("focusStyleSamples").asInt() == probes.path("focusedSamples").asInt());
                }
                if (probes.has("reverseSamples")) {
                    addProbe(entries, "12.9", "12.9.1", page, probes.path("reverseSamples").asInt() > 0
                            && probes.path("distinctTargets").asInt() > 1);
                }
                if (scan.path("viewportWidth").asInt() == 320 && probes.has("horizontalOverflowPixels")) {
                    addProbe(entries, "10.11", "10.11.1", page, probes.path("horizontalOverflowPixels").asInt() == 0);
                }
                if (probes.path("textSpacing").has("after")) {
                    addProbe(entries, "10.12", "10.12.1", page, layoutWithoutNewSymptoms(probes.path("textSpacing")));
                }
                if (probes.path("textZoom").has("after")) {
                    addProbe(entries, "10.4", "10.4.1", page, layoutWithoutNewSymptoms(probes.path("textZoom")));
                }
            }
            for (JsonNode result : scan.path("automaticTests")) {
                String test = result.path("test").asText();
                String status = result.path("status").asText();
                if (officialTests.contains(test) && List.of("conform", "nonconform").contains(status)) {
                    String id = test.substring(0, test.lastIndexOf('.'));
                    ObjectNode entry = entries.get(id);
                    addUnique((ArrayNode) entry.path("testsWithSignals"), test);
                    addUnique((ArrayNode) entry.path("sources"), "browser");
                    addUnique((ArrayNode) entry.path("pages"), page);
                    String category = "passes";
                    if ("nonconform".equals(status)) {
                        category = "violations";
                    }
                    entry.put(category, entry.path(category).asInt() + 1);
                }
            }
        }
        ObjectNode counts = coverage.putObject("counts");
        for (String status : List.of("issue", "uncertain", "partial", "absent", "assisted", "additional", "judgment", "untested")) {
            counts.put(status, 0);
        }
        for (ObjectNode entry : entries.values()) {
            String status = "untested";
            if (entry.path("violations").asInt() > 0) {
                status = "issue";
            } else if (entry.path("incomplete").asInt() > 0) {
                status = "uncertain";
            } else if (entry.path("passes").asInt() > 0) {
                status = "partial";
            } else {
                JsonNode policy = policies.get(entry.path("id").asText());
                if (subjectNotObserved(report, policy.path("subject").asText())) {
                    status = "absent";
                    addUnique((ArrayNode) entry.path("sources"), "inventory");
                    for (JsonNode scan : report.path("scans")) {
                        addUnique((ArrayNode) entry.path("pages"), scan.path("state").asText().split("-", 2)[0]);
                    }
                } else if (assisted.contains(entry.path("id").asText())) {
                    status = "assisted";
                } else if (List.of("additional", "judgment").contains(policy.path("assessment").asText())) {
                    status = policy.path("assessment").asText();
                }
            }
            entry.put("status", status);
            counts.put(status, counts.path(status).asInt() + 1);
        }
        return coverage;
    }

    private static boolean layoutWithoutNewSymptoms(JsonNode observation) {
        return observation.path("after").path("clipped").asInt() <= observation.path("before").path("clipped").asInt()
                && observation.path("after").path("overflow").asInt() <= observation.path("before").path("overflow").asInt();
    }

    private static void addProbe(Map<String, ObjectNode> entries, String id, String test, String page, boolean noSymptom) {
        if (entries.containsKey(id)) {
            ObjectNode entry = entries.get(id);
            String category = "incomplete";
            if (noSymptom) {
                category = "passes";
            }
            entry.put(category, entry.path(category).asInt() + 1);
            addUnique((ArrayNode) entry.path("pages"), page);
            if (test != null) {
                addUnique((ArrayNode) entry.path("testsWithSignals"), test);
            }
            addUnique((ArrayNode) entry.path("sources"), "browser");
        }
    }

    private static boolean subjectNotObserved(JsonNode report, String subject) {
        if (subject.isEmpty() || report.path("scans").isEmpty()) {
            return false;
        }
        for (JsonNode scan : report.path("scans")) {
            JsonNode inventory = scan.path("probes").path("inventory");
            if (!inventory.path("complete").asBoolean() || !inventory.has(subject) || inventory.path(subject).asInt() != 0) {
                return false;
            }
        }
        return true;
    }

    private static void addUnique(ArrayNode array, String value) {
        for (JsonNode item : array) {
            if (value.equals(item.asText())) {
                return;
            }
        }
        array.add(value);
    }
}
