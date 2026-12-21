package org.esupportail.esupsignature.dto.mapper;

import org.esupportail.esupsignature.dto.page.admin.AdminWorkflowListViewDto;
import org.esupportail.esupsignature.dto.page.admin.AdminWorkflowUpdateViewDto;
import org.esupportail.esupsignature.entity.*;
import org.esupportail.esupsignature.dto.ui.global.UiGlobalPropertiesDto.ExternalSignatureParamsDto;
import org.springframework.stereotype.Component;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import org.esupportail.esupsignature.dto.ui.global.WorkflowStepUserDto;

import org.esupportail.esupsignature.service.TagService;

@Component
public class UiAdminWorkflowMapper {

    private final TagService tagService;

    public UiAdminWorkflowMapper(TagService tagService) {
        this.tagService = tagService;
    }

    public AdminWorkflowListViewDto toAdminWorkflowListViewDto(String workflowRole, String displayWorkflowType, List<Long> selectedTagIds, List<AdminWorkflowListViewDto.TagDto> allTags, List<String> roles, List<AdminWorkflowListViewDto.RowDto> workflows) {
        AdminWorkflowListViewDto dto = new AdminWorkflowListViewDto();
        dto.setWorkflowRole(workflowRole);
        dto.setDisplayWorkflowType(displayWorkflowType);
        dto.setSelectedTagIds(selectedTagIds);
        dto.setAllTags(allTags);
        dto.setRoles(roles);
        dto.setWorkflows(workflows);
        return dto;
    }

    public AdminWorkflowListViewDto.RowDto toAdminWorkflowRowDto(Workflow workflow, Map<WorkflowStep, List<WorkflowStepUserDto>> usersByStep) {
        AdminWorkflowListViewDto.RowDto dto = new AdminWorkflowListViewDto.RowDto();
        dto.setId(workflow.getId());
        dto.setDescription(workflow.getDescription());
        dto.setTags(workflow.getTags() == null ? List.of() : workflow.getTags().stream().map(this::toAdminWorkflowTagDto).toList());
        dto.setFeatured(Boolean.TRUE.equals(workflow.getIsFeatured()));
        dto.setPublicUsage(Boolean.TRUE.equals(workflow.getPublicUsage()));
        dto.setRoles(workflow.getRoles() == null ? List.of() : workflow.getRoles().stream().sorted().toList());
        dto.setCreateDate(workflow.getCreateDate());
        if (workflow.getCreateBy() != null) {
            dto.setCreateByEppn(workflow.getCreateBy().getEppn());
        }
        dto.setWorkflowSteps(workflow.getWorkflowSteps() == null ? List.of() : mapWorkflowSteps(workflow.getWorkflowSteps(), usersByStep));
        dto.setDocumentsSourceUriPresent(workflow.getDocumentsSourceUri() != null);
        dto.setFromCode(Boolean.TRUE.equals(workflow.getFromCode()));
        return dto;
    }

    public AdminWorkflowListViewDto.StepDto toAdminWorkflowStepDto(WorkflowStep workflowStep, int index, List<WorkflowStepUserDto> users) {
        AdminWorkflowListViewDto.StepDto dto = new AdminWorkflowListViewDto.StepDto();
        dto.setIndex(index);
        dto.setUsers(users.stream().map(this::toAdminWorkflowUserDto).toList());
        dto.setChangeable(Boolean.TRUE.equals(workflowStep.getChangeable()));
        dto.setAutoSign(Boolean.TRUE.equals(workflowStep.getAutoSign()));
        return dto;
    }

    public AdminWorkflowListViewDto.UserDto toAdminWorkflowUserDto(WorkflowStepUserDto user) {
        AdminWorkflowListViewDto.UserDto dto = new AdminWorkflowListViewDto.UserDto();
        dto.setFirstname(user.getFirstname());
        dto.setName(user.getName());
        return dto;
    }

    public AdminWorkflowListViewDto.TagDto toAdminWorkflowTagDto(Tag tag) {
        AdminWorkflowListViewDto.TagDto dto = new AdminWorkflowListViewDto.TagDto();
        dto.setId(tag.getId());
        dto.setName(tagService.getDisplayName(tag));
        dto.setColor(tag.getDisplayColor());
        return dto;
    }

