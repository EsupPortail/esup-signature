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
    void dashboardReportsAndAdministrationShareTheSameLinkPositionAndSpacing() {
        SpringTemplateEngine springTemplateEngine = templateEngine();
        WebContext context = context();
        context.setVariable("reports", List.of());
        context.setVariable("adminSignBooks", false);
        context.setVariable("manageSignBooks", false);
        context.setVariable("statusFilter", "pending");
        try (Playwright playwright = Playwright.create();
             Browser browser = playwright.chromium().launch(new BrowserType.LaunchOptions().setHeadless(true));
             Page page = browser.newPage()) {
            for (int width : List.of(390, 1280, 1920)) {
                page.setViewportSize(width, 1080);
                Double expectedX = null;
                Double expectedY = null;
                for (String template : List.of("user/signbooks/list", "user/reports/list", "admin/monitoring")) {
                    String list = springTemplateEngine.process(template, Set.of(".breadcrumb"), context);
                    page.setContent("<nav id='es-id-breadcrumb' class='es-breadcrumb-nav ps-2'>" + list + "</nav>");
                    page.addStyleTag(new Page.AddStyleTagOptions().setPath(Path.of(
                            "target/classes/static/vendor/bootstrap/dist/css/bootstrap.min.css")));
                    for (String css : List.of("layout.css", "style.css")) {
                        page.addStyleTag(new Page.AddStyleTagOptions().setPath(Path.of("src/main/resources/static/css", css)));
                    }
                    com.microsoft.playwright.Locator link = page.locator("#es-id-breadcrumb .breadcrumb-item > a").first();
                    double x = link.boundingBox().x;
                    double y = link.boundingBox().y;
                    if (expectedX == null && expectedY == null) {
                        expectedX = x;
                        expectedY = y;
                    }
                    assertThat(x).as("%s at %s px", template, width).isEqualTo(expectedX);
                    assertThat(y).as("%s at %s px", template, width).isEqualTo(expectedY);
                    assertThat(link.evaluate("e => getComputedStyle(e).paddingLeft")).isEqualTo("10px");
                    assertThat(link.evaluate("e => getComputedStyle(e).gap")).isEqualTo("8px");
                    assertThat(page.locator(".breadcrumb").evaluate("e => getComputedStyle(e).marginBottom")).isEqualTo("0px");
                }
            }
        }
    }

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
                Object expectedStyle = null;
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
                    Object style = title.evaluate("""
                            e => {
                                const s = getComputedStyle(e);
                                const r = e.getBoundingClientRect();
                                return [r.x, r.y, r.height, s.backgroundColor, s.borderWidth, s.borderRadius, s.fontWeight];
                            }
                            """);
                    if (expectedStyle == null) {
                        expectedStyle = style;
                    }
                    assertThat(style).as("%s at %s px", template, width).isEqualTo(expectedStyle);
                }
            }
        }
    }

    @Test
    void documentHeaderAndDashboardAlignUsingTheirActualContainers() throws Exception {
        SpringTemplateEngine springTemplateEngine = templateEngine();
        WebContext context = context();
        context.setVariable("adminSignBooks", false);
        context.setVariable("manageSignBooks", false);
        context.setVariable("statusFilter", "all");
        org.esupportail.esupsignature.dto.page.user.signbook.SignBookLightDto signBookLightDto =
                new org.esupportail.esupsignature.dto.page.user.signbook.SignBookLightDto();
        signBookLightDto.setWorkflowName("Auto signature");
        org.esupportail.esupsignature.dto.page.user.signrequest.ShowSignRequestDto showSignRequestDto =
                new org.esupportail.esupsignature.dto.page.user.signrequest.ShowSignRequestDto();
        showSignRequestDto.setSignBookLight(signBookLightDto);
        context.setVariable("showSignRequest", showSignRequestDto);
        context.setVariable("tabsId", "ws-tabs");
        org.jsoup.nodes.Document source = Jsoup.parse(Files.readString(Path.of(
                "src/main/resources/templates/user/signrequests/includes/show-sections.html")));
        org.jsoup.nodes.Element documentNav = source.getElementById("es-id-breadcrumb").clone().empty();
        org.jsoup.nodes.Element documentContent = source.selectFirst(".es-document-subnav-content").clone().empty();
        documentContent.append(springTemplateEngine.process("user/signrequests/includes/show-sections",
                Set.of(".es-document-folder"), context));
        documentNav.appendChild(documentContent);
        String dashboard = springTemplateEngine.process("user/signbooks/list", Set.of("#es-id-breadcrumb"), context);
        try (Playwright playwright = Playwright.create();
             Browser browser = playwright.chromium().launch(new BrowserType.LaunchOptions().setHeadless(true));
             Page page = browser.newPage()) {
            for (int width : List.of(1400, 1920)) {
                page.setViewportSize(width, 1080);
                Object expectedPosition = null;
                for (String html : List.of(dashboard, documentNav.outerHtml())) {
                    page.setContent(html);
                    page.addStyleTag(new Page.AddStyleTagOptions().setPath(Path.of(
                            "target/classes/static/vendor/bootstrap/dist/css/bootstrap.min.css")));
                    for (String css : List.of("colors.css", "layout.css", "style.css", "medias.css")) {
                        page.addStyleTag(new Page.AddStyleTagOptions().setPath(Path.of("src/main/resources/static/css", css)));
                    }
                    Object position = page.locator(".es-breadcrumb-title").evaluate("""
                            e => {
                                const title = e.getBoundingClientRect();
                                const nav = document.getElementById('es-id-breadcrumb').getBoundingClientRect();
                                return [title.x - nav.x, title.y - nav.y, title.height];
                            }
                            """);
                    if (expectedPosition == null) {
                        expectedPosition = position;
                    }
                    assertThat(position).as("Header position at %s px", width).isEqualTo(expectedPosition);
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
