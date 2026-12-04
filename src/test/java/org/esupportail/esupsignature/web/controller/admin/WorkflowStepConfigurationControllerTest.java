package org.esupportail.esupsignature.web.controller.admin;

import org.esupportail.esupsignature.dto.ui.global.UiGlobalPropertiesDto.ExternalSignatureParamsDto;
import org.esupportail.esupsignature.entity.enums.SignType;
import org.esupportail.esupsignature.service.UserService;
import org.esupportail.esupsignature.service.WorkflowStepService;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;
import java.util.Set;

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
        UserService users = mock(UserService.class);
        when(users.getRoles("admin")).thenReturn(Set.of("ROLE_ADMIN"));
        when(steps.updateStep(eq(10L), eq(0), eq(SignType.signature), eq("Edited"),
                isNull(), isNull(), isNull(), isNull(), isNull(), isNull(), isNull(), isNull(),
                isNull(), isNull(), isNull(), isNull(), isNull(), anyBoolean(), any(ExternalSignatureParamsDto.class)))
                .thenReturn(20L);
        WorkflowAdminController controller = new WorkflowAdminController(null, users, null, null, null,
                steps, null, null, List.of(), null, null, null, null);
        MockMvc mvc = MockMvcBuilders.standaloneSetup(controller).build();
        MockHttpServletRequestBuilder request = post("/admin/workflows/update-step/10/0")
                .flashAttr("authUserEppn", "admin").param("description", "Edited")
                .param("signType", "signature").param("extraName", "true").param("extraText", "Required text");
        if (enabled) {
            request.param("forceSignatureParamsEnabled", "true");
        }

        mvc.perform(request).andExpect(redirectedUrl("/admin/workflows/steps/10#es-id-workflow-step-20"));

        ArgumentCaptor<ExternalSignatureParamsDto> appearance = ArgumentCaptor.forClass(ExternalSignatureParamsDto.class);
        verify(steps).updateStep(eq(10L), eq(0), eq(SignType.signature), eq("Edited"),
                isNull(), isNull(), isNull(), isNull(), isNull(), isNull(), isNull(), isNull(),
                isNull(), isNull(), isNull(), isNull(), isNull(), eq(enabled), appearance.capture());
        assertThat(appearance.getValue().getExtraName()).isTrue();
        assertThat(appearance.getValue().getExtraText()).isEqualTo("Required text");
        verifyNoMoreInteractions(steps);
    }
}
