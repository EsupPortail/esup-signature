package org.esupportail.esupsignature.web.template;

import org.esupportail.esupsignature.service.I18nMessageService;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.microsoft.playwright.*;
import io.github.wimdeblauwe.htmx.spring.boot.thymeleaf.HtmxDialect;
import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.dto.page.user.share.UserShareViewDto;
import org.esupportail.esupsignature.entity.enums.ShareType;
import org.esupportail.esupsignature.playwright.PlaywrightTestSupport;
import org.esupportail.esupsignature.web.controller.I18nController;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.thymeleaf.context.Context;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.junit.jupiter.api.Assertions.*;

class UserShareModalBrowserIT {
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void listLoadsEditableModalWithoutNavigatingAndReloadsFreshValues(boolean autoOpen) {
        List<String> errors = new ArrayList<>();
        List<String> submissions = new ArrayList<>();
        ResourceBundleMessageSource resourceBundleMessageSource = new ResourceBundleMessageSource();
        resourceBundleMessageSource.setBasename("i18n/messages");
        resourceBundleMessageSource.setFallbackToSystemLocale(false);
        resourceBundleMessageSource.setDefaultEncoding("UTF-8");
        ClassLoaderTemplateResolver classLoaderTemplateResolver = new ClassLoaderTemplateResolver();
        classLoaderTemplateResolver.setPrefix("templates/");
        classLoaderTemplateResolver.setSuffix(".html");
        SpringTemplateEngine springTemplateEngine = new SpringTemplateEngine();
        springTemplateEngine.setTemplateResolver(classLoaderTemplateResolver);
        springTemplateEngine.setTemplateEngineMessageSource(resourceBundleMessageSource);
        springTemplateEngine.addDialect(new HtmxDialect(tools.jackson.databind.json.JsonMapper.builder().build()));
        Context context = new Context(Locale.FRENCH);
        GlobalProperties globalProperties = new GlobalProperties();
        globalProperties.setShareMode(3);
        context.setVariable("globalProperties", globalProperties);
        context.setVariable("shareEditId", null);
        if (autoOpen) {
            context.setVariable("shareEditId", 8220L);
        }
        context.setVariable("forms", List.of());
        context.setVariable("workflows", List.of());
        UserShareViewDto first = delegation(8220L, true);
        UserShareViewDto second = delegation(8221L, false);
        context.setVariable("userShares", List.of(first, second));
        String listing = springTemplateEngine.process("user/users/shares/list", Set.of("delegationsTable", "#es-share-edit-modal", "#es-id-new-share-modal"), context);
        String templates = springTemplateEngine.process("fragments/widgets/common", Set.of("templates"), context)
                + springTemplateEngine.process("fragments/users/select-templates", Set.of("templates"), context);
        String messages = springTemplateEngine.process("fragments/layout/head-full", Set.of("select-user-messages"), context);
        String fixture = """
                <!doctype html><html><head>
                <link rel="stylesheet" href="/vendor/bootstrap/dist/css/bootstrap.min.css">
                <link rel="stylesheet" href="/vendor/slim-select/dist/slimselect.css">
                <script src="/bootstrap.js"></script>
                <script src="/slimselect.js"></script><script src="/i18n.js"></script>
                </head><body>
                """ + messages + listing + templates + """
                <script type="module">
                import {htmx} from '/js/modules/utils/Htmx.js?version=@resource.version@';
                import ShareUi from '/js/modules/ui/users/ShareUi.js?version=@resource.version@';
                new ShareUi();
                htmx.process(document.body);
                window.shareReady = true;
                </script></body></html>
                """.replace("@resource.version@", PlaywrightTestSupport.resourceVersion());
        try (Playwright playwright = Playwright.create();
             Browser browser = playwright.chromium().launch(new BrowserType.LaunchOptions().setHeadless(true));
             Page page = browser.newPage()) {
            if (autoOpen) {
                page.setViewportSize(390, 700);
            }
            page.onPageError(errors::add);
            page.route("http://signature.test/**", route -> {
                String path = java.net.URI.create(route.request().url()).getPath();
                try {
                    if (path.equals("/")) {
                        route.fulfill(new Route.FulfillOptions().setContentType("text/html").setBody(fixture));
                    } else if (path.startsWith("/user/users/shares/update/")) {
                        if (route.request().method().equals("POST")) {
                            submissions.add(route.request().postData());
                            route.fulfill(new Route.FulfillOptions().setContentType("text/html").setBody("<p id='es-saved'>OK</p>"));
                        } else {
                            assertEquals("true", route.request().headers().get("hx-request"));
                            context.setVariable("userShare", second);
                            if (path.endsWith("8220")) {
                                context.setVariable("userShare", first);
                            }
                            route.fulfill(new Route.FulfillOptions().setContentType("text/html")
                                    .setBody(springTemplateEngine.process("user/users/shares/update", Set.of("editModal"), context)));
                        }
                    } else if (path.equals("/i18n.js")) {
                        route.fulfill(new Route.FulfillOptions().setContentType("text/javascript")
                                .setBody(new I18nController(new I18nMessageService(resourceBundleMessageSource), new ObjectMapper()).messages(Locale.FRENCH).getBody()));
                    } else {
                        String resource = switch (path) {
                            case "/bootstrap.js" -> "static/vendor/bootstrap/dist/js/bootstrap.bundle.min.js";
                            case "/slimselect.js" -> "static/vendor/slim-select/dist/slimselect.js";
                            default -> {
                                if (path.startsWith("/vendor/")) {
                                    yield PlaywrightTestSupport.vendorResource(path);
                                }
                                yield "static" + path;
                            }
                        };
                        try (InputStream inputStream = getClass().getClassLoader().getResourceAsStream(resource)) {
                            assertNotNull(inputStream, resource);
                            String contentType = "text/javascript";
                            if (path.endsWith(".css")) {
                                contentType = "text/css";
                            }
                            route.fulfill(new Route.FulfillOptions().setContentType(contentType)
                                    .setBody(new String(inputStream.readAllBytes(), StandardCharsets.UTF_8)));
                        }
                    }
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            });
            page.navigate("http://signature.test/");
            assertEquals("undefined", page.evaluate("typeof window.jQuery"));
            assertEquals("undefined", page.evaluate("typeof window.$"));
            page.waitForFunction("() => window.shareReady === true");
            if (!autoOpen) {
                page.locator("#es-share-edit-8220").click();
            }
            assertThat(page.locator("#es-share-edit-modal")).isVisible();
            assertEquals("http://signature.test/", page.url());
            assertThat(page.locator("#es-share-edit-include-previous-signbooks")).isChecked();
            assertThat(page.locator("#es-share-edit-users-field .ss-main")).hasCount(1);
            assertEquals(0, page.evaluate("() => [...new Set([...document.querySelectorAll('[id]')].map(e => e.id))].filter(id => id.startsWith('es-share-edit-') && document.querySelectorAll('[id=\"' + id + '\"]').length > 1).length"));
            page.locator("#es-share-edit-check-sign").uncheck();
            assertThat(page.locator("#es-share-edit-sign-mode")).isHidden();
            page.locator("#es-share-edit-footer [data-bs-dismiss]").click();
            assertThat(page.locator("#es-share-edit-modal")).isHidden();
            page.locator("#es-share-edit-8221").click();
            assertThat(page.locator("#es-share-edit-modal")).isVisible();
            assertThat(page.locator("#es-share-edit-include-previous-signbooks")).not().isChecked();
            assertThat(page.locator("#es-share-edit-sign-mode")).isVisible();
            assertThat(page.locator("#es-share-edit-users-field .ss-main")).hasCount(1);
            page.locator("#es-share-edit-include-previous-signbooks").check();
            page.locator("#es-share-edit-save").click();
            assertThat(page.locator("#es-saved")).isVisible();
            assertEquals(1, submissions.size());
            assertTrue(submissions.get(0).contains("includePreviousSignBooks=on"));
            assertTrue(submissions.get(0).contains("types=sign"));
            assertTrue(submissions.get(0).contains("userIds=delegate%40example.org"));
            assertEquals(List.of(), errors);
        }
    }

    private UserShareViewDto delegation(Long id, boolean includePreviousSignBooks) {
        UserShareViewDto userShareViewDto = new UserShareViewDto();
        userShareViewDto.setId(id);
        userShareViewDto.setAllSignRequests(true);
        userShareViewDto.setSignWithOwnSign(true);
        userShareViewDto.setForceTransmitEmails(false);
        userShareViewDto.setIncludePreviousSignBooks(includePreviousSignBooks);
        userShareViewDto.setShareTypes(Set.of(ShareType.sign));
        userShareViewDto.setToUsers(List.of(new UserShareViewDto.DelegatedUserDto("Delegate", "User", "delegate", "delegate@example.org")));
        return userShareViewDto;
    }
}
