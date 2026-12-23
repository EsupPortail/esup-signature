package org.esupportail.esupsignature.web.controller.user;

import org.esupportail.esupsignature.dto.ui.global.UiGlobalPropertiesDto.ExternalSignatureParamsDto;
import org.esupportail.esupsignature.entity.enums.SignType;
import org.esupportail.esupsignature.service.WorkflowStepService;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;

class WorkflowStepConfigurationControllerTest {
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void savesGeneralAndAppearanceSettingsThroughOneRequest(boolean enabled) throws Exception {
        WorkflowStepService steps = mock(WorkflowStepService.class);
        when(steps.updateStep(eq(10L), eq(0), eq(SignType.signature), eq("Edited"),
                isNull(), isNull(), isNull(), isNull(), isNull(), isNull(), isNull(), isNull(),
                eq(false), isNull(), isNull(), isNull(), isNull(), anyBoolean(), any(ExternalSignatureParamsDto.class)))
                .thenReturn(20L);
        WorkflowController workflowController = new WorkflowController(null, steps, null, null, null);
        MockMvc mvc = MockMvcBuilders.standaloneSetup(workflowController).build();
        MockHttpServletRequestBuilder request = post("/user/workflows/update-step/10/0")
                .flashAttr("authUserEppn", "owner").param("description", "Edited")
                .param("autoSign", "true").param("certificatId", "42").param("signType", "signature").param("extraName", "true").param("extraText", "Required text");
        if (enabled) {
            request.param("forceSignatureParamsEnabled", "true");
        }

        mvc.perform(request).andExpect(redirectedUrl("/user/workflows/10#es-id-workflow-step-20"));

        ArgumentCaptor<ExternalSignatureParamsDto> appearance = ArgumentCaptor.forClass(ExternalSignatureParamsDto.class);
        verify(steps).updateStep(eq(10L), eq(0), eq(SignType.signature), eq("Edited"),
                isNull(), isNull(), isNull(), isNull(), isNull(), isNull(), isNull(), isNull(),
                eq(false), isNull(), isNull(), isNull(), isNull(), eq(enabled), appearance.capture());
        assertThat(appearance.getValue().getExtraName()).isTrue();
        assertThat(appearance.getValue().getExtraText()).isEqualTo("Required text");
        verifyNoMoreInteractions(steps);
    }
}
