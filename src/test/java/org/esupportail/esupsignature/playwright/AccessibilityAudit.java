package org.esupportail.esupsignature.playwright;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.esupportail.esupsignature.service.utils.RgaaEarlCodec;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Response;
import org.springframework.core.io.ClassPathResource;
import org.esupportail.esupsignature.service.utils.RgaaAuditService;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Arrays;
import java.util.regex.Matcher;
import java.time.Instant;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.ResourceBundle;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Automated WCAG checks supporting, but not replacing, a RGAA audit. */
public class AccessibilityAudit {

    private static final ResourceBundle MESSAGES = ResourceBundle.getBundle("accessibility.rgaa.messages", Locale.ROOT);
    private final ObjectMapper mapper = new ObjectMapper();
    private final ObjectNode report = mapper.createObjectNode();
    private final ArrayNode scans = report.putArray("scans");
    private final Path directory;
    private final String axeSource;
    private final String axeLocale;
    private final String rgaaTag;
    private final ObjectNode axeConfiguration;
    private final String uiHash;
    private Response documentResponse;

    public AccessibilityAudit(Page page) throws IOException {
        directory = Path.of(System.getProperty("rgaa.output", "target/rgaa-audit"));
        Files.createDirectories(directory);
        String axeDirectory = "static/vendor/axe-core/";
        axeSource = new ClassPathResource(axeDirectory + "axe.min.js")
                .getContentAsString(StandardCharsets.UTF_8);
        axeLocale = new ClassPathResource(axeDirectory + "locales/fr.json")
                .getContentAsString(StandardCharsets.UTF_8);
        rgaaTag = AccessibilityAuditMetrics.buildProperty("rgaa.axe.tag");
        String configFile = System.getProperty("rgaa.axe.config", "").trim();
        Path configPath = null;
        if (!configFile.isEmpty()) configPath = Path.of(configFile);
        axeConfiguration = axeConfiguration(rgaaTag, configPath);
        AccessibilityAuditProbes.trackWindows(page);
        uiHash = uiHash();
        report.put("rgaaVersion", AccessibilityAuditMetrics.buildProperty("rgaa.version"));
        report.put("rgaaTag", rgaaTag);
        report.set("axeConfiguration", axeConfiguration);
        report.put("auditId", java.util.UUID.randomUUID().toString());
        report.put("startedAt", Instant.now().toString());
        report.put("scope", message("scope"));
        report.put("limitations", message("limitations"));
        report.put("status", "in-progress");
        writeReport();
        page.onResponse(response -> {
            if (response.request().isNavigationRequest() && response.frame().equals(page.mainFrame())
                    && response.status() == 200 && response.headers().getOrDefault("content-type", "").contains("text/html")) {
                documentResponse = response;
            }
        });
    }

    public static String message(String key) {
        return MESSAGES.getString(key);
    }

    static ObjectNode axeConfiguration(String tag, Path file) throws IOException {
        ObjectMapper mapper = new ObjectMapper();
        ObjectNode config = mapper.createObjectNode();
        config.putObject("runOnly").put("type", "tag").putArray("values").add(tag);
        config.putObject("rules");
        config.putArray("exclude");
        config.putArray("blockingImpacts").add("serious").add("critical");
        if (file != null) {
            JsonNode supplied = mapper.readTree(file.toFile());
            if (supplied == null || !supplied.isObject()) throw new IllegalArgumentException(message("axe.config.invalid"));
            java.util.Iterator<String> fields = supplied.fieldNames();
            while (fields.hasNext()) {
                String field = fields.next();
                if (!config.has(field)) throw new IllegalArgumentException(message("axe.config.invalid"));
                config.set(field, supplied.path(field));
            }
        }
        if (!config.path("runOnly").isObject() || !config.path("rules").isObject()
                || !config.path("exclude").isArray() || !config.path("blockingImpacts").isArray()) {
            throw new IllegalArgumentException(message("axe.config.invalid"));
        }
        for (JsonNode selector : config.path("exclude")) {
            if (!selector.isTextual() || selector.asText().isBlank()) throw new IllegalArgumentException(message("axe.config.invalid"));
        }
        for (JsonNode impact : config.path("blockingImpacts")) {
            if (!impact.isTextual() || !List.of("minor", "moderate", "serious", "critical").contains(impact.asText())) {
                throw new IllegalArgumentException(message("axe.config.invalid"));
            }
        }
        return config;
    }

    static int blockingViolations(JsonNode report) {
        Set<String> impacts = new LinkedHashSet<>();
        for (JsonNode impact : report.path("axeConfiguration").path("blockingImpacts")) impacts.add(impact.asText());
        int count = 0;
        for (JsonNode scan : report.path("scans")) {
            for (JsonNode rule : scan.path("results").path("violations")) {
                if (!impacts.isEmpty() && (!rule.hasNonNull("impact") || impacts.contains(rule.path("impact").asText()))) count++;
            }
        }
        return count;
    }

