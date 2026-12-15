package org.esupportail.esupsignature.web.template;

import com.microsoft.playwright.*;
import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.dto.mapper.UiFetchSignRequestMapper;
import org.esupportail.esupsignature.dto.mapper.UiSignBookMapper;
import org.esupportail.esupsignature.dto.page.user.signbook.SignBookDateFilters;
import org.esupportail.esupsignature.dto.page.user.signbook.SignBookFullDto;
import org.esupportail.esupsignature.dto.page.user.signbook.SignBookTagColumnDto;
import org.esupportail.esupsignature.dto.projection.jpa.SignBookListMetadataProjection;
import org.esupportail.esupsignature.entity.*;
import org.esupportail.esupsignature.entity.enums.SignRequestStatus;
import org.esupportail.esupsignature.repository.TagRepository;
import org.esupportail.esupsignature.repository.SignBookRepository;
import org.esupportail.esupsignature.service.CertificatService;
import org.esupportail.esupsignature.service.ChartsService;
import org.esupportail.esupsignature.service.FormService;
import org.esupportail.esupsignature.service.ReportService;
import org.esupportail.esupsignature.service.SignBookService;
import org.esupportail.esupsignature.service.SignRequestService;
import org.esupportail.esupsignature.service.SignWithService;
import org.esupportail.esupsignature.service.TagService;
import org.esupportail.esupsignature.service.UserService;
import org.esupportail.esupsignature.service.WorkflowService;
import org.esupportail.esupsignature.web.controller.admin.SignBookAdminController;
import org.esupportail.esupsignature.web.controller.user.ManageController;
import org.esupportail.esupsignature.web.controller.user.SignBookController;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.AfterAll;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.PageRequest;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletContext;
import org.springframework.ui.ExtendedModelMap;
import org.thymeleaf.context.Context;
import org.thymeleaf.context.WebContext;
import org.thymeleaf.dialect.springdata.SpringDataDialect;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;
import org.thymeleaf.web.servlet.JakartaServletWebApplication;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

import static org.esupportail.esupsignature.web.template.RgaaLotOneTestSupport.translatedMessage;

class SignBookTagColumnsBrowserIT {
    private static Playwright playwright;
    private static Browser browser;

    @BeforeAll
    static void start() {
        playwright = Playwright.create();
        browser = playwright.chromium().launch();
    }

    @AfterAll
    static void stop() {
        try {
            if (browser != null) browser.close();
        } finally {
            if (playwright != null) playwright.close();
        }
    }

    @Test
    void dueDateCanBeShownHiddenAndSortedInBothDirections() throws Exception {
        for (String direction : List.of("asc", "desc")) {
            String html = fixture(null, false, "pending", false, false,
                    Map.of("sort", "expireDate," + direction));
            try (BrowserContext context = browser.newContext()) {
                Page page = context.newPage();
                serve(page, html, html);
                page.navigate("http://signature.test/user/signbooks?statusFilter=pending&sort=expireDate," + direction);
                page.locator("#es-tag-columns-toggle").click();
                page.locator("#es-column-visible-expires").check();
                assertThat(page.locator("#es-column-header-expires")).isVisible();
                assertThat(page.locator("#es-id-sign-request-table [data-es-column='expires']"))
                        .isVisible();
                assertThat(page.locator("#es-id-sign-request-table [data-es-column='expires']"))
                        .hasText("15/12/2026 18:00");
                page.reload();
                assertThat(page.locator("#es-column-header-expires")).isVisible();
                page.locator("#es-column-header-expires a").focus();
                page.locator("#es-column-header-expires a").press("Enter");
                String nextDirection = "asc";
                if (direction.equals("asc")) {
                    nextDirection = "desc";
                }
                assertEquals("expireDate," + nextDirection,
                        page.evaluate("() => new URLSearchParams(location.search).get('sort')"));
                page.locator("#es-tag-columns-toggle").click();
                page.locator("#es-column-visible-expires").uncheck();
                assertThat(page.locator("#es-column-header-expires")).isHidden();
                assertThat(page.locator("#es-id-sign-request-table [data-es-column='expires']")).isHidden();
            }
        }
    }

    @Test
    void columnsCanBeHiddenRestoredAndFilteredWithoutLosingOtherParameters() throws Exception {
        try (BrowserContext browserContext = browser.newContext()) {
            Page page = browserContext.newPage();
            List<String> errors = new ArrayList<>();
            page.onPageError(errors::add);
            serve(page, fixture(null, true, "toSign", false, false), fixture(2L, true, "toSign", false, false));
            page.navigate("http://signature.test/user/signbooks?statusFilter=toSign&page=4&sort=createDate,desc");
            assertThat(page.locator("thead [data-es-tag-column]")).hasCount(2);
            assertThat(page.locator("#es-id-sign-request-table [data-es-tag-column='1'] .badge")).hasText("CRM");
            assertThat(page.locator("#es-id-sign-request-table [data-es-tag-column='3'] .badge")).hasText("Convention");
            assertThat(page.locator("thead [data-es-tag-column='1']")).isHidden();
            assertThat(page.locator("thead [data-es-tag-column='3']")).isHidden();
            page.locator("#es-tag-columns-toggle").click();
            page.locator("#es-tag-column-visible-1").check();
            page.locator("#es-tag-column-visible-3").check();
            assertThat(page.locator("thead [data-es-tag-column='3']")).isVisible();
            page.locator("#es-tag-column-visible-3").uncheck();
            assertThat(page.locator("thead [data-es-tag-column='3']")).isHidden();
            page.evaluate("""
                    () => {
                        document.getElementById('es-id-sign-request-table').insertAdjacentHTML('beforeend', '<tr><td data-es-column="3" data-es-tag-column="3">New row</td></tr>');
                        window.esTagColumnsUi.applyTagColumnVisibility();
                    }
                    """);
            assertThat(page.locator("#es-id-sign-request-table [data-es-tag-column='3']").last()).isHidden();
            page.reload();
            assertThat(page.locator("thead [data-es-tag-column='3']")).isHidden();
            Locator tagLabel = page.locator("label[for='es-tag-filter-1']");
            assertThat(tagLabel).hasText("Application");
            assertThat(page.locator("#es-tag-filter-1 + .ss-main")).containsText("Tout");
            page.locator("#es-tag-filter-1 + .ss-main").click();
            assertThat(page.locator(".ss-content.ss-open .ss-option:visible")).hasCount(1);
            page.locator(".ss-content.ss-open .ss-option").filter(new Locator.FilterOptions().setHasText("CRM")).click();
            page.waitForURL("**tagFilter.1=2**");
            assertThat(tagLabel).isVisible();
            assertThat(page.locator("#es-tag-filter-1 + .ss-main")).containsText("CRM");
            assertEquals("toSign", page.evaluate("() => new URLSearchParams(location.search).get('statusFilter')"));
            assertEquals(null, page.evaluate("() => new URLSearchParams(location.search).get('page')"));
            assertEquals("createDate,desc", page.evaluate("() => new URLSearchParams(location.search).get('sort')"));
            assertEquals("2", page.evaluate("""
                    () => {
                        const ui = window.esTagColumnsUi;
                        Object.assign(ui, {statusFilter: 'toSign', recipientsFilter: '', workflowFilter: '', docTitleFilter: '', creatorFilter: '', dateFilter: '', page: 1});
                        const ctx = {request: {body: new URLSearchParams()}};
                        ui.signRequestTable = document.querySelector('#es-id-sign-request-table');
                        ui.preparePageRequest(ctx, {preventDefault() {}});
                        return ctx.request.body.get('tagFilter.1');
                    }
                    """));
            page.locator("#es-tag-filter-1 + .ss-main .ss-deselect").click();
            page.waitForURL("**tagFilter.1=&**");
            assertThat(page.locator("#es-tag-filter-1 + .ss-main")).containsText("Tout");
            assertEquals(List.of(), errors);
            assertEquals(true, page.evaluate("() => window.jQuery === undefined && window.$ === undefined"));
        }
    }

