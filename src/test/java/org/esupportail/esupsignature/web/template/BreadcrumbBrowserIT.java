package org.esupportail.esupsignature.web.template;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import org.jsoup.Jsoup;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.thymeleaf.context.WebContext;
import org.thymeleaf.web.servlet.JakartaServletWebApplication;
import org.springframework.mock.web.MockServletContext;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class BreadcrumbBrowserIT {
    @Test
    void standaloneDashboardUsesTheSameTitleStyleAsSupervision() {
        SpringTemplateEngine springTemplateEngine = templateEngine();
        WebContext context = context();
        context.setVariable("adminSignBooks", false);
        context.setVariable("manageSignBooks", false);
        context.setVariable("statusFilter", "all");
        try (Playwright playwright = Playwright.create();
             Browser browser = playwright.chromium().launch(new BrowserType.LaunchOptions().setHeadless(true));
             Page page = browser.newPage()) {
            for (int width : List.of(390, 1280)) {
                page.setViewportSize(width, 1080);
                for (String template : List.of("user/manage/list", "user/signbooks/list")) {
                    String list = springTemplateEngine.process(template, Set.of(".breadcrumb"), context);
                    page.setContent("<nav id='es-id-breadcrumb' class='es-breadcrumb-nav ps-2'>" + list + "</nav>");
                    page.addStyleTag(new Page.AddStyleTagOptions().setPath(Path.of(
                            "target/classes/static/vendor/bootstrap/dist/css/bootstrap.min.css")));
                    for (String css : List.of("colors.css", "layout.css", "style.css")) {
                        page.addStyleTag(new Page.AddStyleTagOptions().setPath(Path.of("src/main/resources/static/css", css)));
                    }
                    com.microsoft.playwright.Locator title = page.locator(".breadcrumb-item.es-breadcrumb-title.active[aria-current='page']");
                    assertThat(title.count()).isEqualTo(1);
                    assertThat(page.locator(".breadcrumb-item a").count()).isZero();
                }
            }
        }
    }

    @Test
    void sharedLinksPreserveDynamicDestinations() {
        SpringTemplateEngine springTemplateEngine = templateEngine();
        WebContext context = context();
        context.setVariable("workflowRole", "user/manage");
        context.setVariable("urlPrefix", "/admin");
        for (String template : List.of("admin/workflows/list", "admin/roles-managers")) {
            String html = springTemplateEngine.process(template, Set.of(".breadcrumb-item[0]"), context);
            String expectedUrl = "/admin";
            if (template.equals("admin/workflows/list")) {
                expectedUrl = "/user/manage";
            }
            assertThat(Jsoup.parse(html).selectFirst("a").attr("href")).isEqualTo(expectedUrl);
            assertThat(Jsoup.parse(html).selectFirst("a").text()).isEqualTo("Administration");
        }
    }

    @Test
    void parentLinksAreNotMarkedAsCurrentPages() throws Exception {
        for (String template : List.of("user/workflows/show", "admin/dss/lotl-info", "admin/dss/tl-info-country", "public/control")) {
            String html = Files.readString(Path.of("src/main/resources/templates", template + ".html"));
            assertThat(Jsoup.parse(html).select("#es-id-breadcrumb .breadcrumb-item.active > a")).isEmpty();
        }
    }

    private WebContext context() {
        MockServletContext mockServletContext = new MockServletContext();
        MockHttpServletRequest mockHttpServletRequest = new MockHttpServletRequest(mockServletContext);
        return new WebContext(JakartaServletWebApplication.buildApplication(mockServletContext)
                .buildExchange(mockHttpServletRequest, new MockHttpServletResponse()), Locale.FRENCH);
    }

    private SpringTemplateEngine templateEngine() {
        ClassLoaderTemplateResolver classLoaderTemplateResolver = new ClassLoaderTemplateResolver();
        classLoaderTemplateResolver.setPrefix("templates/");
        classLoaderTemplateResolver.setSuffix(".html");
        SpringTemplateEngine springTemplateEngine = new SpringTemplateEngine();
        springTemplateEngine.setTemplateResolver(classLoaderTemplateResolver);
        ResourceBundleMessageSource resourceBundleMessageSource = new ResourceBundleMessageSource();
        resourceBundleMessageSource.setBasename("i18n/messages");
        resourceBundleMessageSource.setDefaultEncoding("UTF-8");
        resourceBundleMessageSource.setFallbackToSystemLocale(false);
        springTemplateEngine.setTemplateEngineMessageSource(resourceBundleMessageSource);
        return springTemplateEngine;
    }
}
