package org.esupportail.esupsignature.web.controller.otp;

import java.util.List;
import java.util.Map;
import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.entity.Otp;
import org.esupportail.esupsignature.entity.SignBook;
import org.esupportail.esupsignature.entity.User;
import org.esupportail.esupsignature.entity.enums.ExternalAuth;
import org.esupportail.esupsignature.entity.enums.SignRequestStatus;
import org.esupportail.esupsignature.service.security.OidcOtpSecurityService;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.esupportail.esupsignature.service.SignBookService;
import org.esupportail.esupsignature.service.UserService;
import org.esupportail.esupsignature.service.security.otp.OtpService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.context.support.StaticMessageSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.esupportail.esupsignature.service.security.oauth.OAuthAuthenticationSuccessHandler;
import org.springframework.security.oauth2.core.user.DefaultOAuth2User;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

class OtpAccessControllerTest {

    @Test
    void oldLinkOfRemovedUserRedirectsBeforeAnyOtpOperation() throws Exception {
        OtpService service = mock(OtpService.class);
        when(service.hasLostAccess("removed-link")).thenReturn(true);
        OtpAccessController controller = controller(new GlobalProperties(), service, mock(UserService.class));
        String redirect = "redirect:/logged-out?otp=true&unsubscribed=true";
        assertThat(controller.signin("removed-link", new ExtendedModelMap(), new MockHttpServletRequest(),
                new RedirectAttributesModelMap())).isEqualTo(redirect);
        assertThat(controller.resend("removed-link", new ExtendedModelMap())).isEqualTo(redirect);
        assertThat(controller.auth("removed-link", "123456", new ExtendedModelMap(),
                new RedirectAttributesModelMap(), new MockHttpServletRequest())).isEqualTo(redirect);
        verify(service, never()).getAndCheckOtpFromDatabase(any());
        verify(service, never()).checkOtp(any(), any());
    }

    private String expectedRole(boolean signature) {
        if (signature) {
            return "ROLE_OTP";
        }
        return "ROLE_OTP_VIEWER";
    }

