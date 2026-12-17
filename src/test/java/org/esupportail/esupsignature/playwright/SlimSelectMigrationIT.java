package org.esupportail.esupsignature.playwright;

import org.esupportail.esupsignature.service.I18nMessageService;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.Route;
import com.microsoft.playwright.Route.FulfillOptions;
import org.esupportail.esupsignature.web.controller.I18nController;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.web.util.HtmlUtils;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.assertj.core.api.Assertions.assertThat;

// Exercises the shipped npm distribution and application modules without CAS or a database.
class SlimSelectMigrationIT {
    @BeforeAll
    static void startBrowser() {
        playwright = Playwright.create();
        browser = playwright.chromium().launch(new BrowserType.LaunchOptions().setHeadless(true));
    }

    @AfterAll
    static void closeBrowser() {
        try {
            if (browser != null) browser.close();
        } finally {
            if (playwright != null) playwright.close();
        }
    }

    private static Playwright playwright;
    private static Browser browser;
    private Page page;
    private final List<String> pageErrors = new ArrayList<>();
    private final ResourceBundleMessageSource messages = new ResourceBundleMessageSource();

    @BeforeEach
    void openFixture() throws IOException {
        messages.setBasename("i18n/messages");
        messages.setFallbackToSystemLocale(false);
        messages.setDefaultEncoding("UTF-8");
        page = browser.newPage();
        page.onPageError(pageErrors::add);
        page.route("http://slim-select.test/**", this::serveResource);
        page.navigate("http://slim-select.test/");
        page.waitForFunction("() => globalThis.testReady === true");
        assertThat(page.evaluate("typeof window.$")).isEqualTo("undefined");
        assertThat(page.evaluate("typeof window.jQuery")).isEqualTo("undefined");
    }

    @AfterEach
    void closeFixture() {
        if (page != null) {
            page.context().close();
        }
        assertThat(pageErrors).isEmpty();
    }

    @Test
    void builtInIconsStayDecorativeAfterSelectionAndOptionRebuilds() {
        page.evaluate("""
                async () => {
                    const {createSlimSelect} = await import('/js/modules/utils/SlimSelect.js?version=@resource.version@');
                    const select = document.getElementById('es-test-tags').cloneNode(true);
                    select.id = 'es-test-native-select';
                    document.getElementById('es-test-form').append(select);
                    globalThis.testNativeSlim = createSlimSelect({select});
                    globalThis.testNativeSlim.setSelected(['urgent']);
                }
                """.replace("@resource.version@", PlaywrightTestSupport.resourceVersion()));
        assertThat(page.locator(".ss-main svg").count()).isGreaterThan(0);
        assertThat(page.locator(".ss-main svg:not([aria-hidden=true]), .ss-main svg:not([focusable=false])")).hasCount(0);
        selectUser("alice");
        assertThat(page.locator("#es-test-native-select + .ss-main .ss-value-delete svg")).hasAttribute("aria-hidden", "true");
        page.evaluate("() => globalThis.testNativeSlim.setData(globalThis.testNativeSlim.getData())");
        assertThat(page.locator("#es-test-native-select + .ss-main .ss-value-delete svg")).hasAttribute("aria-hidden", "true");
        assertThat(page.locator(".ss-main svg:not([aria-hidden=true]), .ss-main svg:not([focusable=false])")).hasCount(0);
    }

