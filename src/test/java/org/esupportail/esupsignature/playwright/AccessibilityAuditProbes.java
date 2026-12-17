package org.esupportail.esupsignature.playwright;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.google.gson.JsonObject;
import com.microsoft.playwright.ElementHandle;
import com.microsoft.playwright.JSHandle;
import com.microsoft.playwright.Page;

import java.util.LinkedHashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import javax.imageio.ImageIO;
import com.microsoft.playwright.options.ScreenshotAnimations;
import com.microsoft.playwright.options.ScreenshotCaret;

/** Bounded browser observations; these do not prove full RGAA conformance. */
public class AccessibilityAuditProbes {
    /** Keep native keyboard evidence without claiming cross-browser conformance. */
    static JsonNode resolveScrollableRegions(Page page, JsonNode results) {
        ObjectNode resolved = results.deepCopy();
        ObjectNode rule = null;
        for (JsonNode violation : resolved.path("violations")) {
            if ("scrollable-region-focusable".equals(violation.path("id").asText())) {
                rule = (ObjectNode) violation;
                break;
            }
        }
        if (rule == null) return resolved;
        ObjectMapper mapper = new ObjectMapper();
        Map<ElementHandle, ObjectNode> candidates = new LinkedHashMap<>();
        ArrayNode assessments = resolved.putArray("scrollAssessments");
        ArrayNode passed = mapper.createArrayNode();
        String document = page.url().split("#", 2)[0];
        JSHandle state = page.evaluateHandle("""
                () => ({focus: document.activeElement, visited: new WeakSet(), scroll:
                    Array.from(document.querySelectorAll('*'))
                        .filter(e => e.scrollWidth > e.clientWidth || e.scrollHeight > e.clientHeight)
                        .map(e => ({element: e, left: e.scrollLeft, top: e.scrollTop}))})
                """);
        RuntimeException initialFailure = null;
        try {
            for (JsonNode node : rule.path("nodes")) {
                ObjectNode assessment = assessments.addObject().put("reachedByTab", false).put("passed", false);
                assessment.set("originalNode", node.deepCopy());
                if (node.path("target").size() != 1 || !node.path("target").get(0).isTextual()) continue;
                ElementHandle element = page.querySelector(node.path("target").get(0).asText());
                if (element != null) candidates.put(element, assessment);
            }
            if (!candidates.isEmpty()) page.evaluate("() => document.activeElement.blur()");
            for (int step = 0; step < 250 && passed.size() < candidates.size(); step++) {
                page.keyboard().press("Tab");
                if (!page.url().split("#", 2)[0].equals(document)) break;
                boolean repeated = Boolean.TRUE.equals(state.evaluate("""
                        state => {
                            const element = document.activeElement;
                            if (element === document.body || element === document.documentElement) return false;
                            if (state.visited.has(element)) return true;
                            state.visited.add(element);
                            return false;
                        }
                        """));
                if (repeated) break;
                for (Map.Entry<ElementHandle, ObjectNode> candidate : candidates.entrySet()) {
                    ElementHandle element = candidate.getKey();
                    ObjectNode assessment = candidate.getValue();
                    if (assessment.path("reachedByTab").asBoolean()
                            || !Boolean.TRUE.equals(element.evaluate("e => e.isConnected && document.activeElement === e"))) continue;
                    assessment.put("reachedByTab", true);
                    JsonNode dimensions = mapper.valueToTree(element.evaluate("""
                            e => ({safe: !e.isContentEditable && !e.matches('a, button, input, select, textarea, summary')
                                && (!e.getAttribute('role') || ['region', 'group'].includes(e.getAttribute('role'))),
                                horizontal: e.scrollWidth > e.clientWidth + 1,
                                vertical: e.scrollHeight > e.clientHeight + 1})
                            """));
                    assessment.set("dimensions", dimensions);
                    if (!dimensions.path("safe").asBoolean()
                            || (!dimensions.path("horizontal").asBoolean() && !dimensions.path("vertical").asBoolean())) continue;
                    boolean accessible = true;
                    for (String axis : new String[]{"horizontal", "vertical"}) {
                        if (dimensions.path(axis).asBoolean()) {
                            ObjectNode proof = keyboardScroll(page, element, axis);
                            assessment.set(axis, proof);
                            accessible = accessible && proof.path("moved").asBoolean();
                        }
                    }
                    if (accessible) {
                        assessment.put("passed", true);
                        passed.add(assessment.path("originalNode"));
                    }
                }
            }
        } catch (RuntimeException exception) {
            initialFailure = exception;
            throw exception;
        } finally {
            cleanup(initialFailure, () -> {
                if (page.url().split("#", 2)[0].equals(document)) {
                    // Arrow keys animate scrolling beyond the first observed movement.
                    // Wait for every captured scroll position to settle before restoring it.
                    page.waitForFunction("""
                            state => {
                                const positions = state.scroll.map(position =>
                                    [position.element.scrollLeft, position.element.scrollTop]);
                                const now = performance.now();
                                if (!state.lastPositions || positions.some((position, index) =>
                                        position[0] !== state.lastPositions[index][0]
                                        || position[1] !== state.lastPositions[index][1])) {
                                    state.lastPositions = positions;
                                    state.lastMovement = now;
                                }
                                return now - state.lastMovement >= 100;
                            }
                            """, state, new Page.WaitForFunctionOptions().setTimeout(3_000));
                    state.evaluate("""
                        state => {
                            if (state.focus.isConnected && state.focus !== document.body && state.focus !== document.documentElement) {
                                state.focus.focus({preventScroll: true});
                            } else document.activeElement.blur();
                            for (const position of state.scroll) {
                                if (position.element.isConnected) position.element.scrollTo({left: position.left, top: position.top, behavior: 'instant'});
                            }
                        }
                        """);
                }
            }, state::dispose, () -> candidates.keySet().forEach(ElementHandle::dispose));
        }
        if (!passed.isEmpty()) {
            ArrayNode remaining = mapper.createArrayNode();
            for (JsonNode node : rule.path("nodes")) {
                boolean verified = false;
                for (JsonNode proof : passed) verified = verified || proof.equals(node);
                if (!verified) remaining.add(node);
            }
            rule.set("nodes", remaining);
            ObjectNode review = rule.deepCopy();
            ArrayNode verifiedNodes = review.putArray("nodes");
            for (JsonNode node : passed) {
                ObjectNode verified = node.deepCopy();
                verified.remove("failureSummary");
                verified.put("keyboardScrollVerified", true);
                verified.put("requiresCompatibilityReview", true);
                verifiedNodes.add(verified);
            }
            ObjectNode existing = null;
            for (JsonNode result : resolved.path("incomplete")) {
                if (rule.path("id").asText().equals(result.path("id").asText())) {
                    existing = (ObjectNode) result;
                    break;
                }
            }
            if (existing == null) {
                resolved.withArray("incomplete").add(review);
            } else {
                existing.withArray("nodes").addAll(verifiedNodes);
            }
            if (remaining.isEmpty()) {
                ArrayNode violations = resolved.withArray("violations");
                for (int index = 0; index < violations.size(); index++) {
                    if (violations.get(index) == rule) {
                        violations.remove(index);
                        break;
                    }
                }
            }
        }
        return resolved;
    }

