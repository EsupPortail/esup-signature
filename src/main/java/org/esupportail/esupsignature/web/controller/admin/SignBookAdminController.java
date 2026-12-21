package org.esupportail.esupsignature.web.controller.admin;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.dto.page.user.signbook.SignBookDateFilters;
import org.esupportail.esupsignature.dto.page.user.signbook.SignBookFullDto;
import org.esupportail.esupsignature.dto.projection.jpa.UserProjectionDto;
import org.esupportail.esupsignature.dto.ui.global.UiMessageDto;
import org.esupportail.esupsignature.dto.ui.global.UiSlimSelectDto;
import org.esupportail.esupsignature.entity.SignRequest;
import org.esupportail.esupsignature.entity.enums.SignRequestStatus;
import org.esupportail.esupsignature.repository.SignBookRepository;
import org.esupportail.esupsignature.service.FormService;
import org.esupportail.esupsignature.service.SignBookService;
import org.esupportail.esupsignature.service.TagService;
import org.esupportail.esupsignature.service.UserService;
import org.esupportail.esupsignature.service.WorkflowService;
import org.esupportail.esupsignature.service.utils.database.LikePatternUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.data.web.SortDefault;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

@RequestMapping("/admin/signbooks")
@Controller
@PreAuthorize("hasRole('ROLE_ADMIN')")
public class SignBookAdminController {

	private static final Logger logger = LoggerFactory.getLogger(SignBookAdminController.class);
	private final GlobalProperties globalProperties;

	@ModelAttribute("adminMenu")
	public String getAdminMenu() {
		return "active";
	}

	@ModelAttribute("activeMenu")
	public String getActiveMenu() {
		return "adminsignrequests";
	}

	private final FormService formService;
	private final UserService userService;
	private final WorkflowService workflowService;
	private final SignBookService signBookService;
	private final SignBookRepository signBookRepository;
	private final TagService tagService;

    public SignBookAdminController(FormService formService, UserService userService, WorkflowService workflowService, SignBookService signBookService, SignBookRepository signBookRepository, GlobalProperties globalProperties, TagService tagService) {
        this.formService = formService;
        this.userService = userService;
        this.workflowService = workflowService;
        this.signBookService = signBookService;
        this.signBookRepository = signBookRepository;
		this.globalProperties = globalProperties;
		this.tagService = tagService;
	}

