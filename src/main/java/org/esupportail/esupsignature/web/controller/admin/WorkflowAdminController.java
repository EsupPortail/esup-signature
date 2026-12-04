package org.esupportail.esupsignature.web.controller.admin;

import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.context.MessageSource;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.commons.io.IOUtils;
import org.apache.commons.lang3.BooleanUtils;
import org.esupportail.esupsignature.dto.page.admin.AdminWorkflowListViewDto;
import org.esupportail.esupsignature.dto.page.admin.AdminWorkflowUpdateViewDto;
import org.esupportail.esupsignature.dto.ui.global.UiMessageDto;
import org.esupportail.esupsignature.dto.ui.global.UiGlobalPropertiesDto.ExternalSignatureParamsDto;
import org.esupportail.esupsignature.dto.ws.RecipientWsDto;
import org.esupportail.esupsignature.dto.ws.WorkflowStepDto;
import org.esupportail.esupsignature.entity.Tag;
import org.esupportail.esupsignature.entity.User;
import org.esupportail.esupsignature.entity.Workflow;
import org.esupportail.esupsignature.entity.WorkflowStep;
import org.esupportail.esupsignature.entity.enums.*;
import org.esupportail.esupsignature.exception.EsupSignatureException;
import org.esupportail.esupsignature.exception.EsupSignatureFsException;
import org.esupportail.esupsignature.exception.EsupSignatureRuntimeException;
import org.esupportail.esupsignature.service.*;
import org.esupportail.esupsignature.service.security.PreAuthorizeService;
import org.esupportail.esupsignature.service.ui.UiFetchService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.io.InputStream;
import java.util.*;

@RequestMapping({"/manager/workflows", "/admin/workflows"})
@Controller
public class WorkflowAdminController {

	private static final Logger logger = LoggerFactory.getLogger(WorkflowAdminController.class);

    @ModelAttribute("activeMenu")
	public String getActiveMenu() {
		return "workflows";
	}

	private final TargetService targetService;
	private final UserService userService;
	private final RecipientService recipientService;
	private final SignBookService signBookService;
	private final WorkflowService workflowService;
	private final WorkflowStepService workflowStepService;
	private final CertificatService certificatService;
	private final PreAuthorizeService preAuthorizeService;
	private final List<ExternalAuth> externalAuths;
	private final UiFetchService uiFetchService;
	private final TagService tagService;
	private final ChartsService chartsService;
    private final MessageSource messageSource;

	public WorkflowAdminController(TargetService targetService, UserService userService, RecipientService recipientService, SignBookService signBookService, WorkflowService workflowService, WorkflowStepService workflowStepService, CertificatService certificatService, PreAuthorizeService preAuthorizeService, List<ExternalAuth> externalAuths, UiFetchService uiFetchService, TagService tagService, ChartsService chartsService, MessageSource messageSource) {
		this.targetService = targetService;
		this.userService = userService;
		this.recipientService = recipientService;
		this.signBookService = signBookService;
		this.workflowService = workflowService;
		this.workflowStepService = workflowStepService;
		this.certificatService = certificatService;
		this.preAuthorizeService = preAuthorizeService;
        this.externalAuths = externalAuths;
		this.uiFetchService = uiFetchService;
		this.tagService = tagService;
		this.chartsService = chartsService;
        this.messageSource = messageSource;
    }

