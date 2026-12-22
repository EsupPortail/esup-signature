package org.esupportail.esupsignature.service.mail;

import org.esupportail.esupsignature.service.utils.file.NamingTemplate;
import org.springframework.context.MessageSource;

import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class MailMessages {
    private static final Map<String, List<String>> ARGUMENT_NAMES = Map.ofEntries(
            Map.entry("email.greeting.named", List.of("recipient.displayName")),
            Map.entry("otp.pin.emailGreeting", List.of("recipient.firstname", "recipient.name")),
            Map.entry("otp.pin.emailBody", List.of("organization")),
            Map.entry("email.request.cancelled.body", List.of("request.title", "actor")),
            Map.entry("email.file.subject", List.of("document.title")),
            Map.entry("email.file.sender", List.of("sender")),
            Map.entry("email.file.unit", List.of("organizationalUnit")),
            Map.entry("email.share.subject", List.of("recipient.firstname", "recipient.name")),
            Map.entry("email.cc.subject", List.of("creator.firstname", "creator.name")),
            Map.entry("email.otpViewer.subject", List.of("organization")),
            Map.entry("email.otpViewer.discussion.subject", List.of("organization")),
            Map.entry("email.otpViewer.refused.subject", List.of("organization")),
            Map.entry("email.otpViewer.expired.subject", List.of("organization")),
            Map.entry("email.otpViewer.completed.subject", List.of("organization")),
            Map.entry("email.otpDownload.subject", List.of("organization")),
            Map.entry("email.otp.subject", List.of("organization")),
            Map.entry("email.otpReminder.subject", List.of("organization")),
            Map.entry("email.otp.body", List.of("organization")),
            Map.entry("email.admin.sealUp.body", List.of("application.url")),
            Map.entry("email.admin.sealDown.body", List.of("application.url")),
            Map.entry("email.admin.export.subject", List.of("export.destination")),
            Map.entry("email.admin.export.body", List.of("export.destination")),
            Map.entry("email.share.body", List.of("recipient.firstname", "recipient.name")),
            Map.entry("email.share.access", List.of("recipient.firstname", "recipient.name")),
            Map.entry("email.signedBy", List.of("signer.firstname", "signer.name", "signature.date")),
            Map.entry("email.otp.validUntil", List.of("link.expiration"))
    );

    private final MessageSource messageSource;
    private final Locale locale;
    private final NamingTemplate namingTemplate;

    MailMessages(MessageSource messageSource, Locale locale, NamingTemplate namingTemplate) {
        this.messageSource = messageSource;
        this.locale = locale;
        this.namingTemplate = namingTemplate;
    }

    public String get(String code, Object... args) {
        String template = messageSource.getMessage(code, null, locale);
        List<String> argumentNames = ARGUMENT_NAMES.getOrDefault(code, List.of());
        // Convert names before rendering so argument values are never interpreted as templates.
        for (int index = 0; index < argumentNames.size(); index++) {
            template = template.replace("[" + argumentNames.get(index) + "]", "{" + index + "}");
        }
        return namingTemplate.render(template, locale, args);
    }

    String subject(String code, Object... args) {
        return get(code, args).replace('\r', ' ').replace('\n', ' ');
    }
}