    private static ObjectNode keyboardScroll(Page page, ElementHandle element, String axis) {
        String property = "scrollLeft";
        String[] keys = new String[]{"ArrowRight", "ArrowLeft"};
        if ("vertical".equals(axis)) {
            property = "scrollTop";
            keys = new String[]{"ArrowDown", "ArrowUp"};
        }
        ObjectNode proof = new ObjectMapper().createObjectNode().put("moved", false);
        ArrayNode attempts = proof.putArray("attempts");
        if (!Boolean.TRUE.equals(element.evaluate("e => e.isConnected && document.activeElement === e"))) return proof;
        for (String key : keys) {
            double before = ((Number) element.evaluate("(e, property) => e[property]", property)).doubleValue();
            page.keyboard().press(key);
            try {
                page.waitForFunction("""
                        args => document.activeElement === args.element && args.element.isConnected
                            && Math.abs(args.element[args.property] - args.before) > 0.01
                        """, Map.of("element", element, "property", property, "before", before),
                        new Page.WaitForFunctionOptions().setTimeout(750));
                double after = ((Number) element.evaluate("(e, property) => e[property]", property)).doubleValue();
                attempts.addObject().put("key", key).put("before", before).put("after", after);
                return proof.put("moved", true);
            } catch (com.microsoft.playwright.TimeoutError exception) {
                attempts.addObject().put("key", key).put("before", before)
                        .put("after", ((Number) element.evaluate("(e, property) => e[property]", property)).doubleValue());
                if (!Boolean.TRUE.equals(element.evaluate("e => e.isConnected && document.activeElement === e"))) break;
            }
        }
        return proof;
    }

    static void trackWindows(Page page) {
        com.microsoft.playwright.CDPSession session;
        try {
            session = page.context().newCDPSession(page);
        } catch (com.microsoft.playwright.PlaywrightException exception) {
            return;
        }
        page.addInitScript("""
                (() => {
                    const record = {complete: true, automatic: 0, unknown: 0, user: 0, pending: []};
                    window.__esRgaaWindows = record;
                    const actions = ['pointerdown', 'pointerup', 'mousedown', 'mouseup', 'touchstart', 'touchend', 'keydown', 'keyup', 'click'];
                    let hadTrustedAction = false;
                    const trackAction = event => { if (event.isTrusted) hadTrustedAction = true; };
                    window.__esRgaaToolListeners = new WeakSet([trackAction]);
                    for (const type of actions) {
                        addEventListener(type, trackAction, true);
                    }
                    const original = window.open;
                    window.open = function (...args) {
                        let activation;
                        if (window.event?.isTrusted && actions.includes(window.event.type)) activation = true;
                        else if (!hadTrustedAction) activation = false;
                        const opened = Reflect.apply(original, this, args);
                        let target = '_blank';
                        if (args.length > 1 && args[1] !== '') target = String(args[1]).toLowerCase();
                        if (opened && target === '_blank') record.pending.push({activation});
                        return opened;
                    };
                })()
                """);
        // Observe without granting the user gesture that page.evaluate would introduce.
        JsonObject parameters = new JsonObject();
        parameters.addProperty("expression", """
                (() => {
                    const record = window.__esRgaaWindows;
                    if (!record) return;
                    const request = record.pending.shift();
                    if (!request || typeof request.activation !== 'boolean') record.unknown++;
                    else if (request.activation) record.user++;
                    else record.automatic++;
                })()
                """);
        parameters.addProperty("userGesture", false);
        page.onPopup(popup -> session.send("Runtime.evaluate", parameters));
    }

