package org.esupportail.esupsignature.web.template;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletContext;
import org.thymeleaf.context.WebContext;
import org.thymeleaf.web.servlet.JakartaServletWebApplication;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.ResourceBundle;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.esupportail.esupsignature.web.template.RgaaLotOneTestSupport.translatedMessage;

class RgaaTemplateTest {
    @Test
    void processingReferenceListsAllTestsAndExplainsCurrentAndPlannedChecks() throws Exception {
        com.fasterxml.jackson.databind.ObjectMapper mapper = new com.fasterxml.jackson.databind.ObjectMapper();
        org.esupportail.esupsignature.service.RgaaAuditService service = new org.esupportail.esupsignature.service.RgaaAuditService(
                mapper, null, "target/unused-reference");
        com.fasterxml.jackson.databind.node.ObjectNode reference = service.reference();
        reference.put("theme", "").put("mode", "all").put("visible", 258);
        String html = render("admin/rgaa/reference", "#es-rgaa-reference-panel", "reference",
                mapper.convertValue(reference, new com.fasterxml.jackson.core.type.TypeReference<Map<String, Object>>() {}));
        org.jsoup.nodes.Document document = org.jsoup.Jsoup.parse(html);
        assertThat(document.select("#es-rgaa-reference-table tbody tr")).hasSize(258);
        assertThat(document.select("[id]").eachAttr("id")).doesNotHaveDuplicates();
        assertThat(document.select("#es-rgaa-reference-test-8-2-1").text())
                .contains("identifiant dupliqué", translatedMessage("rgaa.rules.mode.manual"), "À développer");
        assertThat(document.select("#es-rgaa-reference-test-10-1-1").text()).contains(translatedMessage("rgaa.rules.mode.full"));
        assertThat(document.select("#es-rgaa-reference-test-8-4-1").text()).contains("html-lang-valid");
        assertThat(document.select("#es-rgaa-reference-test-1-6-4").text()).contains(translatedMessage("rgaa.rules.subject.imageButtons"));
        org.jsoup.nodes.Element imageTest = document.selectFirst("#es-rgaa-reference-test-1-3-1 th");
        assertThat(imageTest.select("p").first().text())
                .isEqualTo(ResourceBundle.getBundle("i18n/messages", Locale.FRENCH,
                        ResourceBundle.Control.getNoFallbackControl(ResourceBundle.Control.FORMAT_DEFAULT))
                        .getString("rgaa.reference.test.1.3.1").split("\n")[0].replace('\u00a0', ' '));
        assertThat(imageTest.select("details")).hasSize(1);
        assertThat(imageTest.select("details summary").text()).isEqualTo(translatedMessage("rgaa.simple.official"));
        assertThat(imageTest.select("details p")).hasSize(5);
        assertThat(imageTest.select("details").text()).contains("aria-labelledby", "hors cas particuliers");
        assertThat(html).doesNotContain("??", "<img>");
    }


