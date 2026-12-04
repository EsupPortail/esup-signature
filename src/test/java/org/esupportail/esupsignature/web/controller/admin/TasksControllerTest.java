package org.esupportail.esupsignature.web.controller.admin;

import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.service.scheduler.ScheduledTaskActivity;
import org.esupportail.esupsignature.service.scheduler.TaskActivity;
import org.esupportail.esupsignature.service.scheduler.TaskService;
import org.esupportail.esupsignature.service.scheduler.TaskService.Task;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletContext;
import org.springframework.ui.ExtendedModelMap;
import org.thymeleaf.context.WebContext;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;
import org.thymeleaf.web.servlet.JakartaServletWebApplication;

import java.util.Locale;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class TasksControllerTest {

    @Test
    void rendersExecutionStatesAndAvailableCommands() {
        TaskActivity archiving = new TaskActivity();
        archiving.start();
        TaskActivity draftCleanup = new TaskActivity();
        draftCleanup.run(draftCleanup::markFailed);
        TaskService taskService = mock(TaskService.class);
        when(taskService.getActivities()).thenReturn(Map.of(
                Task.archive, archiving.snapshot(),
                Task.cleanUploadingSignBooks, draftCleanup.snapshot(),
                Task.dssRefresh, new TaskActivity().snapshot()));
        when(taskService.isAvailable(Task.archive)).thenReturn(true);
        when(taskService.isAvailable(Task.cleanUploadingSignBooks)).thenReturn(true);

        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("i18n/messages");
        messages.setDefaultEncoding("UTF-8");
        messages.setFallbackToSystemLocale(false);
        ScheduledTaskActivity scheduledTaskActivity = new ScheduledTaskActivity(new GlobalProperties(), false);
        ExtendedModelMap model = new ExtendedModelMap();
        String view = new TasksController(taskService, scheduledTaskActivity, messages).scheduler(model);

        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.setTemplateResolver(resolver);
        engine.setTemplateEngineMessageSource(messages);

        MockServletContext servletContext = new MockServletContext();
        MockHttpServletRequest request = new MockHttpServletRequest(servletContext);
        request.setContextPath("/signature");
        WebContext context = new WebContext(JakartaServletWebApplication.buildApplication(servletContext)
                .buildExchange(request, new MockHttpServletResponse()), Locale.FRENCH, model);
        Document document = Jsoup.parse(engine.process(view, Set.of("#es-tasks-content"), context));

        assertThat(document.select("#es-tasks-active dd").text()).isEqualTo("1");
        assertThat(document.select("#es-tasks-failed dd").text()).isEqualTo("1");
        assertThat(document.select("#es-tasks-planned dd").text()).isEqualTo("0");
        assertThat(document.select("#es-tasks-stop-archive").parents().select("form").attr("action"))
                .isEqualTo("/signature/admin/tasks/stop-archive");
        assertThat(document.select("#es-tasks-run-clean-uploading-sign-books")).hasSize(1);
        assertThat(document.select("#es-tasks-run-dss-refresh")).isEmpty();
        assertThat(document.select("#es-tasks-workers time")).hasSize(2);
        assertThat(document.select("#es-tasks-scheduled tbody tr")).hasSize(scheduledTaskActivity.getSchedules().size());
        assertThat(document.select("#es-tasks-scheduled tbody").text()).contains("Toutes les 30 s", "Désactivée");
    }
}
