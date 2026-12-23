package org.esupportail.esupsignature.web.template;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.Route;
import com.microsoft.playwright.options.AriaRole;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.context.support.StaticApplicationContext;
import org.thymeleaf.spring6.expression.ThymeleafEvaluationContext;
import org.esupportail.esupsignature.service.security.PreAuthorizeService;
import org.thymeleaf.context.Context;
import org.thymeleaf.context.WebContext;
import org.thymeleaf.web.servlet.JakartaServletWebApplication;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletContext;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.esupportail.esupsignature.web.template.RgaaLotOneTestSupport.translatedMessage;
import static org.esupportail.esupsignature.web.template    .RgaaLotOneTestSupport.render;

class RgaaLotOneBrowserIT {
    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(ints = {1280, 1920})
    void adminPageNumberIsVerticallyCenteredInToolbar(int width) throws Exception {
        Context context = new Context(Locale.FRENCH, Map.of(
                "document", Map.of("contentType", "application/pdf"),
                "workflow", Map.of(), "form", Map.of("workflow", Map.of())));
        String toolbar = render("admin/forms/includes/tools", context, "#es-id-tools").body().html();
        try (Playwright playwright = Playwright.create(); Browser browser = playwright.chromium().launch()) {
            Page page = browser.newPage(new Browser.NewPageOptions().setViewportSize(width, 800));
            page.setContent("<body class='es-signrequest-page es-admin-form-signs-page'>" + toolbar + "</body>");
            page.addStyleTag(new Page.AddStyleTagOptions().setContent(
                    resource("static/vendor/bootstrap/dist/css/bootstrap.min.css")));
            for (String stylesheet : List.of("style.css", "overrides.css", "medias.css")) {
                page.addStyleTag(new Page.AddStyleTagOptions().setContent(resource("static/css/" + stylesheet)));
            }
            page.locator("#es-id-page-num").fill("1");
            page.locator("#es-id-page-count").evaluate("element => element.textContent = '2'");
            Locator insertion = page.locator("#es-id-add-spot-button");
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(insertion).hasClass(
                    java.util.regex.Pattern.compile(".*btn-primary.*"));
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(insertion).hasCSS("height", "40px");
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(insertion).hasCSS("font-size", "16px");
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(insertion.locator(".fi-rr-location-crosshairs")).hasCount(1);
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(insertion.locator("span"))
                    .hasText(translatedMessage("adminForm.addSignaturePosition"));
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(page.locator("#es-id-prev")).hasCSS("height", "30px");
            assertThat(((Number) page.locator("#es-id-page-num").evaluate("""
                    input => {
                        const field = input.getBoundingClientRect();
                        const previous = document.getElementById('es-id-prev').getBoundingClientRect();
                        return Math.abs(field.y + field.height / 2 - previous.y - previous.height / 2);
                    }
                    """)).doubleValue()).isLessThanOrEqualTo(1);
        }
    }

    @Test
    void newsModalSourceDisplaysItsMessageTitleAsTextAndFallsBackForUntitledMessages() {
        org.esupportail.esupsignature.entity.Message message = new org.esupportail.esupsignature.entity.Message();
        message.setId(42L);
        message.setTitle("Maintenance <planifiée>");
        message.setText("<p>Information</p>");
        Context context = new Context(Locale.FRENCH, Map.of("messageNews", List.of(message)));
        Document toast = render("fragments/widgets/message", context, "message");
        assertThat(toast.selectFirst("#es-id-news-message-title-42").text()).isEqualTo("Maintenance <planifiée>");
        assertThat(toast.select("#es-id-news-message-title-42 planifiée")).isEmpty();
        assertThat(toast.selectFirst("#es-id-news-message-content-42 p").text()).isEqualTo("Information");
        message.setTitle(null);
        assertThat(render("fragments/widgets/message", context, "message")
                .selectFirst("#es-id-news-message-title-42").text()).isEqualTo(translatedMessage("admin.messages.untitled"));
    }

