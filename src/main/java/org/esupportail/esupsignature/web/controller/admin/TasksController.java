package org.esupportail.esupsignature.web.controller.admin;

import org.esupportail.esupsignature.dto.ui.global.UiMessageDto;
import org.esupportail.esupsignature.service.scheduler.ScheduledTaskActivity;
import org.esupportail.esupsignature.service.scheduler.TaskActivity;
import org.esupportail.esupsignature.service.scheduler.TaskService;
import org.esupportail.esupsignature.service.scheduler.TaskService.Task;
import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.Arrays;
import java.util.Map;
import java.util.function.Predicate;
import java.util.stream.Stream;

@RequestMapping("/admin/tasks")
@Controller
@PreAuthorize("hasRole('ROLE_ADMIN')")
public class TasksController {

    @ModelAttribute("adminMenu")
    String getCurrentMenu() {
        return "active";
    }

    @ModelAttribute("activeMenu")
    public String getActiveMenu() {
        return "tasks";
    }

    private final TaskService taskService;
    private final ScheduledTaskActivity scheduledTaskActivity;
    private final MessageSource messageSource;

    public TasksController(TaskService taskService, ScheduledTaskActivity scheduledTaskActivity, MessageSource messageSource) {
        this.taskService = taskService;
        this.scheduledTaskActivity = scheduledTaskActivity;
        this.messageSource = messageSource;
    }

    @GetMapping
    public String scheduler(Model model) {
        Map<Task, TaskActivity.Snapshot> tasks = taskService.getActivities();
        Map<String, TaskActivity.Snapshot> scheduledTasks = scheduledTaskActivity.getActivities();
        model.addAttribute("tasks", tasks);
        model.addAttribute("statusColors", Map.of("running", "text-bg-primary", "stopping", "text-bg-warning",
                "completed", "text-bg-success", "failed", "text-bg-danger"));
        model.addAttribute("scheduledTasks", scheduledTasks);
        model.addAttribute("schedules", scheduledTaskActivity.getSchedules());
        model.addAttribute("unavailableTasks", tasks.keySet().stream().filter(Predicate.not(taskService::isAvailable)).toList());
        model.addAttribute("disabledSchedules", scheduledTasks.keySet().stream().filter(Predicate.not(scheduledTaskActivity::isEnabled)).toList());
        model.addAttribute("activeCount", Stream.concat(tasks.values().stream(), scheduledTasks.values().stream())
                .filter(activity -> activity.getStatus() == TaskActivity.Status.running
                        || activity.getStatus() == TaskActivity.Status.stopping).count());
        model.addAttribute("failedCount", Stream.concat(tasks.values().stream(), scheduledTasks.values().stream())
                .filter(activity -> activity.getStatus() == TaskActivity.Status.failed).count());
        return "admin/tasks";
    }

    @PostMapping("/run-{action}")
    public String run(@PathVariable String action, RedirectAttributes redirectAttributes) {
        Task task = findTask(action);
        if (taskService.isAvailable(task)) {
            switch (task) {
                case archive -> taskService.initArchive();
                case clean -> taskService.initCleanning("system");
                case cleanUploadingSignBooks -> taskService.initCleanUploadingSignBooks();
                case dssRefresh -> taskService.initDssRefresh();
                default -> throw new ResponseStatusException(HttpStatus.NOT_FOUND);
            }
            addMessage(redirectAttributes, "admin.tasks.startRequested");
        } else {
            addMessage(redirectAttributes, "admin.tasks.status.disabled");
        }
        return "redirect:/admin/tasks";
    }

    @PostMapping("/stop-{action}")
    public String stop(@PathVariable String action, RedirectAttributes redirectAttributes) {
        Task task = findTask(action);
        if (taskService.requestStop(task)) {
            addMessage(redirectAttributes, "admin.tasks.stopRequested");
        }
        return "redirect:/admin/tasks";
    }

    private Task findTask(String action) {
        return Arrays.stream(Task.values())
                .filter(task -> action.equals(task.getAction()))
                .findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    private void addMessage(RedirectAttributes redirectAttributes, String key) {
        redirectAttributes.addFlashAttribute("message",
                new UiMessageDto("info", messageSource.getMessage(key, null, LocaleContextHolder.getLocale())));
    }
}
