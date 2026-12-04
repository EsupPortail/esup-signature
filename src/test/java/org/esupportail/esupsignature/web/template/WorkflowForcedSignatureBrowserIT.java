package org.esupportail.esupsignature.web.template;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.Route;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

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
                    String body = path.startsWith("/js/")
                            ? Files.readString(Path.of("src/main/resources/static" + path)) : html;
                    route.fulfill(new Route.FulfillOptions().setBody(body)
                            .setContentType(path.startsWith("/js/") ? "text/javascript" : "text/html"));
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

    private void initializeStepControls(Page page) {
        page.evaluate("async () => { const {WorkflowUi} = await import('/js/modules/ui/workflows/WorkflowUi.js'); WorkflowUi.prototype.initForcedSignatureParams(); WorkflowUi.prototype.initStepSelection(); WorkflowUi.prototype.initStepDirtyIndicator(); }");
    }

}
