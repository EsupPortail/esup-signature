package org.esupportail.esupsignature.playwright;

import com.microsoft.playwright.BrowserContext;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.microsoft.playwright.Browser;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.esupportail.esupsignature.service.utils.RgaaAuditService;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.springframework.core.io.ClassPathResource;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class AccessibilityAuditProbesBrowserIT {
    private static Playwright playwright;
    private static Browser browser;

    @BeforeAll
    static void startBrowser() {
        playwright = Playwright.create();
        browser = playwright.chromium().launch();
    }

    @AfterAll
    static void closeBrowser() {
        try {
            if (browser != null) browser.close();
        } finally {
            if (playwright != null) playwright.close();
        }
    }

    private void installContrastSwitch(Page page) throws Exception {
        // scan() activates the real handler; standalone fixtures need its control.
        page.evaluate("() => { const control = document.createElement('input'); control.id = 'es-id-accessibility-contrast-switch'; control.type = 'checkbox'; control.hidden = true; document.body.append(control); }");
        page.addScriptTag(new Page.AddScriptTagOptions().setContent(new org.springframework.core.io.ClassPathResource(
                "static/js/modules/ui/AccessibilityDisplay.js").getContentAsString(StandardCharsets.UTF_8)));
    }

    @Test
    void cleanupPreservesOriginalFailureAndAttemptsEveryAction() {
        RuntimeException original = new IllegalStateException("original");
        RuntimeException cleanupFailure = new IllegalStateException("cleanup");
        java.util.concurrent.atomic.AtomicBoolean disposed = new java.util.concurrent.atomic.AtomicBoolean();
        AccessibilityAuditProbes.cleanup(original, () -> { throw cleanupFailure; }, () -> disposed.set(true));
        assertThat(original.getSuppressed()).containsExactly(cleanupFailure);
        assertThat(disposed.get()).isTrue();
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> AccessibilityAuditProbes.cleanup(null,
                () -> { throw cleanupFailure; })).isSameAs(cleanupFailure);
    }

    @Test
    void scopedFingerprintsReuseNodeMeasurementsAndReturnOnlyCompactDigests() throws Exception {
        try (BrowserContext browserContext = browser.newContext()) {
            Page page = browserContext.newPage();
            page.setContent("<html lang=fr><body><p id=es-unrelated>Outside</p><table><tbody>"
                    + "<tr><td>Value</td><td>Other</td></tr>".repeat(1000) + "</tbody></table></body></html>");
            JsonNode policy = new com.fasterxml.jackson.databind.ObjectMapper().readTree("""
                    {"subjects":{},"tests":{"5.6.1":{"selector":"table"},"5.6.2":{"selector":"td"},
                    "5.6.3":{"selector":"table"},"5.6.4":{}}}
                    """);
            page.evaluate("() => { window.esStyleCalls = 0; const original = window.getComputedStyle; window.getComputedStyle = (...args) => { window.esStyleCalls++; return original(...args); }; }");
            JsonNode before = AccessibilityAuditProbes.testFingerprints(page, policy);
            assertThat(before.toString().length()).isLessThan(200);
            assertThat(((Number) page.evaluate("window.esStyleCalls")).intValue())
                    .isLessThanOrEqualTo(page.locator("*").count() * 3);
            assertThat(before.path("5.6.1")).isEqualTo(before.path("5.6.3"));
            page.locator("#es-unrelated").evaluate("e => e.textContent = 'Different outside text'");
            assertThat(AccessibilityAuditProbes.testFingerprints(page, policy).path("5.6.1")).isEqualTo(before.path("5.6.1"));
            page.locator("td").first().evaluate("e => e.style.color = 'red'");
            assertThat(AccessibilityAuditProbes.testFingerprints(page, policy).path("5.6.1")).isEqualTo(before.path("5.6.1"));
            page.locator("td").first().evaluate("e => e.textContent = 'Different alternative text'");
            assertThat(AccessibilityAuditProbes.testFingerprints(page, policy).path("5.6.1")).isNotEqualTo(before.path("5.6.1"));
        }
    }

    @Test
    void semanticFingerprintsSeparateNamesColorsLanguageAndTimeouts() throws Exception {
        try (BrowserContext browserContext = browser.newContext()) {
            Page page = browserContext.newPage();
            page.setContent("<html lang=fr><head><title>Example</title></head><body>"
                    + "<a href='/help'><span>Help</span></a><input type=hidden name=_csrf value=first>"
                    + "<button>Save</button></body></html>");
            JsonNode policy;
            try (java.io.InputStream input = new org.springframework.core.io.ClassPathResource("accessibility/rgaa/criteria.json").getInputStream()) {
                policy = new com.fasterxml.jackson.databind.ObjectMapper().readTree(input).path("automationPolicy");
            }
            JsonNode before = AccessibilityAuditProbes.testFingerprints(page, policy);
            page.evaluate("() => { document.body.style.color = 'red'; document.body.className = 'other-layout'; document.querySelector('input').value = 'second'; }");
            JsonNode styled = AccessibilityAuditProbes.testFingerprints(page, policy);
            for (String test : java.util.List.of("6.1.1", "8.3.1", "8.6.1", "13.1.1", "13.1.4")) {
                assertThat(styled.path(test)).as(test).isEqualTo(before.path(test));
            }
            assertThat(styled.path("3.2.1")).isNotEqualTo(before.path("3.2.1"));
            page.locator("a span").evaluate("e => e.textContent = 'Support'");
            JsonNode renamed = AccessibilityAuditProbes.testFingerprints(page, policy);
            assertThat(renamed.path("6.1.1")).isNotEqualTo(styled.path("6.1.1"));
            assertThat(renamed.path("8.3.1")).isEqualTo(styled.path("8.3.1"));
            assertThat(renamed.path("13.1.4")).isEqualTo(styled.path("13.1.4"));
            page.evaluate("() => { document.documentElement.lang = 'en'; document.title = 'Changed'; const meta = document.createElement('meta'); meta.httpEquiv = 'refresh'; meta.content = '30'; document.head.append(meta); }");
            JsonNode changed = AccessibilityAuditProbes.testFingerprints(page, policy);
            for (String test : java.util.List.of("8.3.1", "8.6.1", "13.1.1")) {
                assertThat(changed.path(test)).as(test).isNotEqualTo(renamed.path(test));
            }
        }
    }

    @Test
    @ResourceLock("SYSTEM_PROPERTIES")
    void axeConfigurationAlsoAppliesToInteractionChecks(@TempDir Path output) throws Exception {
        String previousOutput = System.getProperty("rgaa.output");
        String previousConfig = System.getProperty("rgaa.axe.config");
        Path config = output.resolve("axe.json");
        System.setProperty("rgaa.output", output.toString());
        System.setProperty("rgaa.axe.config", config.toString());
        String label = java.util.ResourceBundle.getBundle("i18n.messages", java.util.Locale.ROOT).getString("common.action.confirm");
        try (BrowserContext browserContext = browser.newContext()) {
            Page page = browserContext.newPage();
            page.setContent("<!doctype html><html lang=fr><body style='background:white'>"
                    + "<button id=es-contrast-included style='color:#aaa;background:white'>" + label + "</button>"
                    + "<section id=es-widget><button id=es-contrast-excluded style='color:#aaa;background:white'>"
                    + label + "</button></section></body></html>");
            Files.writeString(config, "{\"exclude\":[\"#es-widget\"]}");
            installContrastSwitch(page);
            new AccessibilityAudit(page).scan(page, "excluded-widget", "#es-contrast-included");
            JsonNode result = new ObjectMapper().readTree(output.resolve("audit.json").toFile()).path("scans").get(0).path("results");
            assertThat(result.path("violations").toString()).contains("es-contrast-included").doesNotContain("es-contrast-excluded");
            for (String settings : new String[]{"{\"rules\":{\"color-contrast\":{\"enabled\":false}}}",
                    "{\"runOnly\":{\"type\":\"tag\",\"values\":[\"wcag2a\",\"wcag21a\"]}}"}) {
                Files.writeString(config, settings);
                new AccessibilityAudit(page).scan(page, "contrast-disabled", "#es-contrast-included");
                JsonNode scan = new ObjectMapper().readTree(output.resolve("audit.json").toFile()).path("scans").get(0);
                for (String category : new String[]{"passes", "violations", "incomplete", "inapplicable"}) {
                    assertThat(scan.path("results").path(category).toString()).doesNotContain("\"color-contrast\"");
                }
                assertThat(scan.path("probes").path("interactionContrastRuns").asInt()).isZero();
            }
            try (java.io.InputStream input = new ClassPathResource("accessibility/rgaa/axe-permissif.json").getInputStream()) {
                Files.copy(input, config, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
            new AccessibilityAudit(page).scan(page, "permissive-profile", "#es-contrast-included");
            JsonNode permissive = new ObjectMapper().readTree(output.resolve("audit.json").toFile());
            assertThat(permissive.path("scans").get(0).path("results").path("violations").toString())
                    .contains("es-contrast-included", "es-contrast-excluded");
        } finally {
            if (previousOutput == null) System.clearProperty("rgaa.output");
            else System.setProperty("rgaa.output", previousOutput);
            if (previousConfig == null) System.clearProperty("rgaa.axe.config");
            else System.setProperty("rgaa.axe.config", previousConfig);
        }
    }

    @Test
    @ResourceLock("SYSTEM_PROPERTIES")
    void contrastWaitsForOpeningAndPdfReadinessWithoutHidingRealFailures(@TempDir Path output) throws Exception {
        String previous = System.getProperty("rgaa.output");
        System.setProperty("rgaa.output", output.toString());
        String label = java.util.ResourceBundle.getBundle("i18n.messages", java.util.Locale.ROOT).getString("common.action.confirm");
        try (BrowserContext browserContext = browser.newContext()) {
            Page page = browserContext.newPage();
            page.setContent("<!doctype html><html lang=fr><body class='es-signrequest-page es-pdf-render-mode' style='background:white'>"
                    + "<div id=es-opening style='background:white;color:#212529'><p id=es-opening-copy>" + label + "</p></div>"
                    + "<p id=es-low-contrast style='color:#999;background:white'>" + label + "</p></body></html>");
            page.evaluate("""
                    () => {
                        document.getElementById('es-opening').animate([{opacity:0.2}, {opacity:1}], {duration:1200});
                        setTimeout(() => document.body.classList.remove('es-pdf-render-mode'), 50);
                    }
                    """);
            AccessibilityAudit audit = new AccessibilityAudit(page);
            installContrastSwitch(page);
            audit.scan(page, "opening-fixture", "#es-opening-copy");
            JsonNode raw = new ObjectMapper().readTree(output.resolve("audit.json").toFile());
            String contrastNodes = "";
            for (JsonNode violation : raw.path("scans").get(0).path("results").path("violations")) {
                if ("color-contrast".equals(violation.path("id").asText())) {
                    contrastNodes += violation.path("nodes").toString();
                }
            }
            assertThat(contrastNodes).contains("es-low-contrast").doesNotContain("es-opening-copy");
        } finally {
            if (previous == null) {
                System.clearProperty("rgaa.output");
            } else {
                System.setProperty("rgaa.output", previous);
            }
        }
    }

    @Test
    @ResourceLock("SYSTEM_PROPERTIES")
    void svgContextStaysInRawEvidenceAndProbeTimingsAreRecorded(@TempDir Path output) throws Exception {
        String previous = System.getProperty("rgaa.output");
        System.setProperty("rgaa.output", output.toString());
        try (BrowserContext browserContext = browser.newContext()) {
            Page page = browserContext.newPage();
            AccessibilityAudit audit = new AccessibilityAudit(page);
            page.setContent("<!doctype html><html lang=fr><head><title>Vectors</title></head><body><main><svg id=es-vector width=24 height=24><rect width=24 height=24 /></svg></main></body></html>");
            installContrastSwitch(page);
            audit.scan(page, "vector-fixture", "#es-vector");
            ObjectMapper mapper = new ObjectMapper();
            ObjectNode raw = (ObjectNode) mapper.readTree(output.resolve("audit.json").toFile());
            assertThat(raw.path("scans").get(0).path("results").path("domEvidence").get(0).path("nodes").get(0).path("html").asText()).contains("es-vector");
            raw.put("status", "completed").put("finishedAt", "2026-11-07T12:00:00Z");
            ObjectNode details = AccessibilityAudit.publicDetails(raw);
            assertThat(details.path("scans").get(0).path("observations").toString()).doesNotContain("\"html\":", "\"parentHtml\":", "\"evidence\":");
            assertThat(details.path("scans").get(0).path("probes").path("timings").path("scanMs").asLong()).isPositive();
            assertThat(Files.readString(output.resolve("audit.md"))).contains("Durées");
        } finally {
            if (previous == null) System.clearProperty("rgaa.output");
            else System.setProperty("rgaa.output", previous);
        }
    }
    @Test
    void svgQualificationSeparatesHiddenDecorationNamesAndActionableMissingIntent() throws Exception {
        try (BrowserContext browserContext = browser.newContext()) {
            Page page = browserContext.newPage();
            page.setContent("""
                    <!doctype html><html lang="fr"><head><title>Vectors</title></head><body>
                    <svg id="es-unknown" width="24" height="24"><rect width="24" height="24" /></svg>
                    <button aria-label="Ouvrir"><svg id="es-control-icon" width="24" height="24"><path d="M0 0L24 24" /></svg></button>
                    <svg id="es-informative" role="img" aria-label="Diagramme" width="24" height="24"></svg>
                    <div aria-hidden="true"><svg id="es-hidden" width="24" height="24"></svg></div>
                    <svg role="presentation" width="24" height="24"></svg>
                    </body></html>
                    """);
            JsonNode proof = domObservations(page).get("svg-qualification");
            assertThat(proof.path("observed").asInt()).isEqualTo(3);
            assertThat(proof.path("suspect").asInt()).isEqualTo(2);
            assertThat(proof.path("evidence").get(1).path("controlName").asText()).isEqualTo("Ouvrir");
            assertThat(proof.path("evidence").get(0).path("reason").asText()).isEqualTo("svg-unqualified");
            page.locator("#es-unknown").evaluate("element => { element.setAttribute('role', 'img'); element.setAttribute('aria-label', 'Logo'); }");
            page.locator("#es-control-icon").evaluate("element => element.setAttribute('aria-hidden', 'true')");
            assertThat(domObservations(page).get("svg-qualification").path("suspect").asInt()).isZero();
        }
    }

    @Test
    void croppedFocusProofWorksAfterScrollingAndKeyboardStopsAtTheFirstCycle() throws Exception {
        try (BrowserContext browserContext = browser.newContext()) {
            Page page = browserContext.newPage();
            page.setContent("""
                    <style>button:focus { outline: 3px solid blue; }</style>
                    <div style="height:1500px"></div><button id="es-scrolled">Action</button>
                    """);
            page.locator("#es-scrolled").focus();
            ObjectNode proof = AccessibilityAuditProbes.focusAppearance(page);
            assertThat(proof.path("complete").asBoolean()).isTrue();
            assertThat(proof.path("suspect").asBoolean()).isFalse();
            ObjectNode probes = AccessibilityAuditProbes.inspect(page);
            assertThat(probes.path("tabSamples").asInt()).isLessThanOrEqualTo(3);
            assertThat(probes.path("focusMeasurements")).hasSize(1);
            assertThat(probes.path("timings").path("totalMs").asLong()).isPositive();
        }
    }
    @Test
    void relevanceInventoriesOnlyIncludeExistingAlternatives() throws Exception {
        try (BrowserContext browserContext = browser.newContext()) {
            Page page = browserContext.newPage();
            page.setContent("""
                    <!doctype html><html lang="fr"><head><title>Alternatives</title></head><body>
                    <img id="es-named-image" src="data:," alt="Dossier"><img id="es-unnamed-image" src="data:,">
                    <canvas id="es-canvas">Contenu alternatif</canvas>
                    </body></html>
                    """);
            Map<String, JsonNode> observations = domObservations(page);
            assertThat(observations.get("named-image-native").path("observed").asInt()).isEqualTo(1);
            assertThat(observations.get("named-image-canvas-fallback").path("observed").asInt()).isEqualTo(1);
            page.locator("#es-named-image").evaluate("element => element.removeAttribute('alt')");
            observations = domObservations(page);
            assertThat(observations.get("named-image-native").path("observed").asInt()).isZero();
            assertThat(observations.get("image-name").path("suspect").asInt()).isGreaterThanOrEqualTo(2);
        }
    }
    @Test
    void practicalFormProofsLocateNameMismatchesAndMissingGroups() throws Exception {
        try (BrowserContext browserContext = browser.newContext()) {
            Page page = browserContext.newPage();
            page.setContent("""
                    <!doctype html><html lang="fr"><head><title>Forms</title></head><body>
                    <label for="es-name">Nom</label><input id="es-name" aria-label="Adresse">
                    <button id="es-save" aria-label="Annuler">Enregistrer</button>
                    <input id="es-first" type="radio" name="choice"><input type="radio" name="choice">
                    <fieldset id="es-group"><input aria-label="Option" type="checkbox"></fieldset>
                    <p>Lire <a id="es-inline" href="#es-name">le dossier</a>.</p>
                    <button id="es-icon" aria-label="Fermer"><svg width="24" height="24"><rect width="24" height="24" fill="#eee" /></svg></button>
                    <style>input { border: 1px solid #eee; background: white; } body { background: white; }</style>
                    </body></html>
                    """);
            Map<String, JsonNode> observations = domObservations(page);
            for (String rule : java.util.List.of("visible-field-name", "visible-button-name", "radio-grouping", "group-legend-name")) {
                assertThat(observations.get(rule).path("suspect").asInt()).as(rule).isEqualTo(1);
                assertThat(observations.get(rule).path("targets").get(0).asInt()).as(rule).isNotNegative();
            }
            assertThat(observations.get("interface-border-contrast").path("targets").get(0).asInt()).isNotNegative();
            assertThat(observations.get("icon-control-contrast").path("suspect").asInt()).isEqualTo(1);
            page.locator("#es-icon rect").evaluate("element => element.setAttribute('fill', 'black')");
            assertThat(domObservations(page).get("icon-control-contrast").path("suspect").asInt()).isZero();
            assertThat(observations.get("inline-link-appearance").path("complete").asBoolean()).isTrue();
            page.locator("#es-name").evaluate("element => element.setAttribute('aria-label', 'Nom complet')");
            page.locator("#es-save").evaluate("element => element.removeAttribute('aria-label')");
            page.locator("#es-group").evaluate("element => element.insertAdjacentHTML('afterbegin', '<legend>Options</legend>')");
            page.locator("#es-first").evaluate("element => { const group = document.createElement('fieldset'); element.before(group); for (const radio of document.querySelectorAll('[name=choice]')) group.append(radio); }");
            observations = domObservations(page);
            for (String rule : java.util.List.of("visible-field-name", "visible-button-name", "radio-grouping")) {
                assertThat(observations.get(rule).path("suspect").asInt()).as(rule).isZero();
            }
            page.locator("#es-inline").evaluate("element => element.style.textDecoration = 'none'");
            assertThat(domObservations(page).get("inline-link-appearance").path("complete").asBoolean()).isFalse();
        }
    }

    @Test
    void focusMovedByAnAnimationRemainsInconclusiveRatherThanFailing() {
        String label = java.util.ResourceBundle.getBundle("i18n.messages", java.util.Locale.ROOT).getString("common.action.confirm");
        try (BrowserContext browserContext = browser.newContext()) {
            Page page = browserContext.newPage();
            page.setContent("<button id=es-moving>" + label + "</button><button id=es-destination>" + label + "</button>");
            page.locator("#es-moving").focus();
            page.evaluate("""
                    () => {
                        const animation = document.getElementById('es-moving').animate(
                            [{transform:'translateX(0)'}, {transform:'translateX(100px)'}], {duration:150, fill:'forwards'});
                        animation.finished.then(() => document.getElementById('es-destination').focus());
                    }
                    """);
            ObjectNode proof = AccessibilityAuditProbes.focusAppearance(page);
            assertThat(proof.path("complete").asBoolean()).isFalse();
            assertThat(proof.path("suspect").asBoolean()).isFalse();
        }
    }

    @Test
    void focusProofMeasuresPixelsRatherThanPermanentShadowsAndRestoresFocus() {
        try (BrowserContext browserContext = browser.newContext()) {
            Page page = browserContext.newPage();
            page.setContent("""
                    <style>button { outline: none; box-shadow: 0 0 2px black; } button:focus { outline: none; }</style>
                    <button id="es-control">Action</button>
                    """);
            page.locator("#es-control").focus();
            ObjectNode proof = AccessibilityAuditProbes.focusAppearance(page);
            assertThat(proof.path("complete").asBoolean()).isTrue();
            assertThat(proof.path("suspect").asBoolean()).isTrue();
            assertThat(page.evaluate("() => document.activeElement.id")).isEqualTo("es-control");
            page.addStyleTag(new Page.AddStyleTagOptions().setContent("button:focus { outline: 3px solid blue; }"));
            proof = AccessibilityAuditProbes.focusAppearance(page);
            assertThat(proof.path("complete").asBoolean()).isTrue();
            assertThat(proof.path("suspect").asBoolean()).isFalse();
            page.locator("body").evaluate("element => element.insertAdjacentHTML('beforeend', '<div id=es-cover style=\"position:fixed;inset:0;background:white\"></div>')");
            proof = AccessibilityAuditProbes.focusAppearance(page);
            assertThat(proof.path("complete").asBoolean()).isFalse();
            assertThat(proof.path("covered").asBoolean()).isTrue();
        }
    }

    @Test
    void interactionProbeDetectsContrastFailureThatOnlyExistsOnHover() throws Exception {
        try (BrowserContext browserContext = browser.newContext()) {
            Page page = browserContext.newPage();
            page.setContent("""
                    <!doctype html><html lang="fr"><head><title>Hover</title>
                    <style>body { background: white; } a { color: black; } a:hover { color: #eee; }</style>
                    </head><body><a id="es-contrast" href="#es-content">Consulter le dossier</a><main id="es-content">Dossier</main></body></html>
                    """);
            domObservations(page);
            ObjectNode probes = AccessibilityAuditProbes.inspect(page);
            boolean hoverFailure = false;
            for (JsonNode rule : probes.path("interactionRules")) {
                if ("hover".equals(rule.path("interaction").asText()) && "color-contrast".equals(rule.path("id").asText())) {
                    hoverFailure = true;
                    assertThat(rule.path("nodes").toString()).contains("#es-contrast");
                }
            }
            assertThat(hoverFailure).isTrue();
            assertThat(probes.path("interactionContrastRuns").asInt()).isPositive();
            assertThat(probes.path("interactionContrastSkipped").asInt()).isPositive();
        }
    }

    @Test
    void additionalProofsDistinguishValidLinksTimingAndPresentationFromUnknownCases() throws Exception {
        try (BrowserContext browserContext = browser.newContext()) {
            Page page = browserContext.newPage();
            page.setContent("<!doctype html><html lang=fr><head><title>proofs</title></head><body><a id=es-link href=/test aria-label='Consulter le dossier'>Consulter</a><font>Text</font></body></html>");
            Map<String, JsonNode> observations = domObservations(page);
            assertThat(observations.get("visible-link-name").path("complete").asBoolean()).isTrue();
            assertThat(observations.get("visible-link-name").path("suspect").asInt()).isZero();
            assertThat(observations.get("presentation-only-elements").path("suspect").asInt()).isEqualTo(1);
            assertThat(observations.get("refresh-delay").path("observed").asInt()).isZero();
            page.locator("#es-link").evaluate("element => element.setAttribute('aria-label', 'Autre action')");
            assertThat(domObservations(page).get("visible-link-name").path("suspect").asInt()).isEqualTo(1);
            page.addStyleTag(new Page.AddStyleTagOptions().setContent("a::before { content: 'Action'; }"));
            assertThat(domObservations(page).get("visible-link-name").path("complete").asBoolean()).isFalse();
            page.locator("head").evaluate("element => element.insertAdjacentHTML('beforeend', '<meta http-equiv=refresh content=72000>')");
            assertThat(domObservations(page).get("refresh-delay").path("suspect").asInt()).isZero();
            page.locator("meta").evaluate("element => element.content = '3600'");
            assertThat(domObservations(page).get("refresh-delay").path("suspect").asInt()).isEqualTo(1);
            page.locator("body").evaluate("element => element.insertAdjacentHTML('beforeend', '<canvas></canvas>')");
            assertThat(domObservations(page).get("refresh-delay").path("complete").asBoolean()).isFalse();
            assertThat(domObservations(page).get("document-alternative-review").path("candidates")).isNotEmpty();
            page.locator("#es-link").evaluate("element => element.innerHTML = '<img alt=Action src=data:,>'");
            assertThat(domObservations(page).get("visible-link-name").path("complete").asBoolean()).isFalse();
        }
    }

    @Test
    void tableProofsRespectSingleAxisHeadersAndKeepUnclassifiedTablesPending() throws Exception {
        try (BrowserContext browserContext = browser.newContext()) {
            Page page = browserContext.newPage();
            page.setContent("""
                    <!doctype html><html lang="fr"><head><title>tables</title></head><body><main>
                    <table id="es-simple"><caption>Records</caption><tr><th>Name</th><th>Value</th></tr><tr><td>A</td><td>B</td></tr></table>
                    </main></body></html>
                    """);
            Map<String, JsonNode> observations = domObservations(page);
            assertThat(observations.get("whole-table-header").path("suspect").asInt()).isZero();
            assertThat(observations.get("whole-table-header").path("complete").asBoolean()).isTrue();
            assertThat(observations.get("complex-table-summary").path("observed").asInt()).isZero();
            assertThat(observations.get("complex-table-summary-exists").path("complete").asBoolean()).isTrue();
            assertThat(observations.get("table-title-association").path("suspect").asInt()).isZero();
            page.locator("table").evaluate("element => element.insertAdjacentHTML('afterbegin', '<tbody hidden><tr><td>Hidden</td><td>Hidden</td></tr></tbody>')");
            observations = domObservations(page);
            assertThat(observations.get("complex-table-summary").path("observed").asInt()).isZero();
            assertThat(observations.get("complex-table-summary").path("complete").asBoolean()).isTrue();
            page.locator("main").evaluate("element => element.innerHTML = '<table id=es-unknown><tr><td colspan=2>Unknown</td></tr></table>'");
            observations = domObservations(page);
            assertThat(observations.get("complex-table-summary").path("complete").asBoolean()).isFalse();
            assertThat(observations.get("complex-table-summary-exists").path("complete").asBoolean()).isFalse();
            assertThat(observations.get("table-title-exists").path("complete").asBoolean()).isFalse();
            page.locator("main").evaluate("element => element.innerHTML = '<table role=presentation><thead><tr><th>Invalid layout</th></tr></thead></table>'");
            assertThat(domObservations(page).get("layout-table-markup").path("suspect").asInt()).isEqualTo(1);
        }
    }

    @Test
    void tableProofsFindMissingRequiredHeadersAndSeparateSummaryPresenceFromRelevance() throws Exception {
        try (BrowserContext browserContext = browser.newContext()) {
            Page page = browserContext.newPage();
            page.setContent("""
                    <!doctype html><html lang="fr"><head><title>headers</title></head><body><main>
                    <table><tr><th id="es-c0">Name</th><th id="es-c1">Value</th></tr>
                    <tr><th id="es-r1">Record</th><td id="es-value">5</td></tr></table>
                    </main></body></html>
                    """);
            assertThat(domObservations(page).get("table-cell-headers").path("suspect").asInt()).isPositive();
            page.locator("#es-c0").evaluate("element => element.setAttribute('role', 'columnheader')");
            page.locator("#es-c1").evaluate("element => element.setAttribute('role', 'columnheader')");
            page.locator("#es-r1").evaluate("element => element.setAttribute('role', 'rowheader')");
            assertThat(domObservations(page).get("table-cell-headers").path("suspect").asInt()).isZero();
            page.locator("th[role]").evaluateAll("elements => elements.forEach(element => element.removeAttribute('role'))");
            page.locator("#es-r1").evaluate("element => element.setAttribute('headers', 'es-c0')");
            page.locator("#es-value").evaluate("element => element.setAttribute('headers', 'es-c1 es-r1')");
            assertThat(domObservations(page).get("table-cell-headers").path("suspect").asInt()).isZero();
            page.locator("#es-value").evaluate("element => element.setAttribute('headers', 'es-missing')");
            assertThat(domObservations(page).get("table-cell-headers").path("suspect").asInt()).isPositive();
            page.locator("main").evaluate("element => element.innerHTML = '<table><tr><th scope=colgroup colspan=2>Group</th></tr><tr><td>A</td><td>B</td></tr></table>'");
            Map<String, JsonNode> observations = domObservations(page);
            assertThat(observations.get("complex-table-summary").path("suspect").asInt()).isEqualTo(1);
            assertThat(observations.get("complex-table-summary-exists").path("observed").asInt()).isZero();
            page.locator("table").evaluate("element => element.insertAdjacentHTML('afterbegin', '<caption>Rows list records; columns list values.</caption>')");
            observations = domObservations(page);
            assertThat(observations.get("complex-table-summary").path("suspect").asInt()).isZero();
            assertThat(observations.get("complex-table-summary-exists").path("observed").asInt()).isEqualTo(1);
            page.locator("main").evaluate("element => element.innerHTML = '<table><tr><th scope=col>Name</th><th scope=col>Value</th></tr><tr><th scope=col role=rowheader>Record</th><td>5</td></tr></table>'");
            observations = domObservations(page);
            assertThat(observations.get("table-header-scope").path("suspect").asInt()).isEqualTo(1);
            assertThat(observations.get("table-header-role").path("suspect").asInt()).isZero();
        }
    }

    @Test
    void declaredColorsDoNotUseBrowserDefaultsAndRegionCoverageIncludesUnmarkedContent() throws Exception {
        try (BrowserContext browserContext = browser.newContext()) {
            Page page = browserContext.newPage();
            page.setContent("""
                    <!doctype html><html lang="fr"><head><title>regions</title><style>body { color: #111; }</style></head><body>
                    <header>Header</header><main><p>Content</p></main><footer>Footer</footer>
                    </body></html>
                    """);
            Map<String, JsonNode> observations = domObservations(page);
            assertThat(observations.get("declared-text-background").path("suspect").asInt()).isPositive();
            assertThat(observations.get("declared-text-background").path("complete").asBoolean()).isTrue();
            assertThat(observations.get("document-region-structure").path("complete").asBoolean()).isTrue();
            assertThat(observations.get("region-access").path("complete").asBoolean()).isTrue();
            page.addStyleTag(new Page.AddStyleTagOptions().setContent("body { background-color: white; }"));
            assertThat(domObservations(page).get("declared-text-background").path("suspect").asInt()).isZero();
            page.evaluate("() => document.body.append('Unclassified information')");
            observations = domObservations(page);
            assertThat(observations.get("document-region-structure").path("complete").asBoolean()).isFalse();
            assertThat(observations.get("region-access").path("complete").asBoolean()).isFalse();
            page.addStyleTag(new Page.AddStyleTagOptions().setContent("p:hover { color: red; }"));
            assertThat(domObservations(page).get("declared-text-background").path("complete").asBoolean()).isFalse();
        }
    }

    @Test
    void skipLinkProofRequiresRealKeyboardActivationAndDoesNotAcceptPreventedNavigation() {
        try (BrowserContext browserContext = browser.newContext()) {
            Page page = browserContext.newPage();
            page.route("http://rgaa.test/**", route -> route.fulfill(new com.microsoft.playwright.Route.FulfillOptions()
                    .setContentType("text/html").setBody("<!doctype html><html lang=fr><head><base href=/><title>skip</title></head><body><a id=es-skip href=/skip#es-main>Skip</a><main id=es-main tabindex=-1><button id=es-inside>Action</button></main></body></html>")));
            page.navigate("http://rgaa.test/skip");
            assertThat(AccessibilityAuditProbes.inspect(page).path("skipLink").path("complete").asBoolean()).isTrue();
            assertThat(page.url()).isEqualTo("http://rgaa.test/skip");
            page.locator("#es-skip").evaluate("element => element.addEventListener('click', event => event.preventDefault())");
            assertThat(AccessibilityAuditProbes.inspect(page).path("skipLink").path("complete").asBoolean()).isFalse();
            assertThat(AccessibilityAuditProbes.skipLink(page).path("reason").asText()).isEqualTo("skip-activation-failed");
        }
    }

    @Test
    void skipLinkSupportsAnAnchorImmediatelyBeforeMainAndReportsTheFailedStep() {
        try (BrowserContext browserContext = browser.newContext()) {
            Page page = browserContext.newPage();
            page.setContent("<!doctype html><html><body><main>Content</main></body></html>");
            assertThat(AccessibilityAuditProbes.skipLink(page).path("reason").asText()).isEqualTo("skip-no-link");
            page.setContent("<!doctype html><html><body><a href=#missing>Skip</a><main>Content</main></body></html>");
            assertThat(AccessibilityAuditProbes.skipLink(page).path("reason").asText()).isEqualTo("skip-no-target");
            page.setContent("<!doctype html><html><body><a id=es-skip href=#es-target>Skip</a><span id=es-target tabindex=-1></span><main id=es-custom-main>Content</main></body></html>");
            assertThat(AccessibilityAuditProbes.skipLink(page).path("complete").asBoolean()).isTrue();
            page.locator("#es-skip").evaluate("element => element.style.display = 'none'");
            assertThat(AccessibilityAuditProbes.skipLink(page).path("complete").asBoolean()).isFalse();
            page.locator("#es-skip").evaluate("element => { element.style.display = ''; element.addEventListener('focus', () => document.querySelector('#es-target').focus()); }");
            assertThat(AccessibilityAuditProbes.skipLink(page).path("reason").asText()).isEqualTo("skip-focus-blocked");
        }
    }

    @Test
    void skipLinkSupportsTargetsInsideMainAndFocusOnTheirControls() {
        try (BrowserContext browserContext = browser.newContext()) {
            Page page = browserContext.newPage();
            for (String focusTarget : java.util.List.of("es-target", "es-action")) {
                page.setContent("<!doctype html><html><body><a id=es-skip href=#es-target>Skip</a>"
                        + "<nav><button>Navigation</button></nav><main><section id=es-target tabindex=-1>"
                        + "<button id=es-action>Action</button></section></main></body></html>");
                page.locator("#es-skip").evaluate("""
                        (element, focusTarget) => element.addEventListener('click', event => {
                            event.preventDefault();
                            document.getElementById(focusTarget).focus();
                        })
                        """, focusTarget);
                assertThat(AccessibilityAuditProbes.skipLink(page).path("complete").asBoolean()).isTrue();
                com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(page.locator("#" + focusTarget)).isFocused();
            }
        }
    }

    @Test
    void ordinaryLinksInsideMainDoNotProveThePresenceOfASkipLink() {
        try (BrowserContext browserContext = browser.newContext()) {
            Page page = browserContext.newPage();
            page.setContent("<!doctype html><html><body><main><a href=#es-target>Section</a>"
                    + "<section id=es-target tabindex=-1>Content</section></main></body></html>");
            assertThat(AccessibilityAuditProbes.skipLink(page).path("complete").asBoolean()).isFalse();
        }
    }

    @Test
    void windowObservationDistinguishesScriptOpeningFromUserActivation() {
        try (BrowserContext browserContext = browser.newContext()) {
            Page page = browserContext.newPage();
            AccessibilityAuditProbes.trackWindows(page);
            page.route("http://rgaa.test/**", route -> route.fulfill(new com.microsoft.playwright.Route.FulfillOptions()
                    .setContentType("text/html").setBody("<!doctype html><html lang=fr><head><title>windows</title></head><body><button id=es-open onclick=\"window.open('about:blank')\">Open</button><script>addEventListener('load', () => window.open('about:blank'))</script></body></html>")));
            Page automatic = page.waitForPopup(() -> page.navigate("http://rgaa.test/windows"));
            automatic.close();
            Page requested = page.waitForPopup(() -> page.locator("#es-open").click());
            requested.close();
            JsonNode windows = AccessibilityAuditProbes.inspect(page).path("windows");
            assertThat(windows.path("automatic").asInt()).as("Observed openings: %s", windows).isEqualTo(1);
            assertThat(windows.path("user").asInt()).as("Observed openings: %s", windows).isEqualTo(1);
            assertThat(windows.path("unknown").asInt()).isZero();
        }
    }

    @Test
    void pointerProofInspectsDelegatedListenersAndDoesNotFailPressHandlersAutomatically() {
        try (BrowserContext browserContext = browser.newContext()) {
            Page page = browserContext.newPage();
            AccessibilityAuditProbes.trackWindows(page);
            page.route("http://rgaa.test/**", route -> route.fulfill(new com.microsoft.playwright.Route.FulfillOptions()
                    .setContentType("text/html").setBody("<!doctype html><html lang=fr><head><title>pointer</title></head><body><button id=es-native>Native</button></body></html>")));
            page.navigate("http://rgaa.test/pointer");
            JsonNode pointer = AccessibilityAuditProbes.inspect(page).path("pointerRelease");
            assertThat(pointer.path("complete").asBoolean()).isTrue();
            assertThat(pointer.path("pressHandlers").asInt(-1)).isZero();
            assertThat(pointer.path("uncoveredControls").asInt(-1)).isZero();
            page.evaluate("() => document.addEventListener('pointerdown', () => {})");
            pointer = AccessibilityAuditProbes.inspect(page).path("pointerRelease");
            assertThat(pointer.path("pressHandlers").asInt()).isPositive();
            assertThat(pointer.has("status")).isFalse();
        }
    }

    private Map<String, JsonNode> domObservations(Page page) throws Exception {
        Map<String, JsonNode> observations = new HashMap<>();
        for (JsonNode observation : inspectDom(page)) observations.put(observation.path("id").asText(), observation);
        return observations;
    }

    @Test
    void referenceMatchesEnabledRulesOfTheConfiguredAxeVersion() throws Exception {
        try (BrowserContext browserContext = browser.newContext()) {
            Page page = browserContext.newPage();
            page.setContent("<!doctype html><html lang=fr><head><title>rules</title></head><body></body></html>");
            inspectDom(page);
            ObjectMapper mapper = new ObjectMapper();
            JsonNode actual = mapper.readTree((String) page.evaluate("() => JSON.stringify({version: axe.version, rules: axe.getRules(['RGAAv4']).filter(rule => rule.enabled)})"));
            ObjectNode mapping = mapper.createObjectNode();
            for (JsonNode rule : actual.path("rules")) {
                for (JsonNode tag : rule.path("tags")) {
                    if (tag.asText().matches("RGAA-[0-9]+\\.[0-9]+\\.[0-9]+")) {
                        mapping.withArray(tag.asText().substring(5)).add(rule.path("ruleId").asText());
                    }
                }
            }
            try (java.io.InputStream input = new ClassPathResource("accessibility/rgaa/criteria.json").getInputStream()) {
                JsonNode reference = mapper.readTree(input).path("reference");
                assertThat(reference.path("axeVersion").asText()).isEqualTo(actual.path("version").asText());
                assertThat(reference.path("axeRules")).isEqualTo(mapping);
            }
        }
    }

    @Test
    void structuralObservationsIdentifyDefectsWithoutClaimingFullConformance() throws Exception {
        try (BrowserContext browserContext = browser.newContext()) {
            Page page = browserContext.newPage();
            page.setContent("""
                    <!doctype html><html lang="fr"><head><title>checks</title></head><body>
                    <main><img src="missing"><iframe></iframe><input id="es-unlabelled">
                    <fieldset><input type="radio" name="x"></fieldset>
                    <a href="#missing"></a><div id="es-duplicate"></div><div id="es-duplicate"></div>
                    <table><tr><td>cell</td></tr></table><button aria-label="valid"></button>
                    <button style="background:white;border:1px solid #ddd">contrast</button>
                    </main></body></html>
                    """);
            JsonNode observations = inspectDom(page);
            Map<String, Integer> suspects = new HashMap<>();
            for (JsonNode observation : observations) {
                suspects.put(observation.path("id").asText(), observation.path("suspect").asInt());
                assertThat(observation.has("status")).isFalse();
                assertThat(observation.has("html")).isFalse();
            }
            assertThat(suspects).containsEntry("frame-title", 1).containsEntry("duplicate-id", 2)
                    .containsEntry("fieldset-legend", 1).containsEntry("skip-link-target", 1)
                    .containsEntry("table-headers", 0).containsEntry("table-classification", 1).containsEntry("document-language", 0);
            assertThat(suspects.get("field-label")).isGreaterThanOrEqualTo(1);
            assertThat(suspects.get("interface-border-contrast")).isGreaterThanOrEqualTo(1);
        }
    }

    @Test
    void namesUseImagesReferencesAndHiddenContentAndStructuralTestsHaveExplicitCoverage() throws Exception {
        try (BrowserContext browserContext = browser.newContext()) {
            Page page = browserContext.newPage();
            page.setContent("""
                    <!doctype html><html lang="fr"><head><title>names</title></head><body><main>
                    <h2 id="es-name-image"><img alt="Illustration"></h2>
                    <h2 id="es-name-svg"><svg role="img"><title>Illustration</title></svg></h2>
                    <span id="es-hidden-name" hidden>Reference</span>
                    <h2 id="es-name-reference" aria-labelledby="es-missing es-hidden-name"></h2>
                    <h2 id="es-name-empty"><span aria-hidden="true">Hidden</span></h2>
                    <a id="es-name-link" href="#es-name-image"><img alt="Illustration"></a>
                    <a id="es-name-empty-link" href="#es-name-image"><span aria-hidden="true">Hidden</span></a>
                    <label for="es-name-field">Label</label><input id="es-name-field">
                    <label><img alt="Label"><input id="es-name-implicit"></label>
                    <input id="es-name-referenced" aria-labelledby="es-missing es-hidden-name">
                    <input id="es-name-placeholder" placeholder="Placeholder">
                    <input id="es-name-broken" aria-labelledby="es-missing" placeholder="Placeholder">
                    <label for="es-name-absent">Orphan</label>
                    <select id="es-name-select" aria-label="Choice">
                    <optgroup label="Group"><option>One</option></optgroup>
                    <optgroup><option>Two</option></optgroup></select>
                    </main></body></html>
                    """);
            Map<String, JsonNode> observations = new HashMap<>();
            for (JsonNode observation : inspectDom(page)) {
                observations.put(observation.path("id").asText(), observation);
            }
            assertThat(observations.get("heading-name").path("suspect").asInt()).isEqualTo(1);
            assertThat(observations.get("link-name").path("suspect").asInt()).isEqualTo(1);
            assertThat(observations.get("field-label").path("suspect").asInt()).isEqualTo(2);
            assertThat(observations.get("field-label").path("complete").asBoolean()).isFalse();
            assertThat(observations.get("label-association").path("suspect").asInt()).isEqualTo(1);
            assertThat(observations.get("option-group-label").path("suspect").asInt()).isEqualTo(1);
            page.locator("#es-name-select").evaluate("element => element.remove()");
            for (JsonNode observation : inspectDom(page)) {
                if ("field-label".equals(observation.path("id").asText())) {
                    assertThat(observation.path("complete").asBoolean()).isTrue();
                }
            }
        }
    }

    @Test
    void scrollProofClearsOnlyRegionsReachedByTabAndScrollableOnEveryAxis() throws Exception {
        try (BrowserContext browserContext = browser.newContext()) {
            Page page = browserContext.newPage();
            page.setContent("""
                    <!doctype html><html lang=fr><body><button id=es-before>Before</button>
                    <div id=es-native style="width:100px;height:60px;overflow:auto"><div id=es-native-content style="width:400px;height:250px">Native scroll</div></div>
                    <div id=es-blocked style="width:100px;height:60px;overflow:auto"><div id=es-blocked-content style="width:400px;height:250px">Blocked scroll content extends outside the viewport</div></div>
                    <div id=es-partial style="width:100px;height:60px;overflow:auto"><div id=es-partial-content style="width:400px;height:250px">Horizontal only</div></div>
                    <div id=es-unreachable tabindex=-1 style="width:100px;height:60px;overflow:auto"><div id=es-unreachable-content style="width:400px;height:250px">Not in Tab order</div></div>
                    <div id=es-explicit tabindex=0 style="width:100px;height:60px;overflow:auto"><div id=es-explicit-content style="width:400px;height:250px">Explicit focus</div></div>
                    <input id=es-value type=number value=5><button id=es-after>After</button></body></html>
                    """);
            page.evaluate("""
                    () => {
                        document.getElementById('es-blocked').addEventListener('keydown', event => {
                            if (event.key.startsWith('Arrow')) event.preventDefault();
                        });
                        document.getElementById('es-partial').addEventListener('keydown', event => {
                            if (['ArrowDown', 'ArrowUp'].includes(event.key)) event.preventDefault();
                        });
                    }
                    """);
            page.locator("#es-native").evaluate("e => e.scrollTo({left: 45, top: 20, behavior: 'instant'})");
            page.locator("#es-before").focus();
            JsonNode original = axeResult(page, "scrollable-region-focusable");
            assertThat(original.path("violations").toString()).contains("#es-native", "#es-blocked", "#es-partial", "#es-unreachable");
            String originalJson = original.toString();
            JsonNode resolved = AccessibilityAuditProbes.resolveScrollableRegions(page, original);
            assertThat(original.toString()).isEqualTo(originalJson);
            assertThat(resolved.path("incomplete").toString()).contains("#es-native", "keyboardScrollVerified", "requiresCompatibilityReview");
            assertThat(resolved.path("incomplete").size()).isEqualTo(1);
            assertThat(resolved.path("passes")).isEqualTo(original.path("passes"));
            assertThat(resolved.path("violations").toString()).contains("#es-blocked", "#es-partial", "#es-unreachable")
                    .doesNotContain("#es-native");
            assertThat(resolved.path("scrollAssessments").toString()).contains("failureSummary", "ArrowRight", "ArrowDown");
            for (JsonNode proof : resolved.path("scrollAssessments")) {
                if ("#es-partial".equals(proof.path("originalNode").path("target").get(0).asText())) {
                    assertThat(proof.path("horizontal").path("moved").asBoolean()).isTrue();
                    assertThat(proof.path("vertical").path("moved").asBoolean()).isFalse();
                }
            }
            assertThat(page.evaluate("() => document.activeElement.id")).isEqualTo("es-before");
            assertThat(page.locator("#es-native").evaluate("e => [e.scrollLeft, e.scrollTop]")).isEqualTo(java.util.List.of(45, 20));
            assertThat(page.locator("#es-value").inputValue()).isEqualTo("5");
        }
    }

    @Test
    void emptyTableHeaderOverflowRequiresKeyboardProofAndKeepsCompatibilityReview() throws Exception {
        try (BrowserContext browserContext = browser.newContext()) {
            Page page = browserContext.newPage();
            page.setContent("""
                    <!doctype html><html lang=fr><body><button id=es-before>Before</button>
                    <div id=es-native-table style="width:100px;overflow:auto">
                    <table style="width:600px"><thead><tr><th>Scope</th><th>Recipient</th><th>Period</th><th>Actions</th></tr></thead><tbody></tbody></table></div>
                    <div id=es-unreachable-table tabindex=-1 style="width:100px;overflow:auto">
                    <table style="width:600px"><thead><tr><th>Scope</th><th>Recipient</th><th>Period</th><th>Actions</th></tr></thead><tbody></tbody></table></div>
                    <button id=es-after>After</button></body></html>
                    """);
            page.locator("#es-before").focus();
            JsonNode raw = axeResult(page, "scrollable-region-focusable");
            assertThat(raw.path("violations").toString()).contains("#es-native-table", "#es-unreachable-table");
            String original = raw.toString();
            JsonNode resolved = AccessibilityAuditProbes.resolveScrollableRegions(page, raw);
            assertThat(raw.toString()).isEqualTo(original);
            assertThat(resolved.path("passes")).isEqualTo(raw.path("passes"));
            assertThat(resolved.path("violations").toString()).contains("#es-unreachable-table").doesNotContain("#es-native-table");
            assertThat(resolved.path("incomplete").toString()).contains("#es-native-table", "keyboardScrollVerified", "requiresCompatibilityReview");
            assertThat(resolved.path("scrollAssessments").toString()).contains("ArrowRight");
            assertThat(page.evaluate("() => document.activeElement.id")).isEqualTo("es-before");
            assertThat(page.locator("#es-native-table").evaluate("e => e.scrollLeft")).isEqualTo(0);
            page.evaluate("() => new Promise(resolve => requestAnimationFrame(() => requestAnimationFrame(resolve)))");
            assertThat(page.locator("#es-native-table").evaluate("e => e.scrollLeft")).isEqualTo(0);
        }
    }

    @Test
    void scrollProofChecksTheOppositeArrowAtAnRtlBoundary() throws Exception {
        try (BrowserContext browserContext = browser.newContext()) {
            Page page = browserContext.newPage();
            page.setContent("""
                    <!doctype html><html lang=fr><body><button id=es-before>Before</button>
                    <div id=es-rtl dir=rtl style="width:100px;height:60px;overflow:auto"><div id=es-rtl-content style="width:400px;height:250px">RTL scroll</div></div>
                    </body></html>
                    """);
            ObjectNode original = new ObjectMapper().createObjectNode();
            original.putArray("passes");
            original.putArray("incomplete");
            original.putArray("violations").addObject().put("id", "scrollable-region-focusable")
                    .putArray("nodes").addObject().putArray("target").add("#es-rtl");
            JsonNode resolved = AccessibilityAuditProbes.resolveScrollableRegions(page, original);
            assertThat(resolved.path("violations").isEmpty()).isTrue();
            assertThat(resolved.path("incomplete").toString()).contains("#es-rtl");
            assertThat(resolved.path("scrollAssessments").toString()).contains("ArrowLeft");
            assertThat(page.locator("#es-rtl").evaluate("e => e.scrollLeft")).isEqualTo(0);
        }
    }

    @Test
    void canvasLabelsRemainReviewSignalsWithoutFailingFormFieldAssociation() throws Exception {
        try (BrowserContext browserContext = browser.newContext()) {
            Page page = browserContext.newPage();
            page.setContent("""
                    <!doctype html><html lang=fr><body>
                    <label for=es-canvas>Draw</label><canvas id=es-canvas></canvas>
                    <label for=es-generic>Generic</label><div id=es-generic>Text</div>
                    <label for=es-valid>Name</label><input id=es-valid>
                    <label for=es-missing>Broken</label><input id=es-other>
                    </body></html>
                    """);
            Map<String, JsonNode> observations = domObservations(page);
            assertThat(observations.get("label-association").path("observed").asInt()).isEqualTo(2);
            assertThat(observations.get("label-association").path("suspect").asInt()).isEqualTo(1);
            assertThat(observations.get("label-target-review").path("suspect").asInt()).isEqualTo(2);
            assertThat(observations.get("label-target-review").path("complete").asBoolean()).isFalse();
            assertThat(observations.get("field-label").path("suspect").asInt()).isEqualTo(1);
            ObjectNode scan = new ObjectMapper().createObjectNode();
            scan.set("observations", inspectDom(page));
            RgaaAuditService rgaaAuditService = new RgaaAuditService(new ObjectMapper(), null, "target/rgaa-probe-review-tests");
            assertThat(rgaaAuditService.testAssessment(scan, "11.1.2").path("status").asText()).isEqualTo("nonconform");
            page.locator("label[for=es-missing]").evaluate("e => e.remove()");
            scan.set("observations", inspectDom(page));
            assertThat(rgaaAuditService.testAssessment(scan, "11.1.2").path("status").asText()).isEqualTo("pending");
        }
    }

    @Test
    void formAssociatedCustomElementsUseTheNativeLabelControlEvenWithoutLabelsProperty() throws Exception {
        try (BrowserContext browserContext = browser.newContext()) {
            Page page = browserContext.newPage();
            page.setContent("""
                    <!doctype html><html lang=fr><body><label for=es-custom>Custom</label><es-field id=es-custom></es-field>
                    <script>customElements.define('es-field', class extends HTMLElement {
                        static formAssociated = true;
                        constructor() { super(); this.attachInternals(); }
                    });</script></body></html>
                    """);
            Map<String, JsonNode> observations = domObservations(page);
            assertThat(observations.get("label-association").path("observed").asInt()).isEqualTo(1);
            assertThat(observations.get("label-association").path("suspect").asInt()).isZero();
            assertThat(observations.get("label-target-review").path("observed").asInt()).isZero();
        }
    }

    @Test
    void presentationChecksRespectAllowedAttributesAndHtml5Underlining() throws Exception {
        try (BrowserContext browserContext = browser.newContext()) {
            Page page = browserContext.newPage();
            page.setContent("""
                    <!doctype html><html lang="fr"><head><title>presentation</title></head><body><main>
                    <img alt="" width="10" height="10"><canvas width="10" height="10"></canvas>
                    <svg width="10" height="10"><rect width="10" height="10" /></svg>
                    <select size="2"><option>One</option></select><u>Text</u>
                    </main></body></html>
                    """);
            for (JsonNode observation : inspectDom(page)) {
                if (observation.path("id").asText().endsWith("-complete")) {
                    assertThat(observation.path("suspect").asInt()).isZero();
                }
            }
            page.evaluate("() => document.querySelector('main').insertAdjacentHTML('beforeend', '<font color=red>Text</font><div id=es-presentation-invalid width=10>Text</div>')");
            Map<String, Integer> suspects = new HashMap<>();
            for (JsonNode observation : inspectDom(page)) {
                suspects.put(observation.path("id").asText(), observation.path("suspect").asInt());
            }
            assertThat(suspects).containsEntry("presentation-tags-complete", 1)
                    .containsEntry("presentation-attributes-complete", 2);
        }
    }

    private JsonNode inspectDom(Page page) throws Exception {
        loadAxe(page);
        return new ObjectMapper().valueToTree(page.evaluate(new ClassPathResource("accessibility/rgaa/dom-checks.js")
                .getContentAsString(StandardCharsets.UTF_8)));
    }

    private void loadAxe(Page page) throws Exception {
        String axeDirectory = "static/vendor/axe-core/";
        page.addScriptTag(new Page.AddScriptTagOptions().setContent(new ClassPathResource(axeDirectory + "axe.min.js")
                .getContentAsString(StandardCharsets.UTF_8)));
    }

    private JsonNode axeResult(Page page, String rule) throws Exception {
        loadAxe(page);
        return new ObjectMapper().valueToTree(page.evaluate(
                "async rule => await axe.run(document, {runOnly: {type: 'rule', values: [rule]}})", rule));
    }

    @Test
    void formInventoriesSeparateButtonsFieldsAndLabelledOptionGroups() {
        try (BrowserContext browserContext = browser.newContext()) {
            Page page = browserContext.newPage();
            page.setContent("<!doctype html><html lang=fr><body><button id=es-probe-button>A</button></body></html>");
            JsonNode inventory = AccessibilityAuditProbes.inspect(page).path("testInventory");
            assertThat(inventory.path("11.3.1").asInt(-1)).isZero();
            assertThat(inventory.path("11.10.1").asInt(-1)).isZero();
            assertThat(inventory.path("11.8.3").asInt(-1)).isZero();
            assertThat(inventory.path("11.9.1").asInt()).isEqualTo(1);
            page.setContent("""
                    <!doctype html><html lang=fr><body>
                    <input type=hidden><input type=submit value=A><input type=checkbox aria-label=A>
                    <div id=es-probe-search role="searchbox textbox" aria-label=A tabindex=0></div>
                    <div id=es-probe-editor contenteditable=true aria-label=A></div>
                    <select aria-label=A><optgroup label=A><option>A</option></optgroup></select>
                    </body></html>
                    """);
            inventory = AccessibilityAuditProbes.inspect(page).path("testInventory");
            assertThat(inventory.path("11.3.1").asInt()).isEqualTo(4);
            assertThat(inventory.path("11.10.1").asInt()).isEqualTo(4);
            assertThat(inventory.path("11.8.3").asInt()).isEqualTo(1);
        }
    }

    @Test
    void crypticContentObservationsDoNotMistakeEveryLinkForCrypticContent() throws Exception {
        try (BrowserContext browserContext = browser.newContext()) {
            Page page = browserContext.newPage();
            page.setContent("<!doctype html><html lang=fr><body><a href=/document.pdf>Document</a><p>Texte</p></body></html>");
            assertThat(domObservations(page).get("cryptic-content-review").path("observed").asInt()).isZero();
            page.locator("body").evaluate("element => element.insertAdjacentHTML('beforeend', '<p>:-)</p><p>😀</p><pre>--&gt;</pre>')");
            JsonNode observation = domObservations(page).get("cryptic-content-review");
            assertThat(observation.path("observed").asInt()).isEqualTo(3);
            assertThat(observation.path("complete").asBoolean()).isFalse();
        }
    }

    @Test
    void probesMeasureClippingAndRestoreStylesFocusAndScroll() {
        try (BrowserContext browserContext = browser.newContext()) {
            Page page = browserContext.newPage();
            page.setContent("""
                    <!DOCTYPE html><html lang="fr"><head><title>probe-fixture</title></head><body>
                    <button id="es-probe-first">A</button><button id="es-probe-second">B</button>
                    <div id="es-probe-clipped" style="font-size:12px;line-height:12px;height:12px;overflow:hidden">probe-fixture</div>
                    <div id="es-probe-tall" style="height:3000px"></div>
                    <dialog id="es-probe-css-content" style="display:block">probe-fixture</dialog>
                    <svg width="1" height="1"><defs><inkscape:path-effect /></defs></svg>
                    </body></html>
                    """);
            page.locator("#es-probe-first").focus();
            ObjectNode observation = AccessibilityAuditProbes.inspect(page);
            assertThat(observation.path("testFingerprints").size()).isEqualTo(258);
            assertThat(observation.path("inventory").path("complete").asBoolean()).isTrue();
            assertThat(observation.path("inventory").path("temporalMedia").asInt()).isZero();
            assertThat(observation.path("testInventory").path("1.1.2").asInt(-1)).isZero();
            assertThat(observation.path("inventory").path("forms").asInt()).isEqualTo(2);
            assertThat(observation.path("reverseSamples").asInt()).isPositive();
            assertThat(observation.path("stylesDisabled").path("lostText").asInt()).isPositive();
            assertThat(page.locator("#es-probe-css-content").evaluate("element => element.style.display")).isEqualTo("block");
            assertThat(observation.path("textSpacing").path("after").path("clipped").asInt())
                    .isGreaterThan(observation.path("textSpacing").path("before").path("clipped").asInt());
            assertThat(page.evaluate("() => getComputedStyle(document.getElementById('es-probe-clipped')).fontSize")).isEqualTo("12px");
            assertThat(page.evaluate("() => document.activeElement.id")).isEqualTo("es-probe-first");
            assertThat(page.evaluate("() => window.scrollY")).isEqualTo(0);
            assertThat(page.locator("style").count()).isZero();
            page.evaluate("() => document.getElementById('es-probe-tall').attachShadow({mode: 'open'}).innerHTML = '<button>fixture</button>'");
            assertThat(AccessibilityAuditProbes.inspect(page).path("inventory").path("complete").asBoolean()).isFalse();
        }
    }
}
