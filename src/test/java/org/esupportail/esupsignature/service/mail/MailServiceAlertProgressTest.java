package org.esupportail.esupsignature.service.mail;

import jakarta.mail.Multipart;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.config.mail.MailConfig;
import org.esupportail.esupsignature.entity.Action;
import org.esupportail.esupsignature.entity.Document;
import org.esupportail.esupsignature.entity.Recipient;
import org.esupportail.esupsignature.entity.enums.ActionType;
import org.esupportail.esupsignature.entity.LiveWorkflow;
import org.esupportail.esupsignature.entity.SignBook;
import org.esupportail.esupsignature.entity.SignRequest;
import org.esupportail.esupsignature.entity.User;
import org.esupportail.esupsignature.entity.enums.SignRequestStatus;
import org.esupportail.esupsignature.service.UserService;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

import java.util.Date;
import java.util.List;
import java.util.Properties;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class MailServiceAlertProgressTest {
    @ParameterizedTest
    @CsvSource({
            "pending,pending,none,false,false,1",
            "pending,pending,signed,false,false,2",
            "pending,pending,refused,false,false,1",
            "pending,pending,signed,true,false,1",
            "pending,pending,none,false,true,3",
            "checked,checked,signed,false,false,2",
            "signed,signed,signed,false,false,2",
            "completed,completed,none,false,false,3",
            "completed,completed,signed,false,false,3",
            "exported,exported,signed,false,false,3",
            "refused,refused,signed,false,false,3",
            "expired,expired,none,false,false,3",
            "draft,draft,none,false,false,0",
            "uploading,uploading,none,false,false,0",
            "draft,pending,none,false,false,1",
            "draft,pending,signed,false,false,2",
            "uploading,pending,none,false,false,1"
    })
    void alertShowsGlobalProgress(SignRequestStatus status, SignRequestStatus documentStatus,
                                 ActionType actionType, boolean deletedDocument,
                                 boolean cancelled, int expectedStep) throws Exception {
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
        JavaMailSenderImpl transport = mock(JavaMailSenderImpl.class);
        when(transport.createMimeMessage()).thenAnswer(call -> new MimeMessage(Session.getInstance(new Properties())));
        GlobalProperties globals = new GlobalProperties();
        globals.setDefaultLanguage(java.util.Locale.FRENCH);
        globals.setRootUrl("https://signature.example.org");
        globals.setSendByEmailFromUser(false);
        MailConfig config = mock(MailConfig.class);
        when(config.getMailFrom()).thenReturn("signature@example.org");
        MailService service = new MailService(globals, config, transport, engine, mock(UserService.class), messages, null, null, null);

        User creator = new User();
        creator.setFirstname("Alice");
        creator.setName("Martin");
        creator.setEmail("creator@example.org");
        creator.setEppn("creator");
        Document original = new Document();
        original.setFileName("contract.pdf");
        SignRequest request = new SignRequest();
        request.setStatus(documentStatus);
        request.setId(42L);
        request.setOriginalDocuments(List.of(original));
        SignBook book = new SignBook();
        book.setId(7L);
        book.setSubject("Contract");
        book.setCreateBy(creator);
        book.setCreateDate(new Date());
        book.setLiveWorkflow(new LiveWorkflow());
        book.setStatus(status);
        book.setDeleted(cancelled);
        SignRequest secondRequest = new SignRequest();
        secondRequest.setStatus(documentStatus);
        secondRequest.setDeleted(deletedDocument);
        Action action = new Action();
        action.setActionType(actionType);
        secondRequest.getRecipientHasSigned().put(new Recipient(), action);
        book.setSignRequests(List.of(request, secondRequest));
        service.sendSignRequestAlert(List.of("recipient@example.org"), book);
        ArgumentCaptor<MimeMessage> sent = ArgumentCaptor.forClass(MimeMessage.class);
        verify(transport).send(sent.capture());
        Multipart mixed = (Multipart) sent.getValue().getContent();
        Multipart related = (Multipart) mixed.getBodyPart(0).getContent();
        String html = (String) related.getBodyPart(0).getContent();
        Element progress = Jsoup.parse(html).getElementById("es-email-progress");
        if (expectedStep == 0) {
            assertThat(progress).isNull();
        } else {
            assertThat(progress).isNotNull();
            assertThat(progress.attr("data-current-step")).isEqualTo(Integer.toString(expectedStep));
            assertThat(progress.select("[bgcolor=#1e40af]")).hasSize(expectedStep);
            assertThat(progress.select("[bgcolor=#cbd5e1]")).hasSize(3 - expectedStep);
            assertThat(progress.text()).isEqualTo("Nouvelle demande Signatures en cours Demande terminée");
            assertThat(progress.select("[aria-current=step]")).hasSize(1);
            assertThat(progress.select("[aria-current=step]").text())
                    .isEqualTo(messages.getMessage("email.progress.step." + expectedStep, null, java.util.Locale.FRENCH));
        }
    }
}