    @Test
    void participantDisplayCanBeCopiedIntoTheSelectionAndOptionsWithoutDuplicateIds() throws IOException {
        page.addScriptTag(new Page.AddScriptTagOptions().setContent(
                resourceText("static/js/modules/utils/DomTemplates.js").replace("export function", "function")
                        + resourceText("static/js/modules/ui/signbooks/ListSignBooksUi.js")
                        .replaceAll("(?m)^import .*\\R", "").replace("export class", "class")
                        + "globalThis.testParticipantUi = Object.create(ListSignBooksUi.prototype);"));
        page.evaluate("""
                async () => {
                    const module = await import('/js/modules/utils/SlimSelect.js?version=@resource.version@');
                    window.createSlimSelect = module.createSlimSelect;
                    const select = document.getElementById('es-test-tags').cloneNode(true);
                    select.id = 'es-test-participants';
                    select.removeAttribute('multiple');
                    select.className = 'es-participant-step-select';
                    Array.from(select.options).forEach((option, index) => {
                        option.selected = index === 0;
                        option.dataset.stepNumber = String(index + 1);
                        option.dataset.summary = option.text;
                        if (index === 0) {
                            option.dataset.statusIcon = 'fi-rr-check-circle text-success';
                            option.dataset.signLevels = 'simple,advanced,qualified,unknown';
                            option.dataset.levelSimple = 'Simple';
                            option.dataset.levelAdvanced = 'Advanced';
                            option.dataset.levelQualified = 'Qualified';
                        }
                    });
                    document.getElementById('es-test-form').append(select);
                    window.testParticipantUi.initParticipantStepSelects();
                    select.slim.open();
                }
                """.replace("@resource.version@", PlaywrightTestSupport.resourceVersion()));
        assertThat(page.locator(".es-participant-step-option").count()).isGreaterThanOrEqualTo(3);
        assertThat(page.evaluate("""
                () => {
                    const ids = Array.from(document.querySelectorAll('[id]'), element => element.id);
                    return ids.length === new Set(ids).size;
                }
                """)).isEqualTo(true);
        assertThat(page.locator(".es-participant-step-select-ui .es-participant-step-level-icon")).hasCount(3);
        assertThat(page.locator(".es-participant-step-select-ui .es-participant-step-level-icon + .es-participant-step-status-icon")).hasCount(1);
        assertThat(page.evaluate("""
                () => {
                    const option = document.createElement('option');
                    option.dataset.statusIcon = 'fi-rr-cross-circle text-danger';
                    const template = document.createElement('template');
                    template.innerHTML = window.testParticipantUi.renderParticipantStepOption(option);
                    const status = template.content.querySelector('.es-participant-step-status-icon');
                    return status.classList.contains('fi-rr-cross-circle')
                        && status.classList.contains('text-danger')
                        && !status.classList.contains('fi-rr-check-circle');
                }
                """)).isEqualTo(true);

        assertThat(page.locator(".es-participant-step-select-ui .fi-rr-attribution-pencil")).hasAttribute("aria-label", "Simple");
        try (InputStream font = getClass().getClassLoader().getResourceAsStream(
                "static/vendor/@flaticon/flaticon-uicons/css/uicons-regular-rounded-J3WOUERV.woff2")) {
            assertThat(font).isNotNull();
            String fontData = "data:font/woff2;base64," + java.util.Base64.getEncoder().encodeToString(font.readAllBytes());
            page.addStyleTag(new Page.AddStyleTagOptions().setContent(
                    resourceText("static/vendor/@flaticon/flaticon-uicons/css/regular/rounded.css")
                            .replace("../uicons-regular-rounded-J3WOUERV.woff2", fontData)));
        }
        page.evaluate("() => document.fonts.ready");

        assertThat(page.evaluate("""
                () => getComputedStyle(document.querySelector('.es-participant-step-select-ui .fi-rr-attribution-pencil'), '::before').fontFamily
                """)).isEqualTo("uicons-regular-rounded");
        assertThat(page.evaluate("""
                () => getComputedStyle(document.querySelector('.es-participant-step-select-ui .fi-rr-attribution-pencil'), '::before').content
                """)).isEqualTo("\"\uf1d6\"");

        assertThat(page.evaluate("""
                () => {
                    const option = document.createElement('option');
                    option.dataset.signLevels = 'unknown';
                    return window.testParticipantUi.renderParticipantStepOption(option).includes('es-participant-step-level-icon');
                }
                """)).isEqualTo(false);
        page.locator("#es-id-participant-step-template").evaluate(
                "(element, label) => element.dataset.digitalLabel = label",
                messages.getMessage("signbook.participant.level.digital", null, Locale.FRENCH));
        assertThat(page.evaluate("""
                () => {
                    const option = document.createElement('option');
                    option.dataset.signLevels = 'digital';
                    option.dataset.levelDigital = document.getElementById('es-id-participant-step-template').dataset.digitalLabel;
                    const template = document.createElement('template');
                    template.innerHTML = window.testParticipantUi.renderParticipantStepOption(option);
                    const icon = template.content.querySelector('.es-participant-step-level-icon');
                    return icon.classList.contains('fi-rr-seal')
                        && icon.title === option.dataset.levelDigital
                        && icon.getAttribute('aria-label') === option.dataset.levelDigital;
                }
                """)).isEqualTo(true);
        page.locator(".es-participant-step-select-ui").press("ArrowDown");
        page.locator(".es-participant-step-select-ui").press("Enter");
        page.waitForFunction("() => document.getElementById('es-test-participants').value === 'urgent'");
    }