    @Test
    void pdfWarningStaysInsideTheDetailsModalOnMobile() throws Exception {
        Context context = new Context(Locale.FRENCH, Map.of(
                "signRequestLight", Map.of("status", org.esupportail.esupsignature.entity.enums.SignRequestStatus.pending),
                "signRequestFull", Map.of("comments", List.of()),
                "showSignRequest", Map.of("pdfaCheck", "6.2", "logs", List.of(),
                        "currentUserAsSigned", false, "viewRight", false),
                "globalProperties", Map.of("disablePdfFontAlert", false)));
        String modal = render("user/signrequests/includes/modals/show-modals", context, "#es-id-details-modal")
                .selectFirst("#es-id-details-modal").outerHtml();
        try (Playwright playwright = Playwright.create(); Browser browser = playwright.chromium().launch()) {
            Page page = browser.newPage();
            page.setContent("""
                    <!doctype html><html lang=fr><body>
                    <div class="es-sign-buttons es-sign-buttons-expanded">
                        <button id="es-id-infos-btn" class="btn es-form-dirty-indicator">
                            <i class="fi fi-rr-info"></i><span class="es-sign-button-label">Informations</span>
                        </button>
                    </div>
                    """ + modal + "</body></html>");
            page.addStyleTag(new Page.AddStyleTagOptions().setContent(
                    resource("static/vendor/bootstrap/dist/css/bootstrap.min.css")));
            for (String stylesheet : List.of("style.css", "overrides.css", "medias.css")) {
                page.addStyleTag(new Page.AddStyleTagOptions().setContent(resource("static/css/" + stylesheet)));
            }
            assertThat(page.locator("#es-id-infos-btn").evaluate("""
                    button => {
                        const icon = button.querySelector('i');
                        const indicator = getComputedStyle(icon, '::after');
                        const dotTop = icon.getBoundingClientRect().top + parseFloat(indicator.top);
                        const dotCenter = dotTop + parseFloat(indicator.height) / 2;
                        const bounds = button.getBoundingClientRect();
                        return getComputedStyle(button, '::after').content === 'none'
                            && getComputedStyle(icon).position === 'relative'
                            && indicator.position === 'absolute' && indicator.content === '""'
                            && dotTop >= bounds.top && dotCenter < bounds.top + bounds.height / 2;
                    }
                    """)).isEqualTo(true);
            page.addScriptTag(new Page.AddScriptTagOptions().setContent(
                    resource("static/vendor/bootstrap/dist/js/bootstrap.bundle.min.js")));
            page.locator("#es-id-details-modal").evaluate("modal => bootstrap.Modal.getOrCreateInstance(modal).show()");
            Locator warning = page.locator("#es-id-warning-pdf-a");
            for (int width : new int[]{320, 390, 430, 575}) {
                page.setViewportSize(width, 680);
                com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(warning).isVisible();
                assertThat(warning.evaluate("""
                        warning => {
                            const body = warning.closest('.modal-body');
                            const bounds = body.getBoundingClientRect();
                            const card = warning.getBoundingClientRect();
                            return card.left >= bounds.left && card.right <= bounds.right
                                && card.top >= bounds.top && card.bottom <= bounds.bottom
                                && body.scrollWidth === body.clientWidth;
                        }
                        """)).as("PDF warning at " + width + " px").isEqualTo(true);
            }
        }
    }