    @Test
    void matrixUsesNamedCellsAndFourEditableResults() {
        Map<String, Object> cell = new java.util.LinkedHashMap<>();
        cell.put("page", "home");
        cell.put("test", "8.5.1");
        cell.put("status", "inapplicable");
        cell.put("color", "secondary");
        cell.put("revision", "revision");
        cell.put("environment", "Chromium");
        cell.put("evidence", "<script>proof</script>");
        cell.put("manualApplied", true);
        cell.put("reviewReason", "Motif de surcharge");
        cell.put("states", List.of(Map.of("state", "home-desktop", "status", "inapplicable")));
        cell.put("diagnostics", List.of());
        String grid = render("admin/rgaa/matrix", "#es-rgaa-matrix", "audit", Map.of("pages", List.of("home"),
                "criteria", List.of(Map.of("id", "8.5", "tests", List.of(Map.of("id", "8.5.1", "cells", List.of(cell)))))));
        assertThat(grid).contains(translatedMessage("rgaa.review.override"), "Motif de surcharge");
        assertThat(grid).contains("es-rgaa-cell-8-5-1-home", "btn-secondary", translatedMessage("rgaa.page.home"), translatedMessage("rgaa.admin.status.inapplicable")).doesNotContain("disabled", "??");
        org.jsoup.nodes.Document gridDocument = org.jsoup.Jsoup.parse(grid);
        assertThat(gridDocument.select("thead #es-rgaa-test-8-5-1")).hasSize(1);
        assertThat(gridDocument.select("thead details")).isEmpty();
        assertThat(gridDocument.select("thead #es-rgaa-test-8-5-1 button[title][aria-label][data-ui-tooltip=true]")).hasSize(1);
        assertThat(gridDocument.select("tbody #es-rgaa-page-home > th").text()).isEqualTo(translatedMessage("rgaa.page.home"));
        assertThat(gridDocument.select("tbody #es-rgaa-page-home #es-rgaa-cell-8-5-1-home")).hasSize(1);
        String editor = render("admin/rgaa/cell", "#es-rgaa-cell-editor", "cell", cell);
        org.jsoup.nodes.Document document = org.jsoup.Jsoup.parse(editor);
        assertThat(document.select("input[type=radio]")).hasSize(4);
        assertThat(document.select("[id]").eachAttr("id")).doesNotHaveDuplicates();
        assertThat(editor).contains("&lt;script&gt;proof&lt;/script&gt;", "btn-outline-secondary", "btn-outline-warning", "btn-outline-danger", "btn-outline-success").doesNotContain("??", "disabled", "btn-outline-null");
        cell.put("readOnly", true);
        cell.put("manualApplied", false);
        String automaticEditor = render("admin/rgaa/cell", "#es-rgaa-cell-editor", "cell", cell);
        assertThat(org.jsoup.Jsoup.parse(automaticEditor).select("#es-rgaa-cell-form, #es-rgaa-cell-review")).isEmpty();
        cell.put("readOnly", false);
        cell.put("status", "pending");
        cell.put("states", List.of(Map.of("state", "home-desktop", "status", "pending", "causes", List.of(Map.of(
                "messageKey", "rgaa.cause.elements-to-review", "rule", "image-review", "observed", 2,
                "targets", List.of("#es-image<script>"))))));
        String pending = render("admin/rgaa/cell", "#es-rgaa-cell-editor", "cell", cell);
        assertThat(pending).contains("Pourquoi à vérifier", "image-review", "Éléments : 2", "#es-image&lt;script&gt;")
                .doesNotContain("??");
    }

    @Test
    void rendersDatedFindingsWithAffectedPagesAndConfiguredContact() {
        String html = render(Map.of("date", "2026-11-05", "scanCount", 13, "axeVersion", "4.13.0",
                "userAgent", "Chromium", "pages", List.of("login", "users"), "findings",
                List.of(Map.of("id", "label", "pages", List.of("users")))));
        assertThat(html).contains("2026-11-05", translatedMessage("rgaa.page.users"), "étiquette accessible",
                "mailto:accessibility@example.org", "non conforme", "ne permettent pas de mesurer un taux")
                .doesNotContain("es-rgaa-audit-missing", "[xx %]", "??");
    }

    @Test
    void missingOrCleanAutomatedResultsNeverAnnounceCompliance() {
        String missing = render(null);
        assertThat(missing).contains("es-rgaa-audit-missing", "non conforme")
                .doesNotContain("es-rgaa-audit-summary", "es-rgaa-findings");
        String clean = render(Map.of("date", "2026-11-05", "scanCount", 13, "axeVersion", "4.13.0",
                "userAgent", "Chromium", "pages", List.of("login"), "findings", List.of()));
        assertThat(clean).contains("Aucun problème automatisable", "non conforme")
                .doesNotContain("id=\"es-rgaa-findings\"");
    }

    @Test
    void unknownRuleIdentifiersAreEscapedAndRemainVisible() {
        String html = render(Map.of("date", "2026-11-05", "scanCount", 1, "axeVersion", "4.13.0",
                "userAgent", "Chromium", "pages", List.of("home"), "findings",
                List.of(Map.of("id", "future-rule<script>", "pages", List.of("home")))));
        assertThat(html).contains("future-rule&lt;script&gt;").doesNotContain("<script>");
    }

    private String render(Map<String, Object> audit) {
        return render("rgaa", "#es-rgaa-main", "rgaaAudit", audit);
    }