    @AfterEach
    void clearAuthentication() {
        SecurityContextHolder.clearContext();
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void rejectsEmptyPinEvenWhenSmsIsOptional(boolean smsRequired) {
        GlobalProperties properties = new GlobalProperties();
        properties.setSmsRequired(smsRequired);
        OtpService service = mock(OtpService.class);
        UserService users = mock(UserService.class);
        when(service.getAndCheckOtpFromDatabase("link")).thenReturn(new Otp());
        when(service.checkOtp("link", "")).thenReturn(false);
        MockHttpServletRequest request = new MockHttpServletRequest();
        OtpAccessController controller = controller(properties, service, users);

        assertThat(controller.auth("link", "", new ExtendedModelMap(), new RedirectAttributesModelMap(), request))
                .isEqualTo("redirect:/otp-access/first/link");
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isInstanceOf(AnonymousAuthenticationToken.class);
        assertThat(request.getSession(false)).isNull();
        verify(service).checkOtp("link", "");
        verifyNoInteractions(users);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void authenticatesOnlyAfterPinVerificationAndRotatesSession(boolean signature) {
        GlobalProperties properties = new GlobalProperties();
        properties.setSmsRequired(false);
        OtpService service = mock(OtpService.class);
        UserService users = mock(UserService.class);
        User user = new User();
        user.setEppn("external@example.org");
        SignBook signBook = new SignBook();
        signBook.setId(42L);
        Otp otp = new Otp();
        otp.setSignature(signature);
        otp.setUrlId("link");
        otp.setUser(user);
        otp.setSignBook(signBook);
        when(service.getAndCheckOtpFromDatabase("link")).thenReturn(otp);
        when(service.checkOtp("link", "123456")).thenReturn(true);
        MockHttpServletRequest request = new MockHttpServletRequest();
        String sessionId = request.getSession().getId();

        assertThat(controller(properties, service, users).auth("link", "123456", new ExtendedModelMap(),
                new RedirectAttributesModelMap(), request)).isEqualTo("redirect:/otp/signrequests/signbook-redirect/42");
        assertThat(request.getSession().getId()).isNotEqualTo(sessionId);
        assertThat(request.getSession().getAttribute(OtpService.AUTHENTICATED_OTP_URL)).isEqualTo("link");
        assertThat(SecurityContextHolder.getContext().getAuthentication().getAuthorities())
                .extracting(authority -> authority.getAuthority()).containsExactly(expectedRole(signature));
        verify(users, never()).updateRoles(any(), any());
    }

    @Test
    void rejectsCodeDeliveryForExpiredOrMissingLink() {
        OtpService service = mock(OtpService.class);
        OtpAccessController controller = controller(new GlobalProperties(), service, mock(UserService.class));
        assertThat(controller.phone("expired", "").getStatusCode().value()).isEqualTo(400);
        verify(service).getAndCheckOtpFromDatabase("expired");
        verifyNoMoreInteractions(service);
    }

    @Test
    void emailFallbackDoesNotRequireOrLookUpPhone() {
        OtpService service = mock(OtpService.class);
        UserService users = mock(UserService.class);
        Otp otp = new Otp();
        User user = new User();
        user.setEmail("external@example.org");
        otp.setUser(user);
        when(service.getAndCheckOtpFromDatabase("link")).thenReturn(otp);
        when(service.getOtpFromDatabase("link")).thenReturn(otp);
        when(service.getPinPrefix(otp)).thenReturn("042");
        when(service.sendOtpCode("link", null)).thenReturn(true);
        ResponseEntity<?> response = controller(new GlobalProperties(), service, users).phone("link", "");
        assertThat(response.getStatusCode().value()).isEqualTo(200);
        assertThat(((org.esupportail.esupsignature.dto.ui.OtpCodeResponseDto) response.getBody()).getMessage()).contains("mail", "external@example.org");
        assertThat(((org.esupportail.esupsignature.dto.ui.OtpCodeResponseDto) response.getBody()).getPrefix()).isEqualTo("042");
        verify(service).sendOtpCode("link", null);
        verifyNoInteractions(users);
    }

    @Test
    void usesMobileAlreadyProvidedByManager() {
        OtpService service = mock(OtpService.class);
        UserService users = mock(UserService.class);
        Otp otp = new Otp();
        User user = new User();
        user.setEppn("external@example.org");
        otp.setUser(user);
        otp.setPhoneNumber("+33601010101");
        when(service.getAndCheckOtpFromDatabase("link")).thenReturn(otp);
        when(service.getOtpFromDatabase("link")).thenReturn(otp);
        when(service.getPinPrefix(otp)).thenReturn("042");
        when(service.isSmsRequired(otp)).thenReturn(true);
        when(service.sendOtpCode("link", "+33601010101")).thenReturn(true);

        ResponseEntity<?> response = controller(new GlobalProperties(), service, users).phone("link", "");
        assertThat(response.getStatusCode().value()).isEqualTo(200);
        assertThat(((org.esupportail.esupsignature.dto.ui.OtpCodeResponseDto) response.getBody()).getMessage()).contains("SMS", "+33601010101");
        verify(service).sendOtpCode("link", "+33601010101");

        ResponseEntity<?> alreadySent = controller(new GlobalProperties(), service, users).phone("link", "+33602020202");
        assertThat(alreadySent.getStatusCode().value()).isEqualTo(200);
        assertThat(((org.esupportail.esupsignature.dto.ui.OtpCodeResponseDto) alreadySent.getBody()).getMessage()).contains("SMS", "+33601010101").doesNotContain("+33602020202");
    }

    @Test
    void rejectsMissingMobileWhenSmsIsRequired() {
        OtpService service = mock(OtpService.class);
        Otp otp = new Otp();
        otp.setUser(new User());
        when(service.getAndCheckOtpFromDatabase("link")).thenReturn(otp);
        when(service.isSmsRequired(otp)).thenReturn(true);
        assertThat(controller(new GlobalProperties(), service, mock(UserService.class)).phone("link", "")
                .getStatusCode().value()).isEqualTo(400);
        verify(service, never()).sendOtpCode(any(), any());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void preservesOidcIdentityAndProviderAfterSuccessfulPinVerification(boolean signature) {
        OtpService service = mock(OtpService.class);
        oidcOtp(service).setSignature(signature);
        when(service.checkOtp("link", "123456")).thenReturn(true);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.getSession().setAttribute("securityServiceName", "franceconnect");
        storePendingOidc(request, "external@example.org");

        controller(new GlobalProperties(), service, mock(UserService.class)).auth("link", "123456",
                new ExtendedModelMap(), new RedirectAttributesModelMap(), request);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isInstanceOf(OAuth2AuthenticationToken.class);
        assertThat(SecurityContextHolder.getContext().getAuthentication().getName()).isEqualTo("oidc-subject");
        assertThat(SecurityContextHolder.getContext().getAuthentication().getAuthorities())
                .extracting(authority -> authority.getAuthority()).containsExactly(expectedRole(signature));
        assertThat(request.getSession().getAttribute("securityServiceName")).isEqualTo("franceconnect");
    }

    @Test
    void rejectsOidcIdentityThatDoesNotMatchRecipientBeforeConsumingPin() {
        OtpService service = mock(OtpService.class);
        oidcOtp(service);
        MockHttpServletRequest request = new MockHttpServletRequest();
        storePendingOidc(request, "another@example.org");
        assertThat(controller(new GlobalProperties(), service, mock(UserService.class)).auth("link", "123456",
                new ExtendedModelMap(), new RedirectAttributesModelMap(), request))
                .isEqualTo("redirect:/otp-access/error");
        verify(service, never()).checkOtp(any(), any());
    }

    @Test
    void incorrectPinAfterOidcLeavesSessionAnonymousAndDoesNotCreateUser() {
        OtpService service = mock(OtpService.class);
        UserService users = mock(UserService.class);
        oidcOtp(service);
        when(service.checkOtp("link", "000000")).thenReturn(false);
        MockHttpServletRequest request = new MockHttpServletRequest();
        storePendingOidc(request, "external@example.org");

        controller(new GlobalProperties(), service, users).auth("link", "000000", new ExtendedModelMap(),
                new RedirectAttributesModelMap(), request);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isInstanceOf(AnonymousAuthenticationToken.class);
        assertThat(request.getSession().getAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY)).isNull();
        verifyNoInteractions(users);
    }

    @Test
    void invalidPinClearsPreviouslyAuthenticatedSession() {
        OtpService service = mock(OtpService.class);
        oidcOtp(service);
        when(service.checkOtp("link", "000000")).thenReturn(false);
        MockHttpServletRequest request = new MockHttpServletRequest();
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                "previous-user", null, List.of(new SimpleGrantedAuthority("ROLE_OTP"))));
        request.getSession().setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY,
                SecurityContextHolder.getContext());