    @Test
    void signbookRowsHaveNoTooltipAndKeepTheirNavigationTarget() throws Exception {
        try (BrowserContext browserContext = browser.newContext(); Page page = browserContext.newPage()) {
            serve(page);
            page.navigate("http://signature.test/user/signbooks");
            assertThat(page.locator("#es-id-breadcrumb .breadcrumb-item")).hasCount(1);
            assertThat(page.locator("#es-id-breadcrumb .es-breadcrumb-title[aria-current='page']")).hasText("Tableau de bord");
            assertThat(page.locator("#es-id-breadcrumb a[href='/user/signbooks']")).hasCount(0);
            assertThat(page.locator("#signbook-7")).hasCount(1);
            assertThat(page.locator("#signbook-7")).hasAttribute("data-href", "/user/signbooks/7");
            assertEquals(null, page.locator("#signbook-7").getAttribute("title"));
            assertEquals(null, page.locator("#signbook-7").getAttribute("data-bs-toggle"));
            page.locator("#signbook-7").hover();
            assertThat(page.locator(".tooltip")).hasCount(0);
        }
    }

    @Test
    void navigationKeepsItsControlsAlignedOnDesktopAndMobile() throws Exception {
        try (BrowserContext browserContext = browser.newContext()) {
            Page page = browserContext.newPage();
            serve(page, fixture(null, true, "pending", false, false), "");
            for (int width : List.of(1440, 1200, 1199, 992, 991, 768, 576, 575, 375, 320)) {
                page.setViewportSize(width, 800);
                page.navigate("http://signature.test/user/signbooks");
                Locator sidebarToggle = page.locator("#es-id-signbooks-sidebar-toggle");
                if (width >= 576 && width < 1200) {
                    assertThat(sidebarToggle).isVisible();
                } else {
                    assertThat(sidebarToggle).isHidden();
                }
                assertEquals(true, page.evaluate("""
                        () => {
                            const breadcrumb = document.querySelector('#es-id-breadcrumb .breadcrumb');
                            const title = breadcrumb.getBoundingClientRect();
                            const tools = document.getElementById('es-signbooks-navigation-tools').getBoundingClientRect();
                            const reports = document.getElementById('es-id-signbooks-reports-link');
                            const columns = document.getElementById('es-tag-columns-toggle').getBoundingClientRect();
                            return Math.abs(title.y + title.height / 2 - tools.y - tools.height / 2) < 2
                                && tools.right <= window.innerWidth
                                && reports.getBoundingClientRect().right < columns.left
                                && getComputedStyle(breadcrumb).textTransform === 'uppercase'
                                && getComputedStyle(reports).textTransform === 'none';
                        }
                        """));
                assertThat(page.locator("#es-id-breadcrumb [aria-current='page']")).hasText(translatedMessage("sidebar.dashboard.pending"));
                assertThat(page.locator("#es-id-breadcrumb a[href='/user/signbooks']")).hasAttribute("aria-label", "Tableau de bord");
                assertThat(page.locator("#es-tag-columns-toggle")).hasAttribute("aria-label", "Configuration des colonnes");
                Locator navigationTools = page.locator("#es-signbooks-navigation-tools");
                for (String label : List.of("Rapports", "Colonnes", "Défilement")) {
                    Locator buttonLabel = navigationTools.getByText(label, new Locator.GetByTextOptions().setExact(true));
                    if (width >= 992) {
                        assertThat(buttonLabel).isVisible();
                    } else {
                        assertThat(buttonLabel).isHidden();
                    }
                }
            }
        }
    }

    @Test
    void columnMenuKeepsItsLabelCasingAndFitsOnAShortScreen() throws Exception {
        try (BrowserContext browserContext = browser.newContext(); Page page = browserContext.newPage()) {
            serve(page);
            page.setViewportSize(375, 440);
            page.navigate("http://signature.test/user/signbooks");
            page.addStyleTag(new Page.AddStyleTagOptions().setContent(resource("static/css/overrides.css")));
            page.locator("#es-tag-columns-toggle").click();

            Locator menu = page.locator("#es-tag-columns-menu");
            Locator title = menu.locator("label[for='es-column-visible-title'] > span");
            assertThat(title).hasText(translatedMessage("signbooks.columns.title"));
            assertEquals("none", title.evaluate("label => getComputedStyle(label).textTransform"));
            Locator parentTag = menu.locator("label[for='es-tag-column-visible-3'] > span");
            assertThat(parentTag).hasText("Type de convention");
            assertEquals("none", parentTag.evaluate("label => getComputedStyle(label).textTransform"));
            assertEquals(true, menu.evaluate("""
                    element => {
                        const bounds = element.getBoundingClientRect();
                        return bounds.left >= 0 && bounds.right <= innerWidth && bounds.bottom <= innerHeight
                            && element.scrollHeight > element.clientHeight;
                    }
                    """));

            Locator tagSwitch = page.locator("#es-tag-column-visible-3");
            assertThat(tagSwitch).hasAttribute("role", "switch");
            tagSwitch.focus();
            assertThat(page.locator("#es-column-header-3")).isHidden();
            tagSwitch.press("Space");
            assertThat(page.locator("#es-column-header-3")).isVisible();
            assertThat(menu).isVisible();
        }
    }

