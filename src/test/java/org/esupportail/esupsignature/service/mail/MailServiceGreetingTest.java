package org.esupportail.esupsignature.service.mail;

import jakarta.mail.Multipart;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.config.mail.MailConfig;
import org.esupportail.esupsignature.entity.Document;
import org.esupportail.esupsignature.entity.LiveWorkflow;
import org.esupportail.esupsignature.entity.SignBook;
import org.esupportail.esupsignature.entity.SignRequest;
import org.esupportail.esupsignature.entity.User;
import org.esupportail.esupsignature.entity.enums.SignRequestStatus;
import org.esupportail.esupsignature.entity.enums.UserType;
import org.esupportail.esupsignature.service.UserService;
import org.jsoup.Jsoup;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class MailServiceGreetingTest {
    private MailService mailService;
    private JavaMailSenderImpl mailSender;
    private UserService userService;
    private SignBook signBook;
    private SignRequest signRequest;
    private User recipient;
    private User creator;

    @BeforeEach
    void setUp() {
        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("i18n/messages");
        messages.setDefaultEncoding("UTF-8");
        messages.setFallbackToSystemLocale(false);
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setCharacterEncoding("UTF-8");
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.setTemplateResolver(resolver);
        engine.setTemplateEngineMessageSource(messages);
        mailSender = mock(JavaMailSenderImpl.class);
        when(mailSender.createMimeMessage()).thenAnswer(call -> new MimeMessage(Session.getInstance(new Properties())));
        userService = mock(UserService.class);
        GlobalProperties globals = new GlobalProperties();
        globals.setDefaultLanguage(Locale.FRENCH);
        globals.setRootUrl("https://signature.example.org");
        MailConfig config = mock(MailConfig.class);
        when(config.getMailFrom()).thenReturn("signature@example.org");
        mailService = new MailService(globals, config, mailSender, engine, userService, messages, null, null, null);
        creator = user("creator", "Alice", "Martin");
        recipient = user("recipient", " Bob ", " O'Neil <équipe> [title] ");
        when(userService.isUserByEmailExist(recipient.getEmail())).thenReturn(recipient);
        when(userService.isUserByEmailExist(creator.getEmail())).thenReturn(creator);
        when(userService.getByEppn("recipient")).thenReturn(recipient);
        Document original = new Document();
        original.setFileName("contract.pdf");
        signRequest = new SignRequest();
        signRequest.setId(42L);
        signRequest.setCreateBy(creator);
        signRequest.setCreateDate(new Date());
        signRequest.setStatus(SignRequestStatus.pending);
        signRequest.setOriginalDocuments(List.of(original));
        signBook = new SignBook();
        signBook.setId(7L);
        signBook.setStatus(SignRequestStatus.pending);
        signBook.setSubject("Contract");
        signBook.setCreateBy(creator);
        signBook.setCreateDate(new Date());
        signBook.setSignRequests(List.of(signRequest));
        signBook.setLiveWorkflow(new LiveWorkflow());
        signRequest.setParentSignBook(signBook);
    }

    @ParameterizedTest
    @CsvSource({"alert,false", "alert,true", "replay,false", "replay,true", "cc,false", "cc,true", "summary,false", "summary,true"})
    void usesRecipientNameOnlyForIndividualMessages(String channel, boolean grouped) throws Exception {
        List<String> recipients = List.of(recipient.getEmail());
        signBook.getViewers().add(recipient);
        if (grouped) {
            recipients = List.of(recipient.getEmail(), creator.getEmail());
            signBook.getViewers().add(creator);
        }
        switch (channel) {
            case "alert":
                mailService.sendSignRequestAlert(recipients, signBook);
                break;
            case "replay":
                mailService.sendSignRequestReplayAlert(recipients, signRequest);
                break;
            case "cc":
                mailService.sendCCAlert(signBook, recipients);
                break;
            case "summary":
                mailService.sendSignRequestSummaryAlert(recipients, List.of(signRequest));
                break;
            default:
                throw new IllegalArgumentException(channel);
        }
        org.jsoup.nodes.Document html = sentHtml();
        String greeting = "Bonjour bob o'neil <équipe> [title],";
        if (grouped) {
            greeting = "Bonjour,";
        }
        assertThat(html.getElementById("es-email-greeting").text()).isEqualTo(greeting);
        assertThat(html.select("script, b, strong:not([aria-current=step])")).isEmpty();
        if (channel.equals("summary")) {
            assertThat(html.getElementById("es-email-progress")).isNull();
        } else {
            assertThat(html.getElementById("es-email-progress").attr("data-current-step")).isEqualTo("1");
            assertThat(html.getElementById("es-email-progress").elementSiblingIndex())
                    .isLessThan(html.getElementById("es-email-greeting").elementSiblingIndex());
        }
    }

    @Test
    void unknownRecipientKeepsGenericGreeting() throws Exception {
        mailService.sendSignRequestAlert(List.of("unknown@example.org"), signBook);
        assertThat(sentHtml().getElementById("es-email-greeting").text()).isEqualTo("Bonjour,");
        verify(userService, never()).getUserByEmail(anyString());
    }

    @ParameterizedTest
    @CsvSource({"false", "true"})
    void completionIsFinalEvenBeforeBookStatusIsUpdated(boolean copied) throws Exception {
        if (copied) {
            signBook.getTeam().add(creator);
            mailService.sendCompletedCCMail(signBook, "recipient", null);
        } else {
            mailService.sendCompletedMail(signBook, "recipient");
        }
        org.jsoup.nodes.Document html = sentHtml();
        assertThat(signBook.getStatus()).isEqualTo(SignRequestStatus.pending);
        assertThat(html.getElementById("es-email-progress").attr("data-current-step")).isEqualTo("3");
        assertThat(html.getElementById("es-email-greeting").text()).isEqualTo("Bonjour Alice Martin,");
    }

    private org.jsoup.nodes.Document sentHtml() throws Exception {
        ArgumentCaptor<MimeMessage> sent = ArgumentCaptor.forClass(MimeMessage.class);
        verify(mailSender).send(sent.capture());
        Multipart mixed = (Multipart) sent.getValue().getContent();
        Multipart related = (Multipart) mixed.getBodyPart(0).getContent();
        return Jsoup.parse((String) related.getBodyPart(0).getContent());
    }

    private User user(String eppn, String firstname, String name) {
        User user = new User();
        user.setEppn(eppn);
        user.setEmail(eppn + "@example.org");
        user.setFirstname(firstname);
        user.setName(name);
        user.setUserType(UserType.ldap);
        return user;
    }
}