    @Test
    void administrationShowsOfficialTestsAndEscapesManualEvidence() {
        Map<String, Object> criterion = Map.of("id", "8.5", "tests", List.of("8.5.1"));
        Map<String, Object> audit = new java.util.LinkedHashMap<>();
        audit.put("version", "4.1.2");
        audit.put("state", "home-desktop");
        audit.put("states", List.of("home-desktop"));
        audit.put("criterion", criterion);
        audit.put("criteria", List.of(criterion));
        audit.put("scan", Map.of());
        audit.put("revision", "revision");
        audit.put("observationRevision", "observation-revision");
        audit.put("scopeRevision", "scope-revision");
        audit.put("pages", List.of("home", "login"));
        audit.put("currentPage", "home");
        audit.put("pageStates", List.of("home-desktop"));
        audit.put("contexts", List.of(Map.of("id", "home", "state", "home-desktop")));
        audit.put("scanCount", 1);
        audit.put("reportAvailable", true);
        Map<String, Object> component = new java.util.LinkedHashMap<>();
        component.put("id", "component-fixture");
        component.put("kind", "canvas");
        component.put("target", "#es-signature-canvas");
        component.put("rule", "image-name");
        component.put("category", "incomplete");
        component.put("tests", List.of("1.1.8"));
        component.put("occurrences", List.of(Map.of("state", "home-desktop"), Map.of("state", "home-mobile")));
        audit.put("components", List.of(component));
        audit.put("summary", Map.of("available", false, "conform", 0, "nonconform", 0, "inapplicable", 0,
                "pending", 106, "criteria", List.of(Map.of("id", "8.5", "status", "pending"))));
        audit.put("review", Map.of("stale", true, "reviewer", "admin", "updatedAt", "2026-11-06", "environment", "Chromium",
                "tests", Map.of("8.5.1", Map.of("status", "pending", "evidence", "<script>proof</script>", "automaticStatus", "conform"))));
        String html = render("admin/rgaa/criterion", "section", "audit", audit);
        assertThat(html).contains("es-rgaa-8-5-quick-form", "name=\"status.8.5.1\"", "8.5.1", "titre de page",
                "doivent être réexaminées", "&lt;script&gt;proof&lt;/script&gt;", "Verdict automatique complet")
                .doesNotContain("<script>proof", "??");
        org.jsoup.nodes.Document document = org.jsoup.Jsoup.parse(html);
        java.util.List<String> ids = document.select("[id]").eachAttr("id");
        assertThat(ids).doesNotHaveDuplicates();
        assertThat(document.select("form form")).isEmpty();
        assertThat(html).contains("2 occurrences", "#es-signature-canvas", "image-name", "1.1.8");
        assertThat(document.select("#es-rgaa-8-5-components form, #es-rgaa-8-5-components input")).isEmpty();
    }

    @Test
    void automatedScoreAndCoverageRemainExplicitlyPartial() {
        Map<String, Object> score = Map.of("method", "axe-rule-state-v2", "available", true, "percent", 88.2, "passes", 493, "violations", 48, "incomplete", 18);
        String summary = render(Map.of("date", "2026-11-05", "scanCount", 17, "axeVersion", "4.13.0",
                "userAgent", "Chromium", "pages", List.of("home"), "findings", List.of(), "score", score));
        assertThat(summary).contains(translatedMessage("rgaa.declaration.title"), translatedMessage("rgaa.declaration.nonconformities"), "charge disproportionnée", "Établissement", "non conforme")
                .doesNotContain("Règles/états distincts", "493", "88,2 %");
        Map<String, Object> coverage = Map.of("version", "4.1.2", "counts", Map.of("issue", 0, "uncertain", 0, "partial", 1, "absent", 1, "additional", 50, "judgment", 54, "untested", 0),
                "criteria", List.of(Map.of("id", "8.5", "status", "partial", "testCount", 1,
                        "testsWithSignals", List.of("8.5.1"), "pages", List.of("home"), "sources", List.of("browser"))));
        String details = render("rgaa-report", "#es-rgaa-report-main", "rgaaReport",
                Map.of("date", "2026-11-05", "scanCount", 17, "axeVersion", "4.13.0", "userAgent", "Chromium",
                        "scans", List.of(), "score", score, "coverage", coverage));
        assertThat(details).contains(translatedMessage("rgaa.report.title"), translatedMessage("rgaa.audit.pages"))
                .doesNotContain("es-rgaa-coverage-table", "88,2 %", "493", "Sonde du navigateur", "??");
    }

