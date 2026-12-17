package org.esupportail.esupsignature.web.template;

import org.esupportail.esupsignature.service.I18nMessageService;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.esupportail.esupsignature.playwright.PlaywrightTestSupport;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.microsoft.playwright.*;
import org.esupportail.esupsignature.entity.Tag;
import org.esupportail.esupsignature.web.controller.I18nController;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.esupportail.esupsignature.dto.page.user.signrequest.ShowSignRequestDto;
import org.esupportail.esupsignature.dto.page.user.signbook.SignBookLightDto;
import org.esupportail.esupsignature.dto.page.user.signbook.RequestTagSelectionDto;
import org.esupportail.esupsignature.dto.page.user.signbook.SignBookTagColumnDto;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.thymeleaf.context.Context;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;

class SelectTagsBrowserIT {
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
    private final List<String> jqueryRequests = new ArrayList<>();

    @AfterEach
    void cleanup() {
        if (page != null) {
            assertEquals(true, page.evaluate("() => window.jQuery === undefined && window.$ === undefined"));
            page.context().close();
        }
        assertEquals(List.of(), errors);
        assertEquals(List.of(), jqueryRequests);
    }

    @ParameterizedTest
    @ValueSource(strings = {"admin/forms/list", "admin/forms/update", "admin/workflows/list", "admin/workflows/update"})
    void tagSelectorsKeepColorsSelectionAndNativeFormBehavior(String template) throws Exception {
        openSelector(template);
        assertThat(page.locator("#es-id-tags-selected .badge")).hasText("RH <Urgent>");
        assertThat(page.locator("#es-id-tags-selected .badge")).hasCSS("text-transform", "none");
        assertThat(page.locator("#es-id-tags-selected b")).hasCount(0);
        assertEquals("rgb(171, 205, 239)", page.locator("#es-id-tags-selected .badge")
                .evaluate("element => getComputedStyle(element).backgroundColor"));
        assertEquals(List.of("1"), page.evaluate("() => document.getElementById('es-id-tags').slim.getSelected()"));
        if (template.equals("admin/forms/update")) {
            assertThat(page.locator("#es-id-tags")).isDisabled();
            assertThat(page.locator("#es-id-tags-remove-1")).isHidden();
            assertEquals(List.of(), page.evaluate("() => new FormData(document.getElementById('es-id-tags-test-form')).getAll('tags')"));
            return;
        }
        page.locator("#es-id-tags-selected").click();
        Locator option = page.locator("#es-id-tags-options .ss-option").filter(new Locator.FilterOptions().setHasText("Finance"));
        assertEquals("rgb(18, 52, 86)", option.locator(".badge").evaluate("element => getComputedStyle(element).backgroundColor"));
        assertThat(option.locator(".badge")).hasCSS("text-transform", "none");
        option.click();
        assertThat(page.locator("#es-id-tags-selected .badge")).hasCount(2);
        assertEquals(List.of("1", "2"), page.evaluate("() => new FormData(document.getElementById('es-id-tags-test-form')).getAll('tags')"));
        assertThat(page.locator("#es-id-tags-remove-1")).hasAttribute("aria-label", "Supprimer : RH <Urgent>");
        page.locator("#es-id-tags-remove-1").click();
        assertEquals(List.of("2"), page.evaluate("() => new FormData(document.getElementById('es-id-tags-test-form')).getAll('tags')"));
        assertEquals(2, ((Number) page.evaluate("() => window.tagsChanges")).intValue());
        assertEquals(true, page.evaluate("""
                async () => {
                    const {initSelectTags} = await import('/js/modules/utils/SelectTags.js');
                    const select = document.getElementById('es-id-tags');
                    return initSelectTags(select) === select.slim && document.querySelectorAll('#es-id-tags-selected').length === 1;
                }
                """));
    }

