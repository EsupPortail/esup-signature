package org.esupportail.esupsignature.service.scheduler;

import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationHandler;
import io.micrometer.observation.ObservationRegistry;
import org.esupportail.esupsignature.config.GlobalProperties;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.annotation.SchedulingConfigurer;
import org.springframework.scheduling.config.ScheduledTaskRegistrar;
import org.springframework.scheduling.support.ScheduledTaskObservationContext;
import org.springframework.stereotype.Component;

import java.lang.reflect.Method;
import java.util.Collections;
import java.util.Map;
import java.util.TreeMap;

@Component
public class ScheduledTaskActivity implements SchedulingConfigurer, ObservationHandler<ScheduledTaskObservationContext> {

    private final Map<String, Scheduled> schedules = new TreeMap<>();
    private final Map<String, TaskActivity> activities = new TreeMap<>();
    private final GlobalProperties globalProperties;
    private final boolean schedulingEnabled;

    public ScheduledTaskActivity(GlobalProperties globalProperties,
                                 @Value("${app.scheduling.enable:true}") boolean schedulingEnabled) {
        this.globalProperties = globalProperties;
        this.schedulingEnabled = schedulingEnabled;
        for (Method method : ScheduledTaskService.class.getDeclaredMethods()) {
            Scheduled scheduled = method.getAnnotation(Scheduled.class);
            if (scheduled != null) {
                schedules.put(method.getName(), scheduled);
                activities.put(method.getName(), new TaskActivity());
            }
        }
    }

    @Override
    public void configureTasks(ScheduledTaskRegistrar registrar) {
        ObservationRegistry registry = registrar.getObservationRegistry();
        if (registry == null || registry == ObservationRegistry.NOOP) {
            registry = ObservationRegistry.create();
            registrar.setObservationRegistry(registry);
        }
        registry.observationConfig().observationHandler(this);
    }

    @Override
    public boolean supportsContext(Observation.Context context) {
        return context instanceof ScheduledTaskObservationContext scheduledContext
                && ScheduledTaskService.class.equals(scheduledContext.getTargetClass());
    }

    @Override
    public void onStart(ScheduledTaskObservationContext context) {
        String name = context.getMethod().getName();
        TaskActivity activity = activities.get(name);
        if (activity != null && isEnabled(name) && activity.start()) {
            context.put(TaskActivity.class, activity);
        }
    }

    @Override
    public void onStop(ScheduledTaskObservationContext context) {
        TaskActivity activity = context.get(TaskActivity.class);
        if (activity != null) {
            if (context.getError() != null || !context.isComplete()) {
                activity.markFailed();
            }
            activity.finish();
        }
    }

    public boolean isEnabled(String name) {
        if (!schedulingEnabled) {
            return false;
        }
        return switch (name) {
            case "scanAllSignbooksToArchive", "scanAllSignbooksToClean" ->
                    Boolean.TRUE.equals(globalProperties.getEnableScheduledCleanup());
            case "cleanAllSignRequestDocuments" -> globalProperties.getDocumentsHistoryDelay() > -1;
            case "anonymizeUsers" -> globalProperties.getDelayBeforeAnonymization() != null
                    && globalProperties.getDelayBeforeAnonymization() > 0;
            case "cleanWarningReadSignRequests" -> globalProperties.getNbDaysBeforeDeleting() > -1;
            default -> true;
        };
    }

    public Map<String, Scheduled> getSchedules() {
        return Collections.unmodifiableMap(schedules);
    }

    public Map<String, TaskActivity.Snapshot> getActivities() {
        Map<String, TaskActivity.Snapshot> snapshots = new TreeMap<>();
        activities.forEach((name, activity) -> snapshots.put(name, activity.snapshot()));
        return snapshots;
    }
}