    @Test
    void publicReportNamesDetailedPagesAndNativeChecks() {
        List<String> pages = List.of("home-mobile-menu", "home-upload-dialog", "users-update",
                "signrequests-show", "signrequests-placement", "signbooks-list",
                "signbooks-delete-confirmation", "rgaa-details");
        List<String> rules = List.of("duplicate-id", "focus-appearance", "reflow-layout",
                "text-spacing-layout", "text-zoom-layout");
        List<Map<String, Object>> findings = new java.util.ArrayList<>();
        for (String page : pages) {
            for (String rule : rules) {
                findings.add(Map.of("category", "violations", "page", page, "rule", rule));
            }
        }
        String html = render("rgaa-report", "#es-rgaa-report-main", "rgaaReport",
                Map.of("date", "2026-11-07", "scanCount", 8, "axeVersion", "4.14.0",
                        "userAgent", "Chromium", "pages", pages, "scans", List.of(), "findings", findings));
        org.jsoup.nodes.Document document = org.jsoup.Jsoup.parse(html);
        assertThat(document.select("#es-rgaa-report-issues-table tbody tr")).hasSize(40);
        assertThat(document.select("#es-rgaa-report-issues-table").text())
                .contains("menu mobile", "import de documents", translatedMessage("rgaa.page.users"),
                        "Placement des signatures", "Confirmation de suppression", translatedMessage("rgaa.report.title"),
                        "même identifiant", "sélectionné au clavier", "écran étroit", "espacements", "taille est doublée")
                .doesNotContain("??", translatedMessage("rgaa.report.unknownIssue"));
    }

    @Test
    void publicReportShowsPlainIssuesWithoutTechnicalDiagnostics() {
        Map<String, Object> scan = Map.of("state", "home-desktop", "page", "home", "viewportWidth", 1920,
                "passedRuleCount", 20, "violations", List.of(Map.of("id", "future<script>",
                        "elementCount", 2, "criteria", List.of("wcag143"))), "incomplete", List.of(),
                "probes", Map.of("tabSamples", 12, "focusedSamples", 12, "distinctTargets", 10,
                        "visibleSamples", 12, "focusStyleSamples", 8, "horizontalOverflowPixels", 0, "reverseSamples", 12,
                        "inventory", Map.of("complete", false, "frames", 1, "temporalMedia", 0, "nonTemporalMedia", 0, "images", 0, "tables", 0, "forms", 0),
                        "textSpacing", Map.of("before", Map.of("clipped", 0, "overflow", 0), "after", Map.of("clipped", 2, "overflow", 0)),
                        "textZoom", Map.of("before", Map.of("clipped", 0, "overflow", 0), "after", Map.of("clipped", 1, "overflow", 0))));
        String html = render("rgaa-report", "#es-rgaa-report-main", "rgaaReport",
                Map.of("date", "2026-11-05", "scanCount", 1, "axeVersion", "4.13.0",
                        "userAgent", "Chromium", "scans", List.of(scan), "pages", List.of("home"),
                        "findings", List.of(Map.of("category", "violations", "rule", "future<script>", "page", "home"))));
        assertThat(html).contains(translatedMessage("rgaa.page.home"), translatedMessage("rgaa.report.unknownIssue"), "text-bg-danger")
                .doesNotContain("home-desktop", "future", "wcag143", "1920", "pressions de Tab", "Débordement horizontal",
                        "Inventaire DOM", "Espacement du texte", "<script>", "??", "es-rgaa-report-missing");
        assertThat(render("rgaa-report", "#es-rgaa-report-main", "rgaaReport", null))
                .contains("es-rgaa-report-missing").doesNotContain("es-rgaa-report-results");
    }

    @Test
    void incompleteAssessmentShowsConservativeRateWithoutChangingStatuses() {
        Map<String, Object> summary = Map.of("total", 106, "conform", 28, "nonconform", 12,
                "inapplicable", 28, "pending", 38, "scanCount", 32, "available", false, "percent", 35.9);
        summary = new java.util.LinkedHashMap<>(summary);
        summary.put("automaticAuditDate", "2026-11-08");
        summary.put("manualAuditDate", "2026-11-09");
        summary.put("automaticAuditDateLabel", "08/11/2026 14:30");
        summary.put("manualAuditDateLabel", "09/11/2026 10:15");
        String html = render("fragments/rgaa/assessment", "#es-rgaa-assessment", "summary", summary);
        org.jsoup.nodes.Document document = org.jsoup.Jsoup.parse(html);
        assertThat(document.select("#es-rgaa-audit-dates time").eachAttr("datetime")).containsExactly("2026-11-08", "2026-11-09");
        assertThat(document.select("#es-rgaa-audit-dates time").eachText())
                .containsExactly("08/11/2026 14:30", "09/11/2026 10:15");
        assertThat(document.select("#es-rgaa-assessment-rate").text()).contains("35,9", "Taux provisoire", "non applicables", "exclus");
        assertThat(document.select("#es-rgaa-assessment-counts").text()).contains("28", "12", "38");
        assertThat(document.select("#es-rgaa-assessment-pending").text()).contains("incomplète");
    }

