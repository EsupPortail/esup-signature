package org.esupportail.esupsignature.service.utils;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.info.BuildProperties;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;
import org.springframework.util.DigestUtils;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.ResourceBundle;
import java.util.Iterator;

/** Manual evidence is deliberately stored outside generated reports and the database. */
@Service
public class RgaaAuditService {
    private final ObjectMapper mapper;
    private final Path directory;
    private final String version;
    private final JsonNode catalog;
    private JsonNode packagedReport;
    private final String calculationRevision;
    private String cachedDeclarationStatus;
    private java.nio.file.attribute.FileTime declarationReviewModified;

    public RgaaAuditService(ObjectMapper mapper, @Autowired(required = false) BuildProperties build,
                           @Value("${rgaa.review-directory:./rgaa}") String directory) throws IOException {
        this.mapper = mapper;
        this.directory = Path.of(directory).toAbsolutePath().normalize();
        try (InputStream input = new ClassPathResource("accessibility/rgaa/criteria.json").getInputStream()) {
            catalog = mapper.readTree(input);
        }
        calculationRevision = "3:" + revision(catalog.path("automationPolicy"));
        String configuredVersion = catalog.path("version").asText();
        if (build != null && build.get("rgaa.version") != null && !build.get("rgaa.version").isBlank()) {
            configuredVersion = build.get("rgaa.version");
        }
        version = configuredVersion;
    }

    public JsonNode catalog() {
        return catalog;
    }

    public String version() {
        return version;
    }

    /** This inventory describes capabilities, independently of a particular audit or manual review. */
    public ObjectNode reference() {
        ObjectNode reference = mapper.createObjectNode();
        reference.put("version", catalog.path("version").asText());
        reference.put("calculationRevision", calculationRevision);
        reference.put("axeVersion", catalog.path("reference").path("axeVersion").asText());
        reference.set("criteria", catalog.path("criteria"));
        ArrayNode rows = reference.putArray("tests");
        for (JsonNode criterion : catalog.path("criteria")) {
            for (JsonNode id : criterion.path("tests")) {
                String test = id.asText();
                JsonNode policy = catalog.path("automationPolicy").path("tests").path(test);
                JsonNode description = catalog.path("reference").path("tests").path(test);
                ObjectNode row = rows.addObject().put("id", test).put("criterion", criterion.path("id").asText());
                ArrayNode axeRules = row.putArray("axeRules");
                for (JsonNode rule : catalog.path("reference").path("axeRules").path(test)) {
                    axeRules.add(rule.asText());
                }
                ArrayNode methods = row.putArray("methods");
                if (!policy.path("requires").isEmpty()) {
                    methods.add("rgaa.rules.calculation.dependencies");
                    row.set("requiredTests", policy.path("requires"));
                }
                if (policy.has("requiresExisting")) {
                    methods.add("rgaa.rules.calculation.existing");
                    row.put("prerequisite", policy.path("requiresExisting").path("observation").asText());
                }
                if (!policy.path("reviewObservations").isEmpty()) {
                    methods.add("rgaa.rules.review.observed");
                    row.set("reviewObservations", policy.path("reviewObservations"));
                }
                for (JsonNode diagnostic : policy.path("diagnostics")) {
                    methods.add("rgaa.rules.diagnostic." + diagnostic.asText());
                }
                for (JsonNode check : policy.path("nativeChecks")) {
                    methods.add("rgaa.rules.native." + check.asText());
                }
                for (String field : List.of("observation", "failureObservation", "absenceObservation")) {
                    if (policy.hasNonNull(field)) {
                        methods.add("rgaa.rules.observation." + policy.path(field).asText());
                    }
                }
                if (!policy.path("completeRules").isEmpty() && policy.path("completeRules").isArray()) {
                    methods.add("rgaa.rules.calculation.completeAxe");
                }
                if (policy.has("zeroGuard")) {
                    methods.add("rgaa.rules.calculation." + policy.path("zeroGuard").asText());
                }
                Set<String> subjects = new LinkedHashSet<>();
                if (policy.has("absence")) {
                    for (JsonNode subject : policy.path("absence").path("inventory")) {
                        subjects.add(subject.asText());
                    }
                    for (JsonNode source : policy.path("absence").path("testInventory")) {
                        subjects.add(referenceSubject(catalog.path("automationPolicy").path("tests").path(source.asText()).path("selector").asText()));
                    }
                } else if (policy.has("selector")) {
                    subjects.add(referenceSubject(policy.path("selector").asText()));
                } else if (policy.has("inventory")) {
                    subjects.add(policy.path("inventory").asText());
                }
                ArrayNode absence = row.putArray("absenceSubjects");
                for (String subject : subjects) {
                    absence.add("rgaa.rules.subject." + subject);
                }
                boolean full = !policy.path("nativeChecks").isEmpty() && policy.path("nativeChecks").isArray();
                full |= (policy.has("observation") && !"partial".equals(policy.path("observationCoverage").asText()))
                        || (!policy.path("completeRules").isEmpty() && policy.path("completeRules").isArray());
                row.put("axe", !axeRules.isEmpty());
                row.put("custom", !methods.isEmpty() || !absence.isEmpty());
                if (policy.path("pragmatic").asBoolean()) {
                    methods.add("rgaa.rules.calculation.pragmatic");
                    full = false;
                }
                row.put("full", full);
                row.put("manual", !full || policy.path("suspectRequiresReview").asBoolean());
                row.put("manualKey", "rgaa.rules.manual." + description.path("manual").asText("general"));
                if (description.has("planned")) {
                    row.put("plannedKey", "rgaa.rules.planned." + description.path("planned").asText());
                }
            }
        }
        reference.put("total", rows.size());
        return reference;
    }

    private String referenceSubject(String selector) {
        if (selector.equals("img[ismap]")) {
            return "serverMaps";
        }
        if (selector.equals("area:not([href])")) {
            return "inactiveAreas";
        }
        if (selector.equals("img")) {
            return "rasterImages";
        }
        if (selector.equals("svg")) {
            return "svg";
        }
        if (selector.equals("canvas")) {
            return "canvas";
        }
        if (selector.startsWith("area")) {
            return "areas";
        }
        if (selector.startsWith("input[type=\"image\"]")) {
            return "imageButtons";
        }
        if (selector.startsWith("input")) {
            return "forms";
        }
        if (selector.startsWith("object")) {
            return "objects";
        }
        if (selector.startsWith("embed")) {
            return "embeds";
        }
        if (selector.startsWith("img")) {
            return "images";
        }
        return "elements";
    }

    /** Public results include the reasons for applied reviews, without reviewer or environment details. */
    public synchronized ObjectNode assessment() throws IOException {
        return summary(automaticReport(), readStore());
    }

    public synchronized String declarationStatus() throws IOException {
        Path file = storePath();
        java.nio.file.attribute.FileTime modified = null;
        if (Files.exists(file)) {
            modified = Files.getLastModifiedTime(file);
        }
        if (cachedDeclarationStatus == null || !java.util.Objects.equals(modified, declarationReviewModified)) {
            cachedDeclarationStatus = declarationStatus(assessment());
            declarationReviewModified = modified;
        }
        return cachedDeclarationStatus;
    }

    static String declarationStatus(JsonNode assessment) {
        int conform = assessment.path("conform").asInt();
        int applicable = conform + assessment.path("nonconform").asInt() + assessment.path("pending").asInt();
        if (assessment.path("scanCount").asInt() > 0 && applicable > 0) {
            if (conform == applicable) {
                return "compliant";
            }
            if (conform * 2L >= applicable) {
                return "partial";
            }
        }
        return "noncompliant";
    }

    /** Baseline for generated reports: deliberately excludes instance-specific manual evidence. */
    public ObjectNode automaticAssessment(JsonNode report) {
        return summary(report, mapper.createObjectNode());
    }

    public synchronized JsonNode automaticReport() throws IOException {
        if (packagedReport != null) {
            return packagedReport;
        }
        ClassPathResource resource = new ClassPathResource("accessibility/audit-details.json");
        if (resource.exists()) {
            try (InputStream input = resource.getInputStream()) {
                JsonNode report = RgaaEarlCodec.decode(mapper.readTree(input), "details");
                if (report == null || !report.isObject()) {
                    throw new IOException("accessibility/audit-details.json");
                }
                if (version.equals(report.path("rgaaVersion").asText())
                        && version.equals(catalog.path("version").asText())) {
                    if (!report.path("scans").isArray() || report.path("scans").isEmpty()
                            || report.path("scanCount").asInt() != report.path("scans").size()) {
                        throw new IOException("accessibility/audit-details.json");
                    }
                    // Packaged resources form one immutable generation until the next application restart.
                    packagedReport = report;
                    return packagedReport;
                }
            }
        }
        packagedReport = mapper.createObjectNode();
        return packagedReport;
    }

    public ObjectNode publicSummary() throws IOException {
        JsonNode report = automaticReport();
        ObjectNode summary = mapper.createObjectNode();
        if (report.isEmpty()) {
            return summary;
        }
        for (String field : List.of("date", "rgaaVersion", "axeVersion", "userAgent", "score", "pages")) {
            if (report.has(field)) {
                summary.set(field, report.path(field));
            }
        }
        summary.put("scanCount", report.path("scans").size());
        Map<String, Set<String>> findings = new LinkedHashMap<>();
        for (JsonNode scan : report.path("scans")) {
            for (JsonNode rule : scan.path("violations")) {
                findings.computeIfAbsent(rule.path("id").asText(), id -> new LinkedHashSet<>())
                        .add(scan.path("page").asText());
            }
        }
        ArrayNode entries = summary.putArray("findings");
        for (Map.Entry<String, Set<String>> finding : findings.entrySet()) {
            ObjectNode entry = entries.addObject().put("id", finding.getKey());
            entry.set("pages", mapper.valueToTree(finding.getValue()));
        }
        return summary;
    }

