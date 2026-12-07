package org.esupportail.esupsignature.web.controller.user;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.entity.User;
import org.esupportail.esupsignature.service.utils.sign.MobileSignTokenService;
import org.esupportail.esupsignature.service.UserPropertieService;
import org.esupportail.esupsignature.service.UserService;
import org.esupportail.esupsignature.service.security.oauth.OidcAttributeService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.Map;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class UserSettingsOperationsTest {
    private final UserService userService = mock(UserService.class);
    private final UserPropertieService userPropertieService = mock(UserPropertieService.class);
    private final MobileSignTokenService mobileSignTokenService = mock(MobileSignTokenService.class);
    private MockMvc mockMvc;

    @BeforeEach
    void setup() {
        mockMvc = settingsMvc(null);
    }

    private MockMvc settingsMvc(OidcAttributeService oidcAttributeService) {
        UserController userController = new UserController(null, null, userService, null,
                userPropertieService, null, null, null, null, new GlobalProperties(),
                mobileSignTokenService, new ObjectMapper(), null, oidcAttributeService);
        return MockMvcBuilders.standaloneSetup(userController).build();
    }

    @Test
    void preferencesIncludeOidcAttributesWhenAvailable() throws Exception {
        OidcAttributeService oidcAttributeService = mock(OidcAttributeService.class);
        Map<String, String> attributes = Map.of("fonction", "Responsable");
        when(oidcAttributeService.getAttributes("owner")).thenReturn(attributes);

        settingsMvc(oidcAttributeService).perform(get("/user/users").flashAttr("authUserEppn", "owner"))
                .andExpect(status().isOk())
                .andExpect(model().attribute("oidcAttributes", attributes));
    }

    @Test
    void preferencesLoadWhenOidcAttributesAreDisabled() throws Exception {
        mockMvc.perform(get("/user/users").flashAttr("authUserEppn", "owner"))
                .andExpect(status().isOk())
                .andExpect(model().attributeDoesNotExist("oidcAttributes"));
    }

    @Test
    void preferencesReturnLocalFeedbackAndKeepTheExistingCompleteSaveContract() throws Exception {
        mockMvc.perform(post("/user/users").flashAttr("authUserEppn", "owner")
                        .header("X-ES-Settings", "true").param("saveSignRequestParams", "true")
                        .param("returnToHomeAfterSign", "true").param("signImageBase64", "signature"))
                .andExpect(status().isOk()).andExpect(view().name("fragments/users/settings-result :: result"))
                .andExpect(model().attribute("settingsSuccess", true));
        verify(userService).updateUserAndSignRequestParams(eq("owner"), eq("signature"), eq(true), eq(true),
                isNull(), isNull(), isNull(), isNull(), isNull());
        verify(mobileSignTokenService).consumePendingSignaturePreview(null, "owner", "signature");
    }

    @Test
    void deletingAnEntryDoesNotRedirectTheWorkspace() throws Exception {
        mockMvc.perform(delete("/user/users/delete-user-propertie/22").flashAttr("authUserEppn", "owner")
                        .header("X-ES-Settings", "true"))
                .andExpect(status().isOk()).andExpect(view().name("fragments/users/settings-result :: result"))
                .andExpect(model().attribute("settingsSuccess", true));
        verify(userPropertieService).delete("owner", 22L);
    }

    @Test
    void signatureChoiceDoesNotSaveOrResetOtherPreferences() throws Exception {
        mockMvc.perform(post("/user/users/set-default-sign-image/999997").flashAttr("authUserEppn", "owner")
                        .header("X-ES-Settings", "true"))
                .andExpect(status().isOk()).andExpect(view().name("fragments/users/settings-result :: result"));
        verify(userService).setDefaultSignImage("owner", 999997);
        verifyNoMoreInteractions(userService);
    }

    @Test
    void renewingTokenReturnsItsNewValueWithoutResubmittingTheForm() throws Exception {
        User user = new User();
        user.setAccessToken("renewed-token");
        when(userService.getByEppn("owner")).thenReturn(user);
        mockMvc.perform(post("/user/users/renew-token").flashAttr("authUserEppn", "owner")
                        .header("X-ES-Settings", "true"))
                .andExpect(status().isOk()).andExpect(view().name("fragments/users/settings-result :: result"))
                .andExpect(model().attribute("settingsAccessToken", "renewed-token"));
        verify(userService).renewToken("owner");
    }

    @Test
    void previousPageUrlsRedirectToTheCanonicalWorkspace() throws Exception {
        mockMvc.perform(get("/user/users/replace")).andExpect(redirectedUrl("/user/users#remplacement"));
        mockMvc.perform(get("/user/users/properties")).andExpect(redirectedUrl("/user/users#saisies"));
        verifyNoInteractions(userService, userPropertieService);
    }
}