	@GetMapping(value = {"", "/list-ws"}, produces = "text/html")
	public String list(@ModelAttribute("userEppn") String userEppn, @ModelAttribute("authUserEppn") String authUserEppn,
					   @RequestParam(value = "statusFilter", required = false) String statusFilter,
					   @RequestParam(value = "workflowFilter", required = false) String workflowFilter,
					   @RequestParam(value = "docTitleFilter", required = false) String docTitleFilter,
					   @RequestParam(value = "creatorFilter", required = false) String creatorFilter,
                           @RequestParam(value = "recipientsFilter", required = false) String recipientsFilter,
					   @RequestParam(value = "dateFilter", required = false) String dateFilter,
					   @RequestParam(value = "dateOperator", defaultValue = "equal") String dateOperator,
					   @RequestParam(value = "infiniteScrolling", required = false) Boolean infiniteScrolling,
					   @SortDefault(value = "createDate", direction = Sort.Direction.DESC) @PageableDefault(size = 10) Pageable pageable,
					   @RequestParam Map<String, String> requestParams, HttpServletRequest request, Model model) {
		Map<Long, Long> tagFilters = tagService.getColumnFilters(requestParams);
		model.addAttribute("tagColumns", tagService.getSignBookTagColumns(tagFilters));
		if(statusFilter != null && (statusFilter.isEmpty() || statusFilter.equals("all"))) {
			statusFilter = null;
		}
		if(workflowFilter != null && (workflowFilter.isEmpty() || workflowFilter.equals("all"))) {
			workflowFilter = null;
		}
		if(creatorFilter != null && (creatorFilter.isEmpty() || creatorFilter.equals("all"))) {
			creatorFilter = null;
		}
		if(docTitleFilter == null || (docTitleFilter.isEmpty() || docTitleFilter.equals("all"))) {
			docTitleFilter = "";
		}
		boolean effectiveInfiniteScrolling = Boolean.TRUE.equals(globalProperties.getInfiniteScrolling());
		if (infiniteScrolling != null) {
			effectiveInfiniteScrolling = infiniteScrolling;
		}
		model.addAttribute("infiniteScrolling", effectiveInfiniteScrolling);
		model.addAttribute("adminSignBooks", true);
		model.addAttribute("signbooksMode", "admin");
		boolean rowsOnly = request.getServletPath().endsWith("/list-ws");
		if(effectiveInfiniteScrolling && !rowsOnly) {
			model.addAttribute("signBooks", new PageImpl<SignBookFullDto>(new ArrayList<>(), pageable, 1));
		} else {
			Page<SignBookFullDto> signBooks = signBookService.getAllSignBookListItems(userEppn, statusFilter, recipientsFilter, workflowFilter, docTitleFilter, creatorFilter, dateFilter, dateOperator, SignBookDateFilters.fromRequest(requestParams), pageable, tagService.getTagFilterBranches(tagFilters));
			model.addAttribute("signBooks", signBooks);
		}
		model.addAttribute("statusFilter", statusFilter);
		if (rowsOnly) {
			return "user/signbooks/includes/list-elem";
		}
		model.addAttribute("nbEmpty", signBookService.countEmpty(userEppn));
		model.addAttribute("statuses", SignRequestStatus.activeValues());
		model.addAttribute("forms", formService.getAllForms(null, null));
		model.addAttribute("workflows", workflowService.getAllWorkflows(null));
		model.addAttribute("workflowFilter", workflowFilter);
		model.addAttribute("creatorFilter", creatorFilter);
        model.addAttribute("recipientsFilter", recipientsFilter);
		if(!"%".equals(docTitleFilter)) model.addAttribute("docTitleFilter", docTitleFilter);
		model.addAttribute("dateFilter", dateFilter);
		model.addAttribute("dateOperator", dateOperator);
		model.addAttribute("dateFilterParams", requestParams);
		model.addAttribute("workflowNames", signBookRepository.findAllWorkflowNames());
		model.addAttribute("creators", signBookService.searchCreators(userEppn, true, null, null, creatorFilter));
		model.addAttribute("participants", signBookService.searchParticipants(userEppn, true, null, null, recipientsFilter));
        model.addAttribute("participantSearchPath", "/admin/signbooks/participant-search");
        model.addAttribute("creatorSearchPath", "/admin/signbooks/creator-search");
		model.addAttribute("creatorEmail", true);
		return "user/signbooks/list";
	}

    @GetMapping("/participant-search")
    public String searchParticipants(@ModelAttribute("userEppn") String userEppn,
                                     @RequestParam(defaultValue = "") String searchString,
                                     @RequestParam(required = false) String recipientsFilter, Model model) {
        model.addAttribute("participants", signBookService.searchParticipants(userEppn, true, null, searchString, recipientsFilter));
        model.addAttribute("recipientsFilter", recipientsFilter);
        return "user/signbooks/includes/participant-filter :: options";
    }

    @GetMapping("/creator-search")
    public String searchCreators(@ModelAttribute("userEppn") String userEppn,
                                 @RequestParam(defaultValue = "") String searchString,
                                 @RequestParam(required = false) String creatorFilter, Model model) {
        model.addAttribute("creators", signBookService.searchCreators(userEppn, true, null, searchString, creatorFilter));
        model.addAttribute("creatorFilter", creatorFilter);
        model.addAttribute("creatorEmail", true);
        return "user/signbooks/includes/creator-filter :: options";
    }

	@GetMapping("/workflowNames")
	@ResponseBody
	public List<String> workflows(@RequestParam(value = "searchString", required = false) String searchString) {
		return signBookRepository.findAllWorkflowNamesByName(searchString == null ? null : LikePatternUtils.containsPattern(searchString.toLowerCase(Locale.ROOT)));
	}

	@GetMapping("/creators")
	@ResponseBody
	public Object[] creators() {
		List<UiSlimSelectDto> slimSelectDtos = new ArrayList<>();
		slimSelectDtos.add(new UiSlimSelectDto("Tout", ""));
		for(UserProjectionDto userProjectionDto : userService.getAllUsersDto()) {
			slimSelectDtos.add(new UiSlimSelectDto(userProjectionDto.getFirstname() + " " + userProjectionDto.getName(), userProjectionDto.getEmail()));
		}
		return slimSelectDtos.toArray();
	}

