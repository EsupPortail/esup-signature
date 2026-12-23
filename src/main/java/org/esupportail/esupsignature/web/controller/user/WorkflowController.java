package org.esupportail.esupsignature.web.controller.user;

import org.esupportail.esupsignature.dto.page.user.wiz.WorkflowViewDto;
import org.esupportail.esupsignature.dto.page.user.wiz.PersonalWorkflowUpdateDto;
import org.springframework.validation.BindingResult;
import org.esupportail.esupsignature.dto.ui.global.UiMessageDto;
import org.esupportail.esupsignature.dto.ui.global.UiGlobalPropertiesDto.ExternalSignatureParamsDto;
import org.esupportail.esupsignature.dto.ws.WorkflowStepDto;
import org.esupportail.esupsignature.entity.Workflow;
import org.esupportail.esupsignature.entity.WorkflowStep;
import org.esupportail.esupsignature.entity.enums.SignLevel;
import org.esupportail.esupsignature.entity.enums.SignType;
import org.esupportail.esupsignature.exception.EsupSignatureRuntimeException;
import org.esupportail.esupsignature.service.CertificatService;
import org.esupportail.esupsignature.service.RecipientService;
import org.esupportail.esupsignature.service.WorkflowService;
import org.esupportail.esupsignature.service.WorkflowStepService;
import org.esupportail.esupsignature.service.ui.UiFetchService;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.commons.io.IOUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

@Controller
@RequestMapping("/user/workflows")
public class WorkflowController {

    private static final Logger logger = LoggerFactory.getLogger(WorkflowController.class);

    private final WorkflowService workflowService;
    private final WorkflowStepService workflowStepService;
    private final CertificatService certificatService;
    private final RecipientService recipientService;
    private final UiFetchService uiFetchService;

    public WorkflowController(WorkflowService workflowService, WorkflowStepService workflowStepService, CertificatService certificatService, RecipientService recipientService, UiFetchService uiFetchService) {
        this.workflowService = workflowService;
        this.workflowStepService = workflowStepService;
        this.certificatService = certificatService;
        this.recipientService = recipientService;
        this.uiFetchService = uiFetchService;
    }

    @PostMapping("/save/{id}")
    @PreAuthorize("@preAuthorizeService.workflowEdit(#id, #authUserEppn)")
    public String save(@ModelAttribute("authUserEppn") String authUserEppn, @PathVariable("id") Long id,
                       @ModelAttribute PersonalWorkflowUpdateDto personalWorkflowUpdateDto, BindingResult bindingResult,
                       Model model, HttpServletResponse response) {
        model.addAttribute("workflowSaveFailed", true);
        if (!bindingResult.hasErrors()) {
            try {
                workflowService.savePersonalWorkflow(id, personalWorkflowUpdateDto);
                String redirect = "/user/workflows/" + id;
                if (personalWorkflowUpdateDto.getSelectedStepId() != null) {
                    redirect += "#es-id-workflow-step-" + personalWorkflowUpdateDto.getSelectedStepId();
                }
                response.setHeader("HX-Redirect", redirect);
                model.addAttribute("workflowSaveFailed", false);
            } catch (RuntimeException exception) {
                logger.error("workflow.save.error", exception);
            }
        }
        return "user/workflows/save-feedback :: feedback";
    }

    @PreAuthorize("@preAuthorizeService.workflowEdit(#id, #authUserEppn)")
    @GetMapping(value = "/export/{id}", produces = "text/json")
    public ResponseEntity<Void> exportWorkflowSetup(@ModelAttribute("authUserEppn") String authUserEppn,
                                                     @PathVariable("id") Long id, HttpServletResponse response) {
        Workflow workflow = workflowService.getById(id);
        try (InputStream inputStream = workflowService.getJsonWorkflowSetup(id)) {
            response.setContentType("text/json; charset=utf-8");
            response.setHeader("Content-Disposition", "attachment; filename=workflow_" + workflow.getDescription() + ".json");
            IOUtils.copy(inputStream, response.getOutputStream());
            return new ResponseEntity<>(HttpStatus.OK);
        } catch (Exception e) {
            logger.error("get file error", e);
            return new ResponseEntity<>(HttpStatus.INTERNAL_SERVER_ERROR);
        }
    }