	@GetMapping
	public String list(@ModelAttribute("authUserEppn") String authUserEppn,
                       @RequestParam(name = "displayWorkflowType", required = false) DisplayWorkflowType displayWorkflowType,
                       @RequestParam(name = "selectedTags", required = false) List<Long> selectedTagsIds,
                       Model model, HttpServletRequest httpServletRequest) {
		String path = httpServletRequest.getRequestURI();
		String workflowRole = path.startsWith("/admin") ? "admin" : "manager";
		List<Tag> selectedTags = new ArrayList<>();
		if(selectedTagsIds != null && !selectedTagsIds.isEmpty()) {
			for(Long tagId : selectedTagsIds) {
				selectedTags.add(tagService.getById(tagId));
			}
		}
		AdminWorkflowListViewDto view = uiFetchService.buildAdminWorkflowListView(authUserEppn, workflowRole, displayWorkflowType, selectedTags);
		model.addAttribute("displayWorkflowType", view.displayWorkflowType());
		model.addAttribute("workflowRole", view.workflowRole());
		model.addAttribute("workflows", view.workflows());
		model.addAttribute("roles", view.roles());
		model.addAttribute("allTags", view.allTags());
        model.addAttribute("parentTagIds", tagService.getParentTagIds());
		model.addAttribute("selectedTagIds", view.selectedTagIds());
        return "admin/workflows/list";
	}

    @GetMapping(value = "/targets/{id}")
	@PreAuthorize("@preAuthorizeService.workflowManager(#id, #authUserEppn) || hasRole('ROLE_ADMIN')")
    public String targets(@ModelAttribute("authUserEppn") String authUserEppn, @PathVariable("id") Long id, Model model, RedirectAttributes redirectAttributes, HttpServletRequest httpServletRequest) {
        String path = httpServletRequest.getRequestURI();
        if (!path.startsWith("/admin")) {
            model.addAttribute("workflowRole", "manager");
        } else if(userService.getRoles(authUserEppn).contains("ROLE_ADMIN")) {
            model.addAttribute("workflowRole", "admin");
        } else {
            redirectAttributes.addFlashAttribute("message", new UiMessageDto("error", "Accès non autorisé"));
            return "redirect:/admin/workflows";
        }
		model.addAttribute("workflow", uiFetchService.buildAdminWorkflowTargetsWorkflowView(id));
        return "admin/workflows/targets";
    }


    @GetMapping(value = "/steps/{id}")
	@PreAuthorize("@preAuthorizeService.workflowManager(#id, #authUserEppn) || hasRole('ROLE_ADMIN')")
	public String steps(@ModelAttribute("authUserEppn") String authUserEppn, @PathVariable("id") Long id, Model model, RedirectAttributes redirectAttributes, HttpServletRequest httpServletRequest) {
        String path = httpServletRequest.getRequestURI();
		if (!path.startsWith("/admin")) {
			model.addAttribute("workflowRole", "manager");
		} else if(userService.getRoles(authUserEppn).contains("ROLE_ADMIN")) {
			model.addAttribute("workflowRole", "admin");
		} else {
			redirectAttributes.addFlashAttribute("message", new UiMessageDto("error", "Accès non autorisé"));
			return "redirect:/admin/workflows";
		}
		model.addAttribute("fromAdmin", true);
		AdminWorkflowUpdateViewDto.WorkflowDto workflow = uiFetchService.buildAdminWorkflowTargetsWorkflowView(id);
		model.addAttribute("workflow", workflow);
		model.addAttribute("certificats", certificatService.getAllCertificatViews());
		model.addAttribute("sealCertificatPropertieses", certificatService.getCheckedSealCertificates());
	        model.addAttribute("allSteps", workflow.getWorkflowSteps());
		return "admin/workflows/steps";
	}

	@PostMapping(produces = "text/html")
	@PreAuthorize("@userService.canManageRole(#authUserEppn, #managerRole) || hasRole('ROLE_ADMIN')")
	public String create(@ModelAttribute("authUserEppn") String authUserEppn,
						 @RequestParam(name = "title") String title,
						 @RequestParam(name = "description") String description,
						 @RequestParam(name = "managerRole", required = false) String managerRole, RedirectAttributes redirectAttributes) {
		if(title == null) {
			title = description;
		}
		try {
			Workflow workflow = workflowService.createManagedWorkflow(title, description, authUserEppn, managerRole);
			if(userService.getRoles(authUserEppn).contains("ROLE_ADMIN")) {
				return "redirect:/admin/workflows/update/" + workflow.getId();
			} else {
				return "redirect:/manager/workflows/update/" + workflow.getId();
			}
		} catch (DataIntegrityViolationException dive) {
            redirectAttributes.addFlashAttribute("message", new UiMessageDto("error", "Un circuit possède déjà ce préfixe"));
		} catch (AccessDeniedException e) {
			throw e;
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("message", new UiMessageDto("error", e.getMessage()));
        }
        return "redirect:/admin/workflows";
    }

