package org.esupportail.esupsignature.web.template;

import org.esupportail.esupsignature.dto.ui.global.UiUserLookupDto;
import org.esupportail.esupsignature.dto.ui.global.WsAccessTokenViewDto;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.parser.Parser;
import org.junit.jupiter.api.Test;
import org.thymeleaf.context.Context;
import org.thymeleaf.context.WebContext;
import org.thymeleaf.web.servlet.JakartaServletWebApplication;
import org.springframework.mock.web.MockServletContext;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class AccessAndFavoritesTemplateTest {

    @Test
    void tokenAdministrationUsesOnlyDtoFieldsIncludingAssignedWorkflows() throws Exception {
        WsAccessTokenViewDto token = new WsAccessTokenViewDto();
        token.setId(42L);
        token.setAppName("Application");
        token.setToken("synthetic-token");
        token.getWorkflows().add(new WsAccessTokenViewDto.WorkflowDto(7L, "Workflow"));
        MockServletContext mockServletContext = new MockServletContext();
        WebContext context = new WebContext(JakartaServletWebApplication.buildApplication(mockServletContext)
                .buildExchange(new MockHttpServletRequest(mockServletContext), new MockHttpServletResponse()));
        context.setVariables(Map.of("hasGlobalToken", false, "wsAccessTokens", List.of(token),
                "workflows", token.getWorkflows()));
        Document template = Jsoup.parse(Files.readString(Path.of("src/main/resources/templates/admin/ws-access-token/list.html")), "", Parser.xmlParser());
        String source = template.selectFirst(".alert-warning").outerHtml() + template.selectFirst("table").outerHtml();
        Document rendered = Jsoup.parse(ContentLayoutTestSupport.render(source, context));

        assertThat(rendered.select(".alert-warning")).hasSize(1);
        assertThat(rendered.select("a[href='/admin/workflows/update/7']")).hasSize(1);
        assertThat(rendered.select("select[name=workflowIds] option[value=7][selected]")).hasSize(1);
    }

    @Test
    void favoriteSettingsRenderOrderedDtosAndMissingDates() throws Exception {
        UiUserLookupDto recent = new UiUserLookupDto("recent@example.invalid", "Recent", "Zulu", "");
        recent.setId(1L);
        UiUserLookupDto undated = new UiUserLookupDto("undated@example.invalid", "Undated", "Alpha", "");
        undated.setId(2L);
        Map<UiUserLookupDto, Date> favorites = new LinkedHashMap<>();
        favorites.put(recent, new Date(1000));
        favorites.put(undated, null);
        Context context = new Context();
        context.setVariable("userProperties", favorites);
        Document template = Jsoup.parse(Files.readString(Path.of("src/main/resources/templates/user/users/properties.html")), "", Parser.xmlParser());
        Document rendered = Jsoup.parse(ContentLayoutTestSupport.render(template.selectFirst("table").outerHtml(), context));

        assertThat(rendered.select("tbody tr td:first-child span").eachText()).containsExactly("Recent Zulu", "Undated Alpha");
        assertThat(rendered.select("form[action='/user/users/delete-user-propertie/2']")).hasSize(1);
    }
}