    @Test
    void deleteDialogHasAnAccessibleTitleAndCanBeCancelledWithoutDeleting() throws Exception {
        Document document = render("fragments/signbooks/client-templates", "#es-id-signbook-delete-confirm-template");
        String title = document.selectFirst("template").attr("data-title");
        try (Playwright playwright = Playwright.create(); Browser browser = playwright.chromium().launch()) {
            Page page = browser.newPage();
            page.setViewportSize(320, 700);
            List<String> errors = new ArrayList<>();
            page.onPageError(errors::add);
            page.setContent(document.selectFirst("template").outerHtml()
                    + "<input id=es-test-selected type=checkbox name='ids[]' data-es-signbook-id=1 checked>"
                    + "<button id=es-test-delete>" + title + "</button>");
            page.addStyleTag(new Page.AddStyleTagOptions().setContent(
                    resource("static/vendor/bootstrap/dist/css/bootstrap.min.css")));
            page.addStyleTag(new Page.AddStyleTagOptions().setContent(resource("static/css/overrides.css")));
            page.addScriptTag(new Page.AddScriptTagOptions().setContent(
                    resource("static/vendor/bootstrap/dist/js/bootstrap.bundle.min.js")));
            page.addScriptTag(new Page.AddScriptTagOptions().setContent("""
                    window.esupMessage = key => ({
                        'common.action.close': 'Fermer',
                        'common.action.cancel': 'Annuler',
                        'common.action.confirm': 'Confirmer',
                        'common.action.delete': 'Supprimer'
                    })[key];
                    """ + resource("static/js/modules/ui/ModalUi.js")));
            String scripts = resource("static/js/modules/utils/DomTemplates.js").replace("export function", "function")
                    + resource("static/js/modules/ui/signbooks/ListSignBooksUi.js")
                    .replaceAll("(?m)^import .*\\R", "").replace("export class", "class");
            page.addScriptTag(new Page.AddScriptTagOptions().setContent(scripts + """
                    const ui = Object.create(ListSignBooksUi.prototype);
                    document.addEventListener('show.bs.modal', event => {
                        window.testDeleteTrigger = event.relatedTarget.id;
                    });
                    document.getElementById('es-test-delete').onclick = () => ui.deleteMultiple();
                    """));
            assertThat(page.evaluate("typeof window.$")).isEqualTo("undefined");
            assertThat(page.evaluate("typeof window.jQuery")).isEqualTo("undefined");
            page.locator("#es-test-delete").click();
            assertThat(errors).isEmpty();
            Locator dialog = page.getByRole(AriaRole.DIALOG);
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(dialog).hasAccessibleName(title);
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(dialog.locator(".bootbox-close-button"))
                    .hasAccessibleName("Fermer");
            assertThat(page.evaluate("() => window.testDeleteTrigger")).isEqualTo("es-test-delete");
            Locator cancel = dialog.locator(".bootbox-cancel.btn-outline-secondary");
            Locator delete = dialog.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Supprimer"));
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(delete).hasClass(java.util.regex.Pattern.compile("\\bbtn-danger\\b"));
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(dialog.locator(".bootbox-body .bootbox-title-icon .fi-rr-trash")).hasCount(1);
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(dialog.locator(".modal-header")).hasCount(0);
            RgaaLotOneTestSupport.assertDialogLayout(dialog);
            cancel.click();
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(dialog).hasCount(0);
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(page.locator("#es-test-selected")).isChecked();
        }
    }