    @GetMapping(value = "/update/{id}")
	@PreAuthorize("@preAuthorizeService.workflowManager(#id, #authUserEppn) || hasRole('ROLE_ADMIN')")
    public String updateForm(@ModelAttribute("authUserEppn") String authUserEppn, @PathVariable("id") Long id, Model model, RedirectAttributes redirectAttributes, HttpServletRequest httpServletRequest) {
        String path = httpServletRequest.getRequestURI();
		String workflowRole;
		if (!path.startsWith("/admin")) {
			workflowRole = "manager";
		} else if(userService.getRoles(authUserEppn).contains("ROLE_ADMIN")) {
			workflowRole = "admin";
		} else {
			redirectAttributes.addFlashAttribute("message", new UiMessageDto("error", "Accès non autorisé"));
			return "redirect:/user";
		}
		AdminWorkflowUpdateViewDto view = uiFetchService.buildAdminWorkflowUpdateView(authUserEppn, workflowRole, id);
		model.addAttribute("workflowRole", view.getWorkflowRole());
		model.addAttribute("workflow", view.getWorkflow());
		model.addAttribute("externalAuths", externalAuths);
		model.addAttribute("nbWorkflowSignRequests", view.getNbWorkflowSignRequests());
		model.addAttribute("chartWorkflowSignBooksStatus", chartsService.getWorkflowSignBooksStatus(id));
		model.addAttribute("sourceTypes", DocumentIOType.values());
		model.addAttribute("targetTypes", DocumentIOType.values());
		model.addAttribute("shareTypes", ShareType.values());
		model.addAttribute("roles", view.getRoles());
		model.addAttribute("missingRoles", getMissingRoles(view.getWorkflow().getRoles(), view.getRoles()));
		model.addAttribute("missingDashboardRoles", getMissingRoles(view.getWorkflow().getDashboardRoles(), view.getRoles()));
		model.addAttribute("allTags", view.getAllTags());
        model.addAttribute("parentTagIds", tagService.getParentTagIds());
		model.addAttribute("selectedTagIds", view.getSelectedTagIds());
        return "admin/workflows/update";
    }

    @PutMapping(value = "/update")
    public String update(@ModelAttribute("authUserEppn") String authUserEppn,
						 @ModelAttribute Workflow workflow,
						 @RequestParam(value = "types", required = false) String[] types,
						 @RequestParam(required = false) List<String> viewersEmails,
						 @RequestParam(required = false) Set<String> managers,
						 @RequestParam(name = "missingRoles", required = false) Set<String> missingRoles,
						 @RequestParam(name = "removeMissingRoles", defaultValue = "false") boolean removeMissingRoles,
						 @RequestParam(name = "missingDashboardRoles", required = false) Set<String> missingDashboardRoles,
						 @RequestParam(name = "removeMissingDashboardRoles", defaultValue = "false") boolean removeMissingDashboardRoles,
						 RedirectAttributes redirectAttributes, HttpServletRequest httpServletRequest) {
		User user = userService.getByEppn(authUserEppn);
		if(preAuthorizeService.workflowManager(workflow.getId(), authUserEppn) || userService.getRoles(authUserEppn).contains("ROLE_ADMIN")) {
            Workflow updateWorkflow;
            try {
                updateWorkflow = workflowService.update(workflow, user, types, managers, authUserEppn, missingRoles, removeMissingRoles, missingDashboardRoles, removeMissingDashboardRoles);
            } catch (IllegalArgumentException exception) {
                redirectAttributes.addFlashAttribute("message", new UiMessageDto("danger", messageSource.getMessage(exception.getMessage(), null, LocaleContextHolder.getLocale())));
                String workflowRole = "manager";
                if (httpServletRequest.getRequestURI().startsWith("/admin")) {
                    workflowRole = "admin";
                }
                return "redirect:/" + workflowRole + "/workflows/update/" + workflow.getId();
            }
			workflowService.addViewers(updateWorkflow.getId(), viewersEmails);
			if(httpServletRequest.getRequestURI().contains("/manager/") && preAuthorizeService.workflowManager(workflow.getId(), authUserEppn)) {
				return "redirect:/manager/workflows/update/" + updateWorkflow.getId();
			} else if(userService.getRoles(authUserEppn).contains("ROLE_ADMIN")) {
				return "redirect:/admin/workflows/update/" + updateWorkflow.getId();
			}
		}
		redirectAttributes.addFlashAttribute("message", new UiMessageDto("error", "Accès non autorisé"));
		return "redirect:/user";
    }