    public AdminWorkflowUpdateViewDto toAdminWorkflowUpdateViewDto(String workflowRole, Workflow workflow, Long nbWorkflowSignRequests, List<String> roles, List<AdminWorkflowUpdateViewDto.TagDto> allTags, List<Long> selectedTagIds, Map<WorkflowStep, List<WorkflowStepUserDto>> usersByStep) {
        AdminWorkflowUpdateViewDto dto = new AdminWorkflowUpdateViewDto();
        dto.setWorkflowRole(workflowRole);
        dto.setWorkflow(toAdminWorkflowUpdateWorkflowDto(workflow, usersByStep));
        dto.setNbWorkflowSignRequests(nbWorkflowSignRequests);
        dto.setRoles(roles);
        dto.setAllTags(allTags);
        dto.setSelectedTagIds(selectedTagIds);
        return dto;
    }

    public AdminWorkflowUpdateViewDto.WorkflowDto toAdminWorkflowUpdateWorkflowDto(Workflow workflow, Map<WorkflowStep, List<WorkflowStepUserDto>> usersByStep) {
        if (workflow == null) {
            return null;
        }
        AdminWorkflowUpdateViewDto.WorkflowDto dto = new AdminWorkflowUpdateViewDto.WorkflowDto();
        dto.setId(workflow.getId());
        dto.setDescription(workflow.getDescription());
        dto.setToken(workflow.getToken());
        dto.setMailFrom(workflow.getMailFrom());
        dto.setNamingTemplate(workflow.getNamingTemplate());
        dto.setIsFeatured(workflow.getIsFeatured());
        dto.setPublicUsage(workflow.getPublicUsage());
        dto.setRoles(workflow.getRoles() == null ? List.of() : workflow.getRoles().stream().sorted().toList());
        dto.setManagers(workflow.getManagers() == null ? List.of() : workflow.getManagers().stream().sorted().toList());
        dto.setDashboardRoles(workflow.getDashboardRoles() == null ? List.of() : workflow.getDashboardRoles().stream().sorted().toList());
        dto.setViewers(workflow.getViewers() == null ? List.of() : workflow.getViewers().stream().map(this::toAdminWorkflowViewerDto).toList());
        dto.setExternalAuths(workflow.getExternalAuths() == null ? List.of() : workflow.getExternalAuths().stream().sorted(Comparator.comparing(Enum::name)).toList());
        dto.setAuthorizedShareTypes(workflow.getAuthorizedShareTypes() == null ? List.of() : workflow.getAuthorizedShareTypes().stream().sorted(Comparator.comparing(Enum::name)).toList());
        dto.setSealAtEnd(workflow.getSealAtEnd());
        dto.setSendAlertToAllRecipients(workflow.getSendAlertToAllRecipients());
        dto.setOwnerSystem(workflow.getOwnerSystem());
        dto.setDisableDeleteByCreator(workflow.getDisableDeleteByCreator());
        dto.setAllowDeleteByInitiator(workflow.getAllowDeleteByInitiator());
        dto.setDisableUpdateByCreator(workflow.getDisableUpdateByCreator());
        dto.setAuthorizeReplayByCreator(workflow.getAuthorizeReplayByCreator());
        dto.setDisableEmailAlerts(workflow.getDisableEmailAlerts());
        dto.setForbidDownloadsBeforeEnd(workflow.getForbidDownloadsBeforeEnd());
        dto.setNbDaysBeforeExpire(workflow.getNbDaysBeforeExpire());
        dto.setNbDaysBeforeAutoReplay(workflow.getNbDaysBeforeAutoReplay());
        dto.setAuthorizeClone(workflow.getAuthorizeClone());
        dto.setExternalCanReaderAnnotations(workflow.getExternalCanReaderAnnotations());
        dto.setExternalCanEdit(workflow.getExternalCanEdit());
        dto.setExternalCanReaderAttachments(workflow.getExternalCanReaderAttachments());
        dto.setExternalCanEditAttachments(workflow.getExternalCanEditAttachments());
        dto.setDisableSidebarForExternal(workflow.getDisableSidebarForExternal());
        dto.setSignRequestParamsDetectionPattern(workflow.getSignRequestParamsDetectionPattern());
        dto.setScanPdfMetadatas(workflow.getScanPdfMetadatas());
        dto.setDocumentsSourceUri(workflow.getDocumentsSourceUri());
        dto.setUnzip(workflow.getUnzip());
        dto.setTargetNamingTemplate(workflow.getTargetNamingTemplate());
        dto.setStartArchiveDate(workflow.getStartArchiveDate());
        dto.setArchiveTarget(workflow.getArchiveTarget());
        dto.setTags(workflow.getTags() == null ? List.of() : workflow.getTags().stream().map(this::toAdminWorkflowUpdateTagDto).toList());
        dto.setTargetsOrdered(workflow.getTargets() == null ? List.of() : workflow.getTargets().stream()
                .sorted(Comparator.comparing(Target::getId, Comparator.nullsLast(Comparator.naturalOrder())))
                .map(this::toAdminWorkflowTargetDto)
                .toList());
        dto.setWorkflowSteps(workflow.getWorkflowSteps() == null ? List.of() : workflow.getWorkflowSteps().stream().map(step -> toAdminWorkflowStepDetailDto(step, WorkflowStepUserDto.forStep(step, usersByStep))).toList());
        dto.setFromCode(workflow.getFromCode());
        dto.setMessage(workflow.getMessage());
        dto.setDefaultCommentMessage(workflow.getDefaultCommentMessage());
        return dto;
    }

