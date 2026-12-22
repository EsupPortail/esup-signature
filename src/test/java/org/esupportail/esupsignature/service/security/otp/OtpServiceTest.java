package org.esupportail.esupsignature.service.security.otp;

import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import org.esupportail.esupsignature.entity.enums.ExternalAuth;
import org.esupportail.esupsignature.service.security.OidcOtpSecurityService;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.entity.enums.ActionType;
import org.esupportail.esupsignature.entity.Action;
import org.esupportail.esupsignature.entity.SignRequest;
import org.esupportail.esupsignature.entity.LiveWorkflow;
import org.esupportail.esupsignature.entity.LiveWorkflowStep;
import org.esupportail.esupsignature.entity.Otp;
import org.esupportail.esupsignature.entity.Recipient;
import org.esupportail.esupsignature.entity.SignBook;
import org.esupportail.esupsignature.entity.User;
import org.esupportail.esupsignature.entity.enums.SignRequestStatus;
import org.esupportail.esupsignature.entity.enums.UserType;
import org.esupportail.esupsignature.exception.EsupSignatureUserException;
import org.esupportail.esupsignature.repository.OtpRepository;
import org.esupportail.esupsignature.repository.SignBookRepository;
import org.esupportail.esupsignature.service.UserService;
import org.esupportail.esupsignature.service.interfaces.sms.SmsService;
import org.esupportail.esupsignature.service.interfaces.sms.impl.EmailSmsService;
import org.esupportail.esupsignature.service.mail.MailService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.context.support.StaticMessageSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class OtpServiceTest {

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void observerInvitationsOnlyRevokePreviousLinksForTheSameUsage(boolean signature) {
        PinFixture fixture = new PinFixture(false);
        SignBook book = new SignBook();
        book.setId(42L);
        book.setStatus(SignRequestStatus.pending);
        book.getViewers().add(fixture.otp.getUser());
        Otp consultation = new Otp();
        consultation.setSignature(false);
        consultation.setPassword("consultation-code");
        consultation.setSmsSended(true);
        fixture.otp.setPassword("signature-code");
        fixture.otp.setSmsSended(true);
        when(fixture.signBookRepository.findByIdForUpdate(42L)).thenReturn(Optional.of(book));
        when(fixture.userService.getById(10L)).thenReturn(fixture.otp.getUser());
        when(fixture.repository.findByUserAndSignBook(fixture.otp.getUser(), book))
                .thenReturn(List.of(fixture.otp, consultation));

        Otp generated = fixture.service.generateOtpForSignRequest(42L, 10L, null, signature);

        assertThat(generated.isSignature()).isEqualTo(signature);
        assertThat(fixture.otp.isRevoked()).isEqualTo(signature);
        assertThat(consultation.isRevoked()).isEqualTo(!signature);
        Otp preserved = fixture.otp;
        String password = "signature-code";
        if (signature) {
            preserved = consultation;
            password = "consultation-code";
        }
        assertThat(preserved.getPassword()).isEqualTo(password);
        assertThat(preserved.getSmsSended()).isTrue();
        verify(fixture.mailService).sendOtp(generated, book, signature);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void observerRenewalOnlyChecksNewerLinksForTheSameUsage(boolean newerSignature) {
        PinFixture fixture = new PinFixture(false);
        fixture.otp.setId(1L);
        fixture.otp.setUrlId("pin-link");
        SignBook book = new SignBook();
        book.setId(42L);
        book.setStatus(SignRequestStatus.pending);
        book.getViewers().add(fixture.otp.getUser());
        fixture.otp.setSignBook(book);
        Otp newer = new Otp();
        newer.setId(2L);
        newer.setSignature(newerSignature);
        when(fixture.signBookRepository.findByIdForUpdate(42L)).thenReturn(Optional.of(book));
        when(fixture.userService.getById(10L)).thenReturn(fixture.otp.getUser());
        when(fixture.repository.findByUserAndSignBook(fixture.otp.getUser(), book)).thenReturn(List.of(fixture.otp, newer));

        Otp renewed = fixture.service.renewOtp(fixture.otp);

        if (newerSignature) {
            assertThat(renewed).isNull();
            verify(fixture.repository, never()).save(any());
        } else {
            assertThat(renewed).isNotNull();
            assertThat(renewed.isSignature()).isTrue();
        }
        assertThat(newer.isRevoked()).isFalse();
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({"pending, discussion, true, false", "pending, discussion, false, false",
            "refused, refused, true, false", "refused, refused, false, false", "expired, expired, true, false", "expired, expired, false, false",
            "pending, discussion, false, true", "archived, discussion, true, false", "cleaned, discussion, true, false"})
    void actionNotificationOnlyReplacesConsultationAfterDelivery(SignRequestStatus status, String event, boolean sent, boolean failure) {
        PinFixture fixture = new PinFixture(false);
        SignBook book = new SignBook();
        book.setId(42L);
        book.setStatus(status);
        book.setLastOtp("previous-consultation");
        book.getViewers().add(fixture.otp.getUser());
        Otp previous = new Otp();
        previous.setSignature(false);
        previous.setPassword("previous-code");
        when(fixture.signBookRepository.findByIdForUpdate(42L)).thenReturn(Optional.of(book));
        when(fixture.userService.getById(10L)).thenReturn(fixture.otp.getUser());
        when(fixture.repository.findByUserAndSignBook(fixture.otp.getUser(), book)).thenReturn(List.of(fixture.otp, previous));
        if (failure) {
            when(fixture.mailService.sendOtp(any(Otp.class), same(book), eq(false), eq(event)))
                    .thenThrow(new org.esupportail.esupsignature.exception.EsupSignatureMailException("SMTP unavailable"));
            assertThatThrownBy(() -> fixture.service.sendViewerNotification(book, fixture.otp.getUser(), event))
                    .isInstanceOf(org.esupportail.esupsignature.exception.EsupSignatureMailException.class);
        } else {
            when(fixture.mailService.sendOtp(any(Otp.class), same(book), eq(false), eq(event))).thenReturn(sent);
            assertThat(fixture.service.sendViewerNotification(book, fixture.otp.getUser(), event)).isEqualTo(sent);
        }

        assertThat(fixture.otp.isRevoked()).isFalse();
        assertThat(previous.isRevoked()).isEqualTo(sent);
        if (sent) {
            ArgumentCaptor<Otp> generated = ArgumentCaptor.forClass(Otp.class);
            verify(fixture.repository).save(generated.capture());
            assertThat(generated.getValue().isSignature()).isFalse();
            assertThat(book.getLastOtp()).isEqualTo(generated.getValue().getUrlId());
        } else {
            verify(fixture.repository, never()).save(any());
            assertThat(book.getLastOtp()).isEqualTo("previous-consultation");
            assertThat(previous.getPassword()).isEqualTo("previous-code");
        }
    }

    @Test
    void refusalDoesNotInviteObserversWhenTheClassicalMailWasNotSent() {
        PinFixture fixture = new PinFixture(false);
        SignBook book = new SignBook();
        book.getViewers().add(fixture.otp.getUser());

        fixture.service.sendRefusedNotifications(book, "reason", "creator");

        verify(fixture.mailService).sendRefusedMail(book, "reason", "creator");
        verifyNoInteractions(fixture.repository, fixture.signBookRepository);
    }

    @Test
    void generatesAndSendsOtpForTheRequestedExternalUser() {
        User firstExternalUser = externalUser(10L, "first@example.org");
        User secondExternalUser = externalUser(20L, "second@example.org");
        SignBook signBook = new SignBook();
        signBook.setId(42L);
        signBook.setStatus(SignRequestStatus.pending);

        SignBookRepository signBookRepository = mock(SignBookRepository.class);
        OtpRepository otpRepository = mock(OtpRepository.class);
        MailService mailService = mock(MailService.class);
        UserService userService = mock(UserService.class);
        GlobalProperties globalProperties = mock(GlobalProperties.class);
        when(globalProperties.getOtpValidity()).thenReturn(15);
        when(globalProperties.getSmsRequired()).thenReturn(false);
        when(globalProperties.getUserCanChangePhone()).thenReturn(true);
        when(signBookRepository.findByIdForUpdate(42L)).thenReturn(Optional.of(signBook));
        when(userService.getById(10L)).thenReturn(firstExternalUser);
        when(userService.getById(20L)).thenReturn(secondExternalUser);

        OtpService service = new OtpService(signBookRepository, otpRepository, mailService, userService, globalProperties, null, mock(EmailSmsService.class), new StaticMessageSource(), List.of(), mock(org.springframework.beans.factory.ObjectProvider.class), null);
        Otp firstOtp = service.generateOtpForSignRequest(42L, 10L, null, true);
        when(globalProperties.getOtpValidity()).thenReturn(5);
        when(globalProperties.getSmsRequired()).thenReturn(true);
        when(globalProperties.getUserCanChangePhone()).thenReturn(false);
        Otp secondOtp = service.generateOtpForSignRequest(42L, 20L, null, true);

        ArgumentCaptor<Otp> sentOtpCaptor = ArgumentCaptor.forClass(Otp.class);
        verify(mailService, times(2)).sendOtp(sentOtpCaptor.capture(), same(signBook), eq(true));
        assertThat(sentOtpCaptor.getAllValues())
                .extracting(Otp::getUser)
                .containsExactly(firstExternalUser, secondExternalUser);
        assertThat(service.isSmsRequired(firstOtp)).isFalse();
        assertThat(firstOtp.allowsPhoneChange(false)).isTrue();
        assertThat(firstOtp.expirationDate(5)).isEqualTo(new Date(firstOtp.getCreateDate().getTime() + 15 * 60_000L));
        assertThat(service.isSmsRequired(secondOtp)).isTrue();
        assertThat(secondOtp.allowsPhoneChange(true)).isFalse();
        assertThat(secondOtp.expirationDate(15)).isEqualTo(new Date(secondOtp.getCreateDate().getTime() + 5 * 60_000L));
        assertThat(secondOtp.getUser()).isSameAs(secondExternalUser);
        assertThat(secondOtp.getUser().getEmail()).isEqualTo("second@example.org");
    }

    @Test
    void generatesOtpForReplayWithoutSendingTheStandardOtpEmail() {
        User externalUser = externalUser(10L, "external@example.org");
        SignBook signBook = new SignBook();
        signBook.setId(42L);
        signBook.setStatus(SignRequestStatus.pending);

        SignBookRepository signBookRepository = mock(SignBookRepository.class);
        OtpRepository otpRepository = mock(OtpRepository.class);
        MailService mailService = mock(MailService.class);
        UserService userService = mock(UserService.class);
        GlobalProperties globalProperties = mock(GlobalProperties.class);
        when(globalProperties.getOtpValidity()).thenReturn(15);
        when(globalProperties.getSmsRequired()).thenReturn(false);
        when(signBookRepository.findByIdForUpdate(42L)).thenReturn(Optional.of(signBook));
        when(userService.getById(10L)).thenReturn(externalUser);

        OtpService service = new OtpService(signBookRepository, otpRepository, mailService, userService, globalProperties, null, mock(EmailSmsService.class), new StaticMessageSource(), List.of(), mock(org.springframework.beans.factory.ObjectProvider.class), null);
        Otp otp = service.generateOtpForReplay(42L, 10L, null);

        assertThat(otp.getUser()).isSameAs(externalUser);
        assertThat(otp.getUrlId()).isNotBlank();
        verify(otpRepository).save(otp);
        verify(mailService, never()).sendOtp(any(Otp.class), same(signBook), eq(true));
    }

    @Test
    void sendsEmailPinWhenSmsIsOptionalEvenIfSmsProviderExists() {
        PinFixture fixture = new PinFixture(false);
        assertThat(fixture.service.getPinPrefix(fixture.otp)).isNull();
        assertThat(fixture.service.sendOtpCode("pin-link", null)).isTrue();
        assertThat(fixture.service.getDeliveryChannel(fixture.otp)).isEqualTo("EMAIL");
        verify(fixture.emailService).sendSms(eq("external@example.org"), eq(null), any());
        verifyNoInteractions(fixture.smsService);
        assertThat(fixture.otp.getSmsSended()).isTrue();
    }

    @Test
    void sendsSmsPinWhenSmsIsRequired() {
        PinFixture fixture = new PinFixture(true);
        assertThat(fixture.service.sendOtpCode("pin-link", "+33601010101")).isTrue();
        verify(fixture.smsService).sendSms(eq("external@example.org"), eq("+33601010101"), any());
        verifyNoInteractions(fixture.emailService);
    }

    @Test
    void forcesSmsForAnIndividualRecipient() {
        PinFixture fixture = new PinFixture(false);
        fixture.otp.setForceSms(true);
        fixture.service.sendOtpCode("pin-link", "+33601010101");
        verify(fixture.smsService).sendSms(eq("external@example.org"), eq("+33601010101"), any());
        verifyNoInteractions(fixture.emailService);
    }

    @Test
    void rejectsEmailProviderWhenSmsIsRequired() {
        PinFixture fixture = new PinFixture(true);
        when(fixture.smsService.getName()).thenReturn("EMAIL");
        assertThatThrownBy(() -> fixture.service.sendOtpCode("pin-link", "+33601010101"))
                .isInstanceOf(EsupSignatureUserException.class);
        verifyNoInteractions(fixture.emailService);
        assertThat(fixture.otp.getPassword()).isNull();
    }

    @Test
    void validatesDeliveredPinOnlyOnceUsingDatabaseInsteadOfCache() {
        PinFixture fixture = new PinFixture(false);
        fixture.service.sendOtpCode("pin-link", null);
        ArgumentCaptor<String> code = ArgumentCaptor.forClass(String.class);
        verify(fixture.emailService).sendSms(eq("external@example.org"), eq(null), code.capture());
        assertThat(code.getValue()).matches("[0-9]{3} - [0-9]{6}");
        assertThat(code.getValue()).startsWith(fixture.service.getPinPrefix(fixture.otp) + " - ");
        String password = code.getValue().substring(6);
        assertThat(fixture.otp.getPassword()).isNotEqualTo(code.getValue());
        assertThat(fixture.service.checkOtp("pin-link", password)).isTrue();
        assertThat(fixture.service.checkOtp("pin-link", password)).isFalse();
        assertThat(fixture.otp.getPassword()).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "12345", "abcdef", "1234567"})
    void rejectsMalformedPinAndPersistsEachAttempt(String password) {
        PinFixture fixture = new PinFixture(false);
        fixture.service.sendOtpCode("pin-link", null);
        assertThat(fixture.service.checkOtp("pin-link", password)).isFalse();
        assertThat(fixture.otp.getTries()).isEqualTo(1);
    }

    @Test
    void blocksFurtherVerificationAndDeliveryAfterTooManyAttempts() {
        PinFixture fixture = new PinFixture(false);
        fixture.service.sendOtpCode("pin-link", null);
        assertThat(fixture.service.checkOtp("pin-link", "")).isFalse();
        assertThat(fixture.service.checkOtp("pin-link", "")).isFalse();
        assertThat(fixture.service.checkOtp("pin-link", "")).isNull();
        assertThat(fixture.otp.getTries()).isEqualTo(3);
        assertThat(fixture.otp.getPassword()).isNull();
        assertThatThrownBy(() -> fixture.service.sendOtpCode("pin-link", null))
                .isInstanceOf(EsupSignatureUserException.class);
    }

    @Test
    void rejectsExpiredPinAndDoesNotSendAnotherCode() {
        PinFixture fixture = new PinFixture(false);
        fixture.otp.setCreateDate(new Date(System.currentTimeMillis() - 20 * 60 * 1000L));
        assertThat(fixture.service.checkOtp("pin-link", "123456")).isNull();
        assertThatThrownBy(() -> fixture.service.sendOtpCode("pin-link", null))
                .isInstanceOf(EsupSignatureUserException.class);
        verifyNoInteractions(fixture.emailService);
    }

    @Test
    void doesNotResendAnAlreadyDeliveredCode() {
        PinFixture fixture = new PinFixture(false);
        fixture.service.sendOtpCode("pin-link", null);
        String hash = fixture.otp.getPassword();
        assertThat(fixture.service.sendOtpCode("pin-link", null)).isFalse();
        assertThat(fixture.otp.getPassword()).isEqualTo(hash);
        verify(fixture.emailService, times(1)).sendSms(any(), any(), any());
    }

    @Test
    void renewingLinkInvalidatesPreviousPinForTheSameRecipient() {
        PinFixture fixture = new PinFixture(false);
        SignBook signBook = new SignBook();
        signBook.setId(42L);
        signBook.setStatus(SignRequestStatus.pending);
        fixture.otp.setUrlId("pin-link");
        signBook.getTeam().add(fixture.otp.getUser());
        fixture.otp.setSignBook(signBook);
        when(fixture.userService.getById(10L)).thenReturn(fixture.otp.getUser());
        when(fixture.signBookRepository.findByIdForUpdate(42L)).thenReturn(Optional.of(signBook));
        when(fixture.repository.findByUserAndSignBook(fixture.otp.getUser(), signBook)).thenReturn(List.of(fixture.otp));
        fixture.service.generateOtpForSignRequest(42L, 10L, null, true);
        assertThat(fixture.otp.getTries()).isEqualTo(3);
        assertThat(fixture.service.checkOtp("pin-link", "123456")).isNull();
    }

    @Test
    void refusesPinDispatchAndVerificationForFederatedOnlyInvitation() {
        PinFixture fixture = new PinFixture(false);
        fixture.otp.setAllowedExternalAuths("franceconnect,proconnect");

        assertThat(fixture.service.checkOtp("pin-link", "123456")).isNull();
        assertThatThrownBy(() -> fixture.service.sendOtpCode("pin-link", null))
                .isInstanceOf(EsupSignatureUserException.class);
        assertThat(fixture.otp.getTries()).isZero();
        verifyNoInteractions(fixture.emailService, fixture.smsService);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void resendCanChangeModesAndRevokesPreviousLinkOnlyAfterValidSelection(boolean signature) {
        PinFixture fixture = new PinFixture(false);
        GlobalProperties properties = new GlobalProperties();
        properties.setOtpValidity(15);
        properties.setNbViewOtpTries(3);
        properties.setNbSignOtpTries(3);
        SignBook signBook = new SignBook();
        signBook.setId(42L);
        signBook.setStatus(SignRequestStatus.completed);
        if (signature) {
            signBook.setStatus(SignRequestStatus.pending);
            Recipient recipient = new Recipient();
            recipient.setUser(fixture.otp.getUser());
            LiveWorkflowStep step = new LiveWorkflowStep();
            step.getRecipients().add(recipient);
            LiveWorkflow workflow = new LiveWorkflow();
            workflow.getLiveWorkflowSteps().add(step);
            signBook.setLiveWorkflow(workflow);
        }
        signBook.getTeam().add(fixture.otp.getUser());
        fixture.otp.setSignBook(signBook);
        fixture.otp.setUrlId("pin-link");
        fixture.otp.setAllowedExternalAuths("sms");
        fixture.otp.setSignature(signature);
        when(fixture.userService.getById(10L)).thenReturn(fixture.otp.getUser());
        when(fixture.signBookRepository.findByIdForUpdate(42L)).thenReturn(Optional.of(signBook));
        when(fixture.repository.findByUserAndSignBook(fixture.otp.getUser(), signBook)).thenReturn(List.of(fixture.otp));
        when(fixture.repository.findByUrlId("pin-link")).thenReturn(fixture.otp);

        ObjectProvider<ClientRegistrationRepository> registrations = mock(ObjectProvider.class);
        ClientRegistrationRepository clients = mock(ClientRegistrationRepository.class);
        when(registrations.getIfAvailable()).thenReturn(clients);
        when(clients.findByRegistrationId("franceconnect")).thenReturn(mock(ClientRegistration.class));
        OidcOtpSecurityService franceConnect = mock(OidcOtpSecurityService.class);
        when(franceConnect.getCode()).thenReturn("franceconnect");
        when(franceConnect.getExternalAuth()).thenReturn(ExternalAuth.franceconnect);
        StaticMessageSource messages = new StaticMessageSource();
        messages.addMessage("otp.methods.invalid", Locale.getDefault(), "Invalid methods");
        OtpService service = new OtpService(fixture.signBookRepository, fixture.repository, mock(MailService.class),
                fixture.userService, properties, fixture.smsService, fixture.emailService, messages,
                List.of(franceConnect), registrations, null);
        when(fixture.signBookRepository.findById(42L)).thenReturn(Optional.of(signBook));
        assertThat(service.selectedExternalAuths(42L, 10L, signature)).containsExactly("sms");
        fixture.otp.setAllowedExternalAuths(null);
        assertThat(service.selectedExternalAuths(42L, 10L, signature)).isEmpty();
        fixture.otp.setAllowedExternalAuths("sms");

        assertThatThrownBy(() -> service.resendOtp(42L, 10L, null, signature, "proconnect"))
                .isInstanceOf(EsupSignatureUserException.class);
        assertThat(fixture.otp.isRevoked()).isFalse();
        assertThat(service.isAuthenticatedLinkAllowed("pin-link", 42L, false)).isTrue();
        assertThat(service.isAuthenticatedLinkAllowed("pin-link", 43L, false)).isFalse();

        if (signature) {
            LiveWorkflow workflow = signBook.getLiveWorkflow();
            workflow.setCurrentStep(new LiveWorkflowStep());
            assertThat(service.resendOtp(42L, 10L, null, true, "franceconnect")).isNull();
            assertThat(fixture.otp.isRevoked()).isFalse();
            workflow.setCurrentStep(workflow.getLiveWorkflowSteps().getFirst());
        }

        Otp newOtp = service.resendOtp(42L, 10L, null, signature, "franceconnect");
        when(fixture.repository.findByUrlId(newOtp.getUrlId())).thenReturn(newOtp);
        assertThat(newOtp.getAllowedExternalAuths()).isEqualTo("franceconnect");
        assertThat(newOtp.allowsExternalAuth(ExternalAuth.sms)).isFalse();
        assertThat(service.isOidcAllowed(newOtp.getUrlId(), ExternalAuth.franceconnect)).isTrue();
        assertThat(service.isOidcAllowed(newOtp.getUrlId(), ExternalAuth.proconnect)).isFalse();
        assertThat(fixture.otp.isRevoked()).isTrue();
        assertThat(service.isAuthenticatedLinkAllowed("pin-link", 42L, false)).isFalse();
        assertThat(service.renewOtp(fixture.otp)).isNull();
    }

    @Test
    void signedRecipientCannotReceiveAnotherSignatureLink() {
        PinFixture fixture = new PinFixture(false);
        User signer = fixture.otp.getUser();
        Recipient recipient = new Recipient();
        recipient.setId(12L);
        recipient.setUser(signer);
        LiveWorkflowStep step = new LiveWorkflowStep();
        step.getRecipients().add(recipient);
        LiveWorkflow workflow = new LiveWorkflow();
        workflow.getLiveWorkflowSteps().add(step);
        workflow.setCurrentStep(step);
        SignBook signBook = new SignBook();
        signBook.setId(42L);
        signBook.setStatus(SignRequestStatus.pending);
        signBook.setLiveWorkflow(workflow);
        SignRequest document = new SignRequest();
        Action action = new Action();
        action.setActionType(ActionType.signed);
        document.getRecipientHasSigned().put(recipient, action);
        signBook.getSignRequests().add(document);
        fixture.otp.setUrlId("pin-link");
        signBook.getTeam().add(fixture.otp.getUser());
        fixture.otp.setSignBook(signBook);
        when(fixture.signBookRepository.findByIdForUpdate(42L)).thenReturn(Optional.of(signBook));

        assertThat(fixture.service.resendOtp(42L, signer.getId(), null, true, null)).isNull();
        assertThat(fixture.service.renewOtp(fixture.otp)).isNull();
        assertThat(fixture.service.generateOtpForReplay(42L, signer.getId(), null)).isNull();
        when(fixture.repository.findByUrlId("pin-link")).thenReturn(fixture.otp);
        assertThat(fixture.service.isRenewalBlocked(fixture.otp)).isTrue();
        assertThat(fixture.otp.isRevoked()).isFalse();
        verify(fixture.repository, never()).save(any());
    }

    @Test
    void renewalChecksReloadTheOtpInsteadOfTraversingItsDetachedSignBook() {
        PinFixture fixture = new PinFixture(false);
        Otp detached = mock(Otp.class);
        when(detached.getUrlId()).thenReturn("expired-link");
        SignBook detachedSignBook = new SignBook();
        detachedSignBook.setLiveWorkflow(new LiveWorkflow());
        detachedSignBook.setSignRequests(new org.hibernate.collection.spi.PersistentList<SignRequest>());
        when(detached.getSignBook()).thenReturn(detachedSignBook);
        assertThatThrownBy(() -> detached.getSignBook().hasSignedRecipient(10L))
                .isInstanceOf(org.hibernate.LazyInitializationException.class);
        Otp current = fixture.otp;
        current.setSignature(false);
        SignBook currentSignBook = new SignBook();
        currentSignBook.setStatus(SignRequestStatus.pending);
        currentSignBook.getTeam().add(current.getUser());
        current.setSignBook(currentSignBook);
        when(fixture.repository.findByUrlId("expired-link")).thenReturn(current);

        org.springframework.transaction.PlatformTransactionManager platformTransactionManager =
                mock(org.springframework.transaction.PlatformTransactionManager.class);
        org.springframework.transaction.support.SimpleTransactionStatus simpleTransactionStatus =
                new org.springframework.transaction.support.SimpleTransactionStatus();
        when(platformTransactionManager.getTransaction(any())).thenReturn(simpleTransactionStatus);
        org.springframework.transaction.interceptor.TransactionInterceptor transactionInterceptor =
                new org.springframework.transaction.interceptor.TransactionInterceptor(platformTransactionManager,
                        new org.springframework.transaction.annotation.AnnotationTransactionAttributeSource());
        org.springframework.aop.framework.ProxyFactory proxyFactory = new org.springframework.aop.framework.ProxyFactory(fixture.service);
        proxyFactory.addAdvice(transactionInterceptor);
        OtpService otpService = (OtpService) proxyFactory.getProxy();

        assertThat(otpService.isRenewalBlocked(detached)).isFalse();
        org.mockito.InOrder inOrder = org.mockito.Mockito.inOrder(platformTransactionManager, fixture.repository);
        inOrder.verify(platformTransactionManager).getTransaction(any());
        inOrder.verify(fixture.repository).findByUrlId("expired-link");
        inOrder.verify(platformTransactionManager).commit(simpleTransactionStatus);
        current.setRevoked(true);
        assertThat(fixture.service.isRenewalBlocked(detached)).isTrue();
        verify(fixture.repository, times(2)).findByUrlId("expired-link");
    }

    @Test
    void missingOtpCannotBeRenewed() {
        PinFixture fixture = new PinFixture(false);
        Otp previous = new Otp();
        previous.setUrlId("removed-link");
        assertThat(fixture.service.isRenewalBlocked(previous)).isTrue();
        assertThat(fixture.service.renewOtp(previous)).isNull();
        verify(fixture.repository, never()).save(any());
    }

    @Test
    void deletedRequestCannotBeRenewedEvenWithAnUnexpiredLink() {
        PinFixture fixture = new PinFixture(false);
        fixture.otp.setUrlId("pin-link");
        SignBook signBook = new SignBook();
        signBook.setId(42L);
        signBook.setDeleted(true);
        signBook.getTeam().add(fixture.otp.getUser());
        fixture.otp.setSignBook(signBook);
        when(fixture.repository.findByUrlId("pin-link")).thenReturn(fixture.otp);
        when(fixture.signBookRepository.findByIdForUpdate(42L)).thenReturn(Optional.of(signBook));

        assertThat(fixture.service.getAndCheckOtpFromDatabase("pin-link")).isNull();
        assertThat(fixture.service.isRenewalBlocked(fixture.otp)).isTrue();
        assertThat(fixture.service.renewOtp(fixture.otp)).isNull();
        verify(fixture.repository, never()).save(any());
    }

    @Test
    void missingRequestCannotBeRenewed() {
        PinFixture fixture = new PinFixture(false);
        fixture.otp.setUrlId("pin-link");
        when(fixture.repository.findByUrlId("pin-link")).thenReturn(fixture.otp);
        assertThat(fixture.service.isRenewalBlocked(fixture.otp)).isTrue();
        assertThat(fixture.service.renewOtp(fixture.otp)).isNull();
        SignBook removed = new SignBook();
        removed.setId(42L);
        fixture.otp.setSignBook(removed);
        when(fixture.signBookRepository.findByIdForUpdate(42L)).thenReturn(Optional.empty());
        assertThat(fixture.service.renewOtp(fixture.otp)).isNull();
        verify(fixture.repository, never()).save(any());
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"fr", "en"})
    void sendsLocalizedSmsWithTheSamePrefixAsThePage(String language) {
        org.springframework.context.i18n.LocaleContextHolder.setLocale(Locale.forLanguageTag(language));
        try {
            PinFixture fixture = new PinFixture(true);
            fixture.service.sendOtpCode("pin-link", "+33601010101");
            ArgumentCaptor<String> message = ArgumentCaptor.forClass(String.class);
            verify(fixture.smsService).sendSms(eq("external@example.org"), eq("+33601010101"), message.capture());
            String prefix = fixture.service.getPinPrefix(fixture.otp);
            assertThat(prefix).matches("[0-9]{3}");

            assertThat(message.getValue()).contains(prefix + " - ");
            java.util.regex.Matcher code = java.util.regex.Pattern.compile("[0-9]{3} - ([0-9]{6})").matcher(message.getValue());
            assertThat(code.find()).isTrue();
            String password = code.group(1);
            assertThat(fixture.service.checkOtp("pin-link", password)).isTrue();
            if ("fr".equals(language)) {
                assertThat(message.getValue()).startsWith("Votre code de connexion esup_signature : ")
                        .contains("Vérifiez la correspondance des trois premiers chiffres.");
            } else {
                assertThat(message.getValue()).startsWith("Your esup_signature sign-in code: ")
                        .contains("Check that the first three digits match.");
            }
        } finally {
            org.springframework.context.i18n.LocaleContextHolder.resetLocaleContext();
        }
    }

    @Test
    void storedHashCoversAllNineDigitsAndPrefixIsClearedAfterUse() throws Exception {
        PinFixture fixture = new PinFixture(false);
        fixture.service.sendOtpCode("pin-link", null);
        ArgumentCaptor<String> message = ArgumentCaptor.forClass(String.class);
        verify(fixture.emailService).sendSms(eq("external@example.org"), eq(null), message.capture());
        String pin = message.getValue().replace(" - ", "");
        assertThat(pin).matches("[0-9]{9}");
        String expectedHash = java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256")
                .digest(pin.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        assertThat(fixture.otp.getPassword()).isEqualTo(pin.substring(0, 3) + ":" + expectedHash);
        assertThat(fixture.service.sendOtpCode("pin-link", null)).isFalse();
        assertThat(fixture.service.getPinPrefix(fixture.otp)).isEqualTo(pin.substring(0, 3));
        assertThat(fixture.service.checkOtp("pin-link", pin.substring(3))).isTrue();
        assertThat(fixture.service.getPinPrefix(fixture.otp)).isNull();
    }

    @Test
    void acceptsPreviouslySentSixDigitPinsWithoutAPrefix() throws Exception {
        PinFixture fixture = new PinFixture(false);
        fixture.otp.setPassword(java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256")
                .digest("123456".getBytes(java.nio.charset.StandardCharsets.UTF_8))));
        fixture.otp.setSmsSended(true);
        assertThat(fixture.service.getPinPrefix(fixture.otp)).isNull();
        assertThat(fixture.service.checkOtp("pin-link", "123456")).isTrue();
    }

    @Test
    void failedDeliveryDoesNotPublishAPrefixOrStoreAPin() {
        PinFixture fixture = new PinFixture(false);
        org.mockito.Mockito.doThrow(new org.esupportail.esupsignature.exception.EsupSignatureRuntimeException("Unavailable"))
                .when(fixture.emailService).sendSms(any(), any(), any());
        assertThatThrownBy(() -> fixture.service.sendOtpCode("pin-link", null))
                .isInstanceOf(org.esupportail.esupsignature.exception.EsupSignatureRuntimeException.class);
        assertThat(fixture.otp.getPassword()).isNull();
        assertThat(fixture.service.getPinPrefix(fixture.otp)).isNull();
        assertThat(fixture.otp.getSmsSended()).isFalse();
    }

    @Test
    void removedObserverCannotUseOrRenewOldLink() {
        PinFixture fixture = new PinFixture(false);
        SignBook signBook = new SignBook();
        signBook.setId(42L);
        signBook.setStatus(SignRequestStatus.pending);
        signBook.setLiveWorkflow(new LiveWorkflow());
        fixture.otp.setUrlId("pin-link");
        fixture.otp.setSignature(false);
        fixture.otp.setSignBook(signBook);
        when(fixture.signBookRepository.findByIdForUpdate(42L)).thenReturn(Optional.of(signBook));
        assertThat(fixture.service.hasLostAccess("pin-link")).isTrue();
        assertThat(fixture.service.getAndCheckOtpFromDatabase("pin-link")).isNull();
        assertThat(fixture.service.isRenewalBlocked(fixture.otp)).isTrue();
        assertThat(fixture.service.renewOtp(fixture.otp)).isNull();
        assertThat(fixture.service.isAuthenticatedLinkAllowed("pin-link", 42L, false)).isFalse();
        assertThat(fixture.service.isOidcAllowed("pin-link", ExternalAuth.franceconnect)).isFalse();
        assertThat(fixture.service.checkOtp("pin-link", "123456")).isNull();
        assertThatThrownBy(() -> fixture.service.sendOtpCode("pin-link", null))
                .isInstanceOf(EsupSignatureUserException.class);
        verifyNoInteractions(fixture.emailService, fixture.smsService, fixture.mailService);
        verify(fixture.repository, never()).save(any());
        signBook.getViewers().add(fixture.otp.getUser());
        assertThat(fixture.service.hasLostAccess("pin-link")).isFalse();
        assertThat(fixture.service.isAuthenticatedLinkAllowed("pin-link", 42L, false)).isTrue();
    }

    private class PinFixture {
        private final OtpRepository repository = mock(OtpRepository.class);
        private final SignBookRepository signBookRepository = mock(SignBookRepository.class);
        private final UserService userService = mock(UserService.class);
        private final EmailSmsService emailService = mock(EmailSmsService.class);
        private final SmsService smsService = mock(SmsService.class);
        private final Otp otp = new Otp();
        private final MailService mailService = mock(MailService.class);
        private final OtpService service;

        private PinFixture(boolean smsRequired) {
            GlobalProperties properties = new GlobalProperties();
            properties.setSmsRequired(smsRequired);
            properties.setOtpValidity(10);
            properties.setNbSignOtpTries(3);
            properties.setNbViewOtpTries(3);
            StaticMessageSource messages = new StaticMessageSource();
            org.springframework.context.support.ResourceBundleMessageSource translations =
                    new org.springframework.context.support.ResourceBundleMessageSource();
            translations.setBasename("i18n/messages");
            translations.setDefaultEncoding("UTF-8");
            translations.setFallbackToSystemLocale(false);
            messages.setParentMessageSource(translations);
            messages.addMessage("otp.pin.unavailable", Locale.getDefault(), "Unavailable");
            messages.addMessage("otp.config.smsRequired", Locale.getDefault(), "SMS required");
            otp.setCreateDate(new Date());
            otp.setSignature(true);
            otp.setUser(externalUser(10L, "external@example.org"));
            when(repository.findByUrlIdForUpdate("pin-link")).thenReturn(otp);
            when(repository.findByUrlId("pin-link")).thenReturn(otp);
            when(smsService.getName()).thenReturn("SMSU");
            service = new OtpService(signBookRepository, repository, mailService, userService,
                    properties, smsService, emailService, messages, List.of(), mock(org.springframework.beans.factory.ObjectProvider.class), null);
        }
    }

    private User externalUser(Long id, String email) {
        User user = new User();
        user.setId(id);
        user.setEppn(email);
        user.setEmail(email);
        user.setUserType(UserType.external);
        return user;
    }
}