    public synchronized ObjectNode editor(String requestedState, String requestedCriterion) throws IOException {
        JsonNode report = automaticReport();
        JsonNode store = readStore();
        ArrayNode states = mapper.createArrayNode();
        for (JsonNode scan : report.path("scans")) {
            states.add(scan.path("state").asText());
        }
        String state = requestedState;
        if (state == null && !states.isEmpty()) {
            state = states.get(0).asText();
        }
        String criterionId = requestedCriterion;
        if (criterionId == null) {
            criterionId = catalog.path("criteria").get(0).path("id").asText();
        }
        JsonNode criterion = criterion(criterionId);
        ObjectNode assessment = summary(report, store);
        if (requestedState == null) {
            for (JsonNode item : assessment.path("criteria")) {
                if (criterionId.equals(item.path("id").asText()) && !item.path("preferredState").asText().isBlank()) {
                    state = item.path("preferredState").asText();
                    break;
                }
            }
        }
        JsonNode scan = scan(report, state);
        if (!states.isEmpty() && scan.isMissingNode()) {
            throw new IllegalArgumentException("rgaa.admin.error.state");
        }
        ObjectNode view = mapper.createObjectNode();
        view.put("version", version);
        view.set("states", states);
        view.put("state", state);
        view.set("criteria", catalog.path("criteria"));
        view.set("criterion", criterion);
        view.set("scan", scan);
        view.put("revision", revision(store.path("reviews").path(key(state, criterionId))));
        view.put("observationRevision", fingerprint(scan));
        view.put("scopeRevision", revision(report.path("scans")));
        view.put("reportAvailable", !states.isEmpty());
        view.set("summary", assessment);
        view.set("technical", report.path("score"));
        view.set("findings", findings(report));
        view.set("components", components(report, criterionId));
        view.put("scanCount", report.path("scans").size());
        ArrayNode pages = view.putArray("pages");
        Set<String> pageIds = new LinkedHashSet<>();
        for (JsonNode candidate : report.path("scans")) {
            pageIds.add(candidate.path("page").asText(pageGroup(candidate)));
        }
        for (String page : pageIds) {
            pages.add(page);
        }
        view.put("currentPage", scan.path("page").asText(pageGroup(scan)));
        ArrayNode pageStates = view.putArray("pageStates");
        Map<String, JsonNode> groups = new LinkedHashMap<>();
        for (JsonNode candidate : report.path("scans")) {
            if (samePage(candidate, scan)) {
                pageStates.add(candidate.path("state").asText());
            }
            groups.putIfAbsent(pageGroup(candidate), candidate);
        }
        ArrayNode contexts = view.putArray("contexts");
        for (Map.Entry<String, JsonNode> group : groups.entrySet()) {
            contexts.addObject().put("id", group.getKey()).put("state", group.getValue().path("state").asText());
        }
        JsonNode saved = store.path("reviews").path(key(state, criterionId));
        ObjectNode review = mapper.createObjectNode();
        review.put("environment", saved.path("environment").asText());
        review.put("reviewer", saved.path("reviewer").asText());
        review.put("updatedAt", saved.path("updatedAt").asText());
        review.put("stale", !saved.isMissingNode() && !fingerprint(scan).equals(saved.path("fingerprint").asText()));
        review.set("tests", mapper.createObjectNode());
        for (JsonNode test : criterion.path("tests")) {
            String id = test.asText();
            ObjectNode decision = ((ObjectNode) review.path("tests")).putObject(id);
            decision.put("status", effectiveStatus(scan, store, id, fingerprint(scan)));
            decision.put("evidence", saved.path("tests").path(id).path("evidence").asText());
            decision.put("automaticStatus", automaticStatus(scan, id));
            decision.set("automation", testAssessment(scan, id));
            ArrayNode equivalent = decision.putArray("equivalentStates");
            for (JsonNode candidate : report.path("scans")) {
                if (decisionKey(scan, id).equals(decisionKey(candidate, id))) {
                    equivalent.add(candidate.path("state").asText());
                }
            }
        }
        view.set("review", review);
        int index = 0;
        for (JsonNode item : catalog.path("criteria")) {
            if (criterionId.equals(item.path("id").asText())) {
                break;
            }
            index++;
        }
        if (index > 0) {
            view.put("previous", catalog.path("criteria").get(index - 1).path("id").asText());
        }
        if (index + 1 < catalog.path("criteria").size()) {
            view.put("next", catalog.path("criteria").get(index + 1).path("id").asText());
        }
        return view;
    }

    public synchronized void save(String state, String criterionId, String expectedRevision,
                                  Map<String, String> values, String reviewer) throws IOException {
        if (!version.matches("[0-9]+(?:\\.[0-9]+)*") || !version.equals(catalog.path("version").asText())) {
            throw new IllegalArgumentException("rgaa.admin.error.version");
        }
        JsonNode criterion = criterion(criterionId);
        JsonNode report = automaticReport();
        if ("component".equals(values.get("mode"))) {
            throw new IllegalArgumentException("rgaa.admin.error.status");
        }
        JsonNode scan = scan(report, state);
        if (scan.isMissingNode() || scan.isEmpty()) {
            throw new IllegalArgumentException("rgaa.admin.error.state");
        }
        String scope = values.getOrDefault("scope", "state");
        if (!List.of("state", "page", "all", "pages").contains(scope)) {
            throw new IllegalArgumentException("rgaa.admin.error.state");
        }
        if (!"state".equals(scope) && !revision(report.path("scans")).equals(values.get("scopeRevision"))) {
            throw new IllegalArgumentException("rgaa.admin.error.observations");
        }
        Set<String> selectedPages = new LinkedHashSet<>();
        if ("pages".equals(scope)) {
            JsonNode selection = mapper.readTree(values.getOrDefault("selectedPages", "[]"));
            if (selection == null || !selection.isArray() || selection.isEmpty()) {
                throw new IllegalArgumentException("rgaa.admin.error.pages");
            }
            Set<String> knownPages = new LinkedHashSet<>();
            for (JsonNode candidate : report.path("scans")) {
                knownPages.add(candidate.path("page").asText(pageGroup(candidate)));
            }
            for (JsonNode page : selection) {
                if ("*".equals(page.asText())) {
                    selectedPages.addAll(knownPages);
                } else if (knownPages.contains(page.asText())) {
                    selectedPages.add(page.asText());
                } else {
                    throw new IllegalArgumentException("rgaa.admin.error.pages");
                }
            }
        }
        Map<String, String> decisions = new LinkedHashMap<>(values);
        if ("quick".equals(values.get("mode"))) {
            String status = values.getOrDefault("quickStatus", "pending");
            if (!"true".equals(values.get("confirmed")) || !List.of("conform", "nonconform", "inapplicable").contains(status)) {
                throw new IllegalArgumentException("rgaa.admin.error.confirm");
            }
            String failedTest = values.getOrDefault("failedTest", "");
            boolean knownTest = false;
            for (JsonNode test : criterion.path("tests")) {
                String id = test.asText();
                if (id.equals(failedTest)) {
                    knownTest = true;
                }
                if (!"nonconform".equals(status) || id.equals(failedTest)) {
                    decisions.put("status." + id, status);
                    decisions.put("evidence." + id, values.getOrDefault("quickEvidence", ""));
                }
            }
            if ("nonconform".equals(status) && !knownTest) {
                throw new IllegalArgumentException("rgaa.admin.error.failedTest");
            }
        }
        String environment = values.getOrDefault("environment", "").strip();
        if (environment.length() > 2000) {
            throw new IllegalArgumentException("rgaa.admin.error.length");
        }
        ObjectNode review = mapper.createObjectNode();
        review.put("environment", environment);
        review.put("reviewer", reviewer);
        review.put("updatedAt", Instant.now().toString());
        review.put("fingerprint", fingerprint(scan));
        ObjectNode tests = review.putObject("tests");
        for (JsonNode test : criterion.path("tests")) {
            String id = test.asText();
            String status = decisions.getOrDefault("status." + id, "pending");
            String evidence = decisions.getOrDefault("evidence." + id, "").strip();
            if (!List.of("pending", "conform", "nonconform", "inapplicable").contains(status)) {
                throw new IllegalArgumentException("rgaa.admin.error.status");
            }
            if (evidence.length() > 10000) {
                throw new IllegalArgumentException("rgaa.admin.error.length");
            }
            if (!"pending".equals(status) && (evidence.isBlank() || environment.isBlank())) {
                throw new IllegalArgumentException("rgaa.admin.error.evidence");
            }
            tests.putObject(id).put("status", status).put("evidence", evidence);
        }
        if (!fingerprint(scan).equals(values.get("observationRevision"))) {
            throw new IllegalArgumentException("rgaa.admin.error.observations");
        }
        Path file = storePath();
        Files.createDirectories(file.getParent());
        try (FileChannel channel = FileChannel.open(file.resolveSibling("reviews.lock"),
                StandardOpenOption.CREATE, StandardOpenOption.WRITE); FileLock lock = channel.lock()) {
            ObjectNode store = readStore();
            if (!revision(store.path("reviews").path(key(state, criterionId))).equals(expectedRevision)) {
                throw new IllegalArgumentException("rgaa.admin.error.conflict");
            }
            ObjectNode sharedReview = review.deepCopy();
            JsonNode previous = store.path("reviews").path(key(state, criterionId));
            if ("quick".equals(values.get("mode")) && "nonconform".equals(values.get("quickStatus"))) {
                for (JsonNode test : criterion.path("tests")) {
                    String id = test.asText();
                    if (!decisions.containsKey("status." + id) && previous.path("tests").has(id)) {
                        ((ObjectNode) review.path("tests")).set(id, previous.path("tests").path(id).deepCopy());
                    }
                }
            }
            if (!"pages".equals(scope) || selectedPages.contains(scan.path("page").asText(pageGroup(scan)))) {
                ((ObjectNode) store.path("reviews")).set(key(state, criterionId), review);
            }
            if (!"state".equals(scope)) {
                for (JsonNode target : report.path("scans")) {
                    String targetState = target.path("state").asText();
                    if (!state.equals(targetState) && ("all".equals(scope)
                            || ("page".equals(scope) && samePage(target, scan))
                            || ("pages".equals(scope) && selectedPages.contains(target.path("page").asText(pageGroup(target)))))) {
                        mergeSharedReview(store, target, criterionId, sharedReview);
                    }
                }
            }
            writeStore(file, store);
        }
    }

    private String effectiveStatus(JsonNode scan, JsonNode store, String test, String scanFingerprint) {
        return effectiveDecision(scan, store, test, scanFingerprint, new LinkedHashSet<>()).path("status").asText();
    }

    private ObjectNode effectiveDecision(JsonNode scan, JsonNode store, String test, String scanFingerprint, Set<String> visiting) {
        ObjectNode result = testAssessment(scan, test).put("manualApplied", false);
        if (!visiting.add(test)) return result;
        try {
            String criterion = test.substring(0, test.lastIndexOf('.'));
            JsonNode review = store.path("reviews").path(key(scan.path("state").asText(), criterion));
            JsonNode saved = review.path("tests").path(test);
            if (reviewApplies(review, test, reviewFingerprint(scan, test, saved, scanFingerprint), result.path("status").asText())) {
                result.put("status", saved.path("status").asText()).put("manualApplied", true)
                        .put("basis", "manual").put("evidence", saved.path("evidence").asText());
                result.remove(List.of("deduction", "deductionKey", "requiredTests", "prerequisite", "sourceReviews", "causes"));
                return result;
            }
            if (!"pending".equals(result.path("status").asText())) return result;
            JsonNode parents = catalog.path("automationPolicy").path("tests").path(test).path("requires");
            if (!parents.isArray() || parents.isEmpty()) return result;
            Set<String> sources = new LinkedHashSet<>();
            for (JsonNode parent : parents) {
                ObjectNode decision = effectiveDecision(scan, store, parent.asText(), scanFingerprint, visiting);
                JsonNode policy = catalog.path("automationPolicy").path("tests").path(parent.asText());
                if (!"inapplicable".equals(decision.path("status").asText()) || "legacy".equals(decision.path("basis").asText())
                        || (!decision.path("manualApplied").asBoolean() && policy.path("pragmatic").asBoolean() && decision.has("observation"))) return result;
                if (!decision.path("sourceReviews").isEmpty()) {
                    for (JsonNode source : decision.path("sourceReviews")) sources.add(source.asText());
                } else if (decision.path("manualApplied").asBoolean()) {
                    sources.add(parent.asText());
                }
            }
            result.put("status", "inapplicable").put("coverage", "absence").put("basis", "dependency");
            result.set("requiredTests", parents);
            if (!sources.isEmpty()) {
                result.put("manualApplied", true);
                result.set("sourceReviews", mapper.valueToTree(sources));
            }
            result.remove("causes");
            return result;
        } finally {
            visiting.remove(test);
        }
    }