        controller(new GlobalProperties(), service, mock(UserService.class)).auth("link", "000000",
                new ExtendedModelMap(), new RedirectAttributesModelMap(), request);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isInstanceOf(AnonymousAuthenticationToken.class);
        assertThat(request.getSession().getAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY)).isNull();
    }

    @ParameterizedTest
    @CsvSource({
            "true, true, true, franceconnect", "false, true, true, franceconnect",
            "true, false, true, franceconnect", "false, false, true, franceconnect",
            "true, false, false, franceconnect", "false, false, false, franceconnect",
            "true, true, true, proconnect", "false, true, true, proconnect",
            "true, false, true, proconnect", "false, false, true, proconnect",
            "true, false, false, proconnect", "false, false, false, proconnect"
    })
    void federatedInvitationAuthenticatesWithoutPinOnlyForItsRecipient(boolean matches, boolean signature,
                                                                      boolean explicitMethods, String provider) {
        OtpService service = mock(OtpService.class);
        Otp otp = oidcOtp(service);
        otp.setUrlId("link");
        otp.setSignature(signature);
        otp.getSignBook().setStatus(SignRequestStatus.pending);
        if (explicitMethods) {
            otp.setAllowedExternalAuths(provider);
        }
        ExternalAuth externalAuth = ExternalAuth.valueOf(provider);
        SignBookService signBooks = mock(SignBookService.class);
        OidcOtpSecurityService franceConnect = mock(OidcOtpSecurityService.class);
        when(franceConnect.getCode()).thenReturn(provider);
        when(franceConnect.getExternalAuth()).thenReturn(externalAuth);
        ClientRegistrationRepository clients = mock(ClientRegistrationRepository.class);
        when(clients.findByRegistrationId(provider)).thenReturn(mock(ClientRegistration.class));
        when(signBooks.getExternalAuths(otp, List.of(franceConnect))).thenReturn(List.of(externalAuth));
        when(service.isOidcAllowed("link", externalAuth)).thenReturn(true);
        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("i18n/messages");
        messages.setDefaultEncoding("UTF-8");
        UserService users = mock(UserService.class);
        OtpAccessController controller = new OtpAccessController(new GlobalProperties(), service, signBooks,
                users, List.of(franceConnect), clients, messages);

        MockHttpServletRequest request = new MockHttpServletRequest();
        String email = "external@example.org";
        if (!matches) {
            email = "someone-else@example.org";
        }
        storePendingOidc(request, email);
        request.getSession().setAttribute(OAuthAuthenticationSuccessHandler.PENDING_OTP_PROVIDER, provider);
        String view = controller.signin("link", new ExtendedModelMap(), request, new RedirectAttributesModelMap());

        verify(service, never()).checkOtp(any(), any());
        if (matches) {
            assertThat(view).isEqualTo("redirect:/otp/signrequests/signbook-redirect/42");
            assertThat(SecurityContextHolder.getContext().getAuthentication().getAuthorities())
                    .extracting(authority -> authority.getAuthority()).containsExactly(expectedRole(signature));
            verify(users).createUser("oidc-subject", "Name", "Firstname", "external@example.org",
                    org.esupportail.esupsignature.entity.enums.UserType.external, false);
            verify(users, never()).updateRoles(any(), any());
            assertThat(request.getSession().getAttribute(OtpService.AUTHENTICATED_OTP_URL)).isEqualTo("link");
        } else {
            assertThat(view).isEqualTo("redirect:/otp-access/first/link");
            assertThat(request.getSession().getAttribute(OtpService.AUTHENTICATED_OTP_URL)).isNull();
        }
    }

    @Test
    void expiredSignatureLinkDoesNotOfferRenewalAfterSigning() {
        OtpService service = mock(OtpService.class);
        Otp otp = new Otp();
        when(service.getOtpFromDatabase("expired-link")).thenReturn(otp);
        when(service.isRenewalBlocked(otp)).thenReturn(true);

        String view = controller(new GlobalProperties(), service, mock(UserService.class))
                .signin("expired-link", new ExtendedModelMap(), new MockHttpServletRequest(), new RedirectAttributesModelMap());

        assertThat(view).isEqualTo("redirect:/otp-access/completed");
    }

    @Test
    void deletedRequestDoesNotOfferRenewal() {
        OtpService service = mock(OtpService.class);
        Otp otp = new Otp();
        SignBook signBook = new SignBook();
        signBook.setDeleted(true);
        otp.setSignBook(signBook);
        when(service.getOtpFromDatabase("deleted-link")).thenReturn(otp);
        when(service.isRenewalBlocked(otp)).thenReturn(true);
        ExtendedModelMap extendedModelMap = new ExtendedModelMap();

        String view = controller(new GlobalProperties(), service, mock(UserService.class))
                .signin("deleted-link", extendedModelMap, new MockHttpServletRequest(), new RedirectAttributesModelMap());

        assertThat(view).isEqualTo("redirect:/otp-access/completed");
        assertThat(extendedModelMap).doesNotContainKey("otp");
    }

    @Test
    void expiredUnsignedLinkStillOffersRenewal() {
        OtpService service = mock(OtpService.class);
        Otp otp = new Otp();
        when(service.getOtpFromDatabase("expired-link")).thenReturn(otp);
        ExtendedModelMap extendedModelMap = new ExtendedModelMap();

        String view = controller(new GlobalProperties(), service, mock(UserService.class))
                .signin("expired-link", extendedModelMap, new MockHttpServletRequest(), new RedirectAttributesModelMap());

        assertThat(view).isEqualTo("otp/expired");
        assertThat(extendedModelMap.get("otp")).isSameAs(otp);
    }

    private Otp oidcOtp(OtpService service) {
        Otp otp = new Otp();
        User user = new User();
        user.setEmail("external@example.org");
        otp.setUser(user);
        SignBook signBook = new SignBook();
        signBook.setId(42L);
        otp.setSignBook(signBook);
        when(service.getAndCheckOtpFromDatabase("link")).thenReturn(otp);
        return otp;
    }

    private void storePendingOidc(MockHttpServletRequest request, String email) {
        DefaultOAuth2User principal = new DefaultOAuth2User(List.of(new SimpleGrantedAuthority("OIDC_USER")),
                Map.of("sub", "oidc-subject", "email", email, "family_name", "Name", "given_name", "Firstname"), "sub");
        request.getSession().setAttribute(OAuthAuthenticationSuccessHandler.PENDING_OTP_USER, principal);
        request.getSession().setAttribute(OAuthAuthenticationSuccessHandler.PENDING_OTP_PROVIDER, "franceconnect");
        request.getSession().setAttribute(OAuthAuthenticationSuccessHandler.PENDING_OTP_URL, "link");
    }

    private OtpAccessController controller(GlobalProperties properties, OtpService service, UserService users) {
        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("i18n/messages");
        messages.setDefaultEncoding("UTF-8");
        return new OtpAccessController(properties, service, mock(SignBookService.class), users, List.of(), null, messages);
    }


    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void redirectsExpiredOrMissingOtpWithoutAuthenticatingOrGeneratingCode(boolean smsRequired) throws Exception {
        GlobalProperties globalProperties = new GlobalProperties();
        globalProperties.setSmsRequired(smsRequired);
        OtpService otpService = mock(OtpService.class);
        OtpAccessController controller = new OtpAccessController(globalProperties, otpService,
                mock(SignBookService.class), mock(UserService.class), List.of(), null, new StaticMessageSource());
        MockHttpServletRequest request = new MockHttpServletRequest();
        String urlId = "095e089c-ebed-4e34-b654-8422f03d7eb1";

        String view = controller.auth(urlId, "123456", new ExtendedModelMap(),
                new RedirectAttributesModelMap(), request);

        assertThat(view).isEqualTo("redirect:/otp-access/first/" + urlId);
        assertThat(request.getSession(false)).isNull();
        verify(otpService).hasLostAccess(urlId);
        verify(otpService).getAndCheckOtpFromDatabase(urlId);
        verifyNoMoreInteractions(otpService);
    }
}
