package org.esupportail.esupsignature;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.microsoft.playwright.APIResponse;
import com.microsoft.playwright.Download;
import com.microsoft.playwright.options.FormData;
import com.microsoft.playwright.options.RequestOptions;
import eu.europa.esig.dss.diagnostic.SignatureWrapper;
import eu.europa.esig.dss.enumerations.SignatureLevel;
import eu.europa.esig.dss.validation.reports.Reports;
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter;
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;
import org.esupportail.esupsignature.config.sign.SignProperties;
import org.esupportail.esupsignature.entity.Document;
import org.esupportail.esupsignature.entity.SignBook;
import org.esupportail.esupsignature.entity.SignRequest;
import org.esupportail.esupsignature.entity.User;
import org.esupportail.esupsignature.repository.UserRepository;
import org.esupportail.esupsignature.service.DocumentService;
import org.esupportail.esupsignature.service.SignBookService;
import org.esupportail.esupsignature.service.SignRequestService;
import org.esupportail.esupsignature.service.UserService;
import org.esupportail.esupsignature.service.validation.DssSignatureValidationService;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.microsoft.playwright.Page;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.options.BoundingBox;
import org.esupportail.esupsignature.playwright.PlaywrightFailureTracker;
import org.esupportail.esupsignature.playwright.PlaywrightTestSupport;
import org.esupportail.esupsignature.playwright.AccessibilityAudit;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.SpringApplication;
import org.springframework.core.io.ClassPathResource;
import org.springframework.test.context.junit.jupiter.SpringExtension;

import javax.imageio.ImageIO;
import javax.security.auth.x500.X500Principal;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.security.Signature;
import java.security.cert.Certificate;
import java.security.cert.X509Certificate;
import java.util.Base64;
import java.util.Date;
import java.util.Map;
import java.util.zip.ZipFile;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.text.MessageFormat;
import java.util.Locale;
import java.util.ResourceBundle;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

@ExtendWith(SpringExtension.class)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
public class PlaywrightBrowserIT {

    private static com.microsoft.playwright.Playwright playwright;
    private static com.microsoft.playwright.Browser browser;
    private static ConfigurableApplicationContext applicationContext;

    @BeforeAll
    static void startBrowser() {
        playwright = com.microsoft.playwright.Playwright.create();
        browser = PlaywrightTestSupport.launchBrowser(playwright, BROWSER_WIDTH, BROWSER_HEIGHT);
        applicationContext = SpringApplication.run(
                EsupSignatureApplication.class,
                "--server.port=7070",
                "--spring.flyway.enabled=true",
                "--rgaa.review-directory=" + Path.of("target/rgaa-reviews-playwright").toAbsolutePath(),
                "--spring.config.location=file:" + resolveTestConfigLocation()
        );
    }

    @AfterAll
    static void closeBrowser() {
        try {
            if (browser != null) browser.close();
        } finally {
            try {
                if (playwright != null) playwright.close();
            } finally {
                if (applicationContext != null) applicationContext.close();
            }
        }
    }

    private static final String APP_URL = "http://localhost:7070";
    private static final String PRIMARY_USERNAME = "0";
    private static final String PRIMARY_DISPLAY_NAME = "Test User";
    private static final String PRIMARY_EMAIL = "0@example.org";
    private static final String SECONDARY_USERNAME = "testadmin";
    private static final String SECONDARY_DISPLAY_NAME = "Admin User";
    private static final String SECONDARY_EMAIL = "testadmin@example.org";
    private static final String DEFAULT_TEST_PASSWORD = "password";
    private static final Duration DEFAULT_TIMEOUT = Duration.ofSeconds(30);
    private static final int BROWSER_WIDTH = 1920;
    private static final int BROWSER_HEIGHT = 1080;

    @RegisterExtension
    final PlaywrightFailureTracker failureTracker = new PlaywrightFailureTracker();

    private PlaywrightTestSupport playwrightSupport;
    private Page page;

    @BeforeEach
    public void setUp(TestInfo testInfo) {
        playwrightSupport = new PlaywrightTestSupport(testInfo.getDisplayName(), BROWSER_WIDTH, BROWSER_HEIGHT, DEFAULT_TIMEOUT, browser);
        page = playwrightSupport.newSession("default").page();
        if (Boolean.getBoolean("rgaa.audit")) {
            page.context().addInitScript("window.localStorage.setItem('es-accessibility-contrast', 'true')");
        }
    }

    private static String resolveTestConfigLocation() {
        try {
            return new ClassPathResource("application-test.yml").getFile().getAbsolutePath();
        } catch (IOException e) {
            throw new IllegalStateException("Impossible de localiser application-test.yml pour les tests Playwright.", e);
        }
    }

    private void openUrl(Page currentPage, String url) {
        currentPage.navigate(url);
        waitForUiToSettle(currentPage);
    }

    private void waitForDocumentReady(Page currentPage) {
        currentPage.waitForFunction("() => document.readyState === 'complete'", null,
                new Page.WaitForFunctionOptions().setTimeout(60_000));
    }

    private void waitForToastBackdropToDisappear(Page currentPage) {
        currentPage.waitForFunction(
                "() => { const backdrop = document.getElementById('toast-backdrop'); return !backdrop || !backdrop.classList.contains('es-backdrop'); }"
        );
    }

    private void waitForUiToSettle(Page currentPage) {
        waitForDocumentReady(currentPage);
        waitForToastBackdropToDisappear(currentPage);
    }

    private void safeClick(Page currentPage, String selector) {
        waitForUiToSettle(currentPage);
        currentPage.locator(selector).first().click();
        waitForUiToSettle(currentPage);
    }

    private void waitForWizardResult(Page currentPage, String previousUrl) {
        currentPage.waitForFunction(
                "previousUrl => window.location.href !== previousUrl || !!document.getElementById('es-id-add-sign-button')",
                previousUrl
        );
        currentPage.waitForSelector("#es-id-content");
        currentPage.waitForSelector("#es-id-add-sign-button");
        waitForUiToSettle(currentPage);
    }

    private void waitForSignLaunchReady(Page currentPage) {
        assertEquals(1, currentPage.locator("#es-id-workspace").count());
        assertEquals(1, currentPage.locator("#es-id-workspace > #es-id-workspace-pdf").count());
        currentPage.waitForFunction(
                "() => ['es-id-signature-panel-submit', 'es-id-signature-panel-submit-bottom'].some(id => { const button = document.getElementById(id); return !!button && !button.disabled && button.offsetParent !== null; })"
        );
        assertEquals(List.of(), currentPage.evaluate("""
                () => {
                    const issues = [];
                    const seen = new Set();
                    document.querySelectorAll('#es-id-workspace-pdf [id]').forEach(element => {
                        if (seen.has(element.id)) issues.push(element.id);
                        seen.add(element.id);
                        if (element.closest('#es-id-pdf') && element.id.endsWith('_x')) {
                            issues.push(element.id);
                        }
                    });
                    document.querySelectorAll('#es-id-pdf .es-cross[id]').forEach(element => {
                        const match = element.id.match(/^es-id-cross_(\\d+)$/);
                        if (!match) {
                            issues.push(element.id);
                            return;
                        }
                        for (const prefix of ['es-id-canvas_', 'es-id-cross-tools_']) {
                            if (!document.getElementById(prefix + match[1])) issues.push(prefix + match[1]);
                        }
                    });
                    return issues;
                }
                """));
    }

    private void deleteAllCustomSignImages(Page currentPage) {
        String selector = "[id^='deleteSign_']";
        for (int attempt = 0; attempt < 20; attempt++) {
            int countBefore = currentPage.locator(selector).count();
            if (countBefore == 0) {
                return;
            }

            currentPage.locator(selector).first().evaluate("""
                    button => {
                        const item = button.closest('.carousel-item');
                        const carousel = item?.closest('.carousel');
                        if (carousel) bootstrap.Carousel.getOrCreateInstance(carousel).to([...carousel.querySelectorAll('.carousel-item')].indexOf(item));
                    }
                    """);
            safeClick(currentPage, selector);
            safeClick(currentPage, ".bootbox-accept");
            waitForUiToSettle(currentPage);
            currentPage.waitForFunction(
                    "previousCount => document.querySelectorAll(\"[id^='deleteSign_']\").length < previousCount",
                    countBefore
            );
        }

        Assertions.fail("Toutes les signatures personnalisées n'ont pas pu être supprimées.");
    }