    @Test
    void hidingAnActivelyFilteredColumnClearsItsFilter() throws Exception {
        try (BrowserContext browserContext = browser.newContext()) {
            Page page = browserContext.newPage();
            serve(page, fixture(null, true, "toSign", false, false), fixture(2L, true, "toSign", false, false));
            page.navigate("http://signature.test/user/signbooks?statusFilter=toSign&tagFilter.1=2");
            assertThat(page.locator("thead [data-es-tag-column='1']")).isVisible();
            page.locator("#es-tag-columns-toggle").click();
            page.locator("#es-tag-columns-reset").click();
            assertThat(page.locator("#es-tag-filter-1")).hasValue("2");
            assertThat(page.locator("#es-tag-column-visible-1")).not().isChecked();
            assertThat(page.locator("thead [data-es-tag-column='1']")).isHidden();
            page.locator("#es-tag-column-visible-1").check();
            page.locator("#es-tag-column-visible-1").uncheck();
            page.waitForURL("**tagFilter.1=&**");
            assertEquals("", page.evaluate("() => new URLSearchParams(location.search).get('tagFilter.1')"));
            assertThat(page.locator("thead [data-es-tag-column='1']")).isHidden();
        }
    }

    @Test
    void unavailableStorageDoesNotPreventColumnConfiguration() throws Exception {
        try (BrowserContext browserContext = browser.newContext()) {
            browserContext.addInitScript("Object.defineProperty(window, 'localStorage', {get() {throw new Error('disabled')}})");
            Page page = browserContext.newPage();
            serve(page);
            page.navigate("http://signature.test/user/signbooks");
            page.locator("#es-tag-columns-toggle").click();
            page.locator("#es-tag-column-visible-3").check();
            assertThat(page.locator("thead [data-es-tag-column='3']")).isVisible();
            page.locator("#es-tag-columns-reset").click();
            assertThat(page.locator("thead [data-es-tag-column='3']")).isHidden();
        }
    }

    @Test
    void fixedColumnsKeepPreferencesAndUpgradeExistingTagSettings() throws Exception {
        try (BrowserContext browserContext = browser.newContext()) {
            browserContext.addInitScript("if (localStorage.getItem('esup-signature.signbooks.tagColumns.42') == null) localStorage.setItem('esup-signature.signbooks.tagColumns.42', '[3]')");
            Page page = browserContext.newPage();
            serve(page);
            page.navigate("http://signature.test/user/signbooks");
            assertThat(page.locator("thead [data-es-column='3']")).isHidden();
            assertThat(page.locator("thead [data-es-column='creator']")).isHidden();
            page.locator("#es-tag-columns-toggle").click();
            assertThat(page.locator("#es-tag-columns-menu input")).hasCount(15);
            page.locator("#es-column-visible-title").uncheck();
            page.locator("#es-column-visible-status").uncheck();
            page.locator("#es-column-visible-creator").check();
            assertThat(page.locator("thead [data-es-column='creator']")).isVisible();
            assertThat(page.locator("#es-id-sign-request-table [data-es-column='status']")).isHidden();
            page.reload();
            assertThat(page.locator("thead [data-es-column='title']")).isHidden();
            assertThat(page.locator("thead [data-es-column='status']")).isHidden();
            assertThat(page.locator("thead [data-es-column='creator']")).isVisible();
            assertThat(page.locator("thead [data-es-column='3']")).isHidden();
            page.evaluate("""
                    () => {
                        document.getElementById('es-id-sign-request-table').insertAdjacentHTML('beforeend', '<tr><td data-es-column="title">New row</td></tr>');
                        window.esTagColumnsUi.applyTagColumnVisibility();
                    }
                    """);
            assertThat(page.locator("#es-id-sign-request-table [data-es-column='title']").last()).isHidden();

            page.locator("#es-tag-columns-toggle").click();
            page.locator("#es-tag-columns-reset").click();
            assertThat(page.locator("#es-id-sign-request-table [data-es-column='title']").last()).isVisible();
            assertThat(page.locator("thead [data-es-column='status']")).isVisible();
            assertThat(page.locator("thead [data-es-column='creator']")).isHidden();
            assertThat(page.locator("thead [data-es-column='3']")).isHidden();
        }
    }

    @Test
    void emptyRequestsKeepColumnAlignmentAndEssentialActions() throws Exception {
        try (BrowserContext browserContext = browser.newContext()) {
            Page page = browserContext.newPage();
            serve(page, false, true);
            page.navigate("http://signature.test/user/signbooks?statusFilter=empty");
            assertEquals(page.locator("thead [data-es-column]").evaluateAll("cells => cells.map(cell => cell.dataset.esColumn)"),
                    page.locator("#es-id-sign-request-table [data-es-column]").evaluateAll("cells => cells.map(cell => cell.dataset.esColumn)"));
            page.locator("#es-tag-columns-toggle").click();
            assertThat(page.locator("#es-tag-columns-menu input")).hasCount(13);
            assertThat(page.locator("#es-column-visible-actions")).isDisabled();
            assertThat(page.locator("thead [data-es-column='actions']")).isVisible();
            assertThat(page.locator("#es-id-sign-request-table [data-es-column='actions']")).isVisible();
            assertThat(page.locator("#es-signbooks-status-filter")).isDisabled();
            assertThat(page.locator("#es-column-visible-status")).isChecked();
            page.locator("#es-column-visible-status").uncheck();
            assertThat(page.locator("thead [data-es-column='status']")).isHidden();
            page.locator("#es-column-visible-status").check();
            page.reload();
            assertThat(page.locator("thead [data-es-column='status']")).hasText("Statut");
            assertThat(page.locator("#es-signbooks-status-filter")).isDisabled();
            page.setViewportSize(390, 844);
            assertThat(page.locator("#es-id-sign-request-table [data-es-column='status']")).isVisible();
        }
    }

