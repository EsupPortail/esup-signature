package org.esupportail.esupsignature.web.controller.user;

import org.esupportail.esupsignature.dto.page.user.wiz.PersonalWorkflowUpdateDto;
import org.esupportail.esupsignature.service.WorkflowService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class PersonalWorkflowSaveControllerTest {
    private final WorkflowService workflowService = mock(WorkflowService.class);
    private final MockMvc mockMvc = MockMvcBuilders.standaloneSetup(
            new WorkflowController(workflowService, null, null, null, null)).build();

    @Test
    void savesGeneralSettingsAndSeveralStepsBeforeRedirecting() throws Exception {
        mockMvc.perform(post("/user/workflows/save/10").flashAttr("authUserEppn", "owner")
                .param("generalChanged", "true").param("name", "Edited")
                .param("viewers[0]", "first@example.org").param("viewers[1]", "second@example.org")
                .param("steps[0].id", "20").param("steps[0].signType", "signature").param("steps[0].description", "First")
                .param("steps[0].forceSignatureParamsEnabled", "true").param("steps[0].appearance.extraText", "Text")
                .param("steps[1].id", "21").param("steps[1].signType", "visa").param("steps[1].description", "Second")
                .param("selectedStepId", "21"))
                .andExpect(header().string("HX-Redirect", "/user/workflows/10#es-id-workflow-step-21"));
        ArgumentCaptor<PersonalWorkflowUpdateDto> update = ArgumentCaptor.forClass(PersonalWorkflowUpdateDto.class);
        verify(workflowService).savePersonalWorkflow(eq(10L), update.capture());
        assertThat(update.getValue().isGeneralChanged()).isTrue();
        assertThat(update.getValue().getViewers()).containsExactly("first@example.org", "second@example.org");
        assertThat(update.getValue().getSteps()).hasSize(2);
        assertThat(update.getValue().getSteps().get(0).getAppearance().getExtraText()).isEqualTo("Text");
        assertThat(update.getValue().getSteps().get(1).isForceSignatureParamsEnabled()).isFalse();
    }

    @Test
    void failureKeepsThePageAndDisplaysFeedbackWithoutRedirect() throws Exception {
        doThrow(new IllegalArgumentException()).when(workflowService).savePersonalWorkflow(eq(10L), any());
        mockMvc.perform(post("/user/workflows/save/10").flashAttr("authUserEppn", "owner"))
                .andExpect(header().doesNotExist("HX-Redirect"))
                .andExpect(model().attribute("workflowSaveFailed", true))
                .andExpect(view().name("user/workflows/save-feedback :: feedback"));
    }

    @Test
    void bindingFailureDoesNotSaveOrRedirect() throws Exception {
        mockMvc.perform(post("/user/workflows/save/10").flashAttr("authUserEppn", "owner")
                .param("steps[0].id", "invalid"))
                .andExpect(header().doesNotExist("HX-Redirect"))
                .andExpect(model().attribute("workflowSaveFailed", true));
        verifyNoInteractions(workflowService);
    }
}