    private ObjectNode dependencyReviews(JsonNode store, String state, String test, Set<String> visiting) {
        ObjectNode result = mapper.createObjectNode();
        if (!visiting.add(test)) return result;
        for (JsonNode parent : catalog.path("automationPolicy").path("tests").path(test).path("requires")) {
            String id = parent.asText();
            String criterion = id.substring(0, id.lastIndexOf('.'));
            result.set(id, store.path("reviews").path(key(state, criterion)));
            result.setAll(dependencyReviews(store, state, id, visiting));
        }
        return result;
    }

    private boolean reviewApplies(JsonNode review, String test, String scanFingerprint, String automatic) {
        JsonNode decision = review.path("tests").path(test);
        String status = decision.path("status").asText("pending");
        String evidenceFingerprint = decision.path("fingerprint").asText(review.path("fingerprint").asText());
        String environment = decision.path("environment").asText(review.path("environment").asText());
        if ("pending".equals(status) && decision.has("fingerprint") && scanFingerprint.equals(evidenceFingerprint)
                && !"nonconform".equals(automatic)) {
            return true;
        }
        if ("nonconform".equals(automatic) || "pending".equals(status)
                || !scanFingerprint.equals(evidenceFingerprint) || environment.isBlank()
                || decision.path("evidence").asText().isBlank()
                || ("inapplicable".equals(status) && !List.of("pending", "inapplicable").contains(automatic))) {
            return false;
        }
        return true;
    }

    private String testCriterion(String test) {
        for (JsonNode criterion : catalog.path("criteria")) {
            for (JsonNode candidate : criterion.path("tests")) {
                if (test.equals(candidate.asText())) {
                    return criterion.path("id").asText();
                }
            }
        }
        throw new IllegalArgumentException("rgaa.admin.error.status");
    }

    public synchronized ObjectNode matrix() throws IOException {
        return matrix(false);
    }

    public synchronized ObjectNode matrix(boolean auditOnly) throws IOException {
        JsonNode report = automaticReport();
        JsonNode savedReviews = readStore();
        JsonNode store = mapper.createObjectNode();
        if (!auditOnly) {
            store = savedReviews;
        }
        ObjectNode result = mapper.createObjectNode();
        ObjectNode assessment = summary(report, store);
        assessment.put("manualAuditDate", latestReviewDate(savedReviews));
        assessment.put("manualAuditDateLabel", displayAuditDate(assessment.path("manualAuditDate").asText()));
        result.set("summary", assessment);
        Set<String> pages = new LinkedHashSet<>();
        Map<String, String> fingerprints = new LinkedHashMap<>();
        for (JsonNode scan : report.path("scans")) {
            pages.add(scan.path("page").asText(pageGroup(scan)));
            fingerprints.put(scan.path("state").asText(), fingerprint(scan));
        }
        result.set("pages", mapper.valueToTree(pages));
        ArrayNode rows = result.putArray("criteria");
        for (JsonNode criterion : catalog.path("criteria")) {
            ObjectNode row = rows.addObject().put("id", criterion.path("id").asText());
            row.put("status", result.path("summary").path("criteria").get(rows.size() - 1).path("status").asText());
            ArrayNode tests = row.putArray("tests");
            for (JsonNode test : criterion.path("tests")) {
                ObjectNode testRow = tests.addObject().put("id", test.asText());
                ArrayNode cells = testRow.putArray("cells");
                for (String page : pages) {
                    cells.add(matrixCell(report, store, page, test.asText(), criterion.path("id").asText(), fingerprints));
                }
            }
        }
        return result;
    }

    private ObjectNode matrixCell(JsonNode report, JsonNode store, String page, String test, String criterion,
                                  Map<String, String> fingerprints) {
        ObjectNode cell = mapper.createObjectNode().put("page", page).put("test", test).put("criterion", criterion);
        boolean failed = false;
        boolean pending = false;
        boolean applicable = false;
        ArrayNode revisionData = mapper.createArrayNode();
        ArrayNode states = cell.putArray("states");
        String evidence = "";
        String environment = "";
        Set<String> reviewReasons = new LinkedHashSet<>();
        boolean manualApplied = false;
        for (JsonNode scan : report.path("scans")) {
            if (!page.equals(scan.path("page").asText(pageGroup(scan)))) {
                continue;
            }
            String state = scan.path("state").asText();
            JsonNode review = store.path("reviews").path(key(state, criterion));
            JsonNode decision = review.path("tests").path(test);
            ObjectNode evaluation = effectiveDecision(scan, store, test, fingerprints.get(state), new LinkedHashSet<>());
            manualApplied |= evaluation.path("manualApplied").asBoolean();
            reviewReasons.addAll(reviewReasons(scan, store, evaluation));
            String status = evaluation.path("status").asText();
            failed |= "nonconform".equals(status);
            pending |= "pending".equals(status);
            applicable |= "conform".equals(status);
            ObjectNode stateRow = states.addObject().put("state", state).put("status", status);
            for (String field : List.of("basis", "prerequisite", "requiredTests", "sourceReviews", "deduction", "manualApplied", "evidence")) {
                if (evaluation.has(field)) stateRow.set(field, evaluation.path(field));
            }
            ObjectNode revisionRow = revisionData.addObject().put("state", state).put("fingerprint", fingerprints.get(state));
            revisionRow.set("review", review);
            revisionRow.set("dependencies", dependencyReviews(store, state, test, new LinkedHashSet<>()));
            if (evidence.isBlank()) {
                evidence = decision.path("evidence").asText();
                environment = decision.path("environment").asText(review.path("environment").asText());
            }
        }
        if (states.isEmpty()) {
            throw new IllegalArgumentException("rgaa.admin.error.pages");
        }
        String status = "inapplicable";
        if (failed) {
            status = "nonconform";
        } else if (pending) {
            status = "pending";
        } else if (applicable) {
            status = "conform";
        }
        String color = "secondary";
        if ("pending".equals(status)) {
            color = "warning";
        } else if ("nonconform".equals(status)) {
            color = "danger";
        } else if ("conform".equals(status)) {
            color = "success";
        }
        cell.put("status", status).put("color", color).put("revision", revision(revisionData))
                .put("evidence", evidence).put("environment", environment)
                .put("manualApplied", manualApplied).put("reviewReason", String.join("\n", reviewReasons));
        return cell;
    }

    private Set<String> reviewReasons(JsonNode scan, JsonNode store, JsonNode evaluation) {
        Set<String> reasons = new LinkedHashSet<>();
        if (evaluation.path("manualApplied").asBoolean()) {
            if (!evaluation.path("evidence").asText().isBlank()) {
                reasons.add(evaluation.path("evidence").asText());
            }
            for (JsonNode source : evaluation.path("sourceReviews")) {
                String test = source.asText();
                String criterion = test.substring(0, test.lastIndexOf('.'));
                String evidence = store.path("reviews").path(key(scan.path("state").asText(), criterion))
                        .path("tests").path(test).path("evidence").asText();
                if (!evidence.isBlank()) {
                    reasons.add(evidence);
                }
            }
        }
        return reasons;
    }

    public synchronized ObjectNode cell(String page, String test) throws IOException {
        return cell(page, test, false);
    }

    public synchronized ObjectNode cell(String page, String test, boolean auditOnly) throws IOException {
        JsonNode report = automaticReport();
        Map<String, String> fingerprints = new LinkedHashMap<>();
        for (JsonNode scan : report.path("scans")) {
            fingerprints.put(scan.path("state").asText(), fingerprint(scan));
        }
        String criterion = testCriterion(test);
        ObjectNode store = mapper.createObjectNode();
        if (!auditOnly) {
            store = readStore();
        }
        ObjectNode cell = matrixCell(report, store, page, test, criterion, fingerprints);
        for (JsonNode state : cell.path("states")) {
            if (!"pending".equals(state.path("status").asText())) continue;
            JsonNode assessment = testAssessment(scan(report, state.path("state").asText()), test);
            ArrayNode causes = mapper.createArrayNode();
            if (assessment.path("causes").isArray()) causes.addAll((ArrayNode) assessment.path("causes"));
            if (causes.isEmpty()) causes.add(cause("manual-reopened"));
            JsonNode review = store.path("reviews").path(key(state.path("state").asText(), criterion));
            JsonNode saved = review.path("tests").path(test);
            if (saved.isObject() && !reviewFingerprint(scan(report, state.path("state").asText()), test, saved,
                    fingerprints.get(state.path("state").asText())).equals(saved.path("fingerprint").asText(review.path("fingerprint").asText()))) causes.add(cause("review-stale"));
            ((ObjectNode) state).set("causes", causes);
        }
        ArrayNode diagnostics = cell.putArray("diagnostics");
        for (JsonNode finding : findings(report)) {
            boolean related = false;
            for (JsonNode tagged : finding.path("tests")) {
                related |= test.equals(tagged.asText());
            }
            if (finding.path("tests").isEmpty()) {
                for (JsonNode tagged : finding.path("criteria")) {
                    related |= criterion.equals(tagged.asText());
                }
            }
            if (related) {
                ObjectNode filtered = finding.deepCopy();
                ArrayNode states = filtered.putArray("states");
                for (JsonNode state : finding.path("states")) {
                    if (page.equals(scan(report, state.asText()).path("page").asText(pageGroup(scan(report, state.asText()))))) {
                        states.add(state);
                    }
                }
                if (!states.isEmpty()) {
                    diagnostics.add(filtered);
                }
            }
        }
        cell.put("readOnly", auditOnly);
        return cell;
    }