    static void waitForVisualStability(Page page) {
        page.waitForFunction("""
                () => {
                    if (document.body.classList.contains('es-signrequest-page')
                        && document.body.classList.contains('es-pdf-render-mode')) return false;
                    return document.getAnimations().every(animation => {
                        const timing = animation.effect?.getComputedTiming();
                        return !timing || !Number.isFinite(timing.endTime) || animation.playState !== 'running';
                    });
                }
                """);
    }

    static void enableAccessibilityContrast(Page page) {
        page.waitForFunction("() => document.getElementById('es-id-accessibility-contrast-switch') !== null");
        // Use the application's change handler, without moving focus or scrolling an open dialog.
        page.locator("#es-id-accessibility-contrast-switch").evaluate("""
                control => {
                    control.checked = true;
                    control.dispatchEvent(new Event('change', {bubbles: true}));
                }
                """);
        page.waitForFunction("() => document.documentElement.hasAttribute('data-es-high-contrast')");
    }

    public void scan(Page page, String state, String expectedSelector) throws IOException {
        long started = System.nanoTime();
        page.waitForSelector(expectedSelector);
        page.waitForFunction("() => document.readyState === 'complete'");
        enableAccessibilityContrast(page);
        org.junit.jupiter.api.Assertions.assertNotEquals(
                ResourceBundle.getBundle("i18n/messages", Locale.FRENCH,
                        ResourceBundle.Control.getNoFallbackControl(ResourceBundle.Control.FORMAT_DEFAULT)).getString("application.title"), page.title());
        page.evaluate("() => document.fonts.ready.then(() => undefined)");
        waitForVisualStability(page);
        if (Boolean.getBoolean("rgaa.review-snapshots")) {
            saveReviewSnapshot(page, state);
        }
        page.addScriptTag(new Page.AddScriptTagOptions().setContent(axeSource));
        page.evaluate("locale => axe.configure({ locale: JSON.parse(locale) })", axeLocale);
        int mappedRules = ((Number) page.evaluate("tag => axe.getRules([tag]).length", rgaaTag)).intValue();
        if (mappedRules == 0) {
            throw new IllegalStateException(message("version.tag.unsupported") + rgaaTag);
        }
        long axeStarted = System.nanoTime();
        String json = (String) page.evaluate("""
                async config => {
                    const result = await axe.run({exclude: config.exclude}, {runOnly: config.runOnly, rules: config.rules});
                    const contrastEnabled = ['passes', 'violations', 'incomplete', 'inapplicable']
                        .some(category => result[category].some(rule => rule.id === 'color-contrast'));
                    window.esRgaaAxeConfiguration = {...config, contrastEnabled};
                    return JSON.stringify(result);
                }
                """, mapper.convertValue(axeConfiguration, Object.class));
        long axeMs = (System.nanoTime() - axeStarted) / 1_000_000;
        ObjectNode scan = scans.addObject();
        scan.put("state", state);
        scan.put("accessibilityContrast", true);
        scan.put("url", page.url());
        scan.put("viewportWidth", page.viewportSize().width);
        scan.put("applicationVersion", AccessibilityAuditMetrics.buildProperty("version"));
        scan.put("uiHash", uiHash);
        scan.put("contentHash", contentHash(page));
        scan.set("results", AccessibilityAuditProbes.resolveScrollableRegions(page,
                resolveGradientContrast(page, mapper.readTree(json))));
        scan.set("probes", AccessibilityAuditProbes.inspect(page));
        for (JsonNode interactionRule : scan.path("probes").path("interactionRules")) {
            ((ArrayNode) scan.path("results").path("violations")).add(interactionRule);
        }
        for (String category : List.of("violations", "incomplete")) {
            for (JsonNode rule : scan.path("results").path(category)) {
                ((ObjectNode) rule).set("targets", diagnosticTargets(page, rule.path("nodes").findValues("target")));
            }
        }
        for (JsonNode proof : scan.path("results").path("gradientAssessments")) {
            ((ObjectNode) proof).set("targets", diagnosticTargets(page, List.of(proof.path("target"))));
        }
        scan.set("observations", mapper.valueToTree(page.evaluate(new ClassPathResource("accessibility/rgaa/dom-checks.js")
                .getContentAsString(StandardCharsets.UTF_8))));
        addPragmaticProbes(scan);
        for (JsonNode observation : scan.path("observations")) {
            JsonNode evidence = ((ObjectNode) observation).remove("evidence");
            if (evidence != null && evidence.isArray() && !evidence.isEmpty()) {
                for (JsonNode node : evidence) {
                    JsonNode selectors = diagnosticTargets(page, mapper.createArrayNode().add(node.path("target")));
                    ((ObjectNode) node).set("target", selectors);
                }
                ObjectNode rawRule = ((ObjectNode) scan.path("results")).withArray("domEvidence").addObject();
                rawRule.put("id", observation.path("id").asText()).set("nodes", evidence);
            }
            if (observation.path("targets").isArray()) {
                ((ObjectNode) observation).set("targets", diagnosticTargets(page, observation.path("targets")));
            }
            if (observation.path("candidates").isArray()) {
                ((ObjectNode) observation).set("candidates", diagnosticTargets(page, observation.path("candidates")));
            }
            for (JsonNode measurement : observation.path("measurements")) {
                if (measurement.path("target").isIntegralNumber()) {
                    ((ObjectNode) measurement).set("selectors", diagnosticTargets(page, mapper.createArrayNode().add(measurement.path("target"))));
                }
            }
        }
        JsonNode stylesDisabled = scan.path("probes").path("stylesDisabled");
        ((ArrayNode) scan.path("observations")).addObject().put("criterion", "10.2")
                .put("id", "styles-disabled-visible-text").put("observed", stylesDisabled.path("beforeVisibleText").asInt())
                .put("suspect", stylesDisabled.path("lostText").asInt());
        ArrayNode automated = scan.putArray("automaticTests");
        String doctypeStatus = "nonconform";
        if (scan.path("probes").path("doctypePresent").asBoolean()) {
            doctypeStatus = "conform";
        }
        automated.addObject().put("test", "8.1.1").put("status", doctypeStatus).put("check", "doctype-presence");
        if (documentResponse != null && documentResponse.url().equals(page.url().split("#", 2)[0])) {
            for (String test : AccessibilityAuditMetrics.html5SourceTests(documentResponse.text())) {
                automated.addObject().put("test", test).put("status", "conform").put("check", "html5-source-doctype");
            }
        }
        if (!page.title().isBlank()) {
            automated.addObject().put("test", "8.5.1").put("status", "conform").put("check", "title-presence");
        } else if (page.locator("head title").count() == 0) {
            automated.addObject().put("test", "8.5.1").put("status", "nonconform").put("check", "title-presence");
        }
        if (scan.path("probes").path("inventory").path("complete").asBoolean()) {
            if (Boolean.TRUE.equals(page.evaluate("() => document.documentElement.lang.trim().length > 0"))) {
                automated.addObject().put("test", "8.3.1").put("status", "conform").put("check", "root-language-presence");
            }
            // The rule covers link naming, not relevance of link purpose (criterion 6.1).
            // Opaque embedded content and inconclusive results prevent this complete verdict.
            String linkStatus = AccessibilityAuditMetrics.ruleVerdict(scan.path("results"), "link-name");
            if (!"pending".equals(linkStatus) && Boolean.TRUE.equals(page.evaluate("() => !document.querySelector('[role=\"link\"]:not(a[href]), a:not([href])')"))) {
                automated.addObject().put("test", "6.2.1").put("status", linkStatus).put("check", "axe-link-name");
            }
        }
        ObjectNode skip = automated.addObject().put("test", "12.7.1").put("status", "pending").put("check", "functional-skip-link");
        if (scan.path("probes").path("skipLink").path("complete").asBoolean()) skip.put("status", "conform");
        else skip.set("reason", scan.path("probes").path("skipLink").path("reason"));
        JsonNode windows = scan.path("probes").path("windows");
        if (scan.path("probes").path("inventory").path("complete").asBoolean()
                && windows.path("complete").asBoolean() && windows.path("unknown").asInt(-1) == 0
                && windows.path("pending").isArray() && windows.path("pending").isEmpty()
                && windows.path("automatic").isIntegralNumber() && windows.path("automatic").asInt() >= 0) {
            String status = "conform";
            if (windows.path("automatic").asInt(-1) > 0) {
                status = "nonconform";
            }
            automated.addObject().put("test", "13.2.1").put("status", status).put("check", "window-opening");
        }
        JsonNode pointer = scan.path("probes").path("pointerRelease");
        if (scan.path("probes").path("inventory").path("complete").asBoolean()
                && pointer.path("complete").asBoolean() && pointer.path("pressHandlers").asInt(-1) == 0
                && pointer.path("uncoveredControls").asInt(-1) == 0) {
            automated.addObject().put("test", "13.11.1").put("status", "conform").put("check", "native-pointer-release");
        }
        ObjectNode timings = ((ObjectNode) scan.path("probes")).withObject("/timings");
        timings.put("axeMs", axeMs).put("scanMs", (System.nanoTime() - started) / 1_000_000);
        writeJson(directory.resolve(state + ".json"), scan.path("results"));
        writeReport();
    }

