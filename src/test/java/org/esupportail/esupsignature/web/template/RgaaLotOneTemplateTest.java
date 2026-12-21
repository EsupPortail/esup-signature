package org.esupportail.esupsignature.web.template;

import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletContext;
import org.thymeleaf.context.WebContext;
import org.thymeleaf.web.servlet.JakartaServletWebApplication;

import java.util.List;
import java.util.Locale;
import java.util.ResourceBundle;

import static org.assertj.core.api.Assertions.assertThat;
import static org.esupportail.esupsignature.web.template.RgaaLotOneTestSupport.render;

class RgaaLotOneTemplateTest {

    @Test
    void signInBrandImagesHaveAccessibleNames() {
        MockServletContext mockServletContext = new MockServletContext();
        WebContext webContext = new WebContext(JakartaServletWebApplication.buildApplication(mockServletContext)
                .buildExchange(new MockHttpServletRequest(mockServletContext), new MockHttpServletResponse()), Locale.FRENCH);
        webContext.setVariable("securityServices", List.of());
        Document header = render("signin", webContext, ".es-auth-card-header");
        assertThat(header.select("img, svg[role=img]")).isNotEmpty().allSatisfy(logo -> {
            String accessibleName = logo.attr("aria-label");
            if (accessibleName.isBlank()) {
                accessibleName = logo.attr("alt");
            }
            assertThat(accessibleName).as("Accessible name of %s", logo.tagName()).isNotBlank();
        });
    }

    @Test
    void pdfProgressReferencesItsVisibleLoadingLabel() {
        Document document = render("user/signrequests/includes/workspace", ".progress");
        Element progress = document.selectFirst("[role=progressbar]");
        Element label = document.getElementById(progress.attr("aria-labelledby"));
        assertThat(label).isNotNull();
        assertThat(label.text()).isNotBlank();
        assertThat(label.hasClass("es-progress-label")).isTrue();
    }

    @Test
    void deleteConfirmationHasALocalizedTitle() {
        Element template = render("fragments/signbooks/client-templates", "#es-id-signbook-delete-confirm-template")
                .selectFirst("template");
        assertThat(template.attr("data-title")).isEqualTo(
                ResourceBundle.getBundle("i18n/messages", Locale.FRENCH,
                        ResourceBundle.Control.getNoFallbackControl(ResourceBundle.Control.FORMAT_DEFAULT)).getString("client.signbooks.deleteTitle"));
    }

    @Test
    void fileInputsDoNotReferenceMissingDescriptions() {
        Document document = render("user/users/update", "#es-id-vanilla-upload", "#es-id-input-group-file03");
        document.body().appendChildren(render("fragments/signatures/editor", "#es-id-vanilla-upload").body().children());
        assertThat(document.select("input[type=file]")).hasSize(2);
        assertThat(document.select("[aria-describedby]")).isEmpty();
    }

}