    @Test
    void activeDateFiltersStayVisibleAndTravelTogetherInBothPageModes() throws Exception {
        Map<String, String> dates = Map.of("endDateFilter", "2026-11-02", "endDateOperator", "before",
                "updateDateFilter", "2026-11-03", "updateDateOperator", "after",
                "deleteDateFilter", "2026-11-04", "deleteDateOperator", "before");
        try (BrowserContext browserContext = browser.newContext(); Page page = browserContext.newPage()) {
            String html = fixture(null, true, "deleted", false, false, dates);
            serve(page, html, html);
            page.navigate("http://signature.test/user/signbooks?statusFilter=deleted&page=2"
                    + "&endDateFilter=2026-11-02&endDateOperator=before"
                    + "&updateDateFilter=2026-11-03&updateDateOperator=after"
                    + "&deleteDateFilter=2026-11-04&deleteDateOperator=before");

            assertThat(page.locator("#es-signbooks-ended-date-filter")).hasValue("2026-11-02");
            assertThat(page.locator("#es-signbooks-ended-date-operator")).isVisible();
            assertThat(page.locator("#es-signbooks-updated-date-operator")).hasValue("after");
            assertThat(page.locator("#es-signbooks-deleted-date-filter")).hasValue("2026-11-04");
            assertEquals(List.of("2026-11-02", "before", "2026-11-03", "after", "2026-11-04", "before"),
                    page.evaluate("""
                            () => {
                                const ui = window.esTagColumnsUi;
                                ui.signRequestTable = document.querySelector('#es-id-sign-request-table');
                                const ctx = {request: {body: new URLSearchParams()}};
                                ui.preparePageRequest(ctx, {preventDefault() {}});
                                return ['end', 'update', 'delete'].flatMap(field =>
                                    ['Filter', 'Operator'].map(suffix => ctx.request.body.get(field + 'Date' + suffix)));
                            }
                            """));

            page.evaluate("""
                    () => {
                        const ui = window.esTagColumnsUi;
                        ui.certTypeInputs = [];
                        ui.initDisplayModeToggle = ui.initTagColumns = ui.initFilterSelect =
                            ui.bindInfiniteScrollListener = ui.refreshListeners = () => {};
                        ui.initListeners();
                    }
                    """);
            page.locator("#es-tag-columns-toggle").click();
            page.locator("#es-column-visible-created").check();
            page.locator("#es-tag-columns-toggle").click();
            page.locator("#es-signbooks-date-operator").selectOption("before");
            assertThat(page).hasURL(java.util.regex.Pattern.compile(".*[?&]page=2[&].*"));
            page.locator("#es-signbooks-deleted-date-operator").selectOption("after");
            page.waitForURL("**deleteDateOperator=after**");
            Map<?, ?> query = (Map<?, ?>) page.evaluate("Object.fromEntries(new URLSearchParams(location.search))");
            org.assertj.core.api.Assertions.assertThat(query.get("dateOperator")).isEqualTo("before");
            org.assertj.core.api.Assertions.assertThat(query.get("endDateOperator")).isEqualTo("before");
            org.assertj.core.api.Assertions.assertThat(query.get("updateDateFilter")).isEqualTo("2026-11-03");
            org.assertj.core.api.Assertions.assertThat(query.get("statusFilter")).isEqualTo("deleted");
            org.assertj.core.api.Assertions.assertThat(query.containsKey("page")).isFalse();
        }
    }

    @Test
    void adminKeepsItsNavigationAndForwardsTheDateOperatorToTheNextPage() throws Exception {
        try (BrowserContext browserContext = browser.newContext(); Page page = browserContext.newPage()) {
            serve(page, true, false, true);
            page.navigate("http://signature.test/admin/signbooks?dateFilter=2026-11-02&dateOperator=after");
            assertThat(page.locator("#es-id-breadcrumb .breadcrumb-item")).hasCount(2);
            assertThat(page.locator("#es-id-breadcrumb .breadcrumb-item").first()).not().hasClass(java.util.regex.Pattern.compile(".*\\bactive\\b.*"));
            assertThat(page.locator("#es-id-breadcrumb a[href='/admin']")).hasText(translatedMessage("common.label.administration"));
            assertThat(page.locator("#es-id-breadcrumb [aria-current='page']")).hasText(translatedMessage("sidebar.admin.allRequests"));
            page.addStyleTag(new Page.AddStyleTagOptions().setContent(resource("static/css/overrides.css")));
            assertThat(page.locator("#es-column-header-1")).isHidden();
            assertThat(page.locator("#signbook-7 [data-es-tag-column='1']")).isHidden();
            page.locator("#es-tag-columns-toggle").click();
            page.locator("#es-tag-column-visible-3").check();
            page.reload();
            assertThat(page.locator("#es-column-header-3")).isVisible();
            page.navigate("http://signature.test/admin/signbooks?dateFilter=2026-11-02&dateOperator=after&tagFilter.1=2");
            assertThat(page.locator("#signbook-7")).hasAttribute("data-href", "/admin/signrequests/8");
            assertThat(page.locator("#es-tag-filter-1")).hasValue("2");
            assertThat(page.locator("#signbook-7 [data-es-tag-column='1']")).hasText("CRM");
            assertThat(page.locator("#signbook-7 [data-es-tag-column='1']")).isVisible();
            assertThat(page.locator("#es-id-signbooks-reports-link")).hasCount(0);
            Locator dateOperator = page.locator("#es-signbooks-date-operator");
            assertThat(dateOperator).hasValue("after");
            assertThat(dateOperator.locator("option")).hasText(new String[]{"=", "<", ">"});
            org.assertj.core.api.Assertions.assertThat(dateOperator.boundingBox().width).isLessThan(65);
            Locator dateFilter = page.locator("#es-signbooks-date-filter");
            assertThat(dateFilter).hasValue("2026-11-02");
            page.addStyleTag(new Page.AddStyleTagOptions().setContent(resource("static/css/style.css")));
            page.addStyleTag(new Page.AddStyleTagOptions().setContent(resource("static/css/overrides.css")));
            assertEquals(dateFilter.boundingBox().height, dateOperator.boundingBox().height, 1.0);
            assertEquals(page.locator("#docTitleFilter").boundingBox().y, dateFilter.boundingBox().y, 1.0);
            org.assertj.core.api.Assertions.assertThat(page.locator("thead tr").boundingBox().height).isLessThan(64);
            Locator dateLabel = page.locator("label[for='es-signbooks-date-filter']");
            assertThat(dateLabel).hasText(translatedMessage("signbooks.columns.created"));
            org.assertj.core.api.Assertions.assertThat(dateLabel.boundingBox().y).isLessThan(dateFilter.boundingBox().y);
            assertThat(page.locator("#es-column-header-created .es-signbooks-column-label a.sorted"))
                    .hasAttribute("aria-label", java.text.MessageFormat.format(translatedMessage("signbooks.dateFilter.sort"),
                            translatedMessage("signbooks.columns.created")));
            page.locator("#es-tag-columns-toggle").click();
            page.locator("#es-column-visible-title").uncheck();
            assertThat(page.locator("#signbook-7 [data-es-column='title']")).isHidden();
            assertEquals(List.of("after", "2"), page.evaluate("""
                    () => {
                        const ui = window.esTagColumnsUi;
                        ui.signRequestTable = document.querySelector('#es-id-sign-request-table');
                        const ctx = {request: {body: new URLSearchParams()}};
                        ui.preparePageRequest(ctx, {preventDefault() {}});
                        return [ctx.request.body.get('dateOperator'), ctx.request.body.get('tagFilter.1')];
                    }
                    """));
        }
    }