    static JsonNode resolveGradientContrast(Page page, JsonNode results) throws IOException {
        ObjectMapper mapper = new ObjectMapper();
        return mapper.valueToTree(page.evaluate(new ClassPathResource(
                "accessibility/rgaa/gradient-contrast.js").getContentAsString(StandardCharsets.UTF_8),
                mapper.convertValue(results, Object.class)));
    }

    static void addPragmaticProbes(ObjectNode scan) {
        ArrayNode observations = scan.withArray("observations");
        JsonNode probes = scan.path("probes");
        JsonNode reflow = probes.path("reflow");
        if (reflow.has("overflowElements")) {
            ObjectNode observation = observations.addObject().put("criterion", "10.11").put("id", "reflow-layout")
                    .put("complete", reflow.path("overflow").asInt() == 0 || !reflow.path("overflowElements").isEmpty());
            ArrayNode targets = observation.putArray("targets");
            for (JsonNode element : reflow.path("overflowElements")) targets.add(element.path("target"));
            observation.put("observed", Math.max(1, reflow.path("textElements").asInt())).put("suspect", targets.size());
            observation.set("measurements", reflow.path("overflowElements").deepCopy());
        }
        if (probes.has("focusMeasurements")) {
            ObjectNode focus = observations.addObject().put("criterion", "10.7").put("id", "focus-appearance")
                    .put("complete", probes.path("focusMeasurementComplete").asBoolean());
            ArrayNode targets = focus.putArray("targets");
            int measured = 0;
            for (JsonNode sample : probes.path("focusMeasurements")) {
                if (sample.path("complete").asBoolean()) {
                    measured++;
                    if (sample.path("suspect").asBoolean()) targets.add(sample.path("target"));
                }
            }
            focus.put("observed", measured).put("suspect", targets.size());
            focus.set("measurements", probes.path("focusMeasurements").deepCopy());
        }
        for (String probe : List.of("textZoom", "textSpacing")) {
            JsonNode measurement = probes.path(probe);
            if (!measurement.path("before").path("clippedElements").isArray()
                    || !measurement.path("after").path("clippedElements").isArray()) continue;
            Set<String> previous = new java.util.LinkedHashSet<>();
            for (JsonNode element : measurement.path("before").path("clippedElements")) previous.add(element.path("key").asText());
            String criterion = "10.4";
            String id = "text-zoom-layout";
            if ("textSpacing".equals(probe)) {
                criterion = "10.12";
                id = "text-spacing-layout";
            }
            ObjectNode observation = observations.addObject().put("criterion", criterion).put("id", id).put("complete", true);
            ArrayNode targets = observation.putArray("targets");
            ArrayNode measurements = observation.putArray("measurements");
            for (JsonNode element : measurement.path("after").path("clippedElements")) {
                if (!previous.contains(element.path("key").asText())) {
                    targets.add(element.path("target"));
                    measurements.add(element.deepCopy());
                }
            }
            observation.put("observed", Math.max(targets.size(), measurement.path("after").path("textElements").asInt()))
                    .put("suspect", targets.size());
        }
    }

