package org.esupportail.esupsignature.web.controller.user;

import org.esupportail.esupsignature.dto.ui.global.UiSearchResult;
import org.esupportail.esupsignature.dto.ui.global.UiSlimSelectDto;
import org.esupportail.esupsignature.entity.Form;
import org.esupportail.esupsignature.entity.Workflow;
import org.esupportail.esupsignature.service.FormService;
import org.esupportail.esupsignature.service.SignBookService;
import org.esupportail.esupsignature.service.WorkflowService;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.thymeleaf.context.Context;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

import java.util.List;
import java.util.Locale;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class HomeSearchEscapingTest {
    @Test
    void suggestionsEscapeAllTitlesWithoutChangingTheirTextOrValue() {
        String title = "Titre <b>document</b> & \"exemple\"";
        SignBookService signBookService = mock(SignBookService.class);
        WorkflowService workflowService = mock(WorkflowService.class);
        FormService formService = mock(FormService.class);
        Workflow workflow = new Workflow();
        workflow.setDescription(title);
        Form form = new Form();
        form.setTitle(title);
        when(signBookService.getAllDocTitles("owner", "Titre")).thenReturn(List.of(title));
        when(workflowService.getWorkflowsByUser("owner", "owner")).thenReturn(Set.of(workflow));
        when(formService.getFormsByUser("owner", "owner")).thenReturn(List.of(form));
        HomeController homeController = new HomeController(null, null, formService, workflowService, null,
                signBookService, null, null, null, null, null, null, null, null);
        List<UiSlimSelectDto> results = homeController.searchDocTitles("owner", "owner", "Titre");
        assertThat(results).hasSize(3);
        for (UiSlimSelectDto result : results) {
            assertThat(result.getText()).isEqualTo(title);
            assertThat(result.getValue()).isEqualTo(title);
            Document document = Jsoup.parseBodyFragment(result.getHtml());
            assertThat(document.body().text()).isEqualTo(title);
            assertThat(document.select("b")).isEmpty();
            assertThat(document.body().children()).hasSize(1);
            assertThat(document.select("i")).hasSize(1);
        }
        assertThat(homeController.searchDocTitles("owner", "owner", " ")).isEmpty();
    }

    @Test
    void currentSearchFragmentRendersTitleAsText() {
        String title = "Titre <b>document</b> & \"exemple\"";
        UiSearchResult result = new UiSearchResult();
        result.setType("workflow");
        result.setTitle(title);
        result.setUrl("/user/workflows/7");
        ClassLoaderTemplateResolver classLoaderTemplateResolver = new ClassLoaderTemplateResolver();
        classLoaderTemplateResolver.setPrefix("templates/");
        classLoaderTemplateResolver.setSuffix(".html");
        SpringTemplateEngine springTemplateEngine = new SpringTemplateEngine();
        springTemplateEngine.setTemplateResolver(classLoaderTemplateResolver);
        ResourceBundleMessageSource messageSource = new ResourceBundleMessageSource();
        messageSource.setBasename("i18n/messages");
        messageSource.setDefaultEncoding("UTF-8");
        springTemplateEngine.setTemplateEngineMessageSource(messageSource);
        Context context = new Context(Locale.FRENCH);
        context.setVariable("results", List.of(result));
        Document document = Jsoup.parse(springTemplateEngine.process("user/home/includes/search-results", context));
        assertThat(document.select("h4 a").text()).isEqualTo(title);
        assertThat(document.select("h4 b")).isEmpty();
        assertThat(document.select("article").attr("data-search-title")).isEqualTo(title);
    }
}