    static JsonNode testFingerprints(Page page, JsonNode policy) {
        try {
            String script = new org.springframework.core.io.ClassPathResource("accessibility/rgaa/test-fingerprints.js")
                    .getContentAsString(StandardCharsets.UTF_8);
            return new ObjectMapper().valueToTree(page.evaluate(script, new ObjectMapper().convertValue(policy, java.util.Map.class)));
        } catch (java.io.IOException exception) {
            throw new java.io.UncheckedIOException(exception);
        }
    }

    static void cleanup(RuntimeException initialFailure, Runnable... actions) {
        RuntimeException failure = initialFailure;
        for (Runnable action : actions) {
            try {
                action.run();
            } catch (RuntimeException exception) {
                if (failure == null) {
                    failure = exception;
                } else if (failure != exception) {
                    failure.addSuppressed(exception);
                }
            }
        }
        if (initialFailure == null && failure != null) {
            throw failure;
        }
    }

    static ObjectNode inspect(Page page) {
        try (java.io.InputStream input = new org.springframework.core.io.ClassPathResource("accessibility/rgaa/criteria.json").getInputStream()) {
            return inspect(page, new ObjectMapper().readTree(input).path("automationPolicy"));
        } catch (java.io.IOException exception) {
            throw new java.io.UncheckedIOException(exception);
        }
    }