    @PreAuthorize("@preAuthorizeService.workflowEdit(#id, #authUserEppn)")
    @GetMapping(value = "/{id}", produces = "text/html")
    public String show(@ModelAttribute("authUserEppn") String authUserEppn, @PathVariable("id") Long id, Model model) {
        model.addAttribute("fromAdmin", false);
        WorkflowViewDto workflow = uiFetchService.buildWorkflowView(id, authUserEppn);
        model.addAttribute("workflow", workflow);
        model.addAttribute("certificats", certificatService.getAllCertificatViews());
        model.addAttribute("sealCertificatPropertieses", certificatService.getCheckedSealCertificates());
        model.addAttribute("workflowRole", "user");
        model.addAttribute("allSteps", workflow.getWorkflowSteps());
        return "user/workflows/show";
    }


    @PreAuthorize("@preAuthorizeService.workflowEdit(#id, #authUserEppn)")
    @PostMapping(value = "/add-step/{id}")
    public String addStep(@ModelAttribute("authUserEppn") String authUserEppn, @PathVariable("id") Long id,
                          @RequestParam("signType") String signType,
                          @RequestParam("stepNumber") int stepNumber,
                          @RequestParam(name="description", required = false) String description,
                          @RequestParam(name="recipientsEmails", required = false) String[] recipientsEmails,
                          @RequestParam(name="changeable", required = false) Boolean changeable,
                          @RequestParam(name="maxRecipients", required = false) Integer maxRecipients,
                          @RequestParam(name="allSignToComplete", required = false) Boolean allSignToComplete,
                          @RequestParam(name="attachmentRequire", required = false) Boolean attachmentRequire) throws EsupSignatureRuntimeException {
        List<String> recipients = new ArrayList<>();
        if(recipientsEmails != null) {
            recipients = List.of(recipientsEmails);
        }
        WorkflowStepDto workflowStepDto = new WorkflowStepDto(SignType.fromString(signType), description, recipientService.convertRecipientEmailsToRecipientDto(recipients), changeable, maxRecipients, allSignToComplete, attachmentRequire);
        workflowStepService.addStep(id, workflowStepDto, stepNumber, authUserEppn, false, false, null);
        return "redirect:/user/workflows/" + id;
    }

    @PreAuthorize("@preAuthorizeService.workflowEdit(#id, #authUserEppn)")
    @PostMapping(value = "/update-step/{id}/{step}")
    public String changeStepSignType(@ModelAttribute("authUserEppn") String authUserEppn,
                                     @PathVariable("id") Long id,
                                     @PathVariable("step") Integer step,
                                     @RequestParam(name="signType") SignType signType,
                                     @RequestParam(name="description") String description,
                                     @RequestParam(name="maxRecipients", required = false) Integer maxRecipients,
                                     @RequestParam(name="changeable", required = false) Boolean changeable,
                                     @RequestParam(name="multiSign", required = false) Boolean multiSign,
                                     @RequestParam(name="singleSignWithAnnotation", required = false) Boolean singleSignWithAnnotation,
                                     @RequestParam(name="repeatable", required = false) Boolean repeatable,
                                     @RequestParam(name="allSignToComplete", required = false) Boolean allSignToComplete,
                                     @RequestParam(name="attachmentAlert", required = false) Boolean attachmentAlert,
                                     @RequestParam(name="attachmentRequire", required = false) Boolean attachmentRequire,
                                     @RequestParam(name="minSignLevel", required = false) SignLevel minSignLevel,
                                     @RequestParam(name="maxSignLevel", required = false) SignLevel maxSignLevel,
                                     @RequestParam(name="sealVisa", required = false) Boolean sealVisa,
                                     @RequestParam(name = "forceSignatureParamsEnabled", defaultValue = "false") boolean forceSignatureParamsEnabled,
                                     @ModelAttribute("forcedSignatureParams") ExternalSignatureParamsDto appearance,
                                     RedirectAttributes redirectAttributes) {
        Long selectedStepId = null;
        try {
            selectedStepId = workflowStepService.updateStep(id, step, signType, description, changeable, repeatable, multiSign, singleSignWithAnnotation, allSignToComplete, maxRecipients, attachmentAlert, attachmentRequire, false, null, minSignLevel, maxSignLevel, sealVisa, forceSignatureParamsEnabled, appearance);
        } catch (EsupSignatureRuntimeException e) {
            redirectAttributes.addFlashAttribute("message", new UiMessageDto("error", "Type de signature impossible pour une étape infinie"));
        }
        if (selectedStepId != null) {
            return "redirect:/user/workflows/" + id + "#es-id-workflow-step-" + selectedStepId;
        }
        return "redirect:/user/workflows/" + id;
    }

