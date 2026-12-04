package org.esupportail.esupsignature.web.template;

import com.microsoft.playwright.*;
import org.junit.jupiter.api.*;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;

class PdfFormFieldsBrowserIT {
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
    private final List<String> errors = new ArrayList<>();

    @BeforeEach
    void setup() {
        page = browser.newPage();
        page.onPageError(errors::add);
        page.context().route("http://signature.test/**", route -> {
            String path = java.net.URI.create(route.request().url()).getPath();
            try {
                if (path.equals("/")) {
                    route.fulfill(new Route.FulfillOptions().setContentType("text/html; charset=utf-8").setBody(fixture()));
                } else if (path.equals("/reference")) {
                    route.fulfill(new Route.FulfillOptions().setBody("reference"));
                } else {
                    String resource = switch (path) {
                        case "/autocomplete.js" -> "static/vendor/@tarekraafat/autocomplete.js/dist/autoComplete.min.js";
                        default -> "static" + path;
                    };
                    try (InputStream stream = getClass().getClassLoader().getResourceAsStream(resource)) {
                        if (stream == null) {
                            route.fulfill(new Route.FulfillOptions().setStatus(404));
                            return;
                        }
                        route.fulfill(new Route.FulfillOptions().setContentType("text/javascript")
                                .setBody(new String(stream.readAllBytes(), StandardCharsets.UTF_8)));
                    }
                }
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });
        page.navigate("http://signature.test/");
        page.waitForFunction("() => window.fieldsReady === true");
    }

    @AfterEach
    void cleanup() {
        try {
            assertEquals(List.of(), errors);
            assertEquals("undefined", page.evaluate("typeof window.jQuery"));
            assertEquals("undefined", page.evaluate("typeof window.$"));
        } finally {
            if (page != null) page.context().close();
        }
    }

    @Test
    void repeatedWidgetsHaveUniqueIdsAndKeepAcroFormNamesAndValues() {
        assertEquals(true, page.evaluate("""
                () => {
                    const inputs = [...document.querySelectorAll('section input, section textarea, section select')];
                    return inputs.every(e => e.id.startsWith('es-id-pdf-field-'))
                        && new Set(inputs.map(e => e.id)).size === inputs.length;
                }
                """));
        assertThat(page.locator("[name='PRENOM_DEMANDE_AUTORISATION']")).hasCount(2);
        assertThat(page.locator("#es-id-pdf-field-16R")).isEditable();
        assertThat(page.locator("#es-id-pdf-field-17R")).isEditable();
        assertThat(page.locator("#es-id-pdf-field-18R")).isDisabled();
        page.locator("#es-id-pdf-field-16R").fill("Alice");
        page.locator("#es-id-pdf-field-17R").fill("Alice");
        page.locator("#es-id-pdf-field-19R").check();
        page.locator("#es-id-pdf-field-21R").fill("Comment");
        page.locator("#es-id-pdf-field-22R").selectOption("FR");
        page.locator("#es-id-pdf-field-23R").check();
        page.evaluate("() => manager.saveValues(items)");
        assertEquals("Alice", page.evaluate("() => viewer.savedFields.get('PRENOM_DEMANDE_AUTORISATION')"));
        assertEquals("yes", page.evaluate("() => viewer.savedFields.get('CHOIX')"));
        assertEquals("Comment", page.evaluate("() => viewer.savedFields.get('COMMENTAIRES')"));
        assertEquals("FR", page.evaluate("() => viewer.savedFields.get('PAYS')"));
        assertEquals("on", page.evaluate("() => viewer.savedFields.get('ACCORD')"));
        page.evaluate("() => { document.getElementById('es-id-pdf-field-16R').value = ''; manager.restoreValues(items); }");
        assertThat(page.locator("#es-id-pdf-field-16R")).hasValue("Alice");
    }

    @Test
    void linkButtonsRemainScopedToTheirWidgetAfterRenderingAgain() {
        page.waitForFunction("() => viewer.linkValidationStates.get('DOCUMENTATION')?.status === 'reachable'");
        assertThat(page.locator("#es-id-pdf-field-24R-test")).isEnabled();
        assertThat(page.locator("#es-id-pdf-field-25R-link")).hasAttribute("href", "http://signature.test/reference");
        assertThat(page.locator("#es-id-pdf-field-25R")).hasAttribute("readonly", "");
        Page popup = page.waitForPopup(() -> page.locator("#es-id-pdf-field-24R-test").click());
        popup.waitForURL("http://signature.test/reference");
        popup.close();
        page.evaluate("() => manager.renderPdfFormWithFields(items)");
        assertThat(page.locator("#es-id-pdf-field-24R-test")).hasCount(1);
        assertThat(page.locator("#es-id-pdf-field-25R-link")).hasCount(1);
        assertEquals(true, page.evaluate("() => viewer.linkValidationStates.has('DOCUMENTATION') && !viewer.linkValidationStates.has('es-id-pdf-field-24R')"));
    }

    @Test
    void autocompleteUsesTheWidgetContainerWithoutRenamingThePdfField() {
        page.evaluate("() => manager.autocomplete(['Alice', 'Bob'], document.getElementById('es-id-pdf-field-16R'))");
        page.locator("#es-id-pdf-field-16R").focus();
        page.locator("#es-id-pdf-field-16R-completion [role='option']").filter(new Locator.FilterOptions().setHasText("Bob")).click();
        assertThat(page.locator("#es-id-pdf-field-16R")).hasValue("Bob");
        assertThat(page.locator("#es-id-pdf-field-16R")).hasAttribute("name", "PRENOM_DEMANDE_AUTORISATION");
        assertThat(page.locator("#es-id-pdf-field-17R")).hasValue("");
    }

    @Test
    void autocompleteKeepsLabelAndValueSeparateWithKeyboardAndReinitialization() {
        page.evaluate("""
                () => {
                    const input = document.getElementById('es-id-pdf-field-16R');
                    manager.autocomplete(['Previous'], input);
                    manager.autocomplete([{label: 'Alice <img src=x>', value: 'alice@example.org'}], input);
                }
                """);
        page.locator("#es-id-pdf-field-16R").focus();
        assertThat(page.locator("#es-id-pdf-field-16R-completion")).hasCount(1);
        assertThat(page.locator("#es-id-pdf-field-16R-completion [role='option']")).hasText("Alice <img src=x>");
        assertThat(page.locator("#es-id-pdf-field-16R-completion img")).hasCount(0);
        page.keyboard().press("ArrowDown");
        page.keyboard().press("Enter");
        assertThat(page.locator("#es-id-pdf-field-16R")).hasValue("alice@example.org");
        assertThat(page.locator("#es-id-pdf-field-16R")).hasAttribute("name", "PRENOM_DEMANDE_AUTORISATION");
    }

    @Test
    void autocompleteCancelsAnObsoleteQueryAndPreservesEncodedSearchValues() {
        page.route("**/user/users/search-extvalue?**", route -> route.fulfill(new Route.FulfillOptions()
                .setContentType("application/json").setBody("[{\"text\":\"Alice\",\"value\":\"alice@example.org\"}]")));
        Request request = page.waitForRequest("**/user/users/search-extvalue?**", () -> page.evaluate("""
                async () => {
                    const input = document.createElement('input');
                    input.id = 'es-id-test-autocomplete-network';
                    input.className = 'search-completion';
                    input.setAttribute('search-completion-service-name', 'A & B');
                    input.setAttribute('search-completion-type', 'displayName');
                    input.setAttribute('search-completion-return', 'mail');
                    document.body.append(input);
                    manager.listenToSearchCompletion();
                    const source = (request, respond) => autocompleteInstances.get(input).data.src(request.term).then(respond);
                    const nativeFetch = window.fetch;
                    window.autocompleteReplies = [];
                    window.autocompleteAborted = false;
                    window.fetch = (url, options) => String(url).includes('obsolete')
                        ? new Promise((resolve, reject) => options.signal.addEventListener('abort', () => {
                            window.autocompleteAborted = true;
                            reject(new DOMException('', 'AbortError'));
                        })) : nativeFetch(url, options);
                    try {
                        const oldQuery = source({term: 'obsolete'}, data => autocompleteReplies.push(data));
                        await source({term: 'Alice + é'}, data => autocompleteReplies.push(data));
                        await oldQuery;
                    } finally {
                        window.fetch = nativeFetch;
                    }
                }
                """));
        String query = java.net.URLDecoder.decode(java.net.URI.create(request.url()).getRawQuery(), StandardCharsets.UTF_8);
        org.junit.jupiter.api.Assertions.assertTrue(query.contains("searchString=Alice + é"));
        org.junit.jupiter.api.Assertions.assertTrue(query.contains("serviceName=A & B"));
        assertEquals(true, page.evaluate("() => autocompleteAborted"));
        assertEquals(1, ((Number) page.evaluate("() => autocompleteReplies.filter(data => data.length === 0).length")).intValue());
        assertEquals("alice@example.org", page.evaluate("() => autocompleteReplies.find(data => data.length > 0)[0].value"));
    }

    @Test
    void autocompleteReleasesTheWidgetAfterAnHttpFailure() {
        page.route("**/user/users/search-extvalue?**", route -> route.fulfill(new Route.FulfillOptions().setStatus(500)));
        page.evaluate("""
                async () => {
                    const input = document.createElement('input');
                    input.id = 'es-id-test-autocomplete-error';
                    input.className = 'search-completion';
                    document.body.append(input);
                    manager.listenToSearchCompletion();
                    window.autocompleteErrorReplies = 0;
                    await autocompleteInstances.get(input).data.src('Alice').then(data => {
                        if (data.length === 0) autocompleteErrorReplies++;
                    });
                }
                """);
        assertEquals(1, ((Number) page.evaluate("() => autocompleteErrorReplies")).intValue());
    }

    @Test
    void requiredFieldWarningFocusesByNameEvenWhenTheNameContainsSelectorCharacters() {
        page.evaluate("() => { viewer.dataFields = [viewer.dataFields.find(f => f.name === 'NOM.DEMANDE[0]')]; manager.saveValues(items); }");
        page.evaluate("() => manager.checkForm()");
        page.waitForFunction("() => document.activeElement.id === 'es-id-pdf-field-26R'");
    }

    @Test
    void nativeFieldsPreserveMultipleSelectionsAndUncheckedCheckboxValues() {
        page.evaluate("""
                () => {
                    const select = document.createElement('select');
                    select.name = 'CHOIX.MULTIPLE[0]';
                    select.multiple = true;
                    select.innerHTML = '<option value="A" selected>A</option><option value="B">B</option><option value="C" selected>C</option>';
                    document.getElementById('es-id-pdf').append(select);
                    manager.saveValue({fieldName: select.name});
                    select.options[0].selected = false;
                    select.options[1].selected = true;
                    select.options[2].selected = false;
                    manager.restoreValues([{fieldName: select.name}]);
                    document.getElementById('es-id-pdf-field-23R').checked = false;
                    manager.saveValue({fieldName: 'ACCORD'});
                }
                """);
        assertEquals(List.of("A", "C"), page.evaluate("viewer.savedFields.get('CHOIX.MULTIPLE[0]')"));
        assertEquals(List.of("A", "C"), page.evaluate("Array.from(document.getElementsByName('CHOIX.MULTIPLE[0]')[0].selectedOptions, option => option.value)"));
        assertEquals("off", page.evaluate("viewer.savedFields.get('ACCORD')"));
        page.evaluate("""
                async () => {
                    await manager.renderPdfFormWithFields(items);
                    await manager.renderPdfFormWithFields(items);
                    window.fieldChanges = 0;
                    viewer.fireEvent = () => fieldChanges++;
                }
                """);
        page.locator("#es-id-pdf-field-23R").click();
        assertEquals(1, ((Number) page.evaluate("fieldChanges")).intValue());
    }

    private String fixture() {
        org.thymeleaf.templateresolver.ClassLoaderTemplateResolver resolver = new org.thymeleaf.templateresolver.ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        org.thymeleaf.spring6.SpringTemplateEngine engine = new org.thymeleaf.spring6.SpringTemplateEngine();
        engine.setTemplateResolver(resolver);
        org.springframework.context.support.ResourceBundleMessageSource messages = new org.springframework.context.support.ResourceBundleMessageSource();
        messages.setBasename("i18n/messages");
        messages.setDefaultEncoding("UTF-8");
        messages.setFallbackToSystemLocale(false);
        engine.setTemplateEngineMessageSource(messages);
        String templates = engine.process("fragments/widgets/client-templates", java.util.Set.of("templates"), new org.thymeleaf.context.Context(java.util.Locale.FRENCH));
        return """
                <!doctype html><html><head><script src='/autocomplete.js'></script><script src='/js/modules/utils/Autocomplete.js'></script></head>
                <body><div id='es-id-workspace-pdf'><div id='es-id-pdf' class='annotationLayer'></div></div>
                <script type='module'>
                import {PdfFormManager} from '/js/modules/utils/pdf/PdfFormManager.js';
                import {PdfLinkFieldValidator} from '/js/modules/utils/pdf/PdfLinkFieldValidator.js';
                import {PdfNavigationController} from '/js/modules/utils/pdf/PdfNavigationController.js';
                window.viewer = {dataFields: [], disableAllFields: false, savedFields: new Map(), fireEvent() {},
                    linkValidationStates: new Map(), linkValidationTimers: new Map(),
                    linkValidationControllers: new Map(), linkValidationSeq: new Map()};
                viewer.linkFieldValidator = new PdfLinkFieldValidator(viewer);
                viewer.navigationController = new PdfNavigationController(viewer);
                const bindAutocomplete = globalThis.esAutocomplete;
                window.autocompleteInstances = new WeakMap();
                globalThis.esAutocomplete = (input, options) => {
                    const instance = bindAutocomplete(input, options);
                    autocompleteInstances.set(input, instance);
                    return instance;
                };
                window.manager = new PdfFormManager(viewer);
                window.items = [];
                const add = (id, name, type, html, editable = true, buttonValue = null) => {
                    document.getElementById('es-id-pdf').insertAdjacentHTML('beforeend', `<section data-annotation-id='${id}' class='textWidgetAnnotation hasOwnCanvas' style='position:relative;width:320px;min-height:32px;margin-bottom:8px'>${html}</section>`);
                    items.push({id, fieldName: name, fieldType: 'Tx', fieldValue: '', readOnly: true, buttonValue});
                    if (!viewer.dataFields.some(f => f.name === name)) {
                        viewer.dataFields.push({name, type, editable, readOnly: false, required: name === 'NOM.DEMANDE[0]'});
                    }
                };
                add('16R', 'PRENOM_DEMANDE_AUTORISATION', 'text', '<input disabled>');
                add('17R', 'PRENOM_DEMANDE_AUTORISATION', 'text', '<input disabled>');
                add('18R', 'VERROUILLE', 'text', '<input disabled>', false);
                add('19R', 'CHOIX', 'radio', '<input type="radio">', true, 'yes');
                add('20R', 'CHOIX', 'radio', '<input type="radio">', true, 'no');
                add('21R', 'COMMENTAIRES', 'text', '<textarea disabled></textarea>');
                add('22R', 'PAYS', 'text', '<select disabled><option value="FR">FR</option></select>');
                add('23R', 'ACCORD', 'checkbox', '<input type="checkbox">');
                add('24R', 'DOCUMENTATION', 'link', '<input>');
                add('25R', 'LIEN_FIXE', 'link', '<input>', false);
                add('26R', 'NOM.DEMANDE[0]', 'text', '<input>');
                viewer.dataFields.filter(f => f.type === 'link').forEach(f => f.defaultValue = 'http://signature.test/reference');
                window.esupDialog = {alert: ({callback}) => callback()};
                window.bootstrap = {Modal: {getOrCreateInstance: () => ({hide() {}})}};
                manager.renderPdfFormWithFields(items);
                window.fieldsReady = true;
                </script>
                """ + templates + "</body></html>";
    }
}