    private boolean isAuthenticatedUiVisible(Page currentPage) {
        return currentPage.locator("#es-id-new-self-sign").count() > 0
                || currentPage.locator("#es-id-new-fast-sign").count() > 0
                || currentPage.locator("#es-id-user-toggle").count() > 0;
    }

    private void waitForAuthenticatedUi(Page currentPage) {
        currentPage.waitForFunction(
                "() => !!document.getElementById('es-id-new-self-sign') || !!document.getElementById('es-id-new-fast-sign') || !!document.getElementById('es-id-user-toggle')"
        );
        waitForUiToSettle(currentPage);
        assertEquals(1, currentPage.locator("#es-id-header > #es-id-navbar").count());
        assertEquals(0, currentPage.locator("#header, #navbar").count());
        assertThat(currentPage.locator("#es-id-navbar-user-display-name > #es-id-navbar-user-name")).hasCount(1);
    }

    private String getCurrentAuthenticatedDisplayName(Page currentPage) {
        if (currentPage.locator("#es-id-navbar-user-name").count() == 0) {
            return null;
        }
        String text = currentPage.textContent("#es-id-navbar-user-name");
        return text == null ? null : text.trim();
    }

    private void loginViaCasIfNeeded(Page currentPage, String username, String password, String expectedDisplayName) {
        if (isAuthenticatedUiVisible(currentPage) && (expectedDisplayName == null || expectedDisplayName.equals(getCurrentAuthenticatedDisplayName(currentPage)))) {
            return;
        }

        openUrl(currentPage, APP_URL + "/login/casentry");
        currentPage.waitForFunction(
                "() => window.location.href.includes('/cas/login') || !!document.getElementById('fm1') || !!document.getElementById('es-id-new-self-sign') || !!document.getElementById('es-id-user-toggle')"
        );

        if (isAuthenticatedUiVisible(currentPage)) {
            if (expectedDisplayName != null) {
                currentPage.waitForFunction(
                        "expectedDisplayName => { const label = document.getElementById('es-id-navbar-user-name'); return !!label && label.textContent && label.textContent.trim() === expectedDisplayName; }",
                        expectedDisplayName
                );
            }
            return;
        }

        currentPage.waitForSelector("#fm1");
        currentPage.fill("#username", username);
        currentPage.fill("#password", password);
        currentPage.waitForFunction("() => !!document.querySelector(\"input[name='execution']\")");
        safeClick(currentPage, "#submitBtn");
        waitForAuthenticatedUi(currentPage);
        if (expectedDisplayName != null) {
            currentPage.waitForFunction(
                    "expectedDisplayName => { const label = document.getElementById('es-id-navbar-user-name'); return !!label && label.textContent && label.textContent.trim() === expectedDisplayName; }",
                    expectedDisplayName
            );
        }
    }

    private void loginAs(Page currentPage, String username, String password, String expectedDisplayName) {
        openUrl(currentPage, APP_URL + "/user");
        loginViaCasIfNeeded(currentPage, username, password, expectedDisplayName);
    }

    private boolean isLogoutStateVisible(Page currentPage) {
        Object visible = currentPage.evaluate(
                "() => window.location.href.includes('/cas/logout') || " +
                        "window.location.href.includes('/logged-out') || " +
                        "document.body.innerText.includes('Vous êtes bien déconnecté') || " +
                        "!!document.getElementById('fm1') || " +
                        "window.location.href.includes('/cas/login')"
        );
        return Boolean.TRUE.equals(visible);
    }

    private void submitLogoutForm(Page currentPage, String selector) {
        currentPage.waitForSelector(selector);
        currentPage.evalOnSelector(selector,
                "button => { const form = button.closest('form'); if (form && typeof form.requestSubmit === 'function') { form.requestSubmit(); } else if (form) { form.submit(); } else { button.click(); } }");
    }

    private void logoutCurrentUser(Page currentPage) {
        if (!isAuthenticatedUiVisible(currentPage)) {
            return;
        }
        String currentUrl = currentPage.url();
        if (!currentPage.isVisible("#es-id-link-disconnect")) {
            safeClick(currentPage, "#es-id-user-toggle");
        }
        if (currentPage.locator("#es-id-link-disconnect").count() > 0) {
            submitLogoutForm(currentPage, "#es-id-link-disconnect");
        } else if (currentPage.locator("#link-disconnect2").count() > 0) {
            submitLogoutForm(currentPage, "#link-disconnect2");
        } else {
            Assertions.fail("Le bouton de déconnexion est introuvable.");
        }

        currentPage.waitForFunction(
                "currentUrl => window.location.href !== currentUrl || window.location.href.includes('/cas/logout') || window.location.href.includes('/logged-out') || document.body.innerText.includes('Vous êtes bien déconnecté') || !!document.getElementById('fm1') || window.location.href.includes('/cas/login')",
                currentUrl
        );

        if (!isLogoutStateVisible(currentPage)) {
            openUrl(currentPage, APP_URL + "/user");
            currentPage.waitForFunction(
                    "() => window.location.href.includes('/cas/logout') || window.location.href.includes('/logged-out') || document.body.innerText.includes('Vous êtes bien déconnecté') || !!document.getElementById('fm1') || window.location.href.includes('/cas/login') || (!document.getElementById('es-id-new-self-sign') && !document.getElementById('es-id-new-fast-sign') && !document.getElementById('es-id-user-toggle'))"
            );
        }

        currentPage.context().clearCookies();
        currentPage.evaluate("() => { window.localStorage.clear(); window.sessionStorage.clear(); }");
    }

    private void submitSignAndWaitForNavigation(Page currentPage) {
        double timeOrigin = ((Number) currentPage.evaluate("performance.timeOrigin")).doubleValue();
        com.microsoft.playwright.Response response = currentPage.waitForResponse(
                candidate -> URI.create(candidate.url()).getPath().startsWith("/ws-secure/global/sign/"),
                () -> safeClick(currentPage, "#es-id-signature-panel-submit:visible, #es-id-signature-panel-submit-bottom:visible"));
        Assertions.assertTrue(response.ok(), response::text);
        currentPage.waitForFunction("timeOrigin => performance.timeOrigin !== timeOrigin", timeOrigin);
        waitForUiToSettle(currentPage);
    }

    private void waitForUserParamsPage(Page currentPage) {
        currentPage.waitForFunction("() => window.location.href.includes('/user/users')");
        currentPage.waitForSelector("#es-id-user-params-form");
        currentPage.waitForSelector("#es-settings-save");
        currentPage.waitForFunction("() => !!document.getElementById('es-id-sign-image-base64')");
        currentPage.waitForFunction("() => !!document.getElementById('es-id-vanilla-upload') || !!document.getElementById('es-id-canvas')");
        waitForUiToSettle(currentPage);
    }

    private void selectUserInSlimSelect(Page currentPage, String selectId, String email) {
        currentPage.waitForSelector("#" + selectId);
        currentPage.waitForFunction(
                "selectId => { const select = document.getElementById(selectId); return !!(select && select.slim); }",
                selectId
        );

        String result = (String) currentPage.evaluate("""
                ([selectId, email]) => new Promise(resolve => {
                    const select = document.getElementById(selectId);
                    if (!select || !select.slim) {
                        resolve(`ERROR|SlimSelect introuvable pour ${selectId}`);
                        return;
                    }
                    fetch('/user/users/search-user?searchString=' + encodeURIComponent(email), { credentials: 'same-origin' })
                        .then(response => response.ok ? response.json() : Promise.reject(new Error('HTTP ' + response.status)))
                        .then(json => {
                            const options = (json || []).map(user => {
                                const mail = user.mail;
                                const displayName = user.displayName;
                                let text = mail;
                                if (displayName) {
                                    text = displayName !== mail ? `${displayName} (${mail})` : displayName;
                                }
                                return { text, value: mail };
                            });
                            const matchingOption = options.find(option => option.value === email);
                            if (!matchingOption) {
                                resolve(`ERROR|Utilisateur introuvable pour ${email}`);
                                return;
                            }
                            select.slim.setData(options);
                            select.slim.setSelected(email);
                            resolve('OK|' + select.slim.getSelected().join(','));
                        })
                        .catch(error => resolve('ERROR|' + (error && error.message ? error.message : String(error))));
                })
                """, List.of(selectId, email));

        if (result == null || !result.startsWith("OK|")) {
            Assertions.fail("La sélection du destinataire a échoué pour " + email + " : " + result);
        }

        currentPage.waitForFunction(
                "([selectId, email]) => { const select = document.getElementById(selectId); return !!(select && select.slim && select.slim.getSelected().includes(email)); }",
                List.of(selectId, email)
        );
        waitForUiToSettle(currentPage);
    }