    private void saveReviewSnapshot(Page page, String state) throws IOException {
        assertEquals(true, page.locator("html").getAttribute("data-es-high-contrast") != null);
        Object subjects = page.evaluate("""
                () => {
                    const visible = element => element.getClientRects().length > 0
                        && getComputedStyle(element).visibility !== 'hidden'
                        && !element.closest('[hidden], [aria-hidden="true"]');
                    const describe = element => ({
                        html: element.outerHTML,
                        accessible: !element.closest('[aria-hidden="true"]'),
                        visible: visible(element)
                    });
                    return {
                        title: document.title,
                        language: document.documentElement.lang,
                        text: document.body.innerText,
                        subjects: Array.from(document.querySelectorAll(
                            'canvas, svg, table, select, input, textarea, fieldset, [role="group"], [role="radiogroup"], .textLayer, '
                            + 'img, h1, h2, h3, h4, h5, h6, [role="heading"], a[href], button, [role="button"], [lang], [dir], q, blockquote'
                        )).map(describe),
                        animations: document.getAnimations().map(animation => ({
                            target: animation.effect?.target?.outerHTML,
                            timing: animation.effect?.getTiming(),
                            state: animation.playState
                        }))
                    };
                }
                """);
        ObjectNode reviewSnapshot = mapper.valueToTree(subjects);
        reviewSnapshot.put("accessibleSnapshot", page.locator("body").ariaSnapshot());
        mapper.writerWithDefaultPrettyPrinter().writeValue(directory.resolve(state + "-review.json").toFile(), reviewSnapshot);
        page.screenshot(new Page.ScreenshotOptions().setPath(directory.resolve(state + "-review.png")).setFullPage(true));
    }

    public void scanDesktopAndMobile(Page page, String state, String expectedSelector) throws IOException {
        page.setViewportSize(1920, 1080);
        try {
            scan(page, state + "-desktop", expectedSelector);
            page.setViewportSize(390, 844);
            scan(page, state + "-mobile", expectedSelector);
            page.setViewportSize(320, 844);
            scan(page, state + "-narrow", expectedSelector);
        } finally {
            page.setViewportSize(1920, 1080);
        }
    }

