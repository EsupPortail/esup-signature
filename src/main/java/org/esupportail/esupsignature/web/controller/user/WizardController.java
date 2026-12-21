package org.esupportail.esupsignature.web.controller.user;

import jakarta.mail.MessagingException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.dto.page.user.wiz.WorkflowViewDto;
import org.esupportail.esupsignature.dto.ui.global.UiMessageDto;
import org.esupportail.esupsignature.dto.ws.RecipientWsDto;
import org.esupportail.esupsignature.dto.ws.WorkflowStepDto;
import org.esupportail.esupsignature.entity.LiveWorkflowStep;
import org.esupportail.esupsignature.entity.SignBook;
import org.esupportail.esupsignature.entity.Workflow;
import org.esupportail.esupsignature.entity.WorkflowStep;
import org.esupportail.esupsignature.exception.EsupSignatureException;
import org.esupportail.esupsignature.exception.EsupSignatureFsException;
import org.esupportail.esupsignature.exception.EsupSignatureRuntimeException;
import org.esupportail.esupsignature.exception.WorkflowPrefixAlreadyExistsException;
import org.esupportail.esupsignature.service.*;
import org.esupportail.esupsignature.service.ui.UiFetchService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.thymeleaf.TemplateEngine;
import org.thymeleaf.context.WebContext;
import org.thymeleaf.web.servlet.IServletWebExchange;
import org.thymeleaf.web.servlet.JakartaServletWebApplication;

import java.sql.SQLException;
import java.util.Map;
import java.util.List;
import java.util.Locale;

@RequestMapping("/user/wizard")
@Controller
public class WizardController {

    private static final Logger logger = LoggerFactory.getLogger(WizardController.class);

    private final WorkflowService workflowService;
    private final UiFetchService uiFetchService;
    private final FormService formService;
    private final SignBookService signBookService;
    private final SignRequestService signRequestService;
    private final TemplateEngine templateEngine;
    private final GlobalProperties globalProperties;
    private final MessageSource messageSource;

    public WizardController(WorkflowService workflowService, UiFetchService uiFetchService, FormService formService, SignBookService signBookService, SignRequestService signRequestService, TemplateEngine templateEngine, GlobalProperties globalProperties, MessageSource messageSource) {
        this.workflowService = workflowService;
        this.uiFetchService = uiFetchService;
        this.formService = formService;
        this.signBookService = signBookService;
        this.signRequestService = signRequestService;
        this.templateEngine = templateEngine;
        this.globalProperties = globalProperties;
        this.messageSource = messageSource;
    }

    @ExceptionHandler(WorkflowPrefixAlreadyExistsException.class)
    @ResponseBody
    public ResponseEntity<Map<String, String>> handleWorkflowPrefixAlreadyExists(WorkflowPrefixAlreadyExistsException exception, Locale locale) {
        logger.warn("Wizard operation rejected: {}", exception.getMessage());
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(Map.of("message", messageSource.getMessage(exception.getMessage(), null, locale)));
    }