	private Set<String> getMissingRoles(Collection<String> workflowRoles, Collection<String> availableRoles) {
		Set<String> missingRoles = new LinkedHashSet<>();
		if(workflowRoles == null || workflowRoles.isEmpty()) {
			return missingRoles;
		}
		Set<String> availableRolesSet = availableRoles == null ? Set.of() : new LinkedHashSet<>(availableRoles);
		for(String role : workflowRoles) {
			if(role != null && !availableRolesSet.contains(role)) {
				missingRoles.add(role);
			}
		}
		return missingRoles;
	}

    @DeleteMapping(value = "/{id}", produces = "text/html")
	@PreAuthorize("@preAuthorizeService.workflowManager(#id, #authUserEppn) || hasRole('ROLE_ADMIN')")
	public String delete(@ModelAttribute("authUserEppn") String authUserEppn, @PathVariable("id") Long id, RedirectAttributes redirectAttributes) {
		try {
			workflowService.delete(id);
		} catch (EsupSignatureRuntimeException e) {
			redirectAttributes.addFlashAttribute("message", new UiMessageDto("error", e.getMessage()));
		}
		return "redirect:/admin/workflows";
    }

	@PreAuthorize("@preAuthorizeService.workflowManager(#id, #authUserEppn) || hasRole('ROLE_ADMIN')")
	@PostMapping(value = "/add-step/{id}")
	public String addStep(@ModelAttribute("authUserEppn") String authUserEppn, @PathVariable("id") Long id,
						  @RequestParam("signType") String signType,
                          @RequestParam("stepNumber") int stepNumber,
                          @RequestParam(name="description", required = false) String description,
						  @RequestParam(name="recipientsEmails", required = false) String[] recipientsEmails,
						  @RequestParam(name="changeable", required = false) Boolean changeable,
						  @RequestParam(name="maxRecipients", required = false) Integer maxRecipients,
						  @RequestParam(name="allSignToComplete", required = false) Boolean allSignToComplete,
						  @RequestParam(name="attachmentRequire", required = false) Boolean attachmentRequire, RedirectAttributes redirectAttributes, HttpServletRequest httpServletRequest) throws EsupSignatureRuntimeException {
		List<RecipientWsDto> recipientWsDtos = new ArrayList<>();
		if(recipientsEmails != null) {
			recipientWsDtos = recipientService.convertRecipientEmailsToRecipientDto(List.of(recipientsEmails));
		}
		WorkflowStepDto workflowStepDto = new WorkflowStepDto(SignType.fromString(signType), description, recipientWsDtos, changeable, maxRecipients, allSignToComplete, attachmentRequire);
		workflowStepService.addStep(id, workflowStepDto, stepNumber, authUserEppn, false, false, null);
        String path = httpServletRequest.getRequestURI();
		if (!path.startsWith("/admin")) {
			return "redirect:/manager/workflows/steps/" + id;
		} else if(userService.getRoles(authUserEppn).contains("ROLE_ADMIN")) {
			return "redirect:/admin/workflows/steps/" + id;
		} else {
			redirectAttributes.addFlashAttribute("message", new UiMessageDto("error", "Accès non autorisé"));
			return "redirect:/user";
		}
	}