    public void finish() throws IOException {
        if (!uiHash.equals(uiHash())) {
            throw new IllegalStateException(message("fixture.ui.changed"));
        }
        report.put("status", "completed");
        AccessibilityAuditMetrics.addSkipLinkConsistency(report);
        report.put("finishedAt", Instant.now().toString());
        writeReport();
        Path summaryPath = Path.of("src/main/resources/accessibility/audit-summary.json");
        Files.createDirectories(summaryPath.getParent());
        ObjectNode details = publicDetails(report);
        ObjectNode summary = publicSummary(report);
        summary.set("assessment", details.path("assessment"));
        writeJson(summaryPath, RgaaEarlCodec.encode(summary, "summary"));
        writeJson(summaryPath.resolveSibling("audit-details.json"), RgaaEarlCodec.encode(details, "details"));
        System.out.println(message("report.location") + directory.resolve("audit.md").toAbsolutePath());
        System.out.println(message("summary.location") + summaryPath.toAbsolutePath());
        if (Boolean.parseBoolean(System.getProperty("rgaa.failOnViolations", "true"))) {
            assertEquals(0, blockingViolations(report), message("failure") + directory.toAbsolutePath());
        }
    }

    static ObjectNode publicSummary(JsonNode completedReport) {
        if (!"completed".equals(completedReport.path("status").asText()) || completedReport.path("scans").isEmpty()) {
            throw new IllegalArgumentException(message("summary.incomplete"));
        }
        ObjectMapper mapper = new ObjectMapper();
        ObjectNode summary = mapper.createObjectNode();
        summary.set("finishedAt", completedReport.path("finishedAt"));
        summary.put("date", Instant.parse(completedReport.path("finishedAt").asText())
                .atZone(ZoneId.of("Europe/Paris")).toLocalDate().toString());
        summary.put("scanCount", completedReport.path("scans").size());
        summary.put("rgaaVersion", completedReport.path("rgaaVersion").asText());
        if (completedReport.has("auditId")) summary.set("auditId", completedReport.path("auditId"));
        if (completedReport.has("axeConfiguration")) {
            summary.set("axeConfiguration", completedReport.path("axeConfiguration"));
            summary.put("blockingViolations", blockingViolations(completedReport));
        }
        JsonNode firstResult = completedReport.path("scans").get(0).path("results");
        summary.put("axeVersion", firstResult.path("testEngine").path("version").asText());
        summary.put("userAgent", firstResult.path("testEnvironment").path("userAgent").asText());
        summary.set("score", AccessibilityAuditMetrics.score(completedReport));
        Set<String> pages = new LinkedHashSet<>();
        Map<String, Set<String>> affectedPages = new LinkedHashMap<>();
        for (JsonNode scan : completedReport.path("scans")) {
            String page = scan.path("state").asText().split("-", 2)[0];
            pages.add(page);
            for (JsonNode violation : scan.path("results").path("violations")) {
                affectedPages.computeIfAbsent(violation.path("id").asText(), key -> new LinkedHashSet<>()).add(page);
            }
        }
        summary.set("pages", mapper.valueToTree(pages));
        ArrayNode findings = summary.putArray("findings");
        for (Map.Entry<String, Set<String>> entry : affectedPages.entrySet()) {
            ObjectNode finding = findings.addObject();
            finding.put("id", entry.getKey());
            finding.set("pages", mapper.valueToTree(entry.getValue()));
        }
        return summary;
    }