    static ObjectNode inspect(Page page, com.fasterxml.jackson.databind.JsonNode policy) {
        ObjectMapper mapper = new ObjectMapper();
        ObjectNode probes = mapper.createObjectNode();
        long started = System.nanoTime();
        long focusNanos = 0;
        long contrastNanos = 0;
        ObjectNode timings = probes.putObject("timings");
        String initialDocument = page.url().split("#", 2)[0];
        probes.put("horizontalOverflowPixels", ((Number) page.evaluate("() => Math.max(0, document.documentElement.scrollWidth - document.documentElement.clientWidth)")).intValue());
        if (page.viewportSize().width == 320) probes.set("reflow", layout(page));
        int focusableCount = ((Number) page.evaluate("""
                () => Array.from(document.querySelectorAll('a[href], button, input:not([type="hidden"]), select, textarea, summary, [tabindex]'))
                    .filter(e => !e.disabled && e.tabIndex >= 0 && e.getClientRects().length > 0 && getComputedStyle(e).visibility !== 'hidden').length
                """)).intValue();
        int samples = Math.min(250, focusableCount + 2);
        probes.put("tabSamples", samples);
        probes.put("keyboardCoverageLimited", focusableCount + 2 > 250);
        int focusedSamples = 0;
        int visibleSamples = 0;
        int styledSamples = 0;
        Set<Integer> targets = new LinkedHashSet<>();
        ArrayNode focusMeasurements = probes.putArray("focusMeasurements");
        ArrayNode interactionRules = probes.putArray("interactionRules");
        ElementHandle initialFocus = page.evaluateHandle("() => document.activeElement").asElement();
        JSHandle initialScroll = page.evaluateHandle("""
                () => Array.from(document.querySelectorAll('*'))
                    .filter(element => element.scrollHeight > element.clientHeight || element.scrollWidth > element.clientWidth)
                    .map(element => ({ element, top: element.scrollTop, left: element.scrollLeft }))
                """);
        JSHandle contrastBaseline = page.evaluateHandle("""
                () => {
                    const describe = element => {
                        const style = getComputedStyle(element);
                        return [style.color, style.backgroundColor, style.backgroundImage, style.opacity, style.fontSize,
                            style.fontWeight, style.textShadow, style.filter, style.mixBlendMode, style.visibility, style.display];
                    };
                    const signature = element => {
                        const descendants = [element, ...element.querySelectorAll('*')];
                        if (descendants.some(node => node.shadowRoot || node.tagName.includes('-'))) return null;
                        const ancestors = [];
                        let parent = element.parentElement;
                        while (parent) { ancestors.push(describe(parent)); parent = parent.parentElement; }
                        const rect = element.getBoundingClientRect();
                        const layers = document.elementsFromPoint(rect.left + rect.width / 2, rect.top + rect.height / 2).map(describe);
                        return JSON.stringify([element.innerText, descendants.map(describe), ancestors, layers,
                            descendants.map(node => ['::before', '::after'].map(pseudo => {
                                const style = getComputedStyle(node, pseudo);
                                return [style.content, style.color, style.backgroundColor, style.backgroundImage];
                            }))]);
                    };
                    const baseline = new WeakMap();
                    for (const element of document.querySelectorAll('a[href], button, input, select, textarea, summary, [tabindex]')) {
                        baseline.set(element, signature(element));
                    }
                    return { baseline, signature, checked: new WeakMap(), runs: 0, skipped: 0 };
                }
                """);
        RuntimeException initialFailure = null;
        try {
            page.evaluate("() => document.activeElement.blur()");
            int forwardSteps = 0;
            for (int step = 0; step < samples; step++) {
                forwardSteps++;
                page.keyboard().press("Tab");
                JsonNode sample = mapper.valueToTree(page.evaluate("""
                        () => {
                            const element = document.activeElement;
                            if (!element || element === document.body || element === document.documentElement) {
                                return { target: -1, visible: false, styled: false };
                            }
                            const style = getComputedStyle(element);
                            return {
                                target: Array.from(document.querySelectorAll('*')).indexOf(element),
                                visible: element.getClientRects().length > 0 && style.visibility !== 'hidden' && style.display !== 'none',
                                styled: (style.outlineStyle !== 'none' && parseFloat(style.outlineWidth) > 0) || style.boxShadow !== 'none'
                            };
                        }
                        """));
                int target = sample.path("target").asInt(-1);
                if (target >= 0) {
                    boolean firstVisit = targets.add(target);
                    if (!firstVisit) break;
                    focusedSamples++;
                    if (focusMeasurements.size() < 40) {
                        long measured = System.nanoTime();
                        ObjectNode appearance = focusAppearance(page).put("target", target);
                        focusMeasurements.add(appearance);
                        focusNanos += System.nanoTime() - measured;
                        if (focusMeasurements.size() <= 12) {
                            measured = System.nanoTime();
                            interactionRules.addAll(interactionContrast(page, contrastBaseline, "focus"));
                            double x = appearance.path("x").asDouble() + appearance.path("width").asDouble() / 2;
                            double y = appearance.path("y").asDouble() + appearance.path("height").asDouble() / 2;
                            if (!appearance.path("covered").asBoolean() && appearance.has("width")
                                    && x >= 0 && y >= 0 && x < page.viewportSize().width && y < page.viewportSize().height) {
                                page.mouse().move(x, y);
                                page.evaluate("() => new Promise(resolve => requestAnimationFrame(resolve))");
                                interactionRules.addAll(interactionContrast(page, contrastBaseline, "hover"));
                            } else {
                                probes.put("hoverCoverageLimited", true);
                            }
                            page.mouse().move(0, 0);
                            contrastNanos += System.nanoTime() - measured;
                        }
                    }
                } else if (!targets.isEmpty()) {
                    break;
                }
                if (sample.path("visible").asBoolean()) {
                    visibleSamples++;
                }
                if (sample.path("styled").asBoolean()) {
                    styledSamples++;
                }
            }
            int reverseSamples = 0;
            for (int step = 0; step < forwardSteps; step++) {
                page.keyboard().press("Shift+Tab");
                if (Boolean.TRUE.equals(page.evaluate("() => document.activeElement !== document.body && document.activeElement !== document.documentElement"))) {
                    reverseSamples++;
                }
            }
            probes.put("tabSamples", forwardSteps);
            probes.put("keyboardCoverageLimited", targets.size() < focusableCount);
            timings.put("keyboardMs", (System.nanoTime() - started) / 1_000_000);
            timings.put("focusPixelsMs", focusNanos / 1_000_000);
            timings.put("interactionContrastMs", contrastNanos / 1_000_000);
            probes.put("reverseSamples", reverseSamples);
            probes.put("doctypePresent", Boolean.TRUE.equals(page.evaluate("() => document.doctype !== null")));
            probes.set("inventory", mapper.valueToTree(page.evaluate("""
                    () => {
                        const count = selector => document.querySelectorAll(selector).length;
                        const opaque = count('iframe, frame, object, embed') + Array.from(document.querySelectorAll('*'))
                            .filter(e => (e.namespaceURI === 'http://www.w3.org/1999/xhtml' && e.tagName.includes('-')) || Boolean(e.shadowRoot)).length;
                        return { complete: opaque === 0, roleImageTitleOnly: Array.from(document.querySelectorAll('[role="img"]:not(img), [role="image"]:not(img)')).filter(e =>
                                !e.getAttribute('aria-label')?.trim() && !(e.getAttribute('aria-labelledby') || '').split(/\\s+/)
                                    .some(id => document.getElementById(id)?.textContent.trim())).length, frames: count('iframe, frame'),
                            temporalMedia: count('audio, video'), nonTemporalMedia: count('canvas, svg, object, embed'),
                            images: count('img, svg, canvas, area, object[type^="image/"], embed[type^="image/"], input[type="image"], [role="img"], [role="image"]') + Array.from(document.querySelectorAll('*')).filter(e => [getComputedStyle(e), getComputedStyle(e, '::before'), getComputedStyle(e, '::after')].some(style => style.backgroundImage !== 'none' || style.listStyleImage !== 'none' || style.content.includes('url('))).length,
                            tables: count('table, [role="table"], [role="grid"], [role="treegrid"]'),
                            forms: count('form, input, select, textarea, button, [role="button"], [role="textbox"], [role="combobox"]') };
                    }
                    """)));
            probes.set("testInventory", mapper.valueToTree(page.evaluate("""
                    policies => Object.fromEntries(Object.entries(policies).filter(([,p]) => p.selector)
                        .map(([test,p]) => [test, document.querySelectorAll(p.selector).length]))
                    """, mapper.convertValue(policy.path("tests"), java.util.Map.class))));
            JsonNode signatures = mapper.valueToTree(page.evaluate("""
                    policy => {
                        const context = Array.from(document.querySelectorAll('main')).map(e => e.textContent).join('');
                        const scopes = {};
                        const selectors = new Set(Object.values(policy.tests).filter(p => p.shareFormats)
                            .map(p => p.reviewSelector || p.selector || policy.subjects[p.inventory]).filter(Boolean));
                        const describe = e => {
                            const style = getComputedStyle(e);
                            const ancestors = [];
                            let parent = e.parentElement;
                            while (parent) {
                                ancestors.push([parent.lang, parent.getAttribute('role'), parent.getAttribute('aria-hidden'),
                                    parent.getAttribute('aria-label'), parent.getAttribute('aria-labelledby')]);
                                parent = parent.parentElement;
                            }
                            const references = (e.getAttribute('aria-labelledby') || '').split(/\\s+/)
                                .map(id => document.getElementById(id)?.textContent);
                            return [e.outerHTML, e.getClientRects().length > 0, style.visibility, style.display,
                                style.clip, style.clipPath, style.objectFit, style.objectPosition,
                                getComputedStyle(e, '::before').content, getComputedStyle(e, '::after').content,
                                e.currentSrc, e.value, e.checked, e.selectedIndex, ancestors, references,
                                Array.from(e.querySelectorAll('*')).map(child => [child.getClientRects().length > 0,
                                    getComputedStyle(child).visibility, child.value, child.checked, child.selectedIndex])];
                        };
                        for (const selector of selectors) {
                            if (selector === '@language') {
                                scopes[selector] = JSON.stringify([document.documentElement.lang, document.body.innerText]);
                            } else {
                                const elements = Array.from(document.querySelectorAll(selector));
                                // A CSS-only image has no inspected subtree: do not infer equivalence.
                                if (elements.length) scopes[selector] = JSON.stringify([context, elements.map(describe)]);
                            }
                        }
                        return scopes;
                    }
                    """, mapper.convertValue(policy, java.util.Map.class)));
            probes.set("testFingerprints", testFingerprints(page, policy));
            probes.put("testFingerprintScheme", "semantic-v1");
            ObjectNode reviewHashes = probes.putObject("reviewHashes");
            policy.path("tests").fields().forEachRemaining(entry -> {
                JsonNode rule = entry.getValue();
                String selector = rule.path("reviewSelector").asText(rule.path("selector").asText(
                        policy.path("subjects").path(rule.path("inventory").asText()).asText()));
                if (rule.path("shareFormats").asBoolean() && signatures.has(selector)) {
                    reviewHashes.put(entry.getKey(), org.springframework.util.DigestUtils.md5DigestAsHex(
                            signatures.path(selector).asText().getBytes(java.nio.charset.StandardCharsets.UTF_8)));
                }
            });
            long transformed = System.nanoTime();
            probes.set("textSpacing", textSpacing(page));
            probes.set("textZoom", textZoom(page));
            probes.set("stylesDisabled", stylesDisabled(page));
            timings.put("layoutTransformsMs", (System.nanoTime() - transformed) / 1_000_000);
            probes.set("skipLink", skipLink(page));
            probes.set("windows", mapper.valueToTree(page.evaluate("() => window.__esRgaaWindows || {complete: false}")));
            probes.set("pointerRelease", pointerRelease(page));
        } catch (RuntimeException exception) {
            initialFailure = exception;
            throw exception;
        } finally {
            cleanup(initialFailure,
                    () -> {
                        if (initialFocus != null && page.url().split("#", 2)[0].equals(initialDocument)) {
                            initialFocus.evaluate("""
                                    element => {
                                        if (element === document.body || element === document.documentElement) {
                                            document.activeElement.blur();
                                        } else if (element.isConnected) {
                                            element.focus({preventScroll: true});
                                        }
                                    }
                                    """);
                        }
                    },
                    () -> { if (initialFocus != null) initialFocus.dispose(); },
                    () -> {
                        if (page.url().split("#", 2)[0].equals(initialDocument)) {
                            initialScroll.evaluate("""
                                    positions => {
                                        for (const position of positions) {
                                            if (position.element.isConnected) {
                                                position.element.scrollTo({top: position.top, left: position.left, behavior: 'instant'});
                                            }
                                        }
                                    }
                                    """);
                        }
                    },
                    initialScroll::dispose,
                    () -> {
                        JsonNode counts = mapper.valueToTree(contrastBaseline.evaluate("state => ({runs: state.runs, skipped: state.skipped})"));
                        probes.put("interactionContrastRuns", counts.path("runs").asInt());
                        probes.put("interactionContrastSkipped", counts.path("skipped").asInt());
                    },
                    contrastBaseline::dispose);
        }
        probes.put("focusedSamples", focusedSamples);
        probes.put("distinctTargets", targets.size());
        probes.put("visibleSamples", visibleSamples);
        probes.put("focusStyleSamples", styledSamples);
        probes.put("focusMeasurementComplete", targets.size() >= focusableCount && focusMeasurements.size() == targets.size()
                && focusMeasurements.findValues("complete").stream().allMatch(JsonNode::asBoolean));
        timings.put("totalMs", (System.nanoTime() - started) / 1_000_000);
        return probes;
    }