	@PostMapping(value = "/add-auto-step/{id}")
	@PreAuthorize("@preAuthorizeService.workflowManager(#id, #authUserEppn) || hasRole('ROLE_ADMIN')")
	public String addAutoStep(@ModelAttribute("authUserEppn") String authUserEppn, @PathVariable("id") Long id,
							  @RequestParam(name="description", required = false) String description,
							  @RequestParam(name="certificatId", required = false) String certificatSelection) throws EsupSignatureRuntimeException {
		WorkflowStepDto workflowStepDto = new WorkflowStepDto(SignType.signature, description, null, false, 1, false, false);
		workflowStepService.addStep(id, workflowStepDto, -1, authUserEppn, false, true, certificatSelection);
		return "redirect:/admin/workflows/steps/" + id;
	}

	@PostMapping(value = "/update-step/{id}/{step}")
	@PreAuthorize("@preAuthorizeService.workflowManager(#id, #authUserEppn) || hasRole('ROLE_ADMIN')")
	public String updateStep(@ModelAttribute("authUserEppn") String authUserEppn,
							 @PathVariable("id") Long id,
							 @PathVariable("step") Integer step,
							 @RequestParam(name="signType", required = false) SignType signType,
							 @RequestParam(name="description") String description,
							 @RequestParam(name="maxRecipients", required = false) Integer maxRecipients,
							 @RequestParam(name="repeatable", required = false) Boolean repeatable,
							 @RequestParam(name="multiSign", required = false) Boolean multiSign,
							 @RequestParam(name="singleSignWithAnnotation", required = false) Boolean singleSignWithAnnotation,
							 @RequestParam(name="changeable", required = false) Boolean changeable,
							 @RequestParam(name="allSignToComplete", required = false) Boolean allSignToComplete,
							 @RequestParam(name="attachmentAlert", required = false) Boolean attachmentAlert,
							 @RequestParam(name="attachmentRequire", required = false) Boolean attachmentRequire,
							 @RequestParam(name="autoSign", required = false) Boolean autoSign,
							 @RequestParam(name="certificatId", required = false) String certificatSelection,
							 @RequestParam(name="minSignLevel", required = false) SignLevel minSignLevel,
							 @RequestParam(name="maxSignLevel", required = false) SignLevel maxSignLevel,
							 @RequestParam(name="sealVisa", required = false) Boolean sealVisa,
							 @RequestParam(name = "forceSignatureParamsEnabled", defaultValue = "false") boolean forceSignatureParamsEnabled,
                             @ModelAttribute("forcedSignatureParams") ExternalSignatureParamsDto appearance,
                             RedirectAttributes redirectAttributes, HttpServletRequest httpServletRequest) {
        Long selectedStepId = null;
		try {
			selectedStepId = workflowStepService.updateStep(id, step, signType, description, changeable, repeatable, multiSign, singleSignWithAnnotation, allSignToComplete, maxRecipients, attachmentAlert, attachmentRequire, autoSign, certificatSelection, minSignLevel, maxSignLevel, sealVisa, forceSignatureParamsEnabled, appearance);
		} catch (EsupSignatureRuntimeException e) {
			redirectAttributes.addFlashAttribute("message", new UiMessageDto("error", e.getMessage()));
		}
        String stepAnchor = selectedStepId != null ? "#es-id-workflow-step-" + selectedStepId : "";
        String path = httpServletRequest.getRequestURI();
		if (!path.startsWith("/admin")) {
			return "redirect:/manager/workflows/steps/" + id + stepAnchor;
		} else if(userService.getRoles(authUserEppn).contains("ROLE_ADMIN")) {
			return "redirect:/admin/workflows/steps/" + id + stepAnchor;
		}
		redirectAttributes.addFlashAttribute("message", new UiMessageDto("error", "Accès non autorisé"));
		return "redirect:/user";
	}