    static ObjectNode publicDetails(JsonNode completedReport) throws IOException {
        ObjectMapper mapper = new ObjectMapper();
        ObjectNode details = publicSummary(completedReport);
        details.remove("findings");
        details.set("coverage", AccessibilityAuditMetrics.coverage(completedReport));
        ArrayNode publicScans = details.putArray("scans");
        for (JsonNode scan : completedReport.path("scans")) {
            ObjectNode publicScan = publicScans.addObject();
            publicScan.put("state", scan.path("state").asText());
            publicScan.put("page", scan.path("state").asText().split("-", 2)[0]);
            publicScan.put("viewportWidth", scan.path("viewportWidth").asInt());
            publicScan.put("accessibilityContrast", scan.path("accessibilityContrast").asBoolean());
            publicScan.put("passedRuleCount", AccessibilityAuditMetrics.passedRuleCount(scan.path("results")));
            if (scan.path("results").path("gradientAssessments").isArray()) {
                ArrayNode gradients = publicScan.putArray("gradientAssessments");
                for (JsonNode assessment : scan.path("results").path("gradientAssessments")) {
                    ObjectNode proof = assessment.deepCopy();
                    proof.remove(List.of("originalNode", "target"));
                    gradients.add(proof);
                }
            }
            for (String field : List.of("contentHash", "uiHash", "applicationVersion", "observations", "automaticTests")) {
                if (scan.has(field)) {
                    publicScan.set(field, scan.path(field));
                }
            }
            ArrayNode signals = publicScan.putArray("criterionSignals");
            for (String category : List.of("passes", "violations", "incomplete", "inapplicable")) {
                for (JsonNode rule : scan.path("results").path(category)) {
                    String verdict = AccessibilityAuditMetrics.ruleVerdict(scan.path("results"), rule.path("id").asText());
                    if (("passes".equals(category) && !"conform".equals(verdict))
                            || ("incomplete".equals(category) && !"pending".equals(verdict))) {
                        continue;
                    }
                    Set<String> mapped = new LinkedHashSet<>();
                    for (JsonNode tag : rule.path("tags")) {
                        String value = tag.asText();
                        if (value.matches("RGAA-[0-9]+\\.[0-9]+\\.[0-9]+")) {
                            mapped.add(value.substring(5, value.lastIndexOf('.')));
                        }
                    }
                    for (String criterion : mapped) {
                        String signalCategory = category;
                        if (!completedReport.path("axeConfiguration").path("exclude").isEmpty()
                                && ("passes".equals(category) || "inapplicable".equals(category))) {
                            signalCategory = "incomplete";
                        }
                        ObjectNode signal = signals.addObject().put("criterion", criterion).put("rule", rule.path("id").asText())
                                .put("category", signalCategory);
                        ArrayNode tests = signal.putArray("tests");
                        for (JsonNode tag : rule.path("tags")) {
                            if (tag.asText().startsWith("RGAA-" + criterion + ".")) {
                                tests.add(tag.asText().substring(5));
                            }
                        }
                    }
                }
            }
            if (scan.path("probes").isObject()) {
                ObjectNode probes = publicScan.putObject("probes");
                if (scan.path("probes").has("timings")) probes.set("timings", scan.path("probes").path("timings"));
                for (String field : List.of("horizontalOverflowPixels", "tabSamples", "focusedSamples", "distinctTargets", "visibleSamples", "focusStyleSamples", "reverseSamples", "interactionContrastRuns", "interactionContrastSkipped")) {
                    if (scan.path("probes").has(field)) {
                        probes.put(field, scan.path("probes").path(field).asInt());
                    }
                }
                if (scan.path("probes").has("doctypePresent")) {
                    probes.put("doctypePresent", scan.path("probes").path("doctypePresent").asBoolean());
                }
                if (scan.path("probes").has("keyboardCoverageLimited")) {
                    probes.put("keyboardCoverageLimited", scan.path("probes").path("keyboardCoverageLimited").asBoolean());
                }
                if (scan.path("probes").path("stylesDisabled").isObject()) {
                    ObjectNode observation = probes.putObject("stylesDisabled");
                    for (String field : List.of("beforeVisibleText", "lostText", "cssSheets")) {
                        observation.put(field, scan.path("probes").path("stylesDisabled").path(field).asInt());
                    }
                }
                if (scan.path("probes").path("inventory").isObject()) {
                    ObjectNode inventory = probes.putObject("inventory");
                    inventory.put("complete", scan.path("probes").path("inventory").path("complete").asBoolean());
                    for (String field : List.of("frames", "temporalMedia", "nonTemporalMedia", "images", "tables", "forms", "roleImageTitleOnly")) {
                        inventory.put(field, scan.path("probes").path("inventory").path(field).asInt());
                    }
                }
                if (scan.path("probes").has("testFingerprints")) {
                    probes.set("testFingerprints", scan.path("probes").path("testFingerprints"));
                }
                if (scan.path("probes").has("testFingerprintScheme")) {
                    probes.set("testFingerprintScheme", scan.path("probes").path("testFingerprintScheme"));
                }
                if (scan.path("probes").has("reviewHashes")) {
                    probes.set("reviewHashes", scan.path("probes").path("reviewHashes"));
                }
                if (scan.path("probes").has("testInventory")) {
                    probes.set("testInventory", scan.path("probes").path("testInventory"));
                }
                for (String field : List.of("skipLink", "windows", "pointerRelease")) {
                    if (scan.path("probes").path(field).isObject()) {
                        probes.set(field, scan.path("probes").path(field));
                    }
                }
                for (String transformation : List.of("textSpacing", "textZoom")) {
                    if (scan.path("probes").path(transformation).isObject()) {
                        ObjectNode observation = probes.putObject(transformation);
                        for (String state : List.of("before", "after")) {
                            ObjectNode layout = observation.putObject(state);
                            for (String field : List.of("clipped", "overflow")) {
                                layout.put(field, scan.path("probes").path(transformation).path(state).path(field).asInt());
                            }
                        }
                    }
                }
            }
            for (String category : List.of("violations", "incomplete")) {
                ArrayNode rules = publicScan.putArray(category);
                for (JsonNode rule : scan.path("results").path(category)) {
                    if ("incomplete".equals(category) && "nonconform".equals(
                            AccessibilityAuditMetrics.ruleVerdict(scan.path("results"), rule.path("id").asText()))) {
                        continue;
                    }
                    ObjectNode publicRule = rules.addObject();
                    publicRule.put("id", rule.path("id").asText());
                    publicRule.put("elementCount", rule.path("nodes").size());
                    ArrayNode tests = publicRule.putArray("tests");
                    Set<String> rgaaCriteria = new java.util.LinkedHashSet<>();
                    for (JsonNode tag : rule.path("tags")) {
                        if (tag.asText().matches("RGAA-[0-9]+\\.[0-9]+\\.[0-9]+")) {
                            String test = tag.asText().substring(5);
                            tests.add(test);
                            rgaaCriteria.add(test.substring(0, test.lastIndexOf('.')));
                        }
                    }
                    publicRule.set("rgaaCriteria", mapper.valueToTree(rgaaCriteria));
                    publicRule.set("targets", mapper.valueToTree(rule.path("targets")));
                    if (rule.hasNonNull("interaction")) publicRule.set("interaction", rule.path("interaction"));
                    ArrayNode criteria = publicRule.putArray("criteria");
                    for (JsonNode tag : rule.path("tags")) {
                        if (tag.asText().matches("wcag[0-9]{3,4}")) {
                            criteria.add(tag.asText());
                        }
                    }
                }
            }
        }
        for (JsonNode scan : details.path("scans")) {
            for (JsonNode observation : scan.path("observations")) {
                if (observation.path("suspect").asInt() > 0) {
                    ObjectNode finding = ((ObjectNode) scan).withArray("incomplete").addObject()
                            .put("id", observation.path("id").asText()).put("source", "dom")
                            .put("elementCount", observation.path("suspect").asInt());
                    finding.putArray("rgaaCriteria").add(observation.path("criterion").asText());
                    finding.putArray("criteria");
                    finding.putArray("tests");
                    finding.putArray("targets");
                    if (observation.path("targets").isArray()) {
                        finding.set("targets", observation.path("targets"));
                    }
                }
            }
        }
        RgaaAuditService evaluator = new RgaaAuditService(new ObjectMapper(), null, "target/rgaa-audit");
        for (JsonNode scan : details.path("scans")) {
            ArrayNode assessments = ((ObjectNode) scan).putArray("testAssessments");
            for (JsonNode criterion : evaluator.catalog().path("criteria")) {
                for (JsonNode test : criterion.path("tests")) {
                    ObjectNode assessment = evaluator.testAssessment(scan, test.asText());
                    assessment.put("test", test.asText());
                    assessments.add(assessment);
                }
            }
        }
        details.set("assessment", evaluator.automaticAssessment(details));
        details.set("findings", evaluator.findings(details));
        return details;
    }

