package org.esupportail.esupsignature.service.mail;

import org.esupportail.esupsignature.service.utils.file.NamingTemplate;
import org.springframework.context.MessageSource;

import java.util.Locale;

public final class MailMessages {
    private final MessageSource messageSource;
    private final Locale locale;
    private final NamingTemplate namingTemplate;

    MailMessages(MessageSource messageSource, Locale locale, NamingTemplate namingTemplate) {
        this.messageSource = messageSource;
        this.locale = locale;
        this.namingTemplate = namingTemplate;
    }

    public String get(String code, Object... args) {
        return namingTemplate.render(messageSource.getMessage(code, null, locale), locale, args);
    }

    String subject(String code, Object... args) {
        return get(code, args).replace('\r', ' ').replace('\n', ' ');
    }
}
