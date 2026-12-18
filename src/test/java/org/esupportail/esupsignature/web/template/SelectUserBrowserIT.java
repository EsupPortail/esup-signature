package org.esupportail.esupsignature.web.template;

import org.esupportail.esupsignature.service.I18nMessageService;
import org.esupportail.esupsignature.playwright.PlaywrightTestSupport;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.microsoft.playwright.*;
import com.microsoft.playwright.options.KeyboardModifier;
import org.esupportail.esupsignature.dto.page.user.signbook.SignBookLightDto;
import org.esupportail.esupsignature.dto.page.user.signrequest.ShowSignRequestDto;
import org.esupportail.esupsignature.dto.page.user.wiz.WorkflowViewDto;
import org.esupportail.esupsignature.entity.enums.SignLevel;
import org.esupportail.esupsignature.entity.enums.SignType;
import org.esupportail.esupsignature.entity.enums.UserType;
import io.github.wimdeblauwe.htmx.spring.boot.thymeleaf.HtmxDialect;
import tools.jackson.databind.json.JsonMapper;
import org.thymeleaf.context.Context;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.esupportail.esupsignature.web.controller.I18nController;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;

class SelectUserBrowserIT {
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
        page.route("http://signature.test/**", route -> {
            String path = java.net.URI.create(route.request().url()).getPath();
            try {
                if (path.equals("/")) {
                    route.fulfill(new Route.FulfillOptions().setContentType("text/html; charset=utf-8").setBody(fixture()));
                } else if (path.equals("/i18n.js")) {
                    ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
                    messages.setBasename("i18n/messages");
                    messages.setFallbackToSystemLocale(false);
                    messages.setDefaultEncoding("UTF-8");
                    I18nController controller = new I18nController(new I18nMessageService(messages), new ObjectMapper());
                    route.fulfill(new Route.FulfillOptions().setContentType("text/javascript")
                            .setBody(controller.messages(Locale.FRENCH).getBody()));
                } else if (path.equals("/user/signbooks") || path.startsWith("/user/signrequests/add-repeatable-step/")) {
                    route.fulfill(new Route.FulfillOptions().setContentType("application/json").setBody("{}"));
                } else {
                    String resource = switch (path) {
                        case "/slimselect.js" -> "static/vendor/slim-select/dist/slimselect.js";
                        default -> {
                            if (path.startsWith("/vendor/")) {
                                yield PlaywrightTestSupport.vendorResource(path);
                            }
                            yield "static" + path;
                        }
                    };
                    try (InputStream stream = getClass().getClassLoader().getResourceAsStream(resource)) {
                        if (stream == null) {
                            route.fulfill(new Route.FulfillOptions().setStatus(404));
                        } else {
                            route.fulfill(new Route.FulfillOptions().setContentType(path.endsWith(".css") ? "text/css" : "text/javascript")
                                    .setBody(new String(stream.readAllBytes(), StandardCharsets.UTF_8)));
                        }
                    }
                }
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });
        page.navigate("http://signature.test/");
        page.waitForFunction("() => window.selectUsersReady === true");
    }

    @AfterEach
    void cleanup() {
        try {
            assertEquals(List.of(), errors);
            assertEquals(true, page.evaluate("() => window.jQuery === undefined && window.$ === undefined"));
        } finally {
            if (page != null) page.context().close();
        }
    }