    public synchronized void saveCell(String page, String test, Map<String, String> values, String reviewer) throws IOException {
        String criterion = testCriterion(test);
        String status = values.getOrDefault("status", "pending");
        if (!List.of("pending", "conform", "nonconform", "inapplicable").contains(status)) {
            throw new IllegalArgumentException("rgaa.admin.error.status");
        }
        String evidence = values.getOrDefault("evidence", "").strip();
        String environment = values.getOrDefault("environment", "").strip();
        if (evidence.length() > 10000 || environment.length() > 2000) {
            throw new IllegalArgumentException("rgaa.admin.error.length");
        }
        if (!"pending".equals(status) && (evidence.isBlank() || environment.isBlank() || !"true".equals(values.get("confirmed")))) {
            throw new IllegalArgumentException("rgaa.admin.error.evidence");
        }
        Path file = storePath();
        Files.createDirectories(file.getParent());
        try (FileChannel channel = FileChannel.open(file.resolveSibling("reviews.lock"),
                StandardOpenOption.CREATE, StandardOpenOption.WRITE); FileLock lock = channel.lock()) {
            JsonNode report = automaticReport();
            ObjectNode store = readStore();
            ObjectNode current = cell(page, test);
            if (!current.path("revision").asText().equals(values.get("revision"))) {
                throw new IllegalArgumentException("rgaa.admin.error.conflict");
            }
            for (JsonNode state : current.path("states")) {
                JsonNode scan = scan(report, state.path("state").asText());
                String automatic = automaticStatus(scan, test);
                if (("nonconform".equals(automatic) && !List.of("pending", "nonconform").contains(status))
                        || ("inapplicable".equals(status) && !List.of("pending", "inapplicable").contains(automatic))) {
                    throw new IllegalArgumentException("rgaa.matrix.error.automatic");
                }
            }
            for (JsonNode state : current.path("states")) {
                JsonNode scan = scan(report, state.path("state").asText());
                String id = key(state.path("state").asText(), criterion);
                ObjectNode review = mapper.createObjectNode();
                if (store.path("reviews").has(id)) {
                    review = ((ObjectNode) store.path("reviews").path(id)).deepCopy();
                }
                if (!review.has("tests")) {
                    review.putObject("tests");
                }
                review.put("reviewer", reviewer).put("updatedAt", Instant.now().toString());
                ObjectNode decision = ((ObjectNode) review.path("tests")).putObject(test);
                String scope = reviewEvidenceScope(scan);
                decision.put("status", status).put("evidence", evidence).put("environment", environment)
                        .put("fingerprint", reviewEvidenceFingerprint(scan, test, scope))
                        .put("fingerprintScheme", "test-v2").put("fingerprintScope", scope);
                ((ObjectNode) store.path("reviews")).set(id, review);
            }
            writeStore(file, store);
        }
    }

    public synchronized ObjectNode exportReviews() throws IOException {
        return RgaaEarlCodec.encode(readStore(), "reviews");
    }

    public synchronized ObjectNode exportCorrection() throws IOException {
        return exportCorrection(Path.of(System.getProperty("rgaa.output", "target/rgaa-audit")).resolve("audit.json"));
    }

    public synchronized ObjectNode exportCorrectionCompact() throws IOException {
        return compactCorrection(exportCorrection());
    }

    ObjectNode compactCorrection(ObjectNode complete) {
        JsonNode source = complete.path("data");
        ObjectNode document = mapper.createObjectNode();
        document.set("@context", complete.path("@context"));
        document.put("@id", complete.path("@id").asText() + ":compact").put("@type", "app:Audit")
                .put("app:profileVersion", 1).put("app:kind", "correction-compact");
        ObjectNode data = document.putObject("data");
        for (String field : List.of("rgaaVersion", "date", "axeVersion", "auditId", "exportedAt", "language", "calculationRevision",
                "available", "sourceCodeIncluded", "sourceRoots", "axeConfiguration", "blockingViolations")) {
            if (source.has(field)) data.set(field, source.path(field));
        }
        data.put("completeAudit", false).put("sourceLayersOmitted", true);
        ArrayNode instructions = data.putArray("instructions");
        instructions.add(correctionText("rgaa.correction.compact.instruction"));
        for (int index : new int[]{1, 3, 5}) instructions.add(correctionText("rgaa.correction.instruction." + index));
        ObjectNode assessment = source.path("assessment").deepCopy();
        assessment.remove("criteria");
        data.set("assessment", assessment);
        ObjectNode diagnostics = data.putObject("diagnostics");
        ObjectNode causeDefinitions = data.putObject("causes");
        Map<String, String> causeIds = new LinkedHashMap<>();
        Map<String, ObjectNode> backlogTests = new LinkedHashMap<>();
        Map<String, ObjectNode> backlogOccurrences = new LinkedHashMap<>();
        ArrayNode backlog = data.putArray("reviewBacklog");
        Map<String, String> diagnosticIds = new LinkedHashMap<>();
        Map<String, Set<String>> diagnosticStates = new LinkedHashMap<>();
        Set<String> assertionIds = new LinkedHashSet<>();
        Set<String> selectedStates = new LinkedHashSet<>();
        Set<String> tests = new LinkedHashSet<>();
        int omitted = 0;
        for (String category : List.of("confirmedFailures", "toReview")) {
            ArrayNode tasks = data.putArray(category);
            for (JsonNode original : source.path(category)) {
                if ("toReview".equals(category) && original.path("needsLocalization").asBoolean()) {
                    omitted++;
                    String test = original.path("test").asText();
                    tests.add(test);
                    ObjectNode entry = backlogTests.get(test);
                    if (entry == null) {
                        entry = mapper.createObjectNode();
                        for (String field : List.of("test", "criterion", "title")) entry.set(field, original.path(field));
                        entry.putArray("occurrences");
                        backlog.add(entry);
                        backlogTests.put(test, entry);
                    }
                    for (JsonNode state : original.path("states")) {
                        ArrayNode reasons = compactCauseReferences(state.path("causes"), causeIds, causeDefinitions);
                        String key = test + ":" + original.path("page").asText() + ":" + reasons;
                        ObjectNode occurrence = backlogOccurrences.get(key);
                        if (occurrence == null) {
                            occurrence = entry.withArray("occurrences").addObject().put("page", original.path("page").asText());
                            occurrence.set("causes", reasons);
                            occurrence.putArray("states");
                            backlogOccurrences.put(key, occurrence);
                        }
                        occurrence.withArray("states").add(state.path("state"));
                    }
                    continue;
                }
                ObjectNode task = original.deepCopy();
                ArrayNode references = task.putArray("diagnostics");
                for (JsonNode finding : original.path("diagnostics")) {
                    ObjectNode diagnostic = finding.deepCopy();
                    diagnostic.remove(List.of("page", "states"));
                    String key = diagnostic.toString();
                    String id = diagnosticIds.get(key);
                    if (id == null) {
                        id = "d" + (diagnosticIds.size() + 1);
                        diagnosticIds.put(key, id);
                        diagnostics.set(id, diagnostic);
                    }
                    references.add(id);
                    Set<String> states = diagnosticStates.computeIfAbsent(id, ignored -> new LinkedHashSet<>());
                    for (JsonNode state : finding.path("states")) states.add(state.asText());
                }
                for (JsonNode state : task.path("states")) {
                    if (state.has("causes")) {
                        ((ObjectNode) state).set("causes", compactCauseReferences(state.path("causes"), causeIds, causeDefinitions));
                    }
                    assertionIds.add(state.path("assertion").asText());
                    selectedStates.add(state.path("state").asText());
                }
                tests.add(task.path("test").asText());
                tasks.add(task);
            }
        }
        data.put("omittedReviewTasks", omitted);
        ObjectNode states = data.putObject("states");
        for (JsonNode scan : source.path("scans")) {
            if (!selectedStates.contains(scan.path("state").asText())) continue;
            ObjectNode state = states.putObject(scan.path("state").asText());
            for (String field : List.of("page", "url", "viewportWidth")) {
                if (scan.has(field)) state.set(field, scan.path(field));
            }
        }
        ObjectNode reference = data.putObject("reference");
        for (JsonNode row : source.path("reference").path("tests")) {
            if (tests.contains(row.path("id").asText())) reference.set(row.path("id").asText(), row);
        }
        ObjectNode policies = data.putObject("policies");
        for (String test : tests) {
            JsonNode policy = source.path("catalog").path("automationPolicy").path("tests").path(test);
            if (!policy.isMissingNode()) policies.set(test, policy);
        }
        ObjectNode raw = data.putObject("rawEvidence");
        for (String field : List.of("availability", "explanation", "matching")) {
            if (source.path("rawEvidence").has(field)) raw.set(field, source.path("rawEvidence").path(field));
        }
        // Keep only targeted snippets, shared by all occurrences of the same diagnostic.
        for (Map.Entry<String, Set<String>> entry : diagnosticStates.entrySet()) {
            JsonNode diagnostic = diagnostics.path(entry.getKey());
            Set<JsonNode> snippets = new LinkedHashSet<>();
            for (String state : entry.getValue()) {
                JsonNode scan = source.path("rawEvidence").path("scans").path(state);
                for (String category : List.of("violations", "incomplete", "domEvidence")) {
                    for (JsonNode rule : scan.path(category)) {
                        if (!rule.path("id").equals(diagnostic.path("rule"))) continue;
                        for (JsonNode node : rule.path("nodes")) {
                            boolean matches = false;
                            for (JsonNode target : diagnostic.path("targets")) {
                                matches |= target.equals(node.path("target")) || target.asText().equals(node.path("target").toString());
                                if (node.path("target").size() == 1) matches |= target.equals(node.path("target").get(0));
                            }
                            if (!matches) continue;
                            ObjectNode snippet = mapper.createObjectNode();
                            for (String field : List.of("target", "html", "failureSummary", "parentHtml", "accessibleName", "controlName", "visibleLabel", "reason", "confidence")) {
                                if (node.has(field)) snippet.set(field, node.path(field));
                            }
                            if (node.has("reason")) snippet.put("explanation", correctionText("rgaa.reason." + node.path("reason").asText()));
                            if (!snippet.isEmpty()) snippets.add(snippet);
                        }
                    }
                }
            }
            if (!snippets.isEmpty()) ((ObjectNode) diagnostic).set("snippets", mapper.valueToTree(snippets));
        }
        ArrayNode graph = document.putArray("@graph");
        for (JsonNode assertion : complete.path("@graph")) {
            if ("effective".equals(assertion.path("app:layer").asText()) && assertionIds.contains(assertion.path("@id").asText())) {
                ObjectNode selected = assertion.deepCopy();
                selected.remove("dct:source");
                graph.add(selected);
            }
        }
        return document;
    }

    private ArrayNode compactCauseReferences(JsonNode causes, Map<String, String> ids, ObjectNode definitions) {
        ArrayNode references = mapper.createArrayNode();
        for (JsonNode reason : causes) {
            String key = reason.toString();
            String id = ids.get(key);
            if (id == null) {
                id = "c" + (ids.size() + 1);
                ids.put(key, id);
                definitions.set(id, reason);
            }
            references.add(id);
        }
        return references;
    }