    @Test
    void titleColumnKeepsAReadableWidthWithTheAdminTextFilter() throws Exception {
        try (BrowserContext browserContext = browser.newContext(); Page page = browserContext.newPage()) {
            serve(page, true, false, true);
            for (int width : List.of(768, 390)) {
                page.setViewportSize(width, 844);
                page.navigate("http://signature.test/admin/signbooks?tagFilter.1=2");
                page.addStyleTag(new Page.AddStyleTagOptions().setContent(resource("static/css/overrides.css")));
                Locator titleHeader = page.locator("#es-column-header-title");
                Locator titleCell = page.locator("#signbook-7 [data-es-column='title']");
                Locator listPanel = page.locator("#es-signbooks-list-panel");
                double minimumWidth = Math.max(128, listPanel.boundingBox().width * 0.24);
                org.assertj.core.api.Assertions.assertThat(titleHeader.boundingBox().width).isGreaterThanOrEqualTo(minimumWidth - 1);
                assertEquals(titleHeader.boundingBox().width, titleCell.boundingBox().width, 1.0);
            }
        }
    }

    @Test
    void userCanSelectAStatusFromTheTableHeader() throws Exception {
        try (BrowserContext browserContext = browser.newContext(); Page page = browserContext.newPage()) {
            serve(page);
            page.navigate("http://signature.test/user/signbooks?statusFilter=all&page=4&sort=createDate,desc");
            assertThat(page.locator("#es-signbooks-status-filter")).isEnabled();
            page.evaluate("() => createSlimSelect({select: '#es-signbooks-status-filter', settings: {placeholderText: 'Tout'}})");
            Locator statusSelection = page.locator("#es-signbooks-status-filter + .ss-main");
            statusSelection.click();
            Locator options = page.locator(".ss-content.ss-open .ss-option");
            assertThat(options.filter(new Locator.FilterOptions().setHasText("Tout")).locator(".badge")).hasCount(0);
            assertThat(options.locator(".badge.bg-danger.text-white").filter(new Locator.FilterOptions().setHasText("À la corbeille"))).isVisible();
            Locator pending = options.locator(".badge.text-warning-emphasis").filter(new Locator.FilterOptions().setHasText(translatedMessage("signbook.status.pending")));
            assertThat(pending.locator(".fi-rr-pending")).hasCount(1);
            pending.click();
            assertThat(statusSelection.locator(".badge.text-warning-emphasis")).hasText(translatedMessage("signbook.status.pending"));
            assertThat(page.locator("#es-signbooks-status-filter")).hasValue("pending");
            page.evaluate("() => window.esTagColumnsUi.buildUrlFilter()");
            page.waitForURL("**statusFilter=pending**");
            assertEquals("createDate,desc", page.evaluate("() => new URLSearchParams(location.search).get('sort')"));
            assertEquals(null, page.evaluate("() => new URLSearchParams(location.search).get('page')"));
        }
    }

    @Test
    void filteredViewsKeepTheirPriorityDatesAndSeparateColumnPreferences() throws Exception {
        try (BrowserContext browserContext = browser.newContext()) {
            Page signed = browserContext.newPage();
            serve(signed, fixture(null, true, "signedByMe", false, false), "");
            signed.navigate("http://signature.test/user/signbooks?statusFilter=signedByMe");
            assertThat(signed.locator("#es-column-header-archive")).isVisible();
            assertThat(signed.locator("#es-column-header-status")).hasText("Statut");
            signed.setViewportSize(390, 844);
            assertThat(signed.locator("#es-column-header-ended")).isVisible();
            assertThat(signed.locator("#es-column-header-archive")).isHidden();
            assertThat(signed.locator("#es-column-header-workflow")).isHidden();
            signed.locator("#es-tag-columns-toggle").click();
            signed.locator("#es-column-visible-ended").uncheck();
            signed.locator("#es-tag-column-visible-1").check();
            signed.reload();
            assertThat(signed.locator("#es-column-header-ended")).isHidden();
            assertThat(signed.locator("#es-column-header-1")).isVisible();

            Page completed = browserContext.newPage();
            serve(completed, fixture(null, true, "completed", false, false), "");
            completed.navigate("http://signature.test/user/signbooks?statusFilter=completed");
            assertThat(completed.locator("#es-column-header-ended")).isVisible();
            assertThat(completed.locator("#es-column-header-archive")).isVisible();
            assertThat(completed.locator("#es-column-header-workflow")).isVisible();
            assertThat(completed.locator("#es-column-header-1")).isHidden();
            completed.locator("#es-tag-columns-toggle").click();
            completed.locator("#es-tag-column-visible-1").check();

            signed.locator("#es-tag-columns-toggle").click();
            signed.locator("#es-tag-columns-reset").click();
            assertThat(signed.locator("#es-column-header-ended")).isVisible();
            assertThat(signed.locator("#es-column-header-1")).isHidden();
            signed.reload();
            assertThat(signed.locator("#es-column-header-ended")).isVisible();
            assertThat(signed.locator("#es-column-header-1")).isHidden();

            completed.reload();
            assertThat(completed.locator("#es-column-header-1")).isVisible();

            Page toSign = browserContext.newPage();
            serve(toSign, fixture(null, false, "toSign", false, false), "");
            toSign.setViewportSize(390, 844);
            toSign.navigate("http://signature.test/user/signbooks?statusFilter=toSign");
            assertThat(toSign.locator("#es-column-header-updated")).isVisible();
            assertThat(toSign.locator("#es-column-header-archive")).isHidden();
            assertThat(toSign.locator("#es-column-header-status")).isVisible();
            assertThat(toSign.locator("#signbook-7 [data-es-column='status']")).isVisible();
            assertThat(toSign.locator("#es-signbooks-status-filter")).isDisabled();
            toSign.evaluate("() => createSlimSelect({select: '#es-signbooks-status-filter', settings: {placeholderText: 'Statut'}})");
            assertThat(toSign.locator("#es-signbooks-status-filter + .ss-main")).hasAttribute("aria-disabled", "true");
            assertThat(toSign.locator("#es-signbooks-status-filter + .ss-main")).isHidden();
            assertThat(toSign.locator("#es-column-header-status .es-signbooks-column-label")).hasText("Statut");

            Page deleted = browserContext.newPage();
            serve(deleted, fixture(null, false, "deleted", false, false), "");
            deleted.setViewportSize(390, 844);
            deleted.navigate("http://signature.test/user/signbooks?statusFilter=deleted");
            deleted.addStyleTag(new Page.AddStyleTagOptions().setContent(resource("static/css/style.css")));
            deleted.addStyleTag(new Page.AddStyleTagOptions().setContent(resource("static/css/overrides.css")));
            Locator deletionDate = deleted.locator("#es-signbooks-deleted-date-filter");
            Locator deletionLabel = deleted.locator("label[for='es-signbooks-deleted-date-filter']");
            assertThat(deletionLabel).hasText(translatedMessage("signbooks.columns.deleted"));
            assertThat(deletionLabel).isVisible();
            deletionDate.focus();
            assertThat(deletionLabel).isVisible();
            org.assertj.core.api.Assertions.assertThat(deleted.locator("thead tr").boundingBox().height).isLessThan(64);
            assertThat(deleted.locator("#signbook-7 [data-es-column='deleted']")).hasText("18/11/2026 12:00");
            assertThat(deleted.locator("#signbook-7 [data-es-column='status']")).isVisible();
            assertThat(deleted.locator("#es-column-header-updated")).isHidden();
            assertEquals(deleted.locator("thead [data-es-column]").evaluateAll("cells => cells.map(cell => cell.dataset.esColumn)"),
                    deleted.locator("#signbook-7 [data-es-column]").evaluateAll("cells => cells.map(cell => cell.dataset.esColumn)"));
        }
    }

