package org.esupportail.esupsignature.dto.ws;

import java.util.List;
import org.esupportail.esupsignature.dto.ui.global.WorkflowStepUserDto;

public class ComputedWorkflowDto {
    private Long id;
    private List<StepDto> workflowSteps;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public List<StepDto> getWorkflowSteps() { return workflowSteps; }
    public void setWorkflowSteps(List<StepDto> workflowSteps) { this.workflowSteps = workflowSteps; }

    public static class StepDto extends WorkflowStepDto {
        private Long id;
        private String sealCertificatName;
        public String getSealCertificatName() { return sealCertificatName; }
        public void setSealCertificatName(String value) { sealCertificatName = value; }
        private Long certificatId;
        private List<WorkflowStepUserDto> users;
        public Long getId() { return id; }
        public void setId(Long id) { this.id = id; }
        public Long getCertificatId() { return certificatId; }
        public void setCertificatId(Long certificatId) { this.certificatId = certificatId; }
        public List<WorkflowStepUserDto> getUsers() { return users; }
        public void setUsers(List<WorkflowStepUserDto> users) { this.users = users; }
    }
}