    synchronized ObjectNode exportCorrection(Path rawFile) throws IOException {
        JsonNode report = automaticReport();
        ObjectNode store = readStore();
        ObjectNode export = mapper.createObjectNode();
        for (String field : List.of("date", "axeVersion", "userAgent", "pages", "auditId", "axeConfiguration", "blockingViolations")) {
            if (report.has(field)) export.set(field, report.path(field));
        }
        export.put("rgaaVersion", version).put("exportedAt", Instant.now().toString()).put("language", "fr")
                .put("available", !report.path("scans").isEmpty()).put("sourceCodeIncluded", false);
        export.put("calculationRevision", calculationRevision);
        export.putArray("sourceRoots").add("src/main/resources/templates").add("src/main/resources/static").add("src/main/java");
        ArrayNode instructions = export.putArray("instructions");
        for (int index = 1; index <= 5; index++) instructions.add(correctionText("rgaa.correction.instruction." + index));
        export.set("catalog", catalog);
        ObjectNode reference = reference();
        for (JsonNode row : reference.path("tests")) {
            ObjectNode item = (ObjectNode) row;
            item.put("testText", correctionText("rgaa.reference.test." + row.path("id").asText()));
            item.put("criterionText", correctionText("rgaa.reference.criterion." + row.path("criterion").asText()));
            for (String field : List.of("methods", "absenceSubjects")) {
                ArrayNode values = mapper.createArrayNode();
                for (JsonNode value : row.path(field)) values.add(correctionText(value.asText()));
                item.set(field, values);
            }
            item.put("manualExplanation", correctionText(item.path("manualKey").asText()));
            item.remove("manualKey");
            if (item.has("plannedKey")) {
                item.put("plannedExplanation", correctionText(item.path("plannedKey").asText()));
                item.remove("plannedKey");
            }
        }
        export.set("reference", reference);
        export.set("assessment", summary(report, store));
        export.set("manual", store);
        ObjectNode automatic = export.putObject("automatic").put("rgaaVersion", version);
        if (report.has("date")) automatic.set("date", report.path("date"));
        automatic.set("assessment", automaticAssessment(report));
        ArrayNode baselineScans = automatic.putArray("scans");
        ArrayNode scans = export.putArray("scans");
        Map<String, ObjectNode> tasks = new LinkedHashMap<>();
        Set<String> manuallyAssessed = new LinkedHashSet<>();
        for (JsonNode scan : report.path("scans")) {
            ObjectNode effectiveScan = scan.deepCopy();
            scans.add(effectiveScan);
            String state = scan.path("state").asText();
            String scanFingerprint = fingerprint(scan);
            ArrayNode decisions = effectiveScan.putArray("testAssessments");
            ArrayNode baseline = baselineScans.addObject().put("state", state).putArray("testAssessments");
            for (JsonNode criterion : catalog.path("criteria")) {
                String criterionId = criterion.path("id").asText();
                JsonNode review = store.path("reviews").path(key(state, criterionId));
                for (JsonNode id : criterion.path("tests")) {
                    String test = id.asText();
                    ObjectNode automated = testAssessment(scan, test).put("test", test);
                    baseline.add(automated);
                    JsonNode saved = review.path("tests").path(test);
                    ObjectNode decision = effectiveDecision(scan, store, test, scanFingerprint, new LinkedHashSet<>())
                            .put("test", test).put("reviewPresent", saved.isObject());
                    boolean applied = decision.path("manualApplied").asBoolean();
                    if (saved.isObject()) {
                        decision.put("reviewCurrent", reviewFingerprint(scan, test, saved, scanFingerprint)
                                .equals(saved.path("fingerprint").asText(review.path("fingerprint").asText())));
                    }
                    if (applied) manuallyAssessed.add(criterionId);
                    decisions.add(decision);
                    String status = decision.path("status").asText();
                    if (List.of("nonconform", "pending").contains(status)) {
                        String page = pageGroup(scan);
                        ObjectNode task = tasks.computeIfAbsent(page + ":" + test, ignored -> {
                            ObjectNode entry = mapper.createObjectNode().put("page", page).put("test", test).put("criterion", criterionId)
                                    .put("category", "review").put("title", correctionText("rgaa.reference.test." + test).split("\n", 2)[0]);
                            entry.putArray("states");
                            return entry;
                        });
                        if ("nonconform".equals(status)) task.put("category", "confirmedFailure");
                        ObjectNode occurrence = task.withArray("states").addObject().put("state", state).put("manualApplied", applied)
                                .put("assertion", RgaaEarlCodec.assertionId(export, "earl:automatic", state, test) + ":effective");
                        if ("pending".equals(status)) {
                            ArrayNode causes = occurrence.putArray("causes");
                            if (automated.path("causes").isArray()) causes.addAll((ArrayNode) automated.path("causes"));
                            if (applied) causes.add(cause("manual-reopened"));
                            if (saved.isObject() && !decision.path("reviewCurrent").asBoolean()) causes.add(cause("review-stale"));
                            if (causes.isEmpty()) causes.add(cause("proof-missing"));
                        }
                    }
                }
            }
        }
        for (JsonNode criterion : export.path("assessment").path("criteria")) {
            ((ObjectNode) criterion).put("manualApplied", manuallyAssessed.contains(criterion.path("id").asText()));
        }
        ArrayNode confirmed = export.putArray("confirmedFailures");
        ArrayNode review = export.putArray("toReview");
        ArrayNode findings = findings(report);
        export.set("findings", findings);
        for (ObjectNode task : tasks.values()) {
            ArrayNode diagnostics = task.putArray("diagnostics");
            JsonNode policy = catalog.path("automationPolicy").path("tests").path(task.path("test").asText());
            Set<String> states = new LinkedHashSet<>();
            for (JsonNode state : task.path("states")) states.add(state.path("state").asText());
            for (JsonNode finding : findings) {
                if (!task.path("page").asText().equals(finding.path("page").asText())) continue;
                boolean exact = false;
                for (JsonNode test : finding.path("tests")) exact |= test.asText().equals(task.path("test").asText());
                for (String field : List.of("observation", "failureObservation", "absenceObservation")) {
                    exact |= finding.path("rule").asText().equals(policy.path(field).asText());
                }
                boolean context = false;
                if (finding.path("tests").isEmpty()) {
                    for (JsonNode criterion : finding.path("criteria")) context |= criterion.asText().equals(task.path("criterion").asText());
                }
                if (!exact && !context) continue;
                ObjectNode diagnostic = finding.deepCopy();
                ArrayNode occurrences = diagnostic.putArray("states");
                for (JsonNode state : finding.path("states")) {
                    if (states.contains(state.asText())) occurrences.add(state);
                }
                if (!occurrences.isEmpty()) diagnostics.add(diagnostic.put("exactTest", exact));
            }
            boolean located = false;
            for (JsonNode diagnostic : diagnostics) {
                located |= diagnostic.path("exactTest").asBoolean() && !diagnostic.path("targets").isEmpty();
            }
            task.put("needsLocalization", !located);
            if ("confirmedFailure".equals(task.path("category").asText())) confirmed.add(task);
            else review.add(task);
        }
        export.set("rawEvidence", correctionRawEvidence(report, rawFile));
        return RgaaEarlCodec.encode(export, "correction");
    }

    private String correctionText(String key) {
        ResourceBundle messages = ResourceBundle.getBundle("i18n.messages", Locale.ROOT);
        if (messages.containsKey(key)) return messages.getString(key);
        return key;
    }

    private ObjectNode correctionRawEvidence(JsonNode report, Path file) {
        ObjectNode evidence = mapper.createObjectNode().put("availability", "missing");
        if (Files.isRegularFile(file) && !report.path("scans").isEmpty()) {
            try {
                JsonNode raw = mapper.readTree(file.toFile());
                if (raw == null || !raw.isObject()) throw new IOException("rgaa.admin.error.storage");
                boolean matches = "completed".equals(raw.path("status").asText())
                        && version.equals(raw.path("rgaaVersion").asText())
                        && !report.path("axeVersion").asText().isBlank()
                        && raw.path("scans").isArray() && raw.path("scans").size() == report.path("scans").size();
                if (report.has("auditId")) matches &= report.path("auditId").equals(raw.path("auditId"));
                Set<String> seen = new LinkedHashSet<>();
                ObjectNode results = mapper.createObjectNode();
                for (JsonNode scan : raw.path("scans")) {
                    String state = scan.path("state").asText();
                    JsonNode original = mapper.missingNode();
                    for (JsonNode candidate : report.path("scans")) {
                        if (state.equals(candidate.path("state").asText())) original = candidate;
                    }
                    matches &= !original.isMissingNode() && seen.add(state)
                            && report.path("axeVersion").asText().equals(scan.path("results").path("testEngine").path("version").asText())
                            && original.path("viewportWidth").equals(scan.path("viewportWidth"));
                    for (String field : List.of("contentHash", "uiHash", "applicationVersion")) {
                        matches &= !original.path(field).asText().isBlank() && original.path(field).equals(scan.path(field));
                    }
                    for (String field : List.of("observations", "automaticTests")) matches &= original.path(field).equals(scan.path(field));
                    results.set(state, scan.path("results"));
                }
                evidence.put("availability", "mismatch");
                if (matches) {
                    evidence.put("availability", "included").put("matching", "observation-fingerprints");
                    if (report.has("auditId")) evidence.put("matching", "audit-id-and-fingerprints");
                    evidence.set("scans", results);
                }
            } catch (IOException exception) {
                evidence.put("availability", "unreadable");
            }
        }
        evidence.put("explanation", correctionText("rgaa.correction.raw." + evidence.path("availability").asText()));
        return evidence;
    }

    private ObjectNode readStore() throws IOException {
        Path file = storePath();
        JsonNode document;
        if (Files.exists(file)) {
            document = mapper.readTree(file.toFile());
        } else {
            ClassPathResource resource = new ClassPathResource("accessibility/rgaa/" + version + "/reviews.json");
            if (!resource.exists()) {
                ObjectNode store = mapper.createObjectNode();
                store.put("formatVersion", 1);
                store.put("rgaaVersion", version);
                store.putObject("reviews");
                return store;
            }
            try (InputStream input = resource.getInputStream()) {
                document = mapper.readTree(input);
            }
        }
        JsonNode store = RgaaEarlCodec.decode(document, "reviews");
        if (store == null || !store.isObject() || store.path("formatVersion").asInt() != 1
                || !version.equals(store.path("rgaaVersion").asText()) || !store.path("reviews").isObject()
                || (store.has("components") && !store.path("components").isObject())) {
            throw new IOException("rgaa.admin.error.storage");
        }
        return (ObjectNode) store;
    }

    private Path storePath() {
        // Only the validated build version contributes to the path, never a request parameter.
        if (!version.matches("[0-9]+(?:\\.[0-9]+)*")) {
            throw new IllegalArgumentException("rgaa.admin.error.version");
        }
        return directory.resolve(version).resolve("reviews.json");
    }

