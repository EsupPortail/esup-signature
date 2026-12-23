package org.esupportail.esupsignature.dto.mapper;

import org.esupportail.esupsignature.dto.ui.global.UiGlobalPropertiesDto.ExternalSignatureParamsDto;
import org.esupportail.esupsignature.dto.page.user.wiz.StartFormViewDto;
import org.esupportail.esupsignature.dto.page.user.wiz.WorkflowViewDto;
import org.esupportail.esupsignature.entity.*;
import org.esupportail.esupsignature.service.WorkflowService;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import org.esupportail.esupsignature.dto.ui.global.WorkflowStepUserDto;
import org.esupportail.esupsignature.dto.ws.ComputedWorkflowDto;

@Component
public class UiWorkflowMapper {

    private final WorkflowService workflowService;

    public UiWorkflowMapper(WorkflowService workflowService) {
        this.workflowService = workflowService;
    }

    public WorkflowViewDto toWorkflowViewDto(Workflow workflow, String messageToDisplay, String userEppn) {
        if (workflow == null) {
            return null;
        }
        List<WorkflowViewDto.WorkflowStepDto> steps;
        if (Boolean.TRUE.equals(workflow.getFromCode())) {
            steps = workflowService.computeWorkflow(workflow, null, userEppn, true).getWorkflowSteps().stream().map(this::toComputedStepViewDto).toList();
        } else {
            Map<WorkflowStep, List<WorkflowStepUserDto>> users = workflowService.getStepUsers(workflow.getWorkflowSteps());
            steps = workflow.getWorkflowSteps().stream().map(step -> toWorkflowStepViewDto(step, WorkflowStepUserDto.forStep(step, users))).toList();
        }
        WorkflowViewDto dto = new WorkflowViewDto();
        dto.setId(workflow.getId());
        dto.setDescription(workflow.getDescription());
        dto.setMailFrom(workflow.getMailFrom());
        dto.setDocumentsSourceUri(workflow.getDocumentsSourceUri());
        dto.setSendAlertToAllRecipients(workflow.getSendAlertToAllRecipients());
        dto.setFromCode(workflow.getFromCode());
        dto.setMessageToDisplay(messageToDisplay);
        dto.setDefaultCommentMessage(workflow.getDefaultCommentMessage());
        dto.setNamingTemplateDefined(workflow.getNamingTemplate() != null);
        dto.setTargets(workflow.getTargets() == null ? List.of() : workflow.getTargets().stream().map(this::toWorkflowTargetViewDto).toList());
        dto.setViewers(workflow.getViewers() == null ? List.of() : workflow.getViewers().stream().map(this::toWorkflowUserDto).toList());
        dto.setSharedToUsers(workflow.getSharedToUsers() == null ? List.of() : workflow.getSharedToUsers().stream().map(this::toWorkflowUserDto).toList());
        dto.setWorkflowSteps(steps);
        return dto;
    }

    public StartFormViewDto toStartFormViewDto(Form form, String messageToDisplay, String userEppn) {
        if (form == null) {
            return null;
        }
        StartFormViewDto dto = new StartFormViewDto();
        dto.setId(form.getId());
        dto.setTitle(form.getTitle());
        dto.setMessageToDisplay(messageToDisplay);
        dto.setRequireDocumentUpload(form.getRequireDocumentUpload());
        dto.setWorkflow(toWorkflowViewDto(form.getWorkflow(), null, userEppn));
        return dto;
    }

    public WorkflowViewDto.TargetDto toWorkflowTargetViewDto(Target target) {
        if (target == null) {
            return null;
        }
        WorkflowViewDto.TargetDto dto = new WorkflowViewDto.TargetDto();
        dto.setId(target.getId());
        dto.setTargetUri(target.getTargetUri());
        return dto;
    }

    public WorkflowViewDto.UserDto toWorkflowUserDto(User user) {
        if (user == null) {
            return null;
        }
        WorkflowViewDto.UserDto dto = new WorkflowViewDto.UserDto();
        dto.setEmail(user.getEmail());
        dto.setFirstname(user.getFirstname());
        dto.setName(user.getName());
        return dto;
    }