    @PreAuthorize("@preAuthorizeService.workflowEdit(#id, #authUserEppn)")
    @DeleteMapping(value = "/remove-step-recipent/{id}/{workflowStepId}")
    public String removeStepRecipient(@ModelAttribute("authUserEppn") String authUserEppn, @PathVariable("id") Long id,
                                      @RequestParam(value = "userToRemoveEppn") String userToRemoveEppn,
                                      @PathVariable("workflowStepId") Long workflowStepId, RedirectAttributes redirectAttributes) {
        WorkflowStep workflowStep = workflowStepService.removeStepRecipient(id, workflowStepId, userToRemoveEppn);
        redirectAttributes.addFlashAttribute("message", new UiMessageDto("info", "Participant supprimé"));
        return "redirect:/user/workflows/" + id + "#" + workflowStep.getId();
    }

    @PreAuthorize("@preAuthorizeService.workflowEdit(#id, #authUserEppn)")
    @PostMapping(value = "/add-step-recipents/{id}/{workflowStepId}")
    public String addStepRecipient(@ModelAttribute("authUserEppn") String authUserEppn,
                                   @PathVariable("id") Long id,
                                   @PathVariable("workflowStepId") Long workflowStepId,
                                   @RequestParam String recipientsEmails, RedirectAttributes redirectAttributes) {
        Workflow workflow = workflowService.getById(id);
        WorkflowStep workflowStep = null;
        try {
            workflowStep = workflowStepService.addStepRecipients(id, workflowStepId, recipientService.convertRecipientEmailsToRecipientDto(Arrays.stream(recipientsEmails.split(",")).toList()));
            redirectAttributes.addFlashAttribute("message", new UiMessageDto("info", "Participant ajouté"));
        } catch (EsupSignatureRuntimeException e) {
            redirectAttributes.addFlashAttribute("message", new UiMessageDto("error", "Participant non ajouté"));
        }
        return "redirect:/user/workflows/" + workflow.getId() + "#" + workflowStep.getId();
    }

    @PreAuthorize("@preAuthorizeService.workflowEdit(#id, #authUserEppn)")
    @DeleteMapping(value = "/remove-step/{id}/{stepNumber}")
    public String addStep(@ModelAttribute("authUserEppn") String authUserEppn,
                          @PathVariable("id") Long id,
                          @PathVariable("stepNumber") Integer stepNumber) {
        workflowStepService.removeStep(id, stepNumber);
        return "redirect:/user/workflows/" + id;
    }

    @DeleteMapping(value = "/{id}", produces = "text/html")
    @PreAuthorize("@preAuthorizeService.workflowEdit(#id, #authUserEppn)")
    public String delete(@ModelAttribute("authUserEppn") String authUserEppn, @PathVariable("id") Long id, RedirectAttributes redirectAttributes) {
        try {
            workflowService.delete(id);
            redirectAttributes.addFlashAttribute("message", new UiMessageDto("info", "Le circuit a bien été supprimé"));
        } catch (EsupSignatureRuntimeException e) {
            redirectAttributes.addFlashAttribute("message", new UiMessageDto("error", e.getMessage()));
        }
        return "redirect:/";
    }


    //add sendAlertToAllRecipients update to workflow
    @PutMapping(value = "/{id}")
    @PreAuthorize("@preAuthorizeService.workflowEdit(#id, #authUserEppn)")
    public String rename(@ModelAttribute("authUserEppn") String authUserEppn, @PathVariable("id") Long id,
                         @RequestParam(required = false) List<String> viewers,
                         @RequestParam(required = false) List<String> sharedToUsers,
                         @RequestParam(required = false) Boolean sendAlertToAllRecipients,
                         @RequestParam String name) {
        workflowService.rename(id, name);
        workflowService.addViewers(id, viewers);
        workflowService.addShareToUsers(id, sharedToUsers);
        workflowService.updateSendAlertToAllRecipients(id, sendAlertToAllRecipients);
        return "redirect:/user/workflows/" + id;
    }
}
