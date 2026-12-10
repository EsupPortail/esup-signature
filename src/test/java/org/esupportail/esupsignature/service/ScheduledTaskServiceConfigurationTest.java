package org.esupportail.esupsignature.service;

import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.repository.SignBookRepository;
import org.esupportail.esupsignature.repository.SignRequestRepository;
import org.esupportail.esupsignature.service.security.otp.OtpService;
import org.esupportail.esupsignature.service.mail.EmailAlertService;
import org.esupportail.esupsignature.service.utils.upgrade.UpgradeService;
import org.esupportail.esupsignature.repository.SignRequestCommentReadStateRepository;
import org.esupportail.esupsignature.service.scheduler.ScheduledTaskActivity;
import org.esupportail.esupsignature.service.scheduler.ScheduledTaskService;
import org.esupportail.esupsignature.service.scheduler.TaskActivity;
import org.esupportail.esupsignature.service.scheduler.TaskService;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.scheduling.annotation.ScheduledAnnotationBeanPostProcessor;
import org.springframework.scheduling.config.ScheduledTask;
import org.springframework.scheduling.config.Task;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;

class ScheduledTaskServiceConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(ScheduledTaskService.class, ScheduledTaskActivity.class)
            .withInitializer(context -> {
                context.getBeanFactory().registerSingleton("emailAlertService", mock(EmailAlertService.class));
                context.getBeanFactory().registerSingleton("globalProperties", mock(GlobalProperties.class));
                context.getBeanFactory().registerSingleton("signBookRepository", mock(SignBookRepository.class));
                context.getBeanFactory().registerSingleton("signBookService", mock(SignBookService.class));
                context.getBeanFactory().registerSingleton("taskService", mock(TaskService.class));
                context.getBeanFactory().registerSingleton("workflowService", mock(WorkflowService.class));
                context.getBeanFactory().registerSingleton("userService", mock(UserService.class));
                context.getBeanFactory().registerSingleton("signRequestRepository", mock(SignRequestRepository.class));
                context.getBeanFactory().registerSingleton("otpService", mock(OtpService.class));
                context.getBeanFactory().registerSingleton("upgradeService", mock(UpgradeService.class));
                context.getBeanFactory().registerSingleton("signRequestService", mock(SignRequestService.class));
                context.getBeanFactory().registerSingleton("signRequestCommentReadStateRepository", mock(SignRequestCommentReadStateRepository.class));
                context.getBeanFactory().registerSingleton("signRequestCommentNotificationService", mock(SignRequestCommentNotificationService.class));
            });

    @Test
    void schedulingCanBeDisabledForTests() {
        runner.withPropertyValues("app.scheduling.enable=false").run(context -> {
            assertThat(context).hasNotFailed().doesNotHaveBean(ScheduledTaskService.class)
                    .doesNotHaveBean(ScheduledAnnotationBeanPostProcessor.class);
        });
    }

    @Test
    void schedulingRemainsEnabledByDefault() {
        runner.run(context -> {
            assertThat(context).hasNotFailed().hasSingleBean(ScheduledTaskService.class);
            assertThat(context.getBean(ScheduledAnnotationBeanPostProcessor.class).getScheduledTasks()).isNotEmpty();
        });
    }

    @Test
    void tracksRealScheduledInvocationsAndFailures() {
        runner.run(context -> {
            ScheduledTaskActivity scheduledTaskActivity = context.getBean(ScheduledTaskActivity.class);
            Runnable checkVersion = context.getBean(ScheduledAnnotationBeanPostProcessor.class).getScheduledTasks()
                    .stream().filter(task -> task.toString().endsWith(".checkVersion"))
                    .map(ScheduledTask::getTask).map(Task::getRunnable)
                    .findFirst().orElseThrow();

            checkVersion.run();
            TaskActivity.Snapshot completed = scheduledTaskActivity.getActivities().get("checkVersion");
            assertThat(completed.getStatus()).isEqualTo(TaskActivity.Status.completed);
            assertThat(completed.getDurationMillis()).isNotNegative();

            doThrow(new IllegalStateException()).when(context.getBean(UpgradeService.class)).checkVersion();
            assertThatThrownBy(checkVersion::run).isInstanceOf(IllegalStateException.class);
            assertThat(scheduledTaskActivity.getActivities().get("checkVersion").getStatus())
                    .isEqualTo(TaskActivity.Status.failed);
        });
    }
}