	@DeleteMapping(value = "/remove-step-recipent/{id}/{workflowStepId}")
	@PreAuthorize("@preAuthorizeService.workflowManager(#id, #authUserEppn) || hasRole('ROLE_ADMIN')")
	public String removeStepRecipient(@ModelAttribute("authUserEppn") String authUserEppn, @PathVariable("id") Long id,
									  @PathVariable("workflowStepId") Long workflowStepId,
									  @RequestParam(value = "userToRemoveEppn") String userToRemoveEppn, RedirectAttributes redirectAttributes, HttpServletRequest httpServletRequest) {
		workflowStepService.removeStepRecipient(id, workflowStepId, userToRemoveEppn);
		redirectAttributes.addFlashAttribute("message", new UiMessageDto("info", "Participant supprimé"));
        String path = httpServletRequest.getRequestURI();
		if (!path.startsWith("/admin")) {
			return "redirect:/manager/workflows/steps/" + id;
		} else if(userService.getRoles(authUserEppn).contains("ROLE_ADMIN")) {
			return "redirect:/admin/workflows/steps/" + id;
		} else {
			redirectAttributes.addFlashAttribute("message", new UiMessageDto("error", "Accès non autorisé"));
			return "redirect:/user";
		}
	}

	@PostMapping(value = "/add-step-recipents/{id}/{workflowStepId}")
	@PreAuthorize("@preAuthorizeService.workflowManager(#id, #authUserEppn) || hasRole('ROLE_ADMIN')")
	public String addStepRecipient(@ModelAttribute("authUserEppn") String authUserEppn,
								   @PathVariable("id") Long id,
								   @PathVariable("workflowStepId") Long workflowStepId,
								   @RequestParam String recipientsEmails, RedirectAttributes redirectAttributes) throws EsupSignatureRuntimeException {
		WorkflowStep workflowStep = workflowStepService.addStepRecipients(id, workflowStepId, recipientService.convertRecipientEmailsToRecipientDto(Arrays.stream(recipientsEmails.split(",")).toList()));
		redirectAttributes.addFlashAttribute("message", new UiMessageDto("info", "Participant ajouté"));
		return "redirect:/admin/workflows/steps/" + id + "#" + workflowStep.getId();
	}

	@DeleteMapping(value = "/remove-step/{id}/{stepNumber}")
	@PreAuthorize("@preAuthorizeService.workflowManager(#id, #authUserEppn) || hasRole('ROLE_ADMIN')")
	public String addStep(@ModelAttribute("authUserEppn") String authUserEppn,
						  @PathVariable("id") Long id,
						  @PathVariable("stepNumber") Integer stepNumber, RedirectAttributes redirectAttributes, HttpServletRequest httpServletRequest) {
		Workflow workflow = workflowService.getById(id);
		workflowStepService.removeStep(id, stepNumber);
        String path = httpServletRequest.getRequestURI();
		if (!path.startsWith("/admin")) {
			return "redirect:/manager/workflows/steps/" + id;
		} else if(userService.getRoles(authUserEppn).contains("ROLE_ADMIN")) {
			return "redirect:/admin/workflows/steps/" + id;
		}
		redirectAttributes.addFlashAttribute("message", new UiMessageDto("error", "Accès non autorisé"));
		return "redirect:/user";
	}

	@PostMapping(value = "/get-files-from-source/{id}")
	@PreAuthorize("@preAuthorizeService.workflowManager(#id, #authUserEppn) || hasRole('ROLE_ADMIN')")
	public String getFileFromSource(@ModelAttribute("authUserEppn") String authUserEppn, @PathVariable("id") Long id, HttpServletRequest httpServletRequest, RedirectAttributes redirectAttributes) throws EsupSignatureRuntimeException {
		User user = userService.getByEppn(authUserEppn);
        int nbImportedFiles = 0;
        try {
            nbImportedFiles = signBookService.importFilesFromSource(id, user, user);
        } catch (EsupSignatureException e) {
			logger.debug(e.getMessage(), e);
			redirectAttributes.addFlashAttribute("message", new UiMessageDto("error", e.getMessage()));
        }
        if (nbImportedFiles == 0) {
			redirectAttributes.addFlashAttribute("message", new UiMessageDto("error", "Aucun fichier à importer"));
		} else {
			redirectAttributes.addFlashAttribute("message", new UiMessageDto("info", nbImportedFiles + " ficher(s) importé(s)"));
		}
		return "redirect:" + httpServletRequest.getHeader(HttpHeaders.REFERER);
	}