    /** Only failures are merged with axe; bounded interaction sampling cannot establish a page-wide pass. */
    private static ArrayNode interactionContrast(Page page, JSHandle baseline, String interaction) {
        AccessibilityAudit.waitForVisualStability(page);
        return new ObjectMapper().valueToTree(baseline.evaluate("""
                async (state, interaction) => {
                    const element = document.activeElement;
                    if (!element || element === document.body || !window.axe) return [];
                    const config = window.esRgaaAxeConfiguration || {};
                    if (config.contrastEnabled === false || (config.exclude || []).some(selector => element.closest(selector))) {
                        state.skipped++;
                        return [];
                    }
                    const signature = state.signature(element);
                    if (signature !== null && (signature === state.baseline.get(element) || signature === state.checked.get(element))) {
                        state.skipped++;
                        return [];
                    }
                    state.runs++;
                    const result = await axe.run({include: [element], exclude: config.exclude || []},
                        {runOnly: ['color-contrast'], rules: config.rules || {}});
                    if (signature !== null) state.checked.set(element, signature);
                    return result.violations.map(rule => ({ ...rule, interaction }));
                }
                """, interaction));
    }

    public static ObjectNode focusAppearance(Page page) {
        ObjectNode result = new ObjectMapper().createObjectNode().put("complete", false);
        ElementHandle focused = page.evaluateHandle("() => document.activeElement").asElement();
        if (focused == null) return result;
        try {
            focused.waitForElementState(com.microsoft.playwright.options.ElementState.STABLE,
                    new ElementHandle.WaitForElementStateOptions().setTimeout(1_000));
            JsonNode box = new ObjectMapper().valueToTree(focused.evaluate("""
                    element => {
                        if (element !== document.activeElement || element === document.body) return {};
                        // Both screenshots must use the same viewport during smooth scrolling.
                        window.scrollTo({left: window.scrollX, top: window.scrollY, behavior: 'instant'});
                        for (let ancestor = element; ancestor; ancestor = ancestor.parentElement) {
                            if (ancestor.scrollHeight > ancestor.clientHeight || ancestor.scrollWidth > ancestor.clientWidth) {
                                ancestor.scrollTo({left: ancestor.scrollLeft, top: ancestor.scrollTop, behavior: 'instant'});
                            }
                        }
                        const rect = element.getBoundingClientRect();
                        const top = document.elementFromPoint(rect.left + rect.width / 2, rect.top + rect.height / 2);
                        const style = getComputedStyle(element);
                        let visibleOpacity = 1;
                        for (let ancestor = element; ancestor; ancestor = ancestor.parentElement) {
                            visibleOpacity *= Number.parseFloat(getComputedStyle(ancestor).opacity);
                        }
                        return { x: rect.left, y: rect.top, width: rect.width, height: rect.height,
                            focusVisible: element.matches(':focus-visible'), outline: style.outline, visibleOpacity,
                            covered: Boolean(top && top !== element && !element.contains(top) && !top.contains(element)) };
                    }
                    """));
            result.setAll((ObjectNode) box);
            if (!box.has("width") || box.path("covered").asBoolean() || box.path("width").asDouble() <= 0
                    || box.path("height").asDouble() <= 0) return result;
            double left = Math.max(0, Math.floor(box.path("x").asDouble() - 8));
            double top = Math.max(0, Math.floor(box.path("y").asDouble() - 8));
            double right = Math.min(page.viewportSize().width, Math.ceil(box.path("x").asDouble() + box.path("width").asDouble() + 8));
            double bottom = Math.min(page.viewportSize().height, Math.ceil(box.path("y").asDouble() + box.path("height").asDouble() + 8));
            if (right <= left || bottom <= top) return result;
            Page.ScreenshotOptions options = new Page.ScreenshotOptions().setAnimations(ScreenshotAnimations.DISABLED)
                    .setCaret(ScreenshotCaret.HIDE).setClip(left, top, right - left, bottom - top);
            BufferedImage before = ImageIO.read(new ByteArrayInputStream(page.screenshot(options)));
            if (!Boolean.TRUE.equals(focused.evaluate("element => document.activeElement === element"))) return result;
            focused.evaluate("element => element.blur()");
            page.evaluate("() => new Promise(resolve => requestAnimationFrame(() => requestAnimationFrame(resolve)))");
            if (Boolean.TRUE.equals(focused.evaluate("element => document.activeElement === element"))) return result;
            BufferedImage after = ImageIO.read(new ByteArrayInputStream(page.screenshot(options)));
            if (before == null || after == null || before.getWidth() != after.getWidth() || before.getHeight() != after.getHeight()) return result;
            int changed = 0;
            for (int y = 0; y < before.getHeight(); y++) {
                for (int x = 0; x < before.getWidth(); x++) {
                    int a = before.getRGB(x, y);
                    int b = after.getRGB(x, y);
                    int difference = Math.abs(((a >> 16) & 255) - ((b >> 16) & 255))
                            + Math.abs(((a >> 8) & 255) - ((b >> 8) & 255)) + Math.abs((a & 255) - (b & 255));
                    if (difference >= 24) changed++;
                }
            }
            return result.put("complete", true).put("changedPixels", changed).put("suspect", changed < 3);
        } catch (java.io.IOException | com.microsoft.playwright.PlaywrightException exception) {
            return result;
        } finally {
            focused.evaluate("element => { if (element.isConnected) element.focus({ preventScroll: true }); }");
            focused.dispose();
        }
    }