    @Test
    void pageSizeSelectorReflectsThePageAndKeepsFiltersWhenResizing() throws Exception {
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.setTemplateResolver(resolver);
        engine.addDialect(new SpringDataDialect());
        String bootstrap = Files.readString(Path.of("src/main/resources/static/js/modules/bootstrap/GlobalBootstrap.js"))
                .replaceFirst("(?m)^import .*;", "class GlobalUi {}");

        try (BrowserContext browserContext = browser.newContext(); Page page = browserContext.newPage()) {
            page.route("http://signature.test/**", route -> {
                java.net.URI uri = java.net.URI.create(route.request().url());
                MockServletContext servlet = new MockServletContext();
                MockHttpServletRequest request = new MockHttpServletRequest(servlet, "GET", uri.getPath());
                for (String entry : uri.getQuery().split("&")) {
                    String[] param = entry.split("=", 2);
                    request.addParameter(param[0], param[1]);
                }
                PageRequest pageable = PageRequest.of(Integer.parseInt(Objects.requireNonNullElse(request.getParameter("page"), "0")),
                        Integer.parseInt(Objects.requireNonNullElse(request.getParameter("size"), "10")));
                int count = Math.max(0, Math.min(pageable.getPageSize(), 60 - (int) pageable.getOffset()));
                WebContext context = new WebContext(JakartaServletWebApplication.buildApplication(servlet)
                        .buildExchange(request, new MockHttpServletResponse()), Locale.FRENCH);
                context.setVariable("page", new PageImpl<>(Collections.nCopies(count, "Document"), pageable, 60));
                context.setVariable("resultPage", context.getVariable("page"));
                String pagination = engine.process("fragments/widgets/pagination", Set.of("#es-pagination-controls"), context);
                route.fulfill(new Route.FulfillOptions().setContentType("text/html").setBody("<body>" + pagination + "</body>"));
            });
            page.navigate("http://signature.test/admin/signbooks?dateOperator=after&sort=endDate,desc&sort=id,asc&page=4");
            page.addStyleTag(new Page.AddStyleTagOptions()
                    .setContent(resource("static/vendor/bootstrap/dist/css/bootstrap.min.css")));
            page.evaluate(bootstrap);
            Locator selector = page.locator("#es-page-size-selector");
            assertThat(selector.locator("option:enabled")).hasText(new String[]{"10", "25", "50", "100", "500", "1000"});
            assertThat(selector).hasValue("10");
            Locator summary = page.locator("#es-pagination-summary > span");
            assertThat(summary).containsText(java.util.regex.Pattern.compile("41.*50.*60"));
            org.assertj.core.api.Assertions.assertThat(selector.boundingBox().width).isLessThan(160);
            selector.selectOption("25");
            page.waitForURL("**size=25");
            assertThat(selector).hasValue("25");
            assertThat(summary).containsText(java.util.regex.Pattern.compile("1.*25.*60"));
            assertEquals(List.of("after", List.of("endDate,desc", "id,asc"), false), page.evaluate("""
                    () => {
                        const params = new URLSearchParams(location.search);
                        return [params.get('dateOperator'), params.getAll('sort'), params.has('page')];
                    }
                    """));

            page.navigate("http://signature.test/admin/signbooks?size=1000");
            assertThat(selector).hasValue("1000");
            assertThat(summary).containsText(java.util.regex.Pattern.compile("1.*60.*60"));
            page.navigate("http://signature.test/admin/signbooks?size=15");
            assertThat(selector).hasValue("15");
            assertThat(selector.locator("option:checked")).isDisabled();
        }
    }

    @Test
    void supervisorUsesTheSharedTableAndScopedPagination() throws Exception {
        try (BrowserContext browserContext = browser.newContext(); Page page = browserContext.newPage()) {
            serve(page, fixture(null, true, false, false, true), fixture(2L, true, false, false, true));
            page.navigate("http://signature.test/user/manage/workflow/42/signbooks?hided=true&dateOperator=before");
            assertThat(page.locator("#es-column-header-1")).isHidden();
            assertThat(page.locator("#signbook-7 [data-es-tag-column='1']")).isHidden();
            page.locator("#es-tag-columns-toggle").click();
            page.locator("#es-tag-column-visible-3").check();
            page.reload();
            assertThat(page.locator("#es-column-header-3")).isVisible();
            page.navigate("http://signature.test/user/manage/workflow/42/signbooks?hided=true&dateOperator=before"
                    + "&tagFilter.1=2&creatorFilter=manager%40example.org&sort=endDate,desc&sort=id,asc");
            assertThat(page.locator("#signbook-7")).hasAttribute("data-href", "/user/signbooks/7");
            assertThat(page.locator("#es-tag-filter-1")).hasValue("2");
            assertThat(page.locator("#signbook-7 [data-es-tag-column='1']")).hasText("CRM");
            assertThat(page.locator("#signbook-7 [data-es-tag-column='1']")).isVisible();
            assertThat(page.locator("#signbook-7 [data-es-column='updated']")).hasCount(1);
            assertThat(page.locator("#signbook-7 [data-es-column='selection']")).hasCount(0);
            assertThat(page.locator("#signbook-7 a[href='/user/manage/workflow/42/get-last-file/8']")).hasCount(1);
            assertThat(page.locator("#es-id-signbooks-reports-link")).hasCount(0);
            assertEquals(List.of("true", "before", "2", "manager@example.org", List.of("endDate,desc", "id,asc")), page.evaluate("""
                    () => {
                        const ui = window.esTagColumnsUi;
                        ui.signRequestTable = document.querySelector('#es-id-sign-request-table');
                        const ctx = {request: {body: new URLSearchParams()}};
                        ui.preparePageRequest(ctx, {preventDefault() {}});
                        return [ctx.request.body.get('hided'), ctx.request.body.get('dateOperator'), ctx.request.body.get('tagFilter.1'),
                                ctx.request.body.get('creatorFilter'), ctx.request.body.getAll('sort')];
                    }
                    """));
        }
    }