    @Test
    void swappedSignBookDeleteModalFitsMobileAndRestoresFocus() throws Exception {
        Context context = new Context(Locale.FRENCH, Map.of(
                "signBook", Map.of("id", 42),
                "action", "/user/signbooks/42",
                "alertId", "es-id-alert-user-delete-signbook-confirm-42",
                "_csrf", Map.of("parameterName", "_csrf", "token", "fixture")));
        String fragment = render("user/signbooks/includes/delete-modal", context,
                ".es-signbook-delete-modal-template").selectFirst("template").outerHtml();
        String bootstrapJs = resource("static/vendor/bootstrap/dist/js/bootstrap.bundle.min.js");
        String bootstrapCss = resource("static/vendor/bootstrap/dist/css/bootstrap.min.css");
        String htmx = resource("static/vendor/htmx.org/dist/htmx.js");
        String overrides = resource("static/css/overrides.css");
        String listBootstrap = resource("static/js/modules/bootstrap/SignBooksListBootstrap.js");
        List<String> errors = new ArrayList<>();
        List<String> submissions = new ArrayList<>();
        try (Playwright playwright = Playwright.create(); Browser browser = playwright.chromium().launch()) {
            Page page = browser.newPage(new Browser.NewPageOptions().setViewportSize(320, 700));
            page.onPageError(errors::add);
            page.route("http://signbooks.test/**", route -> {
                String path = java.net.URI.create(route.request().url()).getPath();
                Route.FulfillOptions response = new Route.FulfillOptions();
                switch (path) {
                    case "/" -> response.setContentType("text/html").setHeaders(Map.of(
                            "Content-Security-Policy", "default-src 'self'; script-src 'self'; style-src 'self'; "
                                    + "img-src 'self' data:; form-action 'self'"))
                            .setBody("""
                                    <!doctype html><html lang="fr"><head>
                                    <meta name="viewport" content="width=device-width, initial-scale=1">
                                    <meta name="htmx-config" content='{"includeIndicatorCSS":false}'>
                                    <link rel="stylesheet" href="/bootstrap.css">
                                    <link rel="stylesheet" href="/overrides.css">
                                    <script src="/bootstrap.js" defer></script>
                                    <script src="/fixture.js" defer></script>
                                    <script src="/htmx.js" defer></script>
                                    <script type="module" src="/js/modules/bootstrap/SignBooksListBootstrap.js"></script>
                                    </head><body>
                                    <button hx-get="/rows" hx-target="#es-id-sign-request-table">Charger</button>
                                    <div id="es-id-sign-request-table"></div>
                                    <div id="es-id-signbook-delete-modals"></div>
                                    </body></html>
                                    """);
                    case "/rows" -> {
                        assertThat(route.request().headers()).containsEntry("hx-request", "true");
                        response.setContentType("text/html").setBody("""
                                <div class="dropdown">
                                    <button type="button" data-bs-toggle="dropdown">Actions</button>
                                    <div class="dropdown-menu">
                                        <button type="button" id="es-test-delete-signbook" class="dropdown-item"
                                                data-bs-toggle="modal" data-bs-target="#modal-warning-42">Supprimer</button>
                                    </div>
                                </div>
                                """ + fragment);
                    }
                    case "/fixture.js" -> response.setContentType("text/javascript").setBody("""
                            window.cspViolations = [];
                            document.addEventListener('securitypolicyviolation', event => {
                                window.cspViolations.push(event.effectiveDirective);
                            });
                            document.addEventListener('htmx:config:request', event => {
                                event.detail.ctx.listSignBooksUi = {};
                            });
                            """);
                    case "/js/modules/bootstrap/SignBooksListBootstrap.js" ->
                            response.setContentType("text/javascript").setBody(listBootstrap);
                    case "/js/modules/ui/signbooks/ListSignBooksUi.js" ->
                            response.setContentType("text/javascript").setBody("export class ListSignBooksUi {}");
                    case "/htmx.js" -> response.setContentType("text/javascript").setBody(htmx);
                    case "/bootstrap.js" -> response.setContentType("text/javascript").setBody(bootstrapJs);
                    case "/bootstrap.css" -> response.setContentType("text/css").setBody(bootstrapCss);
                    case "/overrides.css" -> response.setContentType("text/css").setBody(overrides);
                    case "/user/signbooks/42" -> {
                        submissions.add(route.request().method());
                        response.setStatus(204);
                    }
                    default -> response.setStatus(404);
                }
                route.fulfill(response);
            });
            page.navigate("http://signbooks.test/");
            page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Charger")).click();
            Locator dialog = page.locator("#es-id-signbook-delete-modals > #modal-warning-42");
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(dialog).hasCount(1);
            page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Actions")).click();
            Locator trigger = page.locator("#es-test-delete-signbook");
            trigger.click();
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(dialog).hasAccessibleName("Attention");
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(dialog).hasAttribute(
                    "aria-describedby", "es-id-alert-user-delete-signbook-confirm-42");
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(dialog.locator("#signBookDel42"))
                    .hasAttribute("action", "/user/signbooks/42");
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(dialog.locator("input[name='_csrf']"))
                    .hasValue("fixture");
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(dialog.locator(".modal-header")).hasCount(0);
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(dialog.locator(".es-dialog-heading .fi-rr-trash")).hasCount(1);
            RgaaLotOneTestSupport.assertDialogLayout(dialog);
            dialog.locator("#es-id-signbook-delete-cancel-42").click();
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(dialog).isHidden();
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(trigger).isFocused();
            assertThat(submissions).isEmpty();
            assertThat(errors).isEmpty();
            assertThat(page.evaluate("window.cspViolations")).isEqualTo(List.of());
        }
    }