    @Test
    void avatarColorUsesFullEmailWithoutDependingOnInitialsOrLdapIds() {
        assertThat(page.evaluate("""
                () => {
                    const users = globalThis.testUsers;
                    const color = (email, name) => {
                        const option = users.createUserOption({value: email, text: name + ' (' + email + ')'});
                        const template = document.createElement('template');
                        template.innerHTML = option.html;
                        return template.content.querySelector('.es-select-user-avatar').style.backgroundColor;
                    };
                    return color('alice@example.org', 'Alice Example') !== color('alex@example.org', 'Alex Example')
                        && color('alice@example.org', 'Alice Example') === color('alice@example.org', 'Other Name')
                        && color('alice@example.org', 'Alice Example') === color('ALICE@example.org', 'Alice Example');
                }
                """)).isEqualTo(true);
    }

    @Test
    void keyboardSearchPreservesSelectedUsersAndAvatarsWhenSearchIsCleared() {
        assertThat(page.locator(".es-select-users-content")).hasAttribute("role", "region");
        assertThat(page.locator(".es-select-users-content")).hasAttribute("aria-label",
                page.locator(".es-select-users-content .ss-list").getAttribute("aria-label"));
        selectUser("alice");
        selectUser("bob");
        assertThat(page.locator("#es-test-users + .ss-main .es-select-user-avatar")).hasCount(2);
        assertThat(page.locator("#es-test-users + .ss-main .es-select-user-avatar").first())
                .hasCSS("background-color", "rgb(236, 147, 206)");
        page.locator("#es-test-users + .ss-main").click();
        Locator search = page.locator(".es-select-users-content input[type=search]");
        search.fill("missing");
        assertThat(page.locator(".es-select-users-content .ss-error"))
                .hasText(messages.getMessage("selectUser.externalHelp", null, Locale.FRENCH));
        search.fill("");
        assertThat(page.locator(".es-select-users-content .ss-error")).hasCount(0);
        assertThat(page.locator("#es-test-users + .ss-main .es-select-user-avatar")).hasCount(2);
        assertThat(page.evaluate("() => Array.from(document.getElementById('es-test-users').selectedOptions, option => option.value).sort()"))
                .isEqualTo(List.of("alice@example.org", "bob@example.org"));
        search.press("Escape");
        assertThat(page.locator("#es-test-users + .ss-main")).isFocused();
    }

    @Test
    void nativeEnterAddsAnExternalUserOnceAndKeyboardDeletionWorks() {
        page.locator("#es-test-users + .ss-main").click();
        Locator search = page.locator(".es-select-users-content input[type=search]");
        search.fill("external@example.org");
        assertThat(page.locator(".es-select-users-content .ss-error"))
                .hasText(messages.getMessage("selectUser.emailNotFound", null, Locale.FRENCH));
        search.press("Enter");
        assertThat(page.locator("#es-test-users + .ss-main .ss-value")).hasCount(1);
        assertThat(page.evaluate("() => document.getElementById('es-test-users').slim.getSelected()"))
                .isEqualTo(List.of("external@example.org"));
        Locator remove = page.locator("#es-test-users + .ss-main .ss-value-delete");
        remove.focus();
        remove.press("Enter");
        assertThat(page.locator("#es-test-users + .ss-main .ss-value")).hasCount(0);
    }

    @ParameterizedTest
    @ValueSource(strings = {"suggestion", "favorite", "unknown"})
    void plusSelectsAnExternalWithoutCreatingDuplicates(String scenario) {
        if (scenario.equals("favorite")) {
            page.evaluate("() => testUsers.setFavorites([{id: 7, email: 'external@example.org', firstname: 'External', name: 'Example'}])");
        }
        page.route("**/user/users/search-user?**", route -> {
            String body = "[]";
            if (scenario.equals("suggestion")) {
                body = "[{\"mail\":\"external@example.org\",\"displayName\":\"External Example\",\"id\":7}]";
            }
            route.fulfill(new FulfillOptions().setContentType("application/json").setBody(body));
        });
        for (int attempt = 0; attempt < 2; attempt++) {
            page.locator("#es-test-users + .ss-main").click();
            page.locator(".es-select-users-content input[type=search]").fill("external@example.org");
            if (scenario.equals("suggestion")) {
                assertThat(page.locator(".es-select-users-content .ss-option")).hasCount(1);
            } else {
                assertThat(page.locator(".es-select-users-content .ss-error")).isVisible();
            }
            page.locator(".es-select-users-content .ss-addable").click();
            assertThat(page.locator("#es-test-users + .ss-main .ss-value")).hasCount(1);
            assertThat(page.locator("#es-test-users + .ss-main")).hasAttribute("aria-expanded", "false");
            assertThat(page.evaluate("() => document.getElementById('es-test-users').slim.getSelected()"))
                    .isEqualTo(List.of("external@example.org"));
            assertThat(page.evaluate("() => Array.from(document.getElementById('es-test-users').selectedOptions, option => option.value)"))
                    .isEqualTo(List.of("external@example.org"));
        }
    }

