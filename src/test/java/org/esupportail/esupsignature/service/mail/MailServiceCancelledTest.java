package org.esupportail.esupsignature.service.mail;

import jakarta.mail.BodyPart;
import jakarta.mail.Message;
import jakarta.mail.Multipart;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeBodyPart;
import jakarta.mail.internet.MimeMessage;
import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.config.mail.MailConfig;
import org.esupportail.esupsignature.entity.*;
import org.esupportail.esupsignature.repository.SignBookRepository;
import org.esupportail.esupsignature.service.UserService;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.context.support.StaticMessageSource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

import java.io.InputStream;
import java.util.Locale;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class MailServiceCancelledTest {
    @ParameterizedTest
    @CsvSource({
            "false, #ffffff, logo-alt.png, logo-univ-rouen-normandie-noir.png",
            "true, #212529, logo.png, logo-univ.png"
    })
    void sendsOneMailPerCurrentRecipientExceptSenderWithTranslatedInterruptionMessage(
            boolean navbarDark, String navbarBackground, String logo, String universityLogo) throws Exception {
        User sender = user("creator", "creator@example.org");
        User internal = user("internal", "internal@example.org");
        User external = user("external", "external@example.org");
        SignBook book = new SignBook();
        book.setSubject("Contrat d'Alice <externe> [UUID]");
        book.setWorkflowName("Circuit contrat");
        book.setCreateBy(sender);
        book.setCreateDate(new java.util.Date());
        SignRequest request = new SignRequest();
        request.setId(42L);
        Document original = new Document();
        original.setFileName("contrat.pdf");
        request.getOriginalDocuments().add(original);
        book.getSignRequests().add(request);
        LiveWorkflow workflow = new LiveWorkflow();
        LiveWorkflowStep current = new LiveWorkflowStep();
        workflow.setCurrentStep(current);
        book.setLiveWorkflow(workflow);
        Workflow definition = new Workflow();
        definition.setFromCode(false);
        workflow.setWorkflow(definition);
        SignBookRepository signBookRepository = mock(SignBookRepository.class);
        when(signBookRepository.countByLiveWorkflowWorkflow(definition)).thenReturn(3);
        addRecipient(current, sender);
        addRecipient(current, user("alias", "CREATOR@example.org"));
        addRecipient(current, internal);
        addRecipient(current, user("duplicate", "INTERNAL@example.org"));
        addRecipient(current, external);
        addRecipient(current, user("missing", null));
        LiveWorkflowStep future = new LiveWorkflowStep();
        addRecipient(future, user("future", "future@example.org"));
        workflow.getLiveWorkflowSteps().add(future);

        GlobalProperties properties = new GlobalProperties();
        properties.setDomain("example.org");
        properties.setNavbarDark(navbarDark);
        UserService users = mock(UserService.class);
        when(users.getByEppn("creator")).thenReturn(sender);
        when(users.isUserByEmailExist(argThat(email -> email != null && email.equalsIgnoreCase(internal.getEmail())))).thenReturn(internal);
        when(users.isUserByEmailExist(argThat(email -> email != null && email.equalsIgnoreCase(external.getEmail())))).thenReturn(external);
        JavaMailSenderImpl smtp = mock(JavaMailSenderImpl.class);
        when(smtp.createMimeMessage()).thenAnswer(invocation -> new MimeMessage(Session.getInstance(new Properties())));
        MailConfig config = mock(MailConfig.class);
        when(config.getMailFrom()).thenReturn("signature@example.org");
        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("i18n/messages");
        messages.setDefaultEncoding("UTF-8");
        messages.setFallbackToSystemLocale(false);
        StaticMessageSource customMessages = new StaticMessageSource();
        customMessages.setParentMessageSource(messages);
        customMessages.addMessage("email.request.cancelled.subject", Locale.FRENCH, "Demande de signature annulée : [title]");
        customMessages.addMessage("email.request.cancelled.body", Locale.FRENCH, "{1} a annulé {0} ([title]).");
        customMessages.addMessage("email.request.cancelled.noAction", Locale.FRENCH,
                "[originalFileName]|[signedFileName]|[fileNameOnly]|[fileExtension]|[id]|[worflowName]|[workflowName]|"
                        + "[user.name]|[user.eppn]|[user.initials]|[order]|[date-fr]|[date-en]|[timestamp]|[UUID]|[inconnue]");
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.setTemplateResolver(resolver);
        engine.setTemplateEngineMessageSource(messages);
        MailService service = new MailService(properties, config, smtp, engine, users, customMessages, null, null, signBookRepository);

        service.sendCancelledMail(book, "creator");

        ArgumentCaptor<MimeMessage> sent = ArgumentCaptor.forClass(MimeMessage.class);
        verify(smtp, times(2)).send(sent.capture());
        assertThat(sent.getAllValues()).extracting(message -> message.getRecipients(Message.RecipientType.TO)[0].toString())
                .containsExactlyInAnyOrder("external@example.org", "internal@example.org");
        for (MimeMessage message : sent.getAllValues()) {
            assertThat(message.getSubject()).isEqualTo("Demande de signature annulée : Contrat d'Alice <externe> [UUID]");
            message.saveChanges();
            Multipart mixed = (Multipart) message.getContent();
            Multipart related = (Multipart) mixed.getBodyPart(0).getContent();
            String html = (String) related.getBodyPart(0).getContent();
            assertThat(html).contains("Alice Dupont (creator@example.org) a annulé Contrat d&#39;Alice &lt;externe&gt; [UUID] (Contrat d&#39;Alice &lt;externe&gt; [UUID]).",
                            "max-width:680px", "border-radius:16px", "border-radius:16px 16px 0 0; background-color:" + navbarBackground,
                            "bgcolor=\"" + navbarBackground + "\"", "cid:logo-file")
                    .containsPattern("contrat\\.pdf\\|\\|contrat\\|pdf\\|42\\|Circuit contrat\\|Circuit contrat\\|Alice Dupont\\|creator\\|DA\\|3\\|"
                            + "\\d{12}\\|\\d{12}\\|\\d{13}\\|[0-9a-f-]{36}\\|\\[inconnue]")
                    .doesNotContain("<externe>", "href=", "border-top:4px");
            org.jsoup.nodes.Document document = org.jsoup.Jsoup.parse(html);
            assertThat(document.getElementById("es-email-progress")).isNull();
            assertThat(document.getElementById("es-email-greeting").text()).isEqualTo("Bonjour Alice Dupont,");
            assertThat(document.select("b, strong")).isEmpty();
            for (String contentId : java.util.List.of("logo", "logo-univ")) {
                org.jsoup.nodes.Element image = document.selectFirst("img[src='cid:" + contentId + "']");
                assertThat(image).isNotNull();
                assertThat(image.hasAttr("alt")).isTrue();
                assertThat(Integer.parseInt(image.attr("width"))).isPositive();
                assertThat(Integer.parseInt(image.attr("height"))).isPositive();
            }
            assertInlineLogo(related.getBodyPart(1), "logo", logo, service);
            assertInlineLogo(related.getBodyPart(2), "logo-univ", universityLogo, service);
        }
        verify(signBookRepository).countByLiveWorkflowWorkflow(definition);
    }

    private void assertInlineLogo(BodyPart bodyPart, String contentId, String fileName, MailService service) throws Exception {
        assertThat(((MimeBodyPart) bodyPart).getContentID()).isEqualTo("<" + contentId + ">");
        try (InputStream original = new ClassPathResource("static/images/" + fileName).getInputStream();
             InputStream expected = service.resizeImage(original, 60).getInputStream();
             InputStream actual = bodyPart.getInputStream()) {
            assertThat(actual.readAllBytes()).isEqualTo(expected.readAllBytes());
        }
    }

    private User user(String eppn, String email) {
        User user = new User();
        user.setEppn(eppn);
        user.setEmail(email);
        user.setFirstname("Alice");
        user.setName("Dupont");
        return user;
    }

    private void addRecipient(LiveWorkflowStep step, User user) {
        Recipient recipient = new Recipient();
        recipient.setUser(user);
        step.getRecipients().add(recipient);
    }
}
