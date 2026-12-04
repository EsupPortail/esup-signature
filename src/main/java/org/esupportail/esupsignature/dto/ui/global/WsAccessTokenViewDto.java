package org.esupportail.esupsignature.dto.ui.global;

import java.util.ArrayList;
import java.util.List;

public class WsAccessTokenViewDto {
    private Long id;
    private String appName;
    private String token;
    private List<WorkflowDto> workflows = new ArrayList<>();

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getAppName() {
        return appName;
    }

    public void setAppName(String appName) {
        this.appName = appName;
    }

    public String getToken() {
        return token;
    }

    public void setToken(String token) {
        this.token = token;
    }

    public List<WorkflowDto> getWorkflows() {
        return workflows;
    }

    public void setWorkflows(List<WorkflowDto> workflows) {
        this.workflows = workflows;
    }

    public boolean containsWorkflowId(Long workflowId) {
        return workflows.stream().anyMatch(workflow -> workflow.getId().equals(workflowId));
    }

    public static class WorkflowDto {
        private Long id;
        private String description;

        public WorkflowDto(Long id, String description) {
            this.id = id;
            this.description = description;
        }

        public Long getId() {
            return id;
        }

        public void setId(Long id) {
            this.id = id;
        }

        public String getDescription() {
            return description;
        }

        public void setDescription(String description) {
            this.description = description;
        }
    }
}