	@GetMapping(value = "/{id}")
	public String show(@ModelAttribute("userEppn") String userEppn, @ModelAttribute("authUserEppn") String authUserEppn, @PathVariable("id") Long id, HttpServletRequest httpServletRequest, RedirectAttributes redirectAttributes) {
		SignRequest signRequest = signBookService.search(id);
		if(signRequest != null) {
			return "redirect:/admin/signrequests/" + signRequest.getId();
		}
		redirectAttributes.addFlashAttribute("message", new UiMessageDto("error", "Demande non trouvée"));
		return "redirect:" + httpServletRequest.getHeader(HttpHeaders.REFERER);
	}

	@GetMapping(value = "/search")
	public String search(@ModelAttribute("userEppn") String userEppn, @ModelAttribute("authUserEppn") String authUserEppn, @RequestParam("id") Long id, HttpServletRequest httpServletRequest, RedirectAttributes redirectAttributes) {
		SignRequest signRequest = signBookService.search(id);
		if(signRequest != null) {
			return "redirect:/admin/signrequests/" + signRequest.getId();
		}
		redirectAttributes.addFlashAttribute("message", new UiMessageDto("error", "Demande non trouvée"));
		return "redirect:" + httpServletRequest.getHeader(HttpHeaders.REFERER);
	}

	@PostMapping(value = "/delete-multiple", consumes = {"application/json"})
	@ResponseBody
	public ResponseEntity<Boolean> deleteMultiple(@ModelAttribute("authUserEppn") String authUserEppn, @RequestBody List<Long> ids, RedirectAttributes redirectAttributes) {
		for(Long id : ids) {
				signBookService.delete(id, authUserEppn);
		}
		redirectAttributes.addFlashAttribute("message", new UiMessageDto("info", "Suppression effectuée"));
		return new ResponseEntity<>(true, HttpStatus.OK);
	}

	@PostMapping(value = "/restore-multiple", consumes = {"application/json"})
	@ResponseBody
	public ResponseEntity<Boolean> restoreMultiple(@ModelAttribute("authUserEppn") String authUserEppn, @RequestBody List<Long> ids, RedirectAttributes redirectAttributes) {
		for(Long id : ids) {
			signBookService.restore(id, authUserEppn);
		}
		redirectAttributes.addFlashAttribute("message", new UiMessageDto("info", "Restauration effectuée"));
		return new ResponseEntity<>(true, HttpStatus.OK);
	}

	@DeleteMapping(value = "/{id}", produces = "text/html")
	public String delete(@ModelAttribute("authUserEppn") String authUserEppn, @PathVariable("id") Long id, HttpServletRequest httpServletRequest, RedirectAttributes redirectAttributes) {
		signBookService.delete(id, authUserEppn);
		redirectAttributes.addFlashAttribute("message", new UiMessageDto("info", "Suppression effectuée"));
		return "redirect:" + httpServletRequest.getHeader(HttpHeaders.REFERER);
	}

	@PostMapping(value = "/restore/{id}", produces = "text/html")
	public String restore(@ModelAttribute("authUserEppn") String authUserEppn, @PathVariable("id") Long id, RedirectAttributes redirectAttributes) {
		signBookService.restore(id, authUserEppn);
		redirectAttributes.addFlashAttribute("message", new UiMessageDto("info", "Restauration effectuée"));
		return "redirect:/admin/signbooks/" + id;
	}

    @GetMapping(value = "/download-multiple", produces = "application/zip")
    @ResponseBody
    public void downloadMultiple(@ModelAttribute("authUserEppn") String authUserEppn, @RequestParam List<Long> ids, HttpServletResponse httpServletResponse) throws IOException {
        try {
            signBookService.getMultipleSignedDocuments(ids, httpServletResponse);
            httpServletResponse.setStatus(HttpServletResponse.SC_OK);
            httpServletResponse.flushBuffer();
        } catch (Exception e) {
            logger.error("error while downloading multiple documents " + ids.stream().map(String::valueOf).collect(Collectors.joining(",")) , e);
            httpServletResponse.sendError(404);
        }
    }
}
