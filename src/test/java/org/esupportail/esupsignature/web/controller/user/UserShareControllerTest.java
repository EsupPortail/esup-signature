package org.esupportail.esupsignature.web.controller.user;

import org.esupportail.esupsignature.dto.page.user.share.UserShareViewDto;
import org.esupportail.esupsignature.service.WorkflowService;
import org.esupportail.esupsignature.service.UserService;
import org.esupportail.esupsignature.service.FormService;
import org.esupportail.esupsignature.service.UserShareService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.Optional;

import static org.mockito.Mockito.*;
import static org.mockito.AdditionalMatchers.aryEq;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class UserShareControllerTest {
    private final UserShareService userShareService = mock(UserShareService.class);
    private MockMvc mockMvc;

    @BeforeEach
    void setup() {
        UserShareController userShareController = new UserShareController(
                userShareService, mock(UserService.class), mock(FormService.class), mock(WorkflowService.class));
        mockMvc = MockMvcBuilders.standaloneSetup(userShareController).build();
        UserShareViewDto userShareViewDto = new UserShareViewDto();
        userShareViewDto.setId(8220L);
        when(userShareService.getUserShareViewByIdAndUser(8220L, "owner")).thenReturn(Optional.of(userShareViewDto));
    }

    @Test
    void htmxLoadsOnlyOwnedDelegationModal() throws Exception {
        mockMvc.perform(get("/user/users/shares/update/8220").flashAttr("authUserEppn", "owner").header("HX-Request", "true"))
                .andExpect(status().isOk()).andExpect(view().name("user/users/shares/update :: editModal"))
                .andExpect(model().attributeExists("userShare"));
    }

    @Test
    void oldUrlRedirectsToListWithRequestedDelegation() throws Exception {
        mockMvc.perform(get("/user/users/shares/update/8220").flashAttr("authUserEppn", "owner"))
                .andExpect(status().is3xxRedirection()).andExpect(redirectedUrl("/user/users/shares?edit=8220"));
    }

    @Test
    void htmxCannotLoadSomeoneElsesDelegation() throws Exception {
        mockMvc.perform(get("/user/users/shares/update/8220").flashAttr("authUserEppn", "other").header("HX-Request", "true"))
                .andExpect(status().isForbidden());
    }

    @Test
    void modalStillSavesThroughExistingOwnerCheckedService() throws Exception {
        mockMvc.perform(post("/user/users/shares/update/8220").flashAttr("authUserEppn", "owner")
                        .param("types", "sign").param("userIds", "delegate@example.org")
                        .param("beginDate", "").param("endDate", "").param("includePreviousSignBooks", "on"))
                .andExpect(status().is3xxRedirection()).andExpect(redirectedUrl("/user/users/shares"));
        verify(userShareService).updateUserShare(eq("owner"), aryEq(new String[]{"sign"}),
                aryEq(new String[]{"delegate@example.org"}), eq(""), eq(""), eq(8220L), isNull(), isNull(), eq(true));
    }
    @Test
    void workspaceSaveReturnsFeedbackInsteadOfRedirecting() throws Exception {
        mockMvc.perform(post("/user/users/shares/update/8220").flashAttr("authUserEppn", "owner")
                        .header("X-ES-Settings", "true").header("HX-Request", "true")
                        .param("types", "sign").param("userIds", "delegate@example.org")
                        .param("beginDate", "").param("endDate", ""))
                .andExpect(status().isOk())
                .andExpect(view().name("fragments/users/settings-result :: result"))
                .andExpect(model().attribute("settingsSuccess", true))
                .andExpect(model().attribute("settingsMessageKey", "settings.operation.delegationSaved"));
    }

    @Test
    void workspaceBusinessErrorIsReturnedWithoutLosingTheForm() throws Exception {
        doThrow(new org.esupportail.esupsignature.exception.EsupSignatureUserException("Accès refusé"))
                .when(userShareService).updateUserShare(anyString(), any(), any(), anyString(), anyString(), anyLong(), any(), any(), anyBoolean());
        mockMvc.perform(post("/user/users/shares/update/8220").flashAttr("authUserEppn", "owner")
                        .header("X-ES-Settings", "true").param("types", "sign").param("userIds", "delegate@example.org")
                        .param("beginDate", "").param("endDate", ""))
                .andExpect(status().isOk())
                .andExpect(view().name("fragments/users/settings-result :: result"))
                .andExpect(model().attribute("settingsSuccess", false));
    }

}
