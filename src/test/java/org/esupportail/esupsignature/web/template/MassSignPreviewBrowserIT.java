package org.esupportail.esupsignature.web.template;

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
                    assertEquals("ids=%5B%221%22%2C%223%22%5D&signWith=userCert", route.request().postData());
                    assertEquals("test-token", route.request().headers().get("x-csrf-token"));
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
        assertThat(page.locator("#es-id-mass-sign-preview-content input[type=checkbox]")).hasCount(0);
        if (!excluded) {
            assertThat(page.locator("#es-id-mass-sign-preview-request-1 .fi-rr-ban.text-secondary")).isVisible();
        }
        assertThat(page.locator("#es-id-mass-sign-preview-request-2 .fi-rr-cross-circle.text-danger")).isVisible();
        assertThat(page.locator("#es-id-mass-sign-preview-content")).not().containsText("Les cases sont verrouillées");
        assertThat(page.locator("#es-id-mass-sign-preview-request-2")).containsText("pas en cours de signature");
        if (excluded) {
            assertThat(page.locator("#es-id-mass-sign-preview-continue")).isDisabled();
            page.locator("#es-id-mass-sign-preview-cancel").click();
            assertThat(page.locator("#es-id-mass-sign-preview-modal")).not().isVisible();
            assertEquals(null, page.evaluate("window.launched"));
        } else {
            assertThat(page.locator("#es-id-mass-sign-preview-request-3 .fi-rr-check-circle.text-success")).isVisible();
            assertThat(page.locator("#es-id-mass-sign-preview-kept-title")).hasText("À signer (1)");
            assertThat(page.locator("#es-id-mass-sign-preview-request-3")).containsText("Prête à être signée");
            assertThat(page.locator("#es-id-mass-sign-preview-request-3 .fw-semibold")).hasText("Document 3.pdf");
            assertThat(page.locator("#es-id-mass-sign-preview-request-3")).not().containsText("Demande n°");
            page.evaluate("() => document.getElementById('es-id-mass-sign-preview-source').esPreviewShown");
            page.evaluate("() => document.fonts.ready");
            page.locator("#es-id-mass-sign-preview-continue").click();
            page.waitForFunction("window.launched !== undefined");
            assertEquals(List.of("3"), page.evaluate("window.launched"));
            assertThat(page.locator("#es-id-mass-sign-preview-modal")).not().isVisible();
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
        assertThat(page.locator("#es-id-mass-sign-preview-continue")).isInViewport();
        assertThat(page.locator("#es-id-mass-sign-preview-cancel")).isInViewport();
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
        page.locator("#es-id-mass-sign-preview-cancel").click();
        assertThat(page.locator("#es-id-mass-sign-preview-modal")).not().isVisible();
        assertEquals(null, page.evaluate("window.launched"));
        page.evaluate("() => ui.previewMassSign(['1', '3'])");
        assertThat(page.locator("#es-id-mass-sign-preview-continue")).isEnabled();
        assertEquals(2, previewRequests);
    }

    @Test
    void failedPreviewKeepsCancellationAvailableWithoutStartingSignature() {
        failPreview = true;
        page.navigate("http://signature.test/");
        page.waitForFunction("window.ui !== undefined");
        page.evaluate("() => ui.previewMassSign(['1', '3'])");
        assertThat(page.locator("#es-id-mass-sign-preview-content [role='status']")).containsText("La signature en masse a rencontré une erreur.");
        assertThat(page.locator("#es-id-mass-sign-preview-continue")).hasCount(0);
        assertEquals(null, page.evaluate("window.launched"));
        page.locator("#es-id-mass-sign-preview-content [data-bs-dismiss='modal']").click();
        assertThat(page.locator("#es-id-mass-sign-preview-modal")).not().isVisible();
    }

    private void openPreview() {
        page.navigate("http://signature.test/");
        page.waitForFunction("window.ui !== undefined");
        page.evaluate("() => ui.launchMassSign()");
        assertThat(page.locator("#es-id-mass-sign-preview-continue")).isVisible();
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
                + document.getElementById("es-id-mass-sign-preview-modal").outerHtml()
                + document.getElementById("es-id-mass-sign-preview-loading-template").outerHtml();
        return "<html><head><link rel='stylesheet' href='/vendor/bootstrap/dist/css/bootstrap.min.css'><link rel='stylesheet' href='/vendor/@flaticon/flaticon-uicons/css/regular/rounded.css'><meta name='_csrf_header' content='X-CSRF-TOKEN'><meta name='_csrf' content='test-token'></head><body>"
                + render(modal, null)
                + "<input id='es-id-test-mode' type='radio' name='certType' value='userCert' checked>"
                + "<input class='sign-requests-ids' type='checkbox' value='1' checked data-es-viewed='true'>"
                + "<input class='sign-requests-ids' type='checkbox' value='3' checked data-es-viewed='true'>"
                + "<script src='/vendor/bootstrap/dist/js/bootstrap.bundle.min.js'></script><script>"
                + new I18nController(messages(), new ObjectMapper()).messages(java.util.Locale.FRENCH).getBody()
                + "</script><script type='module'>import {ListSignBooksUi} from '/js/modules/ui/signbooks/ListSignBooksUi.js';"
                + "window.ui=Object.create(ListSignBooksUi.prototype);ui.certTypeInputs=[document.getElementById('es-id-test-mode')];"
                + "ui.massSign=async ids=>{window.launched=ids;};</script></body></html>";
    }

    private String preview() throws Exception {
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
        org.mockito.Mockito.when(signBookService.previewMassSign("user", "authenticated", "[1,3]", "userCert"))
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
                        .param("ids", "[1,3]").param("signWith", "userCert"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.view()
                        .name("user/signbooks/mass-sign-preview :: content"))
                .andReturn().getResponse().getContentAsString();
    }
}
