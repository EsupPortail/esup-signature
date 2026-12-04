package org.esupportail.esupsignature.web.template;

import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.esupportail.esupsignature.web.template.RgaaLotOneTestSupport.render;

class RgaaLotOneTemplateTest {

    @Test
    void signInLogoHasAnAccessibleApplicationName() {
        Element logo = render("signin", "#logo2").selectFirst("svg");
        assertThat(logo.attr("role")).isEqualTo("img");
        assertThat(logo.attr("aria-label")).isEqualTo("Esup Signature");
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
        assertThat(template.attr("data-title")).isEqualTo("Supprimer les demandes sélectionnées");
    }

    @Test
    void fileInputsDoNotReferenceMissingDescriptions() {
        Document document = render("user/users/update", "#es-id-vanilla-upload", "#es-id-input-group-file03");
        document.body().appendChildren(render("fragments/signatures/editor", "#es-id-vanilla-upload").body().children());
        assertThat(document.select("input[type=file]")).hasSize(2);
        assertThat(document.select("[aria-describedby]")).isEmpty();
    }

}
