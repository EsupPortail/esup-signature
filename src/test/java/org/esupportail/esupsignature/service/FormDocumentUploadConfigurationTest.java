package org.esupportail.esupsignature.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.esupportail.esupsignature.dto.mapper.UiWorkflowMapper;
import org.esupportail.esupsignature.entity.Form;
import org.esupportail.esupsignature.entity.User;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class FormDocumentUploadConfigurationTest {
    @Test
    void importedOptionIsSavedAndLegacyImportKeepsDefaultDisabled() throws Exception {
        UserService userService = mock(UserService.class);
        UserShareService userShareService = mock(UserShareService.class);
        ObjectMapper objectMapper = new ObjectMapper();
        FormService formService = spy(new FormService(null, null, null, userShareService, null, null,
                null, null, userService, null, null, null, null, objectMapper, null));
        Form form = new Form();
        form.setId(7L);
        form.setDocument(null);
        doReturn(form).when(formService).getById(7L);
        User user = new User();
        user.setRoles(Set.of("ROLE_ADMIN"));
        when(userService.getByEppn("admin")).thenReturn(user);
        formService.setFormSetupFromJson(7L, new ByteArrayInputStream(
                "{\"requireDocumentUpload\":true}".getBytes(StandardCharsets.UTF_8)), "admin");
        assertTrue(form.getRequireDocumentUpload());
        try (java.io.InputStream inputStream = formService.getJsonFormSetup(7L)) {
            assertTrue(objectMapper.readTree(inputStream).get("requireDocumentUpload").asBoolean());
        }
        formService.setFormSetupFromJson(7L, new ByteArrayInputStream(
                "{}".getBytes(StandardCharsets.UTF_8)), "admin");
        assertFalse(form.getRequireDocumentUpload());
    }

    @Test
    void wizardReceivesUploadRequirementWithoutInputFields() {
        Form form = new Form();
        form.setRequireDocumentUpload(true);
        UiWorkflowMapper uiWorkflowMapper = new UiWorkflowMapper(null);
        assertTrue(uiWorkflowMapper.toStartFormViewDto(form, null, "user").getRequireDocumentUpload());
        assertTrue(form.getFields().isEmpty());
    }
}
