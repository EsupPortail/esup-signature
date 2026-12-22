package org.esupportail.esupsignature.service.mail;

import jakarta.mail.Message;
import jakarta.mail.Multipart;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.config.mail.MailConfig;
import org.esupportail.esupsignature.entity.Document;
import org.esupportail.esupsignature.entity.LiveWorkflow;
import org.esupportail.esupsignature.entity.Otp;
import org.esupportail.esupsignature.entity.SignBook;
import org.esupportail.esupsignature.entity.SignRequest;
import org.esupportail.esupsignature.entity.User;
import org.esupportail.esupsignature.entity.Workflow;
import org.esupportail.esupsignature.entity.enums.UserType;
import org.esupportail.esupsignature.repository.SignBookRepository;
import org.esupportail.esupsignature.service.UserService;
import org.jsoup.Jsoup;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

import java.util.Date;
import java.util.Locale;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class MailServiceOtpViewerTest {
    @org.junit.jupiter.api.Test
    void missingMailConfigurationDoesNotBreakObserverNotifications() {
        MailService service = new MailService(new GlobalProperties(), null, null, null, null,
                null, null, null, null);
        org.assertj.core.api.Assertions.assertThatCode(() -> service.sendOtp(new Otp(), new SignBook(), false))
                .doesNotThrowAnyException();
    }

    @ParameterizedTest
    @CsvSource({
            "fr, true, false, false, default, false", "en, true, false, false, default, false", "es, true, false, false, default, false",
            "fr, false, false, false, default, false", "en, false, false, false, default, false", "es, false, false, false, default, false",
            "fr, true, true, false, default, false", "en, true, true, false, default, false", "es, true, true, false, default, false",
            "fr, true, false, true, default, false",
            "fr, true, false, false, discussion, false",
            "en, true, false, false, discussion, false",
            "es, true, false, false, discussion, false",
            "fr, true, false, false, refused, false",
            "en, true, false, false, refused, false",
            "es, true, false, false, refused, false",
            "fr, true, false, false, expired, false",
            "en, true, false, false, expired, false",
            "es, true, false, false, expired, false",
            "fr, true, false, false, completed, false",
            "en, true, false, false, completed, false",
            "es, true, false, false, completed, false",
            "fr, true, false, true, refused, false",
            "fr, true, false, true, refused, true"
    })
    void consultationMailDependsOnObserverMembershipWhileSignatureKeepsItsOwnMail(
            String language, boolean observer, boolean signature, boolean notifyTogether, String notification, boolean systemCreator) throws Exception {
        Locale locale = Locale.forLanguageTag(language);
        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("i18n/messages");
        messages.setDefaultEncoding("UTF-8");
        messages.setFallbackToSystemLocale(false);
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.setTemplateResolver(resolver);
        engine.setTemplateEngineMessageSource(messages);
        GlobalProperties properties = new GlobalProperties();
        properties.setRootUrl("https://signature.example.org");
        properties.setDomain("example.org");
        properties.setDefaultLanguage(locale);
        properties.setNavbarDark(false);
        JavaMailSenderImpl smtp = mock(JavaMailSenderImpl.class);
        when(smtp.createMimeMessage()).thenAnswer(invocation -> new MimeMessage(Session.getInstance(new Properties())));
        MailConfig config = mock(MailConfig.class);
        when(config.getMailFrom()).thenReturn("signature@example.org");
        UserService userService = mock(UserService.class);
        SignBookRepository signBookRepository = mock(SignBookRepository.class);
        MailService service = new MailService(properties, config, smtp, engine, userService,
                messages, null, null, signBookRepository);
        User creator = new User();
        creator.setEppn("creator");
        if (systemCreator) {
            creator.setEppn("system");
        }
        creator.setEmail("creator@example.org");
        creator.setFirstname("Alice");
        creator.setName("Martin");
        User external = new User();
        external.setId(10L);
        external.setUserType(UserType.external);
        external.setEppn("observer@example.org");
        external.setEmail("observer@example.org");
        external.setFirstname("Bob");
        external.setName("Dupont");
        SignBook book = new SignBook();
        book.setId(7L);
        book.setStatus(org.esupportail.esupsignature.entity.enums.SignRequestStatus.pending);
        if ("refused".equals(notification) || "expired".equals(notification) || "completed".equals(notification)) {
            book.setStatus(org.esupportail.esupsignature.entity.enums.SignRequestStatus.valueOf(notification));
        }
        book.setSubject("Contrat <externe>");
        book.setCreateDate(new Date());
        book.setCreateBy(creator);
        book.setWorkflowName("Circuit contrat");
        LiveWorkflow liveWorkflow = new LiveWorkflow();
        Workflow workflow = new Workflow();
        workflow.setFromCode(false);
        liveWorkflow.setWorkflow(workflow);
        book.setLiveWorkflow(liveWorkflow);
        SignRequest request = new SignRequest();
        request.setStatus(org.esupportail.esupsignature.entity.enums.SignRequestStatus.pending);
        request.setId(42L);
        request.setToken("document-token");
        Document original = new Document();
        original.setFileName("contrat.pdf");
        request.getOriginalDocuments().add(original);
        book.getSignRequests().add(request);
        if (observer) {
            book.getViewers().add(external);
        }
        Otp otp = new Otp();
        otp.setUser(external);
        otp.setSignBook(book);
        otp.setCreateDate(new Date());
        otp.setUrlId("personal-link");
        otp.setSignature(signature);

        String link = "personal-link";
        int expectedMails = 1;
        if (notifyTogether) {
            User internal = new User();
            internal.setId(20L);
            internal.setEmail("internal@example.org");
            internal.setUserType(UserType.ldap);
            book.getViewers().add(internal);
            org.esupportail.esupsignature.repository.OtpRepository otpRepository =
                    mock(org.esupportail.esupsignature.repository.OtpRepository.class);
            when(signBookRepository.findByIdForUpdate(7L)).thenReturn(java.util.Optional.of(book));
            when(userService.getById(10L)).thenReturn(external);
            Otp signing = new Otp();
            signing.setSignature(true);
            signing.setPassword("signature-code");
            when(otpRepository.findByUserAndSignBook(external, book)).thenReturn(java.util.List.of(signing));
            org.esupportail.esupsignature.service.security.otp.OtpService otpService =
                    new org.esupportail.esupsignature.service.security.otp.OtpService(signBookRepository, otpRepository,
                            service, userService, properties, null, null, messages, java.util.List.of(),
                            mock(org.springframework.beans.factory.ObjectProvider.class), null);
            if ("refused".equals(notification)) {
                when(userService.getByEppn("creator")).thenReturn(creator);
                if (systemCreator) {
                    org.esupportail.esupsignature.entity.LiveWorkflowStep step = new org.esupportail.esupsignature.entity.LiveWorkflowStep();
                    org.esupportail.esupsignature.entity.Recipient recipient = new org.esupportail.esupsignature.entity.Recipient();
                    recipient.setUser(external);
                    step.getRecipients().add(recipient);
                    liveWorkflow.getLiveWorkflowSteps().add(step);
                    liveWorkflow.setCurrentStep(step);
                }
                otpService.sendRefusedNotifications(book, "Refusal reason", "creator");
            } else {
                otpService.sendViewerNotifications(book, null);
            }
            ArgumentCaptor<Otp> generated = ArgumentCaptor.forClass(Otp.class);
            verify(otpRepository).save(generated.capture());
            assertThat(generated.getValue().isSignature()).isFalse();
            link = generated.getValue().getUrlId();
            assertThat(signing.isRevoked()).isFalse();
            assertThat(signing.getPassword()).isEqualTo("signature-code");
            expectedMails = 2;
        } else if ("default".equals(notification) || "completed".equals(notification)) {
            service.sendOtp(otp, book, signature);
        } else {
            assertThat(service.sendOtp(otp, book, signature, notification)).isTrue();
        }

        ArgumentCaptor<MimeMessage> sent = ArgumentCaptor.forClass(MimeMessage.class);
        verify(smtp, times(expectedMails)).send(sent.capture());
        MimeMessage message = sent.getValue();
        if (notifyTogether) {
            MimeMessage internalMessage = sent.getAllValues().getFirst();
            if ("refused".equals(notification)) {
                if (systemCreator) {
                    assertThat(internalMessage.getRecipients(Message.RecipientType.TO)).extracting(Object::toString)
                            .containsExactly("internal@example.org");
                } else {
                    assertThat(internalMessage.getRecipients(Message.RecipientType.CC)).extracting(Object::toString)
                            .containsExactly("internal@example.org");
                }
                assertThat(internalMessage.getAllRecipients()).extracting(Object::toString)
                        .doesNotContain(external.getEmail());
            } else {
                assertThat(internalMessage.getAllRecipients()).extracting(Object::toString)
                        .containsExactly("internal@example.org");
                assertThat(internalMessage.getSubject()).isEqualTo(messages.getMessage("email.cc.subject", null, locale)
                        .replace("[creator.firstname]", "Alice").replace("[creator.name]", "Martin"));
            }
        }
        assertThat(message.getRecipients(Message.RecipientType.TO)).hasSize(1);
        assertThat(message.getRecipients(Message.RecipientType.TO)[0].toString()).isEqualTo(external.getEmail());
        assertThat(message.getRecipients(Message.RecipientType.CC)).isNull();
        message.saveChanges();
        Multipart mixed = (Multipart) message.getContent();
        Multipart related = (Multipart) mixed.getBodyPart(0).getContent();
        org.jsoup.nodes.Document html = Jsoup.parse((String) related.getBodyPart(0).getContent());
        assertThat(html.getElementById("es-email-progress")).isNotNull();
        int expectedStep = 1;
        if ((!signature && !observer) || book.getStatus().isRefusedOrExpired()
                || book.getStatus() == org.esupportail.esupsignature.entity.enums.SignRequestStatus.completed) {
            expectedStep = 3;
        }
        assertThat(html.getElementById("es-email-progress").attr("data-current-step"))
                .isEqualTo(Integer.toString(expectedStep));
        assertThat(html.getElementById("es-email-greeting").text())
                .isEqualTo(messages.getMessage("email.greeting.named", null, locale)
                        .replace("[recipient.displayName]", "Bob Dupont"));
        assertThat(html.select("b, strong:not([aria-current=step])")).isEmpty();
        assertThat(html.select("a[href='https://signature.example.org/otp-access/first/" + link + "']")).isNotEmpty();
        assertThat(html.select("a[href^='https://signature.example.org/user/']")).isEmpty();
        String subjectKey = "email.otpDownload.subject";
        if (signature) {
            subjectKey = "email.otp.subject";
        } else if (observer) {
            subjectKey = "email.otpViewer.subject";
            String introductionKey = "email.otpViewer.invitation";
            if (!"default".equals(notification)) {
                subjectKey = "email.otpViewer." + notification + ".subject";
                introductionKey = "email.otpViewer." + notification + ".body";
            }
            assertThat(html.text()).contains(messages.getMessage(introductionKey, null, locale),
                    messages.getMessage("email.otpViewer.body", null, locale),
                    messages.getMessage("email.otpViewer.linkReplaced", null, locale));
            assertThat(html.text()).doesNotContain(messages.getMessage("email.otpDownload.completed", null, locale));
            assertThat(html.select("a[href='https://signature.example.org/otp-access/first/" + link + "']")
                    .eachText()).contains(messages.getMessage("email.otpViewer.action", null, locale));
        } else {
            assertThat(html.text()).contains(messages.getMessage("email.otpDownload.completed", null, locale));
        }
        String application = messages.getMessage("application.footer", null, locale);
        assertThat(message.getSubject()).isEqualTo(messages.getMessage(subjectKey, null, locale).replace("[organization]", application));
    }
}