    static ObjectNode skipLink(Page page) {
        ObjectMapper mapper = new ObjectMapper();
        ObjectNode result = mapper.createObjectNode().put("complete", false).put("reason", "skip-no-link");
        java.util.List<ElementHandle> links = page.querySelectorAll("a[href*='#']");
        if (!links.isEmpty()) result.put("reason", "skip-no-target");
        String originalUrl = page.url();
        for (ElementHandle link : links) {
            boolean candidate = Boolean.TRUE.equals(link.evaluate("""
                    element => {
                        let id;
                        try { id = decodeURIComponent(new URL(element.href).hash.slice(1)); } catch (error) { return false; }
                        const target = document.getElementById(id);
                        let main = target;
                        if (target && !target.matches('main, [role="main"]')) {
                            main = target.closest('main, [role="main"]');
                            if (!main) main = target.nextElementSibling;
                        }
                        return target && main && main.matches('main, [role="main"]') && main.getClientRects().length > 0
                            && !main.contains(element)
                            && element.tabIndex >= 0 && Boolean(element.compareDocumentPosition(target) & Node.DOCUMENT_POSITION_FOLLOWING);
                    }
                    """));
            if (!candidate) continue;
            result.put("link", link.getAttribute("href")).put("reason", "skip-focus-blocked");
            try {
                link.focus();
                if (!Boolean.TRUE.equals(link.evaluate("element => document.activeElement === element"))) continue;
                result.put("reason", "skip-hidden");
                boolean visible = Boolean.TRUE.equals(link.evaluate("""
                        element => {
                            const rectangle = element.getBoundingClientRect();
                            const hit = document.elementFromPoint(rectangle.left + rectangle.width / 2, rectangle.top + rectangle.height / 2);
                            return rectangle.width > 1 && rectangle.height > 1 && hit && (hit === element || element.contains(hit));
                        }
                        """));
                if (!visible) continue;
                result.put("visibleOnFocus", true).put("reason", "skip-activation-failed");
                ObjectNode before = mapper.valueToTree(link.evaluate("""
                        element => {
                            const path = [];
                            let ancestor = element;
                            while (ancestor && ancestor !== document.body) {
                                path.push(ancestor.tagName + ':' + Array.from(ancestor.parentElement.children).indexOf(ancestor));
                                ancestor = ancestor.parentElement;
                            }
                            const rectangle = element.getBoundingClientRect();
                            return {signature: path.join('/'), x: Math.round(rectangle.left), y: Math.round(rectangle.top)};
                        }
                        """));
                link.press("Enter");
                if (!page.url().split("#", 2)[0].equals(originalUrl.split("#", 2)[0])) {
                    throw new IllegalStateException(AccessibilityAudit.message("probe.skip.navigation"));
                }
                boolean reached = Boolean.TRUE.equals(link.evaluate("""
                        element => {
                            const target = document.getElementById(decodeURIComponent(new URL(element.href).hash.slice(1)));
                            let main = target;
                            if (target && !target.matches('main, [role="main"]')) {
                                main = target.closest('main, [role="main"]');
                                if (!main) main = target.nextElementSibling;
                            }
                            return main && (main.contains(document.activeElement)
                                || document.activeElement === target && target.nextElementSibling === main);
                        }
                        """));
                boolean followedFragment = !page.url().equals(originalUrl) && Boolean.TRUE.equals(link.evaluate(
                        "element => location.hash === new URL(element.href).hash"));
                if (!reached && followedFragment) {
                    page.keyboard().press("Tab");
                    reached = Boolean.TRUE.equals(page.evaluate("""
                            () => {
                                const main = document.querySelector('main, [role="main"]');
                                return main && main.contains(document.activeElement);
                            }
                            """));
                }
                if (reached) {
                    result.setAll(before);
                    result.remove("reason");
                    return result.put("complete", true);
                }
            } finally {
                if (page.url().split("#", 2)[0].equals(originalUrl.split("#", 2)[0])) {
                    page.evaluate("url => history.replaceState(history.state, '', url)", originalUrl);
                }
            }
        }
        return result;
    }