    @Test
    void publicCriterionStatusesUseAllFourColorsAndStayVisible() {
        Map<String, Object> assessment = Map.of("total", 4, "conform", 1, "nonconform", 1,
                "inapplicable", 1, "pending", 1, "scanCount", 1, "available", false,
                "criteria", List.of(Map.of("id", "1.1", "status", "conform", "okTests", 8, "testCount", 8, "manualApplied", true, "reviewReason", "Motif <script> sans HTML"),
                        Map.of("id", "1.2", "status", "nonconform"),
                        Map.of("id", "1.3", "status", "pending"),
                        Map.of("id", "1.4", "status", "inapplicable")));
        String html = render("rgaa-report", "#es-rgaa-report-main", "rgaaAssessment", assessment);
        org.jsoup.nodes.Document document = org.jsoup.Jsoup.parse(html);
        assertThat(document.select("section#es-rgaa-public-assessment")).hasSize(1);
        assertThat(document.select("#es-rgaa-public-criteria tbody tr").first().text()).contains("Conforme 8/8 sous-critères OK");
        assertThat(document.select("#es-rgaa-public-assessment details, #es-rgaa-public-assessment summary")).isEmpty();
        assertThat(document.select("#es-rgaa-public-criteria .text-bg-success").text()).isEqualTo(translatedMessage("rgaa.admin.status.conform"));
        assertThat(document.select("#es-rgaa-public-criteria .text-bg-success").first().parent().attr("title"))
                .isEqualTo("Motif <script> sans HTML");
        assertThat(document.select("#es-rgaa-public-criteria script")).isEmpty();
        assertThat(document.select("#es-rgaa-public-criteria .text-bg-danger").text()).isEqualTo(translatedMessage("rgaa.admin.status.nonconform"));
        assertThat(document.select("#es-rgaa-public-criteria .text-bg-warning").text()).isEqualTo(translatedMessage("rgaa.admin.status.pending"));
        assertThat(document.select("#es-rgaa-public-criteria .text-bg-secondary").text()).isEqualTo(translatedMessage("rgaa.admin.status.inapplicable"));
    }

    private String render(String template, String selector, String attribute, Object audit) {
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        resolver.setCharacterEncoding("UTF-8");
        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("i18n/messages");
        messages.setDefaultEncoding("UTF-8");
        messages.setFallbackToSystemLocale(false);
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.setTemplateResolver(resolver);
        engine.setTemplateEngineMessageSource(messages);
        MockServletContext servletContext = new MockServletContext();
        WebContext context = new WebContext(JakartaServletWebApplication.buildApplication(servletContext)
                .buildExchange(new MockHttpServletRequest(servletContext), new MockHttpServletResponse()), Locale.FRENCH);
        context.setVariable(attribute, audit);
        context.setVariable("applicationEmail", "accessibility@example.org");
        context.setVariable("rgaaVersion", "4.1.2");
        return engine.process(template, Set.of(selector), context);
    }

    @ParameterizedTest
    @ValueSource(strings = {"footer", "footer-light", "footer-otp"})
    void everyFooterLinksTheNoncompliantStatusToTheDeclaration(String footer) {
        String html = render("fragments/layout/" + footer, "#es-footer-accessibility-link", "rgaaAudit", null);
        assertThat(html).contains(translatedMessage("footer.accessibility.noncompliant"), "href=\"/rgaa\"");
    }

    @ParameterizedTest
    @ValueSource(strings = {"footer", "footer-light", "footer-otp"})
    void everyFooterUsesTheCalculatedConformityStatus(String footer) {
        for (String status : List.of("partial", "compliant")) {
            String html = render("fragments/layout/" + footer, "#es-footer-accessibility-link", "rgaaConformityStatus", status);
            assertThat(html).contains("href=\"/rgaa\"").doesNotContain("non conforme", "??");
            if (status.equals("partial")) {
                assertThat(html).contains("partiellement conforme");
            } else {
                assertThat(html).contains("totalement conforme");
            }
        }
    }

    @Test
    void declarationUsesTheCalculatedPartialStatus() {
        String html = render("rgaa", "#es-rgaa-status", "rgaaConformityStatus", "partial");
        assertThat(html).contains("partiellement conforme au RGAA 4.1.2", "critères restant à vérifier")
                .doesNotContain("non conforme", "ne permettent pas de mesurer", "??");
    }
}
