package org.esupportail.esupsignature.web.controller.admin;

import org.esupportail.esupsignature.entity.Form;
import org.esupportail.esupsignature.entity.Document;
import org.esupportail.esupsignature.service.FormService;
import org.esupportail.esupsignature.service.UserService;
import org.junit.jupiter.api.Test;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

class FormAdminControllerGenerateTest {
    @Test
    void redirectsAdminWithoutTemplateToSettings() throws Exception {
        verifyRedirect(null, Set.of("ROLE_ADMIN"), "redirect:/admin/forms/update/42");
    }

    @Test
    void redirectsManagerWithoutTemplateToSettings() throws Exception {
        verifyRedirect(null, Set.of("ROLE_MANAGER"), "redirect:/manager/forms/update/42");
    }

    @Test
    void keepsFieldsRedirectWithTemplate() throws Exception {
        verifyRedirect(new Document(), Set.of("ROLE_ADMIN"), "redirect:/admin/forms/42/fields");
    }

    private void verifyRedirect(Document document, Set<String> roles, String expected) throws Exception {
        FormService formService = mock(FormService.class);
        UserService userService = mock(UserService.class);
        Form form = new Form();
        form.setId(42L);
        form.setDocument(document);
        when(formService.generateForm(null, "name", "title", 1L, "none", null, false, "user", null)).thenReturn(form);
        when(userService.getRoles("user")).thenReturn(roles);
        FormAdminController controller = new FormAdminController(formService, userService, null, null, null, null, null, null, null, null, null, null);

        assertEquals(expected, controller.generate("user", null, "name", "title", 1L, "none", null,
                null, false, new RedirectAttributesModelMap()));
    }
}