    private static ObjectNode pointerRelease(Page page) {
        ObjectMapper mapper = new ObjectMapper();
        ObjectNode result = mapper.createObjectNode().put("complete", false);
        com.microsoft.playwright.CDPSession session = null;
        try {
            session = page.context().newCDPSession(page);
            String expression = """
                    (() => {
                        const unsafe = ['mousedown', 'pointerdown', 'touchstart', 'mousemove', 'pointermove', 'touchmove', 'focus', 'focusin'];
                        const nodes = [window, document, ...document.querySelectorAll('*')];
                        let handlers = 0;
                        let uncovered = 0;
                        let ignoredToolHandlers = 0;
                        for (const node of nodes) {
                            const events = getEventListeners(node);
                            for (const type of unsafe) {
                                for (const event of events[type] || []) {
                                    // Ignore only the exact, window-capture hit-target interceptor installed by Playwright itself.
                                    const source = String(event.listener).replace(/\\s+/g, '');
                                    const interceptor = /^\\(event\\)=>\\{var_a;return\\(_a=this\\._hitTargetInterceptor\\)==null\\?void0:_a\\.call\\(this,event\\);\\}$/;
                                    if (window.__esRgaaToolListeners?.has(event.listener)
                                        || (node === window && event.useCapture && interceptor.test(source))) ignoredToolHandlers++;
                                    else handlers++;
                                }
                            }
                            if (!(node instanceof Element) || !node.getClientRects().length) continue;
                            if (node.matches('select, textarea, input, [role="button"], [role="combobox"], [role="slider"], [role="switch"], [tabindex]')
                                && (node.tabIndex >= 0 || node.hasAttribute('role') || node.matches('input, select, textarea'))
                                && !node.matches('button, a[href], input[type="button"], input[type="submit"], input[type="reset"], input[type="checkbox"], input[type="radio"]')) uncovered++;
                        }
                        return {complete: true, pressHandlers: handlers, uncoveredControls: uncovered, ignoredToolHandlers};
                    })()
                    """;
            JsonObject parameters = new JsonObject();
            parameters.addProperty("expression", expression);
            parameters.addProperty("includeCommandLineAPI", true);
            parameters.addProperty("returnByValue", true);
            JsonNode response = mapper.readTree(session.send("Runtime.evaluate", parameters).toString());
            JsonNode value = response.path("result").path("value");
            if (value.isObject() && value.path("complete").asBoolean()) {
                return (ObjectNode) value;
            }
        } catch (java.io.IOException | com.microsoft.playwright.PlaywrightException exception) {
            return result;
        } finally {
            if (session != null) session.detach();
        }
        return result;
    }