	@PostMapping(value = "/add-target/{id}")
	@PreAuthorize("@preAuthorizeService.workflowManager(#id, #authUserEppn) || hasRole('ROLE_ADMIN')")
	public String addTarget(@ModelAttribute("authUserEppn") String authUserEppn, @PathVariable("id") Long id,
							@RequestParam("documentsTargetUri") String documentsTargetUri,
							@RequestParam(value = "sendDocument", required = false) String sendDocument,
							@RequestParam(value = "sendReport", required = false) String sendReport,
							@RequestParam(value = "sendAttachment", required = false) String sendAttachment,
							@RequestParam(value = "sendZip", required = false) String sendZip,
                            @RequestParam(value = "cascade", required = false) String cascade,
                            RedirectAttributes redirectAttributes) throws EsupSignatureFsException {
		if (workflowService.addTarget(id, documentsTargetUri, BooleanUtils.toBoolean(sendDocument), BooleanUtils.toBoolean(sendReport), BooleanUtils.toBoolean(sendAttachment), BooleanUtils.toBoolean(sendZip), BooleanUtils.toBoolean(cascade))) {
			redirectAttributes.addFlashAttribute("message", new UiMessageDto("info", "Destination ajoutée"));
		} else {
			redirectAttributes.addFlashAttribute("message", new UiMessageDto("warn", "Une destination mail existe déjà"));
		}
		return "redirect:/admin/workflows/targets/" + id;
	}

	@PostMapping(value = "/delete-target/{id}/{targetId}")
	@PreAuthorize("@preAuthorizeService.workflowManager(#id, #authUserEppn) || hasRole('ROLE_ADMIN')")
	public String deleteTarget(@ModelAttribute("authUserEppn") String authUserEppn, @PathVariable("id") Long id,
							   @PathVariable("targetId") Long targetId,
                               @RequestParam(value = "cascade", required = false) String cascade,
							   RedirectAttributes redirectAttributes) {
		workflowService.deleteTarget(id, targetId, BooleanUtils.toBoolean(cascade));
		redirectAttributes.addFlashAttribute("message", new UiMessageDto("info", "Destination supprimée"));
		return "redirect:/admin/workflows/targets/" + id;

	}

    @PostMapping(value = "/restart-targets/{id}")
    @PreAuthorize("@preAuthorizeService.workflowManager(#id, #authUserEppn) || hasRole('ROLE_ADMIN')")
    public String restartTargets(@ModelAttribute("authUserEppn") String authUserEppn, @PathVariable("id") Long id,
                               RedirectAttributes redirectAttributes) {
        workflowService.restartTargets(id);
        redirectAttributes.addFlashAttribute("message", new UiMessageDto("info", "Exports relancés"));
        return "redirect:/admin/workflows/targets/" + id;

    }

	@GetMapping(value = "/export/{id}", produces="text/json")
	@PreAuthorize("@preAuthorizeService.workflowManager(#id, #authUserEppn) || hasRole('ROLE_ADMIN')")
	public ResponseEntity<Void> exportFormSetup(@ModelAttribute("authUserEppn") String authUserEppn, @PathVariable("id") Long id, HttpServletResponse response) {
		Workflow workflow = workflowService.getById(id);
		try {
			response.setContentType("text/json; charset=utf-8");
			response.setHeader("Content-Disposition", "attachment; filename=workflow_" + workflow.getDescription() + ".json");
			InputStream csvInputStream = workflowService.getJsonWorkflowSetup(id);
			IOUtils.copy(csvInputStream, response.getOutputStream());
			return new ResponseEntity<>(HttpStatus.OK);
		} catch (Exception e) {
			logger.error("get file error", e);
		}
		return new ResponseEntity<>(HttpStatus.INTERNAL_SERVER_ERROR);
	}

