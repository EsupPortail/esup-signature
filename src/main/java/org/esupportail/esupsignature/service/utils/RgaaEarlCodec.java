package org.esupportail.esupsignature.service.utils;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;

/** EARL JSON-LD 1.1 profile. Application metadata is explicitly typed as JSON. */
public final class RgaaEarlCodec {
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final String NAMESPACE = "https://www.esup-portail.org/ns/rgaa#";

    private RgaaEarlCodec() {
    }

    private static ObjectNode context() {
        ObjectNode context = MAPPER.createObjectNode();
        context.put("@version", 1.1);
        context.put("earl", "http://www.w3.org/ns/earl#");
        context.put("dct", "http://purl.org/dc/terms/");
        context.put("app", NAMESPACE);
        context.putObject("data").put("@id", NAMESPACE + "data").put("@type", "@json");
        return context;
    }

    /** Accept legacy documents for migration; never treat an invalid EARL document as legacy. */
    public static ObjectNode decode(JsonNode document, String kind) throws IOException {
        if (document == null || !document.isObject()) {
            throw invalid();
        }
        if (!document.has("@context") && !document.has("@graph")) {
            return document.deepCopy();
        }
        if (!context().equals(document.path("@context")) || document.path("app:profileVersion").asInt() != 1
                || !kind.equals(document.path("app:kind").asText()) || !document.path("data").isObject()
                || !document.path("@graph").isArray()) {
            throw invalid();
        }
        ObjectNode data = document.path("data").deepCopy();
        Set<String> seen = new HashSet<>();
        Set<String> assertionIds = new HashSet<>();
        for (JsonNode assertion : document.path("@graph")) {
            if (!"earl:Assertion".equals(assertion.path("@type").asText())
                    || !"earl:TestResult".equals(assertion.path("earl:result").path("@type").asText())
                    || assertion.path("earl:assertedBy").path("@id").asText().isBlank()
                    || assertion.path("@id").asText().isBlank() || !assertionIds.add(assertion.path("@id").asText())) {
                throw invalid();
            }
            String level = assertion.path("app:level").asText();
            String state = assertion.path("earl:subject").path("dct:identifier").asText();
            String test = assertion.path("earl:test").path("dct:identifier").asText();
            ObjectNode assertionData = data;
            String assertionKind = kind;
            String layer = "";
            if ("correction".equals(kind)) {
                layer = assertion.path("app:layer").asText();
                assertionKind = "details";
                if ("automatic".equals(layer)) {
                    if (!data.path("automatic").isObject()) throw invalid();
                    assertionData = (ObjectNode) data.path("automatic");
                } else if ("manual".equals(layer)) {
                    if (!data.path("manual").isObject()) throw invalid();
                    assertionData = (ObjectNode) data.path("manual");
                    assertionKind = "reviews";
                } else if (!"effective".equals(layer)) {
                    throw invalid();
                }
            }
            ObjectNode target = target(assertionData, assertionKind, level, state, test);
            String mode = "earl:automatic";
            if ("reviews".equals(assertionKind)) {
                mode = "earl:manual";
            } else if ("effective".equals(layer) && target.path("manualApplied").asBoolean()) {
                mode = "earl:semiAuto";
            }
            if (!mode.equals(assertion.path("earl:mode").path("@id").asText())
                    || !data.path("rgaaVersion").asText().equals(assertion.path("app:rgaaVersion").asText())
                    || !assertion.path("earl:test").path("@id").asText().equals(testId(data, level, test))
                    || !assertion.path("earl:subject").path("@id").asText().equals(subjectId(state))
                    || !seen.add(layer + ":" + level + ":" + state + ":" + test)) {
                throw invalid();
            }
            String status = status(assertion.path("earl:result").path("earl:outcome").path("@id").asText());
            if (target.has("status")) {
                throw invalid();
            }
            ObjectNode restored = MAPPER.createObjectNode().put("status", status);
            restored.setAll(target);
            if (assertion.path("earl:result").has("earl:info")) {
                restored.put("evidence", assertion.path("earl:result").path("earl:info").asText());
            }
            target.removeAll();
            target.setAll(restored);
        }
        // Every serialized decision must have an EARL outcome; missing assertions are corruption.
        ObjectNode encoded = encode(data, kind);
        if (encoded.path("@graph").size() != seen.size()) {
            throw invalid();
        }
        return data;
    }

