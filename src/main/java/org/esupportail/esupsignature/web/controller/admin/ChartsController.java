package org.esupportail.esupsignature.web.controller.admin;

import org.esupportail.esupsignature.dto.projection.chart.WorkflowDurationChartProjectionDto;
import org.esupportail.esupsignature.service.ChartsService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.time.LocalDate;
import java.time.Month;
import java.util.List;

@RequestMapping("/admin/charts")
@Controller
@PreAuthorize("hasRole('ROLE_ADMIN')")
public class ChartsController {

    private final ChartsService chartsService;

    public ChartsController(ChartsService chartsService) {
        this.chartsService = chartsService;
    }

    @ModelAttribute("adminMenu")
    String getCurrentMenu() {
        return "active";
    }

    @ModelAttribute("activeMenu")
    public String getActiveMenu() {
        return "charts";
    }

    @GetMapping
    public String index(Model model,
                        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
                        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
                        @RequestParam(defaultValue = "all") String workflowType,
                        @RequestParam(defaultValue = "false") boolean allDates,
                        @RequestHeader(value = "HX-Request", defaultValue = "false") boolean partial) {
        LocalDate today = LocalDate.now();
        LocalDate academicStart = LocalDate.of(today.getYear(), Month.SEPTEMBER, 1);
        if (today.isBefore(academicStart)) {
            academicStart = academicStart.minusYears(1);
        }
        if (!allDates && startDate == null) {
            startDate = academicStart;
        }
        if (!allDates && endDate == null) {
            endDate = academicStart.plusYears(1).minusDays(1);
        }
        if (allDates) {
            startDate = null;
            endDate = null;
        }
        model.addAttribute("startDate", startDate);
        model.addAttribute("endDate", endDate);
        model.addAttribute("workflowType", workflowType);
        List<WorkflowDurationChartProjectionDto> durations = List.of();
        model.addAttribute("signsByYears", "");
        model.addAttribute("distributionCharts", java.util.Map.of("status", "", "archive", "", "signatureLevel", ""));
        if (startDate != null && endDate != null && endDate.isBefore(startDate)) {
            model.addAttribute("durationError", "charts.workflowDuration.invalidDates");
        } else if (!List.of("all", "system", "users", "code").contains(workflowType)) {
            model.addAttribute("durationError", "charts.workflowDuration.invalidType");
        } else {
            durations = chartsService.getWorkflowDurations(startDate, endDate, workflowType);
            model.addAttribute("signsByYears", chartsService.getSignsByYears(startDate, endDate));
            model.addAttribute("distributionCharts", chartsService.getDistributions(startDate, endDate));
        }
        model.addAttribute("workflowDurationRows", durations);
        model.addAttribute("workflowDurationTotal", durations.stream()
                .mapToLong(WorkflowDurationChartProjectionDto::getDossiersReussis).sum());
        model.addAttribute("workflowDurations", chartsService.getWorkflowDurationChart(durations));
        if (partial) {
            return "admin/charts :: chartsContent";
        }
        return "admin/charts";
    }

}
