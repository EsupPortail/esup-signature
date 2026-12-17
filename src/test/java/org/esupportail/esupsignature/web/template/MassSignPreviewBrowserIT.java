package org.esupportail.esupsignature.web.template;

import org.esupportail.esupsignature.service.I18nMessageService;
import com.microsoft.playwright.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.esupportail.esupsignature.dto.page.user.signbook.MassSignPreviewDto;
import org.esupportail.esupsignature.entity.enums.ReportStatus;
import org.esupportail.esupsignature.playwright.PlaywrightTestSupport;
import org.esupportail.esupsignature.web.controller.I18nController;
import org.jsoup.Jsoup;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.core.io.ClassPathResource;
import org.thymeleaf.context.Context;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templateresolver.StringTemplateResolver;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;

class MassSignPreviewBrowserIT {
    private static Playwright playwright;
    private static Browser browser;
    private Page page;
    private final List<String> errors = new ArrayList<>();
    private boolean allExcluded;
    private boolean failPreview;
    private ReportStatus failure = ReportStatus.badStatus;
    private List<String> keptFileNames = List.of("Document 3.pdf");
    private int previewRequests;
    private boolean holdPreview;
    private Route pendingPreview;
    private final List<String> previewModes = new ArrayList<>();

    @BeforeAll
    static void startBrowser() {
        playwright = Playwright.create();
        browser = playwright.chromium().launch(new BrowserType.LaunchOptions().setHeadless(true));
    }
    @AfterAll
    static void closeBrowser() {
        browser.close();
        playwright.close();
    }
    @BeforeEach
    void setup() {
        page = browser.newPage();
        page.onPageError(errors::add);
        page.route("http://signature.test/**", route -> {
            String path = java.net.URI.create(route.request().url()).getPath();
            try {
                if (path.equals("/")) {
                    route.fulfill(new Route.FulfillOptions().setContentType("text/html; charset=UTF-8").setBody(fixture()));
                } else if (path.equals("/user/signbooks/mass-sign-preview")) {
                    previewRequests++;
                    assertEquals("POST", route.request().method());
                    org.assertj.core.api.Assertions.assertThat(route.request().postData()).startsWith("ids=%5B%221%22%2C%223%22%5D&signWith=");
                    previewModes.add(route.request().postData().split("signWith=", -1)[1]);
                    assertEquals("test-token", route.request().headers().get("x-csrf-token"));
                    if (holdPreview) {
                        pendingPreview = route;
                        return;
                    }
                    if (failPreview) route.abort();
                    else route.fulfill(new Route.FulfillOptions().setContentType("text/html; charset=UTF-8").setBody(preview()));
                } else {
                    String resource = "static" + path;
                    if (path.startsWith("/vendor/")) resource = PlaywrightTestSupport.vendorResource(path);
                    ClassPathResource classPathResource = new ClassPathResource(resource);
                    if (!classPathResource.exists()) {
                        route.fulfill(new Route.FulfillOptions().setStatus(404));
                    } else {
                        String contentType = "text/javascript";
                        if (path.endsWith(".css")) {
                            contentType = "text/css";
                        }
                        if (path.endsWith(".woff2")) {
                            contentType = "font/woff2";
                        }
                        route.fulfill(new Route.FulfillOptions().setContentType(contentType)
                                .setBodyBytes(classPathResource.getContentAsByteArray()));
                    }
                }
            } catch (Exception exception) {
                throw new RuntimeException(exception);
            }
        });
    }
    @AfterEach
    void closePage() {
        page.close();
        org.assertj.core.api.Assertions.assertThat(errors).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void distinguishesExcludedAndReadyRequestsAndSignsOnlyKeptBooks(boolean excluded) {
        allExcluded = excluded;
        openPreview();
        assertThat(page.locator("#es-id-signature-panel-host")).not().containsText("Seules les demandes de la section");
        assertThat(page.locator("#es-id-signature-panel-host")).not().containsText("Un parapheur est écarté en entier");
        assertThat(page.locator("#es-id-mass-sign-preview-content input[type=checkbox]")).hasCount(0);
        if (!excluded) {
            assertThat(page.locator("#es-id-mass-sign-preview-request-1 .fi-rr-ban.text-secondary")).isVisible();
        }
        assertThat(page.locator("#es-id-mass-sign-preview-request-2 .fi-rr-cross-circle.text-danger")).isVisible();
        assertThat(page.locator("#es-id-mass-sign-preview-content")).not().containsText("Les cases sont verrouillées");
        assertThat(page.locator("#es-id-mass-sign-preview-request-2")).containsText("pas en cours de signature");
        assertThat(page.locator("#es-id-bulk-signature-footer #es-id-mass-sign-preview-legend")).isVisible();
        assertThat(page.locator("#es-id-bulk-signature-footer #es-id-mass-sign-preview-excluded-title")).containsText("Parapheurs écartés");
        assertThat(page.locator("#es-id-mass-sign-preview-content #es-id-mass-sign-preview-kept-title")).hasCount(0);
        if (excluded) {
            assertThat(page.locator("#es-id-check-validate-sign-button-end")).isDisabled();
            page.locator("#es-id-mass-sign-cancel").click();
            assertThat(page.locator("#es-id-signature-panel-host")).not().isVisible();
            assertEquals(null, page.evaluate("window.launched"));
        } else {
            assertThat(page.locator("#es-id-mass-sign-preview-request-3 .fi-rr-check-circle.text-success")).isVisible();
            assertThat(page.locator("#es-id-mass-sign-preview-kept-title")).hasText("À signer (1)");
            assertThat(page.locator("#es-id-mass-sign-preview-request-3")).containsText("Prête à être signée");
            assertThat(page.locator("#es-id-mass-sign-preview-request-3 .fw-semibold")).hasText("Document 3.pdf");
            assertThat(page.locator("#es-id-mass-sign-preview-request-3")).not().containsText("Demande n°");
            page.evaluate("() => document.getElementById('es-id-mass-sign-preview-source').esPreviewShown");
            page.evaluate("() => document.fonts.ready");
            page.locator("#es-id-check-validate-sign-button-end").click();
            page.waitForFunction("window.launched !== undefined");
            assertEquals(List.of("3"), page.evaluate("window.launched"));
            assertThat(page.locator("#es-id-signature-panel-host")).not().isVisible();
        }
        assertEquals(1, previewRequests);
    }

    @Test
    void displaysAllRealFileNamesAndEscapesSpecialCharacters() {
        keptFileNames = List.of("Contrat signé.PDF", "Annexe <validée> & détails.docx");
        openPreview();
        assertEquals(keptFileNames, page.locator("#es-id-mass-sign-preview-request-3 .fw-semibold").allTextContents());
        assertThat(page.locator("#es-id-mass-sign-preview-request-3 validée")).hasCount(0);
    }

    @Test
    void remainsReadableOnMobileWithActionsVisible() {
        page.setViewportSize(390, 844);
        openPreview();
        page.evaluate("() => document.getElementById('es-id-mass-sign-preview-source').esPreviewShown");
        assertThat(page.locator("#es-id-check-validate-sign-button-end")).isInViewport();
        assertThat(page.locator("#es-id-mass-sign-cancel")).isInViewport();
        org.assertj.core.api.Assertions.assertThat((Boolean) page.evaluate(
                "() => document.getElementById('es-id-mass-sign-preview-body').scrollWidth <= document.getElementById('es-id-mass-sign-preview-body').clientWidth")).isTrue();
    }

    @Test
    void displaysStandaloneReasonInBoldWithoutReportHeading() {
        failure = ReportStatus.userNotInCurrentStep;
        openPreview();
        assertThat(page.locator("#es-id-mass-sign-preview-request-2")).containsText("Motif :");
        assertThat(page.locator("#es-id-mass-sign-preview-request-2 strong"))
                .hasText("Vous n’êtes pas l’un des signataires de l’étape");
        assertThat(page.locator("#es-id-mass-sign-preview-request-2"))
                .not().containsText("Signatures non effectuées");
    }

    @Test
    void cancellationDoesNotSignAndPreviewCanBeOpenedAgain() {
        openPreview();
        page.locator("#es-id-mass-sign-cancel").click();
        assertThat(page.locator("#es-id-signature-panel-host")).not().isVisible();
        assertEquals(null, page.evaluate("window.launched"));
        page.evaluate("() => ui.openMassSign(['1', '3'])");
        assertThat(page.locator("#es-id-check-validate-sign-button-end")).isEnabled();
        assertEquals(2, previewRequests);
    }

    @Test
    void failedPreviewKeepsCancellationAvailableWithoutStartingSignature() {
        failPreview = true;
        page.navigate("http://signature.test/");
        page.waitForFunction("window.ui !== undefined");
        page.evaluate("() => ui.openMassSign(['1', '3'])");
        assertThat(page.locator("#es-id-mass-sign-preview-loading")).containsText("La signature en masse a rencontré une erreur.");
        assertThat(page.locator("#es-id-check-validate-sign-button-end")).isDisabled();
        assertEquals(null, page.evaluate("window.launched"));
        page.locator("#es-id-mass-sign-cancel").click();
        assertThat(page.locator("#es-id-signature-panel-host")).not().isVisible();
    }

    @Test
    void changingModeRefreshesPreviewWithoutClosingThePanelAndWaitsForTheResponse() throws Exception {
        openPreview();
        page.evaluate("() => {window.modalHides=0;document.getElementById('es-id-signature-panel-host').addEventListener('hide.bs.modal',()=>window.modalHides++);}");
        holdPreview = true;
        allExcluded = true;
        page.evaluate("() => {"
                + "const userMode=document.getElementById('es-id-test-mode');"
                + "const otherMode=document.getElementById('es-id-test-other-mode');"
                + "otherMode.checked=true;otherMode.dispatchEvent(new Event('change',{bubbles:true}));"
                + "userMode.checked=true;userMode.dispatchEvent(new Event('change',{bubbles:true}));"
                + "otherMode.checked=true;otherMode.dispatchEvent(new Event('change',{bubbles:true}));"
                + "}");
        assertThat(page.locator("#es-id-check-validate-sign-button-end")).isDisabled();
        assertThat(page.locator("#es-id-mass-sign-preview-loading")).isVisible();
        assertThat(page.locator("#es-id-mass-sign-preview-content")).hasAttribute("aria-busy", "true");
        assertThat(page.locator("#es-id-mass-sign-preview-content")).containsText("Prête à être signée");
        page.waitForCondition(() -> pendingPreview != null);
        assertEquals(List.of("userCert", "nexuCert"), previewModes);
        pendingPreview.fulfill(new Route.FulfillOptions().setContentType("text/html; charset=UTF-8").setBody(preview()));
        assertThat(page.locator("#es-id-mass-sign-preview-body")).isVisible();
        assertThat(page.locator("#es-id-check-validate-sign-button-end")).isDisabled();
        assertThat(page.locator("#es-id-signature-panel-host")).isVisible();
        assertEquals(0, page.evaluate("window.modalHides"));
        assertThat(page.locator(".modal-backdrop")).hasCount(1);
        holdPreview = false;
        allExcluded = false;
        page.locator("#es-id-test-mode").check();
        assertThat(page.locator("#es-id-check-validate-sign-button-end")).isEnabled();
        assertEquals(3, previewRequests);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void noSelectedModeDisplaysDocumentsWithUnknownStatus(boolean initiallySelected) {
        if (initiallySelected) {
            openPreview();
            page.evaluate("() => {document.getElementById('es-id-test-mode').checked=false;ui.checkAfterChangeSignType();}");
        } else {
            page.navigate("http://signature.test/");
            page.waitForFunction("window.ui !== undefined");
            page.evaluate("() => {document.getElementById('es-id-test-mode').checked=false;ui.beginMassSign();}");
        }
        assertThat(page.locator("#es-id-check-validate-sign-button-end")).isDisabled();
        assertThat(page.locator("#es-id-mass-sign-preview-pending")).containsText("Document 1.pdf");
        assertThat(page.locator("#es-id-mass-sign-preview-request-1 .fi-rr-interrogation")).isVisible();
        assertThat(page.locator("#es-id-mass-sign-preview-request-2 .text-danger")).hasCount(0);
        assertThat(page.locator("#es-id-mass-sign-preview-kept-title")).hasText("À signer (?)");
        int expectedRequests = 1;
        if (initiallySelected) {
            expectedRequests = 2;
        }
        assertEquals(expectedRequests, previewRequests);
        page.locator("#es-id-test-other-mode").check();
        assertThat(page.locator("#es-id-mass-sign-preview-kept-title")).hasText("À signer (1)");
        assertThat(page.locator("#es-id-check-validate-sign-button-end")).isEnabled();
    }

    @Test
    void requestDetailsKeepTheSameHeightAcrossReadyFailedAndUnknownStatuses() {
        openPreview();
        double readyHeight = page.locator("#es-id-mass-sign-preview-detail-3").boundingBox().height;
        double failedHeight = page.locator("#es-id-mass-sign-preview-detail-2").boundingBox().height;
        double excludedHeight = page.locator("#es-id-mass-sign-preview-detail-1").boundingBox().height;
        com.microsoft.playwright.options.BoundingBox readyRequest =
                page.locator("#es-id-mass-sign-preview-request-3").boundingBox();
        com.microsoft.playwright.options.BoundingBox readyIcon =
                page.locator("#es-id-mass-sign-preview-request-3 .fi-rr-check-circle").boundingBox();
        org.assertj.core.api.Assertions.assertThat(Math.abs(readyHeight - failedHeight)).isLessThan(1.0);
        org.assertj.core.api.Assertions.assertThat(Math.abs(readyHeight - excludedHeight)).isLessThan(1.0);

        page.evaluate("() => {document.getElementById('es-id-test-mode').checked=false;ui.checkAfterChangeSignType();}");
        assertThat(page.locator("#es-id-mass-sign-preview-request-3 .fi-rr-interrogation")).isVisible();
        double unknownHeight = page.locator("#es-id-mass-sign-preview-detail-3").boundingBox().height;
        com.microsoft.playwright.options.BoundingBox unknownRequest =
                page.locator("#es-id-mass-sign-preview-request-3").boundingBox();
        com.microsoft.playwright.options.BoundingBox unknownIcon =
                page.locator("#es-id-mass-sign-preview-request-3 .fi-rr-interrogation").boundingBox();
        org.assertj.core.api.Assertions.assertThat(Math.abs(readyHeight - unknownHeight)).isLessThan(1.0);
        org.assertj.core.api.Assertions.assertThat(Math.abs(readyIcon.x - unknownIcon.x)).isLessThan(1.0);
        org.assertj.core.api.Assertions.assertThat(Math.abs(
                (readyIcon.y - readyRequest.y) - (unknownIcon.y - unknownRequest.y))).isLessThan(1.0);
        org.assertj.core.api.Assertions.assertThat(Math.abs(readyIcon.width - unknownIcon.width)).isLessThan(1.0);
        org.assertj.core.api.Assertions.assertThat(Math.abs(readyIcon.height - unknownIcon.height)).isLessThan(1.0);
    }

    @Test
    void unreadWarningPrecedesTheSingleSignatureModal() {
        page.navigate("http://signature.test/");
        page.waitForFunction("window.ui !== undefined");
        page.evaluate("() => {document.querySelectorAll('.sign-requests-ids').forEach(input=>input.dataset.esViewed='false');ui.beginMassSign();}");
        assertThat(page.locator(".modal.bootbox-confirm")).containsText("Cette action est irrévocable");
        assertThat(page.locator("#es-id-signature-panel-host")).not().isVisible();
        assertEquals(0, previewRequests);
        page.locator(".modal.bootbox-confirm .btn-success").click();
        assertThat(page.locator("#es-id-mass-sign-preview-body")).isVisible();
        assertThat(page.locator(".modal.bootbox-confirm")).hasCount(0);
        assertThat(page.locator(".modal-backdrop")).hasCount(1);
    }

    @Test
    void previewSitsOnTheRightAndScrollsWithoutMovingTheActions() {
        keptFileNames = java.util.stream.IntStream.range(0, 100).mapToObj(index -> "Document " + index + ".pdf").toList();
        page.setViewportSize(1400, 900);
        openPreview();
        page.evaluate("() => document.getElementById('es-id-mass-sign-preview-source').esPreviewShown");
        com.microsoft.playwright.options.BoundingBox options = page.locator("#es-id-mass-sign-options").boundingBox();
        com.microsoft.playwright.options.BoundingBox preview = page.locator("#es-id-mass-sign-preview-dialog").boundingBox();
        org.assertj.core.api.Assertions.assertThat(preview.x).isGreaterThanOrEqualTo(options.x + options.width);
        org.assertj.core.api.Assertions.assertThat(Math.abs(preview.y - options.y)).isLessThan(2);
        org.assertj.core.api.Assertions.assertThat((Boolean) page.locator("#es-id-mass-sign-preview-dialog").evaluate(
                "element => element.scrollHeight > element.clientHeight && getComputedStyle(element).overflowY === 'auto'" )).isTrue();
        page.locator("#es-id-mass-sign-preview-dialog").evaluate("element => element.scrollTop = element.scrollHeight");
        org.assertj.core.api.Assertions.assertThat(((Number) page.locator("#es-id-mass-sign-preview-dialog").evaluate("element => element.scrollTop")).intValue()).isPositive();
        assertThat(page.locator("#es-id-check-validate-sign-button-end")).isInViewport();
        assertThat(page.locator("#es-id-test-mode")).isInViewport();
    }

    private void openPreview() {
        page.navigate("http://signature.test/");
        page.waitForFunction("window.ui !== undefined");
        page.evaluate("() => ui.beginMassSign()");
        assertThat(page.locator("#es-id-mass-sign-preview-body")).isVisible();
    }

    private ResourceBundleMessageSource messages() {
        ResourceBundleMessageSource messageSource = new ResourceBundleMessageSource();
        messageSource.setBasename("i18n/messages");
        messageSource.setDefaultEncoding("UTF-8");
        messageSource.setFallbackToSystemLocale(false);
        return messageSource;
    }

    private String render(String html, MassSignPreviewDto massSignPreviewDto) {
        SpringTemplateEngine springTemplateEngine = new SpringTemplateEngine();
        springTemplateEngine.setTemplateResolver(new StringTemplateResolver());
        springTemplateEngine.addDialect(new io.github.wimdeblauwe.htmx.spring.boot.thymeleaf.HtmxDialect(tools.jackson.databind.json.JsonMapper.builder().build()));
        springTemplateEngine.setTemplateEngineMessageSource(messages());
        Context context = new Context(java.util.Locale.FRENCH);
        context.setVariable("preview", massSignPreviewDto);
        return springTemplateEngine.process(html, context);
    }

    private String fixture() throws Exception {
        String list = new ClassPathResource("templates/user/signbooks/list.html").getContentAsString(StandardCharsets.UTF_8);
        org.jsoup.nodes.Document document = Jsoup.parse(list);
        String modal = document.getElementById("es-id-mass-sign-preview-source").outerHtml()
                + document.getElementById("es-id-mass-sign-preview-dialog").outerHtml()
                + document.getElementById("es-id-mass-sign-preview-loading-template").outerHtml()
                + Jsoup.parse(new ClassPathResource("templates/fragments/signbooks/client-templates.html").getContentAsString(StandardCharsets.UTF_8)).getElementById("es-id-signbook-unviewed-template").outerHtml();
        String cancelButton = Jsoup.parse(new ClassPathResource("templates/fragments/signatures/sign-validation-modal.html")
                .getContentAsString(StandardCharsets.UTF_8)).getElementById("es-id-mass-sign-cancel").outerHtml();
        return "<html><head><link rel='stylesheet' href='/css/style.css'><link rel='stylesheet' href='/vendor/bootstrap/dist/css/bootstrap.min.css'><link rel='stylesheet' href='/vendor/@flaticon/flaticon-uicons/css/regular/rounded.css'><meta name='_csrf_header' content='X-CSRF-TOKEN'><meta name='_csrf' content='test-token'></head><body>"
                + render(modal, null)
                + "<div id='es-id-signature-panel-host' class='modal fade' tabindex='-1'><div class='modal-dialog modal-lg modal-dialog-scrollable'><div class='modal-content'>"
                + "<div id='es-id-signature-panel-body' class='modal-body'><div id='es-id-select-type-div' data-choose-type-message='Choisissez un mode'>"
                + "<input id='es-id-test-mode' type='radio' name='certType' value='userCert' checked>"
                + "<input id='es-id-test-other-mode' type='radio' name='certType' value='nexuCert'></div></div>"
                + "<div id='es-id-bulk-signature-footer' class='modal-footer'><div id='es-id-mass-sign-preview-legend' class='d-flex flex-wrap align-items-center gap-3 me-auto small'></div>" + render(cancelButton, null) + "<button id='es-id-check-validate-sign-button-end'>Sign</button></div></div></div></div>"
                + "<input class='sign-requests-ids' type='checkbox' value='1' checked data-es-viewed='true'>"
                + "<input class='sign-requests-ids' type='checkbox' value='3' checked data-es-viewed='true'>"
                + "<script src='/vendor/bootstrap/dist/js/bootstrap.bundle.min.js'></script><script>"
                + new I18nController(new I18nMessageService(messages()), new ObjectMapper()).messages(java.util.Locale.FRENCH).getBody()
                + "</script><script src='/js/modules/ui/ModalUi.js'></script><script type='module'>import {ListSignBooksUi} from '/js/modules/ui/signbooks/ListSignBooksUi.js';"
                + "window.ui=Object.create(ListSignBooksUi.prototype);ui.certTypeInputs=Array.from(document.querySelectorAll('[name=certType]'));ui.certTypeInputs.forEach(input=>input.addEventListener('change',()=>ui.checkAfterChangeSignType()));document.getElementById('es-id-check-validate-sign-button-end').addEventListener('click',()=>ui.launchMassSign());"
                + "ui.massSign=async ids=>{window.launched=ids;};</script></body></html>";
    }

    private String preview() throws Exception {
        String signWith = previewModes.get(previewModes.size() - 1);
        MassSignPreviewDto massSignPreviewDto = new MassSignPreviewDto();
        for (long id : new long[]{7, 8}) {
            MassSignPreviewDto.SignBookDto signBookDto = new MassSignPreviewDto.SignBookDto();
            signBookDto.setId(id);
            signBookDto.setSubject("Book " + id);
            signBookDto.setValid(id == 8 && !allExcluded);
            long[] ids = new long[]{1, 2};
            if (id == 8) ids = new long[]{3};
            for (long requestId : ids) {
                MassSignPreviewDto.SignRequestDto signRequestDto = new MassSignPreviewDto.SignRequestDto();
                signRequestDto.setId(requestId);
                if (requestId == 3) {
                    signRequestDto.setFileNames(keptFileNames);
                } else {
                    signRequestDto.setFileNames(List.of("Document " + requestId + ".pdf"));
                }
                if (requestId == 2 || allExcluded) signRequestDto.setFailure(failure);
                signBookDto.getSignRequests().add(signRequestDto);
            }
            massSignPreviewDto.getSignBooks().add(signBookDto);
        }
        org.esupportail.esupsignature.service.SignBookService signBookService =
                org.mockito.Mockito.mock(org.esupportail.esupsignature.service.SignBookService.class);
        org.mockito.Mockito.when(signBookService.previewMassSign("user", "authenticated", "[1,3]", signWith))
                .thenReturn(massSignPreviewDto);
        org.esupportail.esupsignature.web.controller.user.SignBookController signBookController =
                new org.esupportail.esupsignature.web.controller.user.SignBookController(null, null, null, null, null,
                        signBookService, null, null, null, null, null, null, null, null);
        org.thymeleaf.templateresolver.ClassLoaderTemplateResolver classLoaderTemplateResolver =
                new org.thymeleaf.templateresolver.ClassLoaderTemplateResolver();
        classLoaderTemplateResolver.setPrefix("templates/");
        classLoaderTemplateResolver.setSuffix(".html");
        SpringTemplateEngine springTemplateEngine = new SpringTemplateEngine();
        springTemplateEngine.setTemplateResolver(classLoaderTemplateResolver);
        springTemplateEngine.setTemplateEngineMessageSource(messages());
        org.thymeleaf.spring6.view.ThymeleafViewResolver thymeleafViewResolver =
                new org.thymeleaf.spring6.view.ThymeleafViewResolver();
        thymeleafViewResolver.setTemplateEngine(springTemplateEngine);
        thymeleafViewResolver.setCharacterEncoding("UTF-8");
        org.springframework.test.web.servlet.MockMvc mockMvc =
                org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup(signBookController)
                        .setViewResolvers(thymeleafViewResolver).build();
        return mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .post("/user/signbooks/mass-sign-preview")
                        .flashAttr("userEppn", "user").flashAttr("authUserEppn", "authenticated")
                        .header("HX-Request", "true").header("Accept-Language", "fr")
                        .param("ids", "[1,3]").param("signWith", signWith))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.view()
                        .name("user/signbooks/mass-sign-preview :: content"))
                .andReturn().getResponse().getContentAsString();
    }
}