    @ParameterizedTest
    @ValueSource(strings = {"admin/forms/list", "admin/workflows/list"})
    void tagFiltersKeepOtherQueryParameters(String template) throws Exception {
        openSelector(template);
        page.navigate("http://signature.test/?keep=1");
        page.waitForFunction("() => window.tagsReady === true");
        page.evaluate("""
                async () => {
                    document.body.classList.add('es-admin-list-loading');
                    document.body.setAttribute('aria-busy', 'true');
                    document.getElementById('es-id-tags-test-form').classList.add('admin-list-filters', 'admin-list-filters-loading');
                    await import('/js/modules/bootstrap/AdminListBootstrap.js');
                }
                """);
        assertEquals(false, page.locator("#es-id-tags-test-form")
                .evaluate("element => element.classList.contains('admin-list-filters-loading')"));
        assertThat(page.locator("body")).hasAttribute("aria-busy", "false");
        page.locator("#es-id-tags-selected").click();
        page.locator("#es-id-tags-options .ss-option").filter(new Locator.FilterOptions().setHasText("Finance")).click();
        page.waitForURL("**selectedTags=1%2C2");
        assertEquals("1", page.evaluate("() => new URL(location.href).searchParams.get('keep')"));
    }

    @Test
    void tagEditorLocksTheColorToTheSelectedParent() throws Exception {
        openSelector("admin/tags/list");
        Locator createColor = page.locator("#es-id-tag-color");
        assertThat(createColor).isEnabled();
        setTagModalVisible("es-id-new-tag", true);
        Locator pickerValue = page.locator("#clr-color-value");
        assertThat(page.locator("#es-id-tag-color-picker #clr-picker")).isVisible();
        pickerValue.fill("#13579b");
        pickerValue.press("Tab");
        assertThat(createColor).hasValue("#13579b");
        page.locator("#es-tag-new-parent").selectOption("1");
        assertThat(createColor).isDisabled();
        assertThat(page.locator("#es-tag-new-inherited-color > span").first()).hasCSS("background-color", "rgb(171, 205, 239)");
        assertEquals(false, createColor.evaluate("input => new FormData(input.form).has('color')"));
        page.locator("#es-tag-new-parent").selectOption("");
        assertThat(createColor).isEnabled();
        assertThat(createColor).hasValue("#13579b");
        assertThat(pickerValue).hasValue("#13579b");
        assertEquals("#13579b", createColor.evaluate("input => new FormData(input.form).get('color')"));
        setTagModalVisible("es-id-new-tag", false);
        assertThat(page.locator("#es-id-new-tag")).isHidden();
        setTagModalVisible("modal-update-2", true);
        assertThat(page.locator("#es-tag-new-inherited-color")).isHidden();

        Locator editColor = page.locator("#es-tag-color-2");
        assertThat(editColor).isDisabled();
        assertThat(page.locator("#es-tag-inherited-color-2 > span").first()).hasCSS("background-color", "rgb(171, 205, 239)");
        page.locator("#es-tag-parent-2").selectOption("3");
        assertThat(page.locator("#es-tag-inherited-color-2 > span").first()).hasCSS("background-color", "rgb(170, 17, 85)");
        assertThat(editColor).isDisabled();
        page.locator("#es-tag-parent-2").selectOption("");
        assertThat(editColor).isEnabled();
        assertThat(page.locator("#es-tag-color-2-picker #clr-picker")).isVisible();
        assertThat(pickerValue).hasValue("#abcdef");
        pickerValue.fill("#2468ac");
        pickerValue.press("Tab");
        assertThat(editColor).hasValue("#2468ac");
        page.locator("#es-tag-parent-2").selectOption("1");
        assertThat(page.locator("#es-tag-color-2-picker")).isHidden();
        page.locator("#es-tag-parent-2").selectOption("");
        assertThat(pickerValue).hasValue("#2468ac");
        setTagModalVisible("modal-update-2", false);
        assertThat(page.locator("#modal-update-2")).isHidden();
        setTagModalVisible("es-id-new-tag", true);
        assertThat(page.locator("#es-id-tag-color-picker #clr-picker")).isVisible();
        assertThat(pickerValue).hasValue("#13579b");
        assertThat(page.locator("#clr-picker")).hasCount(1);
        assertThat(pickerValue).hasAttribute("aria-label", "Valeur de la couleur");
    }

