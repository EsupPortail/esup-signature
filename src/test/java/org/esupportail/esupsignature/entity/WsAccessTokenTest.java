package org.esupportail.esupsignature.entity;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class WsAccessTokenTest {

    @Test
    void containsWorkflowIdMatchesDistinctEntityInstancesByPersistentId() {
        Workflow assignedWorkflow = new Workflow();
        assignedWorkflow.setId(42L);
        Workflow workflowFromSelectionList = new Workflow();
        workflowFromSelectionList.setId(42L);
        WsAccessToken wsAccessToken = new WsAccessToken();
        wsAccessToken.getWorkflows().add(assignedWorkflow);

        assertThat(wsAccessToken.getWorkflows()).doesNotContain(workflowFromSelectionList);
        assertThat(wsAccessToken.containsWorkflowId(workflowFromSelectionList.getId())).isTrue();
    }

    @Test
    void containsWorkflowIdRejectsUnassignedWorkflow() {
        Workflow assignedWorkflow = new Workflow();
        assignedWorkflow.setId(42L);
        WsAccessToken wsAccessToken = new WsAccessToken();
        wsAccessToken.getWorkflows().add(assignedWorkflow);

        assertThat(wsAccessToken.containsWorkflowId(84L)).isFalse();
    }
}
