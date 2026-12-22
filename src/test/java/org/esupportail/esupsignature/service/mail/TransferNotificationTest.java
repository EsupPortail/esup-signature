package org.esupportail.esupsignature.service.mail;

import jakarta.mail.Multipart;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.config.mail.MailConfig;
import org.esupportail.esupsignature.entity.Document;
import org.esupportail.esupsignature.entity.LiveWorkflow;
import org.esupportail.esupsignature.entity.LiveWorkflowStep;
import org.esupportail.esupsignature.entity.Otp;
import org.esupportail.esupsignature.entity.Recipient;
import org.esupportail.esupsignature.entity.SignBook;
import org.esupportail.esupsignature.entity.SignRequest;
import org.esupportail.esupsignature.entity.User;
import org.esupportail.esupsignature.entity.enums.SignRequestStatus;
import org.esupportail.esupsignature.entity.enums.UserType;
import org.esupportail.esupsignature.repository.OtpRepository;
import org.esupportail.esupsignature.repository.SignBookRepository;
import org.esupportail.esupsignature.service.SignBookService;
import org.esupportail.esupsignature.service.UserService;
import org.esupportail.esupsignature.service.security.otp.OtpService;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.test.util.ReflectionTestUtils;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class TransferNotificationTest {
    @ParameterizedTest
    @CsvSource({
            "ldap, ldap, false, false", "ldap, ldap, true, false",
            "ldap, external, false, false", "ldap, external, true, false",
            "external, ldap, false, false", "external, ldap, true, false",
            "external, external, false, false", "external, external, true, false",
            "ldap, ldap, true, true", "ldap, external, true, true"
    })
    void sendsSigningMailToReplacementAndCopyOnlyToPreviousSigner(UserType sourceType, UserType destinationType,
                                                                  boolean keepFollow, boolean redirectToTestEmail) throws Exception {
        User source = user(10L, "source@example.org", sourceType);
        User destination = user(20L, "destination@example.org", destinationType);
        User creator = user(30L, "creator@example.org", UserType.ldap);
        creator.setFirstname("Alice");
        creator.setName("Martin");
        Recipient recipient = new Recipient();
        recipient.setId(100L);
        recipient.setUser(source);
        LiveWorkflowStep step = new LiveWorkflowStep();
        step.getRecipients().add(recipient);
        LiveWorkflow workflow = new LiveWorkflow();
        workflow.getLiveWorkflowSteps().add(step);
        workflow.setCurrentStep(step);
        Document document = new Document();
        document.setFileName("contract.pdf");
        SignRequest request = new SignRequest();
        request.setId(43L);
        request.setStatus(SignRequestStatus.pending);
        request.setOriginalDocuments(List.of(document));
        SignBook book = new SignBook();
        book.setId(42L);
        book.setSubject("Contrat");
        book.setCreateBy(creator);
        book.setCreateDate(new Date());
        book.setStatus(SignRequestStatus.pending);
        book.setLiveWorkflow(workflow);
        book.getSignRequests().add(request);
        book.getTeam().add(source);
        request.setParentSignBook(book);
        SignBookRepository books = mock(SignBookRepository.class);
        when(books.findByIdForUpdate(42L)).thenReturn(Optional.of(book));
        when(books.findById(42L)).thenReturn(Optional.of(book));
        UserService users = mock(UserService.class);
        when(users.getById(10L)).thenReturn(source);
        when(users.getById(20L)).thenReturn(destination);
        when(users.getByEppn(source.getEppn())).thenReturn(source);
        when(users.getUserByEmail(source.getEmail())).thenReturn(source);
        GlobalProperties properties = new GlobalProperties();
        properties.setDomain("example.org");
        properties.setRootUrl("https://signature.example.org");
        properties.setDefaultLanguage(Locale.FRENCH);
        properties.setSendCreationMailToViewers(true);
        String signingAddress = destination.getEmail();
        String copyAddress = source.getEmail();
        if (redirectToTestEmail) {
            properties.setTestEmail("test@example.org");
            signingAddress = properties.getTestEmail();
            copyAddress = properties.getTestEmail();
        }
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
        JavaMailSenderImpl smtp = mock(JavaMailSenderImpl.class);
        when(smtp.createMimeMessage()).thenAnswer(invocation -> new MimeMessage(Session.getInstance(new Properties())));
        MailConfig config = mock(MailConfig.class);
        when(config.getMailFrom()).thenReturn("signature@example.org");
        MailService mail = new MailService(properties, config, smtp, engine, users, messages, null, null, books);
        OtpRepository otpRepository = mock(OtpRepository.class);
        OtpService otp = new OtpService(books, otpRepository, mail, users, properties,
                null, null, messages, List.of(), null, null);
        SignBookService service = mock(SignBookService.class, CALLS_REAL_METHODS);
        ReflectionTestUtils.setField(service, "signBookRepository", books);
        ReflectionTestUtils.setField(service, "userService", users);
        ReflectionTestUtils.setField(service, "globalProperties", properties);
        ReflectionTestUtils.setField(service, "mailService", mail);
        ReflectionTestUtils.setField(service, "otpService", otp);

        service.transfertSignRequest(42L, false, source, destination, keepFollow);

        int expectedCount = 1;
        if (keepFollow) {
            expectedCount = 2;
        }
        ArgumentCaptor<MimeMessage> sent = ArgumentCaptor.forClass(MimeMessage.class);
        verify(smtp, times(expectedCount)).send(sent.capture());
        MimeMessage signingMessage = sent.getAllValues().getFirst();
        signingMessage.saveChanges();
        assertThat(signingMessage.getAllRecipients()).extracting(Object::toString).containsExactly(signingAddress);
        assertThat(signingMessage.getSubject()).doesNotContain("en copie");
        String html = findHtml(signingMessage.getContent());
        if (destinationType == UserType.external) {
            ArgumentCaptor<Otp> savedOtps = ArgumentCaptor.forClass(Otp.class);
            verify(otpRepository, atLeastOnce()).save(savedOtps.capture());
            Otp signingOtp = savedOtps.getAllValues().getFirst();
            assertThat(signingOtp.getUser()).isEqualTo(destination);
            assertThat(signingOtp.isSignature()).isTrue();
            assertThat(signingOtp.getUrlId()).isNotBlank();
            assertThat(signingMessage.getSubject()).startsWith("Vous avez un document à signer");
            assertThat(html).contains("https://signature.example.org/otp-access/first/" + signingOtp.getUrlId());
            assertThat(html).doesNotContain("/user/signbooks/");
        } else {
            assertThat(signingMessage.getSubject()).isEqualTo(messages.getMessage("email.alert.subject", null, Locale.FRENCH).replace("[title]", book.getSubject()));
            assertThat(html).contains("https://signature.example.org/user/signbooks/42");
            if (sourceType != UserType.external || !keepFollow) {
                assertThat(book.getLastOtp()).isNull();
            }
        }
        if (keepFollow) {
            MimeMessage copyMessage = sent.getAllValues().get(1);
            assertThat(copyMessage.getAllRecipients()).extracting(Object::toString).containsExactly(copyAddress);
            if (sourceType == UserType.external) {
                assertThat(copyMessage.getSubject()).isEqualTo(messages.getMessage("email.otpViewer.subject", null, Locale.FRENCH)
                        .replace("[organization]", messages.getMessage("application.footer", null, Locale.FRENCH)));
            } else {
                assertThat(copyMessage.getSubject()).startsWith("Vous êtes en copie");
            }
        }
    }

    private User user(Long id, String email, UserType type) {
        User user = new User();
        user.setId(id);
        user.setEmail(email);
        user.setEppn(email);
        user.setUserType(type);
        return user;
    }

    private String findHtml(Object content) throws Exception {
        if (content instanceof String) {
            return (String) content;
        }
        Multipart multipart = (Multipart) content;
        for (int index = 0; index < multipart.getCount(); index++) {
            Object part = multipart.getBodyPart(index).getContent();
            if (part instanceof Multipart || multipart.getBodyPart(index).isMimeType("text/html")) {
                return findHtml(part);
            }
        }
        throw new IllegalStateException("HTML mail content missing");
    }
}