    public static ObjectNode encode(JsonNode source, String kind) throws IOException {
        if (!source.isObject() || !Set.of("details", "summary", "reviews", "correction").contains(kind)
                || !source.path("rgaaVersion").asText().matches("[0-9]+(?:\\.[0-9]+)*")) {
            throw invalid();
        }
        ObjectNode data = source.deepCopy();
        ObjectNode document = MAPPER.createObjectNode();
        document.set("@context", context());
        document.put("@id", "urn:esup:rgaa:" + source.path("rgaaVersion").asText() + ":" + kind);
        document.put("@type", "app:Audit");
        document.put("app:profileVersion", 1);
        document.put("app:kind", kind);
        document.set("data", data);
        ArrayNode graph = document.putArray("@graph");
        if ("reviews".equals(kind)) {
            Iterator<Map.Entry<String, JsonNode>> reviews = data.path("reviews").fields();
            while (reviews.hasNext()) {
                Map.Entry<String, JsonNode> review = reviews.next();
                int separator = review.getKey().lastIndexOf(':');
                if (separator < 1 || !review.getValue().isObject() || !review.getValue().path("tests").isObject()) {
                    throw invalid();
                }
                String state = review.getKey().substring(0, separator);
                String criterion = review.getKey().substring(separator + 1);
                Iterator<Map.Entry<String, JsonNode>> tests = review.getValue().path("tests").fields();
                while (tests.hasNext()) {
                    Map.Entry<String, JsonNode> test = tests.next();
                    if (!test.getKey().startsWith(criterion + ".") || !test.getValue().isObject()) {
                        throw invalid();
                    }
                    ObjectNode assertion = assertion(data, "test", state, test.getKey(), (ObjectNode) test.getValue(), true);
                    assertion.withObject("/earl:assertedBy").put("@id", "urn:esup:rgaa:reviewer:"
                            + token(review.getValue().path("reviewer").asText()));
                    assertion.withObject("/earl:assertedBy").put("@type", "earl:Assertor");
                    assertion.withObject("/earl:assertedBy").put("dct:title", review.getValue().path("reviewer").asText());
                    assertion.withObject("/earl:result").put("dct:date", review.getValue().path("updatedAt").asText());
                    graph.add(assertion);
                }
            }
        } else {
            for (JsonNode scan : data.path("scans")) {
                for (JsonNode test : scan.path("testAssessments")) {
                    graph.add(assertion(data, "test", scan.path("state").asText(), test.path("test").asText(),
                            (ObjectNode) test, false));
                }
            }
            for (JsonNode criterion : data.path("assessment").path("criteria")) {
                graph.add(assertion(data, "criterion", "sample", criterion.path("id").asText(),
                        (ObjectNode) criterion, false));
            }
        }
        if ("correction".equals(kind)) {
            if (!data.path("automatic").isObject() || !data.path("manual").isObject()) {
                throw invalid();
            }
            if (!data.path("rgaaVersion").equals(data.path("automatic").path("rgaaVersion"))
                    || !data.path("rgaaVersion").equals(data.path("manual").path("rgaaVersion"))) throw invalid();
            for (JsonNode entry : graph) {
                ObjectNode effective = (ObjectNode) entry;
                String level = effective.path("app:level").asText();
                String state = effective.path("earl:subject").path("dct:identifier").asText();
                String test = effective.path("earl:test").path("dct:identifier").asText();
                ObjectNode decision = target(data, "details", level, state, test);
                String automaticId = effective.path("@id").asText();
                effective.put("@id", automaticId + ":effective").put("app:layer", "effective");
                effective.putArray("dct:source").addObject().put("@id", automaticId);
                if (decision.path("manualApplied").asBoolean()) {
                    effective.withObject("/earl:mode").put("@id", "earl:semiAuto");
                }
                if ("test".equals(level) && decision.path("reviewPresent").asBoolean()) {
                    effective.withArray("dct:source").addObject().put("@id", assertionId(data, "earl:manual", state, test));
                }
                if ("test".equals(level)) {
                    for (JsonNode sourceReview : decision.path("sourceReviews")) {
                        if (!sourceReview.isTextual()) throw invalid();
                        target((ObjectNode) data.path("manual"), "reviews", "test", state, sourceReview.asText());
                        effective.withArray("dct:source").addObject().put("@id", assertionId(data, "earl:manual", state, sourceReview.asText()));
                    }
                }
                effective.withObject("/earl:result").put("dct:date", data.path("exportedAt").asText());
            }
            for (String layer : new String[]{"automatic", "manual"}) {
                String sourceKind = "details";
                if ("manual".equals(layer)) sourceKind = "reviews";
                ObjectNode sourceDocument = encode(data.path(layer), sourceKind);
                data.set(layer, sourceDocument.path("data"));
                for (JsonNode entry : sourceDocument.path("@graph")) {
                    ((ObjectNode) entry).put("app:layer", layer);
                    graph.add(entry);
                }
            }
        }
        return document;
    }