    public AdminWorkflowUpdateViewDto.TargetDto toAdminWorkflowTargetDto(Target target) {
        if (target == null) {
            return null;
        }
        AdminWorkflowUpdateViewDto.TargetDto dto = new AdminWorkflowUpdateViewDto.TargetDto();
        dto.setId(target.getId());
        dto.setProtectedTargetUri(target.getProtectedTargetUri());
        dto.setSendDocument(target.getSendDocument());
        dto.setSendReport(target.getSendReport());
        dto.setSendAttachment(target.getSendAttachment());
        dto.setSendZip(target.getSendZip());
        return dto;
    }

    public AdminWorkflowUpdateViewDto.WorkflowStepDto toAdminWorkflowStepDetailDto(WorkflowStep workflowStep, List<WorkflowStepUserDto> users) {
        if (workflowStep == null) {
            return null;
        }
        AdminWorkflowUpdateViewDto.WorkflowStepDto dto = new AdminWorkflowUpdateViewDto.WorkflowStepDto();
        dto.setId(workflowStep.getId());
        dto.setDescription(workflowStep.getDescription());
        dto.setAutoSign(workflowStep.getAutoSign());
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
        dto.setUsers(users.stream().map(this::toAdminWorkflowStepUserDto).toList());
        dto.setCertificat(toAdminWorkflowStepCertificatDto(workflowStep.getCertificat()));
        dto.setForceSignRequestParams(ExternalSignatureParamsDto.fromSignRequestParams(workflowStep.getForceSignRequestParams()));
        return dto;
    }

    public AdminWorkflowUpdateViewDto.CertificatDto toAdminWorkflowStepCertificatDto(Certificat certificat) {
        if (certificat == null) {
            return null;
        }
        AdminWorkflowUpdateViewDto.CertificatDto dto = new AdminWorkflowUpdateViewDto.CertificatDto();
        dto.setId(certificat.getId());
        return dto;
    }

    public AdminWorkflowUpdateViewDto.UserDto toAdminWorkflowStepUserDto(WorkflowStepUserDto user) {
        if (user == null) {
            return null;
        }
        AdminWorkflowUpdateViewDto.UserDto dto = new AdminWorkflowUpdateViewDto.UserDto();
        dto.setEppn(user.getEppn());
        dto.setEmail(user.getEmail());
        dto.setFirstname(user.getFirstname());
        dto.setName(user.getName());
        return dto;
    }

    public AdminWorkflowUpdateViewDto.ViewerDto toAdminWorkflowViewerDto(User user) {
        if (user == null) {
            return null;
        }
        AdminWorkflowUpdateViewDto.ViewerDto dto = new AdminWorkflowUpdateViewDto.ViewerDto();
        dto.setEmail(user.getEmail());
        dto.setFirstname(user.getFirstname());
        dto.setName(user.getName());
        return dto;
    }

    public AdminWorkflowUpdateViewDto.TagDto toAdminWorkflowUpdateTagDto(Tag tag) {
        if (tag == null) {
            return null;
        }
        AdminWorkflowUpdateViewDto.TagDto dto = new AdminWorkflowUpdateViewDto.TagDto();
        dto.setId(tag.getId());
        dto.setName(tagService.getDisplayName(tag));
        dto.setColor(tag.getDisplayColor());
        return dto;
    }

    private List<AdminWorkflowListViewDto.StepDto> mapWorkflowSteps(List<WorkflowStep> workflowSteps, Map<WorkflowStep, List<WorkflowStepUserDto>> usersByStep) {
        List<AdminWorkflowListViewDto.StepDto> steps = new java.util.ArrayList<>();
        for (int i = 0; i < workflowSteps.size(); i++) {
            steps.add(toAdminWorkflowStepDto(workflowSteps.get(i), i + 1, WorkflowStepUserDto.forStep(workflowSteps.get(i), usersByStep)));
        }
        return steps;
    }
}
