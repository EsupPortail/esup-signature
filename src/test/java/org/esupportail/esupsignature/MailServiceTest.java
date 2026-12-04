package org.esupportail.esupsignature;

import jakarta.mail.Message;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.config.mail.MailConfig;
import org.esupportail.esupsignature.service.mail.MailService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.support.StaticMessageSource;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.thymeleaf.TemplateEngine;
import org.thymeleaf.context.IContext;

import java.util.List;
import java.util.Locale;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class MailServiceTest {

    private JavaMailSenderImpl javaMailSenderImpl;
    private MailService mailService;

    @BeforeEach
    void setUp() {
        GlobalProperties globalProperties = new GlobalProperties();
        globalProperties.setDomain("example.org");
        globalProperties.setDefaultLanguage(Locale.FRENCH);
        MailConfig mailConfig = mock(MailConfig.class);
        when(mailConfig.getMailFrom()).thenReturn("signature@example.org");
        javaMailSenderImpl = mock(JavaMailSenderImpl.class);
        when(javaMailSenderImpl.createMimeMessage()).thenAnswer(invocation -> new MimeMessage(Session.getInstance(new Properties())));
        TemplateEngine templateEngine = mock(TemplateEngine.class);
        when(templateEngine.process(eq("mail/email-test.html"), any(IContext.class))).thenReturn("<p>fixture</p>");
        StaticMessageSource staticMessageSource = new StaticMessageSource();
        staticMessageSource.addMessage("email.test.subject", Locale.FRENCH, "fixture-subject");
        mailService = new MailService(globalProperties, mailConfig, javaMailSenderImpl, templateEngine,
                null, staticMessageSource, null, null, null);
    }

    @Test
    void sendsTestMailUsingOnlyTheMockSender() throws Exception {
        mailService.sendTest(List.of("recipient@example.org"));

        ArgumentCaptor<MimeMessage> message = ArgumentCaptor.forClass(MimeMessage.class);
        verify(javaMailSenderImpl).send(message.capture());
        assertThat(message.getValue().getSubject()).isEqualTo("fixture-subject");
        assertThat(message.getValue().getRecipients(Message.RecipientType.TO))
                .extracting(Object::toString).containsExactly("recipient@example.org");
        assertThat(message.getValue().getFrom()).extracting(Object::toString).containsExactly("signature@example.org");
    }

    @Test
    void doesNotHideAnSmtpFailure() {
        MailSendException failure = new MailSendException("fixture-smtp-error");
        doThrow(failure).when(javaMailSenderImpl).send(any(MimeMessage.class));

        assertThatThrownBy(() -> mailService.sendTest(List.of("recipient@example.org"))).isSameAs(failure);
    }
}