    private static ObjectNode assertion(JsonNode data, String level, String state, String test,
                                        ObjectNode decision, boolean manual) throws IOException {
        if (state.isBlank() || !test.matches("[0-9]+\\.[0-9]+(?:\\.[0-9]+)?") || !decision.has("status")) {
            throw invalid();
        }
        String mode = "earl:automatic";
        if (manual) {
            mode = "earl:manual";
        }
        ObjectNode assertion = MAPPER.createObjectNode();
        assertion.put("@id", assertionId(data, mode, state, test));
        assertion.put("@type", "earl:Assertion");
        assertion.put("app:level", level);
        assertion.put("app:rgaaVersion", data.path("rgaaVersion").asText());
        assertion.putObject("earl:assertedBy").put("@id", "urn:esup:rgaa:automaton").put("@type", "earl:Software");
        assertion.putObject("earl:subject").put("@id", subjectId(state)).put("@type", "earl:TestSubject")
                .put("dct:identifier", state);
        assertion.putObject("earl:test").put("@id", testId(data, level, test)).put("@type", "earl:TestCriterion")
                .put("dct:identifier", test);
        assertion.putObject("earl:mode").put("@id", mode);
        ObjectNode result = assertion.putObject("earl:result").put("@type", "earl:TestResult");
        result.putObject("earl:outcome").put("@id", outcome(decision));
        if (decision.hasNonNull("evidence")) {
            result.put("earl:info", decision.path("evidence").asText());
        }
        if (data.hasNonNull("date")) {
            result.put("dct:date", data.path("date").asText());
        }
        decision.remove("status");
        return assertion;
    }

    private static ObjectNode target(ObjectNode data, String kind, String level, String state, String test) throws IOException {
        if ("reviews".equals(kind) && "test".equals(level) && test.matches("[0-9]+\\.[0-9]+\\.[0-9]+")) {
            String criterion = test.substring(0, test.lastIndexOf('.'));
            JsonNode target = data.path("reviews").path(state + ":" + criterion).path("tests").path(test);
            if (target.isObject()) {
                return (ObjectNode) target;
            }
        } else if (!"reviews".equals(kind) && "test".equals(level)) {
            for (JsonNode scan : data.path("scans")) {
                if (state.equals(scan.path("state").asText())) {
                    for (JsonNode assessment : scan.path("testAssessments")) {
                        if (test.equals(assessment.path("test").asText())) {
                            return (ObjectNode) assessment;
                        }
                    }
                }
            }
        } else if (!"reviews".equals(kind) && "criterion".equals(level) && "sample".equals(state)) {
            for (JsonNode criterion : data.path("assessment").path("criteria")) {
                if (test.equals(criterion.path("id").asText())) {
                    return (ObjectNode) criterion;
                }
            }
        }
        throw invalid();
    }

    private static String outcome(JsonNode decision) throws IOException {
        switch (decision.path("status").asText()) {
            case "conform": return "earl:passed";
            case "nonconform": return "earl:failed";
            case "inapplicable": return "earl:inapplicable";
            case "pending":
                if ("none".equals(decision.path("coverage").asText())
                        || (!decision.has("coverage") && !decision.has("id"))) {
                    return "earl:untested";
                }
                return "earl:cantTell";
            default: throw invalid();
        }
    }

    private static String status(String outcome) throws IOException {
        switch (outcome) {
            case "earl:passed": return "conform";
            case "earl:failed": return "nonconform";
            case "earl:inapplicable": return "inapplicable";
            case "earl:cantTell", "earl:untested": return "pending";
            default: throw invalid();
        }
    }

    private static String testId(JsonNode data, String level, String test) {
        return "urn:rgaa:" + data.path("rgaaVersion").asText() + ":" + level + ":" + test;
    }

    private static String subjectId(String state) {
        return "urn:esup:rgaa:subject:" + token(state);
    }

    static String assertionId(JsonNode data, String mode, String state, String test) {
        return "urn:esup:rgaa:assertion:" + token(data.path("rgaaVersion").asText() + ":" + mode + ":" + state + ":" + test);
    }

    private static String token(String value) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(value.getBytes(StandardCharsets.UTF_8));
    }

    private static IOException invalid() {
        return new IOException("rgaa.admin.error.storage");
    }
}