	@PostMapping("/import/{id}")
	@PreAuthorize("@preAuthorizeService.workflowManager(#id, #authUserEppn) || hasRole('ROLE_ADMIN')")
	public String importWorkflowSetup(@ModelAttribute("authUserEppn") String authUserEppn, @PathVariable("id") Long id,
								  @RequestParam(value = "multipartFormSetup", required=false) MultipartFile multipartFormSetup, RedirectAttributes redirectAttributes) {
		try {
			if (multipartFormSetup != null && !multipartFormSetup.isEmpty()) {
				workflowService.setWorkflowSetupFromJson(id, multipartFormSetup.getInputStream(), authUserEppn);
			}
		} catch (Exception e) {
			logger.error(e.getMessage(), e);
			redirectAttributes.addFlashAttribute("message", new UiMessageDto("error", e.getMessage()));
		}
		return "redirect:/admin/workflows/update/" + id;
	}

	@PutMapping("toggle-send-document/{id}/{targetId}")
	@PreAuthorize("@preAuthorizeService.workflowManager(#id, #authUserEppn) || hasRole('ROLE_ADMIN')")
	public String toggleSendDocument(@ModelAttribute("authUserEppn") String authUserEppn, @PathVariable("id") Long id, @PathVariable("targetId") Long targetId, RedirectAttributes redirectAttributes) {
		targetService.toggleSendDocument(id, targetId);
		redirectAttributes.addFlashAttribute("message", new UiMessageDto("info", "Envoi des documents modifié"));
		return "redirect:/admin/workflows/targets/" + id + "#es-id-targets";
	}

	@PutMapping("toggle-send-report/{id}/{targetId}")
	@PreAuthorize("@preAuthorizeService.workflowManager(#id, #authUserEppn) || hasRole('ROLE_ADMIN')")
	public String toggleSendReport(@ModelAttribute("authUserEppn") String authUserEppn, @PathVariable("id") Long id, @PathVariable("targetId") Long targetId, RedirectAttributes redirectAttributes) {
		targetService.toggleSendReport(id, targetId);
		redirectAttributes.addFlashAttribute("message", new UiMessageDto("info", "Envoi du rapport modifié"));
		return "redirect:/admin/workflows/targets/" + id + "#es-id-targets";
	}

	@PutMapping("toggle-send-attachment/{id}/{targetId}")
	@PreAuthorize("@preAuthorizeService.workflowManager(#id, #authUserEppn) || hasRole('ROLE_ADMIN')")
	public String toggleSendAttachment(@ModelAttribute("authUserEppn") String authUserEppn, @PathVariable("id") Long id, @PathVariable("targetId") Long targetId, RedirectAttributes redirectAttributes) {
		targetService.toggleSendAttachment(id, targetId);
		redirectAttributes.addFlashAttribute("message", new UiMessageDto("info", "Envoi des pièces jointes modifié"));
		return "redirect:/admin/workflows/targets/" + id + "#es-id-targets";
	}

	@PutMapping("toggle-send-zip/{id}/{targetId}")
	@PreAuthorize("@preAuthorizeService.workflowManager(#id, #authUserEppn) || hasRole('ROLE_ADMIN')")
	public String toggleSendZip(@ModelAttribute("authUserEppn") String authUserEppn, @PathVariable("id") Long id, @PathVariable("targetId") Long targetId, RedirectAttributes redirectAttributes) {
		targetService.toggleSendZip(id, targetId);
		redirectAttributes.addFlashAttribute("message", new UiMessageDto("info", "Envoi par ZIP"));
		return "redirect:/admin/workflows/targets/" + id + "#es-id-targets";
	}
}