    @ExceptionHandler({DataIntegrityViolationException.class, EsupSignatureRuntimeException.class})
    @ResponseBody
    public ResponseEntity<Map<String, String>> handleSaveException(RuntimeException exception, Locale locale) {
        logger.error("Wizard operation failed", exception);
        String messageKey = "wizard.save.error";
        HttpStatus status = HttpStatus.INTERNAL_SERVER_ERROR;
        Throwable cause = exception;
        while (cause != null) {
            if (cause instanceof SQLException sqlException && "22001".equals(sqlException.getSQLState())) {
                messageKey = "wizard.save.value-too-long";
                status = HttpStatus.CONFLICT;
                break;
            }
            cause = cause.getCause();
        }
        return ResponseEntity.status(status).body(Map.of("message", messageSource.getMessage(messageKey, null, locale)));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    @ResponseBody
    public ResponseEntity<Map<String, String>> handleInvalidTags(IllegalArgumentException exception, Locale locale) {
        return ResponseEntity.badRequest().body(Map.of("message", messageSource.getMessage(exception.getMessage(), null, locale)));
    }

    @PreAuthorize("@preAuthorizeService.notInShare(#userEppn, #authUserEppn) && hasRole('ROLE_USER')")
    @GetMapping(value = "/wiz-start-sign/{type}", produces = "text/html")
    public String wizStartSign(@PathVariable String type, @ModelAttribute("userEppn") String userEppn, @ModelAttribute("authUserEppn") String authUserEppn,
                               @RequestParam(value = "workflowId", required = false) Long workflowId, Model model, Locale locale) {
        String modalTitle = messageSource.getMessage("wizard.request.creation.custom", null, locale);
        if(workflowId != null) {
            if(!workflowService.isWorkflowAuthorized(userEppn, authUserEppn, workflowId)) {
                model.addAttribute("modalTitle", messageSource.getMessage("label.error", null, locale));
                model.addAttribute("errorMessage", messageSource.getMessage("authorization.workflow.denied", null, locale));
                return "user/wizard/wiz-not-autorized";
            }
            WorkflowViewDto workflow = uiFetchService.buildWorkflowWizardView(workflowId, userEppn);
            modalTitle = messageSource.getMessage("wizard.request.creation.workflow", new Object[]{workflow.getDescription()}, locale);
            model.addAttribute("workflow", workflow);
        }
        model.addAttribute("modalTitle", modalTitle);
        if (workflowId == null && ("self".equals(type) || "fast".equals(type))) {
            model.addAttribute("requestTags", signBookService.getAvailableRequestTagSelection());
        }
        return "user/wizard/wiz-" + type + "-sign";
    }

    @PreAuthorize("@preAuthorizeService.notInShare(#userEppn, #authUserEppn) && hasRole('ROLE_USER')")
    @GetMapping(value = "/wiz-start-workflow", produces = "text/html")
    public String wizStartWorkflow(@ModelAttribute("userEppn") String userEppn, @ModelAttribute("authUserEppn") String authUserEppn) {
        return "user/wizard/wiz-new-workflow-step";
    }

    @PreAuthorize("@preAuthorizeService.notInShare(#userEppn, #authUserEppn) && hasRole('ROLE_USER')")
    @GetMapping(value = "/wiz-start-form/{formId}", produces = "text/html")
    public String wizStartForm(@PathVariable("formId") Long formId, @ModelAttribute("userEppn") String userEppn, @ModelAttribute("authUserEppn") String authUserEppn, Model model, Locale locale) {
        if(formService.isFormAuthorized(userEppn, authUserEppn, formId)) {
            model.addAttribute("form", uiFetchService.buildStartFormWizardView(formId, userEppn));
            return "user/wizard/wiz-start-form";
        } else {
            model.addAttribute("modalTitle", messageSource.getMessage("label.error", null, locale));
            model.addAttribute("errorMessage", messageSource.getMessage("authorization.form.denied", null, locale));
            return "user/wizard/wiz-not-autorized";
        }
    }

    @PreAuthorize("@preAuthorizeService.notInShare(#userEppn, #authUserEppn) && hasRole('ROLE_USER')")
    @ResponseBody
    @PostMapping(value = "/wiz-create-sign/{type}")
    public ResponseEntity<Long> wizCreateSign(@PathVariable String type, @ModelAttribute("userEppn") String userEppn, @ModelAttribute("authUserEppn") String authUserEppn,
                                             @RequestParam(required = false) List<Long> tagIds) {
        String workflowName = "Demande simple";
        if(type.equals("self")) {
            workflowName = "Auto signature";
        }
        SignBook signBook = signBookService.createSignBook(null, null, workflowName, userEppn, authUserEppn, false, null, tagIds);
        return ResponseEntity.ok().body(signBook.getId());
    }

    @PreAuthorize("@preAuthorizeService.signBookCreator(#signBookId, #userEppn)")
    @ResponseBody
    @PostMapping(value = "/start-self-sign/{signBookId}")
    public void startSelfSign(@PathVariable("signBookId") Long signBookId, @ModelAttribute("userEppn") String userEppn, @ModelAttribute("authUserEppn") String authUserEppn,
                              @RequestParam(defaultValue = "false") boolean updateTags,
                              @RequestParam(required = false) List<Long> tagIds) throws EsupSignatureException {
        signBookService.createSelfSignBook(signBookId, userEppn, updateTags, tagIds);
    }

    @PreAuthorize("@preAuthorizeService.signBookCreator(#signBookId, #userEppn)")
    @ResponseBody
    @PostMapping(value = "/update-fast-sign/{signBookId}", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<String> updateFastSign(@PathVariable("signBookId") Long signBookId,
                                         @ModelAttribute("userEppn") String userEppn, @ModelAttribute("authUserEppn") String authUserEppn,
                                         @RequestBody List<WorkflowStepDto> steps,
                                         @RequestParam(value = "multiSign", required = false) Boolean multiSign,
                                         @RequestParam(value = "singleSignWithAnnotation", required = false) Boolean singleSignWithAnnotation,
                                         @RequestParam(value = "singleStep", required = false) Boolean singleStep,
                                         @RequestParam(value = "pending", required = false) Boolean pending,
                                         @RequestParam(defaultValue = "false") boolean updateTags,
                                         @RequestParam(required = false) List<Long> tagIds) throws EsupSignatureRuntimeException {
        if(pending == null) pending = false;
        if(singleStep == null) singleStep = false;
		if(multiSign == null) multiSign = true;
		if(singleSignWithAnnotation == null) singleSignWithAnnotation = false;
        try {
            signBookService.startFastSignBook(signBookId, pending, steps, userEppn, authUserEppn, multiSign, singleSignWithAnnotation, singleStep, updateTags, tagIds);
        } catch (IllegalArgumentException exception) {
            return ResponseEntity.badRequest().body(messageSource.getMessage(exception.getMessage(), null,
                    org.springframework.context.i18n.LocaleContextHolder.getLocale()));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        }
        return ResponseEntity.ok().build();
    }

    @PreAuthorize("@preAuthorizeService.signBookCreator(#signBookId, #userEppn)")
    @ResponseBody
    @PostMapping(value = "/check-users/{signBookId}", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<String> checkUsers(@PathVariable("signBookId") Long signBookId,
                                                 @ModelAttribute("userEppn") String userEppn, @ModelAttribute("authUserEppn") String authUserEppn,
                                                 @RequestBody List<WorkflowStepDto> steps) throws EsupSignatureRuntimeException {
        try {
            List<RecipientWsDto> recipients = steps.stream().map(WorkflowStepDto::getRecipients).flatMap(List::stream).toList();
            signRequestService.checkTempUsers(signBookId, recipients);
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        }
        return ResponseEntity.ok().build();
    }

    @PreAuthorize("@preAuthorizeService.notInShare(#userEppn, #authUserEppn) && hasRole('ROLE_USER')")
    @ResponseBody
    @PostMapping(value = "/wiz-create-workflow-sign")
    public ResponseEntity<Long> wizCreateWorkflowSign(@ModelAttribute("userEppn") String userEppn, @ModelAttribute("authUserEppn") String authUserEppn,
                                                      @RequestParam(value = "workflowId", required = false) Long workflowId,
                                                      @RequestParam(value = "title", required = false, defaultValue = "") String title,
                                                      @RequestParam(value = "comment", required = false, defaultValue = "") String comment) {
        Workflow workflow = null;
        String name = "Demande personnalisée";
        if (workflowId != null) {
            if(!workflowService.isWorkflowAuthorized(userEppn, authUserEppn, workflowId)) {
                return ResponseEntity.status(403).build();
            }
            workflow = workflowService.getById(workflowId);
            name = workflow.getDescription();
        }
        SignBook signBook = signBookService.createSignBook(title, workflow, name, userEppn, authUserEppn, false, comment);
        return ResponseEntity.ok().body(signBook.getId());
    }

    @PreAuthorize("@preAuthorizeService.signBookCreator(#signBookId, #userEppn)")
    @PostMapping(value = "/wiz-new-step/{signBookId}")
    public String wizWorkflowSignNewStep(@ModelAttribute("userEppn") String userEppn,
                       @PathVariable("signBookId") Long signBookId,
                       @ModelAttribute("authUserEppn") String authUserEppn,
                       @RequestParam(value = "workflowId", required = false) Long workflowId,
                       @RequestBody List<WorkflowStepDto> steps,
                       Model model,
                       Locale locale) {
        SignBook signBook = signBookService.updateSignBookWithStep(signBookId, steps);
        signBookService.finishSignBookUpload(signBookId, userEppn);
        if(signBook.getCreateBy().getEppn().equals(userEppn)) {
            model.addAttribute("signBook", signBook);
            if (workflowId != null && workflowId != 0) {
                if(!workflowService.isWorkflowAuthorized(userEppn, authUserEppn, workflowId)) {
                    model.addAttribute("modalTitle", messageSource.getMessage("label.error", null, locale));
                    model.addAttribute("errorMessage", messageSource.getMessage("authorization.workflow.denied", null, locale));
                    return "user/wizard/wiz-not-autorized";
                }
                signBookService.initSignBook(signBookId, workflowId, userEppn);
                WorkflowViewDto workflow = uiFetchService.buildWorkflowView(workflowId, userEppn);
                model.addAttribute("workflow", workflow);
                model.addAttribute("isTempUsers", signBookService.isTempUsers(signBook.getId()));
                model.addAttribute("workflowId", workflowId);
                model.addAttribute("modalTitle", messageSource.getMessage("wizard.request.creation.workflow", new Object[]{workflow.getDescription()}, locale));
                return "user/wizard/wiz-setup-workflow";
            }
            model.addAttribute("signBook", signBookService.getByIdWithWizardContext(signBookId));
        }
        return "user/wizard/wiz-new-step";
    }


    @PreAuthorize("@preAuthorizeService.signBookCreator(#signBookId, #userEppn)")
    @PostMapping(value = "/wiz-add-step-signbook/{signBookId}", produces = "text/html")
    @ResponseBody
    public ResponseEntity<String> wizWorkflowSignAddStep(@ModelAttribute("userEppn") String userEppn, @ModelAttribute("authUserEppn") String authUserEppn,
                                                         @PathVariable("signBookId") Long signBookId,
                                                         @RequestParam(name="end", required = false, defaultValue = "false") Boolean end,
                                                         @RequestParam(name="close", required = false) Boolean close,
                                                         @RequestParam(name="start", required = false) Boolean start,
                                                         @RequestBody List<WorkflowStepDto> steps,
                                                         Model model, HttpServletRequest request, HttpServletResponse response) throws EsupSignatureException {
        JakartaServletWebApplication jakartaServletWebApplication = JakartaServletWebApplication.buildApplication(request.getServletContext());
        IServletWebExchange iServletWebExchange = jakartaServletWebApplication.buildExchange(request, response);
        final WebContext context = new WebContext(iServletWebExchange, LocaleContextHolder.getLocale());
        SignBook signBook = signBookService.getById(signBookId);
        if(signBook.getCreateBy().getEppn().equals(userEppn)) {
            if(!end && !steps.isEmpty()) {
                if(steps.get(0).getUserSignFirst() != null && steps.get(0).getUserSignFirst()) {
                    signBookService.addUserSignFirstStep(signBookId, userEppn);
                }
                signBookService.addNewStepToSignBook(signBookId, steps, authUserEppn);
            }
            SignBook signBookForView = end ? signBookService.getById(signBookId) : signBookService.getByIdWithWizardContext(signBookId);
            model.addAttribute("signBook", signBookForView);
            model.addAttribute("close", close);
            model.asMap().forEach(context::setVariable);
            if(end) {
                if(signBookService.startLiveWorkflow(signBookId, userEppn, authUserEppn, start)) {
                    return ResponseEntity.ok().body(templateEngine.process("user/wizard/wiz-save", context));
                } else {
                    return ResponseEntity.ok().body(templateEngine.process("user/wizard/wiz-end", context));
                }
            }
        }
        return ResponseEntity.ok().body(templateEngine.process("user/wizard/wiz-new-step", context));
    }

    @PreAuthorize("@preAuthorizeService.signBookCreator(#signBookId, #userEppn)")
    @PostMapping(value = "/wiz-delete-step-signbook/{signBookId}/{stepId}", produces = "text/html")
    @ResponseBody
    public ResponseEntity<String> wizWorkflowSignDeleteStep(@ModelAttribute("userEppn") String userEppn,
                                                            @PathVariable("signBookId") Long signBookId,
                                                            @PathVariable("stepId") Long stepId,
                                                            Model model,
                                                            HttpServletRequest request,
                                                            HttpServletResponse response) {
        JakartaServletWebApplication jakartaServletWebApplication = JakartaServletWebApplication.buildApplication(request.getServletContext());
        IServletWebExchange iServletWebExchange = jakartaServletWebApplication.buildExchange(request, response);
        final WebContext context = new WebContext(iServletWebExchange, LocaleContextHolder.getLocale());
        if (signBookService.removeWizardStep(signBookId, stepId, userEppn)) {
            model.addAttribute("signBook", signBookService.getByIdWithWizardContext(signBookId));
            model.asMap().forEach(context::setVariable);
        }
        return ResponseEntity.ok().body(templateEngine.process("user/wizard/wiz-new-step", context));
    }

    @PreAuthorize("@preAuthorizeService.signBookCreator(#id, #userEppn)")
    @PostMapping(value = "/wiz-save-signbook/{id}")
    public String saveWorkflow(@ModelAttribute("userEppn") String userEppn,
                               @PathVariable("id") Long id,
                               @RequestParam(name="name") String name,
                               @RequestParam(required = false) List<String> viewers,
                               Model model) {
        SignBook signBook = signBookService.getById(id);
        model.addAttribute("signBook", signBook);
        if(Boolean.TRUE.equals(globalProperties.getHideWizardWorkflow())) {
            return "user/wizard/wiz-end";
        }
        signBookService.saveSignBookAsWorkflow(id, name, name, userEppn);
        signBookService.addViewers(id, viewers);
        return "user/wizard/wiz-end";
    }

    @PreAuthorize("#workflowId == -1 || @preAuthorizeService.workflowEdit(#workflowId, #authUserEppn)")
    @PostMapping(value = "/wiz-add-step-workflow/{workflowId}", produces = "text/html")
    @ResponseBody
    public ResponseEntity<String> wizXWorkflow(@PathVariable("workflowId") Long workflowId,
                               @ModelAttribute("authUserEppn") String authUserEppn,
                               @RequestParam(name="end", required = false) Boolean end,
                               @RequestBody List<WorkflowStepDto> steps,
                               Model model, HttpServletRequest request, HttpServletResponse response) {
        JakartaServletWebApplication jakartaServletWebApplication = JakartaServletWebApplication.buildApplication(request.getServletContext());
        IServletWebExchange iServletWebExchange = jakartaServletWebApplication.buildExchange(request, response);
        final WebContext context = new WebContext(iServletWebExchange, LocaleContextHolder.getLocale());
        Workflow workflow = workflowService.addStepToWorkflow(workflowId, steps.get(0), authUserEppn);
        WorkflowViewDto workflowView = uiFetchService.buildWorkflowView(workflow.getId(), authUserEppn);
        model.addAttribute("workflow", workflowView);
        model.asMap().forEach(context::setVariable);
        if(end != null && end) {
            if(workflowView != null && !workflowView.getWorkflowSteps().isEmpty()) {
                return ResponseEntity.ok().body(templateEngine.process("user/wizard/wiz-save-workflow", context));
            }else {
                return ResponseEntity.ok().body(templateEngine.process("user/wizard/wiz-end", context));
            }
        }
        return ResponseEntity.ok().body(templateEngine.process("user/wizard/wiz-new-workflow-step", context));
    }

    @PreAuthorize("@preAuthorizeService.workflowEdit(#workflowId, #authUserEppn)")
    @PostMapping(value = "/wiz-delete-step-workflow/{workflowId}/{stepId}", produces = "text/html")
    @ResponseBody
    public ResponseEntity<String> wizDeleteWorkflowStep(@PathVariable("workflowId") Long workflowId,
                                                        @PathVariable("stepId") Long stepId,
                                                        @ModelAttribute("authUserEppn") String authUserEppn,
                                                        Model model,
                                                        HttpServletRequest request,
                                                        HttpServletResponse response) {
        JakartaServletWebApplication jakartaServletWebApplication = JakartaServletWebApplication.buildApplication(request.getServletContext());
        IServletWebExchange iServletWebExchange = jakartaServletWebApplication.buildExchange(request, response);
        final WebContext context = new WebContext(iServletWebExchange, LocaleContextHolder.getLocale());
        if (workflowService.removeWizardStep(workflowId, stepId, authUserEppn)) {
            model.addAttribute("workflow", uiFetchService.buildWorkflowView(workflowId, authUserEppn));
            model.asMap().forEach(context::setVariable);
        }
        return ResponseEntity.ok().body(templateEngine.process("user/wizard/wiz-new-workflow-step", context));
    }

    @PreAuthorize("@preAuthorizeService.workflowEdit(#id, #authUserEppn)")
    @GetMapping(value = "/wiz-save-workflow/{id}")
    public String wiz5Workflow(@ModelAttribute("authUserEppn") String authUserEppn, @PathVariable("id") Long id,
                               Model model) {
        Workflow workflow = workflowService.getById(id);
        if(workflow.getCreateBy().getEppn().equals(authUserEppn)) {
            model.addAttribute("workflow", workflow);
        }
        return "user/wizard/wiz-save-workflow";
    }

    @PreAuthorize("@preAuthorizeService.workflowEdit(#id, #authUserEppn)")
    @PostMapping(value = "/wiz-save-workflow/{id}")
    @ResponseBody
    public ResponseEntity<Void> wizSaveWorkflow(@ModelAttribute("authUserEppn") String authUserEppn, @PathVariable("id") Long id, @RequestParam(name="name") String name,
                               @RequestParam(required = false) List<String> viewers) {
        if(!StringUtils.hasText(name)) return ResponseEntity.badRequest().build();
        workflowService.updateWorkflow(authUserEppn, id, name, viewers);
        return ResponseEntity.ok().build();
    }

    @PreAuthorize("@preAuthorizeService.signBookOwner(#signBookId, #authUserEppn)")
    @PostMapping(value = "/wiz-init-workflow/{signBookId}", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Object> pending(@ModelAttribute("userEppn") String userEppn, @ModelAttribute("authUserEppn") String authUserEppn,
                                        @PathVariable("signBookId") Long signBookId,
                                        @RequestBody List<WorkflowStepDto> steps,
                                        @RequestParam(value = "comment", required = false) String comment,
                                        @RequestParam(value = "pending", required = false) Boolean pending,
                                        @RequestParam(value = "sendEmailAlert", required = false, defaultValue = "true") Boolean sendEmailAlert) throws MessagingException, EsupSignatureRuntimeException {
        if (sendEmailAlert == null) sendEmailAlert = true;
        List<WorkflowStepDto> workflowSteps = steps == null ? List.of() : steps;
        List<String> targetEmails = workflowSteps.isEmpty() ? List.of() : workflowSteps.get(0).getTargetEmails();
        try {
            signBookService.initSignBookWorkflow(signBookId, workflowSteps, targetEmails, userEppn, authUserEppn, pending, sendEmailAlert);
            if(comment != null && !comment.isEmpty()) {
                signRequestService.addPostit(signBookId, comment, userEppn, authUserEppn);
            }
        } catch (EsupSignatureRuntimeException e) {
            if(e instanceof EsupSignatureFsException) {
                signBookService.deleteDefinitive(signBookId, authUserEppn);
                logger.error(e.getMessage());
            } else {
                logger.warn(e.getMessage());
            }
            return ResponseEntity.badRequest().body(e.getMessage());
        } catch (EsupSignatureException e) {
            logger.debug(e.getMessage(), e);
            return ResponseEntity.internalServerError().body(e.getMessage());
        }
        return ResponseEntity.ok().body(signBookId);
    }

    @PreAuthorize("@preAuthorizeService.workflowEdit(#id, #authUserEppn)")
    @DeleteMapping(value = "/delete-workflow/{id}", produces = "text/html")
    public String delete(@ModelAttribute("authUserEppn") String authUserEppn, @PathVariable("id") Long id, RedirectAttributes redirectAttributes, Locale locale) {
        Workflow workflow = workflowService.getById(id);
        if (!workflow.getCreateBy().getEppn().equals(authUserEppn)) {
			redirectAttributes.addFlashAttribute("message", new UiMessageDto("error", messageSource.getMessage("wizard.unauthorized.message", null, locale)));
		} else {
            try {
                workflowService.delete(id);
            } catch (EsupSignatureRuntimeException e) {
                redirectAttributes.addFlashAttribute("message", new UiMessageDto("error", e.getMessage()));
            }
        }
        return "redirect:/user";
    }

}
