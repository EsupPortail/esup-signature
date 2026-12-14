package org.esupportail.esupsignature.web.template;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import org.esupportail.esupsignature.config.GlobalProperties;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.thymeleaf.context.Context;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;

class WizardModalScrollingBrowserIT {
    @ParameterizedTest
    @CsvSource({"320, 360", "1440, 900"})
    void swappedWizardContentScrollsWhileHeaderAndFooterStayVisible(int width, int height) throws Exception {
        Context context = new Context();
        context.setVariable("globalProperties", new GlobalProperties());
        String modals = ContentLayoutTestSupport.render(
                "<div th:replace=\"~{fragments/signrequests/new-modals :: new-modals}\"></div>", context);
        try (Playwright playwright = Playwright.create(); Browser browser = playwright.chromium().launch()) {
            Page page = browser.newPage(new Browser.NewPageOptions().setViewportSize(width, height));
            page.setContent("<button id=es-test-before>Avant</button>" + modals
                    + "<button id=es-test-after>Après</button>");
            page.addStyleTag(new Page.AddStyleTagOptions().setContent(resource(
                    "static/vendor/bootstrap/dist/css/bootstrap.min.css")));
            for (String stylesheet : new String[]{"style.css", "overrides.css", "animations.css"}) {
                page.addStyleTag(new Page.AddStyleTagOptions().setContent(resource("static/css/" + stylesheet)));
            }
            page.addScriptTag(new Page.AddScriptTagOptions().setContent(resource(
                    "static/vendor/bootstrap/dist/js/bootstrap.bundle.min.js")));
            for (Locator wizardModal : page.locator(".modal").all()) {
                String id = wizardModal.getAttribute("id");
                page.evaluate("""
                        async id => {
                            const modal = document.getElementById(id);
                            modal.querySelector('.modal-content').innerHTML =
                                '<div class="modal-header"><h2>Wizard</h2><button>Début</button></div>'
                                + '<div class="modal-body">' + '<p>Contenu du formulaire</p>'.repeat(100)
                                + '<input aria-label="Dernier champ"></div>'
                                + '<div class="modal-footer"><button data-bs-dismiss="modal">Fermer</button></div>';
                            const shown = new Promise(resolve => modal.addEventListener('shown.bs.modal', resolve, {once: true}));
                            bootstrap.Modal.getOrCreateInstance(modal).show();
                            await shown;
                        }
                        """, id);
                Locator modal = page.locator("#" + id);
                assertThat(modal).hasCSS("opacity", "1");
                assertThat(modal.locator(".modal-dialog")).hasCSS("transform", "none");
                assertThat(modal).isFocused();
                assertEquals(true, modal.locator(".modal-body").evaluate("""
                        body => body.scrollHeight > body.clientHeight && body.clientHeight > 0
                            && getComputedStyle(body).overflowY === 'auto'
                        """));
                assertEquals(true, modal.evaluate("modal => bootstrap.Modal.getInstance(modal)._config.focus"));
                assertEquals(true, modal.evaluate("modal => modal.querySelector('.modal-dialog-scrollable > .modal-content > .modal-body') !== null"));
                modal.locator(".modal-footer button").focus();
                page.keyboard().press("Tab");
                assertEquals(true, modal.evaluate("modal => modal.contains(document.activeElement)"));
                page.keyboard().press("Shift+Tab");
                assertEquals(true, modal.evaluate("modal => modal.contains(document.activeElement)"));
                modal.locator("input").focus();
                assertEquals(true, modal.locator(".modal-body").evaluate("body => body.scrollTop > 0"));
                assertThat(modal.locator(".modal-header")).isInViewport();
                assertThat(modal.locator(".modal-footer button")).isInViewport();
                modal.locator(".modal-footer button").click();
                assertThat(modal).isHidden();
            }
        }
    }

    private String resource(String path) throws Exception {
        try (InputStream inputStream = getClass().getClassLoader().getResourceAsStream(path)) {
            if (inputStream == null) throw new IllegalStateException(path);
            return new String(inputStream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