    public WorkflowViewDto.WorkflowStepDto toWorkflowStepViewDto(WorkflowStep workflowStep, List<WorkflowStepUserDto> users) {
        if (workflowStep == null) {
            return null;
        }
        WorkflowViewDto.WorkflowStepDto dto = new WorkflowViewDto.WorkflowStepDto();
        dto.setId(workflowStep.getId());
        dto.setDescription(workflowStep.getDescription());
        dto.setAutoSign(workflowStep.getAutoSign());
        dto.setForceSignRequestParams(ExternalSignatureParamsDto.fromSignRequestParams(workflowStep.getForceSignRequestParams()));
        dto.setSealCertificatName(workflowStep.getSealCertificatName());
        dto.setSignType(workflowStep.getSignType());
        dto.setMinSignLevel(workflowStep.getMinSignLevel());
        dto.setMaxSignLevel(workflowStep.getMaxSignLevel());
        dto.setSealVisa(workflowStep.getSealVisa());
        dto.setMaxRecipients(workflowStep.getMaxRecipients());
        dto.setChangeable(workflowStep.getChangeable());
        dto.setRepeatable(workflowStep.getRepeatable());
        dto.setMultiSign(workflowStep.getMultiSign());
        dto.setSingleSignWithAnnotation(workflowStep.getSingleSignWithAnnotation());
        dto.setAllSignToComplete(workflowStep.getAllSignToComplete());
        dto.setAttachmentAlert(workflowStep.getAttachmentAlert());
        dto.setAttachmentRequire(workflowStep.getAttachmentRequire());
        dto.setUsers(users.stream().map(this::toWorkflowStepUserViewDto).toList());
        dto.setCertificat(toWorkflowStepCertificatViewDto(workflowStep.getCertificat()));
        return dto;
    }

    public WorkflowViewDto.UserDto toWorkflowStepUserViewDto(WorkflowStepUserDto user) {
        if (user == null) return null;
        WorkflowViewDto.UserDto dto = new WorkflowViewDto.UserDto();
        dto.setEppn(user.getEppn());
        dto.setEmail(user.getEmail());
        dto.setFirstname(user.getFirstname());
        dto.setName(user.getName());
        dto.setHidedPhone(user.getHidedPhone());
        dto.setUserType(user.getUserType());
        dto.setCurrentReplaceByUser(toWorkflowStepUserViewDto(user.getCurrentReplaceByUser()));
        return dto;
    }

    private WorkflowViewDto.WorkflowStepDto toComputedStepViewDto(ComputedWorkflowDto.StepDto step) {
        WorkflowViewDto.WorkflowStepDto dto = new WorkflowViewDto.WorkflowStepDto();
        dto.setId(step.getId());
        dto.setDescription(step.getDescription());
        dto.setAutoSign(step.getAutoSign());
        dto.setSealCertificatName(step.getSealCertificatName());
        dto.setSignType(step.getSignType());
        dto.setMinSignLevel(step.getMinSignLevel());
        dto.setMaxSignLevel(step.getMaxSignLevel());
        dto.setSealVisa(step.getSealVisa());
        dto.setMaxRecipients(step.getMaxRecipients());
        dto.setChangeable(step.getChangeable());
        dto.setRepeatable(step.getRepeatable());
        dto.setMultiSign(step.getMultiSign());
        dto.setSingleSignWithAnnotation(step.getSingleSignWithAnnotation());
        dto.setAllSignToComplete(step.getAllSignToComplete());
        dto.setAttachmentAlert(step.getAttachmentAlert());
        dto.setAttachmentRequire(step.getAttachmentRequire());
        dto.setUsers(step.getUsers().stream().map(this::toWorkflowStepUserViewDto).toList());
        if (step.getCertificatId() != null) {
            WorkflowViewDto.CertificatDto certificat = new WorkflowViewDto.CertificatDto();
            certificat.setId(step.getCertificatId());
            dto.setCertificat(certificat);
        }
        return dto;
    }

    public WorkflowViewDto.CertificatDto toWorkflowStepCertificatViewDto(Certificat certificat) {
        if (certificat == null) {
            return null;
        }
        WorkflowViewDto.CertificatDto dto = new WorkflowViewDto.CertificatDto();
        dto.setId(certificat.getId());
        return dto;
    }
}
