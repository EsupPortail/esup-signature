package org.esupportail.esupsignature.web.controller.user;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.service.utils.sign.MobileSignTokenService;
import org.esupportail.esupsignature.service.SignTextpartPrefillService;
import org.esupportail.esupsignature.service.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class UserPersonalPropertiesTest {
    private final SignTextpartPrefillService signTextpartPrefillService = mock(SignTextpartPrefillService.class);
    private final UserService userService = mock(UserService.class);
    private final MobileSignTokenService mobileSignTokenService = mock(MobileSignTokenService.class);
    private MockMvc mockMvc;

    @BeforeEach
    void setup() {
        UserController controller = new UserController(null, null, userService, null, null, null, null,
                null, null, new GlobalProperties(), mobileSignTokenService, new ObjectMapper(), signTextpartPrefillService, null);
        mockMvc = MockMvcBuilders.standaloneSetup(controller).build();
    }

    @org.junit.jupiter.api.Test
    void appendsAnIndependentRowFragment() throws Exception {
        mockMvc.perform(request(HttpMethod.GET, "/user/users/personal-properties/row"))
                .andExpect(status().isOk())
                .andExpect(view().name("user/users/includes/personal-properties :: new-row"))
                .andExpect(model().attributeExists("rowId"));
        verifyNoInteractions(signTextpartPrefillService, userService);
    }

    @org.junit.jupiter.api.Test
    void savesSeveralRowsAndPreservesCommasAndBracketsInLabels() throws Exception {
        mockMvc.perform(request(HttpMethod.POST, "/user/users/personal-properties")
                        .flashAttr("authUserEppn", "alice")
                        .param("personalProperties[department]", "Research")
                        .param("personalProperties[custom:Service [équipe]]", "Support")
                        .param("newLabels", "Fonction, service", "Site")
                        .param("newValues", "Responsable, informatique", "Paris"))
                .andExpect(status().isOk())
                .andExpect(view().name("user/users/includes/personal-properties :: section"))
                .andExpect(model().attribute("personalPropertiesSaved", true));
        verify(signTextpartPrefillService).updatePersonalPropertiesTable("alice",
                Map.of("department", "Research", "custom:Service [équipe]", "Support"),
                java.util.List.of("Fonction, service", "Site"), java.util.List.of("Responsable, informatique", "Paris"));
        verify(signTextpartPrefillService).resolve("alice");
        verifyNoInteractions(userService, mobileSignTokenService);
    }

    @org.junit.jupiter.api.Test
    void validationErrorOnlyReplacesTheStatusAndPreservesUnsavedRows() throws Exception {
        doThrow(new ResponseStatusException(HttpStatus.FORBIDDEN, "locked")).when(signTextpartPrefillService)
                .updatePersonalPropertiesTable("alice", Map.of("title", "Forged"), java.util.List.of(), java.util.List.of());
        mockMvc.perform(request(HttpMethod.POST, "/user/users/personal-properties")
                        .flashAttr("authUserEppn", "alice").param("personalProperties[title]", "Forged"))
                .andExpect(status().isOk())
                .andExpect(header().string("HX-Retarget", "#es-personal-properties-status"))
                .andExpect(header().string("HX-Reswap", "innerHTML"))
                .andExpect(view().name("user/users/includes/personal-properties :: error"))
                .andExpect(model().attribute("personalPropertiesError", "locked"));
        verify(signTextpartPrefillService, never()).resolve(anyString());
        verifyNoInteractions(userService, mobileSignTokenService);
    }

    @ParameterizedTest
    @ValueSource(strings = {"POST", "PUT"})
    void generalProfileSaveDoesNotOverwriteTheIndependentlySavedTable(String method) throws Exception {
        mockMvc.perform(request(HttpMethod.valueOf(method), "/user/users")
                        .flashAttr("authUserEppn", "alice").header("Referer", "/user/users")
                        .param("name", "Martin"))
                .andExpect(status().is3xxRedirection()).andExpect(redirectedUrl("/user/users"));
        verifyNoInteractions(signTextpartPrefillService);
        verify(mobileSignTokenService).consumePendingSignaturePreview(null, "alice", null);
    }
}
