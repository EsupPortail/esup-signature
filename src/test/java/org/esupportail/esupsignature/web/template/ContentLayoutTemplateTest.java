package org.esupportail.esupsignature.web.template;

import org.esupportail.esupsignature.dto.page.user.signrequest.ShowSignRequestDto;
import org.esupportail.esupsignature.entity.Form;
import org.esupportail.esupsignature.entity.User;
import org.esupportail.esupsignature.entity.Workflow;
import org.esupportail.esupsignature.entity.enums.UserType;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.thymeleaf.context.Context;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ContentLayoutTemplateTest {
    @ParameterizedTest
    @CsvSource({"workspace, true", "workspace, false", "document, false", "authentication, false"})
    void sharedContentOwnsIdsClassesAndPanelStructure(String mode, boolean sidebar) {
        String fragment = mode;
        if (mode.equals("workspace")) {
            fragment += "(contentClasses='es-layout-mobile-breadcrumb', panelClasses='overflow-auto', sidebar=" + sidebar + ")";
        } else if (!mode.equals("authentication")) {
            fragment += "(contentClasses='es-layout-mobile-breadcrumb')";
        }
        String source = """
                <th:block xmlns:th="http://www.thymeleaf.org" xmlns:layout="http://www.ultraq.net.nz/thymeleaf/layout"
                          layout:replace="~{fragments/layout/content :: %s}">
                    <div layout:fragment="content" th:attr="data-es-signbook-id=${signbookId}" th:classappend="${extraClass}">
                        <span id="es-id-fixture-content" th:text="${label}"></span>
                    </div>
                    <div layout:fragment="content-sidebar"><nav id="es-id-fixture-sidebar"></nav></div>
                    <div layout:fragment="content-panel" style="min-height: 0;">
                        <span id="es-id-fixture-panel" th:text="${label}"></span>
                    </div>
                    <th:block layout:fragment="content-actions"><button id="es-id-fixture-action" type="button"></button></th:block>
                </th:block>
                """.formatted(fragment);
        Context context = new Context();
        context.setVariable("signbookId", 42);
        context.setVariable("extraClass", "es-layout-header-only");
        context.setVariable("label", "content");
        context.setVariable("contentSignbookId", 42);
        context.setVariable("contentClassAppend", "es-layout-header-only");
        Document rendered = Jsoup.parse(ContentLayoutTestSupport.render(source, context));
        assertThat(rendered.select("#es-id-content")).hasSize(1);
        Element content = rendered.selectFirst("#es-id-content");
        assertThat(content.classNames()).contains("es-content-full");
        if (mode.equals("authentication")) {
            assertThat(content.classNames()).contains("es-layout-auth").doesNotContain("es-page-layout", "es-main-content");
        } else {
            assertThat(content.classNames()).contains("es-page-layout", "es-main-content", "d-flex", "es-layout-mobile-breadcrumb");
            if (mode.equals("document")) {
                assertThat(content.classNames()).contains("es-layout-document").doesNotContain("es-layout-viewport");
            } else {
                assertThat(content.classNames()).contains("es-layout-viewport").doesNotContain("es-layout-document");
            }
        }
        if (mode.equals("workspace")) {
            assertThat(content.attr("data-es-signbook-id")).isEqualTo("42");
            assertThat(content.classNames()).contains("es-layout-header-only");
            if (sidebar) {
                assertThat(content.select("#es-id-sidebar-container.es-sidebar.d-flex #es-id-fixture-sidebar")).hasSize(1);
            } else {
                assertThat(content.select("#es-id-sidebar-container, #es-id-fixture-sidebar")).isEmpty();
            }
            assertThat(content.select("#es-id-main-panel.flex-grow-1.overflow-auto #es-id-fixture-panel")).hasSize(1);
            assertThat(content.selectFirst("#es-id-main-panel").attr("style")).isEqualTo("min-height: 0;");
            assertThat(content.select("#es-id-fixture-action")).hasSize(1);
            assertThat(content.select("#es-id-fixture-content")).isEmpty();
        } else {
            assertThat(content.attr("data-es-signbook-id")).isEqualTo("42");
            assertThat(content.classNames()).contains("es-layout-header-only");
            assertThat(content.selectFirst("#es-id-fixture-content").text()).isEqualTo("content");
            assertThat(content.select("#es-id-main-panel, #es-id-sidebar-container, #es-id-fixture-action")).isEmpty();
        }
    }

    @ParameterizedTest
    @CsvSource({"show, ldap, false, true, true", "show, external, false, true, true", "show, external, true, true, true",
            "signs, ldap, false, true, true", "signs, ldap, false, false, true", "signs, ldap, false, true, false"})
    void pdfPagesSupplySidebarPanelAndActionsToTheSharedWorkspace(String page, UserType userType,
            boolean disableExternalSidebar, boolean workflowAvailable, boolean documentAvailable) throws Exception {
        String template = "user/signrequests/show.html";
        String panelId = "es-id-workspace";
        if (page.equals("signs")) {
            template = "admin/forms/signs.html";
            panelId = "es-id-admin-form-signs-content";
        }
        Document source = Jsoup.parse(Files.readString(Path.of("src/main/resources/templates", template)));
        Element include = source.getElementsByAttribute("layout:replace").first();
        assertThat(include.attr("layout:replace")).contains("content :: workspace(");
        assertThat(include.children().eachAttr("layout:fragment"))
                .containsExactly("content-sidebar", "content-panel", "content-actions");
        Element panel = include.selectFirst("[layout:fragment=content-panel]");
        panel.empty().removeAttr("th:classappend");
        User user = new User();
        user.setUserType(userType);
        ShowSignRequestDto request = new ShowSignRequestDto();
        ShowSignRequestDto.WorkflowMetaDto workflowMetadata = new ShowSignRequestDto.WorkflowMetaDto();
        workflowMetadata.setDisableSidebarForExternal(disableExternalSidebar);
        request.setWorkflow(workflowMetadata);
        Context context = new Context();
        context.setVariable("user", user);
        context.setVariable("showSignRequest", request);
        context.setVariable("contentSignbookId", 42);
        context.setVariable("contentClassAppend", "es-layout-header-only");
        Form form = mock(Form.class);
        if (documentAvailable) {
            when(form.getDocument()).thenReturn(new org.esupportail.esupsignature.entity.Document());
        }
        context.setVariable("form", form);
        if (workflowAvailable) {
            context.setVariable("workflow", new Workflow());
        }
        Map<String, String> fragments = Map.of(
                "fragments/sides/side-sign", "<nav th:fragment='side-sign' id='es-id-sidebar' data-sidebar='ldap'></nav>",
                "fragments/sides/side-otp", "<nav th:fragment='side-otp' id='es-id-sidebar' data-sidebar='external'></nav>",
                "fragments/sides/side-admin", "<nav th:fragment='side-admin' data-sidebar='admin'></nav>",
                "fragments/sides/side-manager", "<nav th:fragment='side-manager' data-sidebar='manager'></nav>",
                "user/signrequests/includes/show-sections", "<div th:fragment='sign-buttons' id='es-id-fixture-sign-buttons'></div>");
        Document rendered = Jsoup.parse(ContentLayoutTestSupport.render(include.outerHtml(), context, fragments));
        Element content = rendered.selectFirst("#es-id-content");
        assertThat(rendered.select("#es-id-content")).hasSize(1);
        assertThat(content.select("#es-id-main-panel")).isEmpty();
        assertThat(content.select("#" + panelId)).hasSize(1);
        if (page.equals("show")) {
            assertThat(content.attr("data-es-signbook-id")).isEqualTo("42");
            assertThat(content.classNames()).contains("es-layout-signrequest", "es-signrequest-main-content", "es-layout-header-only");
            assertThat(content.select("#es-id-sidebar-container")).isEmpty();
            if (userType == UserType.external && disableExternalSidebar) {
                assertThat(content.select("#es-id-sidebar")).isEmpty();
            } else {
                assertThat(content.select("#es-id-sidebar")).hasSize(1);
                assertThat(content.selectFirst("#es-id-sidebar").attr("data-sidebar")).isEqualTo(userType.name());
            }
            assertThat(content.select("#es-id-fixture-sign-buttons")).hasSize(1);
            assertThat(content.children().last().id()).isEqualTo("es-id-fixture-sign-buttons");
        } else {
            assertThat(content.select("#es-id-sidebar-container.es-sidebar.d-flex")).hasSize(1);
            assertThat(content.select("#es-id-sidebar-container [data-sidebar]")).hasSize(2);
            if (workflowAvailable && documentAvailable) {
                assertThat(content.select("#es-id-admin-form-signs-actions")).hasSize(1);
                assertThat(content.children().last().id()).isEqualTo("es-id-admin-form-signs-actions");
            } else {
                assertThat(content.select("#es-id-admin-form-signs-actions")).isEmpty();
            }
        }
    }
}
