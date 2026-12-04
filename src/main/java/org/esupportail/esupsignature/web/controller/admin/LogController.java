package org.esupportail.esupsignature.web.controller.admin;

import org.esupportail.esupsignature.entity.Log;
import org.esupportail.esupsignature.entity.enums.BusinessActionType;
import org.esupportail.esupsignature.entity.enums.SignRequestStatus;
import org.esupportail.esupsignature.service.LogService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.domain.Sort.Direction;
import org.springframework.data.web.PageableDefault;
import org.springframework.data.web.SortDefault;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.time.LocalDate;
import java.util.Locale;
import java.util.Set;

@RequestMapping("/admin/logs")
@Controller
@PreAuthorize("hasRole('ROLE_ADMIN')")
public class LogController {

	private static final Set<String> SORT_FIELDS = Set.of("logDate", "signRequestId", "subject",
			"workflowName", "eppn", "eventType", "initialStatus", "finalStatus");

	private final LogService logService;

	public LogController(LogService logService) {
		this.logService = logService;
	}

	@ModelAttribute("adminMenu")
	public String getAdminMenu() {
		return "active";
	}

	@ModelAttribute("activeMenu")
	public String getActiveMenu() {
		return "logs";
	}

	@GetMapping
	public String list(
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateFilter,
			@RequestParam(defaultValue = "equal") String dateOperator,
			@RequestParam(required = false) Long requestIdFilter,
			@RequestParam(defaultValue = "") String subjectFilter,
			@RequestParam(defaultValue = "") String workflowFilter,
			@RequestParam(defaultValue = "") String eppnFilter,
			@RequestParam(defaultValue = "") String actionFilter,
			@RequestParam(defaultValue = "") String initialStatusFilter,
			@RequestParam(defaultValue = "") String finalStatusFilter,
			@SortDefault(value = "logDate", direction = Direction.DESC) @PageableDefault(size = 10) Pageable pageable,
			Model model) {
		Sort sort = Sort.by(pageable.getSort().stream()
				.filter(order -> SORT_FIELDS.contains(order.getProperty())).toList());
		if (sort.isUnsorted()) {
			sort = Sort.by(Direction.DESC, "logDate");
		}
		Pageable logPageable = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(),
				sort.and(Sort.by(Direction.DESC, "id")));
		Page<Log> logs = logService.getAdminLogs(dateFilter, dateOperator, requestIdFilter, subjectFilter,
				workflowFilter, eppnFilter, actionFilter, initialStatusFilter, finalStatusFilter, logPageable);
		model.addAttribute("logs", logs);
		model.addAttribute("logSortParams", sort.stream()
				.map(order -> order.getProperty() + "," + order.getDirection().name().toLowerCase(Locale.ROOT)).toList());
		model.addAttribute("dateFilter", dateFilter);
		model.addAttribute("dateOperator", dateOperator);
		model.addAttribute("requestIdFilter", requestIdFilter);
		model.addAttribute("subjectFilter", subjectFilter);
		model.addAttribute("workflowFilter", workflowFilter);
		model.addAttribute("eppnFilter", eppnFilter);
		model.addAttribute("actionFilter", actionFilter);
		model.addAttribute("initialStatusFilter", initialStatusFilter);
		model.addAttribute("finalStatusFilter", finalStatusFilter);
		model.addAttribute("actions", BusinessActionType.values());
		model.addAttribute("statuses", SignRequestStatus.values());
		return "admin/logs/list";
	}
}