    @Test
    void externalRecipientWithoutPhoneUsesTheInstalledTelephoneLibrary() {
        List<String> warnings = new ArrayList<>();
        page.onConsoleMessage(message -> {
            if (message.type().equals("warning")) {
                warnings.add(message.text());
            }
        });
        page.addScriptTag(new Page.AddScriptTagOptions()
                .setUrl("/vendor/intl-tel-input/dist/js/intlTelInputWithUtils.js"));
        page.addStyleTag(new Page.AddStyleTagOptions()
                .setUrl("/vendor/intl-tel-input/dist/css/intlTelInput.css"));
        page.evaluate("""
                () => {
                    first.enableSms = 'SMSU';
                    first.smsRequired = false;
                    first.displayTempUsersSuccess([{email: 'external@example.org',
                        firstname: 'First', name: 'Last', hidedPhone: ''}]);
                }
                """);
        assertThat(page.locator("#es-id-external-user-recipients-emails-1-0-phone")).isVisible();
        assertEquals(false, page.locator("#es-id-external-user-recipients-emails-1-0-phone")
                .evaluate("input => input.required"));
        page.locator("#es-id-external-user-recipients-emails-1-0-phone").fill("0612345678");
        page.locator("#es-id-external-user-recipients-emails-1-0-phone").blur();
        assertThat(page.locator("#es-id-external-user-recipients-emails-1-0-phone"))
                .hasValue("+33612345678");
        assertEquals(true, page.evaluate("""
                () => {
                    const prefix = 'es-id-external-user-recipients-emails-1-0-';
                    const fields = ['name', 'firstname', 'phone', 'force-sms'].map(suffix =>
                        document.getElementById(prefix + suffix));
                    const positions = fields.map(field => {
                        if (field.type === 'checkbox') return field.getBoundingClientRect().left;
                        return field.parentElement.classList.contains('iti')
                            ? field.parentElement.getBoundingClientRect().left : field.getBoundingClientRect().left;
                    });
                    return Math.max(...positions) - Math.min(...positions) < 2;
                }
                """));
        page.setViewportSize(390, 844);
        assertEquals(true, page.evaluate("""
                () => {
                    const card = document.getElementById('es-id-external-user-recipients-emails-1-0');
                    return card.scrollWidth <= card.clientWidth + 1;
                }
                """));
        assertEquals(List.of(), warnings);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "user/wizard/includes/workflow-steps",
            "user/manage/list",
            "user/signrequests/includes/modals/show-modals"
    })
    void targetEmailsSelectionSkipsListAndExternalUserChecks(String template) {
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.setTemplateResolver(resolver);
        Context context = new Context(Locale.FRENCH, Map.of(
                "workflow", Map.of("id", 55L),
                "target", Map.of("targetUri", "mailto:initial@example.org")));
        String html = engine.process(template, Set.of("select[name='targetEmails']"), context);
        assertEquals(0, page.evaluate("""
                html => {
                    const form = document.createElement('form');
                    form.id = 'es-id-test-target-emails-form';
                    form.innerHTML = html;
                    document.body.append(form);
                    const select = form.querySelector('select');
                    const originalFetch = window.fetch;
                    window.targetLookupCalls = 0;
                    window.fetch = (...args) => {
                        if (String(args[0]).includes('/user/users/search-user-list?')
                                || String(args[0]).includes('/ws-secure/ui/temp-users/check?')) {
                            window.targetLookupCalls++;
                        }
                        return originalFetch(...args);
                    };
                    window.targetSelect = new SelectUser(select.id, null, null, {parameterName: '_csrf', token: 'test'});
                    targetSelect.slimSelect.setData([
                        {text: 'first@example.org', value: 'first@example.org'},
                        {text: 'second@example.org', value: 'second@example.org'}
                    ]);
                    targetSelect.flag = true;
                    targetSelect.slimSelect.setSelected(['first@example.org', 'second@example.org']);
                    return window.targetLookupCalls;
                }
                """, html));
        Locator form = page.locator("#es-id-test-target-emails-form");
        assertThat(form.locator("select[name='targetEmails']")).hasAttribute("data-es-check-list", "false");
        assertThat(form.locator(".ss-value")).hasCount(2);
        form.locator(".ss-value-delete").first().click();
        assertThat(form.locator(".ss-value")).hasCount(1);
        assertEquals(List.of("second@example.org"), page.evaluate("""
                () => new FormData(document.getElementById('es-id-test-target-emails-form')).getAll('targetEmails')
                """));
        assertEquals(0, page.evaluate("() => window.targetLookupCalls"));
    }

    @Test
    void listMembersReplaceTheListBeforeExternalUsersAreChecked() {
        List<String> calls = new ArrayList<>();
        page.route("**/user/users/search-user-list?**", route -> {
            calls.add("members");
            route.fulfill(new Route.FulfillOptions().setContentType("application/json")
                    .setBody("[\"alice@example.org\",\"bob@example.org\"]"));
        });
        page.route("**/ws-secure/ui/temp-users/check?**", route -> {
            calls.add(route.request().postData());
            route.fulfill(new Route.FulfillOptions().setContentType("application/json").setBody("[]"));
        });
        page.evaluate("""
                () => {
                    first.slimSelect.setData([{text: 'Team', value: 'team@example.org'}]);
                    first.slimSelect.setSelected(['team@example.org'], false);
                    first.csrf = {parameterName: '_csrf', token: 'test'};
                    first.flag = true;
                    return first.displayTempUsers([{value: 'team@example.org'}]);
                }
                """);
        page.waitForFunction("() => first.getSelected().includes('alice@example.org') && first.getSelected().includes('bob@example.org')");
        assertEquals(List.of("alice@example.org", "bob@example.org"), page.evaluate("() => first.getSelected()"));
        assertThat(page.locator("#es-id-test-step-1 .ss-main")).containsText("alice@example.org");
        assertEquals("members", calls.getFirst());
        org.junit.jupiter.api.Assertions.assertTrue(calls.stream().noneMatch(call -> call.contains("team@example.org")));
    }

    @Test
    void choosingAListFromSearchExpandsItsMembers() {
        page.route("**/user/users/search-user?**", route -> route.fulfill(new Route.FulfillOptions()
                .setContentType("application/json")
                .setBody("[{\"mail\":\"team@example.org\",\"displayName\":\"Team\"}]")));
        page.route("**/user/users/search-user-list?**", route -> route.fulfill(new Route.FulfillOptions()
                .setContentType("application/json").setBody("[\"alice@example.org\",\"bob@example.org\"]")));
        page.evaluate("() => { first.slimSelect.setSelected([], false); first.slimSelect.render.content.main.id = 'es-id-test-search-content'; }");
        page.locator("#es-id-test-step-1 .ss-main").click();
        page.locator("#es-id-test-search-content .ss-search input").fill("team");
        page.locator("#es-id-test-search-content .ss-option").filter(new com.microsoft.playwright.Locator.FilterOptions().setHasText("team@example.org")).click();
        page.waitForFunction("() => first.getSelected().includes('alice@example.org') && first.getSelected().includes('bob@example.org')");
        assertEquals(List.of("alice@example.org", "bob@example.org"), page.evaluate("() => first.getSelected()"));
        assertThat(page.locator("#es-id-test-step-1 .ss-main")).containsText("alice@example.org");
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void addingAnEmailAbsentFromTheSearchDisplaysTheExternalRecipientFields(boolean previouslyAdded) {
        page.route("**/user/users/search-user?**", route -> {
            String body = "[]";
            if (route.request().url().endsWith("searchString=other")) {
                body = "[{\"mail\":\"other@example.org\"}]";
            }
            route.fulfill(new Route.FulfillOptions().setContentType("application/json").setBody(body));
        });
        page.route("**/user/users/search-user-list?**", route -> route.fulfill(new Route.FulfillOptions()
                .setStatus(500).setContentType("application/json").setBody("[]")));
        page.route("**/ws-secure/ui/favorites/users", route -> route.fulfill(new Route.FulfillOptions()
                .setContentType("application/json").setBody("[]")));
        page.route("**/ws-secure/ui/temp-users/check?**", route -> {
            String body = "[]";
            if ("[\"new.external@example.org\"]".equals(route.request().postData())) {
                body = "[{\"email\":\"new.external@example.org\"}]";
            }
            route.fulfill(new Route.FulfillOptions().setContentType("application/json")
                    .setBody(body));
        });
        page.evaluate("""
                previouslyAdded => {
                    if (previouslyAdded) {
                        first.slimSelect.addOption({text: 'new.external@example.org',
                            value: 'new.external@example.org', data: {manualEmail: 'true'}});
                    }
                    first.slimSelect.setSelected([], false);
                    first.csrf = {parameterName: '_csrf', token: 'test'};
                    first.slimSelect.render.content.main.id = 'es-id-test-search-content';
                }
                """, previouslyAdded);
        page.locator("#es-id-test-step-1 .ss-main").click();
        page.locator("#es-id-test-search-content .ss-search input").fill("other");
        assertThat(page.locator("#es-id-test-search-content .ss-option").getByText("other@example.org")).isVisible();
        page.locator("#es-id-test-search-content .ss-search input").fill("new.external@example.org");
        assertThat(page.locator("#es-id-test-search-content .ss-error")).isVisible();
        page.locator("#es-id-test-search-content .ss-addable").click();
        assertEquals(List.of("new.external@example.org"), page.evaluate("() => first.getSelected()"));
        assertThat(page.locator("#es-id-external-user-recipients-emails-1-0-name")).isVisible();
    }

    @Test
    void failedListRequestKeepsSelectionAndDisplaysAnError() {
        page.route("**/user/users/search-user-list?**", route -> route.fulfill(new Route.FulfillOptions()
                .setStatus(500).setContentType("application/json").setBody("[]")));
        page.evaluate("""
                () => {
                    first.slimSelect.setData([{text: 'Team', value: 'team@example.org'}]);
                    first.slimSelect.setSelected(['team@example.org'], false);
                    first.flag = true;
                    return first.displayTempUsers([{value: 'team@example.org'}]);
                }
                """);
        assertThat(page.locator("#es-id-external-users-error-recipients-emails-1")).isVisible();
        assertEquals(List.of("team@example.org"), page.evaluate("() => first.getSelected()"));
    }

    @Test
    void oversizedListRemainsSelected() {
        page.onDialog(dialog -> dialog.accept());
        page.evaluate("""
                () => {
                    first.slimSelect.setData([{text: 'Team', value: 'team@example.org'}]);
                    first.slimSelect.setSelected(['team@example.org'], false);
                    first.addListMembers(Array.from({length: 11}, (_, i) => 'member' + i + '@example.org'), 'team@example.org');
                }
                """);
        assertEquals(List.of("team@example.org"), page.evaluate("() => first.getSelected()"));
    }

    @Test
    void userSelectsStayCompactInsideTableHeaders() {
        page.addStyleTag(new Page.AddStyleTagOptions().setUrl("/css/overrides.css"));
        page.evaluate("""
                () => {
                    const table = document.createElement('table');
                    const cell = table.createTHead().insertRow().appendChild(document.createElement('th'));
                    cell.id = 'es-id-test-filter-header';
                    cell.append(document.querySelector('.es-select-users.ss-main'));
                    document.body.append(table);
                }
                """);
        page.locator("#es-id-test-filter-header .es-select-users.ss-main").click();
        assertThat(page.locator("#es-id-test-filter-header .es-select-users.ss-main")).hasAttribute("aria-expanded", "true");
    }

    @Test
    void multipleSelectionsGrowDownwardsWithoutClippingAndShrinkAfterRemoval() {
        page.addStyleTag(new Page.AddStyleTagOptions().setUrl("/vendor/slim-select/dist/slimselect.css"));
        page.addStyleTag(new Page.AddStyleTagOptions().setUrl("/css/overrides.css"));
        page.evaluate("""
                () => {
                    const control = first.slimSelect.render.main.main;
                    control.style.width = '320px';
                    first.slimSelect.setSelected([]);
                    const marker = document.createElement('div');
                    marker.id = 'es-id-test-after-user-select';
                    control.after(marker);
                    window.userSelectBefore = {top: control.getBoundingClientRect().top, height: control.getBoundingClientRect().height, next: marker.getBoundingClientRect().top};
                    first.slimSelect.setData(Array.from({length: 12}, (_, index) => ({
                        text: 'Participant ' + index,
                        value: 'participant' + index + '@example.org',
                        selected: true
                    })));
                }
                """);
        assertThat(page.locator("#es-id-test-step-1 .ss-value")).hasCount(12);
        page.waitForFunction("""
                () => {
                    const control = first.slimSelect.render.main.main;
                    const bounds = control.getBoundingClientRect();
                    return Math.abs(bounds.top - userSelectBefore.top) < 1
                        && bounds.height > userSelectBefore.height
                        && document.getElementById('es-id-test-after-user-select').getBoundingClientRect().top > userSelectBefore.next
                        && Array.from(control.querySelectorAll('.ss-value')).every(value => {
                            const chip = value.getBoundingClientRect();
                            return chip.top >= bounds.top && chip.bottom <= bounds.bottom;
                        });
                }
                """);
        page.evaluate("() => first.slimSelect.setSelected([])");
        assertThat(page.locator("#es-id-test-step-1 .ss-main")).hasCSS("height", "54px");
    }

    @Test
    void favoriteOptionsKeepTheOrderReturnedByTheServer() {
        List<String> expected = List.of("recent@favorites.test", "alpha@favorites.test", "zulu@favorites.test");
        page.evaluate("""
                () => {
                    const users = [
                        {id: 1, email: 'recent@favorites.test', name: 'Zulu', firstname: 'Recent'},
                        {id: 2, email: 'alpha@favorites.test', name: 'Alpha', firstname: 'Undated'},
                        {id: 3, email: 'zulu@favorites.test', name: 'Zulu', firstname: 'Undated'}
                    ];
                    first.setFavorites(users);
                    first.setFavorites(users);
                }
                """);
        assertEquals(expected, page.evaluate("""
                () => [...document.querySelectorAll('#es-id-recipients-emails-1 option')]
                    .map(option => option.value).filter(value => value.endsWith('@favorites.test'))
                """));
    }

    @Test
    void addingExternalRecipientsPreservesExistingCardsAndTheirInputs() {
        page.evaluate("() => first.displayTempUsersSuccess([{email: 'first@example.org'}])");
        String firstId = "#es-id-external-user-recipients-emails-1-0";
        page.locator(firstId + "-name").fill("Dupont");
        page.locator(firstId + "-firstname").fill("Alice");
        page.locator(firstId + "-phone").fill("0612345678");
        page.locator(firstId + "-force-sms").check();
        page.locator(firstId + "-firstname").focus();
        page.evaluate("""
                () => {
                    window.retainedExternalCard = document.getElementById('es-id-external-user-recipients-emails-1-0');
                    first.displayTempUsersSuccess([{email: 'first@example.org'}, {email: 'second@example.org'}]);
                }
                """);
        assertThat(page.locator(firstId + "-firstname")).isFocused();
        page.locator("#es-id-external-user-recipients-emails-1-1-name").fill("Martin");
        page.locator("#es-id-external-user-recipients-emails-1-1-firstname").fill("Bob");
        page.evaluate("""
                () => first.displayTempUsersSuccess([
                    {email: 'first@example.org', name: 'Server value'},
                    {email: 'second@example.org'}, {email: 'third@example.org'}])
                """);
        assertEquals(true, page.evaluate("() => window.retainedExternalCard === document.getElementById('es-id-external-user-recipients-emails-1-0')"));
        assertThat(page.locator(firstId + "-name")).hasValue("Dupont");
        assertThat(page.locator(firstId + "-firstname")).hasValue("Alice");
        assertThat(page.locator(firstId + "-phone")).hasValue("+33612345678");
        assertThat(page.locator(firstId + "-force-sms")).isChecked();
        assertThat(page.locator("#es-id-external-user-recipients-emails-1-1-name")).hasValue("Martin");
        assertThat(page.locator("#es-id-external-user-recipients-emails-1-1-firstname")).hasValue("Bob");
        page.evaluate("() => first.displayTempUsersSuccess([{email: 'first@example.org'}, {email: 'third@example.org'}])");
        assertThat(page.locator("#es-id-external-user-recipients-emails-1-1")).hasCount(0);
        page.evaluate("() => first.displayTempUsersSuccess([{email: 'first@example.org'}, {email: 'third@example.org'}, {email: 'second@example.org'}])");
        assertThat(page.locator("#es-id-external-user-recipients-emails-1-3-email")).hasValue("second@example.org");
        assertThat(page.locator("#es-id-recipients-emails-1-external-users [data-es-external-email]")).hasCount(3);
    }

    @Test
    void externalFieldsHaveUniqueIdsEvenForRepeatedEmailsAndPreviouslyCollidingAddresses() {
        page.evaluate("""
                () => {
                    const data = [
                        {email: 'a.b@example.org', name: 'First', firstname: 'Alice'},
                        {email: 'a_b@example.org', name: 'Second', firstname: 'Bob'},
                        {email: "o'neal+tag@example.org", name: '<b>Third</b>', firstname: 'Claire'}
                    ];
                    first.displayTempUsersSuccess(data);
                    second.displayTempUsersSuccess(data);
                }
                """);
        assertEquals(true, page.evaluate("""
                () => {
                    const elements = [...document.querySelectorAll('[id^="es-id-"]')];
                    const fields = [...document.querySelectorAll('[id$="-external-users"] [id]')];
                    return fields.every(e => e.id.startsWith('es-id-'))
                        && new Set(elements.map(e => e.id)).size === elements.length
                        && [...document.querySelectorAll('label')].every(label => document.getElementById(label.htmlFor));
                }
                """));
        assertThat(page.locator("#es-id-external-user-recipients-emails-1-1-email")).hasValue("a_b@example.org");
        assertThat(page.locator("#es-id-external-user-recipients-emails-1-2-name")).hasValue("<b>Third</b>");
        assertThat(page.locator("#es-id-recipients-emails-1-external-users b")).hasCount(3);
        page.locator("label[for='es-id-external-user-recipients-emails-2-0-firstname']").click();
        assertThat(page.locator("#es-id-external-user-recipients-emails-2-0-firstname")).isFocused();
        assertEquals(List.of("emails", "names", "firstnames", "phones", "forcesmses"),
                page.evaluate("() => [...document.querySelectorAll('#es-id-external-user-recipients-emails-1-0 input')].map(e => e.name)"));
    }

    @Test
    void wizardSubmissionKeepsExternalDetailsWithinTheirOwnStep() throws Exception {
        populateRepeatedEmail();
        page.locator("#es-id-external-user-recipients-emails-1-0-name").fill("Step one");
        page.locator("#es-id-external-user-recipients-emails-2-0-name").fill("Step two");
        page.locator("#es-id-external-user-recipients-emails-2-0-force-sms").check();
        page.evaluate("() => first.slimSelect.setSelected(['a.b@example.org', 'a_b@example.org'])");
        JsonNode steps = new ObjectMapper().readTree((String) page.evaluate("() => buildWizard()"));
        assertEquals("Step one", steps.get(0).get("recipients").get(0).get("name").asText());
        JsonNode internalRecipient = steps.get(0).get("recipients").get(1);
        assertEquals("a_b@example.org", internalRecipient.get("email").asText());
        assertEquals(false, internalRecipient.has("name"));
        assertEquals(false, internalRecipient.has("forceSms"));
        JsonNode secondRecipient = steps.get(1).get("recipients").get(0);
        assertEquals("Step two", secondRecipient.get("name").asText());
        assertEquals("Alice", secondRecipient.get("firstName").asText());
        assertEquals("+33612345678", secondRecipient.get("phone").asText());
        assertEquals(true, secondRecipient.get("forceSms").asBoolean());
    }

    @Test
    void repeatableStepSubmissionUsesItsOwnExternalFields() throws Exception {
        populateRepeatedEmail();
        page.locator("#es-id-external-user-recipients-emails-0-name").fill("Repeatable");
        Request request = page.waitForRequest("**/add-repeatable-step/**", () -> page.evaluate("() => sendRepeatable()"));
        JsonNode step = new ObjectMapper().readTree(request.postData());
        assertEquals("Repeatable", step.get("recipients").get(0).get("name").asText());
        assertEquals("a.b@example.org", step.get("recipients").get(0).get("email").asText());
        assertEquals(true, step.get("repeatable").asBoolean());
    }

    @Test
    void participantCountUsesTheExplicitTargetAndCopyRecipientsDoNotAffectIt() {
        page.evaluate("() => second.slimSelect.setSelected(['a.b@example.org', 'a_b@example.org'])");
        assertThat(page.locator("#es-id-all-sign-to-complete-div-2")).isVisible();
        assertThat(page.locator("#es-id-all-sign-to-complete-div-1")).isHidden();
        page.evaluate("() => second.slimSelect.setSelected(['a.b@example.org'])");
        assertThat(page.locator("#es-id-all-sign-to-complete-div-2")).isHidden();
        page.evaluate("() => copy.slimSelect.setSelected(['a.b@example.org', 'a_b@example.org'])");
        assertThat(page.locator("#es-id-all-sign-to-complete-div-2")).isHidden();
        page.evaluate("""
                () => {
                    second.smsRequired = true;
                    second.displayTempUsersSuccess([{email: 'a.b@example.org'}]);
                }
                """);
        assertThat(page.locator("#es-id-external-user-recipients-emails-2-0-phone")).hasAttribute("required", "");
        assertThat(page.locator("#es-id-external-user-recipients-emails-2-0-force-sms")).hasCount(0);
    }

    @Test
    void verificationErrorsAreScopedAndClearedByASuccessfulRefresh() {
        page.evaluate("""
                () => {
                    first.displayExternalsError({status: 403});
                    first.displayExternalsError({status: 403});
                    second.displayExternalsError({status: 500});
                }
                """);
        assertThat(page.locator("#es-id-external-users-error-recipients-emails-1")).hasCount(1);
        assertThat(page.locator("#es-id-external-users-error-recipients-emails-2")).hasCount(1);
        page.evaluate("() => first.displayTempUsersSuccess([{email: 'a.b@example.org'}])");
        assertThat(page.locator("#es-id-external-users-error-recipients-emails-1")).hasCount(0);
        assertThat(page.locator("#es-id-external-users-error-recipients-emails-2")).hasCount(1);
        page.evaluate("() => first.displayTempUsersSuccess([{email: 'a_b@example.org'}])");
        assertThat(page.locator("#es-id-external-user-recipients-emails-1-1-email")).hasValue("a_b@example.org");
        assertThat(page.locator("#es-id-recipients-emails-1-external-users [data-es-external-email]")).hasCount(1);
    }

    @Test
    void renamedFilterIdsKeepTheExistingRequestParameterNames() {
        page.evaluate("""
                () => {
                    const filters = document.createElement('div');
                    filters.innerHTML = '<select id="es-id-creator-filter" name="creatorFilter" class="es-sign-request-filter"><option value="creator@example.org" selected>Creator</option></select>'
                        + '<select id="es-id-recipients-filter" name="recipientsFilter" class="es-sign-request-filter"><option value="recipient@example.org" selected>Recipient</option></select>';
                    document.body.append(filters);
                }
                """);
        assertEquals(false, page.evaluate("""
                () => filtersUi.hasEffectiveFilterChange(new URLSearchParams(location.search))
                """));
        Request request = page.waitForRequest("**/user/signbooks?**", () -> page.evaluate("() => filtersUi.buildUrlFilter()"));
        String query = java.net.URI.create(request.url()).getRawQuery();
        org.junit.jupiter.api.Assertions.assertTrue(query.contains("creatorFilter=creator%40example.org"));
        org.junit.jupiter.api.Assertions.assertTrue(query.contains("recipientsFilter=recipient%40example.org"));
        org.junit.jupiter.api.Assertions.assertFalse(query.contains("es-id-"));
        page.waitForURL("**/user/signbooks?**");
    }

    @Test
    void dynamicWizardInitializesOnlySelectsDespiteTheSharedContainerPrefix() {
        page.evaluate("""
                () => {
                    [first, second, repeatable, copy].forEach(select => select.slimSelect.destroy());
                    document.querySelectorAll('select').forEach(select => select.remove());
                    const root = document.createElement('div');
                    root.id = 'es-id-test-dynamic-wizard';
                    document.body.append(root);
                    const wizard = Object.create(WizUi.prototype);
                    Object.assign(wizard, {div: root, csrf: null, requestModalFocus() {}, syncWizardProgress() {}});
                    root.innerHTML = '<select id="es-id-recipients-emails-7" multiple data-es-all-sign-to-complete-id="es-id-test-completion-7"><option value="a@example.org">A</option><option value="b@example.org">B</option></select>'
                        + '<div id="es-id-recipients-emails-7-external-users"></div><div id="es-id-test-completion-7" style="display:none">All</div>'
                        + '<form id="es-id-send-form"></form>';
                    wizard.startFormDisplayForm();
                    document.getElementById('es-id-recipients-emails-7').slim.setSelected(['a@example.org', 'b@example.org']);
                }
                """);
        assertThat(page.locator("#es-id-test-dynamic-wizard .ss-main")).hasCount(1);
        assertThat(page.locator("#es-id-recipients-emails-7-external-users .ss-main")).hasCount(0);
        assertThat(page.locator("#es-id-test-completion-7")).isVisible();
    }

    @Test
    void wizardParticipantControlsWorkWithoutInlineJavascript() {
        page.evaluate("""
                () => {
                    [first, second, repeatable, copy].forEach(select => select.slimSelect.destroy());
                    document.querySelectorAll('select').forEach(select => select.remove());
                    const root = document.createElement('div');
                    root.id = 'es-id-test-participant-controls';
                    root.innerHTML = '<input id="es-id-wiz-changeable-1" type="checkbox">'
                        + '<select id="es-id-recipients-emails-1" multiple required><option value="a@example.org">A</option></select>'
                        + '<button id="es-id-wiz-end">End</button>';
                    document.body.append(root);
                    const wizard = Object.create(WizUi.prototype);
                    wizard.div = root;
                    wizard.initializeStepControls();
                }
                """);
        page.locator("#es-id-wiz-changeable-1").check();
        assertEquals(false, page.locator("#es-id-recipients-emails-1").evaluate("element => element.required"));
        page.locator("#es-id-wiz-changeable-1").uncheck();
        assertEquals(true, page.locator("#es-id-recipients-emails-1").evaluate("element => element.required"));
        page.locator("#es-id-recipients-emails-1").selectOption("a@example.org");
        assertThat(page.locator("#es-id-wiz-end")).isDisabled();
        page.locator("#es-id-recipients-emails-1").selectOption(new String[]{});
        assertThat(page.locator("#es-id-wiz-end")).isEnabled();
    }

    @Test
    void dynamicExternalRecipientGetsAllAvailableOtpMethodsSelected() {
        page.evaluate("""
                () => {
                    const template = document.createElement('template');
                    template.dataset.esExternalAuthTemplate = '';
                    template.innerHTML = '<label data-for="otp-methods">Modes de connexion autorisés</label>'
                        + '<select data-field="otp-methods" multiple required>'
                        + '<option value="sms" selected>Code PIN</option>'
                        + '<option value="proconnect" selected>ProConnect</option></select>';
                    first.selectField.parentElement.append(template);
                    first.displayTempUsersSuccess([{email: 'external@example.org'}]);
                }
                """);
        Locator card = page.locator("#es-id-external-user-recipients-emails-1-0");
        assertThat(card.locator(".ss-main")).isVisible();
        assertThat(page.locator("#es-id-external-user-recipients-emails-1-0-otp-methods"))
                .hasValues(new String[]{"sms", "proconnect"});
        page.locator("#es-id-external-user-recipients-emails-1-0-otp-methods")
                .selectOption(new String[]{"proconnect"});
        page.evaluate("""
                () => first.displayTempUsersSuccess([
                    {email: 'external@example.org'}, {email: 'second@example.org'}])
                """);
        assertThat(card.locator(".ss-main")).hasCount(1);
        assertThat(page.locator("#es-id-external-user-recipients-emails-1-0-otp-methods"))
                .hasValues(new String[]{"proconnect"});
        assertThat(page.locator("#es-id-external-user-recipients-emails-1-1-otp-methods"))
                .hasValues(new String[]{"sms", "proconnect"});
        page.evaluate("() => first.displayTempUsersSuccess([])");
        assertThat(card).hasCount(0);
    }

    @Test
    void renderedExternalCardsKeepUniqueIdsAndBelongToTheirOwnSteps() {
        page.addStyleTag(new Page.AddStyleTagOptions().setUrl("/vendor/slim-select/dist/slimselect.css"));
        mountWorkflowSteps();
        assertEquals(true, page.evaluate("""
                () => {
                    const elements = [...document.querySelectorAll('[id^="es-id-"]')];
                    const root = document.getElementById('es-id-test-rendered-wizard');
                    return new Set(elements.map(element => element.id)).size === elements.length
                        && [...root.querySelectorAll('label[for]')].every(label => root.contains(document.getElementById(label.htmlFor)))
                        && [...root.querySelectorAll('[data-es-wiz-external-user]')].every(card => card.closest('li[data-es-wiz-slot]'));
                }
                """));
        assertThat(page.locator("#es-id-test-rendered-wizard [data-es-wiz-external-user]")).hasCount(3);
        assertThat(page.locator("#es-id-wiz-config-step-external-user-0-0-email")).hasAttribute("name", "emails");
        Locator methods = page.locator("#es-id-wiz-config-step-external-user-0-0-otp-methods");
        Locator phone = page.locator("#es-id-wiz-config-step-external-user-0-0-phone");
        Locator card = page.locator("#es-id-wiz-config-step-external-user-0-0");
        assertThat(card.locator(".ss-main")).isVisible();
        assertThat(methods).hasValues(new String[]{"sms", "franceconnect", "proconnect"});
        assertEquals(true, phone.evaluate("(field) => field.required"));
        card.locator(".ss-main").press("Enter");
        card.locator(".ss-option").filter(new Locator.FilterOptions().setHasText("Code PIN")).click();
        assertThat(methods).hasValues(new String[]{"franceconnect", "proconnect"});
        assertEquals(false, phone.evaluate("(field) => field.required"));
        page.locator("label[for='es-id-wiz-config-step-external-user-1-0-firstname']").click();
        assertThat(page.locator("#es-id-wiz-config-step-external-user-1-0-firstname")).isFocused();
    }

    @Test
    void renderedStepsSubmitOnlyTheirOwnRecipientsDespiteOtherFormsInThePage() throws Exception {
        mountWorkflowSteps();
        page.locator("#es-id-wiz-config-step-external-user-1-0-name").fill("Second step edited");
        page.locator("#es-id-wiz-config-step-external-user-1-0-otp-methods")
                .selectOption(new String[]{"franceconnect", "proconnect"});
        JsonNode steps = new ObjectMapper().readTree((String) page.evaluate("() => buildStaticSteps()"));
        assertEquals(2, steps.size());
        assertEquals(2, steps.get(0).get("recipients").size());
        assertEquals(1, steps.get(1).get("recipients").size());
        assertEquals("First step", steps.get(0).get("recipients").get(0).get("name").asText());
        assertEquals("Second step edited", steps.get(1).get("recipients").get(0).get("name").asText());
        assertEquals("sms,franceconnect,proconnect", steps.get(0).get("recipients").get(0).get("allowedExternalAuths").asText());
        assertEquals("franceconnect,proconnect", steps.get(1).get("recipients").get(0).get("allowedExternalAuths").asText());
        assertEquals(1, steps.get(0).get("stepNumber").asInt());
        assertEquals(2, steps.get(1).get("stepNumber").asInt());
    }

    @Test
    void eachPhoneValidatesItsOwnValueAndInitializationIsIdempotent() {
        mountWorkflowSteps();
        page.evaluate("() => staticWizard.initializeStepControls()");
        assertEquals(3, ((Number) page.evaluate("() => phoneInitializations")).intValue());
        assertThat(page.locator("#es-id-test-rendered-wizard [data-es-wiz-external-user] .ss-main")).hasCount(3);
        Locator firstPhone = page.locator("#es-id-wiz-config-step-external-user-0-0-phone");
        firstPhone.fill("valid");
        firstPhone.dispatchEvent("focusout");
        assertThat(firstPhone).hasValue("+33123456789");
        assertThat(page.locator("#es-id-wiz-config-step-external-user-0-0-phone-valid")).isVisible();
        assertThat(page.locator("#es-id-wiz-config-step-external-user-1-0-phone-valid")).isHidden();
        Locator secondPhone = page.locator("#es-id-wiz-config-step-external-user-1-0-phone");
        secondPhone.fill("invalid");
        secondPhone.dispatchEvent("focusout");
        assertThat(page.locator("#es-id-wiz-config-step-external-user-1-0-phone-error")).isVisible();
        assertThat(page.locator("#es-id-wiz-config-step-external-user-0-0-phone-error")).isHidden();
    }

    @Test
    void anIncompleteExternalRecipientRejectsBuildingTheRequestOnce() {
        mountWorkflowSteps();
        page.locator("#es-id-wiz-config-step-external-user-1-0-firstname").fill("");
        assertEquals(null, page.evaluate("() => buildStaticSteps()"));
        assertEquals(1, ((Number) page.evaluate("() => staticErrors")).intValue());
    }

    @Test
    void stepOptionsStayLocalAndSubmittingDoesNotChangeTheirListeners() throws Exception {
        page.evaluate("""
                () => {
                    const root = document.createElement('div');
                    root.id = 'es-id-test-options';
                    root.innerHTML = [3, 8].map(slot => `<form data-es-wiz-slot="${slot}" id="es-id-test-options-${slot}">
                        <select id="es-id-wiz-sign-type-${slot}"><option value="signature">Signature</option><option value="hiddenVisa">Verification</option></select>
                        <input type="checkbox" checked id="es-id-wiz-multi-sign-${slot}" data-es-annotation-id="es-id-wiz-single-sign-with-annotation-${slot}">
                        <input type="checkbox" checked disabled id="es-id-wiz-single-sign-with-annotation-${slot}">
                        <input type="checkbox" id="es-id-wiz-all-sign-to-complete-${slot}">
                        <select id="es-id-wiz-min-sign-level-${slot}" data-es-max-level-id="es-id-wiz-max-sign-level-${slot}"><option value="simple">Simple</option><option value="advanced">Advanced</option><option value="qualified">Qualified</option></select>
                        <select id="es-id-wiz-max-sign-level-${slot}"><option value="simple">Simple</option><option value="advanced">Advanced</option><option value="qualified">Qualified</option></select>
                        </form>`).join('');
                    document.body.append(root);
                    window.optionsWizard = Object.create(WizUi.prototype);
                    Object.assign(optionsWizard, {div: root, csrf: {parameterName: '_csrf', token: 'test'}});
                    optionsWizard.initializeStepControls();
                    optionsWizard.initializeStepControls();
                    window.buildOptions = () => JSON.stringify(optionsWizard.buildSteps(root.querySelectorAll('form')));
                }
                """);
        page.locator("#es-id-wiz-min-sign-level-3").selectOption("advanced");
        assertThat(page.locator("#es-id-wiz-max-sign-level-3")).hasValue("advanced");
        assertThat(page.locator("#es-id-wiz-max-sign-level-8")).hasValue("simple");
        page.locator("#es-id-wiz-sign-type-8").selectOption("hiddenVisa");
        assertThat(page.locator("#es-id-wiz-multi-sign-8")).isDisabled();
        assertThat(page.locator("#es-id-wiz-multi-sign-8")).not().isChecked();
        assertThat(page.locator("#es-id-wiz-multi-sign-3")).isChecked();
        JsonNode steps = new ObjectMapper().readTree((String) page.evaluate("() => buildOptions()"));
        assertEquals("signature", steps.get(0).get("signType").asText());
        assertEquals("advanced", steps.get(0).get("minSignLevel").asText());
        assertEquals("advanced", steps.get(0).get("maxSignLevel").asText());
        assertEquals("hiddenVisa", steps.get(1).get("signType").asText());
        assertEquals(2, steps.get(1).get("stepNumber").asInt());
        page.locator("#es-id-wiz-sign-type-8").selectOption("signature");
        assertThat(page.locator("#es-id-wiz-multi-sign-8")).isChecked();
        assertThat(page.locator("#es-id-wiz-single-sign-with-annotation-8")).isDisabled();
        page.locator("#es-id-wiz-multi-sign-8").uncheck();
        assertThat(page.locator("#es-id-wiz-single-sign-with-annotation-8")).isEnabled();
        assertThat(page.locator("#es-id-wiz-single-sign-with-annotation-3")).isDisabled();
    }

    @Test
    void deletingAPreviewStepUsesItsDatabaseIdInsteadOfItsDisplayPosition() {
        page.route("**/wiz-delete-step-workflow/**", route -> route.fulfill(new Route.FulfillOptions()
                .setContentType("text/html").setBody("<div></div>")));
        page.evaluate("""
                html => {
                    const root = document.createElement('div');
                    root.id = 'es-id-test-preview';
                    root.className = 'es-wiz-transition';
                    document.body.append(root);
                    window.previewWizard = Object.create(WizUi.prototype);
                    Object.assign(previewWizard, {div: root, newWorkflowId: '55', newSignBookId: '',
                        csrf: {parameterName: '_csrf', token: 'test'}, requestModalFocus() {}});
                    root.esWizard = previewWizard;
                    window.htmx.swap({sourceElement: root, target: root, text: html, swap: 'innerHTML'});
                    previewWizard.workflowSignNextStepDisplay();
                }
                """, renderWizardFragment("user/wizard/wiz-new-workflow-step", "#es-id-stepper2"));
        assertThat(page.locator("#es-id-wiz-preview-step-2 #es-id-wiz-delete-step-77")).hasCount(1);
        Request request = page.waitForRequest("**/wiz-delete-step-workflow/**",
                () -> page.locator("#es-id-wiz-delete-step-77").click());
        org.junit.jupiter.api.Assertions.assertTrue(request.url().contains("/wiz-delete-step-workflow/55/77"));
        assertEquals("test-token", request.headers().get("x-csrf-token"));
    }

    @Test
    void nextStepSubmissionKeepsTheReturnedFragmentAndTheJsonContract() throws Exception {
        page.route("**/user/wizard/wiz-new-step/**", route -> route.fulfill(new Route.FulfillOptions()
                .setContentType("text/html").setBody("<div id='es-id-test-loaded-step'>Loaded step</div>")));
        page.evaluate("""
                () => {
                    [first, second, repeatable, copy].forEach(select => select.slimSelect.destroy());
                    document.querySelectorAll('select').forEach(select => select.remove());
                    const root = document.createElement('div');
                    root.id = 'es-id-test-next-step';
                    root.className = 'es-wiz-transition';
                    root.innerHTML = '<form id="es-id-start-workflow-form"><input id="es-id-title" value="A & B"></form><button id="es-id-wiz-start-button" hx-post="/user/wizard/wiz-new-step" hx-trigger="es-wizard-next" hx-target="closest .es-wiz-transition" data-es-wizard-action="next-step">Next</button>';
                    document.body.append(root);
                    window.htmx.swap({sourceElement: root, target: root, text: root.innerHTML, swap: 'innerHTML'});
                    window.networkWizard = Object.create(WizUi.prototype);
                    Object.assign(networkWizard, {div: root, modal: root, workflowId: '7',
                        newSignBookId: '44', csrf: {parameterName: '_csrf', token: 'test'}, requestModalFocus() {}});
                }
                """);
        Request request = page.waitForRequest("**/user/wizard/wiz-new-step/**",
                () -> page.evaluate("async () => await networkWizard.workflowSignNextStep()"));
        assertEquals("POST", request.method());
        assertEquals("application/json", request.headers().get("content-type"));
        assertEquals("text/html", request.headers().get("accept"));
        assertEquals("XMLHttpRequest", request.headers().get("x-requested-with"));
        assertEquals("A & B", new ObjectMapper().readTree(request.postData()).get(0).get("title").asText());
        assertThat(page.locator("#es-id-test-loaded-step")).hasText("Loaded step");
    }

    @Test
    void paginationReleasesItsLockAfterAnErrorAndCanAppendTheNextPage() {
        page.evaluate("""
                () => {
                    const query = new URLSearchParams({
                        statusFilter: 'pending', recipientsFilter: 'a+b@example.org', docTitleFilter: 'A & B'
                    });
                    window.history.replaceState(null, '', '?' + query);
                    const root = document.createElement('div');
                    root.id = 'es-id-test-pagination';
                    root.innerHTML = '<table id="es-id-test-page-table"><tbody id="es-id-test-page-rows"></tbody><tfoot><tr><td>'
                        + '<button id="es-id-more-sign-request" hx-get="/user/signbooks/list-ws" hx-trigger="es-next-page" hx-target="#es-id-test-page-rows" hx-swap="append">More</button>'
                        + '<span id="es-id-loader" class="es-spinner" style="display: none;" role="status"></span>'
                        + '</td></tr></tfoot></table>';
                    document.body.append(root);
                    window.htmx.swap({sourceElement: root, target: root, text: root.innerHTML, swap: 'innerHTML'});
                    window.paginationUi = Object.create(filtersUi.constructor.prototype);
                    Object.assign(paginationUi, {mode: 'user', page: 0,
                        signRequestTable: document.querySelector('#es-id-test-page-rows'), listSignRequestTable: document.querySelector('#es-id-test-page-table'),
                        unbindInfiniteScrollListener() {}, bindInfiniteScrollListener() {}, refreshListeners() {}});
                }
                """);
        page.route("**/user/signbooks/list-ws?**", route -> route.fulfill(new Route.FulfillOptions().setStatus(500)));
        page.waitForResponse("**/user/signbooks/list-ws?**", () -> page.evaluate("() => paginationUi.addToPage()"));
        page.waitForFunction("() => paginationUi.isLoadingPage === false");
        assertEquals(false, page.evaluate("() => paginationUi.isLoadingPage"));
        assertEquals(0, ((Number) page.evaluate("() => paginationUi.page")).intValue());
        assertThat(page.locator("#es-id-loader")).isHidden();
        page.route("**/user/signbooks/list-ws?**", route -> route.fulfill(new Route.FulfillOptions()
                .setContentType("text/html").setBody("<tr id='es-id-test-result-row'><td>Request</td></tr>")));
        Request request = page.waitForRequest("**/user/signbooks/list-ws?**",
                () -> page.evaluate("async () => await paginationUi.addToPage()"));
        String query = java.net.URLDecoder.decode(java.net.URI.create(request.url()).getRawQuery(), StandardCharsets.UTF_8);
        org.junit.jupiter.api.Assertions.assertTrue(query.contains("recipientsFilter=a+b@example.org"));
        org.junit.jupiter.api.Assertions.assertTrue(query.contains("docTitleFilter=A & B"));
        assertThat(page.locator("#es-id-test-page-rows #es-id-test-result-row")).hasCount(1);
        assertEquals(1, ((Number) page.evaluate("() => paginationUi.page")).intValue());
        assertEquals(false, page.evaluate("() => paginationUi.isLoadingPage"));
    }

    @Test
    void signingPreservesFormEncodingIncludingEmptyAndSpecialValues() {
        page.route("**/ws-secure/global/sign/44?**", route -> route.fulfill(new Route.FulfillOptions()
                .setContentType("text/plain").setBody("initNexu")));
        Request request = page.waitForRequest("**/ws-secure/global/sign/44?**", () -> page.evaluate("""
                async () => {
                    const {SignatureFlowController} = await import('/js/modules/ui/signrequests/SignatureFlowController.js?version=@resource.version@');
                    const flow = Object.create(SignatureFlowController.prototype);
                    flow.reset = () => {};
                    flow.state = {};
                    flow.signUi = {signRequestId: 44, csrf: {parameterName: '_csrf', token: 'test'},
                        openNexuProcessModal: async () => true};
                    await flow.sendData({password: null, certType: 'sealCert',
                        signRequestParams: '[{"id":1}]', comment: 'A & B + é', sealCertificat: undefined});
                }
                """.replace("@resource.version@", PlaywrightTestSupport.resourceVersion())));
        String body = java.net.URLDecoder.decode(request.postData(), StandardCharsets.UTF_8);
        assertEquals("application/x-www-form-urlencoded; charset=UTF-8", request.headers().get("content-type"));
        assertEquals("XMLHttpRequest", request.headers().get("x-requested-with"));
        org.junit.jupiter.api.Assertions.assertTrue(body.contains("password=&"));
        org.junit.jupiter.api.Assertions.assertTrue(body.contains("comment=A & B + é"));
        org.junit.jupiter.api.Assertions.assertTrue(body.contains("sealCertificat="));
        org.junit.jupiter.api.Assertions.assertFalse(body.contains("undefined") || body.contains("null"));
    }

    @Test
    void preferencesReturnANativePromiseAndAcceptAnEmptyResponse() {
        page.route("**/ws-secure/ui/ui-data/preferences/**", route -> route.fulfill(new Route.FulfillOptions().setStatus(204)));
        Object result = page.evaluate("""
                async () => {
                    const {UiParams} = await import('/js/modules/utils/UiParams.js?version=@resource.version@');
                    window.preferenceUi = Object.create(UiParams.prototype);
                    return await preferenceUi.set('theme', 'dark');
                }
                """.replace("@resource.version@", PlaywrightTestSupport.resourceVersion()));
        assertEquals(null, result);
        page.route("**/ws-secure/ui/ui-data/preferences/**", route -> route.fulfill(new Route.FulfillOptions().setStatus(403)));
        assertEquals("HTTP 403", page.evaluate("""
                async () => {
                    try { await preferenceUi.set('theme', 'light'); }
                    catch (error) { return error.message; }
                }
                """));
    }

    @Test
    void nexuDetectionProbesPortsConcurrentlyAndRejectsWhenAllFail() {
        page.route("http://localhost:9795/nexu-info", route -> route.fulfill(new Route.FulfillOptions().setStatus(503)
                .setHeaders(java.util.Map.of("Access-Control-Allow-Origin", "*"))));
        page.route("http://localhost:9796/nexu-info", route -> route.fulfill(new Route.FulfillOptions().setContentType("application/json")
                .setHeaders(java.util.Map.of("Access-Control-Allow-Origin", "*")).setBody("{\"version\":\"test\"}")));
        assertEquals("detected:9796", page.evaluate("""
                async () => {
                    const {Nexu} = await import('/js/modules/ui/signrequests/Nexu.js?version=@resource.version@');
                    window.probe = Object.create(Nexu.prototype);
                    Object.assign(probe, {bindingPorts: '9795,9796', checkNexu() {}});
                    return await probe.checkNexuClient() + ':' + probe.detectedPort;
                }
                """.replace("@resource.version@", PlaywrightTestSupport.resourceVersion())));
        page.route("http://localhost:9796/nexu-info", route -> route.fulfill(new Route.FulfillOptions().setStatus(503)
                .setHeaders(java.util.Map.of("Access-Control-Allow-Origin", "*"))));
        assertEquals(0, ((Number) page.evaluate("""
                async () => {
                    try { await probe.checkNexuClient(); }
                    catch (error) { return error; }
                }
                """)).intValue());
    }

    @Test
    void wizardNativeModalListenersAndFileResetKeepTheirLifecycle() {
        page.evaluate("""
                () => {
                    const modal = document.createElement('div');
                    modal.id = 'es-test-native-modal';
                    modal.className = 'modal';
                    modal.innerHTML = `<div id="es-test-native-wizard"><input id="es-test-upload" type="file">
                        <button id="es-id-fast-sign-button"></button><span class="send-form-spinner d-none"></span></div>`;
                    document.body.replaceChildren(modal);
                    window.nativeWizard = new WizUi('', modal.firstElementChild, {}, 1024);
                    nativeWizard.initListeners();
                    window.closedCount = 0;
                    nativeWizard.checkOnModalClose = () => closedCount++;
                    nativeWizard.savingWorkflow = true;
                    const hide = new Event('hide.bs.modal', {cancelable: true});
                    modal.dispatchEvent(hide);
                    window.hidePrevented = hide.defaultPrevented;
                    modal.dispatchEvent(new Event('hidden.bs.modal'));
                    window.fileCommands = [];
                    nativeWizard.input = document.getElementById('es-test-upload');
                    nativeWizard.fileInput = {adapter: {command: command => fileCommands.push(command),
                        setControlsDisabled: disabled => window.fileControlsDisabled = disabled},
                        updateZipOptionVisibility() {}};
                    nativeWizard.disableButtons();
                }
                """);
        assertEquals(true, page.evaluate("() => hidePrevented"));
        assertEquals(1, page.evaluate("() => closedCount"));
        assertEquals(true, page.evaluate("() => fileControlsDisabled"));
        assertThat(page.locator("#es-id-fast-sign-button")).isDisabled();
        assertThat(page.locator(".send-form-spinner")).not().hasClass("send-form-spinner d-none");
        page.evaluate("() => nativeWizard.resetFastSignAfterError()");
        assertEquals(false, page.evaluate("() => fileControlsDisabled"));
        assertThat(page.locator("#es-id-fast-sign-button")).isEnabled();
        assertEquals(List.of("cancel", "clear", "clearFileStack", "unlock"), page.evaluate("() => fileCommands"));
        page.evaluate("() => nativeWizard.forceCloseModal()");
        assertThat(page.locator("#es-test-native-wizard")).isEmpty();
        page.evaluate("() => document.getElementById('es-test-native-modal').dispatchEvent(new Event('hidden.bs.modal'))");
        assertEquals(1, page.evaluate("() => closedCount"));
    }

    @Test
    void nativeWorkflowDirtyTrackingAllowsRevertingEveryField() {
        page.evaluate("""
                () => {
                    const root = document.createElement('div');
                    root.id = 'es-test-native-workflow';
                    root.innerHTML = `<form id="es-id-wiz-step-form"><input id="es-test-step-title" value="Original">
                        <input id="es-test-step-check" type="checkbox" checked>
                        <select id="es-test-step-options" multiple><option value="a" selected>A</option><option value="b">B</option></select>
                        <button id="es-test-step-submit" type="submit"></button></form>
                        <button id="es-id-end-workflow-sign"></button><button id="es-id-end-workflow-sign-start"></button>`;
                    document.body.replaceChildren(root);
                    const wizard = Object.create(WizUi.prototype);
                    Object.assign(wizard, {div: root, csrf: {}, manageMinMaxLevels() {}, requestModalFocus() {}});
                    wizard.workflowSignNextStepDisplay();
                }
                """);
        page.locator("#es-test-step-title").fill("Changed");
        assertThat(page.locator("#es-id-end-workflow-sign")).isDisabled();
        assertThat(page.locator("#es-id-end-workflow-sign-start")).isDisabled();
        page.locator("#es-test-step-title").fill("Original");
        assertThat(page.locator("#es-id-end-workflow-sign")).isEnabled();
        page.locator("#es-test-step-check").uncheck();
        assertThat(page.locator("#es-id-end-workflow-sign")).isDisabled();
        page.locator("#es-test-step-check").check();
        page.locator("#es-test-step-options").selectOption(new String[]{"a", "b"});
        assertThat(page.locator("#es-id-end-workflow-sign")).isDisabled();
        page.locator("#es-test-step-options").selectOption("a");
        assertThat(page.locator("#es-id-end-workflow-sign")).isEnabled();
    }

    @Test
    void nativeListConstructionAndRefreshDoNotDuplicateSelectionOrNavigation() {
        page.route("http://localhost:9795/**", Route::abort);
        page.route("http://127.0.0.1:9795/**", Route::abort);
        page.evaluate("""
                () => {
                    document.documentElement.dataset.globalUiReady = 'true';
                    document.body.classList.add('signbooks-list-loading');
                    document.body.innerHTML = `<div id="es-id-list-sign-request-table"><table>
                        <tbody id="es-id-sign-request-table"><tr class="es-clickable-row" data-href="/user/signrequests/42">
                        <td id="es-test-nav-cell">Document</td><td class="no-row-navigation">
                        <input class="sign-requests-ids" name="ids[]" type="checkbox" value="42"
                            data-es-signbook-id="7" data-es-signrequest-status="pending"></td></tr></tbody>
                        <tfoot><tr><td>More</td></tr></tfoot></table></div>
                        <button id="es-id-select-all-button"></button><button id="es-id-un-select-all-button"></button>
                        <button id="es-id-mass-sign-modal-button" class="d-none"></button>
                        <input name="certType" value="imageStamp" type="radio" checked>`;
                    window.nativeList = new filtersUi.constructor('toSign', false, {}, 'user');
                    nativeList.initListeners();
                    nativeList.refreshListeners();
                    nativeList.refreshListeners();
                    window.selectionChanges = 0;
                    const check = nativeList.checkNbCheckboxes.bind(nativeList);
                    nativeList.checkNbCheckboxes = () => { selectionChanges++; check(); };
                    window.openedRows = [];
                    window.open = (...args) => openedRows.push(args);
                }
                """);
        page.waitForFunction("() => !nativeList.initialLoadPending");
        assertThat(page.locator("body")).not().hasClass("signbooks-list-loading");
        page.locator("#es-id-select-all-button").click();
        assertThat(page.locator(".sign-requests-ids")).isChecked();
        assertEquals(1, page.evaluate("() => selectionChanges"));
        page.locator("#es-test-nav-cell").click(new Locator.ClickOptions().setModifiers(List.of(KeyboardModifier.CONTROL)));
        assertEquals(List.of(List.of("/user/signrequests/42", "_blank")), page.evaluate("() => openedRows"));
        page.locator("#es-id-un-select-all-button").click();
        assertEquals(2, page.evaluate("() => selectionChanges"));
        assertThat(page.locator(".sign-requests-ids")).not().isChecked();
        assertEquals(0, page.evaluate("() => nativeList.page"));
        page.evaluate("""
                () => {
                    nativeList.initializeLoadedPage({response: {raw: {ok: true}}, previousRows: 0});
                    nativeList.initializeLoadedPage({response: {raw: {ok: true}}, previousRows: 0});
                }
                """);
        page.locator("#es-test-nav-cell").click(new Locator.ClickOptions().setModifiers(List.of(KeyboardModifier.CONTROL)));
        assertEquals(2, page.evaluate("() => openedRows.length"));
        assertEquals(2, page.evaluate("() => nativeList.page"));
        page.evaluate("() => nativeList.initializeLoadedPage({response: {raw: {ok: true}}, previousRows: 1})");
        assertThat(page.locator("tfoot")).hasCount(0);
    }

    @ParameterizedTest
    @ValueSource(strings = {"plain", "html", "network", "nexu"})
    void nativeMassSigningKeepsTheEncodedContractAndErrorFeedback(String scenario) {
        page.addScriptTag(new Page.AddScriptTagOptions().setUrl("/vendor/bootstrap/dist/js/bootstrap.bundle.min.js"));
        page.route("**/user/signbooks/mass-sign?*", route -> {
            if ("network".equals(scenario)) {
                route.abort();
            } else if ("html".equals(scenario)) {
                route.fulfill(new Route.FulfillOptions().setStatus(500).setContentType("text/html")
                        .setBody("<html>initNexu</html>"));
            } else if ("nexu".equals(scenario)) {
                route.fulfill(new Route.FulfillOptions().setStatus(500).setContentType("text/plain")
                        .setBody("initNexu\n"));
            } else {
                route.fulfill(new Route.FulfillOptions().setStatus(500).setContentType("text/plain").setBody("Failed"));
            }
        });
        page.route("**/nexu-sign/start?*", route -> route.fulfill(new Route.FulfillOptions()
                .setContentType("text/html").setBody("<html></html>")));
        page.evaluate("""
                () => {
                    document.body.innerHTML = `<div id="es-id-wait" class="modal fade"><div class="modal-dialog"><div class="modal-content"></div></div></div>
                        <input name="certType" type="radio" value="userCert" checked><input id="es-id-password" value="a&amp;b +é">
                        <select id="es-id-seal-certificat"><option value="8">Seal</option></select>
                        <div id="bar"></div><p id="es-id-bar-text"></p><span id="es-id-signbooks-reports-dirty" hidden>Rapports</span>
                        <a id="es-id-signbooks-reports-link" data-error-message="Échec"></a>`;
                    Object.assign(filtersUi, {csrf: {parameterName: '_csrf', token: 'test-token'},
                        certTypeInputs: Array.from(document.querySelectorAll('[name="certType"]')),
                        reportsDirtyStorageKey: 'es-test-reports-dirty'});
                    window.esupDialog = {alert: options => window.signError = options.message.textContent};
                }
                """);
        if ("nexu".equals(scenario)) {
            String returnUrl = (String) page.evaluate("() => location.pathname + location.search + location.hash");
            page.evaluate("() => { void filtersUi.massSign(['42', '43']); }");
            page.waitForURL("**/nexu-sign/start?**");
            String query = java.net.URLDecoder.decode(java.net.URI.create(page.url()).getRawQuery(), StandardCharsets.UTF_8);
            org.junit.jupiter.api.Assertions.assertTrue(query.contains("ids=42,43"));
            org.junit.jupiter.api.Assertions.assertTrue(query.contains("returnUrl=" + returnUrl));
            return;
        }
        Request request = page.waitForRequest("**/user/signbooks/mass-sign?*", () ->
                page.evaluate("() => filtersUi.massSign(['42', '43'])"));
        assertEquals("application/x-www-form-urlencoded; charset=UTF-8", request.headers().get("content-type"));
        assertEquals("XMLHttpRequest", request.headers().get("x-requested-with"));
        assertEquals("ids=%5B%2242%22%2C%2243%22%5D&signWith=userCert&password=a%26b+%2B%C3%A9&sealCertificat=8", request.postData());
        assertEquals(true, request.url().endsWith("?_csrf=test-token"));
        String expectedMessage = "La signature en masse a rencontré une erreur. Consultez les rapports de signature en masse pour en connaître le résultat.";
        if ("plain".equals(scenario)) {
            expectedMessage = "Failed";
        }
        assertEquals(expectedMessage, page.evaluate("() => signError"));
        assertThat(page.locator("#es-id-wait")).not().isVisible();
        assertThat(page.locator(".modal-backdrop")).hasCount(0);
        assertThat(page.locator("#es-id-signbooks-reports-dirty")).isVisible();
        assertEquals("true", page.evaluate("() => sessionStorage.getItem('es-test-reports-dirty')"));
    }

    @ParameterizedTest
    @ValueSource(ints = {390, 1280})
    void resendOtpPhoneDetectsCountryAndAlignsWithMethods(int viewportWidth) {
        page.setViewportSize(viewportWidth, 844);
        page.evaluate("html => document.body.insertAdjacentHTML('beforeend', html)", renderResendOtpModal());
        page.addStyleTag(new Page.AddStyleTagOptions().setUrl("/vendor/intl-tel-input/dist/css/intlTelInput.css"));
        page.addScriptTag(new Page.AddScriptTagOptions().setUrl("/vendor/intl-tel-input/dist/js/intlTelInputWithUtils.js"));
        page.addScriptTag(new Page.AddScriptTagOptions().setUrl("/vendor/bootstrap/dist/js/bootstrap.bundle.min.js"));
        page.addScriptTag(new Page.AddScriptTagOptions().setType("module")
                .setUrl("/js/modules/signrequests/SignRequestPhone.js?version=" + PlaywrightTestSupport.resourceVersion() + ""));
        page.waitForFunction("() => document.getElementById('es-resend-otp-phone-2').dataset.intlPhoneInitialized === 'true'");
        page.evaluate("""
                async () => {
                    const {initOtpMethods} = await import('/js/modules/utils/SlimSelect.js?version=@resource.version@');
                    initOtpMethods(document.getElementById('es-resend-otp-methods-2'));
                    bootstrap.Modal.getOrCreateInstance(document.getElementById('es-replay-notif-modal')).show();
                }
                """.replace("@resource.version@", PlaywrightTestSupport.resourceVersion()));
        assertThat(page.locator("#es-replay-notif-modal .iti__gb").first()).isVisible();
        page.locator("#es-resend-otp-phone-2").fill("+33612345678");
        assertThat(page.locator("#es-replay-notif-modal .iti__fr").first()).isVisible();
        page.setViewportSize(390, 844);
        page.locator("#es-resend-otp-phone-group-2 .iti__selected-country").click();
        page.locator("#es-replay-notif-modal .iti__search-input").fill("France");
        assertThat(page.locator("#es-replay-notif-modal .iti__search-input")).isFocused();
    }

    private String renderResendOtpModal() {
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.setTemplateResolver(resolver);
        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("i18n/messages");
        messages.setFallbackToSystemLocale(false);
        messages.setDefaultEncoding("UTF-8");
        engine.setTemplateEngineMessageSource(messages);
        org.esupportail.esupsignature.service.security.otp.OtpService otpService =
                org.mockito.Mockito.mock(org.esupportail.esupsignature.service.security.otp.OtpService.class);
        org.mockito.Mockito.when(otpService.externalAuthOptions(7L)).thenReturn(List.of(
                org.esupportail.esupsignature.entity.enums.ExternalAuth.sms));
        org.mockito.Mockito.when(otpService.selectedExternalAuths(7L, 17L, true)).thenReturn(List.of("sms"));
        ShowSignRequestDto.StepUserDto stepUserDto = new ShowSignRequestDto.StepUserDto();
        stepUserDto.setId(17L);
        stepUserDto.setEmail("external@example.org");
        stepUserDto.setUserType(UserType.external);
        stepUserDto.setHidedPhone("+447400123456");
        org.esupportail.esupsignature.entity.enums.SignRequestStatus status =
                org.esupportail.esupsignature.entity.enums.SignRequestStatus.pending;
        SignBookLightDto signBookLightDto = new SignBookLightDto();
        signBookLightDto.setId(7L);
        signBookLightDto.setStatus(status);
        ShowSignRequestDto.StepDto stepDto = new ShowSignRequestDto.StepDto();
        stepDto.setRecipients(List.of(new ShowSignRequestDto.StepRecipientDto(2L, stepUserDto, false)));
        ShowSignRequestDto showSignRequestDto = new ShowSignRequestDto();
        showSignRequestDto.setCanReplayNotif(true);
        showSignRequestDto.setSignBookLight(signBookLightDto);
        showSignRequestDto.setSteps(List.of(stepDto));
        Context context = new Context(Locale.FRENCH, Map.of(
                "showSignRequest", showSignRequestDto,
                "signRequestLight", Map.of("id", 42L, "status", status),
                "signRequestFull", Map.of("manager", true, "currentStepNumber", 1),
                "_csrf", new org.springframework.security.web.csrf.DefaultCsrfToken("X-CSRF-TOKEN", "_csrf", "token"),
                "enableSms", "SMSU", "otpService", otpService,
                "globalProperties", new org.esupportail.esupsignature.config.GlobalProperties()));
        return engine.process("user/signrequests/includes/modals/replay-notif-modal", context);
    }

    @Test
    void otpMethodsFillAvailableWidthAndStayAlignedWithTheirLabel() {
        mountWorkflowSteps();
        for (int width : new int[]{1280, 390}) {
            page.setViewportSize(width, 844);
            Locator select = page.locator("#es-id-wiz-config-step-external-user-0-0-otp-methods");
            assertEquals(true, select.evaluate("element => element.labels.length > 0"));
            Locator control = select.locator("..").locator(".ss-main");
            control.click();
            assertThat(control).hasAttribute("aria-expanded", "true");
            control.press("Escape");
            assertThat(control).hasAttribute("aria-expanded", "false");
        }
    }

    private void mountWorkflowSteps() {
        page.evaluate("""
                html => {
                    const root = document.createElement('div');
                    root.id = 'es-id-test-rendered-wizard';
                    root.innerHTML = html;
                    document.body.append(root);
                    window.phoneInitializations = 0;
                    window.intlTelInput = input => {
                        phoneInitializations++;
                        return {setSelectedCountry() {}, isValidNumber: () => input.value !== 'invalid', getNumber: () => '+33123456789'};
                    };
                    window.staticWizard = Object.create(WizUi.prototype);
                    Object.assign(staticWizard, {div: root, csrf: {parameterName: '_csrf', token: 'test'}});
                    staticWizard.initializeStepControls();
                    window.staticErrors = 0;
                    window.buildStaticSteps = () => {
                        try {
                            return JSON.stringify(staticWizard.buildSteps(root.querySelectorAll('li[data-es-wiz-slot]')));
                        } catch (error) {
                            staticErrors++;
                            return null;
                        }
                    };
                }
                """, renderWorkflowSteps());
    }

    private String renderWorkflowSteps() {
        return renderWizardFragment("user/wizard/includes/workflow-steps", "workflow-steps");
    }

    private String renderWizardFragment(String template, String fragment) {
        WorkflowViewDto.UserDto sharedFirst = new WorkflowViewDto.UserDto(null, "shared@example.org", "Alice", "First step", "+33612345678", UserType.external, null);
        WorkflowViewDto.UserDto sharedSecond = new WorkflowViewDto.UserDto(null, "shared@example.org", "Bob", "Second step", "+33687654321", UserType.external, null);
        WorkflowViewDto.UserDto other = new WorkflowViewDto.UserDto(null, "other@example.org", "Claire", "Other", "", UserType.external, null);
        WorkflowViewDto workflow = new WorkflowViewDto();
        workflow.setId(55L);
        workflow.setDescription("Test workflow");
        workflow.setTargets(List.of());
        workflow.setWorkflowSteps(List.of(
                new WorkflowViewDto.WorkflowStepDto(42L, "First", false, SignType.signature, SignLevel.simple, SignLevel.qualified, false, 99, false, false, true, true, true, false, false, List.of(sharedFirst, other), null),
                new WorkflowViewDto.WorkflowStepDto(77L, "Second", false, SignType.signature, SignLevel.simple, SignLevel.qualified, false, 99, false, false, true, true, true, false, false, List.of(sharedSecond), null)));
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.addDialect(new HtmxDialect(JsonMapper.builder().build()));
        engine.setTemplateResolver(resolver);
        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("i18n/messages");
        messages.setDefaultEncoding("UTF-8");
        messages.setFallbackToSystemLocale(false);
        engine.setTemplateEngineMessageSource(messages);
        Context context = new Context(java.util.Locale.FRENCH);
        context.setVariable("workflow", workflow);
        org.esupportail.esupsignature.service.security.otp.OtpService otpService =
                org.mockito.Mockito.mock(org.esupportail.esupsignature.service.security.otp.OtpService.class);
        org.mockito.Mockito.when(otpService.workflowExternalAuthOptions(55L)).thenReturn(List.of(
                org.esupportail.esupsignature.entity.enums.ExternalAuth.sms,
                org.esupportail.esupsignature.entity.enums.ExternalAuth.franceconnect,
                org.esupportail.esupsignature.entity.enums.ExternalAuth.proconnect));
        context.setVariable("otpService", otpService);
        context.setVariable("_csrf", new org.springframework.security.web.csrf.DefaultCsrfToken("X-CSRF-TOKEN", "_csrf", "test-token"));
        context.setVariable("formIdPrefix", "es-id-wiz-config-step");
        context.setVariable("isTempUsers", true);
        context.setVariable("globalProperties", Map.of("smsRequired", true));
        return engine.process(template, Set.of(fragment), context);
    }

    private void populateRepeatedEmail() {
        page.evaluate("""
                () => {
                    [first, second, repeatable].forEach(select => {
                        select.slimSelect.setSelected(['a.b@example.org']);
                        select.displayTempUsersSuccess([{email: 'a.b@example.org', name: 'Original', firstname: 'Alice'}]);
                    });
                }
                """);
    }

    @Test
    void userSelectSkeletonHidesNativeControlUntilRenderingCompletes() {
        for (String id : List.of("es-id-roles-managers-select-0", "es-id-roles-managers-select")) {
            Locator loadingContainer = page.locator("#" + id + "-loading");
            assertThat(loadingContainer).hasAttribute("aria-busy", "true");
            assertThat(page.locator("#" + id)).isHidden();
            assertThat(page.locator("#" + id + "-skeleton")).isVisible();
            assertEquals(38, loadingContainer.boundingBox().height, 1);
            page.evaluate("id => new window.SelectUser(id, null, null, null)", id);
            assertThat(loadingContainer).hasAttribute("aria-busy", "false");
            assertThat(page.locator("#" + id + "-skeleton")).isHidden();
            assertThat(loadingContainer.locator(".ss-main")).isVisible();
            assertEquals("0", page.locator("#" + id).evaluate("element => getComputedStyle(element).opacity"));
            assertEquals("true", page.locator("#" + id).getAttribute("aria-hidden"));
        }
        assertEquals(List.of("manager@example.org"), page.evaluate("""
                () => new FormData(document.getElementById('es-roles-managers-save-0')).getAll('rolesManagers')
                """));
    }

    @ParameterizedTest
    @ValueSource(ints = {480, 1280})
    void rolesManagersTableKeepsItsGeometryWhenUserSelectFinishesRendering(int width) {
        page.setViewportSize(width, 800);
        page.evaluate("""
                () => {
                    const container = document.getElementById('es-id-roles-managers-select-0-loading');
                    const table = document.createElement('table');
                    table.id = 'es-id-test-roles-managers-table';
                    table.className = 'table table-hover align-middle';
                    const header = table.createTHead().insertRow();
                    for (const label of ['Roles', 'Managers', 'Actions']) {
                        const cell = document.createElement('th');
                        cell.textContent = label;
                        header.append(cell);
                    }
                    const row = table.createTBody().insertRow();
                    row.insertCell().textContent = 'ROLE_TEST';
                    row.insertCell().append(container);
                    row.insertCell().textContent = 'Actions';
                    const wrapper = document.createElement('div');
                    wrapper.id = 'es-roles-managers-table-container';
                    wrapper.className = 'table-responsive';
                    wrapper.append(table);
                    document.body.append(wrapper);
                }
                """);
        Locator table = page.locator("#es-id-test-roles-managers-table");
        page.evaluate("() => new window.SelectUser('es-id-roles-managers-select-0', null, null, null)");
        assertThat(page.locator("#es-id-roles-managers-select-0-loading")).hasAttribute("aria-busy", "false");
        assertThat(table).isVisible();
        assertThat(table.locator("td").first()).hasText("ROLE_TEST");
        table.locator(".ss-main").click();
        assertThat(table.locator(".ss-main")).hasAttribute("aria-expanded", "true");
    }

    @Test
    void everyAutomaticUserSelectHasAnInitialSkeleton() throws Exception {
        try (java.util.stream.Stream<Path> paths = Files.walk(Path.of("src/main/resources/templates"))) {
            for (Path path : paths.filter(file -> file.toString().endsWith(".html")).toList()) {
                org.jsoup.nodes.Document document = org.jsoup.Jsoup.parse(Files.readString(path));
                for (org.jsoup.nodes.Element select : document.select("select.auto-select-users")) {
                    assertEquals(true, select.parent().hasClass("es-user-select-loading"), path.toString());
                    assertEquals("true", select.parent().attr("aria-busy"), path.toString());
                    assertEquals(1L, select.parent().children().stream().filter(child -> child.hasAttr("th:replace")).count(), path.toString());
                }
            }
        }
    }

    private String roleSelects() {
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.setTemplateResolver(resolver);
        Context context = new Context(Locale.FRENCH);
        context.setVariable("status", Map.of("index", 0));
        context.setVariable("role", "ROLE_TEST");
        context.setVariable("roleManagers", Map.of("ROLE_TEST", List.of(Map.of("email", "manager@example.org"))));
        return engine.process("admin/roles-managers", Set.of(".es-user-select-loading"), context);
    }

    private String fixture() {
        return """
                <!doctype html><html><head><link rel="stylesheet" href="/vendor/bootstrap/dist/css/bootstrap.min.css"><link rel="stylesheet" href="/vendor/slim-select/dist/slimselect.css"><link rel="stylesheet" href="/css/overrides.css"><script src="/slimselect.js"></script><script src="/i18n.js"></script></head><body>
                <span id="es-id-select-user-messages" data-placeholder-multiple="Users" data-placeholder-single="User"
                      data-add-external="Add" data-no-results="None" data-searching="Search" data-search-placeholder="Email"
                      data-external="External" data-remove-user="Remove" data-email-not-found="Email not found"></span>
                <form id="es-id-test-step-1"><select id="es-id-recipients-emails-1" multiple data-es-all-sign-to-complete-id="es-id-all-sign-to-complete-div-1"></select>
                <div id="es-id-recipients-emails-1-external-users"></div><div id="es-id-all-sign-to-complete-div-1" style="display:none">All</div></form>
                <form id="es-id-test-step-2" data-es-wiz-slot="2"><select id="es-id-recipients-emails-2" multiple data-es-all-sign-to-complete-id="es-id-all-sign-to-complete-div-2"></select>
                <div id="es-id-recipients-emails-2-external-users"></div><div id="es-id-all-sign-to-complete-div-2" style="display:none">All</div></form>
                <select id="es-id-recipients-emails" multiple></select><div id="es-id-recipients-emails-external-users"></div>
                <select id="es-id-recipients-cc-emails" multiple data-es-check-external="false" data-es-all-sign-to-complete-id="es-id-all-sign-to-complete-div-2"></select>
                """ + roleSelects() + """
                <form id="es-roles-managers-save-0"></form>
                <script>
                    sessionStorage.setItem('enableSms', JSON.stringify('EMAIL_SMS'));
                    window.intlTelInput = () => ({setSelectedCountry() {}, isValidNumber: () => true, getNumber: () => '+33612345678'});
                </script>
                <script type="module">
                    import SelectUser from '/js/modules/utils/SelectUser.js?version=@resource.version@';
                    window.SelectUser = SelectUser;
                    import {WizUi} from '/js/modules/ui/WizUi.js?version=@resource.version@';
                    window.WizUi = WizUi;
                    import {SignUi} from '/js/modules/ui/signrequests/SignUi.js?version=@resource.version@';
                    import {ListSignBooksUi} from '/js/modules/ui/signbooks/ListSignBooksUi.js?version=@resource.version@';
                    window.filtersUi = Object.create(ListSignBooksUi.prototype);
                    filtersUi.mode = 'user';
                    const ids = ['es-id-recipients-emails-1', 'es-id-recipients-emails-2', 'es-id-recipients-emails', 'es-id-recipients-cc-emails'];
                    ids.forEach(id => {
                        const select = document.getElementById(id);
                        ['a.b@example.org', 'a_b@example.org'].forEach(email => select.add(new Option(email, email)));
                    });
                    [window.first, window.second, window.repeatable, window.copy] = ids.map(id => new SelectUser(id, null, null, null));
                    window.buildWizard = () => {
                        const wizard = Object.create(WizUi.prototype);
                        wizard.csrf = {parameterName: '_csrf', token: 'test'};
                        wizard.div = document.body;
                        return JSON.stringify(wizard.buildSteps(document.querySelectorAll('form')));
                    };
                    window.sendRepeatable = () => {
                        const signUi = Object.create(SignUi.prototype);
                        Object.assign(signUi, {state: {signRequestId: 1, currentStepNumber: 2}, csrf: {parameterName: '_csrf', token: 'test'},
                            signatureFlowController: {setContextualPassword() {}, launchSign() {}}});
                        signUi.insertStep();
                    };
                    window.selectUsersReady = true;
                </script>
                """.replace("@resource.version@", PlaywrightTestSupport.resourceVersion()) + renderWizardFragment("fragments/widgets/client-templates", "templates") + "</body></html>";
    }
}