    @ParameterizedTest
    @CsvSource({"false, 2, true", "true, 2, true", "false, 1, true", "true, 1, true",
            "false, 2, false", "true, 2, false", "false, 1, false", "true, 1, false"})
    void documentAndRequestDeleteActionsFitMobile(boolean deleted, int documentCount, boolean manager) throws Exception {
        String bootstrapJs = resource("static/vendor/bootstrap/dist/js/bootstrap.bundle.min.js");
        String bootstrapCss = resource("static/vendor/bootstrap/dist/css/bootstrap.min.css");
        String overrides = resource("static/css/overrides.css");
        Context context = new Context(Locale.FRENCH, Map.of(
                "authUserEppn", "fixture",
                "signRequestLight", Map.of("id", 42L, "deleted", deleted, "status",
                        org.esupportail.esupsignature.entity.enums.SignRequestStatus.pending),
                "signRequestFull", Map.of("nbSignRequests", documentCount),
                "showSignRequest", Map.of("signBookLight", Map.of("id", 21L))));
        try (StaticApplicationContext applicationContext = new StaticApplicationContext();
             Playwright playwright = Playwright.create(); Browser browser = playwright.chromium().launch()) {
            PreAuthorizeService authorization = org.mockito.Mockito.mock(PreAuthorizeService.class);
            org.mockito.Mockito.when(authorization.signRequestDelete(42L, "fixture")).thenReturn(true);
            org.mockito.Mockito.when(authorization.signRequestManager(42L, "fixture")).thenReturn(manager);
            org.mockito.Mockito.when(authorization.signBookDelete(21L, "fixture")).thenReturn(true);
            applicationContext.getBeanFactory().registerSingleton("preAuthorizeService", authorization);
            applicationContext.refresh();
            context.setVariable(ThymeleafEvaluationContext.THYMELEAF_EVALUATION_CONTEXT_CONTEXT_VARIABLE_NAME,
                    new ThymeleafEvaluationContext(applicationContext, null));
            String fragment = render("user/signrequests/includes/modals/show-modals", context,
                    ".modal-warning").selectFirst("#modal-warning-42").outerHtml();
            String mobileToggle = render("user/signrequests/includes/tools", "#es-id-sign-buttons-mobile-toggle")
                    .selectFirst("#es-id-sign-buttons-mobile-toggle").outerHtml();
            String sections = "user/signrequests/includes/show-sections";
            String deleteAction = render(sections, context, "#es-id-signrequest-delete-action")
                    .selectFirst("#es-id-trash-launch-button").outerHtml();
            org.jsoup.nodes.Element panel = org.jsoup.Jsoup.parse(resource("templates/" + sections + ".html"))
                    .selectFirst("#es-id-sign-buttons");
            panel.empty().attr("aria-label", "Actions").append(deleteAction);
            String styles = resource("static/css/style.css") + "\n" + resource("static/css/medias.css");
            Page page = browser.newPage(new Browser.NewPageOptions().setViewportSize(320, 700));
            page.addInitScript("""
                    window.cspViolations = [];
                    document.addEventListener('securitypolicyviolation',
                        event => window.cspViolations.push(event.effectiveDirective));
                    """);
            page.route("http://signrequest.test/**", route -> {
                String path = java.net.URI.create(route.request().url()).getPath();
                Route.FulfillOptions response = new Route.FulfillOptions();
                switch (path) {
                    case "/" -> response.setContentType("text/html; charset=UTF-8").setHeaders(Map.of(
                            "Content-Security-Policy", "default-src 'self'; script-src 'self'; style-src 'self'; "
                                    + "img-src 'self' data:; form-action 'self'"))
                            .setBody("""
                                    <!doctype html><html lang="fr"><head>
                                    <meta name="viewport" content="width=device-width, initial-scale=1">
                                    <link rel="stylesheet" href="/bootstrap.css">
                                    <link rel="stylesheet" href="/sign-actions.css">
                                    <link rel="stylesheet" href="/overrides.css">
                                    <script src="/bootstrap.js" defer></script>
                                    </head><body class="es-signrequest-page">
                                    <main id="es-id-workspace" class="d-flex flex-column">
                                    <div id="es-id-nav-tools-actions" class="d-flex">
                                    """ + mobileToggle + "</div></main>" + panel.outerHtml() + fragment + "</body></html>");
                    case "/bootstrap.js" -> response.setContentType("text/javascript").setBody(bootstrapJs);
                    case "/bootstrap.css" -> response.setContentType("text/css").setBody(bootstrapCss);
                    case "/overrides.css" -> response.setContentType("text/css").setBody(overrides);
                    case "/sign-actions.css" -> response.setContentType("text/css").setBody(styles);
                    default -> response.setStatus(404);
                }
                route.fulfill(response);
            });
            page.navigate("http://signrequest.test/");
            Locator trigger = page.locator("#es-id-sign-buttons #es-id-trash-launch-button");
            Locator toggle = page.locator("#es-id-nav-tools-actions > #es-id-sign-buttons-mobile-toggle:last-child");
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(trigger).isHidden();
            toggle.click();
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(trigger).isVisible();
            String actionLabel = "Mettre à la corbeille";
            if (deleted) {
                actionLabel = "Supprimer définitivement de la corbeille";
            }
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(trigger).hasAccessibleName(actionLabel);
            trigger.click();
            Locator dialog = page.locator("#modal-warning-42");
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(dialog).hasAccessibleName("Attention");
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(dialog.locator(".modal-header")).hasCount(0);
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(dialog.locator(".es-dialog-heading .fi-rr-trash")).hasCount(1);
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(dialog.locator("form")).hasCount(documentCount);
            Locator requestButton = dialog.locator("form[action='/user/signbooks/21'] button");
            Locator documentForm = dialog.locator("form[action='/user/signrequests/42']");
            if (documentCount == 1) {
                com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(requestButton).hasText(actionLabel);
                com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(documentForm).hasCount(0);
                com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(dialog.locator("#es-id-signrequest-delete-description"))
                        .containsText("Confirmez-vous");
            } else {
                String requestLabel = "Mettre toute la demande à la corbeille";
                if (deleted) {
                    requestLabel = "Supprimer définitivement toute la demande";
                }
                com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(requestButton).hasText(requestLabel);
                com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(documentForm.locator("button")).isVisible();
                Locator definitive = documentForm.locator("input[name='definitive']");
                if (deleted) {
                    com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(definitive).hasCount(0);
                } else {
                    com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(definitive).hasValue("true");
                }
            }
            RgaaLotOneTestSupport.assertDialogLayout(dialog);
            dialog.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Annuler")).click();
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(dialog).isHidden();
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(trigger).isFocused();
            page.keyboard().press("Escape");
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(trigger).isHidden();
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(toggle).isFocused();
            page.setViewportSize(576, 700);
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(toggle).isHidden();
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(trigger).isVisible();
            assertThat(page.evaluate("window.cspViolations")).isEqualTo(List.of());
            org.mockito.Mockito.when(authorization.signRequestDelete(42L, "fixture")).thenReturn(false);
            assertThat(render("user/signrequests/includes/modals/show-modals", context, ".modal-warning")
                    .select("#modal-warning-42")).isEmpty();
            assertThat(render(sections, context, "#es-id-signrequest-delete-action")
                    .select("#es-id-trash-launch-button")).isEmpty();
        }
    }