    private File createTempSignatureImage() throws IOException {
        BufferedImage image = new BufferedImage(600, 300, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = image.createGraphics();
        graphics.setColor(Color.WHITE);
        graphics.fillRect(0, 0, 600, 300);
        graphics.setColor(Color.BLACK);
        graphics.setStroke(new BasicStroke(8f));
        graphics.drawLine(50, 220, 180, 120);
        graphics.drawLine(180, 120, 320, 210);
        graphics.drawLine(320, 210, 520, 80);
        graphics.dispose();

        File file = File.createTempFile("playwright-signature-", ".png");
        ImageIO.write(image, "png", file);
        file.deleteOnExit();
        return file;
    }

    private Path dummyPdfPath() throws IOException {
        return new ClassPathResource("/dummy.pdf").getFile().toPath();
    }

    private Path duplicateDummyPdfPath() throws IOException {
        Path duplicate = Files.createTempFile("esup-signature-second-document-", ".pdf");
        Files.copy(dummyPdfPath(), duplicate, StandardCopyOption.REPLACE_EXISTING);
        duplicate.toFile().deleteOnExit();
        return duplicate;
    }

    private void setMultipartFiles(Page currentPage, Path... files) {
        String fileInputSelector = "#es-filepond-browser-es-id-multipart-files";
        currentPage.setInputFiles(fileInputSelector, files);
        currentPage.waitForFunction(
                "expectedCount => document.getElementById('es-id-multipart-files').currentEntries.length === expectedCount",
                files.length
        );
    }

    private String extractCurrentSignRequestId(Page currentPage) {
        String currentUrl = currentPage.url();
        return currentUrl.substring(currentUrl.lastIndexOf('/') + 1);
    }

    private void assertPdfTextSelectable(Page currentPage) {
        currentPage.waitForSelector(".textLayer span");
        Locator textSpan = currentPage.locator(".textLayer span").first();
        BoundingBox box = textSpan.boundingBox();
        Assertions.assertNotNull(box, "La couche texte PDF doit être visible.");

        currentPage.evaluate("() => window.getSelection().removeAllRanges()");
        currentPage.mouse().move(box.x + 1, box.y + box.height / 2);
        currentPage.mouse().down();
        currentPage.mouse().move(
                box.x + box.width - 1,
                box.y + box.height / 2,
                new com.microsoft.playwright.Mouse.MoveOptions().setSteps(10)
        );
        currentPage.mouse().up();

        String selectedText = ((String) currentPage.evaluate("() => window.getSelection().toString()")).trim();
        Assertions.assertEquals(textSpan.textContent().trim(), selectedText,
                "Le texte du PDF doit pouvoir être sélectionné par glisser à la souris.");
        currentPage.evaluate("() => window.getSelection().removeAllRanges()");
    }

    @AfterEach
    public void tearDown() {
        try {
            if (playwrightSupport != null) {
                playwrightSupport.close(failureTracker.getFailure());
            }
        } finally {
            failureTracker.clearFailure();
        }
    }

    @Test
    @Order(1)
    public void esupSignatureTitle() {
        openUrl(page, APP_URL);
        ResourceBundle messages = ResourceBundle.getBundle("i18n.messages", Locale.ROOT);
        assertEquals(MessageFormat.format(messages.getString("page.title.format"),
                messages.getString("page.title.login"), messages.getString("application.title")), page.title());
    }

    @Test
    @EnabledIfSystemProperty(named = "rgaa.audit", matches = "true")
    @Order(99)
    public void accessibilitySkipLink() {
        for (int width : new int[]{1920, 390, 320}) {
            page.setViewportSize(width, 1080);
            for (String path : new String[]{"/", "/rgaa", "/rgaa/rapport", "/rgpd"}) {
                openUrl(page, APP_URL + path);
                assertSkipLinkWorks();
            }
        }
        loginAs(page, PRIMARY_USERNAME, DEFAULT_TEST_PASSWORD, PRIMARY_DISPLAY_NAME);
        for (int width : new int[]{1920, 390, 320}) {
            page.setViewportSize(width, 1080);
            openUrl(page, APP_URL + "/user/");
            page.waitForSelector("body:not(.home-loading)");
            assertSkipLinkWorks();
        }
    }

    private void assertSkipLinkWorks() {
        page.waitForSelector("main");
        page.locator("#es-id-navbar a[href]:visible").first().focus();
        page.keyboard().press("Shift+Tab");
        assertEquals("es-skip-link", page.evaluate("() => document.activeElement.id"));
        assertEquals(true, page.locator("#es-skip-link").evaluate("element => { const r = element.getBoundingClientRect(); const hit = document.elementFromPoint(r.left + r.width / 2, r.top + r.height / 2); return r.width > 1 && r.height > 1 && (hit === element || element.contains(hit)); }"),
                () -> (String) page.locator("#es-skip-link").evaluate("element => { const r = element.getBoundingClientRect(); const hit = document.elementFromPoint(r.left + r.width / 2, r.top + r.height / 2); const s = getComputedStyle(element); return JSON.stringify({path: location.pathname, width: innerWidth, rectangle: {x:r.x,y:r.y,width:r.width,height:r.height}, hit: hit?.id, position:s.position,zIndex:s.zIndex,clip:s.clip}); }"));
        page.keyboard().press("Enter");
        page.waitForFunction("() => document.activeElement.id === 'es-skip-target'");
        assertEquals(true, page.locator("#es-skip-target").evaluate("element => element.nextElementSibling.matches('main, [role=main]')"));
    }

    @Test
    @EnabledIfSystemProperty(named = "rgaa.audit", matches = "true")
    @Order(100)
    public void accessibilityAudit() throws IOException {
        AccessibilityAudit audit = new AccessibilityAudit(page);
        openUrl(page, APP_URL);
        page.waitForSelector("#es-footer-accessibility-link");
        assertEquals("/rgaa", page.getAttribute("#es-footer-accessibility-link", "href"));
        audit.scanDesktopAndMobile(page, "login", "main");

        openUrl(page, APP_URL + "/rgaa");
        audit.scanDesktopAndMobile(page, "rgaa", "#es-rgaa-main");
        page.locator("#es-rgaa-report-link").focus();
        page.keyboard().press("Enter");
        audit.scanDesktopAndMobile(page, "rgaa-details", "#es-rgaa-report-main");

        openUrl(page, APP_URL + "/rgpd");
        audit.scanDesktopAndMobile(page, "privacy", "main");
        page.setViewportSize(320, 844);
        com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(page.locator("#es-header-site-map-link")).isVisible();
        page.locator("#es-header-site-map-link").focus();
        page.keyboard().press("Enter");
        audit.scanDesktopAndMobile(page, "sitemap", "#es-site-map-main");
        assertEquals(7, page.locator("#es-site-map-navigation a").count());

        loginAs(page, PRIMARY_USERNAME, DEFAULT_TEST_PASSWORD, PRIMARY_DISPLAY_NAME);
        openUrl(page, APP_URL + "/user/");
        audit.scanDesktopAndMobile(page, "home", "#es-id-new-self-sign");
        page.locator("#es-id-mega-search").focus();
        audit.scanDesktopAndMobile(page, "home-search", "#es-id-mega-search-container");
        page.locator("#es-id-search-close").click();
        page.setViewportSize(390, 844);
        try {
            page.locator("#es-id-navbar [data-bs-toggle='offcanvas'][data-bs-target='#es-id-navbar-toggle']").focus();
            page.keyboard().press("Enter");
            audit.scan(page, "home-mobile-menu", "#es-id-navbar-toggle.show");
            page.locator("#es-id-navbar-toggle [data-bs-dismiss='offcanvas']").click();
            page.waitForFunction("() => !document.getElementById('es-id-navbar-toggle').classList.contains('show') && !document.getElementById('es-id-navbar-toggle').classList.contains('hiding')");
        } finally {
            page.setViewportSize(BROWSER_WIDTH, BROWSER_HEIGHT);
        }

        openUrl(page, APP_URL + "/user/users");
        waitForUserParamsPage(page);
        audit.scanDesktopAndMobile(page, "users-update", "#es-id-user-params-form");
        assertEquals(page.locator("#es-id-link-user-params").textContent().replace('\u00a0', ' ').trim(),
                page.locator("#es-id-link-user-params").getAttribute("aria-label"));
        assertEquals(page.locator("#es-id-link-disconnect").textContent().replace('\u00a0', ' ').trim(),
                page.locator("#es-id-link-disconnect").getAttribute("aria-label"));
        assertEquals(1, page.locator(".es-signature-default-choice[aria-current='true']").count());
        assertEquals("page", page.locator("#es-settings-nav-preferences").getAttribute("aria-current"));
        assertEquals(1, page.locator("#es-settings-panel-preferences h1").count());
        assertEquals("es-id-test-keystore-title", page.locator("#es-id-test-keystore").getAttribute("aria-labelledby"));
        assertEquals(true, page.locator("#es-id-test-keystore-password").evaluate("element => element.labels.length === 1"));
        com.microsoft.playwright.options.BoundingBox preview = page.locator("#es-settings-signature-carousel .carousel-item.active img").first().boundingBox();
        page.locator("#es-settings-signature-carousel .carousel-item.active img").first().hover();
        com.microsoft.playwright.options.BoundingBox hoveredPreview = page.locator("#es-settings-signature-carousel .carousel-item.active img").first().boundingBox();
        assertEquals(preview.width, hoveredPreview.width, 1);
        assertEquals(preview.height, hoveredPreview.height, 1);

        for (String section : new String[]{"delegations", "remplacement", "saisies", "appareils"}) {
            page.locator("#es-settings-nav-" + section).focus();
            page.keyboard().press("Enter");
            page.waitForSelector("#es-settings-panel-" + section);
            page.waitForFunction("section => document.activeElement.id === 'es-settings-heading-' + section", section);
            assertEquals("page", page.locator("#es-settings-nav-" + section).getAttribute("aria-current"));
            assertEquals(1, page.locator("#es-user-settings-view h1:visible").count());
            audit.scanDesktopAndMobile(page, "users-" + section, "#es-settings-panel-" + section);
        }
        page.locator("#es-settings-nav-preferences").focus();
        page.keyboard().press("Enter");
        page.waitForSelector("#es-settings-panel-preferences");
        for (int width : new int[]{390, 320}) {
            page.setViewportSize(width, 844);
            page.locator("#es-settings-menu-toggle").focus();
            page.keyboard().press("Enter");
            audit.scan(page, "users-menu-" + width, "#es-id-sidebar.show");
            page.keyboard().press("Escape");
            page.waitForSelector("#es-id-sidebar.show", new Page.WaitForSelectorOptions()
                    .setState(com.microsoft.playwright.options.WaitForSelectorState.HIDDEN));
            page.locator("#es-settings-actions-toggle").focus();
            page.keyboard().press("Enter");
            audit.scan(page, "users-actions-" + width, "#es-id-float-buttons.show");
            page.keyboard().press("Escape");
            page.waitForSelector("#es-id-float-buttons.show", new Page.WaitForSelectorOptions()
                    .setState(com.microsoft.playwright.options.WaitForSelectorState.HIDDEN));
        }
        page.setViewportSize(BROWSER_WIDTH, BROWSER_HEIGHT);

        String signBookId = null;
        try {
            openUrl(page, APP_URL + "/user/");
            page.locator("#es-id-new-self-sign").focus();
            page.keyboard().press("Enter");
            audit.scanDesktopAndMobile(page, "home-upload-dialog", "#es-id-multipart-files");
            setMultipartFiles(page, dummyPdfPath());
            String previousUrl = page.url();
            page.locator("#es-id-fast-sign-button").click();
            waitForWizardResult(page, previousUrl);
            signBookId = page.getAttribute("#es-id-content", "data-es-signbook-id");
            Assertions.assertNotNull(signBookId, AccessibilityAudit.message("fixture.missing"));
            page.waitForSelector("#es-id-page_1");
            audit.scanDesktopAndMobile(page, "signrequests-show", "#es-id-workspace");
            assertEquals("true", page.locator("#es-id-page_1 canvas").getAttribute("aria-hidden"));
            assertEquals("Dummy PDF file", page.locator("#es-id-page_1 .textLayer").innerText().trim());
            page.locator("#es-id-add-sign-button").click();
            audit.scan(page, "signrequests-placement-desktop", "#es-id-signature-panel-body");
            assertEquals("true", page.locator("#es-id-page_1 canvas").getAttribute("aria-hidden"));
            assertEquals("Dummy PDF file", page.locator("#es-id-page_1 .textLayer").innerText().trim());

            openUrl(page, APP_URL + "/user/signbooks");
            audit.scanDesktopAndMobile(page, "signbooks-list", "#signbook-" + signBookId);
        } finally {
            if (signBookId != null) {
                openUrl(page, APP_URL + "/user/signbooks");
                page.locator("#signbook-" + signBookId + " input[id^='checkbox-signrequest-']").check();
                page.locator("#es-id-delete-multiple-button").click();
                try {
                    audit.scanDesktopAndMobile(page, "signbooks-delete-confirmation", ".bootbox-accept");
                } finally {
                    page.locator(".bootbox-accept").click();
                    page.waitForFunction("id => !document.getElementById('signbook-' + id)", signBookId);
                }
            }
        }
        audit.finish();
    }

    @Test
    @EnabledIfSystemProperty(named = "rgaa.audit", matches = "true")
    @Order(102)
    public void accessibilityAdministration() throws IOException {
        openUrl(page, APP_URL + "/admin/rgaa");
        assertEquals(0, page.locator("#es-rgaa-admin-table").count());
        loginAs(page, SECONDARY_USERNAME, DEFAULT_TEST_PASSWORD, SECONDARY_DISPLAY_NAME);
        openUrl(page, APP_URL + "/admin/rgaa");
        page.waitForSelector("#es-rgaa-admin-table");
        assertEquals("/admin/rgaa/export-correction", page.locator("#es-rgaa-admin-export-correction").getAttribute("href"));
        com.microsoft.playwright.APIResponse correctionResponse = page.request().get(APP_URL + "/admin/rgaa/export-correction");
        assertEquals(200, correctionResponse.status());
        assertEquals(true, correctionResponse.headers().get("content-type").startsWith("application/ld+json"));
        com.fasterxml.jackson.databind.JsonNode correction = new com.fasterxml.jackson.databind.ObjectMapper().readTree(correctionResponse.body());
        assertEquals("correction-compact", correction.path("app:kind").asText());
        assertEquals(true, correction.path("@graph").size() > 0);
        assertEquals(4, correction.path("data").path("instructions").size());
        assertEquals(false, correction.path("data").path("completeAudit").asBoolean());
        assertEquals("/admin/rgaa/export-correction-complete", page.locator("#es-rgaa-admin-export-complete").getAttribute("href"));
        correctionResponse.dispose();
        page.locator("#es-rgaa-admin-reference").click();
        page.waitForSelector("#es-rgaa-reference-table");
        assertEquals(258, page.locator("#es-rgaa-reference-table tbody tr").count());
        page.locator("#es-rgaa-reference-theme").selectOption("8.2");
        page.locator("#es-rgaa-reference-apply").click();
        page.waitForSelector("#es-rgaa-reference-test-8-2-1");
        assertEquals(1, page.locator("#es-rgaa-reference-table tbody tr").count());
        page.locator("#es-rgaa-reference-back").click();
        page.waitForSelector("#es-rgaa-admin-table");
        int pageCount = page.locator("#es-rgaa-admin-table tbody tr[id^='es-rgaa-page-']").count();
        assertEquals(true, pageCount > 0);
        assertEquals(true, page.locator("#es-rgaa-admin-table thead th[id^='es-rgaa-test-1-']").count() > 0);
        assertEquals(0, page.locator("#es-rgaa-test-8-5-1").count());
        page.locator("#es-rgaa-theme").selectOption("8");
        page.waitForURL("**/admin/rgaa?theme=8");
        page.waitForSelector("#es-rgaa-test-8-5-1");
        assertEquals(pageCount, page.locator("#es-rgaa-admin-table tbody tr[id^='es-rgaa-page-']").count());
        assertEquals(0, page.locator("#es-rgaa-admin-table thead th[id^='es-rgaa-test-1-']").count());
        page.locator("#es-rgaa-theme").selectOption("8.5");
        page.waitForURL("**/admin/rgaa?theme=8.5");
        page.waitForSelector("#es-rgaa-test-8-5-1");
        assertEquals(1, page.locator("#es-rgaa-admin-table thead th[id^='es-rgaa-test-']").count());
        assertEquals(0, page.locator("#es-rgaa-admin-table thead details").count());
        page.locator("#es-id-accessibility-contrast-switch").uncheck();
        page.locator("#es-rgaa-test-8-5-1 button").focus();
        page.waitForSelector(".tooltip");
        assertEquals(true, page.locator(".tooltip").textContent().contains("titre"));
        page.keyboard().press("Escape");
        com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(page.locator(".tooltip")).hasCount(0);
        page.locator("#es-id-accessibility-contrast-switch").check();
        page.locator("#es-rgaa-theme").selectOption("8");
        page.waitForURL("**/admin/rgaa?theme=8");
        page.waitForSelector("#es-rgaa-test-8-6-1");
        assertEquals("sticky", page.locator("#es-rgaa-admin-table thead").evaluate("element => getComputedStyle(element).position"));
        assertEquals("sticky", page.locator("#es-rgaa-admin-table tbody th").first().evaluate("element => getComputedStyle(element).position"));
        assertEquals(0, page.locator("#es-rgaa-admin-table input:disabled").count());
        assertEquals(403, page.request().post(APP_URL + "/admin/rgaa/cell").status());
        String other = page.textContent("#es-rgaa-cell-8-6-1-home");
        page.locator("#es-rgaa-cell-8-5-1-home").click();
        page.waitForSelector("#es-rgaa-cell-form");
        assertEquals(4, page.locator("#es-rgaa-cell-options input[type=radio]").count());
        assertEquals(false, page.textContent("#es-rgaa-cell-editor").contains("login-desktop"));
        page.locator("label[for=es-rgaa-cell-status-nonconform]").click();
        page.locator("#es-rgaa-cell-environment").fill("Chromium, functional fixture");
        page.locator("#es-rgaa-cell-evidence").fill("Confirmed issue, functional fixture");
        page.locator("#es-rgaa-cell-confirmed").check();
        try {
            page.locator("#es-rgaa-cell-save").click();
            page.waitForSelector("#es-rgaa-cell-saved");
            assertEquals(true, page.locator("#es-rgaa-cell-8-5-1-home").getAttribute("class").contains("btn-danger"));
            assertEquals(other, page.textContent("#es-rgaa-cell-8-6-1-home"));
            assertEquals("Non conforme", page.textContent("#es-rgaa-criterion-status-8-5"));
            page.waitForFunction("() => document.querySelector('#es-rgaa-theme option[value=\"8.5\"]')?.textContent.startsWith('🔴')");
            assertEquals(true, page.locator("#es-rgaa-theme option[value='8']").textContent().startsWith("🔴"));
            assertEquals(true, page.locator("#es-rgaa-theme option[value='8']").evaluate("option => option.parentElement.label.startsWith('🔴')"));
            assertEquals(true, page.evaluate("() => { const ids = Array.from(document.querySelectorAll('[id]'), e => e.id); return new Set(ids).size === ids.length; }"));
            try (Page publicAudit = page.context().newPage()) {
                openUrl(publicAudit, APP_URL + "/rgaa");
                assertEquals(page.textContent("#es-rgaa-assessment-counts"), publicAudit.textContent("#es-rgaa-assessment-counts"));
            }
            page.setViewportSize(320, 844);
            page.locator("#es-rgaa-cell-evidence").focus();
            assertEquals("es-rgaa-cell-evidence", page.evaluate("() => document.activeElement.id"));
        } finally {
            page.locator("label[for=es-rgaa-cell-status-pending]").click();
            page.locator("#es-rgaa-cell-environment").fill("");
            page.locator("#es-rgaa-cell-evidence").fill("");
            page.locator("#es-rgaa-cell-save").click();
            page.waitForFunction("() => document.querySelector('#es-rgaa-cell-8-5-1-home')?.classList.contains('btn-danger') === false");
            page.waitForSelector("#es-rgaa-cell-causes");
            assertEquals(true, page.locator("#es-rgaa-cell-causes").textContent().contains("réexaminer"));
            page.locator("#es-rgaa-cell-close").click();
        }
    }

    @Test
    @EnabledIfSystemProperty(named = "rgaa.audit", matches = "true")
    @Order(101)
    public void accessibilityReport() {
        openUrl(page, APP_URL + "/rgaa");
        com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(page.locator("#es-id-accessibility-contrast-switch")).isChecked();
        assertAccessibleFooterLinks();
        page.locator("#es-id-language-selector-button").hover();
        page.waitForTimeout(600);
        assertEquals(0, page.locator(".tooltip:visible").count());
        assertEquals(true, page.locator("#es-id-language-selector-button").getAttribute("title") != null);
        assertEquals("/rgaa", page.getAttribute("#es-footer-accessibility-link", "href"));
        page.waitForSelector("#es-rgaa-assessment-counts");
        String score = page.textContent("#es-rgaa-assessment-counts");
        assertEquals(0, page.locator("#es-rgaa-score-value").count());
        page.locator("#es-rgaa-report-link").focus();
        page.keyboard().press("Enter");
        page.waitForSelector("#es-rgaa-report-main");
        com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(page.locator("#es-id-accessibility-contrast-switch")).isChecked();
        assertAccessibleFooterLinks();
        assertEquals(1, page.locator("section#es-rgaa-public-assessment").count());
        assertEquals(0, page.locator("#es-rgaa-coverage, #es-rgaa-actions code").count());
        page.waitForSelector("#es-rgaa-public-criteria");
        assertEquals(106, page.locator("#es-rgaa-public-criteria tbody tr").count());
        assertEquals(106, page.locator("#es-rgaa-public-criteria .badge").count());
        assertEquals(score, page.textContent("#es-rgaa-assessment-counts"));
        page.setViewportSize(320, 844);
        page.locator("#es-rgaa-public-criteria-wrapper").focus();
        assertEquals("es-rgaa-public-criteria-wrapper", page.evaluate("() => document.activeElement.id"));
        assertEquals(0, page.locator("#es-rgaa-report-main code").count());
        page.setViewportSize(BROWSER_WIDTH, BROWSER_HEIGHT);
        loginAs(page, PRIMARY_USERNAME, DEFAULT_TEST_PASSWORD, PRIMARY_DISPLAY_NAME);
        openUrl(page, APP_URL + "/user/");
        assertAccessibleFooterLinks();
    }

    @Test
    @EnabledIfSystemProperty(named = "rgaa.audit", matches = "true")
    @Order(104)
    public void accessibleHomeActionTabOrder() throws IOException {
        loginAs(page, PRIMARY_USERNAME, DEFAULT_TEST_PASSWORD, PRIMARY_DISPLAY_NAME);
        openUrl(page, APP_URL + "/user/");
        assertEquals(true, page.locator("html").evaluate("element => element.hasAttribute('data-es-high-contrast')"));
        page.waitForFunction("() => !document.body.classList.contains('home-loading') && document.getElementById('es-id-new-self-sign').tabIndex === 0");
        for (int width : new int[]{1920, 390, 320}) {
            page.setViewportSize(width, 900);
            page.locator("#es-id-mega-search").focus();
            page.keyboard().press("Escape");
            page.keyboard().press("Tab");
            assertEquals("es-id-new-self-sign", page.evaluate("() => document.activeElement.id"));
            page.keyboard().press("Tab");
            assertEquals("es-id-new-fast-sign", page.evaluate("() => document.activeElement.id"));
            page.keyboard().press("Tab");
            assertEquals("es-id-start-wizard-custom-button", page.evaluate("() => document.activeElement.id"));
            page.keyboard().press("Shift+Tab");
            page.keyboard().press("Shift+Tab");
            page.keyboard().press("Shift+Tab");
            assertEquals("es-id-mega-search", page.evaluate("() => document.activeElement.id"));
        }
        page.setViewportSize(BROWSER_WIDTH, BROWSER_HEIGHT);
    }

    @Test
    @EnabledIfSystemProperty(named = "rgaa.audit", matches = "true")
    @Order(103)
    public void accessiblePdfPageBorder() throws IOException {
        loginAs(page, PRIMARY_USERNAME, DEFAULT_TEST_PASSWORD, PRIMARY_DISPLAY_NAME);
        String signBookId = null;
        try {
            openUrl(page, APP_URL + "/user/");
            page.locator("#es-id-new-self-sign").click();
            setMultipartFiles(page, dummyPdfPath());
            String previousUrl = page.url();
            page.locator("#es-id-fast-sign-button").click();
            waitForWizardResult(page, previousUrl);
            signBookId = page.getAttribute("#es-id-content", "data-es-signbook-id");
            Assertions.assertNotNull(signBookId);
            page.waitForSelector("#es-id-pdf .page canvas");
            for (int width : List.of(1920, 390, 320)) {
                page.setViewportSize(width, BROWSER_HEIGHT);
                assertEquals(true, page.locator("html").getAttribute("data-es-high-contrast") != null);
                assertThat(page.locator("#es-id-page_1 .page")).hasCSS("outline-style", "solid");
                assertThat(page.locator("#es-id-page_1 .page")).hasCSS("outline-width", "2px");
                assertThat(page.locator("#es-id-page_1 .page")).hasCSS("outline-color", "rgb(17, 17, 17)");
                assertThat(page.locator("#es-id-page_1 .page")).hasCSS("outline-offset", "-2px");
                page.screenshot(new Page.ScreenshotOptions().setPath(Path.of("target/rgaa-page-border-" + width + ".png")));
            }
        } finally {
            if (signBookId != null) {
                page.setViewportSize(BROWSER_WIDTH, BROWSER_HEIGHT);
                openUrl(page, APP_URL + "/user/signbooks");
                page.locator("#signbook-" + signBookId + " input[id^='checkbox-signrequest-']").check();
                page.locator("#es-id-delete-multiple-button").click();
                page.locator(".bootbox-accept").click();
                page.waitForFunction("id => !document.getElementById('signbook-' + id)", signBookId);
            }
        }
    }

    private void assertAccessibleFooterLinks() {
        assertEquals(true, page.locator("html").getAttribute("data-es-high-contrast") != null);
        assertThat(page.locator(".es-footer.footer-light")).hasCSS("background-color", "rgb(255, 255, 255)");
        assertThat(page.locator(".es-footer.footer-light")).hasCSS("color", "rgb(23, 33, 43)");
        assertEquals(true, page.locator(".es-footer-light-link").count() > 0);
        for (Locator link : page.locator(".es-footer-light-link").all()) {
            assertThat(link).isVisible();
            assertThat(link).hasCSS("color", "rgb(6, 69, 173)");
            assertThat(link).hasCSS("text-decoration-line", "underline");
            link.hover();
            assertThat(link).hasCSS("color", "rgb(3, 44, 115)");
            page.locator("#es-id-language-selector-button").hover();
            page.keyboard().press("Tab");
            link.focus();
            assertThat(link).hasCSS("color", "rgb(3, 44, 115)");
            link.evaluate("element => element.blur()");
        }
    }

    @Test
    @Order(2)
    public void esupSignatureAutoSignImage() throws IOException {
        loginAs(page, PRIMARY_USERNAME, DEFAULT_TEST_PASSWORD, PRIMARY_DISPLAY_NAME);
        assertEquals("version=" + PlaywrightTestSupport.resourceVersion(),
                URI.create(page.locator("script[src*='/js/modules/bootstrap/GlobalBootstrap']").getAttribute("src")).getRawQuery());
        page.setViewportSize(390, BROWSER_HEIGHT);
        try {
            Locator navbarToggle = page.locator("#es-id-navbar [data-bs-toggle='offcanvas'][data-bs-target='#es-id-navbar-toggle']");
            navbarToggle.click();
            page.waitForFunction("() => document.getElementById('es-id-navbar-toggle').classList.contains('show') && !document.getElementById('es-id-navbar-toggle').classList.contains('showing')");
            assertThat(page.locator("#es-id-navbar-toggle")).hasAttribute("aria-modal", "true");
            page.locator("#es-id-navbar-offcanvas-header [data-bs-dismiss='offcanvas']").click();
            page.waitForFunction("() => !document.getElementById('es-id-navbar-toggle').classList.contains('show') && !document.getElementById('es-id-navbar-toggle').classList.contains('hiding')");
            assertThat(page.locator("#es-id-navbar-toggle")).isHidden();
            assertThat(navbarToggle).isFocused();
        } finally {
            page.setViewportSize(BROWSER_WIDTH, BROWSER_HEIGHT);
        }

        safeClick(page, "#es-id-new-self-sign");
        setMultipartFiles(page, dummyPdfPath());

        String previousUrl = page.url();
        safeClick(page, "#es-id-fast-sign-button");
        waitForWizardResult(page, previousUrl);
        page.waitForSelector("#es-id-page_1");
        assertPdfTextSelectable(page);

        safeClick(page, "#es-id-add-sign-button");
        String signRequestId = extractCurrentSignRequestId(page);
        String signBookId = page.getAttribute("#es-id-content", "data-es-signbook-id");

        waitForSignLaunchReady(page);
        submitSignAndWaitForNavigation(page);
        page.waitForSelector("#es-id-link-dashboard");

        safeClick(page, "#es-id-link-dashboard");
        page.waitForSelector("#signbook-" + signBookId);

        safeClick(page, "#checkbox-signrequest-" + signRequestId);
        page.waitForSelector("#es-id-delete-multiple-button");

        safeClick(page, "#es-id-delete-multiple-button");
        safeClick(page, ".bootbox-accept");
        page.waitForFunction("signBookId => !document.getElementById('signbook-' + signBookId)", signBookId);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void signsAndDownloadsANonPdfDocument(boolean returnToHomeAfterSign) throws Exception {
        loginAs(page, PRIMARY_USERNAME, DEFAULT_TEST_PASSWORD, PRIMARY_DISPLAY_NAME);
        User user = testUser();
        UserService userService = applicationContext.getBean(UserService.class);
        DocumentService documentService = applicationContext.getBean(DocumentService.class);
        Boolean previousReturnToHomeAfterSign = user.getReturnToHomeAfterSign();
        Map<String, Object> previousKeystore = null;
        if (user.getKeystore() != null && user.getKeystore().getId() != null) {
            previousKeystore = userService.getKeystoreByUser(user.getEppn());
        }
        KeyPair keyPair = newSigningKey();
        X509Certificate certificate = newSigningCertificate(keyPair);
        KeyStore keystore = KeyStore.getInstance("PKCS12");
        char[] password = DEFAULT_TEST_PASSWORD.toCharArray();
        keystore.load(null, password);
        keystore.setKeyEntry("signer", keyPair.getPrivate(), password, new Certificate[]{certificate});
        ByteArrayOutputStream keystoreBytes = new ByteArrayOutputStream();
        keystore.store(keystoreBytes, password);
        Document testKeystore = documentService.createDocument(new ByteArrayInputStream(keystoreBytes.toByteArray()),
                user, "playwright-signing.p12", "application/x-pkcs12");
        user.setKeystore(testKeystore);
        user.setReturnToHomeAfterSign(returnToHomeAfterSign);
        userService.save(user);
        try {
            withNonPdfRequest(user, List.of("document.txt"), signRequestId -> {
                Locator toolbar = page.locator("#es-id-nav-tools");
                assertThat(toolbar).isVisible();
                assertThat(page.locator("#es-id-message-title")).isVisible();
                for (int width : List.of(390, BROWSER_WIDTH)) {
                    page.setViewportSize(width, BROWSER_HEIGHT);
                    Assertions.assertTrue(page.locator("#es-id-message-title").boundingBox().y
                            >= toolbar.boundingBox().y + toolbar.boundingBox().height);
                }
                assertThat(page.locator("#es-id-add-sign-button")).hasCount(0);
                waitForSignLaunchReady(page);
                safeClick(page, "#es-id-signature-panel-submit:visible, #es-id-signature-panel-submit-bottom:visible");
                Locator passwordInput = page.locator("#es-id-bootbox-user-cert-password");
                if (passwordInput.isHidden()) {
                    page.locator("#certType-userCert:visible").check();
                }
                passwordInput.fill(DEFAULT_TEST_PASSWORD);
                double signingPageTimeOrigin = ((Number) page.evaluate("performance.timeOrigin")).doubleValue();
                com.microsoft.playwright.Response response = page.waitForResponse(
                        candidate -> URI.create(candidate.url()).getPath().equals("/ws-secure/global/sign/" + signRequestId),
                        () -> safeClick(page, ".bootbox-accept:visible"));
                Assertions.assertTrue(response.ok(), response::text);
                // The signature response arrives before the UI redirect, which follows the user's preferences.
                page.waitForFunction("timeOrigin => performance.timeOrigin !== timeOrigin", signingPageTimeOrigin);
                waitForUiToSettle(page);
                if (returnToHomeAfterSign) {
                    assertThat(page).hasURL(APP_URL + "/user");
                } else {
                    assertThat(page).hasURL(APP_URL + "/user/signrequests/" + signRequestId);
                }
                assertSignedDownload(signRequestId, List.of("document.txt"));
            });
        } finally {
            User currentUser = testUser();
            Document restoredKeystore = null;
            if (previousKeystore != null) {
                restoredKeystore = documentService.createDocument(
                        new ByteArrayInputStream((byte[]) previousKeystore.get("bytes")), currentUser,
                        (String) previousKeystore.get("fileName"), (String) previousKeystore.get("contentType"));
            }
            currentUser.setKeystore(restoredKeystore);
            currentUser.setReturnToHomeAfterSign(previousReturnToHomeAfterSign);
            userService.save(currentUser);
            if (previousKeystore != null) {
                Map<String, Object> restored = userService.getKeystoreByUser(currentUser.getEppn());
                Assertions.assertArrayEquals((byte[]) previousKeystore.get("bytes"), (byte[]) restored.get("bytes"));
                assertEquals(previousKeystore.get("fileName"), restored.get("fileName"));
                assertEquals(previousKeystore.get("contentType"), restored.get("contentType"));
            } else {
                Assertions.assertNull(testUser().getKeystore());
            }
        }
    }

    @Test
    void signsAndDownloadsMultipleNonPdfDocumentsThroughNexuEndpoints() throws Exception {
        loginAs(page, PRIMARY_USERNAME, DEFAULT_TEST_PASSWORD, PRIMARY_DISPLAY_NAME);
        KeyPair keyPair = newSigningKey();
        X509Certificate certificate = newSigningCertificate(keyPair);
        List<String> names = List.of("first.txt", "second.txt");
        withNonPdfRequest(testUser(), names, signRequestId -> {
            assertThat(page.locator("#es-id-nav-tools")).isVisible();
            assertThat(page.getByText("first.txt", new Page.GetByTextOptions().setExact(true)).first()).isVisible();
            assertThat(page.getByText("second.txt", new Page.GetByTextOptions().setExact(true)).first()).isVisible();
            String csrfHeader = page.locator("meta[name='_csrf_header']").getAttribute("content");
            String csrfToken = page.locator("meta[name='_csrf']").getAttribute("content");
            APIResponse init = page.request().post(APP_URL + "/ws-secure/global/sign/" + signRequestId,
                    RequestOptions.create().setHeader(csrfHeader, csrfToken)
                            .setForm(FormData.create().set("signRequestParams", "[]").set("certType", "nexuCert")));
            assertEquals("initNexu", init.text());

            String encodedCertificate = Base64.getEncoder().encodeToString(certificate.getEncoded());
            APIResponse prepared = page.request().post(APP_URL + "/nexu-sign/get-data-to-sign?id=" + signRequestId,
                    RequestOptions.create().setHeader(csrfHeader, csrfToken).setData(Map.of(
                            "signingCertificate", encodedCertificate, "certificateChain", List.of(encodedCertificate),
                            "encryptionAlgorithm", "RSA")));
            Assertions.assertTrue(prepared.ok(), prepared::text);
            byte[] dataToSign = new ObjectMapper().readTree(prepared.body()).get("dataToSign").binaryValue();
            Signature signature = Signature.getInstance("SHA256withRSA");
            signature.initSign(keyPair.getPrivate());
            signature.update(dataToSign);
            APIResponse signed = page.request().post(APP_URL + "/nexu-sign/sign-document?id=" + signRequestId,
                    RequestOptions.create().setHeader(csrfHeader, csrfToken)
                            .setData(Map.of("signatureValue", Base64.getEncoder().encodeToString(signature.sign()))));
            Assertions.assertTrue(signed.ok(), signed::text);
            assertSignedDownload(signRequestId, names);
        });
    }

    private User testUser() {
        return applicationContext.getBean(UserRepository.class).findByEmailIgnoreCase(PRIMARY_EMAIL).orElseThrow();
    }

    private void withNonPdfRequest(User user, List<String> names, NonPdfRequestTest test) throws Exception {
        SignBookService signBookService = applicationContext.getBean(SignBookService.class);
        SignRequestService signRequestService = applicationContext.getBean(SignRequestService.class);
        String eppn = user.getEppn();
        SignBook signBook = signBookService.createSignBook("Playwright ASiC", null, "Playwright", eppn, false, null);
        SignProperties signProperties = applicationContext.getBean(SignProperties.class);
        SignatureLevel previousSignatureLevel = signProperties.getXadesSignatureLevel();
        signProperties.setXadesSignatureLevel(SignatureLevel.XAdES_BASELINE_B);
        try {
            TransactionTemplate transaction = new TransactionTemplate(applicationContext.getBean(PlatformTransactionManager.class));
            Long signRequestId = transaction.execute(status -> {
                SignBook currentSignBook = signBookService.getById(signBook.getId());
                SignRequest signRequest = signRequestService.createSignRequest("Playwright ASiC", currentSignBook, eppn, eppn);
                MockMultipartFile[] files = names.stream()
                        .map(name -> new MockMultipartFile("multipartFiles", name, "text/plain", name.getBytes(StandardCharsets.UTF_8)))
                        .toArray(MockMultipartFile[]::new);
                signRequestService.addDocsToSignRequest(signRequest, false, false, 0, List.of(), null, false, files);
                return signRequest.getId();
            });
            signBookService.createSelfSignBook(signBook.getId(), eppn);
            openUrl(page, APP_URL + "/user/signrequests/" + signRequestId);
            test.run(signRequestId);
        } finally {
            signProperties.setXadesSignatureLevel(previousSignatureLevel);
            signBookService.deleteDefinitive(signBook.getId(), eppn);
        }
    }

    @FunctionalInterface
    private interface NonPdfRequestTest {
        void run(Long signRequestId) throws Exception;
    }

    private void assertSignedDownload(Long signRequestId, List<String> names) throws IOException {
        openUrl(page, APP_URL + "/user/signrequests/" + signRequestId);
        Locator downloadLink = page.locator("#es-id-nav-tools a[href='/ws-secure/global/get-last-file/" + signRequestId + "']");
        Download download = page.waitForDownload(downloadLink::click);
        Path downloadedFile = download.path();
        try (ZipFile container = new ZipFile(downloadedFile.toFile())) {
            for (String name : names) {
                Assertions.assertNotNull(container.getEntry(name), name);
                try (InputStream input = container.getInputStream(container.getEntry(name))) {
                    assertEquals(name, new String(input.readAllBytes(), StandardCharsets.UTF_8));
                }
            }
        }
        DssSignatureValidationService validationService = applicationContext.getBean(DssSignatureValidationService.class);
        try (InputStream input = Files.newInputStream(downloadedFile)) {
            Reports reports = validationService.validate(input, null);
            Assertions.assertNotNull(reports);
            List<SignatureWrapper> signatures = reports.getDiagnosticData().getSignatures();
            assertEquals(1, signatures.size());
            Assertions.assertTrue(signatures.get(0).isSignatureIntact());
            Assertions.assertTrue(signatures.get(0).isSignatureValid());
        }
    }

    private KeyPair newSigningKey() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        return generator.generateKeyPair();
    }

    private X509Certificate newSigningCertificate(KeyPair keyPair) throws Exception {
        X500Principal subject = new X500Principal("CN=Playwright Signer");
        long now = System.currentTimeMillis();
        return new JcaX509CertificateConverter().getCertificate(
                new JcaX509v3CertificateBuilder(subject, BigInteger.valueOf(now), new Date(now - 60_000),
                        new Date(now + 3_600_000), subject, keyPair.getPublic())
                        .build(new JcaContentSignerBuilder("SHA256withRSA").build(keyPair.getPrivate())));
    }

    @Test
    @Order(3)
    public void esupSignatureFastSignRequest() throws IOException {
        loginAs(page, PRIMARY_USERNAME, DEFAULT_TEST_PASSWORD, PRIMARY_DISPLAY_NAME);

        safeClick(page, "#es-id-new-fast-sign");
        Locator firstStep = page.locator("#es-id-fast-sign-step-1");
        Locator secondStep = page.locator("#es-id-fast-sign-step-2");
        assertThat(firstStep.locator("#es-id-user-sign-first")).isVisible();
        assertThat(firstStep.locator("#es-id-all-sign-to-complete-div-1")).hasCount(1);
        assertThat(secondStep.locator("#es-id-wiz-sign-levels")).isHidden();
        safeClick(page, "#es-id-fast-sign-next");
        page.waitForSelector("#es-id-fast-sign-step-1");
        com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(page.locator("#es-id-fast-sign-step-2")).isHidden();
        setMultipartFiles(page, dummyPdfPath(), duplicateDummyPdfPath());
        page.waitForSelector("#es-id-wiz-force-all-sign:not(.d-none)");
        page.waitForSelector("#es-id-force-all-sign");
        safeClick(page, "#es-id-fast-sign-next");
        page.waitForSelector("#es-id-fast-sign-step-1");
        com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(page.locator("#es-id-fast-sign-step-2")).isHidden();
        selectUserInSlimSelect(page, "es-id-recipients-emails-1", PRIMARY_EMAIL);
        safeClick(page, "#es-id-fast-sign-next");
        assertThat(secondStep.locator("#es-id-fast-sign-type-signature")).isChecked();
        assertThat(secondStep.locator("#es-id-wiz-sign-levels")).isVisible();
        assertThat(firstStep.locator("#es-id-user-sign-first")).isHidden();
        safeClick(page, "#es-id-fast-sign-previous");

        page.locator("#es-id-multipart-files [part~=file-item]")
                .last()
                .locator("[part~=entry-load-state] button")
                .click();
        page.waitForFunction(
                "() => document.getElementById('es-id-multipart-files').currentEntries.length === 1"
                        + " && document.getElementById('es-id-wiz-force-all-sign').classList.contains('d-none')"
        );

        safeClick(page, "#es-id-fast-sign-next");
        page.locator("#es-id-fast-expiration-mode").selectOption("days");
        com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(page.locator("#es-id-fast-expiration-days")).isEnabled();
        assertEquals(Boolean.TRUE, page.locator("#es-id-fast-expiration-days").evaluate("element => element.required"));
        page.locator("#es-id-fast-expiration-days").fill("2");
        page.locator("#es-id-fast-expiration-mode").selectOption("none");
        com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(page.locator("#es-id-fast-expiration-days")).isDisabled();
        com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(page.locator("#es-id-fast-expiration-days-group")).isHidden();

        String previousUrl = page.url();
        safeClick(page, "#es-id-send-pending-button");
        waitForWizardResult(page, previousUrl);
        page.waitForSelector("#es-id-page_1");

        safeClick(page, "#es-id-add-sign-button");
        String signRequestId = extractCurrentSignRequestId(page);
        String signBookId = page.getAttribute("#es-id-content", "data-es-signbook-id");

        waitForSignLaunchReady(page);
        submitSignAndWaitForNavigation(page);
        page.waitForSelector("#es-id-link-dashboard");

        safeClick(page, "#es-id-link-dashboard");
        page.waitForSelector("#signbook-" + signBookId);

        safeClick(page, "#checkbox-signrequest-" + signRequestId);
        page.waitForSelector("#es-id-delete-multiple-button");

        safeClick(page, "#es-id-delete-multiple-button");
        safeClick(page, ".bootbox-accept");
        page.waitForFunction("signBookId => !document.getElementById('signbook-' + signBookId)", signBookId);
    }

    @Test
    @Order(4)
    public void esupSignatureCreateSignImage() throws IOException {
        loginAs(page, PRIMARY_USERNAME, DEFAULT_TEST_PASSWORD, PRIMARY_DISPLAY_NAME);

        openUrl(page, APP_URL + "/user/users");
        waitForUserParamsPage(page);

        if (page.locator("[id^='deleteSign_']").count() > 0) {
            deleteAllCustomSignImages(page);
            page.waitForFunction("() => document.querySelectorAll(\"[id^='deleteSign_']\").length === 0");
        }

        safeClick(page, "#es-id-upload-tab");
        page.setInputFiles("#es-id-vanilla-upload", createTempSignatureImage().toPath());
        page.waitForFunction(
                "() => { const input = document.getElementById('es-id-sign-image-base64'); return !!input && !!input.value && input.value.trim().length > 0; }"
        );

        safeClick(page, "#es-settings-save");
        waitForUiToSettle(page);
        page.waitForFunction("() => document.querySelectorAll(\"[id^='deleteSign_']\").length > 0");

        deleteAllCustomSignImages(page);
        page.waitForFunction("() => document.querySelectorAll(\"[id^='deleteSign_']\").length === 0");
    }

    @Test
    @Order(5)
    public void esupSignatureFastSignRequestBetweenTwoUsers() throws IOException {
        loginAs(page, PRIMARY_USERNAME, DEFAULT_TEST_PASSWORD, PRIMARY_DISPLAY_NAME);

        safeClick(page, "#es-id-new-fast-sign");
        setMultipartFiles(page, dummyPdfPath());

        selectUserInSlimSelect(page, "es-id-recipients-emails-1", SECONDARY_EMAIL);
        safeClick(page, "#es-id-fast-sign-next");

        String previousUrl = page.url();
        safeClick(page, "#es-id-send-pending-button");
        page.waitForFunction(
                "previousUrl => window.location.href !== previousUrl || !document.getElementById('es-id-send-pending-button')",
                previousUrl
        );

        openUrl(page, APP_URL + "/user/signbooks");
        page.waitForSelector("tr[id^='signbook-']");
        String signBookId = page.getAttribute("tr[id^='signbook-']", "id").replace("signbook-", "");
        String signRequestId = page.getAttribute("tr[id^='signbook-'] input[id^='checkbox-signrequest-']", "id")
                .replace("checkbox-signrequest-", "");
        logoutCurrentUser(page);

        PlaywrightTestSupport.UiSession secondarySession = playwrightSupport.newSession("secondary");
        Page secondaryPage = secondarySession.page();
        loginAs(secondaryPage, SECONDARY_USERNAME, DEFAULT_TEST_PASSWORD, SECONDARY_DISPLAY_NAME);
        openUrl(secondaryPage, APP_URL + "/user/signrequests/" + signRequestId);
        secondaryPage.waitForSelector("#es-id-add-sign-button");
        secondaryPage.waitForSelector("#es-id-page_1");

        safeClick(secondaryPage, "#es-id-add-sign-button");
        waitForSignLaunchReady(secondaryPage);
        submitSignAndWaitForNavigation(secondaryPage);
        logoutCurrentUser(secondaryPage);

        PlaywrightTestSupport.UiSession cleanupSession = playwrightSupport.newSession("cleanup-primary");
        Page cleanupPage = cleanupSession.page();
        loginAs(cleanupPage, PRIMARY_USERNAME, DEFAULT_TEST_PASSWORD, PRIMARY_DISPLAY_NAME);
        openUrl(cleanupPage, APP_URL + "/user/signbooks");
        cleanupPage.waitForSelector("#signbook-" + signBookId);

        safeClick(cleanupPage, "#checkbox-signrequest-" + signRequestId);
        cleanupPage.waitForSelector("#es-id-delete-multiple-button");
        safeClick(cleanupPage, "#es-id-delete-multiple-button");
        safeClick(cleanupPage, ".bootbox-accept");
        cleanupPage.waitForFunction("signBookId => !document.getElementById('signbook-' + signBookId)", signBookId);
    }

}