    @Test
    void standaloneRequestTagsUseTheSharedSelectorAndSubmitTheirIds() throws Exception {
        openSelector("user/signrequests/includes/modals/update-signbook");
        assertThat(page.locator("#es-request-tags-selected .badge")).hasText("RH <Urgent>");
        page.locator("#es-request-tags-selected").click();
        page.locator("#es-request-tags-options .ss-option").filter(new Locator.FilterOptions().setHasText("Finance")).click();
        assertEquals(List.of("1", "2"), page.evaluate("() => new FormData(document.getElementById('es-id-tags-test-form')).getAll('tagIds')"));
        page.locator("#es-request-tags-remove-1").click();
        assertEquals(List.of("2"), page.evaluate("() => new FormData(document.getElementById('es-id-tags-test-form')).getAll('tagIds')"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"self", "fast"})
    void wizardCreationCarriesSelectedTagsWithoutUploadingFilesTwice(String type) throws Exception {
        openSelector("wizard:" + type);
        String selectId = "es-wizard-" + type + "-tags";
        page.locator("#" + selectId + "-selected").click();
        page.locator("#" + selectId + "-options .ss-option").filter(new Locator.FilterOptions().setHasText("Finance")).click();
        Object ids = page.evaluate("""
                async type => {
                    const {WizUi} = await import('/js/modules/ui/WizUi.js');
                    const wizard = Object.create(WizUi.prototype);
                    Object.assign(wizard, {div: document.querySelector('#es-id-tags-test-form'), newSignBookId: '',
                        csrf: {parameterName: '_csrf', token: 'token'}, fileInput: {},
                        disableButtons() {}, enableButtons() {}, uploadSignFilesOrSubmit() {}});
                    const originalFetch = window.fetch;
                    let submitted;
                    window.fetch = async (url, options) => {
                        submitted = new URLSearchParams(options.body);
                        return {ok: true, json: async () => 42};
                    };
                    try { await wizard.wizCreateSign(type); }
                    finally { window.fetch = originalFetch; }
                    return {ids: submitted.getAll('tagIds'), files: submitted.has('multipartFiles')};
                }
                """, type);
        assertEquals(java.util.Map.of("ids", List.of("1", "2"), "files", false), ids);
        assertEquals(true, page.evaluate("() => window.jQuery === undefined && window.$ === undefined"));
        if (type.equals("fast")) {
            page.route("**/user/wizard/update-fast-sign/**", route -> route.fulfill(new Route.FulfillOptions().setStatus(200).setBody("")));
            Request request = page.waitForRequest("**/user/wizard/update-fast-sign/**", () -> page.evaluate("""
                    async () => {
                        const {WizUi} = await import('/js/modules/ui/WizUi.js');
                        const wizard = Object.create(WizUi.prototype);
                        Object.assign(wizard, {div: document.querySelector('#es-id-tags-test-form'), newSignBookId: '42', pending: false,
                            csrf: {parameterName: '_csrf', token: 'token'}, buildSteps() { return []; }});
                        wizard.fastSignSubmitDatas();
                    }
                    """));
            assertEquals(true, request.url().contains("updateTags=true&tagIds=1&tagIds=2"));
            assertEquals("[]", request.postData());
            assertEquals(true, request.url().contains("multiSign=false&singleStep=false&singleSignWithAnnotation=false"));
            page.waitForURL("**/user/signbooks/42");
        }
    }

    private void setTagModalVisible(String id, boolean visible) {
        page.evaluate("""
                ([id, visible]) => new Promise(resolve => {
                    const element = document.getElementById(id);
                    const modal = bootstrap.Modal.getOrCreateInstance(element);
                    if (visible) {
                        element.addEventListener('shown.bs.modal', resolve, {once: true});
                        modal.show();
                    } else {
                        element.addEventListener('hidden.bs.modal', resolve, {once: true});
                        modal.hide();
                    }
                })
                """, List.of(id, visible));
    }

    @Test
    void resendModalSubmitsTheSelectedOtpMethods() throws Exception {
        openSelector("admin/forms/list");
        page.addStyleTag(new Page.AddStyleTagOptions().setUrl("/vendor/slim-select/dist/slimselect.css"));
        page.evaluate("""
                async () => {
                    const {GlobalUi} = await import('/js/modules/ui/GlobalUi.js');
                    const modal = document.createElement('div');
                    modal.id = 'es-id-test-resend-modal';
                    modal.className = 'modal d-block';
                    modal.innerHTML = '<form><label for="es-id-test-resend-methods">Modes de connexion autorisés</label>'
                        + '<select id="es-id-test-resend-methods" name="allowedExternalAuths" data-field="otp-methods" multiple required>'
                        + '<option value="sms" selected>Code PIN</option>'
                        + '<option value="proconnect" selected>ProConnect</option></select></form>';
                    document.body.append(modal);
                    GlobalUi.prototype.checkSlimSelect(modal);
                }
                """);
        Locator modal = page.locator("#es-id-test-resend-modal");
        modal.locator(".ss-main").press("Enter");
        modal.locator(".ss-option").filter(new Locator.FilterOptions().setHasText("Code PIN")).click();
        assertEquals(List.of("proconnect"), modal.locator("form")
                .evaluate("form => new FormData(form).getAll('allowedExternalAuths')"));
    }

    private void openSelector(String template) throws Exception {
        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("i18n/messages");
        messages.setDefaultEncoding("UTF-8");
        messages.setFallbackToSystemLocale(false);
        String fixture = fixture(template, messages);
        String translations = new I18nController(new I18nMessageService(messages), new ObjectMapper()).messages(Locale.FRENCH).getBody();
        page = browser.newPage();
        page.onPageError(errors::add);
        page.onRequest(request -> {
            if (request.url().toLowerCase(Locale.ROOT).contains("jquery")) {
                jqueryRequests.add(request.url());
            }
        });
        page.route("http://signature.test/**", route -> {
            String path = java.net.URI.create(route.request().url()).getPath();
            try {
                if (path.equals("/")) {
                    route.fulfill(new Route.FulfillOptions().setContentType("text/html").setBody(fixture));
                } else if (path.equals("/i18n.js")) {
                    route.fulfill(new Route.FulfillOptions().setContentType("text/javascript").setBody(translations));
                } else if (path.startsWith("/vendor/")) {
                    String resource = PlaywrightTestSupport.vendorResource(path);
                    try (InputStream stream = getClass().getClassLoader().getResourceAsStream(resource)) {
                        route.fulfill(new Route.FulfillOptions().setContentType(path.endsWith(".css") ? "text/css" : "text/javascript")
                                .setBodyBytes(stream.readAllBytes()));
                    }
                } else {
                    Path resource = Path.of("src/main/resources/static" + path);
                    if (Files.exists(resource)) {
                        route.fulfill(new Route.FulfillOptions().setContentType(path.endsWith(".css") ? "text/css"
                                        : path.endsWith(".js") ? "text/javascript" : "application/octet-stream")
                                .setBodyBytes(Files.readAllBytes(resource)));
                    } else {
                        route.fulfill(new Route.FulfillOptions().setStatus(404));
                    }
                }
            } catch (Exception exception) {
                throw new IllegalStateException(path, exception);
            }
        });
        page.navigate("http://signature.test/");
        page.waitForFunction("() => window.tagsReady === true");
    }

    private void openNativeGlobalUi(String markup) throws Exception {
        openSelector("admin/forms/list");
        page.addScriptTag(new Page.AddScriptTagOptions().setUrl("/vendor/bootstrap/dist/js/bootstrap.bundle.min.js"));
        page.evaluate("""
                async html => {
                    document.body.innerHTML = html;
                    delete document.documentElement.dataset.globalUiReady;
                    const {GlobalUi} = await import('/js/modules/ui/GlobalUi.js');
                    window.globalUi = new GlobalUi('test@example.org', {headerName: 'X-CSRF-TOKEN', token: 'token'}, '', 10000, 900);
                }
                """, markup);
        page.waitForFunction("() => document.documentElement.dataset.globalUiReady === 'true'");
    }

    @Test
    void nativeGlobalConstructorKeepsSidebarFileLabelsAndInvalidFieldScroll() throws Exception {
        openNativeGlobalUi("""
                <div id="es-id-sidebar"></div><div id="es-id-content"></div>
                <button id="sidebarCollapse"></button><button id="returnButton" class="d-none"></button>
                <label for="es-id-upload"></label><input id="es-id-upload" type="file" class="custom-file-input">
                <div style="height:1200px"></div><input id="es-id-required" required><div style="height:800px"></div>
                """);
        assertThat(page.locator("#sidebarCollapse")).isDisabled();
        assertThat(page.locator("#returnButton")).isVisible();
        page.evaluate("() => globalUi.toggleSideBarAction()");
        assertEquals("off", page.evaluate("() => localStorage.getItem('sideBarStatus')"));
        page.locator("#es-id-upload").setInputFiles(new com.microsoft.playwright.options.FilePayload(
                "<signed>.pdf", "application/pdf", new byte[]{1, 2}));
        assertThat(page.locator("label[for='es-id-upload']")).hasText("<signed>.pdf");
        assertThat(page.locator("label[for='es-id-upload'] > *")).hasCount(0);
        page.evaluate("() => document.getElementById('es-id-required').checkValidity()");
        assertThat(page.locator("#es-id-required")).hasClass("invalid");
        assertEquals(true, page.evaluate("() => Math.abs(document.getElementById('es-id-required').getBoundingClientRect().top - 300) < 2"));
    }

    @Test
    void nativeClickableRowsAndRefreshedCellsNavigateOnceAndRespectInteractiveChildren() throws Exception {
        openNativeGlobalUi("""
                <table><tbody>
                <tr class="es-clickable-row" data-href="/row"><td id="es-id-row"><span id="es-id-row-label">row</span> <button class="no-row-navigation">ignore</button></td></tr>
                <tr data-href="/cell"><td id="es-id-cell" class="es-clickable-td"><span id="es-id-cell-label">cell</span> <button class="ss-main">ignore</button></td></tr>
                </tbody></table>
                <table id="es-id-list-sign-request-table"><tbody><tr class="es-clickable-row" data-href="/owned"><td id="es-id-owned">owned</td></tr></tbody></table>
                """);
        page.evaluate("""
                () => {
                    window.opened = [];
                    window.open = (url, target) => window.opened.push([url, target]);
                    document.dispatchEvent(new Event('refreshClickableTd'));
                    document.dispatchEvent(new Event('refreshClickableTd'));
                }
                """);
        page.locator("#es-id-row-label").click(new Locator.ClickOptions().setModifiers(List.of(com.microsoft.playwright.options.KeyboardModifier.CONTROL)));
        page.locator("#es-id-cell-label").click(new Locator.ClickOptions().setModifiers(List.of(com.microsoft.playwright.options.KeyboardModifier.META)));
        page.locator(".no-row-navigation").click();
        page.locator("#es-id-cell .ss-main").click();
        page.locator("#es-id-owned").click();
        assertEquals(List.of(List.of("/row", "_blank"), List.of("/cell", "_blank")), page.evaluate("window.opened"));
        page.evaluate("""
                () => document.body.insertAdjacentHTML('beforeend', '<div class="card show"></div>')
                """);
        page.locator("#es-id-cell-label").click();
        assertEquals(2, ((Number) page.evaluate("window.opened.length")).intValue());
    }

    @Test
    void nativeKeyboardShortcutsUseKeysAndKeepSignatureAndCommentGuards() throws Exception {
        openNativeGlobalUi("""
                <button id="saveButton"></button><button id="es-id-signature-panel-submit"></button>
                <button id="es-id-save-comment-button"></button><button id="es-id-hide-comment-button"></button>
                <input id="es-id-postit-comment"><textarea id="es-id-test-textarea"></textarea>
                """);
        page.evaluate("""
                () => {
                    window.clicks = [];
                    document.querySelectorAll('button').forEach(button => button.addEventListener('click', () => window.clicks.push(button.id)));
                    const press = (key, options = {}, target = document.body) => {
                        const event = new KeyboardEvent('keydown', {key, bubbles: true, cancelable: true, ...options});
                        target.dispatchEvent(event);
                        return event.defaultPrevented;
                    };
                    window.shortcutCancelled = press('s', {ctrlKey: true});
                    press('Enter', {metaKey: true});
                    document.body.insertAdjacentHTML('beforeend', '<div class="bootbox-alert"></div>');
                    press('Enter', {ctrlKey: true});
                    press('Enter');
                    document.getElementById('es-id-postit-comment').value = 'comment';
                    press('Enter', {}, document.getElementById('es-id-test-textarea'));
                    press('Enter');
                    press('Escape');
                }
                """);
        assertEquals(true, page.evaluate("window.shortcutCancelled"));
        assertEquals(List.of("saveButton", "es-id-signature-panel-submit", "es-id-save-comment-button", "es-id-hide-comment-button"), page.evaluate("window.clicks"));
    }

    @Test
    void nativeWorkflowSubmissionKeepsCancellationAndEncodedDeleteContract() throws Exception {
        openNativeGlobalUi("""
                <form id="deleteWorkflow_7" action="/user/wizard/delete-workflow/7" method="post">
                <input type="hidden" name="_method" value="delete"><input type="hidden" name="_csrf" value="token">
                <button type="button" class="workflow-delete-button" data-id="7">delete</button></form>
                """);
        page.evaluate("""
                () => {
                    window.submits = 0;
                    document.getElementById('deleteWorkflow_7').addEventListener('submit', event => {
                        window.submits++;
                        event.preventDefault();
                    }, {once: true});
                }
                """);
        page.locator(".workflow-delete-button").click();
        assertEquals(1, ((Number) page.evaluate("window.submits")).intValue());
        List<String> requests = new ArrayList<>();
        page.route("**/user/wizard/delete-workflow/7", route -> {
            requests.add(route.request().method() + " " + route.request().postData());
            route.fulfill(new Route.FulfillOptions().setContentType("text/html").setBody("<p>done</p>"));
        });
        page.locator(".workflow-delete-button").click();
        page.waitForURL("**/user/wizard/delete-workflow/7");
        assertEquals(List.of("POST _method=delete&_csrf=token"), requests);
    }

    @Test
    void nativeGlobalFiltersKeepRealSlimSelectSearchAndFormValues() throws Exception {
        openSelector("admin/forms/list");
        List<String> searches = new ArrayList<>();
        page.route("**/user/signbooks/search-doc-titles?*", route -> {
            searches.add(route.request().url());
            route.fulfill(new Route.FulfillOptions().setContentType("application/json").setBody("[\"Été & RH\"]"));
        });
        page.evaluate("""
                async () => {
                    const {GlobalUi} = await import('/js/modules/ui/GlobalUi.js');
                    const form = document.getElementById('es-id-tags-test-form');
                    form.insertAdjacentHTML('beforeend', `
                        <select id="es-id-filter" name="filter" class="es-slim-select-filter spinner-border"><option value="ete">Été</option></select>
                        <select id="es-id-search" name="docTitle" class="slim-select-filter-search spinner-border" es-search-url="/user/signbooks/search-doc-titles" es-search-addable="true"><option value="">All</option></select>
                        <select id="es-id-simple" name="simple" class="es-slim-select-simple" data-allow-deselect="true"><option value="a" data-html="&lt;b&gt;A&lt;/b&gt;">A</option></select>
                        <select id="es-id-basic" class="es-slim-select"><option value="b">B</option></select>`);
                    Object.create(GlobalUi.prototype).checkSlimSelect(form);
                }
                """);
        assertEquals(true, page.evaluate("""
                () => {
                    const filter = document.getElementById('es-id-filter');
                    return !filter.classList.contains('spinner-border') && filter.slim.events.searchFilter({text: 'Été'}, 'ete');
                }
                """));
        assertEquals(List.of("ete"), page.evaluate("() => new FormData(document.getElementById('es-id-tags-test-form')).getAll('filter')"));
        assertEquals("A", page.locator("#es-id-simple + .ss-main b").textContent());
        assertEquals(true, page.evaluate("() => !!document.getElementById('es-id-basic').slim"));
        Object results = page.evaluate("() => document.getElementById('es-id-search').slim.events.search('été & RH', [], [])");
        assertEquals(List.of(Map.of("text", "Été & RH", "value", "Été & RH")), results);
        assertEquals(List.of("http://signature.test/user/signbooks/search-doc-titles?searchString=%C3%A9t%C3%A9+%26+RH"), searches);
        assertEquals("free", page.evaluate("() => document.getElementById('es-id-search').slim.events.addable('free')"));
    }

    private String fixture(String template, ResourceBundleMessageSource messages) {
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.setTemplateResolver(resolver);
        engine.setTemplateEngineMessageSource(messages);
        Context context = new Context(Locale.FRENCH);
        Tag first = new Tag("RH <Urgent>", "#abcdef");
        first.setId(1L);
        Tag second = new Tag("Finance", "#123456");
        second.setId(2L);
        if (template.equals("admin/tags/list")) {
            Tag otherParent = new Tag("Formation interne", "#aa1155");
            otherParent.setId(3L);
            second.setParentTag(first);
            context.setVariable("parentTags", List.of(first, otherParent));
            context.setVariable("tag", second);
            context.setVariable("tagLabels", Map.of(1L, first.getName(), 3L, otherParent.getName()));
            context.setVariable("_csrf", Map.of("parameterName", "_csrf", "token", "token"));
            String html = engine.process(template, Set.of("#es-id-new-tag", "div.position-absolute"), context);
            org.jsoup.nodes.Document document = org.jsoup.Jsoup.parse(html);
            return """
                    <!doctype html><html lang="fr"><head>
                    <link rel="stylesheet" href="/vendor/bootstrap/dist/css/bootstrap.min.css">
                    <link rel="stylesheet" href="/vendor/@melloware/coloris/dist/coloris.min.css">
                    <script src="/vendor/@melloware/coloris/dist/umd/coloris.min.js"></script>
                    <script src="/vendor/bootstrap/dist/js/bootstrap.bundle.min.js"></script>
                    <script src="/i18n.js"></script>
                    </head><body>
                    """ + document.body().html() + """
                    <script type="module">
                        import {GlobalUi} from '/js/modules/ui/GlobalUi.js';
                        const ui = Object.create(GlobalUi.prototype);
                        ui.enableTagColorPickers();
                        ui.enableTagColorPickers();
                        window.tagsReady = true;
                    </script></body></html>
                    """;
        }
        context.setVariable("allTags", List.of(first, second));
        context.setVariable("selectedTagIds", List.of(1L));
        String selectId = "es-id-tags";
        if (template.equals("user/signrequests/includes/modals/update-signbook") || template.startsWith("wizard:")) {
            selectId = "es-request-tags";
            if (template.startsWith("wizard:")) {
                selectId = "es-wizard-" + template.substring("wizard:".length()) + "-tags";
            }
            RequestTagSelectionDto selection = new RequestTagSelectionDto();
            selection.setOptions(List.of(new SignBookTagColumnDto.TagDto(1L, first.getName(), first.getColor()),
                    new SignBookTagColumnDto.TagDto(2L, second.getName(), second.getColor())));
            selection.setSelectedIds(List.of(1L));
            SignBookLightDto signBook = new SignBookLightDto();
            signBook.setRequestTags(selection);
            ShowSignRequestDto showSignRequest = new ShowSignRequestDto();
            showSignRequest.setSignBookLight(signBook);
            context.setVariable("showSignRequest", showSignRequest);
        }
        String select;
        if (template.equals("user/signrequests/includes/modals/update-signbook")) {
            context.setVariable("selection", ((ShowSignRequestDto) context.getVariable("showSignRequest")).getSignBookLight().getRequestTags());
            context.setVariable("selectId", selectId);
            select = engine.process("fragments/widgets/tags", Set.of("requestTags"), context);
        } else if (template.startsWith("wizard:")) {
            String type = template.substring("wizard:".length());
            context.setVariable("requestTags", ((ShowSignRequestDto) context.getVariable("showSignRequest")).getSignBookLight().getRequestTags());
            context.setVariable("globalProperties", java.util.Map.of("pdfOnly", false));
            String formSelector = "#es-id-start-workflow-form";
            if (type.equals("fast")) {
                formSelector = "#es-id-fast-sign-step-1";
            }
            String html = engine.process("user/wizard/wiz-" + type + "-sign", Set.of(formSelector), context);
            select = org.jsoup.Jsoup.parse(html).getElementById(selectId).outerHtml();
        } else {
            select = engine.process(template, Set.of("#" + selectId), context);
        }
        String templates = engine.process("fragments/widgets/common", Set.of("templates"), context)
                + engine.process("fragments/widgets/tags", Set.of("templates"), context);
        return """
                <!doctype html><html lang="fr"><head>
                <link rel="stylesheet" href="/vendor/bootstrap/dist/css/bootstrap.min.css">
                <link rel="stylesheet" href="/vendor/slim-select/dist/slimselect.css">
                <link rel="stylesheet" href="/css/app.css">
                <script src="/vendor/slim-select/dist/slimselect.js"></script>
                <script src="/i18n.js"></script></head><body>
                <form id="es-id-tags-test-form" class="p-3">
                """ + select + "</form>" + templates + """
                <script type="module">
                    import {GlobalUi} from '/js/modules/ui/GlobalUi.js';
                    Object.create(GlobalUi.prototype).checkSlimSelect();
                    window.tagsChanges = 0;
                    document.getElementById('%s').addEventListener('change', () => window.tagsChanges++);
                    window.tagsReady = true;
                </script></body></html>
                """.formatted(selectId);
    }
}