    private JsonNode diagnosticTargets(Page page, Object targets) {
        return mapper.valueToTree(page.evaluate("""
                        targets => targets.map(target => {
                            let element;
                            if (Number.isInteger(target)) {
                                element = document.querySelectorAll('*')[target];
                            } else {
                                if (target.length !== 1 || typeof target[0] !== 'string') return null;
                                try { element = document.querySelector(target[0]); } catch (error) { return null; }
                            }
                            if (!element) return null;
                            const path = [];
                            while (element && element.nodeType === 1) {
                                if (/^es-[a-z0-9-]+$/i.test(element.id) && document.querySelectorAll('#' + element.id).length === 1) {
                                    path.unshift('#' + element.id);
                                    break;
                                }
                                if (!element.parentElement) {
                                    path.unshift(element.tagName.toLowerCase());
                                    break;
                                }
                                const siblings = Array.from(element.parentElement.children)
                                    .filter(sibling => sibling.tagName === element.tagName);
                                path.unshift(element.tagName.toLowerCase() + ':nth-of-type(' + (siblings.indexOf(element) + 1) + ')');
                                element = element.parentElement;
                            }
                            return path.join(' > ');
                        }).filter(Boolean)
                        """, mapper.convertValue(targets, java.util.List.class)));
    }

    private String contentHash(Page page) {
        String content = (String) page.evaluate("""
                () => {
                    const copy = document.documentElement.cloneNode(true);
                    copy.querySelectorAll('script, style, meta[name="_csrf"], meta[name="_csrf_header"], input[name="_csrf"]').forEach(e => e.remove());
                    copy.querySelectorAll('[nonce]').forEach(e => e.removeAttribute('nonce'));
                    return copy.outerHTML;
                }
                """);
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    static boolean uiResourceMatches(byte[] source, byte[] packaged, String resource, String version) {
        // IDE/resource-only builds can copy the source without Maven's cache-version substitution.
        if (Arrays.equals(source, packaged)) {
            return true;
        }
        if (resource.startsWith("static/") && (resource.endsWith(".css") || resource.endsWith(".js"))) {
            byte[] filtered = new String(source, StandardCharsets.UTF_8)
                    .replaceAll("[?]version=(?:@[^@]+@|__resource[.]version__)", Matcher.quoteReplacement("?version=" + version))
                    .getBytes(StandardCharsets.UTF_8);
            return Arrays.equals(filtered, packaged);
        }
        return false;
    }

    private String uiHash() throws IOException {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            String version = AccessibilityAuditMetrics.buildProperty("resource-version");
            for (String root : List.of("templates", "static", "i18n")) {
                Path directory = Path.of("src/main/resources", root);
                try (java.util.stream.Stream<Path> paths = Files.walk(directory)) {
                    for (Path path : paths.filter(Files::isRegularFile).sorted().toList()) {
                        byte[] source = Files.readAllBytes(path);
                        String resource = Path.of("src/main/resources").relativize(path).toString();
                        byte[] packaged = new ClassPathResource(resource).getContentAsByteArray();
                        if (!uiResourceMatches(source, packaged, resource, version)) {
                            throw new IllegalStateException(message("fixture.ui.stale") + resource);
                        }
                        digest.update(path.toString().getBytes(StandardCharsets.UTF_8));
                        digest.update(source);
                    }
                }
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private void writeReport() throws IOException {
        report.set("score", AccessibilityAuditMetrics.score(report));
        report.set("coverage", AccessibilityAuditMetrics.coverage(report));
        if ("completed".equals(report.path("status").asText())) {
            report.set("assessment", publicDetails(report).path("assessment"));
        }
        writeJson(directory.resolve("audit.json"), report);
        StringBuilder markdown = new StringBuilder("# " + message("title") + "\n\n");
        markdown.append(message("limitations")).append("\n\n");
        markdown.append(message("status")).append(": ").append(report.path("status").asText()).append("\n\n");
        if (report.has("assessment")) {
            JsonNode assessment = report.path("assessment");
            markdown.append(java.text.MessageFormat.format(message("assessment.counts"),
                    assessment.path("conform").asInt(), assessment.path("nonconform").asInt(),
                    assessment.path("inapplicable").asInt(), assessment.path("pending").asInt())).append("\n\n");
            markdown.append(java.text.MessageFormat.format(message("assessment.decisions"),
                    assessment.path("remainingTests").asInt(), assessment.path("remainingStateTests").asInt())).append("\n\n");
        }
        markdown.append(message("assessment.baseline")).append("\n\n");
        markdown.append(java.text.MessageFormat.format(message("technical.counts"),
                report.path("score").path("passes").asInt(), report.path("score").path("violations").asInt(),
                report.path("score").path("incomplete").asInt())).append("\n\n");
        markdown.append("| RGAA | ").append(message("coverage.status")).append(" |\n| --- | --- |\n");
        for (JsonNode criterion : report.path("coverage").path("criteria")) {
            markdown.append("| ").append(criterion.path("id").asText()).append(" | ")
                    .append(message("coverage." + criterion.path("status").asText())).append(" |\n");
        }
        markdown.append("\n");
        for (JsonNode scan : scans) {
            markdown.append("## ").append(scan.path("state").asText()).append("\n\n");
            markdown.append(scan.path("url").asText()).append("\n\n");
            JsonNode timings = scan.path("probes").path("timings");
            if (timings.has("scanMs")) {
                markdown.append(java.text.MessageFormat.format(message("probe.timings"), timings.path("scanMs").asLong(),
                        timings.path("axeMs").asLong(), timings.path("focusPixelsMs").asLong(),
                        timings.path("interactionContrastMs").asLong(), timings.path("layoutTransformsMs").asLong())).append("\n\n");
            }
            for (String category : List.of("violations", "incomplete")) {
                JsonNode rules = scan.path("results").path(category);
                markdown.append("### ").append(message(category)).append(" (").append(rules.size()).append(")\n\n");
                for (JsonNode rule : rules) {
                    markdown.append("- **").append(rule.path("id").asText()).append("**: ")
                            .append(rule.path("help").asText()).append(" — ")
                            .append(rule.path("helpUrl").asText()).append("\n");
                    for (JsonNode node : rule.path("nodes")) {
                        markdown.append("  - `").append(node.path("target")).append("`\n");
                    }
                }
                markdown.append("\n");
            }
        }
        markdown.append("## ").append(message("manual.title")).append("\n\n");
        markdown.append(message("manual.checks")).append("\n");
        Files.writeString(directory.resolve("audit.md"), markdown, StandardCharsets.UTF_8);
    }

    private void writeJson(Path file, JsonNode content) throws IOException {
        Path temporary = Files.createTempFile(file.getParent(), file.getFileName().toString(), ".tmp");
        try {
            mapper.writerWithDefaultPrettyPrinter().writeValue(temporary.toFile(), content);
            try {
                Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temporary);
        }
    }
}
