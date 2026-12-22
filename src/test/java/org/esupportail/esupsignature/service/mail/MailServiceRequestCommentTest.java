package org.esupportail.esupsignature.service.mail;

import jakarta.mail.Multipart;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.config.mail.MailConfig;
import org.esupportail.esupsignature.entity.Document;
import org.esupportail.esupsignature.entity.Otp;
import org.esupportail.esupsignature.entity.LiveWorkflow;
import org.esupportail.esupsignature.entity.SignBook;
import org.esupportail.esupsignature.entity.SignRequest;
import org.esupportail.esupsignature.entity.User;
import org.esupportail.esupsignature.entity.enums.SignRequestStatus;
import org.esupportail.esupsignature.service.UserService;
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

class MailServiceRequestCommentTest {
    @ParameterizedTest
    @CsvSource({"true,0", "true,1", "true,2", "false,0", "false,1", "false,2"})
    void invitationShowsOnlyNonBlankCommentsAndEscapesHtml(boolean otpInvitation, int commentMode) throws Exception {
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
        request.setStatus(SignRequestStatus.pending);
        request.setId(42L);
        request.setOriginalDocuments(List.of(original));
        SignBook book = new SignBook();
        book.setStatus(SignRequestStatus.pending);
        book.setId(7L);
        book.setSubject("Contract");
        book.setCreateBy(creator);
        book.setCreateDate(new Date());
        book.setSignRequests(List.of(request));
        book.setLiveWorkflow(new LiveWorkflow());
        if (commentMode == 1) {
            book.setDescription("  \n  ");
        }
        if (commentMode == 2) {
            book.setDescription("Bonjour <script>\nMerci de signer.");
        }
        if (otpInvitation) {
            Otp otp = new Otp();
            otp.setUser(creator);
            otp.setCreateDate(new Date());
            otp.setUrlId("invitation");
            service.sendOtp(otp, book, true);
        } else {
            service.sendSignRequestAlert(List.of("recipient@example.org"), book);
        }
        ArgumentCaptor<MimeMessage> sent = ArgumentCaptor.forClass(MimeMessage.class);
        verify(transport).send(sent.capture());
        Multipart mixed = (Multipart) sent.getValue().getContent();
        Multipart related = (Multipart) mixed.getBodyPart(0).getContent();
        String html = (String) related.getBodyPart(0).getContent();
        assertThat(html).contains("es-email-progress", "data-current-step=\"1\"");
        assertThat(html.indexOf("es-email-progress")).isLessThan(html.indexOf("es-email-greeting"));
        if (commentMode == 2) {
            assertThat(html).contains("es-email-request-comment", "Bonjour &lt;script&gt;\nMerci de signer.", "white-space:pre-wrap");
            assertThat(html).doesNotContain("<script>");
        } else {
            assertThat(html).doesNotContain("es-email-request-comment");
        }
    }
}
