package org.esupportail.esupsignature.service.mail;

import org.esupportail.esupsignature.entity.SignBook;
import org.esupportail.esupsignature.service.utils.file.NamingTemplate;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.context.support.StaticMessageSource;

import java.util.Locale;
import java.util.ResourceBundle;

import static org.assertj.core.api.Assertions.assertThat;

class MailMessagesTest {

    @ParameterizedTest
    @ValueSource(strings = {"fr", "en", "es"})
    void namedArgumentsPreserveExistingMailTexts(String language) {
        Locale locale = Locale.forLanguageTag(language);
        ResourceBundleMessageSource messageSource = new ResourceBundleMessageSource();
        messageSource.setBasename("i18n/messages");
        messageSource.setDefaultEncoding("UTF-8");
        ResourceBundle legacyMessages = ResourceBundle.getBundle("i18n/mail-legacy/messages", locale);
        NamingTemplate namingTemplate = new NamingTemplate(null, null, null, () -> 0);
        MailMessages mailMessages = new MailMessages(messageSource, locale, namingTemplate);
        Object[] args = {"D'Alice <équipe> [UUID] {1} $", "O'Neil [title]", "22/12/2026 10:30"};

        for (String code : legacyMessages.keySet()) {
            String expected = namingTemplate.render(legacyMessages.getString(code), locale, args);
            assertThat(mailMessages.get(code, args)).as("%s (%s)", code, language).isEqualTo(expected);
            assertThat(mailMessages.get(code, args)).doesNotContain("[recipient.firstname]", "[creator.firstname]");
        }
    }

    @Test
    void supportsNamedAndLegacyArgumentsWithTitleWithoutReinterpretingValues() {
        StaticMessageSource messageSource = new StaticMessageSource();
        messageSource.addMessage("email.cc.subject", Locale.FRENCH,
                "[creator.firstname] [creator.name] / {0} {1} : [title]\r\n");
        SignBook signBook = new SignBook();
        signBook.setSubject("L'accord [UUID] {0}");
        MailMessages mailMessages = new MailMessages(messageSource, Locale.FRENCH,
                new NamingTemplate(signBook, null, null, () -> 0));

        assertThat(mailMessages.subject("email.cc.subject", "D'Alice [title]", "O'Neil"))
                .isEqualTo("D'Alice [title] O'Neil / D'Alice [title] O'Neil : L'accord [UUID] {0}  ");
    }
}
