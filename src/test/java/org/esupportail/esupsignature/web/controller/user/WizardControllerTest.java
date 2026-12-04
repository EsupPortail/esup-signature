package org.esupportail.esupsignature.web.controller.user;

import org.esupportail.esupsignature.ExpectedErrorLogsExtension;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.StaticMessageSource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;

import java.sql.SQLException;
import java.util.Locale;
import java.util.List;
import org.esupportail.esupsignature.entity.SignBook;
import org.esupportail.esupsignature.service.SignBookService;
import org.esupportail.esupsignature.dto.page.user.signbook.RequestTagSelectionDto;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import static org.assertj.core.api.Assertions.assertThat;

class WizardControllerTest {

    @RegisterExtension
    final ExpectedErrorLogsExtension expectedLogs = new ExpectedErrorLogsExtension(
            WizardController.class);
    @Test
    void wizardCreationAcceptsTagIdsAndOnlyStandaloneWizardsLoadOptions() throws Exception {
        SignBookService service = mock(SignBookService.class);
        SignBook signBook = new SignBook();
        signBook.setId(42L);
        when(service.createSignBook(null, null, "Auto signature", "owner", false, null, List.of(2L, 3L))).thenReturn(signBook);
        WizardController controller = new WizardController(null, null, null, service, null, null, null, new StaticMessageSource());
        MockMvcBuilders.standaloneSetup(controller).build().perform(post("/user/wizard/wiz-create-sign/self")
                        .flashAttr("userEppn", "owner").flashAttr("authUserEppn", "owner").param("tagIds", "2", "3"))
                .andExpect(status().isOk());
        verify(service).createSignBook(null, null, "Auto signature", "owner", false, null, List.of(2L, 3L));
        StaticMessageSource messages = new StaticMessageSource();
        messages.addMessage("wizard.request.creation.custom", Locale.FRENCH, "Création");
        controller = new WizardController(null, null, null, service, null, null, null, messages);
        RequestTagSelectionDto selection = new RequestTagSelectionDto();
        when(service.getAvailableRequestTagSelection()).thenReturn(selection);
        for (String type : List.of("self", "fast")) {
            ExtendedModelMap model = new ExtendedModelMap();
            controller.wizStartSign(type, "owner", "owner", null, model, Locale.FRENCH);
            assertThat(model.get("requestTags")).isSameAs(selection);
        }
    }

    @Test
    void returnsLocalizedMessageWithoutSqlDetails() {
        StaticMessageSource messages = new StaticMessageSource();
        messages.addMessage("wizard.save.value-too-long", Locale.FRENCH, "Réduisez le titre");
        messages.addMessage("wizard.save.error", Locale.FRENCH, "Réessayez");
        WizardController controller = new WizardController(null, null, null, null, null, null, null, messages);
        DataIntegrityViolationException exception = new DataIntegrityViolationException("SQL details",
                new SQLException("Database details", "22001"));
        assertThat(controller.handleSaveException(exception, Locale.FRENCH).getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(controller.handleSaveException(exception, Locale.FRENCH).getBody()).containsEntry("message", "Réduisez le titre");
        assertThat(controller.handleSaveException(new DataIntegrityViolationException("SQL details"), Locale.FRENCH)
                .getBody()).containsEntry("message", "Réessayez");
    }
}