    private void writeStore(Path file, ObjectNode store) throws IOException {
        Path temporary = Files.createTempFile(file.getParent(), "reviews-", ".tmp");
        try {
            mapper.writerWithDefaultPrettyPrinter().writeValue(temporary.toFile(), RgaaEarlCodec.encode(store, "reviews"));
            if (Files.exists(file)) {
                Files.copy(file, file.resolveSibling("reviews.json.bak"), StandardCopyOption.REPLACE_EXISTING);
            }
            try {
                Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private JsonNode criterion(String id) {
        for (JsonNode criterion : catalog.path("criteria")) {
            if (criterion.path("id").asText().equals(id)) {
                return criterion;
            }
        }
        throw new IllegalArgumentException("rgaa.admin.error.criterion");
    }

    private JsonNode scan(JsonNode report, String state) {
        for (JsonNode scan : report.path("scans")) {
            if (scan.path("state").asText().equals(state)) {
                return scan;
            }
        }
        return mapper.missingNode();
    }

    private String key(String state, String criterion) {
        return state + ":" + criterion;
    }

    private String revision(JsonNode node) {
        return DigestUtils.md5DigestAsHex(node.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    private String reviewFingerprint(JsonNode scan, String test, JsonNode saved, String legacyFingerprint) {
        if ("test-v2".equals(saved.path("fingerprintScheme").asText())) {
            return reviewEvidenceFingerprint(scan, test, saved.path("fingerprintScope").asText("observations-v1"));
        }
        if ("test-v1".equals(saved.path("fingerprintScheme").asText())) {
            return testFingerprint(scan, test);
        }
        return legacyFingerprint;
    }

    private String reviewEvidenceScope(JsonNode scan) {
        if ("semantic-v1".equals(scan.path("probes").path("testFingerprintScheme").asText())) {
            return "semantic-dom-v1";
        }
        return "observations-v1";
    }

    private String reviewEvidenceFingerprint(JsonNode scan, String test, String scope) {
        ObjectNode evidence = mapper.createObjectNode().put("test", test).put("state", scan.path("state").asText())
                .put("rgaaVersion", version).put("scope", scope);
        JsonNode policy = catalog.path("automationPolicy").path("tests").path(test);
        Set<String> observations = new java.util.TreeSet<>();
        for (String field : List.of("observation", "failureObservation", "absenceObservation")) {
            if (policy.hasNonNull(field)) observations.add(policy.path(field).asText());
        }
        for (JsonNode id : policy.path("reviewObservations")) observations.add(id.asText());
        if (policy.path("requiresExisting").hasNonNull("observation")) {
            observations.add(policy.path("requiresExisting").path("observation").asText());
        }
        ObjectNode measured = evidence.putObject("observations");
        for (String id : observations) {
            ObjectNode values = measured.putObject(id);
            for (JsonNode observation : scan.path("observations")) {
                if (!id.equals(observation.path("id").asText())) continue;
                // Select stable measurements, never localized explanations, CSS paths or examples.
                for (String field : List.of("complete", "observed", "suspect", "failureComplete")) {
                    if (observation.has(field)) values.set(field, observation.path(field));
                }
            }
        }
        JsonNode inventory = scan.path("probes").path("testInventory").path(test);
        if (!inventory.isMissingNode()) evidence.set("subjects", inventory);
        for (JsonNode check : policy.path("nativeChecks")) {
            String nativeCheck = check.asText();
            if (nativeCheck.contains("doctype")) evidence.set("doctype", scan.path("probes").path("doctypePresent"));
            if ("window-opening".equals(nativeCheck)) evidence.set("windows", scan.path("probes").path("windows"));
            if ("native-pointer-release".equals(nativeCheck)) evidence.set("pointerRelease", scan.path("probes").path("pointerRelease"));
        }
        if ("semantic-dom-v1".equals(scope)) {
            evidence.set("elements", scan.path("probes").path("testFingerprints").path(test));
            evidence.set("elementScheme", scan.path("probes").path("testFingerprintScheme"));
        }
        return revision(evidence);
    }

    private String testFingerprint(JsonNode scan, String test) {
        ObjectNode evidence = mapper.createObjectNode().put("test", test).put("state", scan.path("state").asText())
                .put("rgaaVersion", version);
        evidence.set("policy", catalog.path("automationPolicy").path("tests").path(test));
        evidence.set("assessment", testAssessment(scan, test));
        String scoped = scan.path("probes").path("testFingerprints").path(test).asText();
        if (!scoped.isBlank()) {
            evidence.put("elements", scoped);
        } else {
            // Older audits lack scoped DOM evidence. Keep a conservative content guard.
            evidence.set("contentHash", scan.path("contentHash"));
            evidence.set("uiHash", scan.path("uiHash"));
            evidence.set("observations", scan.path("observations"));
            evidence.set("inventory", scan.path("probes").path("inventory"));
        }
        evidence.set("viewportWidth", scan.path("viewportWidth"));
        evidence.set("accessibilityContrast", scan.path("accessibilityContrast"));
        return revision(evidence);
    }

    private String fingerprint(JsonNode scan) {
        // Includes version/build/content digest when produced by the current automaton.
        return revision(scan);
    }

    private boolean samePage(JsonNode left, JsonNode right) {
        return pageGroup(left).equals(pageGroup(right));
    }

    private String pageGroup(JsonNode scan) {
        return scan.path("state").asText().replaceFirst("-(desktop|mobile|narrow)$", "");
    }

    private void mergeSharedReview(ObjectNode store, JsonNode scan, String criterion, ObjectNode incoming) {
        ObjectNode reviews = (ObjectNode) store.path("reviews");
        String key = key(scan.path("state").asText(), criterion);
        JsonNode existing = reviews.path(key);
        // Existing decisions, drafts and evidence are never silently replaced by a bulk action.
        if (!existing.isMissingNode()) {
            if (!existing.path("environment").asText().isBlank()) {
                return;
            }
            for (JsonNode test : existing.path("tests")) {
                if (!"pending".equals(test.path("status").asText("pending")) || !test.path("evidence").asText().isBlank()) {
                    return;
                }
            }
        }
        ObjectNode shared = incoming.deepCopy();
        shared.put("fingerprint", fingerprint(scan));
        reviews.set(key, shared);
    }

    private String latestReviewDate(JsonNode store) {
        Instant latest = Instant.EPOCH;
        for (JsonNode review : store.path("reviews")) {
            try {
                Instant updated = Instant.parse(review.path("updatedAt").asText());
                if (updated.isAfter(latest)) {
                    latest = updated;
                }
            } catch (DateTimeParseException ignored) {
                // Legacy reviews without a usable timestamp cannot establish a date.
            }
        }
        if (latest.equals(Instant.EPOCH)) {
            return "";
        }
        return latest.toString();
    }

    private String displayAuditDate(String date) {
        try {
            return DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm").withZone(ZoneId.systemDefault())
                    .format(Instant.parse(date));
        } catch (DateTimeParseException exception) {
            // Older reports contain only a date; do not invent an audit time.
            return date;
        }
    }

    private ObjectNode summary(JsonNode report, JsonNode store) {
        ObjectNode result = mapper.createObjectNode();
        result.put("calculationRevision", calculationRevision);
        result.put("automaticAuditDate", report.path("finishedAt").asText(report.path("date").asText()));
        result.put("manualAuditDate", latestReviewDate(store));
        result.put("automaticAuditDateLabel", displayAuditDate(result.path("automaticAuditDate").asText()));
        result.put("manualAuditDateLabel", displayAuditDate(result.path("manualAuditDate").asText()));
        Map<String, String> fingerprints = new LinkedHashMap<>();
        for (JsonNode scan : report.path("scans")) {
            fingerprints.put(scan.path("state").asText(), fingerprint(scan));
        }
        int pending = 0;
        int conform = 0;
        int nonconform = 0;
        int inapplicable = 0;
        ArrayNode grid = result.putArray("criteria");
        int totalRemaining = 0;
        int totalStateRemaining = 0;
        int totalUnresolved = 0;
        int totalStateUnresolved = 0;
        for (JsonNode criterion : catalog.path("criteria")) {
            String id = criterion.path("id").asText();
            boolean incomplete = report.path("scans").isEmpty();
            boolean failed = false;
            boolean applicable = false;
            boolean automaticFailure = false;
            int remaining = 0;
            int unresolved = 0;
            Set<String> decisions = new LinkedHashSet<>();
            Set<String> okTests = new LinkedHashSet<>();
            Set<String> reviewReasons = new LinkedHashSet<>();
            boolean manualApplied = false;
            if (!report.path("scans").isEmpty()) {
                for (JsonNode test : criterion.path("tests")) {
                    okTests.add(test.asText());
                }
            }
            ArrayNode stateRows = mapper.createArrayNode();
            for (JsonNode scan : report.path("scans")) {
                boolean stateFailed = false;
                int statePending = 0;
                for (JsonNode test : criterion.path("tests")) {
                    ObjectNode evaluation = effectiveDecision(scan, store, test.asText(),
                            fingerprints.get(scan.path("state").asText()), new LinkedHashSet<>());
                    manualApplied |= evaluation.path("manualApplied").asBoolean();
                    reviewReasons.addAll(reviewReasons(scan, store, evaluation));
                    String status = evaluation.path("status").asText();
                    if (!"conform".equals(status) && !"inapplicable".equals(status)) {
                        okTests.remove(test.asText());
                    }
                    if ("pending".equals(status)) {
                        incomplete = true;
                        statePending++;
                        decisions.add(decisionKey(scan, test.asText()));
                    } else if ("nonconform".equals(status)) {
                        failed = true;
                        stateFailed = true;
                        applicable = true;
                    } else if ("conform".equals(status)) {
                        applicable = true;
                    } else if (!"inapplicable".equals(status)) {
                        incomplete = true;
                        statePending++;
                    }
                }
                for (JsonNode signal : scan.path("criterionSignals")) {
                    if (id.equals(signal.path("criterion").asText())
                            && "violations".equals(signal.path("category").asText())) {
                        automaticFailure = true;
                        stateFailed = true;
                    }
                }
                if (!stateFailed && statePending > 0) {
                    remaining += statePending;
                }
                unresolved += statePending;
                stateRows.addObject().put("state", scan.path("state").asText())
                        .put("pending", statePending).put("failed", stateFailed);
            }
            // A manual success or N/A must never hide a current automatic violation.
            if (automaticFailure) {
                failed = true;
            }
            String status = "pending";
            if (failed) {
                status = "nonconform";
                nonconform++;
            } else if (incomplete) {
                pending++;
            } else if (applicable) {
                status = "conform";
                conform++;
            } else {
                status = "inapplicable";
                inapplicable++;
            }
            ObjectNode row = grid.addObject().put("id", id).put("status", status)
                    .put("okTests", okTests.size()).put("testCount", criterion.path("tests").size())
                    .put("remainingTests", decisions.size()).put("remainingStateTests", remaining);
            row.put("manualApplied", manualApplied).put("reviewReason", String.join("\n", reviewReasons));
            row.put("unresolvedTests", decisions.size()).put("unresolvedStateTests", unresolved);
            totalUnresolved += decisions.size();
            totalStateUnresolved += unresolved;
            row.set("states", stateRows);
            String preferredState = "";
            for (JsonNode state : stateRows) {
                if (preferredState.isEmpty() && state.path("pending").asInt() > 0) {
                    preferredState = state.path("state").asText();
                }
                if (state.path("failed").asBoolean()) {
                    preferredState = state.path("state").asText();
                    break;
                }
            }
            if (preferredState.isEmpty() && !stateRows.isEmpty()) {
                preferredState = stateRows.get(0).path("state").asText();
            }
            row.put("preferredState", preferredState);
            if (failed) {
                row.put("remainingTests", 0);
                row.put("remainingStateTests", 0);
            }
            if (!failed) {
                totalRemaining += decisions.size();
                totalStateRemaining += remaining;
            }
        }
        result.put("pending", pending);
        result.put("total", catalog.path("criteria").size());
        result.put("scanCount", report.path("scans").size());
        result.put("remainingTests", totalRemaining);
        result.put("remainingStateTests", totalStateRemaining);
        result.put("unresolvedTests", totalUnresolved).put("unresolvedStateTests", totalStateUnresolved);
        result.put("conform", conform);
        result.put("nonconform", nonconform);
        result.put("inapplicable", inapplicable);
        result.put("available", pending == 0 && conform + nonconform > 0);
        int applicableCriteria = conform + nonconform + pending;
        if (!report.path("scans").isEmpty() && applicableCriteria > 0) {
            // Unresolved criteria remain distinct, but cannot contribute to the numerator.
            result.put("percent", BigDecimal.valueOf(conform * 100L)
                    .divide(BigDecimal.valueOf(applicableCriteria), 1, RoundingMode.HALF_UP));
        }
        return result;
    }

    private String decisionKey(JsonNode scan, String test) {
        JsonNode policy = catalog.path("automationPolicy").path("tests").path(test);
        String signature = scan.path("probes").path("reviewHashes").path(test).asText();
        if (policy.path("shareFormats").asBoolean() && !signature.isBlank()
                && scan.path("probes").path("inventory").path("complete").asBoolean()) {
            return pageGroup(scan) + ":" + test + ":" + signature;
        }
        return scan.path("state").asText() + ":" + test;
    }

    private String automaticStatus(JsonNode scan, String test) {
        return testAssessment(scan, test).path("status").asText();
    }

    /** Tags identify a test; only an explicit reviewed policy can establish complete success. */
    public ObjectNode testAssessment(JsonNode scan, String test) {
        ObjectNode result = evaluateTest(scan, test);
        JsonNode policy = catalog.path("automationPolicy").path("tests").path(test);
        if (policy.path("pragmatic").asBoolean() && result.hasNonNull("observation") && (policy.path("observation").equals(result.path("observation"))
                || policy.path("failureObservation").equals(result.path("observation")))
                && !"pending".equals(result.path("status").asText())) {
            result.put("deduction", "pragmatic");
            result.put("deductionKey", "rgaa.rules.calculation.pragmatic");
            if ("conform".equals(result.path("status").asText())) result.put("coverage", "partial");
        }
        if ("pending".equals(result.path("status").asText())) {
            result.set("causes", pendingCauses(scan, test));
        }
        return result;
    }

    private ObjectNode cause(String code) {
        return mapper.createObjectNode().put("code", code).put("messageKey", "rgaa.cause." + code)
                .put("message", correctionText("rgaa.cause." + code));
    }

    private ArrayNode pendingCauses(JsonNode scan, String test) {
        ArrayNode causes = mapper.createArrayNode();
        JsonNode policy = catalog.path("automationPolicy").path("tests").path(test);
        Set<String> expected = new LinkedHashSet<>();
        for (String field : List.of("observation", "failureObservation", "absenceObservation")) {
            if (policy.hasNonNull(field)) expected.add(policy.path(field).asText());
        }
        for (JsonNode id : policy.path("reviewObservations")) expected.add(id.asText());
        for (JsonNode stored : scan.path("testAssessments")) {
            if (test.equals(stored.path("test").asText()) && !stored.path("status").asText().isBlank()
                    && !"pending".equals(stored.path("status").asText())) {
                causes.add(cause("historical-recheck").put("previousStatus", stored.path("status").asText()));
            }
        }
        for (String id : expected) {
            JsonNode found = mapper.missingNode();
            for (JsonNode observation : scan.path("observations")) {
                if (id.equals(observation.path("id").asText())) found = observation;
            }
            if (found.isMissingNode()) {
                causes.add(cause("missing-observation").put("rule", id));
            } else {
                String code = "observation-incomplete";
                if (found.path("observed").asInt() > 0) code = "elements-to-review";
                ObjectNode reason = cause(code).put("rule", id);
                for (String field : List.of("observed", "suspect", "complete")) {
                    if (found.has(field)) reason.set(field, found.path(field));
                }
                JsonNode targets = found.path("candidates");
                if (!targets.isArray() || targets.isEmpty()) targets = found.path("targets");
                if (targets.isArray() && !targets.isEmpty()) reason.set("targets", targets);
                causes.add(reason);
            }
        }
        for (JsonNode signal : scan.path("criterionSignals")) {
            for (JsonNode tagged : signal.path("tests")) {
                if (test.equals(tagged.asText())) {
                    ObjectNode reason = cause("axe-partial").put("rule", signal.path("rule").asText())
                            .put("outcome", signal.path("category").asText());
                    for (JsonNode diagnostic : scan.path("incomplete")) {
                        if (diagnostic.path("id").equals(signal.path("rule")) && diagnostic.path("targets").isArray()) {
                            reason.set("targets", diagnostic.path("targets"));
                        }
                    }
                    causes.add(reason);
                }
            }
        }
        for (JsonNode nativeTest : scan.path("automaticTests")) {
            if (test.equals(nativeTest.path("test").asText()) && "pending".equals(nativeTest.path("status").asText())) {
                String code = nativeTest.path("reason").asText("native-incomplete");
                if (!Set.of("skip-no-link", "skip-no-target", "skip-focus-blocked", "skip-hidden", "skip-activation-failed").contains(code)) code = "native-incomplete";
                causes.add(cause(code).put("rule", nativeTest.path("check").asText()));
            }
        }
        boolean requiresInventory = policy.has("selector") || policy.has("inventory") || policy.has("absence") || policy.has("completeRules");
        if (requiresInventory && !scan.path("probes").path("inventory").path("complete").asBoolean()) {
            causes.add(cause("inventory-incomplete"));
        }
        if (policy.has("selector")) {
            JsonNode count = scan.path("probes").path("testInventory").path(test);
            ObjectNode reason = cause("inventory-missing").put("selector", policy.path("selector").asText());
            if (count.isIntegralNumber()) reason = cause("inventory-present").put("selector", policy.path("selector").asText()).set("observed", count);
            causes.add(reason);
        }
        if (!policy.has("observation") && !policy.has("completeRules") && policy.path("nativeChecks").isEmpty()) {
            causes.add(cause("manual-decision"));
        }
        if (causes.isEmpty()) causes.add(cause("proof-missing"));
        return causes;
    }

    private ObjectNode evaluateTest(JsonNode scan, String test) {
        return evaluateTest(scan, test, new LinkedHashSet<>());
    }

    private ObjectNode evaluateTest(JsonNode scan, String test, Set<String> visiting) {
        if (!visiting.add(test)) return mapper.createObjectNode().put("status", "pending").put("coverage", "none");
        try {
            ObjectNode result = evaluateDirectTest(scan, test);
            if (!"pending".equals(result.path("status").asText())) return result;
            JsonNode policy = catalog.path("automationPolicy").path("tests").path(test);
            String prerequisite = policy.path("requiresExisting").path("observation").asText();
            for (JsonNode observation : scan.path("observations")) {
                if (!prerequisite.isBlank() && prerequisite.equals(observation.path("id").asText())
                        && observation.path("observed").isIntegralNumber() && observation.path("suspect").isIntegralNumber()
                        && observation.path("observed").asInt() >= 0
                        && observation.path("observed").equals(observation.path("suspect"))
                        && (observation.path("complete").asBoolean()
                        || scan.path("probes").path("inventory").path("complete").asBoolean()
                        || "document".equals(policy.path("requiresExisting").path("scope").asText()))) {
                    return mapper.createObjectNode().put("status", "inapplicable").put("coverage", "absence")
                            .put("basis", "prerequisite").put("prerequisite", prerequisite);
                }
            }
            if (policy.path("requires").isArray() && !policy.path("requires").isEmpty()) {
                boolean absent = true;
                for (JsonNode parent : policy.path("requires")) {
                    ObjectNode decision = evaluateTest(scan, parent.asText(), visiting);
                    JsonNode parentPolicy = catalog.path("automationPolicy").path("tests").path(parent.asText());
                    if (!"inapplicable".equals(decision.path("status").asText()) || "legacy".equals(decision.path("basis").asText())
                            || (parentPolicy.path("pragmatic").asBoolean() && decision.has("observation"))) {
                        absent = false;
                        break;
                    }
                }
                if (absent) {
                    ObjectNode decision = mapper.createObjectNode().put("status", "inapplicable").put("coverage", "absence").put("basis", "dependency");
                    decision.set("requiredTests", policy.path("requires"));
                    return decision;
                }
            }
            // Old conclusion-only files remain readable; observations always take precedence over cached decisions.
            if (!scan.has("observations") && !scan.has("criterionSignals") && !scan.has("automaticTests")
                    && !scan.path("probes").path("inventory").isObject()) {
                for (JsonNode stored : scan.path("testAssessments")) {
                    if (test.equals(stored.path("test").asText())) return ((ObjectNode) stored).deepCopy().put("basis", "legacy");
                }
            }
            return result;
        } finally {
            visiting.remove(test);
        }
    }

    private ObjectNode evaluateDirectTest(JsonNode scan, String test) {
        JsonNode policy = catalog.path("automationPolicy").path("tests").path(test);
        boolean absent = absentTestSubjects(scan, test, policy);
        ObjectNode result = mapper.createObjectNode().put("status", "pending").put("coverage", "none");
        ArrayNode rules = result.putArray("rules");
        Map<String, String> outcomes = new LinkedHashMap<>();
        for (JsonNode signal : scan.path("criterionSignals")) {
            for (JsonNode tagged : signal.path("tests")) {
                if (test.equals(tagged.asText())) {
                    String category = signal.path("category").asText();
                    outcomes.put(signal.path("rule").asText(), category);
                    rules.add(signal.path("rule").asText());
                    if ("violations".equals(category)) {
                        return result.put("status", "nonconform").put("coverage", "failure");
                    }
                }
            }
        }
        for (JsonNode nativeTest : scan.path("automaticTests")) {
            if (test.equals(nativeTest.path("test").asText()) && "nonconform".equals(nativeTest.path("status").asText())) {
                return result.put("status", "nonconform").put("coverage", "complete");
            }
        }
        ObjectNode observed = observationAssessment(scan, policy);
        if (!"pending".equals(observed.path("status").asText())) observed.remove("reviewRequired");
        if ("nonconform".equals(observed.path("status").asText())) {
            return observed;
        }
        for (JsonNode nativeTest : scan.path("automaticTests")) {
            if (test.equals(nativeTest.path("test").asText())
                    && List.of("conform", "nonconform", "inapplicable").contains(nativeTest.path("status").asText())) {
                return result.put("status", nativeTest.path("status").asText()).put("coverage", "complete");
            }
        }
        if (absent) {
            return result.put("status", "inapplicable").put("coverage", "absence");
        }
        if (!"pending".equals(observed.path("status").asText())) {
            return observed;
        }
        if (observed.path("reviewRequired").asBoolean()) {
            result.setAll(observed);
        }
        JsonNode inventory = scan.path("probes").path("inventory");
        if (inventory.path("complete").asBoolean()) {
            boolean complete = policy.path("completeRules").isArray() && !policy.path("completeRules").isEmpty();
            boolean passed = false;
            for (JsonNode rule : policy.path("completeRules")) {
                String outcome = outcomes.get(rule.asText());
                if (!"passes".equals(outcome) && !"inapplicable".equals(outcome)) {
                    complete = false;
                }
                if ("passes".equals(outcome)) {
                    passed = true;
                }
            }
            if (policy.has("zeroGuard") && (!inventory.path(policy.path("zeroGuard").asText()).isIntegralNumber()
                    || inventory.path(policy.path("zeroGuard").asText()).asInt() != 0)) {
                complete = false;
            }
            if (complete && passed) {
                return result.put("status", "conform").put("coverage", "complete");
            }
        }
        if (!outcomes.isEmpty()) {
            result.put("coverage", "partial");
        }
        return result;
    }

    /** Every referenced measurement must explicitly be zero in a complete inventory. */
    private boolean absentTestSubjects(JsonNode scan, String test, JsonNode policy) {
        if (!scan.path("probes").path("inventory").path("complete").asBoolean()) {
            return false;
        }
        JsonNode count = mapper.missingNode();
        if (policy.has("selector")) {
            count = scan.path("probes").path("testInventory").path(test);
        } else if (policy.has("inventory")) {
            count = scan.path("probes").path("inventory").path(policy.path("inventory").asText());
        }
        if (count.isIntegralNumber() && count.bigIntegerValue().signum() == 0) {
            return true;
        }
        boolean measured = false;
        for (String source : List.of("testInventory", "inventory")) {
            JsonNode references = policy.path("absence").path(source);
            if (references.isMissingNode()) {
                continue;
            }
            if (!references.isArray() || references.isEmpty()) {
                return false;
            }
            for (JsonNode reference : references) {
                JsonNode measurement = scan.path("probes").path(source).path(reference.asText());
                if (!reference.isTextual() || !measurement.isIntegralNumber() || measurement.bigIntegerValue().signum() != 0) {
                    return false;
                }
                measured = true;
            }
        }
        return measured;
    }

    private ObjectNode observationAssessment(JsonNode scan, JsonNode policy) {
        ObjectNode result = mapper.createObjectNode().put("status", "pending").put("coverage", "none");
        for (JsonNode observation : scan.path("observations")) {
            String id = observation.path("id").asText();
            for (JsonNode review : policy.path("reviewObservations")) {
                if (id.equals(review.asText()) && observation.path("observed").isIntegralNumber()
                        && observation.path("observed").asInt() > 0) {
                    result.put("reviewRequired", true);
                    result.withArray("reviewObservations").add(id);
                }
            }
            boolean mapped = id.equals(policy.path("observation").asText());
            boolean partial = "partial".equals(policy.path("observationCoverage").asText());
            boolean full = mapped && observation.path("complete").asBoolean() && !partial;
            boolean failure = id.equals(policy.path("failureObservation").asText())
                    || (mapped && observation.path("failureComplete").asBoolean());
            boolean absence = id.equals(policy.path("absenceObservation").asText())
                    && (!policy.path("absenceRequiresComplete").asBoolean() || observation.path("complete").asBoolean());
            absence |= partial && mapped && observation.path("complete").asBoolean();
            JsonNode count = observation.path("observed");
            JsonNode suspect = observation.path("suspect");
            if (id.isBlank() || (!full && !failure && !absence) || !count.isIntegralNumber() || !suspect.isIntegralNumber()
                    || count.asInt() < 0 || suspect.asInt() < 0 || suspect.asInt() > count.asInt()) {
                continue;
            }
            result.put("observation", id);
            if ((full || failure) && suspect.asInt() > 0 && (!policy.path("suspectRequiresReview").asBoolean()
                    || observation.path("failureComplete").asBoolean())) {
                return result.put("status", "nonconform").put("coverage", "failure");
            }
            if (full && suspect.asInt() > 0) {
                return result.put("coverage", "partial").put("reviewRequired", true);
            }
            if (scan.path("probes").path("inventory").path("complete").asBoolean()
                    || (policy.path("pragmatic").asBoolean() && full)) {
                if ((full || absence) && count.asInt() == 0) {
                    if (full && "conform".equals(policy.path("emptyStatus").asText())) {
                        return result.put("status", "conform").put("coverage", "complete");
                    }
                    return result.put("status", "inapplicable").put("coverage", "absence");
                }
                if (full) {
                    return result.put("status", "conform").put("coverage", "complete");
                }
            }
        }
        return result;
    }

    /** Read-only diagnostics grouped by selector and rule. */
    private ArrayNode components(JsonNode report, String criterionId) {
        Map<String, ObjectNode> groups = new LinkedHashMap<>();
        for (JsonNode finding : findings(report)) {
            for (JsonNode criterion : finding.path("criteria")) {
                if (criterionId != null && !criterionId.equals(criterion.asText())) {
                    continue;
                }
                for (JsonNode target : finding.path("targets")) {
                    String selector = target.asText();
                    if (selector.isBlank()) {
                        continue;
                    }
                    ObjectNode identity = mapper.createObjectNode().put("criterion", criterion.asText())
                            .put("rule", finding.path("rule").asText()).put("source", finding.path("source").asText())
                            .put("target", selector).put("category", finding.path("category").asText());
                    // Structural positions alone do not identify a component across different pages.
                    if (!selector.startsWith("#es-")) {
                        identity.put("page", finding.path("page").asText());
                    }
                    String id = revision(identity);
                    ObjectNode group = groups.get(id);
                    if (group == null) {
                        group = identity.deepCopy().put("id", id);
                        String kind = "element";
                        if (selector.contains("svg")) {
                            kind = "svg";
                        } else if (selector.contains("canvas")) {
                            kind = "canvas";
                        } else if (selector.contains("img")) {
                            kind = "image";
                        }
                        group.put("kind", kind);
                        group.set("tests", finding.path("tests").deepCopy());
                        group.putArray("occurrences");
                        groups.put(id, group);
                    }
                    ArrayNode occurrences = (ArrayNode) group.path("occurrences");
                    for (JsonNode state : finding.path("states")) {
                        ObjectNode occurrence = mapper.createObjectNode().put("state", state.asText())
                                .put("page", finding.path("page").asText());
                        boolean present = false;
                        for (JsonNode existing : occurrences) {
                            if (existing.equals(occurrence)) {
                                present = true;
                                break;
                            }
                        }
                        if (!present) {
                            occurrences.add(occurrence);
                        }
                    }
                }
            }
        }
        return mapper.valueToTree(groups.values());
    }

    /** No HTML, field values, user text or URLs are exposed in these actionable diagnostics. */
    public ArrayNode findings(JsonNode report) {
        Map<String, ObjectNode> groups = new LinkedHashMap<>();
        for (JsonNode scan : report.path("scans")) {
            for (String category : List.of("violations", "incomplete")) {
                ArrayNode signals = mapper.createArrayNode();
                if (scan.path(category).isArray()) signals.addAll((ArrayNode) scan.path(category));
                for (JsonNode observation : scan.path("observations")) {
                    if (observation.path("observed").asInt() <= 0) continue;
                    ObjectNode measured = mapper.createObjectNode();
                    measured.putArray("observations").add(observation);
                    measured.set("probes", scan.path("probes"));
                    ObjectNode review = mapper.createObjectNode().put("id", observation.path("id").asText())
                            .put("source", "dom").put("elementCount", observation.path("suspect").asInt());
                    if ("incomplete".equals(category)) {
                        review.put("reviewOnly", true).put("elementCount", observation.path("observed").asInt());
                    }
                    ArrayNode tests = review.putArray("tests");
                    Set<String> criteria = new LinkedHashSet<>();
                    Iterator<Map.Entry<String, JsonNode>> policies = catalog.path("automationPolicy").path("tests").fields();
                    while (policies.hasNext()) {
                        Map.Entry<String, JsonNode> policy = policies.next();
                        boolean mapped = observation.path("id").equals(policy.getValue().path("observation"))
                                || observation.path("id").equals(policy.getValue().path("failureObservation"));
                        boolean include = false;
                        if (mapped) {
                            String status = observationAssessment(measured, policy.getValue()).path("status").asText();
                            include = ("violations".equals(category) && "nonconform".equals(status))
                                    || ("incomplete".equals(category) && "pending".equals(status));
                        }
                        if ("incomplete".equals(category)) {
                            for (JsonNode id : policy.getValue().path("reviewObservations")) {
                                if (id.equals(observation.path("id"))) include = true;
                            }
                        }
                        if (include) {
                            tests.add(policy.getKey());
                            criteria.add(policy.getKey().substring(0, policy.getKey().lastIndexOf('.')));
                        }
                    }
                    if (tests.isEmpty()) continue;
                    review.set("rgaaCriteria", mapper.valueToTree(criteria));
                    review.set("targets", observation.path("targets"));
                    if ("incomplete".equals(category) && observation.path("candidates").isArray()) review.set("targets", observation.path("candidates"));
                    signals.add(review);
                }
                for (JsonNode rule : signals) {
                    String key = pageGroup(scan) + ":" + category + ":" + rule.path("source").asText("axe") + ":" + rule.path("id").asText()
                            + ":" + rule.path("targets").toString() + ":" + rule.path("elementCount").asInt()
                            + ":" + rule.path("interaction").asText();
                    if (!rule.path("targets").isArray() || rule.path("targets").isEmpty()) {
                        key += ":" + scan.path("state").asText();
                    }
                    ObjectNode finding = groups.get(key);
                    if (finding == null) {
                        finding = mapper.createObjectNode().put("page", pageGroup(scan)).put("category", category)
                                .put("rule", rule.path("id").asText()).put("source", rule.path("source").asText("axe"))
                                .put("elementCount", rule.path("elementCount").asInt());
                        if (rule.path("reviewOnly").asBoolean()) finding.put("reviewOnly", true);
                        if (rule.hasNonNull("interaction")) finding.set("interaction", rule.path("interaction"));
                        Set<String> criteria = new LinkedHashSet<>();
                        Set<String> tests = new LinkedHashSet<>();
                        for (JsonNode criterion : rule.path("rgaaCriteria")) {
                            criteria.add(criterion.asText());
                        }
                        for (JsonNode test : rule.path("tests")) {
                            tests.add(test.asText());
                        }
                        for (JsonNode signal : scan.path("criterionSignals")) {
                            if (rule.path("id").asText().equals(signal.path("rule").asText())) {
                                criteria.add(signal.path("criterion").asText());
                                for (JsonNode test : signal.path("tests")) {
                                    tests.add(test.asText());
                                }
                            }
                        }
                        finding.set("criteria", mapper.valueToTree(criteria));
                        finding.set("tests", mapper.valueToTree(tests));
                        finding.putArray("targets");
                        if (rule.path("targets").isArray()) {
                            finding.set("targets", rule.path("targets"));
                        }
                        finding.putArray("states");
                        groups.put(key, finding);
                    }
                    ((ArrayNode) finding.path("states")).add(scan.path("state").asText());
                }
            }
        }
        return mapper.valueToTree(groups.values());
    }

}