    @Test
    void styledActionModalsAlignTheirHeadersAfterHtmxSwapOnMobileAndDesktop() throws Exception {
        Map<String, String> actionsByTemplate = Map.of(
                "admin/certificats/list", "/admin/certificats",
                "admin/forms/fields", "/admin/forms/42/fields/42/delete",
                "admin/forms/list", "/admin/forms/42",
                "admin/forms/signs", "/admin/forms/remove-signRequestParams/42/42",
                "admin/messages", "/admin/messages/42",
                "admin/signrequests/show", "/admin/signbooks/42",
                "admin/tags/list", "/admin/tags/42",
                "admin/workflows/list", "/admin/workflows/42",
                "admin/ws-access-token/list", "/admin/ws-access-token/42",
                "user/users/shares/list", "/user/users/shares/del/42");
        Map<String, Object> row = Map.of("id", 42L, "index", 0, "title", "Test", "deleted", false);
        MockServletContext servletContext = new MockServletContext();
        WebContext context = new WebContext(JakartaServletWebApplication.buildApplication(servletContext)
                .buildExchange(new MockHttpServletRequest(servletContext), new MockHttpServletResponse()),
                Locale.FRENCH, Map.ofEntries(
                Map.entry("certificat", row), Map.entry("field", row), Map.entry("form", row),
                Map.entry("signRequestParams", row), Map.entry("message", row), Map.entry("tag", row),
                Map.entry("workflow", row), Map.entry("wsAccessToken", row), Map.entry("userShare", row),
                Map.entry("signRequestLight", row), Map.entry("signBookLight", row),
                Map.entry("workflowRow", row), Map.entry("formRow", row),
                Map.entry("workflowRole", "admin"), Map.entry("authUserEppn", "fixture"),
                Map.entry("user", Map.of("id", 42L, "firstname", "Camille", "name", "Martin")),
                Map.entry("isCurrent", true), Map.entry("isAutoSign", true),
                Map.entry("liveWorkflowStep", Map.of("id", 42L, "autoSignStatus", false)),
                Map.entry("signRequestFull", Map.of("manager", true, "updateAllowed", false)),
                Map.entry("showSignRequest", Map.of("signBookLight", row)),
                Map.entry("_csrf", Map.of("parameterName", "_csrf", "token", "fixture"))));
        try (StaticApplicationContext applicationContext = new StaticApplicationContext();
             Playwright playwright = Playwright.create(); Browser browser = playwright.chromium().launch()) {
            PreAuthorizeService authorization = org.mockito.Mockito.mock(PreAuthorizeService.class);
            org.mockito.Mockito.when(authorization.signRequestManager(42L, "fixture")).thenReturn(true);
            org.mockito.Mockito.when(authorization.signRequestDelete(42L, "fixture")).thenReturn(true);
            applicationContext.getBeanFactory().registerSingleton("preAuthorizeService", authorization);
            applicationContext.refresh();
            context.setVariable(ThymeleafEvaluationContext.THYMELEAF_EVALUATION_CONTEXT_CONTEXT_VARIABLE_NAME,
                    new ThymeleafEvaluationContext(applicationContext, null));

            Map<String, org.jsoup.nodes.Element> modals = new java.util.LinkedHashMap<>();
            actionsByTemplate.forEach((template, action) -> {
                org.jsoup.nodes.Element modal = render(template, context, ".modal-warning")
                        .selectFirst(".modal-warning[id^=modal-warning]");
                assertThat(modal).as(template).isNotNull();
                assertThat(modal.selectFirst("form").attr("action")).as(template).isEqualTo(action);
                modals.put(template, modal);
            });
            org.esupportail.esupsignature.entity.Message editableMessage = new org.esupportail.esupsignature.entity.Message();
            editableMessage.setId(42L);
            editableMessage.setTitle("Maintenance");
            editableMessage.setText("<p>Information</p>");
            editableMessage.setEndDate(new java.text.SimpleDateFormat("yyyy-MM-dd").parse("2030-12-15"));
            context.setVariable("message", editableMessage);
            org.jsoup.nodes.Element editMessageModal = render("admin/messages", context, ".es-message-edit-modal")
                    .selectFirst("#es-edit-message-42");
            assertThat(editMessageModal.selectFirst("form").attr("action")).isEqualTo("/admin/messages/42/update");
            assertThat(editMessageModal.selectFirst("textarea[name=text]").text()).isEqualTo("<p>Information</p>");
            assertThat(editMessageModal.selectFirst("input[name=endDate]").attr("value")).isEqualTo("2030-12-15");
            assertThat(editMessageModal.selectFirst("input[name=title]").attr("value")).isEqualTo("Maintenance");
            assertThat(editMessageModal.selectFirst("input[name=title]").hasAttr("required")).isTrue();
            Document titleCell = render("admin/messages", context, ".es-message-title");
            assertThat(titleCell.text()).isEqualTo("Maintenance");
            assertThat(titleCell.html()).doesNotContain("Information");
            editableMessage.setTitle(null);
            assertThat(render("admin/messages", context, ".es-message-title").text()).isEqualTo(translatedMessage("admin.messages.untitled"));
            org.jsoup.nodes.Element createMessageModal = render("admin/messages", context, "#es-id-new-message").selectFirst("#es-id-new-message");
            assertThat(createMessageModal.selectFirst("input[name=title]").id()).isEqualTo("es-new-message-title");
            assertThat(createMessageModal.selectFirst("input[name=title]").hasAttr("required")).isTrue();
            modals.put("delete-reports", render("user/reports/list", "#es-id-delete-all-modal")
                    .selectFirst("#es-id-delete-all-modal"));
            modals.put("remove-keystore", render("user/users/update", context, "#es-id-remove-keystore")
                    .selectFirst("#es-id-remove-keystore"));
            modals.put("anonymize-user", render("admin/users/list", context, ".modal-warning")
                    .selectFirst("#modal-delete-42"));
            modals.put("renew-token", render("admin/ws-access-token/list", context, ".modal-warning")
                    .selectFirst("#modal-renew-42"));
            modals.put("reset-automatic-signature", render("user/signrequests/cards/stepscard", context, ".modal-warning")
                    .selectFirst("#es-id-reset-auto-sign-42"));
            modals.put("print-copy", render("user/signrequests/includes/modals/show-modals", context, "#es-print-copy-modal")
                    .selectFirst("#es-print-copy-modal"));
            assertThat(modals.get("delete-reports").selectFirst("form").attr("action")).isEqualTo("/user/reports/all/");
            assertThat(modals.get("remove-keystore").selectFirst("form").attr("action")).isEqualTo("/user/users/remove-keystore");
            assertThat(modals.get("anonymize-user").selectFirst("form").attr("action")).isEqualTo("/admin/users/anonymize/42");
            assertThat(modals.get("anonymize-user").selectFirst("form").attr("data-confirm-message")).isNotBlank();
            assertThat(modals.get("anonymize-user").selectFirst("input#force").attr("name")).isEqualTo("force");
            assertThat(modals.get("renew-token").selectFirst("form").attr("action")).isEqualTo("/admin/ws-access-token/renew/42");
            assertThat(modals.get("reset-automatic-signature").selectFirst("form").attr("action")).isEqualTo("/user/signbooks/42/auto-sign/42/reset");
            assertThat(modals.get("print-copy").selectFirst("#es-print-copy-download").attr("href"))
                    .isEqualTo("/ws-secure/global/print-with-code/42");
            Map<String, String> fragments = new java.util.LinkedHashMap<>();
            modals.forEach((name, modal) -> fragments.put(name, """
                    <button id="es-test-delete" type="button" data-bs-toggle="modal"
                            data-bs-target="#%s">Ouvrir</button>
                    """.formatted(modal.id()) + modal.outerHtml()));

            Map<String, String> assets = Map.of(
                    "/bootstrap.js", resource("static/vendor/bootstrap/dist/js/bootstrap.bundle.min.js"),
                    "/bootstrap.css", resource("static/vendor/bootstrap/dist/css/bootstrap.min.css"),
                    "/htmx.js", resource("static/vendor/htmx.org/dist/htmx.js"),
                    "/overrides.css", resource("static/css/overrides.css"));
            Page page = browser.newPage(new Browser.NewPageOptions().setViewportSize(320, 700));
            page.addInitScript("""
                    window.cspViolations = [];
                    document.addEventListener('securitypolicyviolation',
                        event => window.cspViolations.push(event.effectiveDirective));
                    """);
            List<String> errors = new ArrayList<>();
            page.onPageError(errors::add);
            page.route("http://delete-modals.test/**", route -> {
                java.net.URI url = java.net.URI.create(route.request().url());
                String path = url.getPath();
                Route.FulfillOptions response = new Route.FulfillOptions();
                if (path.equals("/")) {
                    response.setContentType("text/html; charset=UTF-8").setHeaders(Map.of(
                            "Content-Security-Policy", "default-src 'self'; script-src 'self'; style-src 'self'; "
                                    + "img-src 'self' data:; form-action 'self'"))
                            .setBody("""
                                    <!doctype html><html lang="fr"><head>
                                    <meta name="viewport" content="width=device-width, initial-scale=1">
                                    <meta name="htmx-config" content='{"includeIndicatorCSS":false}'>
                                    <link rel="stylesheet" href="/bootstrap.css">
                                    <link rel="stylesheet" href="/overrides.css">
                                    <script src="/bootstrap.js" defer></script>
                                    <script src="/htmx.js" defer></script>
                                    </head><body>
                                    <button hx-get="/fragment?template=%s" hx-target="#es-test-result">Charger</button>
                                    <div id="es-test-result"></div>
                                    </body></html>
                                    """.formatted(url.getQuery().substring("template=".length())));
                } else if (path.equals("/fragment")) {
                    assertThat(route.request().headers()).containsEntry("hx-request", "true");
                    response.setContentType("text/html; charset=UTF-8")
                            .setBody(fragments.get(url.getQuery().substring("template=".length())));
                } else {
                    String contentType = "text/javascript";
                    if (path.endsWith(".css")) {
                        contentType = "text/css";
                    }
                    response.setContentType(contentType).setBody(assets.get(path));
                }
                route.fulfill(response);
            });

            for (int width : new int[]{320, 1440}) {
                page.setViewportSize(width, 700);
                for (String template : fragments.keySet()) {
                    page.navigate("http://delete-modals.test/?template=" + template);
                    page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Charger")).click();
                    Locator trigger = page.locator("#es-test-delete");
                    trigger.click();
                    Locator dialog = page.getByRole(AriaRole.DIALOG);
                    com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(dialog).hasAccessibleName(modals.get(template).selectFirst(".bootbox-title").text());
                    com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(dialog.locator(".modal-header")).hasCount(0);
                    com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(dialog.locator(".es-dialog-heading .fi")).hasCount(1);
                    RgaaLotOneTestSupport.assertDialogLayout(dialog);
                    Locator dismiss = dialog.locator(".modal-footer [data-bs-dismiss='modal']");
                    if (template.equals("print-copy")) {
                        dismiss = dialog.locator(".btn-close");
                    }
                    dismiss.click();
                    com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(dialog).hasCount(0);
                    com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(trigger).isFocused();
                    assertThat(page.evaluate("window.cspViolations")).as(template).isEqualTo(List.of());
                }
            }
            assertThat(errors).isEmpty();
        }
    }

    private String resource(String path) throws Exception {
        try (InputStream input = getClass().getClassLoader().getResourceAsStream(path)) {
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
