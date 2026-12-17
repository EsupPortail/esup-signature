package org.esupportail.esupsignature.web.controller;

import org.esupportail.esupsignature.service.I18nMessageService;
import java.util.Locale;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

class I18nControllerTest {

    @Test
    void exposesOnlyTheSelectedJavaScriptMessagesInTheRequestedLocale() throws Exception {
        ResourceBundleMessageSource messageSource = new ResourceBundleMessageSource();
        messageSource.setBasename("i18n/messages");
        messageSource.setDefaultEncoding("UTF-8");
        messageSource.setFallbackToSystemLocale(false);
        I18nController controller = new I18nController(new I18nMessageService(messageSource), new ObjectMapper());

        ResponseEntity<String> response = controller.messages(Locale.ENGLISH);

        assertThat(response.getHeaders().getContentType()).hasToString("application/javascript");
        assertThat(response.getHeaders().getContentLanguage()).isEqualTo(Locale.ENGLISH);
        assertThat(response.getBody())
                .contains("globalThis.esupLocale = \"en\"")
                .contains("globalThis.esupMessages")
                .contains("\"home.search.addTag\":\"Add a tag\"")
                .contains("\"common.action.cancel\":\"Cancel\"")
                .contains("\"colorPicker.input\":\"Color value\"")
                .contains("globalThis.esupMessage")
                .doesNotContain("application.rssi");
    }

    @Test
    void exposesTranslatedBulkSigningError() throws Exception {
        ResourceBundleMessageSource messageSource = new ResourceBundleMessageSource();
        messageSource.setBasename("i18n/messages");
        messageSource.setDefaultEncoding("UTF-8");
        messageSource.setFallbackToSystemLocale(false);
        I18nController controller = new I18nController(new I18nMessageService(messageSource), new ObjectMapper());
        assertThat(controller.messages(Locale.FRENCH).getBody()).contains(
                "\"report.massSign.error\":\"La signature en masse a rencontré une erreur. Consultez les rapports de signature en masse pour en connaître le résultat.\"");
    }

}