    private void serve(Page page) throws Exception {
        serve(page, true, false);
    }

    private void serve(Page page, boolean includeTags, boolean empty) throws Exception {
        serve(page, includeTags, empty, false);
    }

    private void serve(Page page, boolean includeTags, boolean empty, boolean admin) throws Exception {
        String html = fixture(null, includeTags, empty, admin, false);
        String filteredHtml = fixture(2L, includeTags, empty, admin, false);
        serve(page, html, filteredHtml);
    }

    private void serve(Page page, String html, String filteredHtml) {
        page.route("**/*", route -> {
            String path = java.net.URI.create(route.request().url()).getPath();
            if (path.equals("/overrides.css")) {
                route.fulfill(new Route.FulfillOptions().setContentType("text/css").setBody(resource("static/css/overrides.css")));
            } else if (path.equals("/layout.css")) {
                route.fulfill(new Route.FulfillOptions().setContentType("text/css").setBody(resource("static/css/layout.css")));
            } else if (path.equals("/medias.css")) {
                route.fulfill(new Route.FulfillOptions().setContentType("text/css").setBody(resource("static/css/medias.css")));
            } else if (path.equals("/bootstrap.css")) {
                route.fulfill(new Route.FulfillOptions().setContentType("text/css").setBody(resource("static/vendor/bootstrap/dist/css/bootstrap.min.css")));
            } else if (path.equals("/slimselect.js")) {
                route.fulfill(new Route.FulfillOptions().setContentType("text/javascript").setBody(resource("static/vendor/slim-select/dist/slimselect.js")));
            } else if (path.equals("/slimselect.css")) {
                route.fulfill(new Route.FulfillOptions().setContentType("text/css").setBody(resource("static/vendor/slim-select/dist/slimselect.css")));
            } else if (path.equals("/bootstrap.js")) {
                route.fulfill(new Route.FulfillOptions().setContentType("text/javascript").setBody(resource("static/vendor/bootstrap/dist/js/bootstrap.bundle.min.js")));
            } else {
                String body = html;
                String query = java.net.URI.create(route.request().url()).getQuery();
                if (query != null && Arrays.asList(query.split("&")).contains("tagFilter.1=2")) {
                    body = filteredHtml;
                }
                route.fulfill(new Route.FulfillOptions().setContentType("text/html; charset=utf-8").setBody(body));
            }
        });
    }

    private String fixture(Long selectedId, boolean includeTags, boolean empty, boolean admin, boolean manage) throws Exception {
        String statusFilter = "";
        if (empty) {
            statusFilter = "empty";
        }
        return fixture(selectedId, includeTags, statusFilter, admin, manage);
    }

    private String fixture(Long selectedId, boolean includeTags, String statusFilter, boolean admin, boolean manage) throws Exception {
        return fixture(selectedId, includeTags, statusFilter, admin, manage, Map.of());
    }