    @Test
    void tagBadgesSurviveRebuildsWithoutSelectionChangesAndDestroyCleansPanels() {
        page.evaluate("() => { const slim = document.getElementById('es-test-tags').slim; slim.setData(slim.getData().map(option => ({...option, text: option.text + '!'}))); }");
        assertThat(page.locator("#es-test-tags-selected .ss-value-text .badge")).hasCount(1);
        page.evaluate("() => { document.getElementById('es-test-users').slim.destroy(); document.getElementById('es-test-tags').slim.destroy(); }");
        assertThat(page.locator(".ss-content")).hasCount(0);
        assertThat(page.locator(".ss-main")).hasCount(0);
    }

    @Test
    void nativeRequiredValidationAllowsTabbingBackToTheMobileControl() {
        page.setViewportSize(390, 844);
        page.locator("#es-test-submit").click();
        assertThat(page.locator("#es-test-users")).isFocused();
        page.keyboard().press("Tab");
        assertThat(page.locator("#es-test-users + .ss-main")).isFocused();
        assertThat(page.evaluate("() => document.getElementById('es-test-form').checkValidity()"))
                .isEqualTo(false);
        selectUser("alice");
        assertThat(page.evaluate("() => document.getElementById('es-test-form').checkValidity()"))
                .isEqualTo(true);
        assertThat(page.locator(".ss-modal-overlay")).isHidden();
        assertThat(page.locator(".es-select-users-content [role=listbox]"))
                .hasAttribute("aria-label", messages.getMessage("selectUser.placeholderMultiple", null, Locale.FRENCH));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void mobileUsesTheNativeModalAndRestoresFocusAfterSelection(boolean loseEarlyFocus) {
        installMobileFocusDiagnostics(loseEarlyFocus);
        try {
            page.setViewportSize(390, 844);
            page.locator("#es-test-users + .ss-main").click();
            assertThat(page.locator(".ss-modal-overlay")).isVisible();
            Locator search = page.locator(".es-select-users-content input[type=search]");
            assertThat(search).isFocused();
            search.fill("alice");
            assertThat(page.locator(".es-select-users-content .ss-option")).hasCount(1);
            search.press("ArrowDown");
            if (loseEarlyFocus) {
                page.locator("#es-test-users + .ss-main").evaluate("""
                        control => control.addEventListener('focus', () => control.blur(), {once: true})
                        """);
            }
            search.press("Enter");
            assertThat(page.locator(".ss-modal-overlay")).isHidden();
            assertThat(page.locator("#es-test-users + .ss-main")).isFocused();
            assertThat(page.evaluate("() => document.getElementById('es-test-users').slim.getSelected()"))
                    .isEqualTo(List.of("alice@example.org"));
            page.locator("#es-test-users + .ss-main .ss-arrow").click();
            assertThat(page.locator("#es-test-users + .ss-main")).hasAttribute("aria-expanded", "true");
            assertThat(page.locator(".ss-modal-overlay")).isVisible();
            assertThat(search).isFocused();
            search.press("Escape");
            assertThat(page.locator(".ss-modal-overlay")).isHidden();
            assertThat(page.locator("#es-test-users + .ss-main")).isFocused();
        } catch (AssertionError | RuntimeException failure) {
            reportMobileFocusDiagnostics(failure);
            throw failure;
        }
    }

    private void installMobileFocusDiagnostics(boolean loseEarlyFocus) {
        page.evaluate("""
                loseEarlyFocus => {
                    const slim = document.getElementById('es-test-users').slim;
                    const entries = [];
                    const describe = element => {
                        if (!(element instanceof Element)) return null;
                        return {
                            tag: element.tagName, id: element.id, classes: element.getAttribute('class'),
                            role: element.getAttribute('role'), tabindex: element.getAttribute('tabindex'),
                            expanded: element.getAttribute('aria-expanded'),
                            activeDescendant: element.getAttribute('aria-activedescendant'),
                            hidden: element.hasAttribute('hidden'), inert: element.hasAttribute('inert'),
                            parentId: element.parentElement?.id
                        };
                    };
                    const record = (event, details = {}) => {
                        if (entries.length === 200) entries.shift();
                        entries.push({
                            time: Math.round(performance.now() * 10) / 10, event, ...details,
                            active: describe(document.activeElement), documentFocused: document.hasFocus(),
                            visibility: document.visibilityState, isOpen: slim.settings.isOpen,
                            isFullOpen: slim.settings.isFullOpen, lifecycle: slim.lifecycle.state,
                            contentClasses: slim.render.content.main.className,
                            overlayClasses: slim.render.modalElements?.overlay.className
                        });
                    };
                    for (const type of ['focusin', 'focusout', 'keydown', 'keyup', 'pointerdown', 'click']) {
                        document.addEventListener(type, event => record(type, {
                            target: describe(event.target), relatedTarget: describe(event.relatedTarget), key: event.key
                        }), true);
                    }
                    for (const type of ['focus', 'blur']) {
                        window.addEventListener(type, () => record('window.' + type));
                    }
                    const instrument = (owner, name, prefix) => {
                        const original = owner[name];
                        if (typeof original !== 'function') return;
                        owner[name] = function (...args) {
                            record(prefix + name + '.enter', {source: args[0]?.source});
                            try {
                                return original.apply(this, args);
                            } finally {
                                record(prefix + name + '.exit');
                            }
                        };
                    };
                    for (const name of ['open', 'close', 'applyClose', 'setData']) instrument(slim, name, 'slim.');
                    for (const name of ['beforeClose', 'afterClose', 'afterChange']) {
                        instrument(slim.events, name, 'events.');
                    }
                    for (const name of ['beforeOpen', 'afterOpen', 'afterClose', 'onOpenReady', 'onCloseReady']) {
                        instrument(slim.lifecycle.handlers, name, 'lifecycle.');
                    }
                    for (const name of ['open', 'close', 'finalizeModalClose', 'mainFocus', 'searchFocus', 'renderOptions']) {
                        instrument(slim.render, name, 'render.');
                    }
                    const snapshot = element => {
                        if (!element) return null;
                        const style = getComputedStyle(element);
                        const bounds = element.getBoundingClientRect().toJSON();
                        return {...describe(element), connected: element.isConnected, bounds,
                            display: style.display, visibility: style.visibility, opacity: style.opacity,
                            html: element.outerHTML.slice(0, 1500)};
                    };
                    globalThis.mobileFocusDiagnostics = () => JSON.stringify({
                        loseEarlyFocus, userAgent: navigator.userAgent,
                        viewport: {width: innerWidth, height: innerHeight, scale: devicePixelRatio},
                        reducedMotion: matchMedia('(prefers-reduced-motion: reduce)').matches,
                        documentFocused: document.hasFocus(), visibility: document.visibilityState,
                        active: snapshot(document.activeElement), control: snapshot(slim.render.main.main),
                        search: snapshot(slim.render.content.search.input),
                        content: snapshot(slim.render.content.main), overlay: snapshot(slim.render.modalElements?.overlay),
                        modules: performance.getEntriesByType('resource').map(resource => resource.name)
                            .filter(url => /\\/(SlimSelect|SelectUser)\\.js/.test(url))
                    }, null, 2) + '\\nTimeline:\\n' + entries.map(entry => JSON.stringify(entry)).join('\\n');
                    record('diagnostics.installed');
                }
                """, loseEarlyFocus);
    }

    private void reportMobileFocusDiagnostics(Throwable failure) {
        try {
            String diagnostics = (String) page.evaluate("() => globalThis.mobileFocusDiagnostics()");
            System.err.println("SlimSelect focus diagnostics (Chromium " + browser.version() + ")\n"
                    + diagnostics + "\nPage errors: " + pageErrors);
        } catch (RuntimeException diagnosticFailure) {
            failure.addSuppressed(diagnosticFailure);
        }
    }

    @Test
    void pendingCloseCallbackDoesNotConsumeFocusRestorationForTheNextClose() {
        page.evaluate("""
                async () => {
                    const moduleUrl = performance.getEntriesByType('resource')
                        .find(resource => new URL(resource.name).pathname === '/js/modules/utils/SlimSelect.js').name;
                    const {createSlimSelect} = await import(moduleUrl);
                    const select = document.getElementById('es-test-tags').cloneNode(true);
                    select.id = 'es-test-focus-race';
                    document.getElementById('es-test-form').append(select);
                    globalThis.focusRaceCallbacks = 0;
                    const slim = createSlimSelect({
                        select,
                        settings: {modal: 'on'},
                        events: {afterClose: () => { globalThis.focusRaceCallbacks++; }}
                    });
                    slim.open();
                    await slim.lifecycle.requestClose({source: 'select', selectionChanged: false});
                    const finalize = slim.render.finalizeModalClose.bind(slim.render);
                    slim.render.finalizeModalClose = () => {
                        finalize();
                        slim.render.main.main.blur();
                    };
                    const waitForAnimation = slim.render.waitForAnimation.bind(slim.render);
                    slim.render.waitForAnimation = (phase, signal) => {
                        if (phase === 'close') {
                            return new Promise(resolve => { globalThis.finishFocusRaceClose = resolve; });
                        }
                        return waitForAnimation(phase, signal);
                    };
                    slim.open();
                    slim.close({source: 'escape', selectionChanged: false});
                }
                """);
        page.waitForFunction("() => globalThis.focusRaceCallbacks === 1");
        page.evaluate("() => globalThis.finishFocusRaceClose()");
        page.waitForFunction("() => globalThis.focusRaceCallbacks === 2");
        assertThat(page.locator("#es-test-focus-race + .ss-main")).isFocused();
    }

    @Test
    void userSelectInsideBootstrapModalKeepsTheNativeDropdownAndItsFocus() {
        page.setViewportSize(390, 844);
        page.evaluate("""
                async () => {
                    const modal = document.createElement('div');
                    modal.id = 'es-test-bootstrap-modal';
                    modal.className = 'modal';
                    modal.tabIndex = -1;
                    modal.innerHTML = '<div id="es-test-modal-dialog" class="modal-dialog"><div id="es-test-modal-content" class="modal-content"><select id="es-test-modal-users" multiple data-es-check-list="false"></select></div></div>';
                    document.body.append(modal);
                    const {default: SelectUser} = await import('/js/modules/utils/SelectUser.js?version=@resource.version@');
                    new SelectUser('es-test-modal-users', 3, null, {});
                    bootstrap.Modal.getOrCreateInstance(modal).show();
                }
                """.replace("@resource.version@", PlaywrightTestSupport.resourceVersion()));
        page.locator("#es-test-modal-users + .ss-main").click();
        assertThat(page.locator(".ss-modal-overlay")).isHidden();
        assertThat(page.locator("#es-test-bootstrap-modal")).hasClass(java.util.regex.Pattern.compile(".*show.*"));
        Locator search = page.locator("#es-test-bootstrap-modal .ss-search input");
        assertThat(search).isFocused();
        search.fill("alice");
        assertThat(page.locator("#es-test-bootstrap-modal .ss-option")).hasCount(1);
        search.press("ArrowDown");
        search.press("Enter");
        assertThat(page.evaluate("() => document.getElementById('es-test-modal-users').slim.getSelected()"))
                .isEqualTo(List.of("alice@example.org"));
        page.evaluate("() => bootstrap.Modal.getInstance(document.getElementById('es-test-bootstrap-modal')).hide()");
        assertThat(page.locator("#es-test-bootstrap-modal")).isHidden();
    }

    private void selectUser(String query) {
        page.locator("#es-test-users + .ss-main").click();
        Locator search = page.locator(".es-select-users-content input[type=search]");
        search.fill(query);
        assertThat(page.locator(".es-select-users-content .ss-option").filter(
                new Locator.FilterOptions().setHasText(query + "@example.org"))).hasCount(1);
        search.press("ArrowDown");
        search.press("Enter");
        assertThat(page.locator("#es-test-users + .ss-main")).hasAttribute("aria-expanded", "false");
    }

    @ParameterizedTest
    @ValueSource(ints = {390, 1440})
    void fastSignUsesNativeValidationAndKeepsUserStyles(int width) throws IOException {
        openWizardModal("wiz-fast-sign.html", width);
        page.evaluate("() => wizardUi.initFastSignSteps()");
        Locator control = page.locator("#es-id-recipients-emails-1 + .ss-main");
        assertThat(control).hasCSS("min-height", "54px");
        double height = control.boundingBox().height;
        page.locator("#es-id-fast-sign-next").click();
        Locator browser = page.locator("#es-test-wizard-root file-pond");
        assertThat(browser.locator("button[data-browse]")).isFocused();
        assertThat(browser.evaluate("input => input.validity.valueMissing && input.validationMessage.length > 0")).isEqualTo(true);
        assertThat(page.locator("#es-id-fast-sign-step-1")).isVisible();
        addWizardDocument();
        page.locator("#es-id-fast-sign-next").click();
        assertThat(page.locator("#es-id-recipients-emails-1")).isFocused();
        assertThat(control).hasClass(Pattern.compile(".*invalid.*"));
        assertThat(control).hasClass(Pattern.compile(".*es-select-users.*"));
        assertThat(control).hasCSS("min-height", "54px");
        assertThat(control.boundingBox().height).isEqualTo(height);
        assertThat(page.locator("#es-test-wizard-root .invalid-feedback")).hasCount(0);
        assertThat(page.evaluate("() => wizardInvalidEvents.every(event => !event.cancelled && event.message.length > 0)"))
                .isEqualTo(true);
        // Tabbing out of native validation returns to SlimSelect's keyboard control.
        page.keyboard().press("Tab");
        assertThat(control).isFocused();
        control.click();
        page.waitForFunction("""
                () => {
                    const control = wizardUi.recipientsEmailsSelect.slimSelect.render.main.main.getBoundingClientRect();
                    const content = wizardUi.recipientsEmailsSelect.slimSelect.render.content.main.getBoundingClientRect();
                    return Math.abs(content.top - control.bottom) < 3 && Math.abs(content.left - control.left) < 3;
                }
                """);
        page.evaluate("""
                () => {
                    const slim = wizardUi.recipientsEmailsSelect.slimSelect;
                    slim.setData([{value:'alice@example.org', text:'Alice'}]);
                    slim.setSelected(['alice@example.org']);
                    slim.close();
                }
                """);
        Locator remove = control.locator(".ss-value-delete");
        assertThat(remove).hasCSS("display", "flex");
        assertThat(remove).hasCSS("align-items", "center");
        assertThat(remove.locator("i")).hasCount(1);
        assertThat(remove.evaluate("""
                button => {
                    const buttonBounds = button.getBoundingClientRect();
                    const iconBounds = button.querySelector('i').getBoundingClientRect();
                    return Math.abs(buttonBounds.top + buttonBounds.height / 2 - iconBounds.top - iconBounds.height / 2) < 1;
                }
                """)).isEqualTo(true);
        page.locator("#es-id-fast-sign-next").click();
        assertThat(page.locator("#es-id-fast-sign-step-2")).isVisible();
    }

    @ParameterizedTest
    @ValueSource(ints = {390, 1440})
    void selfSignUsesNativeFileValidation(int width) throws IOException {
        openWizardModal("wiz-self-sign.html", width);
        page.evaluate("""
                () => {
                    globalThis.wizardSubmissions = 0;
                    document.getElementById('es-id-start-workflow-form').addEventListener('submit', event => {
                        event.preventDefault();
                        wizardSubmissions++;
                    });
                    document.getElementById('es-id-fast-form-submit').click();
                }
                """);
        Locator browser = page.locator("#es-test-wizard-root file-pond");
        assertThat(browser.locator("button[data-browse]")).isFocused();
        assertThat(browser.evaluate("input => input.validity.valueMissing && input.validationMessage.length > 0")).isEqualTo(true);
        assertThat(page.evaluate("wizardSubmissions")).isEqualTo(0);
        addWizardDocument();
        page.evaluate("() => document.getElementById('es-id-fast-form-submit').click()");
        assertThat(page.evaluate("wizardSubmissions")).isEqualTo(1);
        assertThat(page.evaluate("() => wizardInvalidEvents.every(event => !event.cancelled)" )).isEqualTo(true);
    }

    private void openWizardModal(String templateName, int width) throws IOException {
        page.setViewportSize(width, 900);
        page.addStyleTag(new Page.AddStyleTagOptions().setContent(resourceText("static/css/overrides.css")));
        Matcher matcher = Pattern.compile("#\\{([^}]+)}").matcher(resourceText("templates/user/wizard/" + templateName));
        String template = matcher.replaceAll(result -> Matcher.quoteReplacement(HtmlUtils.htmlEscape(
                messages.getMessage(result.group(1), null, Locale.FRENCH))));
        page.evaluate("""
                async html => {
                    const {default: FilesInput} = await import('/js/modules/utils/FilesInput.js?version=@resource.version@');
                    const modal = document.createElement('div');
                    modal.id = 'es-test-wizard-modal';
                    modal.className = 'modal';
                    modal.tabIndex = -1;
                    modal.innerHTML = '<div class="modal-dialog modal-dialog-centered modal-dialog-scrollable"><div id="es-test-wizard-root" class="modal-content"></div></div>';
                    document.body.append(modal);
                    const root = modal.querySelector('.modal-content');
                    root.innerHTML = html;
                    root.querySelectorAll('*').forEach(element => {
                        if (element.hasAttribute('th:text')) element.textContent = element.getAttribute('th:text');
                    });
                    const input = root.querySelector('#es-id-multipart-files');
                    globalThis.wizardFilesInput = new FilesInput(input, null, {}, [], false, null);
                    globalThis.wizardInvalidEvents = [];
                    root.addEventListener('invalid', event => {
                        queueMicrotask(() => wizardInvalidEvents.push({cancelled:event.defaultPrevented, message:event.target.validationMessage}));
                    }, true);
                    bootstrap.Modal.getOrCreateInstance(modal).show();
                }
                """.replace("@resource.version@", PlaywrightTestSupport.resourceVersion()), template);
        String globalUi = resourceText("static/js/modules/ui/GlobalUi.js");
        int invalidStart = globalUi.indexOf("document.addEventListener('invalid',");
        int invalidEnd = globalUi.indexOf("document.addEventListener('click',", invalidStart);
        page.addScriptTag(new Page.AddScriptTagOptions().setContent("let offset = 300;\n" + globalUi.substring(invalidStart, invalidEnd)));
        String wizard = resourceText("static/js/modules/ui/WizUi.js").replaceAll("(?m)^import .*\\R", "")
                .replace("export class", "class");
        page.addScriptTag(new Page.AddScriptTagOptions().setContent(wizard + """
                globalThis.wizardUi = Object.create(WizUi.prototype);
                wizardUi.div = document.getElementById('es-test-wizard-root');
                wizardUi.modal = document.getElementById('es-test-wizard-modal');
                wizardUi.fileInput = wizardFilesInput;
                const select = wizardUi.div.querySelector('#es-id-recipients-emails-1');
                if (select != null) {
                    select.dataset.esCheckList = 'false';
                    wizardUi.recipientsEmailsSelect = new testUsers.constructor(select.id, null, null, null);
                }
                """));
    }

    private void addWizardDocument() {
        page.locator("#es-test-wizard-root file-pond input[type=file]").setInputFiles(new com.microsoft.playwright.options.FilePayload(
                "validation.pdf", "application/pdf", "%PDF-1.4\n%%EOF".getBytes(StandardCharsets.UTF_8)));
        assertThat(page.locator("#es-test-wizard-root file-pond [part=entry-info-main]")).hasText("validation.pdf");
        page.waitForFunction("() => wizardFilesInput.fileInput.getFiles().every(file => file.status === 'idle')");
    }

    private void serveResource(Route route) {
        try {
            String path = URI.create(route.request().url()).getPath();
            if (path.equals("/")) {
                String html = resourceText("slim-select/migration.html");
                html = html.replace("<!-- templates -->", resourceText("templates/fragments/users/select-templates.html")
                        + resourceText("templates/fragments/widgets/common.html")
                        + resourceText("templates/fragments/widgets/tags.html")
                        + resourceText("templates/fragments/widgets/file-preview.html")
                        + resourceText("templates/fragments/signbooks/client-templates.html"));
                Matcher matcher = Pattern.compile("#\\{([^}]+)}").matcher(html);
                html = matcher.replaceAll(result -> Matcher.quoteReplacement(HtmlUtils.htmlEscape(
                        messages.getMessage(result.group(1), null, Locale.FRENCH))));
                route.fulfill(new FulfillOptions().setContentType("text/html").setBody(html));
            } else if (path.equals("/messages.js")) {
                I18nController controller = new I18nController(new I18nMessageService(messages), new ObjectMapper());
                route.fulfill(new FulfillOptions().setContentType("application/javascript")
                        .setBody(controller.messages(Locale.FRENCH).getBody()));
            } else if (path.equals("/user/users/search-user")) {
                String query = URI.create(route.request().url()).getQuery();
                String body = "[]";
                if (query.contains("alice")) {
                    body = "[{\"mail\":\"alice@example.org\",\"displayName\":\"Alice Example\"}]";
                } else if (query.contains("bob")) {
                    body = "[{\"mail\":\"bob@example.org\",\"displayName\":\"Bob Example\"}]";
                }
                route.fulfill(new FulfillOptions().setContentType("application/json").setBody(body));
            } else if (path.equals("/ws-secure/ui/favorites/users")) {
                route.fulfill(new FulfillOptions().setContentType("application/json").setBody("[]"));
            } else {
                String resource = "static" + path;
                if (path.startsWith("/vendor/bootstrap/") || path.startsWith("/vendor/pdfjs-dist/")) {
                    resource = PlaywrightTestSupport.vendorResource(path);
                } else if (path.startsWith("/vendor/")) {
                    resource = "static" + path;
                }
                String contentType = "application/javascript";
                if (path.endsWith(".css")) {
                    contentType = "text/css";
                }
                route.fulfill(new FulfillOptions().setContentType(contentType).setBody(resourceText(resource)));
            }
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    private String resourceText(String path) throws IOException {
        try (InputStream stream = getClass().getClassLoader().getResourceAsStream(path)) {
            if (stream == null) {
                throw new IOException(path);
            }
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