    private static ObjectNode layout(Page page) {
        return new ObjectMapper().valueToTree(page.evaluate("""
                () => {
                    let clipped = 0;
                    const elements = Array.from(document.querySelectorAll('*'));
                    const clippedElements = [];
                    const overflowElements = [];
                    let textElements = 0;
                    const key = element => {
                        const parts = [];
                        while (element && element.parentElement) {
                            if (element.id) {
                                parts.unshift('#' + CSS.escape(element.id));
                                break;
                            }
                            const siblings = Array.from(element.parentElement.children).filter(child => child.tagName === element.tagName);
                            parts.unshift(element.tagName.toLowerCase() + ':nth-of-type(' + (siblings.indexOf(element) + 1) + ')');
                            element = element.parentElement;
                        }
                        return parts.join(' > ');
                    };
                    for (const element of elements) {
                        if (!element.getClientRects().length || (!element.matches('input:not([type="hidden"]), select, textarea, button')
                            && !Array.from(element.childNodes).some(n => n.nodeType === Node.TEXT_NODE && n.textContent.trim()))) continue;
                        const style = getComputedStyle(element);
                        if (style.visibility === 'hidden' || style.opacity === '0' || element.closest('script, style, template')) continue;
                        const rect = element.getBoundingClientRect();
                        if (rect.width <= 1 || rect.height <= 1) continue;
                        textElements++;
                        if ((['hidden', 'clip'].includes(style.overflowX) && element.scrollWidth > element.clientWidth + 2)
                            || (['hidden', 'clip'].includes(style.overflowY) && element.scrollHeight > element.clientHeight + 2)) {
                            clipped++;
                            clippedElements.push({ key: key(element), target: elements.indexOf(element),
                                width: element.clientWidth, scrollWidth: element.scrollWidth, height: element.clientHeight, scrollHeight: element.scrollHeight });
                        }
                        if (rect.right > document.documentElement.clientWidth + 2 && style.position !== 'fixed'
                            && !element.closest('table, pre, code, [role="grid"], canvas, video, iframe')) {
                            overflowElements.push({ key: key(element), target: elements.indexOf(element), right: rect.right });
                        }
                    }
                    return { clipped, clippedElements, overflowElements, textElements,
                        overflow: Math.max(0, document.documentElement.scrollWidth - document.documentElement.clientWidth) };
                }
                """));
    }

    private static ObjectNode stylesDisabled(Page page) {
        return new ObjectMapper().valueToTree(page.evaluate("""
                async () => {
                    const sheets = Array.from(document.styleSheets).map(sheet => ({ sheet, disabled: sheet.disabled }));
                    const inline = Array.from(document.querySelectorAll('[style]')).map(element => ({ element, value: element.getAttribute('style') }));
                    const visible = node => node.parentElement && node.parentElement.getClientRects().length > 0
                        && !['hidden', 'collapse'].includes(getComputedStyle(node.parentElement).visibility);
                    const walker = document.createTreeWalker(document.body, NodeFilter.SHOW_TEXT);
                    const texts = [];
                    while (walker.nextNode()) {
                        const node = walker.currentNode;
                        if (node.textContent.trim() && !node.parentElement.closest('script, style, template, noscript') && visible(node)) texts.push(node);
                    }
                    try {
                        for (const item of sheets) item.sheet.disabled = true;
                        for (const item of inline) item.element.removeAttribute('style');
                        await new Promise(resolve => requestAnimationFrame(() => requestAnimationFrame(resolve)));
                        return { beforeVisibleText: texts.length, lostText: texts.filter(node => !visible(node)).length,
                            cssSheets: sheets.length };
                    } finally {
                        for (const item of inline) if (item.element.isConnected) item.element.setAttribute('style', item.value);
                        for (const item of sheets) item.sheet.disabled = item.disabled;
                    }
                }
                """));
    }

    private static ObjectNode textSpacing(Page page) {
        ObjectNode result = new ObjectMapper().createObjectNode();
        result.set("before", layout(page));
        ElementHandle style = page.addStyleTag(new Page.AddStyleTagOptions().setContent("""
                * { line-height: 1.5 !important; letter-spacing: .12em !important; word-spacing: .16em !important; }
                p { margin-bottom: 2em !important; }
                """));
        try {
            page.evaluate("() => new Promise(resolve => requestAnimationFrame(() => requestAnimationFrame(resolve)))");
            result.set("after", layout(page));
        } finally {
            style.evaluate("element => element.remove()");
            style.dispose();
        }
        return result;
    }

    private static ObjectNode textZoom(Page page) {
        ObjectNode result = new ObjectMapper().createObjectNode();
        result.set("before", layout(page));
        JSHandle fonts = page.evaluateHandle("""
                () => Array.from(document.querySelectorAll('*')).filter(element => element.getClientRects().length
                    && (element.matches('input, textarea, select, button') || Array.from(element.childNodes).some(n => n.nodeType === Node.TEXT_NODE && n.textContent.trim())))
                    .map(element => ({ element, hadStyle: element.hasAttribute('style'),
                        value: element.style.getPropertyValue('font-size'), priority: element.style.getPropertyPriority('font-size'),
                        size: parseFloat(getComputedStyle(element).fontSize) }))
                """);
        try {
            fonts.evaluate("items => { for (const item of items) item.element.style.setProperty('font-size', (item.size * 2) + 'px', 'important'); }");
            page.evaluate("() => new Promise(resolve => requestAnimationFrame(() => requestAnimationFrame(resolve)))");
            result.set("after", layout(page));
        } finally {
            fonts.evaluate("""
                    items => {
                        for (const item of items) {
                            if (item.value) item.element.style.setProperty('font-size', item.value, item.priority);
                            else item.element.style.removeProperty('font-size');
                            if (!item.hadStyle && !item.element.style.length) item.element.removeAttribute('style');
                        }
                    }
                    """);
            fonts.dispose();
        }
        return result;
    }
}
