package org.esupportail.esupsignature.service.mail;

import jakarta.mail.BodyPart;
import jakarta.mail.Multipart;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.config.mail.MailConfig;
import org.esupportail.esupsignature.entity.Comment;
import org.esupportail.esupsignature.entity.Document;
import org.esupportail.esupsignature.entity.LiveWorkflow;
import org.esupportail.esupsignature.entity.Otp;
import org.esupportail.esupsignature.entity.SignBook;
import org.esupportail.esupsignature.entity.SignRequest;
import org.esupportail.esupsignature.entity.User;
import org.esupportail.esupsignature.service.UserService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.context.support.StaticMessageSource;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Properties;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class MailServiceDocumentMessagesTest {
    @ParameterizedTest
    @CsvSource({
            "fr, Nouveaux messages sur votre demande de signature, Bonjour",
            "en, New messages on your signature request, Hello",
            "es, Nuevos mensajes en su solicitud de firma, Hola"
    })
    void sendsLocalizedEscapedDigestAndReportsFailure(String language, String expectedSubject, String greeting) throws Exception {
        ResourceBundleMessageSource messageSource = new ResourceBundleMessageSource();
        messageSource.setBasename("i18n/messages");
        messageSource.setDefaultEncoding("UTF-8");
        messageSource.setFallbackToSystemLocale(false);
        StaticMessageSource testMessages = new StaticMessageSource();
        testMessages.setParentMessageSource(messageSource);
        testMessages.addMessage("documentMessages.email.subject", Locale.forLanguageTag(language), expectedSubject);
        testMessages.addMessage("email.greeting", Locale.forLanguageTag(language), greeting);
        ClassLoaderTemplateResolver templateResolver = new ClassLoaderTemplateResolver();
        templateResolver.setPrefix("templates/");
        templateResolver.setCharacterEncoding("UTF-8");
        SpringTemplateEngine templateEngine = new SpringTemplateEngine();
        templateEngine.setTemplateResolver(templateResolver);
        templateEngine.setTemplateEngineMessageSource(testMessages);
        JavaMailSenderImpl mailSender = mock(JavaMailSenderImpl.class);
        when(mailSender.createMimeMessage()).thenAnswer(invocation -> new MimeMessage(Session.getInstance(new Properties())));
        MailConfig mailConfig = mock(MailConfig.class);
        when(mailConfig.getMailFrom()).thenReturn("signature@example.org");
        GlobalProperties globalProperties = new GlobalProperties();
        globalProperties.setDefaultLanguage(Locale.forLanguageTag(language));
        globalProperties.setRootUrl("https://signature.example.org");
        globalProperties.setDomain("example.org");
        MailService mailService = new MailService(globalProperties, mailConfig, mailSender, templateEngine,
                mock(UserService.class), testMessages, null, null, null);
        User recipientUser = new User();
        recipientUser.setEmail("recipient@example.org");
        User authorUser = new User();
        authorUser.setFirstname("Alice");
        authorUser.setName("Martin");
        Document document = new Document();
        document.setFileName("contrat.pdf");
        SignRequest signRequest = new SignRequest();
        signRequest.setId(42L);
        signRequest.setOriginalDocuments(List.of(document));
        SignBook signBook = new SignBook();
        signBook.setCreateBy(authorUser);
        signBook.setSignRequests(List.of(signRequest));
        signBook.setLiveWorkflow(new LiveWorkflow());
        signRequest.setParentSignBook(signBook);
        Comment firstComment = new Comment();
        firstComment.setCreateBy(authorUser);
        firstComment.setCreateDate(new Date());
        firstComment.setText("<script>alert(1)</script>");
        Comment lastComment = new Comment();
        lastComment.setText("Deuxième message");
        LocaleContextHolder.setLocale(Locale.GERMAN);
        try {
            assertThat(mailService.sendDocumentMessages(signRequest, recipientUser, List.of(firstComment, lastComment))).isTrue();
        } finally {
            LocaleContextHolder.resetLocaleContext();
        }
        ArgumentCaptor<MimeMessage> sentMessage = ArgumentCaptor.forClass(MimeMessage.class);
        verify(mailSender).send(sentMessage.capture());
        sentMessage.getValue().saveChanges();
        assertThat(sentMessage.getValue().getAllRecipients()).extracting(Object::toString).containsExactly("recipient@example.org");
        assertThat(sentMessage.getValue().getSubject()).isEqualTo(expectedSubject);
        String html = findHtml(sentMessage.getValue().getContent());
        assertThat(html).contains("lang=\"" + language + "\"", greeting, "&lt;script&gt;", "Deuxième message", "Alice Martin", "/user/signrequests/42", "contrat.pdf")
                .doesNotContain("<script>");
        doThrow(new MailSendException("SMTP unavailable")).when(mailSender).send(any(MimeMessage.class));
        assertThatThrownBy(() -> mailService.sendDocumentMessages(signRequest, recipientUser, List.of(firstComment)))
                .isInstanceOf(org.esupportail.esupsignature.exception.EsupSignatureMailException.class);
    }

    @ParameterizedTest
    @CsvSource({
            "fr, Relance pour la signature d’un document émanant de",
            "en, Reminder to sign a document from",
            "es, Recordatorio para firmar un documento de"
    })
    void otpReminderKeepsItsSubjectAndPlacesAdditionalInformationOutsideTheCard(String language, String expectedSubject) throws Exception {
        ResourceBundleMessageSource messageSource = new ResourceBundleMessageSource();
        messageSource.setBasename("i18n/messages");
        messageSource.setDefaultEncoding("UTF-8");
        messageSource.setFallbackToSystemLocale(false);
        StaticMessageSource testMessages = new StaticMessageSource();
        testMessages.setParentMessageSource(messageSource);
        testMessages.addMessage("email.otpReminder.subject", Locale.forLanguageTag(language), expectedSubject + " {0}");
        ClassLoaderTemplateResolver templateResolver = new ClassLoaderTemplateResolver();
        templateResolver.setPrefix("templates/");
        templateResolver.setCharacterEncoding("UTF-8");
        SpringTemplateEngine templateEngine = new SpringTemplateEngine();
        templateEngine.setTemplateResolver(templateResolver);
        templateEngine.setTemplateEngineMessageSource(testMessages);
        JavaMailSenderImpl mailSender = mock(JavaMailSenderImpl.class);
        when(mailSender.createMimeMessage()).thenAnswer(invocation -> new MimeMessage(Session.getInstance(new Properties())));
        MailConfig mailConfig = mock(MailConfig.class);
        when(mailConfig.getMailFrom()).thenReturn("signature@example.org");
        GlobalProperties globalProperties = new GlobalProperties();
        globalProperties.setDefaultLanguage(Locale.forLanguageTag(language));
        globalProperties.setRootUrl("https://signature.example.org");
        globalProperties.setDomain("example.org");
        MailService mailService = new MailService(globalProperties, mailConfig, mailSender, templateEngine,
                mock(UserService.class), testMessages, null, null, null);
        User recipientUser = new User();
        recipientUser.setEmail("recipient@example.org");
        User authorUser = new User();
        authorUser.setFirstname("Alice");
        authorUser.setName("Martin");
        Document document = new Document();
        document.setFileName("contrat.pdf");
        SignRequest signRequest = new SignRequest();
        signRequest.setId(42L);
        signRequest.setOriginalDocuments(List.of(document));
        SignBook signBook = new SignBook();
        signBook.setCreateBy(authorUser);
        signBook.setSignRequests(List.of(signRequest));
        signBook.setLiveWorkflow(new LiveWorkflow());
        signRequest.setParentSignBook(signBook);
        signBook.setCreateDate(new Date());
        signBook.setSubject("Contract");
        signBook.setWorkflowName("Signature");
        Otp otp = new Otp();
        otp.setUser(recipientUser);
        otp.setCreateDate(new Date());
        otp.setUrlId("reminder-token");
        mailService.sendSignRequestReplayAlertOtp(otp, signBook);
        ArgumentCaptor<MimeMessage> sentMessage = ArgumentCaptor.forClass(MimeMessage.class);
        verify(mailSender).send(sentMessage.capture());
        sentMessage.getValue().saveChanges();
        assertThat(sentMessage.getValue().getSubject()).startsWith(expectedSubject);
        org.jsoup.nodes.Document html = org.jsoup.Jsoup.parse(findHtml(sentMessage.getValue().getContent()));
        org.jsoup.nodes.Element action = html.selectFirst("a[href$='/otp-access/first/reminder-token'][style*='text-decoration:none']");
        assertThat(action).isNotNull();
        assertThat(action.closest("table").attr("align")).isEqualTo("center");
        org.jsoup.nodes.Element card = html.selectFirst("table[bgcolor='#ffffff']");
        assertThat(card).isNotNull();
        assertThat(card.select("a")).contains(action);
        assertThat(card.attr("style")).contains("max-width:680px");
        assertThat(card.select("td[bgcolor='#f8fafc']")).isEmpty();
        assertThat(card.text()).doesNotContain("https://signature.example.org/otp-access/first/reminder-token");
        assertThat(card.nextElementSibling().text()).contains("https://signature.example.org/otp-access/first/reminder-token");
        assertThat(html.select("img[src^='cid:logo-univ']")).hasSize(2);
        assertThat(html.body().attr("style")).contains("#e8eff9");
    }

    @Test
    void doesNotReportSuccessfulDeliveryWithoutAMailServer() throws Exception {
        MailService mailService = new MailService(null, null, null, null, null, null, null, null, null);
        assertThat(mailService.sendDocumentMessages(new SignRequest(), new User(), List.of(new Comment()))).isFalse();
    }

    private String findHtml(Object content) throws Exception {
        if (content instanceof String) {
            return (String) content;
        }
        if (content instanceof Multipart) {
            Multipart multipart = (Multipart) content;
            for (int index = 0; index < multipart.getCount(); index++) {
                BodyPart bodyPart = multipart.getBodyPart(index);
                if (bodyPart.isMimeType("text/html") || bodyPart.getContent() instanceof Multipart) {
                    return findHtml(bodyPart.getContent());
                }
            }
        }
        throw new IllegalStateException("HTML mail content missing");
    }
}