    private String fixture(Long selectedId, boolean includeTags, String statusFilter, boolean admin, boolean manage,
                           Map<String, String> dateParams) throws Exception {
        Tag application = tag(1L, "Application");
        Tag crm = tag(2L, "CRM");
        crm.setParentTag(application);
        Tag type = tag(3L, "type de convention");
        Tag convention = tag(4L, "Convention");
        convention.setParentTag(type);
        Tag simple = tag(5L, "Urgent");
        TagRepository tagRepository = mock(TagRepository.class);
        List<Tag> tags = List.of();
        if (includeTags) {
            tags = List.of(application, crm, type, convention, simple);
        }
        when(tagRepository.findAll(Pageable.unpaged())).thenReturn(new PageImpl<>(tags));
        TagService tagService = new TagService(tagRepository);
        Map<Long, Long> filters = new LinkedHashMap<>();
        if (selectedId != null) filters.put(1L, selectedId);
        List<SignBookTagColumnDto> columns = tagService.getSignBookTagColumns(filters);
        Workflow workflow = new Workflow();
        workflow.setTags(List.of(crm, convention));
        LiveWorkflow liveWorkflow = new LiveWorkflow();
        liveWorkflow.setWorkflow(workflow);
        SignBook signBook = new SignBook();
        signBook.setId(7L);
        signBook.setSubject("Document");
        signBook.setExpireDate(java.sql.Timestamp.valueOf("2026-12-15 18:00:00"));
        signBook.setStatus(org.esupportail.esupsignature.entity.enums.SignRequestStatus.pending);
        signBook.setLiveWorkflow(liveWorkflow);
        if (statusFilter.equals("deleted")) {
            signBook.setDeleted(true);
            signBook.setDeleteDate(java.sql.Timestamp.valueOf("2026-11-18 12:00:00"));
        }
        SignBookListMetadataProjection metadata = mock(SignBookListMetadataProjection.class);
        when(metadata.getSignRequestCount()).thenReturn(1L);
        when(metadata.getPrimarySignRequestId()).thenReturn(8L);
        UiSignBookMapper uiSignBookMapper = new UiSignBookMapper(mock(UiFetchSignRequestMapper.class));
        Context context = new Context(Locale.FRENCH);
        if (includeTags) {
            context.setVariable("tagColumns", columns);
        } else {
            context.setVariable("tagColumns", List.of());
        }
        PageImpl<SignBookFullDto> signBooks = new PageImpl<>(List.of(uiSignBookMapper.toSignBookListItemDto(signBook, "owner", metadata)));
        if (dateParams.containsKey("sort")) {
            String[] sort = dateParams.get("sort").split(",");
            signBooks = new PageImpl<>(signBooks.getContent(), PageRequest.of(0, 10,
                    org.springframework.data.domain.Sort.by(
                            org.springframework.data.domain.Sort.Direction.fromString(sort[1]), sort[0])), 1);
        }
        context.setVariable("signBooks", signBooks);
        context.setVariable("statusFilter", statusFilter);
        context.setVariable("dateFilterParams", dateParams);
        context.setVariable("reportNumber", 0);
        context.setVariable("statuses", SignRequestStatus.activeValues());
        context.setVariable("infiniteScrolling", false);
        context.setVariable("_csrf", Map.of("parameterName", "_csrf", "token", "test"));
        ClassLoaderTemplateResolver classLoaderTemplateResolver = new ClassLoaderTemplateResolver();
        classLoaderTemplateResolver.setPrefix("templates/");
        classLoaderTemplateResolver.setSuffix(".html");
        SpringTemplateEngine springTemplateEngine = new SpringTemplateEngine();
        springTemplateEngine.setTemplateResolver(classLoaderTemplateResolver);
        springTemplateEngine.addDialect(new SpringDataDialect());
        ResourceBundleMessageSource resourceBundleMessageSource = new ResourceBundleMessageSource();
        resourceBundleMessageSource.setBasename("i18n/messages");
        resourceBundleMessageSource.setDefaultEncoding("UTF-8");
        resourceBundleMessageSource.setFallbackToSystemLocale(false);
        springTemplateEngine.setTemplateEngineMessageSource(resourceBundleMessageSource);
        Map<String, String> requestParams = new LinkedHashMap<>();
        requestParams.putAll(dateParams);
        filters.forEach((parent, child) -> requestParams.put("tagFilter." + parent, child.toString()));
        List<List<Long>> tagBranches = tagService.getTagFilterBranches(filters);
        Pageable pageable = Pageable.unpaged();
        SignBookService signBookService = mock(SignBookService.class);
        MockHttpServletRequest request = new MockHttpServletRequest();
        ExtendedModelMap pageModel = new ExtendedModelMap();
        ExtendedModelMap rowsModel = new ExtendedModelMap();
        String fragment = "user/signbooks/includes/list-elem";
        if (admin) {
            when(signBookService.getAllSignBookListItems("admin", null, null, "", null, "2026-11-02", "after",
                    SignBookDateFilters.NONE, pageable, tagBranches)).thenReturn(signBooks);
            SignBookAdminController adminController = new SignBookAdminController(mock(FormService.class),
                    mock(UserService.class), mock(WorkflowService.class), signBookService, mock(SignBookRepository.class),
                    mock(GlobalProperties.class), tagService);
            assertEquals("user/signbooks/list", adminController.list("admin", "admin", "all", "", "all", "", "2026-11-02", "after", false,
                    pageable, requestParams, request, pageModel));
            request.setServletPath("/admin/signbooks/list-ws");
            assertEquals(fragment, adminController.list("admin", "admin", "all", "", "all", "", "2026-11-02", "after", true,
                    pageable, requestParams, request, rowsModel));
        } else if (manage) {
            workflow.setId(42L);
            WorkflowService workflowService = mock(WorkflowService.class);
            when(workflowService.getById(42L)).thenReturn(workflow);
            when(signBookService.getSignBooksForManagersListItems(null, null, 42L, null, "%", null, "before",
                    SignBookDateFilters.NONE, pageable, "manager", true, tagBranches)).thenReturn(signBooks);
            ManageController manageController = new ManageController(null, null, signBookService, mock(FormService.class),
                    null, workflowService, null, null, mock(ChartsService.class), null, tagService);
            assertEquals("user/signbooks/list", manageController.list("owner", "manager", null, null, null, null, null, "before", false, true,
                    pageable, 42L, requestParams, request, pageModel));
            request.setServletPath("/user/manage/workflow/42/signbooks/list-ws");
            assertEquals(fragment, manageController.list("owner", "manager", null, null, null, null, null, "before", true,
                    true, pageable, 42L, requestParams, request, rowsModel));
        } else if (statusFilter.equals("deleted")) {
            when(signBookService.getSignBookListItems(eq("owner"), eq("owner"), eq("deleted"), isNull(), isNull(), isNull(), isNull(),
                    isNull(), eq("equal"), any(SignBookDateFilters.class), eq(pageable), eq(tagBranches))).thenReturn(signBooks);
            SignBookController signBookController = new SignBookController(null, mock(SignWithService.class), null, null,
                    mock(WorkflowService.class), signBookService, null, mock(SignRequestService.class), mock(FormService.class),
                    mock(CertificatService.class), mock(GlobalProperties.class), resourceBundleMessageSource, mock(ReportService.class), tagService);
            assertEquals("user/signbooks/list", signBookController.list("owner", "owner", "deleted", "all", "", "all", "",
                    null, "equal", false, null, pageable, requestParams, request, pageModel));
            request.setServletPath("/user/signbooks/list-ws");
            assertEquals(fragment, signBookController.list("owner", "owner", "deleted", "all", "", "all", "",
                    null, "equal", true, null, pageable, requestParams, request, rowsModel));
        }
        context.setVariables(pageModel.asMap());
        context.setVariable("page", signBooks);
        String rows = springTemplateEngine.process(fragment, context);
        if (!rowsModel.isEmpty()) {
            Context rowsContext = new Context(Locale.FRENCH, rowsModel.asMap());
            rowsContext.setVariable("_csrf", context.getVariable("_csrf"));
            assertEquals(rows, springTemplateEngine.process(fragment, rowsContext));
        }
        String settings = springTemplateEngine.process("user/signbooks/list", Set.of("#es-id-breadcrumb"), context);
        String header = springTemplateEngine.process("user/signbooks/list", Set.of("thead"), context);
        String controller = resource("static/js/modules/utils/DomGeometry.js").replace("export function", "function")
                + Files.readString(Path.of("src/main/resources/static/js/modules/ui/signbooks/ListSignBooksUi.js"))
                .replaceAll("(?m)^import .*;\\s*", "").replace("export class ListSignBooksUi", "window.ListSignBooksUi = class ListSignBooksUi");
        String slimSelect = Files.readString(Path.of("src/main/resources/static/js/modules/utils/SlimSelect.js"))
                .replace("export function", "function");
        return "<!doctype html><html><head><link rel='stylesheet' href='/slimselect.css'><script src='/slimselect.js'></script><link rel='stylesheet' href='/bootstrap.css'><link rel='stylesheet' href='/layout.css'><link rel='stylesheet' href='/medias.css'><link rel='stylesheet' href='/overrides.css'><script src='/bootstrap.js'></script></head><body class='signbooks-list-page' data-esup-user-id='42'>"
                + settings + "<section id='es-signbooks-list-panel' style='container: signbooks-list / inline-size'><div id='es-id-list-sign-request-table'><table class='table' style='margin-top:110px'>" + header
                + "<tbody id='es-id-sign-request-table'>" + rows + "</tbody></table></div></section>"
                + "<script>globalThis.esupMessage = key => key;" + slimSelect + controller + """
                window.esTagColumnsUi = Object.create(window.ListSignBooksUi.prototype);
                window.esTagColumnsUi.mode = location.pathname.split('/')[1];
                if (location.pathname.startsWith('/user/manage/')) {
                    window.esTagColumnsUi.mode = 'manage';
                }
                window.esTagColumnsUi.statusFilter = new URLSearchParams(location.search).get('statusFilter');
                window.esTagColumnsUi.initTagColumns();
                </script></body></html>
                """;
    }

    private Tag tag(Long id, String name) {
        Tag tag = new Tag(name, "#123456");
        tag.setId(id);
        return tag;
    }

    private String resource(String path) {
        try (InputStream inputStream = getClass().getClassLoader().getResourceAsStream(path)) {
            return new String(Objects.requireNonNull(inputStream).readAllBytes(), StandardCharsets.UTF_8);
        } catch (java.io.IOException exception) {
            throw new IllegalStateException(exception);
        }
    }
}
