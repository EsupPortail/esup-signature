package org.esupportail.esupsignature.web.template;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.Route;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.core.io.ClassPathResource;

import java.net.URLDecoder;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class WorkflowForcedSignatureBrowserIT {
    private WorkflowForcedSignatureTestSupport support;

    @BeforeEach
    void setUp() {
        support = new WorkflowForcedSignatureTestSupport();
    }

    @AfterEach
    void cleanUp() {
        support.close();
    }

    @Test
    void browserSubmitsGeneralAndAppearanceSettingsTogetherAndRestoresTheSelectedStep() throws IOException {
        String html = support.render(false, false) + "<button id=\"saveButton\" type=\"button\" class=\"btn\"></button>";
        try (Playwright playwright = Playwright.create();
             Browser browser = playwright.chromium().launch(new BrowserType.LaunchOptions().setHeadless(true))) {
            Page page = browser.newPage();
            page.route("http://workflow.test/**", route -> {
                String path = URI.create(route.request().url()).getPath();
                try {
                    String body = resourceBody(path, html);
                    String contentType = "text/html";
                    if (path.startsWith("/js/") || path.startsWith("/vendor/")) {
                        contentType = "text/javascript";
                    }
                    route.fulfill(new Route.FulfillOptions().setBody(body).setContentType(contentType));
                } catch (IOException e) {
                    throw new IllegalStateException(e);
                }
            });
            page.navigate("http://workflow.test/");

            page.addStyleTag(new Page.AddStyleTagOptions().setContent(new ClassPathResource(
                    "static/vendor/bootstrap/dist/css/bootstrap.min.css").getContentAsString(StandardCharsets.UTF_8)));
            for (String stylesheet : List.of("colors.css", "style.css", "overrides.css", "medias.css")) {
                page.addStyleTag(new Page.AddStyleTagOptions().setContent(
                        Files.readString(Path.of("src/main/resources/static/css", stylesheet))));
            }
            initializeStepControls(page);
            assertThat(page.locator("#es-is-workflow-step-select-20").getAttribute("class"))
                    .contains("es-signature-mode-choice", "active");
            assertThat(page.locator("#es-id-workflow-step-panel-20").getAttribute("class"))
                    .doesNotContain("es-signature-mode-choice", "es-workflow-step-panel");
            List<?> designs = (List<?>) page.evaluate("() => ['#es-is-workflow-step-select-20', '#es-id-step-form-20 .es-signature-mode-choice.active'].map(selector => { const style = getComputedStyle(document.querySelector(selector)); return ['borderColor', 'borderRadius', 'backgroundColor', 'boxShadow'].map(property => style[property]); })");
            assertThat(designs.get(0)).isEqualTo(designs.get(1));
            String typeChoice = "#es-id-step-form-20 .es-signature-type-choices > .es-signature-mode-choice";
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(page.locator(typeChoice + " small").first()).isVisible();
            page.setViewportSize(390, 844);
            assertThat(page.locator(typeChoice + " small:visible").count()).isZero();
            assertThat(page.locator(typeChoice + " .es-signature-mode-title").first().boundingBox().y)
                    .isGreaterThan(page.locator(typeChoice + " .es-signature-mode-icon").first().boundingBox().y);
            page.setViewportSize(1280, 720);
            assertThat(page.evaluate("() => { const ids = Array.from(document.querySelectorAll('[id]'), element => element.id); return ids.length === new Set(ids).size; }")).isEqualTo(true);
            assertThat(page.locator("#es-is-workflow-step-select-20 form, #es-is-workflow-step-select-20 button").count()).isZero();
            page.locator("#es-is-workflow-step-delete-21").evaluate("button => button.addEventListener('click', event => event.preventDefault())");
            page.locator("#es-is-workflow-step-delete-21").click();
            assertThat(page.locator("#es-is-workflow-step-select-20").getAttribute("class")).contains("active");
            assertThat(page.locator("#es-id-step-form-20 button[type='submit']").count()).isEqualTo(1);
            assertThat(page.locator("#es-id-step-form-20 form").count()).isZero();
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(page.locator("#es-id-step-forced-signature-extraName-20")).isDisabled();
            assertThat(page.locator("#saveButton").getAttribute("class")).doesNotContain("es-form-dirty-indicator");
            page.locator("#es-id-step-description-20").fill("Updated step");
            assertThat(page.locator("#saveButton").getAttribute("class")).contains("es-form-dirty-indicator");
            page.locator("#es-id-step-description-20").fill("First step");
            assertThat(page.locator("#saveButton").getAttribute("class")).doesNotContain("es-form-dirty-indicator");
            page.locator("#es-id-step-participants-20").evaluate("table => table.dispatchEvent(new Event('change', {bubbles: true}))");
            assertThat(page.locator("#saveButton").getAttribute("class")).doesNotContain("es-form-dirty-indicator");
            page.locator("#es-id-step-description-20").fill("Updated step");
            page.locator("#es-id-step-forced-signature-enabled-20").check();
            page.locator("#es-id-step-forced-signature-extraName-20").check();
            page.locator("#es-id-step-forced-signature-text-20").fill("Required text");
            Map<?, ?> submitted = (Map<?, ?>) page.evaluate("() => Object.fromEntries(new FormData(document.getElementById('es-id-step-form-20')))");
            assertThat(submitted.get("description")).isEqualTo("Updated step");
            assertThat(submitted.get("forceSignatureParamsEnabled")).isEqualTo("true");
            assertThat(submitted.get("extraName")).isEqualTo("true");
            assertThat(submitted.get("extraText")).isEqualTo("Required text");
            page.locator("#es-id-step-forced-signature-enabled-20").uncheck();
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(page.locator("#es-id-step-forced-signature-text-20")).isDisabled();
            assertThat(page.evaluate("() => new FormData(document.getElementById('es-id-step-form-20')).has('extraText')")).isEqualTo(false);
            page.locator("#es-is-workflow-step-select-21").click();
            assertThat(page.locator("#es-is-workflow-step-select-21").getAttribute("class")).contains("active");
            assertThat(page.locator("#es-is-workflow-step-select-20").getAttribute("class")).doesNotContain("active");
            assertThat(page.locator("#es-id-workflow-step-panel-21").getAttribute("class")).doesNotContain("d-none");
            assertThat(page.locator("#es-id-workflow-step-panel-20").getAttribute("class")).contains("d-none");
            assertThat(page.locator("#saveButton").getAttribute("class")).doesNotContain("es-form-dirty-indicator");
            page.locator("#es-is-workflow-step-select-20").click();
            assertThat(page.locator("#saveButton").getAttribute("class")).contains("es-form-dirty-indicator");
            page.locator("#es-is-workflow-step-select-21").click();
            page.locator("#es-id-step-description-21").fill("Updated second step");
            page.locator("#es-id-step-form-21").evaluate("form => form.addEventListener('submit', event => { event.preventDefault(); window.submittedStep = form.id; })");
            page.locator("#saveButton").click();
            assertThat(page.evaluate("window.submittedStep")).isEqualTo("es-id-step-form-21");
            page.navigate("http://workflow.test/?saved#es-id-workflow-step-21");
            assertThat(page.locator("#es-id-workflow-step-21").count()).isZero();
            assertThat(((Number) page.evaluate("window.scrollY")).intValue()).isZero();
            initializeStepControls(page);
            assertThat(page.locator("#es-id-workflow-step-panel-21").getAttribute("class")).doesNotContain("d-none");
            assertThat(((Number) page.evaluate("window.scrollY")).intValue()).isZero();
            page.evaluate("window.location.hash = '#es-id-workflow-step-20'");
            page.waitForFunction("!document.getElementById('es-id-workflow-step-panel-20').classList.contains('d-none')");
        }
    }

    @Test
    void personalWorkflowUsesAdminNavigationWithSimplifiedPanelsAndInsertionPositions() throws IOException {
        String html = personalWorkflowHtml();
        try (Playwright playwright = Playwright.create();
             Browser browser = playwright.chromium().launch(new BrowserType.LaunchOptions().setHeadless(true))) {
            Page page = browser.newPage();
            page.route("http://workflow.test/**", route -> {
                String path = URI.create(route.request().url()).getPath();
                try {
                    String body = resourceBody(path, html);
                    String contentType = "text/html";
                    if (path.startsWith("/js/") || path.startsWith("/vendor/")) {
                        contentType = "text/javascript";
                    }
                    route.fulfill(new Route.FulfillOptions().setBody(body).setContentType(contentType));
                } catch (IOException e) {
                    throw new IllegalStateException(e);
                }
            });
            page.navigate("http://workflow.test/");
            page.addStyleTag(new Page.AddStyleTagOptions().setContent(new ClassPathResource(
                    "static/vendor/bootstrap/dist/css/bootstrap.min.css").getContentAsString(StandardCharsets.UTF_8)));
            page.addScriptTag(new Page.AddScriptTagOptions().setContent(new ClassPathResource(
                    "static/vendor/bootstrap/dist/js/bootstrap.bundle.min.js").getContentAsString(StandardCharsets.UTF_8)));
            page.evaluate("async () => { const {WorkflowUi} = await import('/js/modules/ui/workflows/WorkflowUi.js'); const ui = Object.create(WorkflowUi.prototype); document.getElementById('saveButton').removeAttribute('onclick'); ui.initDirtyIndicator(); ui.initForcedSignatureParams(); ui.initStepSelection(); ui.initStepInsertion(); ui.initStepDirtyIndicator(); ui.initPersonalWorkflowSave(); }");
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(
                    page.locator("#es-is-workflow-step-navigation-card")).isVisible();
            assertThat(page.locator("[id^='es-id-step-auto-sign-']").count()).isZero();
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(
                    page.locator("#es-id-step-forced-signature-extraName-20")).isDisabled();
            page.locator("#es-id-step-forced-signature-enabled-20").check();
            page.locator("#es-id-step-forced-signature-extraName-20").check();
            page.locator("#es-id-step-forced-signature-text-20").fill("Required text");
            assertThat(page.locator("#es-id-step-forced-signature-extraName-20").isChecked()).isTrue();
            assertThat(page.locator("#es-id-alert-user-workflow-steps-settings").count()).isZero();
            assertThat(page.locator("#es-id-workflow-step-panel-20 .es-signature-type-choices small").count()).isEqualTo(3);
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(
                    page.locator("#es-id-workflow-step-panel-20 .es-signature-type-choices small").first()).isVisible();
            page.locator("#es-is-workflow-step-select-21").click();
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(
                    page.locator("#es-id-workflow-step-panel-20")).isHidden();
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(
                    page.locator("#es-id-workflow-step-panel-21")).isVisible();
            assertThat(page.locator("#es-id-step-form-21").getAttribute("action"))
                    .isEqualTo("/user/workflows/update-step/10/1");
            assertThat(page.locator("#es-is-workflow-step-entry-21 form").getAttribute("action"))
                    .isEqualTo("/user/workflows/remove-step/10/1");
            for (Map.Entry<String, String> insertion : Map.of(
                    "#es-is-workflow-step-insert-start", "0",
                    "#es-is-workflow-step-insert-after-20", "1",
                    "#es-is-workflow-step-insert-after-21", "-1").entrySet()) {
                page.locator(insertion.getKey()).click();
                com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(
                        page.locator("#es-id-add-workflow-step-modal")).isVisible();
                assertThat(page.locator("#es-id-add-step-position").inputValue()).isEqualTo(insertion.getValue());
                com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(
                        page.locator("#es-id-add-step-description")).isVisible();
                assertThat(page.locator("#es-id-add-workflow-step-modal input[type='radio'][name='signType']").count()).isEqualTo(3);
                page.locator("#es-id-add-step-changeable").check();
                page.locator("#es-id-add-step-all-sign").check();
                assertThat(page.locator("#es-id-add-workflow-step-modal form").getAttribute("action"))
                        .isEqualTo("/user/workflows/add-step/10");
                page.locator("#es-id-add-workflow-step-modal [data-bs-dismiss='modal']").click();
                com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(
                        page.locator("#es-id-add-workflow-step-modal")).isHidden();
            }
            page.evaluate("window.location.hash = '#20'");
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(
                    page.locator("#es-id-workflow-step-panel-20")).isVisible();
        }
    }

    @Test
    void personalSaveSendsAllChangesOnceAndRedirectsOnlyAfterSuccess() throws IOException {
        try (Playwright playwright = Playwright.create();
             Browser browser = playwright.chromium().launch(new BrowserType.LaunchOptions().setHeadless(true))) {
            AtomicReference<Route> pending = new AtomicReference<>();
            AtomicInteger requests = new AtomicInteger();
            Page page = openPersonalWorkflowPage(browser, route -> { requests.incrementAndGet(); pending.set(route); });
            page.locator("#es-test-workflow-name").fill("Changed workflow");
            page.locator("#es-id-step-description-20").fill("Changed first");
            page.locator("#es-is-workflow-step-select-21").click();
            page.locator("#es-id-step-description-21").fill("Changed second");
            assertThat(page.locator("#saveButton").getAttribute("class")).contains("es-form-dirty-indicator");
            page.locator("#saveButton").click();
            page.waitForCondition(() -> pending.get() != null);
            page.evaluate("document.getElementById('saveButton').dispatchEvent(new Event('click')); ");
            assertThat(requests.get()).isEqualTo(1);
            assertThat(page.url()).isEqualTo("http://workflow.test/");
            assertThat(page.locator("#saveButton").isDisabled()).isTrue();
            assertThat(page.locator("#es-id-params").getAttribute("inert")).isNotNull();
            String payload = URLDecoder.decode(pending.get().request().postData(), StandardCharsets.UTF_8);
            assertThat(payload).contains("generalChanged=true", "name=Changed workflow", "steps[0].id=20",
                    "steps[0].description=Changed first", "steps[1].id=21", "steps[1].description=Changed second",
                    "selectedStepId=21", "viewers[0]=first@example.org", "viewers[1]=second@example.org")
                    .doesNotContain("_method", "autoSign", "certificatId");
            pending.get().fulfill(new Route.FulfillOptions().setContentType("text/html").setBody("")
                    .setHeaders(Map.of("HX-Redirect", "/user/workflows/10#es-id-workflow-step-21")));
            page.waitForURL("**/user/workflows/10#es-id-workflow-step-21");
            assertThat(requests.get()).isEqualTo(1);
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {200, 500})
    void failedPersonalSaveKeepsChangesAndCanBeRetried(int failureStatus) throws IOException {
        try (Playwright playwright = Playwright.create();
             Browser browser = playwright.chromium().launch(new BrowserType.LaunchOptions().setHeadless(true))) {
            AtomicInteger requests = new AtomicInteger();
            Page page = openPersonalWorkflowPage(browser, route -> {
                int attempt = requests.incrementAndGet();
                String payload = URLDecoder.decode(route.request().postData(), StandardCharsets.UTF_8);
                assertThat(payload).contains("steps[0].description=Unsaved step");
                if (failureStatus == 200) {
                    assertThat(payload).contains("generalChanged=true", "name=General preserved");
                } else {
                    assertThat(payload).contains("generalChanged=false");
                }
                Route.FulfillOptions response = new Route.FulfillOptions().setContentType("text/html").setBody("");
                if (attempt == 1) {
                    response.setStatus(failureStatus);
                    if (failureStatus == 200) {
                        response.setBody("<div id=\"es-workflow-save-feedback\" class=\"alert alert-danger\" role=\"alert\">"
                                + RgaaLotOneTestSupport.translatedMessage("workflow.save.error") + "</div>");
                    }
                } else {
                    response.setHeaders(Map.of("HX-Redirect", "/user/workflows/10#es-id-workflow-step-20"));
                }
                route.fulfill(response);
            });
            if (failureStatus == 200) {
                page.locator("#es-test-workflow-name").fill("General preserved");
            }
            page.locator("#es-id-step-description-20").fill("Unsaved step");
            page.locator("#saveButton").click();
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(
                    page.locator("#es-workflow-save-feedback")).isVisible();
            assertThat(page.url()).isEqualTo("http://workflow.test/");
            assertThat(page.locator("#es-id-step-description-20").inputValue()).isEqualTo("Unsaved step");
            if (failureStatus == 200) {
                assertThat(page.locator("#es-test-workflow-name").inputValue()).isEqualTo("General preserved");
            }
            assertThat(page.locator("#saveButton").getAttribute("class")).contains("es-form-dirty-indicator");
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(page.locator("#saveButton")).isEnabled();
            page.locator("#saveButton").click();
            page.waitForURL("**/user/workflows/10#es-id-workflow-step-20");
            assertThat(requests.get()).isEqualTo(2);
        }
    }

    @Test
    void personalSaveValidatesHiddenStepsAndLocalSaveAlsoIncludesGeneralChanges() throws IOException {
        try (Playwright playwright = Playwright.create();
             Browser browser = playwright.chromium().launch(new BrowserType.LaunchOptions().setHeadless(true))) {
            AtomicReference<String> payload = new AtomicReference<>();
            Page page = openPersonalWorkflowPage(browser, route -> {
                payload.set(URLDecoder.decode(route.request().postData(), StandardCharsets.UTF_8));
                route.fulfill(new Route.FulfillOptions().setContentType("text/html").setBody("")
                        .setHeaders(Map.of("HX-Redirect", "/user/workflows/10#es-id-workflow-step-20")));
            });
            page.locator("#es-test-workflow-name").fill("Changed general");
            page.locator("#es-id-step-description-20").evaluate("input => input.required = true");
            page.locator("#es-id-step-description-20").fill("");
            page.locator("#es-is-workflow-step-select-21").click();
            page.locator("#saveButton").click();
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(
                    page.locator("#es-id-workflow-step-panel-20")).isVisible();
            assertThat(payload.get()).isNull();
            page.locator("#es-id-step-description-20").fill("Fixed step");
            page.locator("#es-id-step-save-20").click();
            page.waitForURL("**/user/workflows/10#es-id-workflow-step-20");
            assertThat(payload.get()).contains("generalChanged=true", "name=Changed general", "steps[0].description=Fixed step");
        }
    }

    private Page openPersonalWorkflowPage(Browser browser, Consumer<Route> saveHandler) throws IOException {
        String html = personalWorkflowHtml();
        Page page = browser.newPage();
        page.route("http://workflow.test/**", route -> {
            String path = URI.create(route.request().url()).getPath();
            if (path.equals("/user/workflows/save/10")) {
                saveHandler.accept(route);
                return;
            }
            try {
                String contentType = "text/html";
                if (path.startsWith("/js/") || path.startsWith("/vendor/")) {
                    contentType = "text/javascript";
                }
                route.fulfill(new Route.FulfillOptions().setContentType(contentType).setBody(resourceBody(path, html)));
            } catch (IOException exception) {
                throw new IllegalStateException(exception);
            }
        });
        page.navigate("http://workflow.test/");
        page.addStyleTag(new Page.AddStyleTagOptions().setContent(new ClassPathResource(
                "static/vendor/bootstrap/dist/css/bootstrap.min.css").getContentAsString(StandardCharsets.UTF_8)));
        page.evaluate("async () => { const {WorkflowUi} = await import('/js/modules/ui/workflows/WorkflowUi.js'); const ui = Object.create(WorkflowUi.prototype); ui.initDirtyIndicator(); ui.initStepSelection(); ui.initForcedSignatureParams(); ui.initStepDirtyIndicator(); ui.initPersonalWorkflowSave(); }");
        return page;
    }

    private String personalWorkflowHtml() {
        return support.renderUserStepEditor() + """
                <form id="es-id-params" action="/user/workflows/10" data-es-save-url="/user/workflows/save/10">
                    <input type="hidden" name="_method" value="put">
                    <input id="es-test-workflow-name" name="name" value="Personal workflow">
                    <select name="viewers" multiple><option value="first@example.org" selected>First</option>
                        <option value="second@example.org" selected>Second</option></select>
                </form>
                """;
    }

    private String resourceBody(String path, String html) throws IOException {
        if (path.startsWith("/js/")) {
            return Files.readString(Path.of("src/main/resources/static" + path));
        }
        if (path.startsWith("/vendor/")) {
            return new ClassPathResource("static" + path).getContentAsString(StandardCharsets.UTF_8);
        }
        return html;
    }

    private void initializeStepControls(Page page) {
        page.evaluate("async () => { const {WorkflowUi} = await import('/js/modules/ui/workflows/WorkflowUi.js'); WorkflowUi.prototype.initForcedSignatureParams(); WorkflowUi.prototype.initStepSelection(); WorkflowUi.prototype.initStepDirtyIndicator(); }");
    }

}
