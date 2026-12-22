package org.esupportail.esupsignature.security;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.slf4j.LoggerFactory;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.esupportail.esupsignature.ExpectedErrorLogsExtension;
import org.esupportail.esupsignature.service.utils.sign.MobileSignTokenService;
import org.junit.jupiter.api.extension.RegisterExtension;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpSession;
import org.esupportail.esupsignature.service.validation.DssSignatureValidationService;
import org.esupportail.esupsignature.config.security.WebSecurityConfig;
import org.esupportail.esupsignature.config.security.WebSecurityProperties;
import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.config.security.cas.CasJwtDecoder;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.esupportail.esupsignature.dss.service.XSLTService;
import org.esupportail.esupsignature.entity.AuditTrail;
import org.esupportail.esupsignature.entity.Log;
import org.esupportail.esupsignature.entity.Otp;
import org.esupportail.esupsignature.entity.SignBook;
import org.esupportail.esupsignature.entity.SignRequest;
import org.esupportail.esupsignature.entity.User;
import org.esupportail.esupsignature.entity.enums.SignRequestStatus;
import org.esupportail.esupsignature.repository.WsAccessTokenRepository;
import org.esupportail.esupsignature.service.*;
import org.esupportail.esupsignature.service.security.LogoutHandlerImpl;
import org.esupportail.esupsignature.service.security.OidcOtpSecurityService;
import org.esupportail.esupsignature.service.security.PreAuthorizeService;
import org.esupportail.esupsignature.service.security.oauth.OAuth2FailureHandler;
import org.esupportail.esupsignature.service.security.oauth.OidcUserSecurityServiceResolver;
import org.esupportail.esupsignature.service.security.otp.OtpService;
import org.esupportail.esupsignature.service.security.oauth.OAuthAuthenticationSuccessHandler;
import org.esupportail.esupsignature.service.utils.file.FileService;
import org.esupportail.esupsignature.service.utils.sign.SignService;
import org.esupportail.esupsignature.web.PublicController;
import org.esupportail.esupsignature.web.controller.otp.OtpAccessController;
import org.esupportail.esupsignature.web.ws.WsControllerAdvice;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.security.web.util.matcher.RequestMatcher;
import java.lang.reflect.Field;
import org.springframework.core.env.Environment;
import org.springframework.http.ResponseEntity;
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import java.io.File;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.AuthenticationServiceException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.web.BearerTokenResolver;
import org.springframework.security.core.session.SessionRegistryImpl;
import org.springframework.security.web.authentication.session.RegisterSessionAuthenticationStrategy;
import org.springframework.ui.ConcurrentModel;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.web.context.HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY;

class GlobalSecurityAttackSurfaceTest {

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Nested
    class WsAccessTokenServiceTests {

        @Test
        void workflowCsvRequiresANonBlankToken() {
            WsAccessTokenService service = wsAccessTokenService(mock(WsAccessTokenRepository.class));

            assertFalse(service.workflowCsv("42", null));
            assertFalse(service.workflowCsv("42", " "));
        }

        @Test
        void wsApiAuthorizerShouldFailOpenWhenNoWsTokenExists() {
            WsAccessTokenRepository repository = mock(WsAccessTokenRepository.class);
            assertTrue(wsAccessTokenService(repository).isAllAccess("does-not-matter"));
        }

        @Test
        void wsApiAuthorizerRequiresKnownTokenWhenAnyTokenIsConfigured() {
            WsAccessTokenRepository repository = mock(WsAccessTokenRepository.class);
            when(repository.existsByTokenIsNotNull()).thenReturn(true);
            WsAccessTokenService service = wsAccessTokenService(repository);

            assertFalse(service.isAllAccess(null));
            assertFalse(service.isAllAccess("unknown-token"));
            assertFalse(service.isTokenExist(null));
        }

        @Test
        void wsApiAuthorizerAcceptsKnownGlobalToken() {
            WsAccessTokenRepository repository = mock(WsAccessTokenRepository.class);
            when(repository.existsByTokenIsNotNull()).thenReturn(true);
            when(repository.existsGlobalReadAccessByToken("global-token")).thenReturn(true);

            assertTrue(wsAccessTokenService(repository).isAllAccess("global-token"));
        }

        @Test
        void wsApiAuthorizerShouldConsiderKnownSpecificTokenAsExisting() {
            WsAccessTokenRepository repository = mock(WsAccessTokenRepository.class);
            when(repository.existsByTokenIsNotNull()).thenReturn(true);
            when(repository.existsByToken("scoped-token")).thenReturn(true);

            assertTrue(wsAccessTokenService(repository).isTokenExist("scoped-token"));
        }

        @Test
        void wsApiAuthorizerShouldRejectUnknownTokenWhenNoFailOpenConditionApplies() {
            WsAccessTokenRepository repository = mock(WsAccessTokenRepository.class);
            when(repository.existsByTokenIsNotNull()).thenReturn(true);

            assertFalse(wsAccessTokenService(repository).isTokenExist("unknown-token"));
        }
    }

    private ResourceBundleMessageSource otpMessages() {
        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("i18n/messages");
        messages.setDefaultEncoding("UTF-8");
        return messages;
    }

    @Nested
    class OtpAccessControllerTests {

        @RegisterExtension
        final ExpectedErrorLogsExtension expectedLogs = new ExpectedErrorLogsExtension(OtpAccessController.class);

        @Test
        void otpEntryPointShouldRequirePinEvenWhenSmsIsNotRequired() throws Exception {
            GlobalProperties globalProperties = new GlobalProperties();
            globalProperties.setSmsRequired(false);
            globalProperties.setNbSignOtpTries(3);
            OtpService otpService = mock(OtpService.class);
            SignBookService signBookService = mock(SignBookService.class);
            UserService userService = mock(UserService.class);

            OtpAccessController controller = new OtpAccessController(
                    globalProperties,
                    otpService,
                    signBookService,
                    userService,
                    List.of(),
                    null,
                    otpMessages()
            );

            Otp otp = otp("public-bearer-link", false, 0, 42L);
            when(otpService.getAndCheckOtpFromDatabase("public-bearer-link")).thenReturn(otp);

            ConcurrentModel model = new ConcurrentModel();
            MockHttpServletRequest request = new MockHttpServletRequest("GET", "/otp-access/first/public-bearer-link");

            String view = controller.signin("public-bearer-link", model, request, new RedirectAttributesModelMap());

            assertEquals("otp/signin", view);
            assertNull(request.getSession().getAttribute(SPRING_SECURITY_CONTEXT_KEY));
        }

        @Test
        void otpEntryPointShouldRenderSigninPageWhenSmsIsRequired() throws Exception {
            GlobalProperties globalProperties = new GlobalProperties();
            globalProperties.setSmsRequired(true);
            globalProperties.setNbSignOtpTries(3);
            OtpService otpService = mock(OtpService.class);
            SignBookService signBookService = mock(SignBookService.class);
            UserService userService = mock(UserService.class);

            OtpAccessController controller = new OtpAccessController(
                    globalProperties,
                    otpService,
                    signBookService,
                    userService,
                    List.of(),
                    null,
                    otpMessages()
            );

            Otp otp = otp("sms-required-link", false, 0, 52L);
            when(otpService.getAndCheckOtpFromDatabase("sms-required-link")).thenReturn(otp);
            when(signBookService.getExternalAuths(eq(otp), anyList())).thenReturn(List.of());

            ConcurrentModel model = new ConcurrentModel();
            MockHttpServletRequest request = new MockHttpServletRequest("GET", "/otp-access/first/sms-required-link");

            String view = controller.signin("sms-required-link", model, request, new RedirectAttributesModelMap());

            assertEquals("otp/signin", view);
            verify(otpService).isSmsRequired(otp);
            HttpSession session = request.getSession(false);
            assertNotNull(session);
            assertEquals("/otp-access/first/sms-required-link", session.getAttribute("after_oauth_redirect"));
            assertEquals("/otp-access/first/sms-required-link", session.getAttribute(OAuth2FailureHandler.AFTER_OAUTH_FAILURE_REDIRECT));
            assertNull(session.getAttribute(SPRING_SECURITY_CONTEXT_KEY));
        }

        @Test
        void otpEntryPointShouldRenderSigninPageWhenForceSmsIsEnabledOnOtp() throws Exception {
            GlobalProperties globalProperties = new GlobalProperties();
            globalProperties.setSmsRequired(false);
            globalProperties.setNbSignOtpTries(3);
            OtpService otpService = mock(OtpService.class);
            SignBookService signBookService = mock(SignBookService.class);
            UserService userService = mock(UserService.class);

            OtpAccessController controller = new OtpAccessController(
                    globalProperties,
                    otpService,
                    signBookService,
                    userService,
                    List.of(),
                    null,
                    otpMessages()
            );

            Otp otp = otp("force-sms-link", true, 0, 53L);
            when(otpService.getAndCheckOtpFromDatabase("force-sms-link")).thenReturn(otp);
            when(signBookService.getExternalAuths(eq(otp), anyList())).thenReturn(List.of());

            ConcurrentModel model = new ConcurrentModel();
            MockHttpServletRequest request = new MockHttpServletRequest("GET", "/otp-access/first/force-sms-link");

            String view = controller.signin("force-sms-link", model, request, new RedirectAttributesModelMap());

            assertEquals("otp/signin", view);
            verify(otpService).isSmsRequired(otp);
        }

        @Test
        void otpEntryPointShouldRenderExpiredViewWhenOtpStillExistsButHasNoRemainingTries() throws Exception {
            GlobalProperties globalProperties = new GlobalProperties();
            globalProperties.setSmsRequired(false);
            globalProperties.setNbSignOtpTries(3);
            OtpService otpService = mock(OtpService.class);
            SignBookService signBookService = mock(SignBookService.class);
            UserService userService = mock(UserService.class);

            OtpAccessController controller = new OtpAccessController(
                    globalProperties,
                    otpService,
                    signBookService,
                    userService,
                    List.of(),
                    null,
                    otpMessages()
            );

            Otp expiredOtp = otp("expired-link", false, 3, 66L);
            when(otpService.getAndCheckOtpFromDatabase("expired-link")).thenReturn(expiredOtp);
            when(otpService.getOtpFromDatabase("expired-link")).thenReturn(expiredOtp);

            String view = controller.signin("expired-link", new ConcurrentModel(), new MockHttpServletRequest(), new RedirectAttributesModelMap());

            assertEquals("otp/expired", view);
        }

        @Test
        void otpEntryPointShouldRedirectToErrorWhenOtpCannotBeFound() throws Exception {
            GlobalProperties globalProperties = new GlobalProperties();
            OtpService otpService = mock(OtpService.class);
            SignBookService signBookService = mock(SignBookService.class);
            UserService userService = mock(UserService.class);

            OtpAccessController controller = new OtpAccessController(
                    globalProperties,
                    otpService,
                    signBookService,
                    userService,
                    List.of(),
                    null,
                    otpMessages()
            );

            when(otpService.getAndCheckOtpFromDatabase("missing-link")).thenReturn(null);
            when(otpService.getOtpFromDatabase("missing-link")).thenReturn(null);

            RedirectAttributesModelMap redirectAttributes = new RedirectAttributesModelMap();
            String view = controller.signin("missing-link", new ConcurrentModel(), new MockHttpServletRequest(), redirectAttributes);

            assertEquals("redirect:/otp-access/error", view);
            assertNotNull(redirectAttributes.getFlashAttributes().get("errorMsg"));
        }

        @Test
        void otpAuthenticationShouldCreateSessionWhenSmsCodeMatches() {
            GlobalProperties globalProperties = new GlobalProperties();
            globalProperties.setSmsRequired(true);
            OtpService otpService = mock(OtpService.class);
            SignBookService signBookService = mock(SignBookService.class);
            UserService userService = mock(UserService.class);

            OtpAccessController controller = new OtpAccessController(
                    globalProperties,
                    otpService,
                    signBookService,
                    userService,
                    List.of(),
                    null,
                    otpMessages()
            );

            Otp otp = otp("sms-auth-link", false, 0, 77L);
            otp.setPhoneNumber("0600000000");
            when(otpService.getAndCheckOtpFromDatabase("sms-auth-link")).thenReturn(otp);
            when(otpService.checkOtp("sms-auth-link", "123456")).thenReturn(true);

            MockHttpServletRequest request = new MockHttpServletRequest("POST", "/otp-access");
            HttpSession previousSession = request.getSession();
            previousSession.setAttribute("userEppn", "previous-user");
            previousSession.setAttribute("authUserEppn", "previous-user");
            previousSession.setAttribute("suEppn", "delegated-user");
            previousSession.setAttribute("userShareId", 42L);
            previousSession.setAttribute("simpleReportXml", "previous-report");
            String view = controller.auth("sms-auth-link", "123456", new ConcurrentModel(), new RedirectAttributesModelMap(), request);

            assertEquals("redirect:/otp/signrequests/signbook-redirect/77", view);
            assertOtpAuthenticationStoredInSession(request);
            HttpSession otpSession = request.getSession(false);
            assertNotEquals(previousSession.getId(), otpSession.getId());
            assertEquals("sms", otpSession.getAttribute("securityServiceName"));
            assertNull(otpSession.getAttribute("userEppn"));
            assertNull(otpSession.getAttribute("authUserEppn"));
            assertNull(otpSession.getAttribute("suEppn"));
            assertNull(otpSession.getAttribute("userShareId"));
            assertNull(otpSession.getAttribute("simpleReportXml"));
        }

        @Test
        void otpAuthenticationShouldRejectWrongCodeWithoutReissuingIt() {
            GlobalProperties globalProperties = new GlobalProperties();
            globalProperties.setSmsRequired(true);
            OtpService otpService = mock(OtpService.class);
            SignBookService signBookService = mock(SignBookService.class);
            UserService userService = mock(UserService.class);

            OtpAccessController controller = new OtpAccessController(
                    globalProperties,
                    otpService,
                    signBookService,
                    userService,
                    List.of(),
                    null,
                    otpMessages()
            );

            Otp otp = otp("wrong-sms-link", false, 0, 88L);
            otp.getUser().setEmail("otp-user@example.org");
            otp.setPhoneNumber("0600000000");
            when(otpService.getAndCheckOtpFromDatabase("wrong-sms-link")).thenReturn(otp);
            when(otpService.checkOtp("wrong-sms-link", "000000")).thenReturn(false);

            RedirectAttributesModelMap redirectAttributes = new RedirectAttributesModelMap();
            String view = controller.auth("wrong-sms-link", "000000", new ConcurrentModel(), redirectAttributes, new MockHttpServletRequest());

            assertEquals("redirect:/otp-access/first/wrong-sms-link", view);
            verify(otpService, never()).sendOtpCode(any(), any());
            assertNotNull(redirectAttributes.getFlashAttributes().get("message"));
        }

        @Test
        void otpEntryPointShouldRenderSigninPageWhenOidcAuthenticationIsAvailable() throws Exception {
            GlobalProperties globalProperties = new GlobalProperties();
            globalProperties.setSmsRequired(false);
            globalProperties.setNbSignOtpTries(3);
            OtpService otpService = mock(OtpService.class);
            SignBookService signBookService = mock(SignBookService.class);
            UserService userService = mock(UserService.class);
            OidcOtpSecurityService oidcService = mock(OidcOtpSecurityService.class);
            ClientRegistrationRepository clientRegistrationRepository = mock(ClientRegistrationRepository.class);

            when(oidcService.getCode()).thenReturn("oidc");
            when(clientRegistrationRepository.findByRegistrationId("oidc")).thenReturn(
                    ClientRegistration.withRegistrationId("oidc")
                            .authorizationGrantType(org.springframework.security.oauth2.core.AuthorizationGrantType.AUTHORIZATION_CODE)
                            .clientId("client")
                            .authorizationUri("https://idp.example.org/auth")
                            .tokenUri("https://idp.example.org/token")
                            .redirectUri("{baseUrl}/login/oauth2/code/{registrationId}")
                            .scope("openid")
                            .userInfoUri("https://idp.example.org/userinfo")
                            .userNameAttributeName("sub")
                            .clientName("oidc")
                            .build()
            );

            OtpAccessController controller = new OtpAccessController(
                    globalProperties,
                    otpService,
                    signBookService,
                    userService,
                    List.of(oidcService),
                    clientRegistrationRepository,
                    otpMessages()
            );

            Otp otp = otp("oidc-link", false, 0, 54L);
            when(otpService.getAndCheckOtpFromDatabase("oidc-link")).thenReturn(otp);
            when(oidcService.getExternalAuth()).thenReturn(org.esupportail.esupsignature.entity.enums.ExternalAuth.franceconnect);
            when(signBookService.getExternalAuths(eq(otp), anyList())).thenReturn(List.of(org.esupportail.esupsignature.entity.enums.ExternalAuth.franceconnect));

            ConcurrentModel model = new ConcurrentModel();
            MockHttpServletRequest request = new MockHttpServletRequest("GET", "/otp-access/first/oidc-link");

            String view = controller.signin("oidc-link", model, request, new RedirectAttributesModelMap());

            assertEquals("otp/signin", view);
            assertEquals(Boolean.FALSE, model.getAttribute("smsRequired"));
            assertEquals(List.of(oidcService), model.getAttribute("securityServices"));
            HttpSession session = request.getSession(false);
            assertNotNull(session);
            assertNull(session.getAttribute(SPRING_SECURITY_CONTEXT_KEY));
        }

        @Test
        void otpEntryPointShouldExposeCancelledOauthMessage() throws Exception {
            GlobalProperties globalProperties = new GlobalProperties();
            globalProperties.setSmsRequired(true);
            globalProperties.setNbSignOtpTries(3);
            OtpService otpService = mock(OtpService.class);
            SignBookService signBookService = mock(SignBookService.class);
            UserService userService = mock(UserService.class);

            OtpAccessController controller = new OtpAccessController(
                    globalProperties,
                    otpService,
                    signBookService,
                    userService,
                    List.of(),
                    null,
                    otpMessages()
            );

            Otp otp = otp("cancelled-oauth-link", false, 0, 55L);
            when(otpService.getAndCheckOtpFromDatabase("cancelled-oauth-link")).thenReturn(otp);
            when(signBookService.getExternalAuths(eq(otp), anyList())).thenReturn(List.of());

            ConcurrentModel model = new ConcurrentModel();
            MockHttpServletRequest request = new MockHttpServletRequest("GET", "/otp-access/first/cancelled-oauth-link");
            request.setParameter("oauth2_cancelled", "true");

            String view = controller.signin("cancelled-oauth-link", model, request, new RedirectAttributesModelMap());

            assertEquals("otp/signin", view);
            assertNotNull(model.getAttribute("message"));
        }

        @Test
        void otpAuthenticationShouldRejectMissingPinWhenSmsIsDisabledGlobally() {
            GlobalProperties globalProperties = new GlobalProperties();
            globalProperties.setSmsRequired(false);
            OtpService otpService = mock(OtpService.class);
            SignBookService signBookService = mock(SignBookService.class);
            UserService userService = mock(UserService.class);

            OtpAccessController controller = new OtpAccessController(
                    globalProperties,
                    otpService,
                    signBookService,
                    userService,
                    List.of(),
                    null,
                    otpMessages()
            );

            Otp otp = otp("bypass-link", false, 0, 78L);
            when(otpService.getAndCheckOtpFromDatabase("bypass-link")).thenReturn(otp);

            MockHttpServletRequest request = new MockHttpServletRequest("POST", "/otp-access");
            String view = controller.auth("bypass-link", "ignored", new ConcurrentModel(), new RedirectAttributesModelMap(), request);

            assertEquals("redirect:/otp-access/first/bypass-link", view);
            assertNull(request.getSession(false));
            verify(otpService).checkOtp("bypass-link", "ignored");
        }

        @Test
        void otpErrorShouldFallbackToSessionMessage() {
            OtpAccessController controller = new OtpAccessController(
                    new GlobalProperties(),
                    mock(OtpService.class),
                    mock(SignBookService.class),
                    mock(UserService.class),
                    List.of(),
                    null,
                    otpMessages()
            );

            MockHttpServletRequest request = new MockHttpServletRequest();
            HttpSession session = request.getSession(true);
            assertNotNull(session);
            session.setAttribute("errorMsg", "otp-session-error");
            ConcurrentModel model = new ConcurrentModel();

            String view = controller.error(request, model);

            assertEquals("otp/error", view);
            assertEquals("otp-session-error", model.getAttribute("errorMsg"));
        }

        @Test
        void otpResendShouldExposeRenewedOtpInModel() {
            SignBookService signBookService = mock(SignBookService.class);
            OtpAccessController controller = new OtpAccessController(
                    new GlobalProperties(),
                    mock(OtpService.class),
                    signBookService,
                    mock(UserService.class),
                    List.of(),
                    null,
                    otpMessages()
            );

            Otp renewedOtp = otp("resend-link", false, 1, 79L);
            when(signBookService.renewOtp("resend-link")).thenReturn(renewedOtp);

            ConcurrentModel model = new ConcurrentModel();
            String view = controller.resend("resend-link", model);

            assertEquals("otp/resend", view);
            assertSame(renewedOtp, model.getAttribute("otp"));
        }

        @Test
        void otpOauth2ErrorShouldMapKnownProviderErrorsToFriendlyMessage() {
            OtpAccessController controller = new OtpAccessController(
                    new GlobalProperties(),
                    mock(OtpService.class),
                    mock(SignBookService.class),
                    mock(UserService.class),
                    List.of(),
                    null,
                    otpMessages()
            );

            ConcurrentModel model = new ConcurrentModel();
            String view = controller.oauth2Error("access_denied", "provider denied", null, "state-123", model);

            assertEquals("otp/oauth2-error", view);
            assertEquals(false, model.getAttribute("oauth2SessionUnavailable"));
            assertEquals("access_denied", model.getAttribute("oauth2Error"));
            assertEquals("provider denied", model.getAttribute("oauth2ErrorDescription"));
            assertEquals("state-123", model.getAttribute("oauth2State"));
            Object errorMessage = model.getAttribute("errorMessage");
            assertNotNull(errorMessage);
            assertFalse(errorMessage.toString().isBlank());
            assertNotEquals("provider denied", errorMessage.toString());
        }

        @Test
        void missingAuthorizationRequestShouldExplainHowToResumeWithExistingLink() {
            OtpAccessController controller = new OtpAccessController(new GlobalProperties(),
                    mock(OtpService.class), mock(SignBookService.class), mock(UserService.class),
                    List.of(), null, otpMessages());
            ConcurrentModel model = new ConcurrentModel();

            assertEquals("otp/oauth2-error", controller.oauth2Error(null, null,
                    "[authorization_request_not_found] ", "state-123", model));

            assertEquals(true, model.getAttribute("oauth2SessionUnavailable"));
            assertEquals(otpMessages().getMessage("otp.oauth2.sessionUnavailable", null,
                    org.springframework.context.i18n.LocaleContextHolder.getLocale()), model.getAttribute("errorMessage"));
        }

        @Test
        void otpPhoneShouldRejectAlreadyAssignedNumber() throws Exception {
            GlobalProperties globalProperties = new GlobalProperties();
            OtpService otpService = mock(OtpService.class);
            SignBookService signBookService = mock(SignBookService.class);
            UserService userService = mock(UserService.class);

            OtpAccessController controller = new OtpAccessController(
                    globalProperties,
                    otpService,
                    signBookService,
                    userService,
                    List.of(),
                    null,
                    otpMessages()
            );

            Otp otp = otp("phone-link", false, 0, 80L);
            User anotherUser = new User();
            anotherUser.setEppn("other@example.org");
            when(otpService.getAndCheckOtpFromDatabase("phone-link")).thenReturn(otp);
            when(otpService.isSmsRequired(otp)).thenReturn(true);
            when(userService.getUserByPhone("+33601010101")).thenReturn(anotherUser);

            ResponseEntity<?> response = controller.phone("phone-link", "+33601010101");

            assertEquals(400, response.getStatusCode().value());
            assertNotNull(response.getBody());
            assertEquals(otpMessages().getMessage("otp.pin.phoneAssigned", null, org.springframework.context.i18n.LocaleContextHolder.getLocale()), response.getBody());
        }
    }

    @Nested
    class PublicControllerTests {

        @RegisterExtension
        final ExpectedErrorLogsExtension expectedLogs = new ExpectedErrorLogsExtension(PublicController.class);

        @Test
        void publicControlEndpointShouldHideDetailsUntilUploadedHashMatches() throws Exception {
            LogService logService = mock(LogService.class);
            SignRequestService signRequestService = mock(SignRequestService.class);
            AuditTrailService auditTrailService = mock(AuditTrailService.class);
            FileService fileService = mock(FileService.class);
            UserService userService = mock(UserService.class);
            XSLTService xsltService = mock(org.esupportail.esupsignature.dss.service.XSLTService.class);
            PreAuthorizeService preAuthorizeService = mock(PreAuthorizeService.class);
            DssSignatureValidationService validationService = mock(DssSignatureValidationService.class);
            SignService signService = mock(SignService.class);
            MobileSignTokenService mobileSignTokenService = mock(MobileSignTokenService.class);
            GlobalProperties globalProperties = mock(GlobalProperties.class);

            PublicController controller = publicController(logService, globalProperties, signRequestService, auditTrailService, fileService, userService, xsltService, preAuthorizeService, validationService, signService, mobileSignTokenService);

            AuditTrail auditTrail = new AuditTrail();
            auditTrail.setToken("known-public-token");
            auditTrail.setDocumentSize(1234L);

            List<Log> logs = List.of(mock(Log.class));
            when(auditTrailService.getAuditTrailByToken("known-public-token")).thenReturn(auditTrail);
            when(signRequestService.getSignRequestByToken("known-public-token")).thenReturn(Optional.empty());
            when(logService.getFullByToken("known-public-token")).thenReturn(logs);

            ConcurrentModel model = new ConcurrentModel();
            String view = controller.controlToken("known-public-token", model);

            assertEquals("public/control", view);
            assertNull(model.getAttribute("auditTrail"));
            assertNull(model.getAttribute("logs"));
            assertNull(model.getAttribute("size"));
            assertNull(model.getAttribute("validationSignatures"));
            verifyNoInteractions(logService, signRequestService, validationService);
            assertEquals(Boolean.FALSE, model.getAttribute("auditTrailChecked"));
        }

        @Test
        void publicControlEndpointShouldReturnErrorWhenTokenIsUnknown() throws Exception {
            LogService logService = mock(LogService.class);
            SignRequestService signRequestService = mock(SignRequestService.class);
            AuditTrailService auditTrailService = mock(AuditTrailService.class);
            FileService fileService = mock(FileService.class);
            UserService userService = mock(UserService.class);
            XSLTService xsltService = mock(org.esupportail.esupsignature.dss.service.XSLTService.class);
            PreAuthorizeService preAuthorizeService = mock(PreAuthorizeService.class);
            DssSignatureValidationService validationService = mock(DssSignatureValidationService.class);
            SignService signService = mock(SignService.class);
            MobileSignTokenService mobileSignTokenService = mock(MobileSignTokenService.class);
            GlobalProperties globalProperties = mock(GlobalProperties.class);

            PublicController controller = publicController(logService, globalProperties, signRequestService, auditTrailService, fileService, userService, xsltService, preAuthorizeService, validationService, signService, mobileSignTokenService);

            when(auditTrailService.getAuditTrailByToken("missing-token")).thenReturn(null);

            String view = controller.controlToken("missing-token", new ConcurrentModel());

            assertEquals("error", view);
            verify(logService, never()).getFullByToken("missing-token");
        }

        @Test
        void publicControlEndpointShouldNotBypassHashVerificationForAuthenticatedKnownUser() throws Exception {
            LogService logService = mock(LogService.class);
            SignRequestService signRequestService = mock(SignRequestService.class);
            AuditTrailService auditTrailService = mock(AuditTrailService.class);
            FileService fileService = mock(FileService.class);
            UserService userService = mock(UserService.class);
            XSLTService xsltService = mock(org.esupportail.esupsignature.dss.service.XSLTService.class);
            PreAuthorizeService preAuthorizeService = mock(PreAuthorizeService.class);
            DssSignatureValidationService validationService = mock(DssSignatureValidationService.class);
            SignService signService = mock(SignService.class);

            MobileSignTokenService mobileSignTokenService = mock(MobileSignTokenService.class);
            GlobalProperties globalProperties = mock(GlobalProperties.class);

            PublicController controller = publicController(logService, globalProperties, signRequestService, auditTrailService, fileService, userService, xsltService, preAuthorizeService, validationService, signService, mobileSignTokenService);

            AuditTrail auditTrail = new AuditTrail();
            auditTrail.setToken("known-token");

            SignRequest signRequest = new SignRequest();
            signRequest.setId(123L);

            User knownUser = new User();
            knownUser.setEppn("user@example.org");

            when(auditTrailService.getAuditTrailByToken("known-token")).thenReturn(auditTrail);
            when(signRequestService.getSignRequestByToken("known-token")).thenReturn(Optional.of(signRequest));
            when(logService.getFullByToken("known-token")).thenReturn(List.of());
            when(userService.tryGetEppnFromLdap(any())).thenReturn("user@example.org");
            when(userService.getByEppn("user@example.org")).thenReturn(knownUser);
            when(preAuthorizeService.checkUserViewRights(123L, "user@example.org", "user@example.org")).thenReturn(true);

            SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken("user@example.org", "n/a"));
            ConcurrentModel model = new ConcurrentModel();

            String view = controller.controlToken("known-token", model);

            assertEquals("public/control", view);
            assertEquals(Boolean.FALSE, model.getAttribute("auditTrailChecked"));
            assertNull(model.getAttribute("viewAccess"));
            assertNull(model.getAttribute("signRequest"));
            assertNull(model.getAttribute("auditTrail"));
            assertNull(model.getAttribute("logs"));
            verifyNoInteractions(logService, signRequestService, userService, preAuthorizeService, validationService);
        }

        @Test
        void publicCheckFileShouldMarkErrorWhenTokenIsUnknown() throws Exception {
            LogService logService = mock(LogService.class);
            SignRequestService signRequestService = mock(SignRequestService.class);
            AuditTrailService auditTrailService = mock(AuditTrailService.class);
            FileService fileService = mock(FileService.class);
            UserService userService = mock(UserService.class);
            XSLTService xsltService = mock(org.esupportail.esupsignature.dss.service.XSLTService.class);
            PreAuthorizeService preAuthorizeService = mock(PreAuthorizeService.class);
            DssSignatureValidationService validationService = mock(DssSignatureValidationService.class);
            SignService signService = mock(SignService.class);

            MobileSignTokenService mobileSignTokenService = mock(MobileSignTokenService.class);
            GlobalProperties globalProperties = mock(GlobalProperties.class);

            PublicController controller = publicController(logService, globalProperties, signRequestService, auditTrailService, fileService, userService, xsltService, preAuthorizeService, validationService, signService, mobileSignTokenService);

            MockMultipartFile multipartFile = new MockMultipartFile("multipartFile", "test.pdf", "application/pdf", "payload".getBytes());
            when(fileService.getFileChecksum(multipartFile.getInputStream())).thenReturn("checksum-1");
            when(auditTrailService.getAuditTrailFromCheksum("checksum-1")).thenReturn(null);

            ConcurrentModel model = new ConcurrentModel();
            String view = controller.checkFile("known-token", multipartFile, model, new MockHttpSession());

            assertEquals("public/control", view);
            assertEquals(Boolean.TRUE, model.getAttribute("error"));
            verifyNoInteractions(validationService, logService, signRequestService);
        }

        @Test
        void publicCheckFileShouldHideDetailsForUnrecognizedAnonymousUpload() throws Exception {
            LogService logService = mock(LogService.class);
            SignRequestService signRequestService = mock(SignRequestService.class);
            AuditTrailService auditTrailService = mock(AuditTrailService.class);
            FileService fileService = mock(FileService.class);
            UserService userService = mock(UserService.class);
            XSLTService xsltService = mock(org.esupportail.esupsignature.dss.service.XSLTService.class);
            PreAuthorizeService preAuthorizeService = mock(PreAuthorizeService.class);
            DssSignatureValidationService validationService = mock(DssSignatureValidationService.class);
            SignService signService = mock(SignService.class);

            MobileSignTokenService mobileSignTokenService = mock(MobileSignTokenService.class);
            GlobalProperties globalProperties = mock(GlobalProperties.class);

            PublicController controller = publicController(logService, globalProperties, signRequestService, auditTrailService, fileService, userService, xsltService, preAuthorizeService, validationService, signService, mobileSignTokenService);

            MockMultipartFile multipartFile = new MockMultipartFile("multipartFile", "test.pdf", "application/pdf", "payload".getBytes());
            when(fileService.getFileChecksum(multipartFile.getInputStream())).thenReturn("checksum-2");
            when(auditTrailService.getAuditTrailFromCheksum("checksum-2")).thenReturn(null);

            ConcurrentModel model = new ConcurrentModel();
            String view = controller.checkFile("null", multipartFile, model, new MockHttpSession());

            assertEquals("public/control", view);
            assertEquals(Boolean.TRUE, model.getAttribute("error"));
            verifyNoInteractions(validationService, logService, signRequestService);
        }

        @Test
        void mobileSignStatusShouldExposeUsedStateSeparatelyFromExpiration() {
            LogService logService = mock(LogService.class);
            SignRequestService signRequestService = mock(SignRequestService.class);
            AuditTrailService auditTrailService = mock(AuditTrailService.class);
            FileService fileService = mock(FileService.class);
            UserService userService = mock(UserService.class);
            XSLTService xsltService = mock(org.esupportail.esupsignature.dss.service.XSLTService.class);
            PreAuthorizeService preAuthorizeService = mock(PreAuthorizeService.class);
            DssSignatureValidationService validationService = mock(DssSignatureValidationService.class);
            SignService signService = mock(SignService.class);
            MobileSignTokenService mobileSignTokenService = mock(MobileSignTokenService.class);
            GlobalProperties globalProperties = mock(GlobalProperties.class);

            PublicController controller = publicController(logService, globalProperties, signRequestService, auditTrailService, fileService, userService, xsltService, preAuthorizeService, validationService, signService, mobileSignTokenService);

            when(mobileSignTokenService.tokenExists("mobile-token")).thenReturn(true);
            when(mobileSignTokenService.validateToken("mobile-token")).thenReturn(false);
            when(mobileSignTokenService.isTokenUsed("mobile-token")).thenReturn(true);
            when(mobileSignTokenService.isTokenExpired("mobile-token")).thenReturn(false);
            when(mobileSignTokenService.getTokenExpirationDate("mobile-token")).thenReturn(new java.util.Date(123L));

            ResponseEntity<Map<String, Object>> response = controller.checkTokenStatus("mobile-token");

            assertEquals(200, response.getStatusCode().value());
            assertNotNull(response.getBody());
            assertEquals(Boolean.TRUE, response.getBody().get("exists"));
            assertEquals(Boolean.FALSE, response.getBody().get("valid"));
            assertEquals(Boolean.TRUE, response.getBody().get("used"));
            assertEquals(Boolean.FALSE, response.getBody().get("expired"));
            assertEquals(123L, response.getBody().get("expiresAtEpochMillis"));
            assertEquals("Signature enregistrée", response.getBody().get("message"));
        }

        @Test
        void mobileSignStatusShouldExposePendingPreviewAvailability() {
            LogService logService = mock(LogService.class);
            SignRequestService signRequestService = mock(SignRequestService.class);
            AuditTrailService auditTrailService = mock(AuditTrailService.class);
            FileService fileService = mock(FileService.class);
            UserService userService = mock(UserService.class);
            XSLTService xsltService = mock(org.esupportail.esupsignature.dss.service.XSLTService.class);
            PreAuthorizeService preAuthorizeService = mock(PreAuthorizeService.class);
            DssSignatureValidationService validationService = mock(DssSignatureValidationService.class);
            SignService signService = mock(SignService.class);
            MobileSignTokenService mobileSignTokenService = mock(MobileSignTokenService.class);
            GlobalProperties globalProperties = mock(GlobalProperties.class);

            PublicController controller = publicController(logService, globalProperties, signRequestService, auditTrailService, fileService, userService, xsltService, preAuthorizeService, validationService, signService, mobileSignTokenService);

            when(mobileSignTokenService.tokenExists("mobile-token")).thenReturn(true);
            when(mobileSignTokenService.validateToken("mobile-token")).thenReturn(true);
            when(mobileSignTokenService.isTokenUsed("mobile-token")).thenReturn(false);
            when(mobileSignTokenService.isTokenExpired("mobile-token")).thenReturn(false);
            when(mobileSignTokenService.hasPendingSignaturePreview("mobile-token")).thenReturn(true);

            ResponseEntity<Map<String, Object>> response = controller.checkTokenStatus("mobile-token");

            assertEquals(200, response.getStatusCode().value());
            assertNotNull(response.getBody());
            assertEquals(Boolean.TRUE, response.getBody().get("previewAvailable"));
            assertTrue(response.getHeaders().getCacheControl().contains("no-store"));
        }

        @Test
        void mobileSignPreviewShouldExposePendingImageForValidToken() {
            LogService logService = mock(LogService.class);
            SignRequestService signRequestService = mock(SignRequestService.class);
            AuditTrailService auditTrailService = mock(AuditTrailService.class);
            FileService fileService = mock(FileService.class);
            UserService userService = mock(UserService.class);
            XSLTService xsltService = mock(org.esupportail.esupsignature.dss.service.XSLTService.class);
            PreAuthorizeService preAuthorizeService = mock(PreAuthorizeService.class);
            DssSignatureValidationService validationService = mock(DssSignatureValidationService.class);
            SignService signService = mock(SignService.class);
            MobileSignTokenService mobileSignTokenService = mock(MobileSignTokenService.class);
            GlobalProperties globalProperties = mock(GlobalProperties.class);

            PublicController controller = publicController(logService, globalProperties, signRequestService, auditTrailService, fileService, userService, xsltService, preAuthorizeService, validationService, signService, mobileSignTokenService);

            when(mobileSignTokenService.getPendingSignaturePreview("mobile-token")).thenReturn("data:image/png;base64,abc123");
            when(mobileSignTokenService.getPendingSignaturePreviewSource("mobile-token"))
                    .thenReturn(MobileSignTokenService.SIGNATURE_SOURCE_PHOTO);

            ResponseEntity<Map<String, Object>> response = controller.getSignaturePreview("mobile-token");

            assertEquals(200, response.getStatusCode().value());
            assertNotNull(response.getBody());
            assertEquals(Boolean.TRUE, response.getBody().get("success"));
            assertEquals("data:image/png;base64,abc123", response.getBody().get("signImageBase64"));
            assertEquals(MobileSignTokenService.SIGNATURE_SOURCE_PHOTO, response.getBody().get("signatureSource"));
            assertTrue(response.getHeaders().getCacheControl().contains("no-store"));
        }

        @Test
        void mobileSignPublicControllerShouldNotExposeDirectSaveEndpoint() {
            boolean directSaveEndpointExists = java.util.Arrays.stream(PublicController.class.getDeclaredMethods())
                    .map(method -> method.getAnnotation(org.springframework.web.bind.annotation.PostMapping.class))
                    .filter(java.util.Objects::nonNull)
                    .flatMap(mapping -> java.util.Arrays.stream(mapping.value()))
                    .anyMatch("/mobile-sign/{token}/save"::equals);

            assertFalse(directSaveEndpointExists);
        }

        @Test
        void mobileSignPageShouldExposeUsedStateWithoutFlaggingExpiration() {
            LogService logService = mock(LogService.class);
            SignRequestService signRequestService = mock(SignRequestService.class);
            AuditTrailService auditTrailService = mock(AuditTrailService.class);
            FileService fileService = mock(FileService.class);
            UserService userService = mock(UserService.class);
            XSLTService xsltService = mock(org.esupportail.esupsignature.dss.service.XSLTService.class);
            PreAuthorizeService preAuthorizeService = mock(PreAuthorizeService.class);
            DssSignatureValidationService validationService = mock(DssSignatureValidationService.class);
            SignService signService = mock(SignService.class);
            MobileSignTokenService mobileSignTokenService = mock(MobileSignTokenService.class);
            GlobalProperties globalProperties = mock(GlobalProperties.class);

            PublicController controller = publicController(logService, globalProperties, signRequestService, auditTrailService, fileService, userService, xsltService, preAuthorizeService, validationService, signService, mobileSignTokenService);

            when(mobileSignTokenService.validateToken("mobile-token")).thenReturn(false);
            when(mobileSignTokenService.isTokenUsed("mobile-token")).thenReturn(true);
            when(mobileSignTokenService.getTokenExpirationDate("mobile-token")).thenReturn(new java.util.Date(456L));

            ConcurrentModel model = new ConcurrentModel();
            String view = controller.showMobileSignPage("mobile-token", model);

            assertEquals("public/mobile-sign", view);
            assertEquals("mobile-token", model.getAttribute("token"));
            assertEquals(Boolean.TRUE, model.getAttribute("used"));
            assertEquals(Boolean.FALSE, model.getAttribute("expired"));
            assertEquals(456L, model.getAttribute("expiresAtEpochMillis"));
        }
    }

    @Nested
    class WebSecurityPropertiesTests {

        @Test
        void contentSecurityPolicyShouldDefaultToDisabledReportOnlyMode() {
            WebSecurityProperties webSecurityProperties = new WebSecurityProperties();

            assertFalse(webSecurityProperties.isContentSecurityPolicyEnabled());
            assertTrue(webSecurityProperties.isContentSecurityPolicyReportOnly());
        }

        @ParameterizedTest
        @ValueSource(strings = {"/user/signrequests/42", "/otp/signrequests/42",
                "/user/signbooks", "/user/signbooks/list-ws", "/admin/signbooks", "/admin/signbooks/list-ws",
                "/user/manage/workflow/42/signbooks", "/user/manage/workflow/42/signbooks/list-ws"})
        void nexuPermissionsAreLimitedToSigningPages(String path) throws Exception {
            RequestMatcher matcher = nexuPages();
            assertTrue(matcher.matches(new MockHttpServletRequest("GET", path)));
            assertFalse(matcher.matches(new MockHttpServletRequest("POST", path)));
            MockHttpServletRequest contextRequest = new MockHttpServletRequest("GET", "/signature" + path);
            contextRequest.setContextPath("/signature");
            assertTrue(matcher.matches(contextRequest));
        }

        @ParameterizedTest
        @ValueSource(strings = {"/", "/signin", "/otp/signin", "/user", "/user/signrequests",
                "/user/signrequests/42/messages", "/user/signrequests/42/front", "/user/signrequests/search",
                "/user/signbooks/42", "/user/signbooks/participant-search", "/admin/signrequests/42",
                "/user/manage", "/nexu-sign/get-data-to-sign"})
        void otherPagesDoNotReceiveNexuPermissions(String path) throws Exception {
            assertFalse(nexuPages().matches(new MockHttpServletRequest("GET", path)));
        }

        private RequestMatcher nexuPages() throws Exception {
            Field field = WebSecurityConfig.class.getDeclaredField("NEXU_PAGES");
            field.setAccessible(true);
            return (RequestMatcher) field.get(null);
        }

        @Test
        void contentSecurityPolicyShouldAllowNexuLocalScriptWithoutUnsafeInline() throws Exception {
            WebSecurityConfig config = webSecurityConfig();
            Set<String> scriptSrc = new LinkedHashSet<>();
            scriptSrc.add("'self'");
            scriptSrc.add("blob:");
            scriptSrc.add("'wasm-unsafe-eval'");
            scriptSrc.add("'report-sample'");
            Set<String> connectSrc = new LinkedHashSet<>();
            connectSrc.add("'self'");
            connectSrc.add("blob:");
            Set<String> formAction = new LinkedHashSet<>();
            formAction.add("'self'");

            Method addHttpSrcOrigin = WebSecurityConfig.class.getDeclaredMethod(
                    "addHttpSrcOrigin",
                    Set.class,
                    String.class,
                    String.class,
                    String.class
            );
            addHttpSrcOrigin.setAccessible(true);
            addHttpSrcOrigin.invoke(config, scriptSrc, "http://localhost:9795", "test", "script-src");
            addHttpSrcOrigin.invoke(config, connectSrc, "http://localhost:9795", "test", "connect-src");

            Method buildCspPolicy = WebSecurityConfig.class.getDeclaredMethod(
                    "buildCspPolicy",
                    Set.class,
                    Set.class,
                    Set.class,
                    boolean.class
            );
            buildCspPolicy.setAccessible(true);
            String policy = (String) buildCspPolicy.invoke(config, scriptSrc, connectSrc, formAction, false);

            assertTrue(policy.contains("script-src 'self' blob: 'wasm-unsafe-eval' 'report-sample' http://localhost:9795 http://127.0.0.1:9795"));
            assertTrue(policy.contains("connect-src 'self' blob: http://localhost:9795 http://127.0.0.1:9795"));
            assertFalse(policy.contains("script-src 'self' 'unsafe-inline'"));
            assertTrue(policy.contains("frame-src 'self' blob: https://www.youtube-nocookie.com https://player.vimeo.com"));
            assertTrue(policy.contains("img-src 'self' data: blob: https:"));
        }

        @Test
        void actuatorIpAllowlistShouldImplicitlyReuseWsAllowlistWhenUnset() {
            WebSecurityProperties webSecurityProperties = new WebSecurityProperties();
            String[] wsAllowlist = new String[] {"10.0.0.0/8", "192.168.0.0/16"};

            webSecurityProperties.setWsAccessAuthorizeIps(wsAllowlist);

            assertSame(wsAllowlist, webSecurityProperties.getActuatorsAccessAuthorizeIps());

            webSecurityProperties.setActuatorsAccessAuthorizeIps(new String[0]);

            assertSame(wsAllowlist, webSecurityProperties.getActuatorsAccessAuthorizeIps());
        }

        @Test
        void actuatorIpAllowlistShouldPreferExplicitAllowlistWhenProvided() {
            WebSecurityProperties webSecurityProperties = new WebSecurityProperties();
            String[] wsAllowlist = new String[] {"10.0.0.0/8"};
            String[] actuatorAllowlist = new String[] {"127.0.0.1"};

            webSecurityProperties.setWsAccessAuthorizeIps(wsAllowlist);
            webSecurityProperties.setActuatorsAccessAuthorizeIps(actuatorAllowlist);

            assertSame(actuatorAllowlist, webSecurityProperties.getActuatorsAccessAuthorizeIps());
        }
    }

    @Nested
    class BearerTokenResolverTests {

        @RegisterExtension
        final ExpectedErrorLogsExtension expectedLogs = new ExpectedErrorLogsExtension(WebSecurityConfig.class);

        @Test
        void bearerTokenResolverShouldReadAuthorizationHeaderFirst() {
            BearerTokenResolver resolver = webSecurityConfig().bearerTokenResolver();
            MockHttpServletRequest request = new MockHttpServletRequest();
            request.addHeader("Authorization", "Bearer header-token");

            assertEquals("header-token", resolver.resolve(request));
        }

        @Test
        void bearerTokenResolverShouldFallbackToJwtCookie() {
            BearerTokenResolver resolver = webSecurityConfig().bearerTokenResolver();
            MockHttpServletRequest request = new MockHttpServletRequest();
            request.setCookies(new Cookie("jwt", "cookie-token"));

            assertEquals("cookie-token", resolver.resolve(request));
        }

        @Test
        void bearerTokenResolverShouldPreferHeaderOverJwtCookie() {
            BearerTokenResolver resolver = webSecurityConfig().bearerTokenResolver();
            MockHttpServletRequest request = new MockHttpServletRequest();
            request.addHeader("Authorization", "Bearer header-token");
            request.setCookies(new Cookie("jwt", "cookie-token"));

            assertEquals("header-token", resolver.resolve(request));
        }

        @Test
        void bearerTokenResolverShouldReturnNullWhenNoTokenCanBeFound() {
            BearerTokenResolver resolver = webSecurityConfig().bearerTokenResolver();

            assertNull(resolver.resolve(new MockHttpServletRequest()));
        }

        @Test
        void bearerTokenResolverShouldIgnoreNonBearerAuthorizationHeader() {
            BearerTokenResolver resolver = webSecurityConfig().bearerTokenResolver();
            MockHttpServletRequest request = new MockHttpServletRequest();
            request.addHeader("Authorization", "Basic dXNlcjpwYXNz");

            assertNull(resolver.resolve(request));
        }

        @Test
        void wsJwtAuthenticationFailureHandlerShouldReturnUnauthorizedWithoutRethrowingServiceException() {
            MockHttpServletRequest request = new MockHttpServletRequest("GET", "/ws-jwt/test");
            MockHttpServletResponse response = new MockHttpServletResponse();
            AuthenticationServiceException exception = new AuthenticationServiceException(
                    "Impossible de décoder le JWT : Jwt expired at 2026-07-02T16:05:12Z"
            );

            WebSecurityConfig config = new WebSecurityConfig(
                    new GlobalProperties(),
                    null,
                    new WebSecurityProperties(),
                    null,
                    List.of(),
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    mock(org.esupportail.esupsignature.service.security.su.SuAuthenticationSuccessHandler.class),
                    mock(org.esupportail.esupsignature.service.security.su.SuAuthenticationFailureHandler.class),
                    mock(org.esupportail.esupsignature.service.security.su.SwitchUserDetailsService.class)
            );

            assertDoesNotThrow(() -> config.wsJwtAuthenticationFailureHandler().onAuthenticationFailure(request, response, exception));
            assertEquals(401, response.getStatus());
            assertEquals("JWT invalide ou expire", response.getErrorMessage());
        }
    }

    @Nested
    class WsControllerAdviceTests {

        @Test
        void wsControllerAdviceShouldExtractBearerTokenFromAuthorizationHeader() {
            WsControllerAdvice advice = new WsControllerAdvice(null);
            MockHttpServletRequest request = new MockHttpServletRequest();
            request.addHeader("Authorization", "Bearer api-token");

            assertEquals("api-token", advice.getXApiKey(request));
        }

        @Test
        void wsControllerAdviceShouldExtractApiKeyFromCustomHeader() {
            WsControllerAdvice advice = new WsControllerAdvice(null);
            MockHttpServletRequest request = new MockHttpServletRequest();
            request.addHeader("X-Api-Key", "api-token");

            assertEquals("api-token", advice.getXApiKey(request));
        }

        @Test
        void wsControllerAdviceShouldIgnoreRequestParameters() {
            WsControllerAdvice advice = new WsControllerAdvice(null);
            MockHttpServletRequest request = new MockHttpServletRequest();
            request.setParameter("XApiKey", "query-token");

            assertNull(advice.getXApiKey(request));
        }

        @Test
        void wsControllerAdviceShouldReturnRawAuthorizationHeaderWhenItIsNotBearer() {
            WsControllerAdvice advice = new WsControllerAdvice(null);
            MockHttpServletRequest request = new MockHttpServletRequest();
            request.addHeader("Authorization", "Basic dXNlcjpwYXNz");

            assertEquals("Basic dXNlcjpwYXNz", advice.getXApiKey(request));
        }
    }

    @Nested
    class ConfigurationExposureTests {

        @Test
        void productionConfigurationShouldKeepSensitiveDefaultsExplicit() {
            YamlPropertiesFactoryBean yaml = new YamlPropertiesFactoryBean();
            // Allow overriding which application.yml to check by providing -Dspring.config.location
            String springConfigLocation = System.getProperty("spring.config.location");
            Resource configResource = null;
            if (springConfigLocation != null && !springConfigLocation.isBlank()) {
                // support comma-separated locations, take first
                String first = springConfigLocation.split(",")[0].trim();
                // if directory provided, append application.yml
                if (first.endsWith(File.separator) || first.endsWith("/")) {
                    first = first + "application.yml";
                }
                // remove optional file: prefix for FileSystemResource
                if (first.startsWith("file:")) {
                    first = first.substring("file:".length());
                }
                configResource = new FileSystemResource(first);
                if (!configResource.exists()) {
                    // fallback to classpath resource if external file not found
                    configResource = new ClassPathResource("application.yml");
                }
            } else {
                configResource = new ClassPathResource("application.yml");
            }
            // debug: afficher la ressource réellement utilisée pour résoudre quel fichier est chargé
            try {
                String desc = configResource.getDescription();
                String path = null;
                try {
                    File f = configResource.getFile();
                    if (f != null) path = f.getAbsolutePath();
                } catch (Exception ignore) {
                    // resource may not expose a File
                }
                System.out.println("[test] Using config resource: " + desc + (path != null ? (" -> " + path) : ""));
            } catch (Exception e) {
                System.out.println("[test] Using config resource: " + configResource);
            }
            yaml.setResources(configResource);
            Properties properties = yaml.getObject();

            assertNotNull(properties, "Impossible de charger les propriétés : le fichier 'application.yml' est introuvable ou mal formé.");
            assertEquals("*", properties.getProperty("management.endpoints.web.exposure.include"),
                    "La propriété 'management.endpoints.web.exposure.include' doit être '*' en production pour expliciter l'exposition des endpoints.");
            assertTrue("ALWAYS".equalsIgnoreCase(properties.getProperty("management.endpoint.health.show-details")),
                    "La propriété 'management.endpoint.health.show-details' doit valoir 'ALWAYS' (insensible à la casse) en production (vérifier la configuration health).");
            String wsAccessAuthorizeIps = properties.getProperty("security.web.ws-access-authorize-ips", "");
            if (!wsAccessAuthorizeIps.isBlank()) {
                System.err.println("[warning] La propriété 'security.web.ws-access-authorize-ips' n'est pas vide en production: " + wsAccessAuthorizeIps);
            }
            assertTrue(properties.getProperty("security.web.actuators-access-authorize-ips", "").isBlank(),
                    "La propriété 'security.web.actuators-access-authorize-ips' doit être vide en production. Une valeur non vide restreint l'accès aux actuators mais peut indiquer une configuration non souhaitée pour cet environnement de test.");
        }

        @Test
        void testConfigurationShouldRestrictWsEndpointsToSpecificIpAllowlist() {
            YamlPropertiesFactoryBean yaml = new YamlPropertiesFactoryBean();
            yaml.setResources(new ClassPathResource("application-test.yml"));
            Properties properties = yaml.getObject();
            assertNotNull(properties);
            assertRestrictedIpAllowlist(properties, "security.web.ws-access-authorize-ips");
            assertNull(properties.getProperty("security.web.actuators-access-authorize-ips"));
            assertTrue("always".equalsIgnoreCase(properties.getProperty("management.endpoint.health.show-details")),
                    "La propriété 'management.endpoint.health.show-details' devrait être 'always' (insensible à la casse) en configuration de test.");
            assertTrue("always".equalsIgnoreCase(properties.getProperty("server.error.include-stacktrace")),
                    "La propriété 'server.error.include-stacktrace' devrait être 'always' (insensible à la casse) en configuration de test.");
        }
    }

    private void assertRestrictedIpAllowlist(Properties properties, String propertyPrefix) {
        assertNotNull(properties);
        List<String> values = new ArrayList<>();
        String directValue = properties.getProperty(propertyPrefix);
        if (directValue != null) {
            values.addAll(java.util.Arrays.stream(directValue.split(","))
                    .map(String::trim)
                    .filter(value -> !value.isBlank())
                    .toList());
        }
        for (int i = 0; ; i++) {
            String indexedValue = properties.getProperty(propertyPrefix + "[" + i + "]");
            if (indexedValue == null) {
                break;
            }
            if (!indexedValue.isBlank()) {
                values.add(indexedValue.trim());
            }
        }
        assertFalse(values.isEmpty());
        assertTrue(values.stream().noneMatch("*"::equals));
        assertTrue(values.stream().noneMatch("0.0.0.0/0"::equals));
    }

    private WsAccessTokenService wsAccessTokenService(WsAccessTokenRepository repository) {
        SignRequestService signRequestService = mock(SignRequestService.class);
        WorkflowService workflowService = mock(org.esupportail.esupsignature.service.WorkflowService.class);
        UserService userService = mock(UserService.class);
        return new WsAccessTokenService(repository, signRequestService, workflowService, userService);
    }

    private PublicController publicController(LogService logService, GlobalProperties globalProperties, SignRequestService signRequestService, AuditTrailService auditTrailService,
                                              FileService fileService, UserService userService,
                                              org.esupportail.esupsignature.dss.service.XSLTService xsltService,
                                              PreAuthorizeService preAuthorizeService, DssSignatureValidationService validationService,
                                              SignService signService, MobileSignTokenService mobileSignTokenService) {
        return new PublicController(
                null,
                globalProperties,
                logService,
                signRequestService,
                auditTrailService,
                fileService,
                userService,
                preAuthorizeService,
                new org.esupportail.esupsignature.service.validation.DocumentValidationService(validationService,
                        mock(org.esupportail.esupsignature.service.validation.SimpleSignatureValidationService.class),
                        mock(org.esupportail.esupsignature.service.utils.pdf.PdfService.class)),
                mobileSignTokenService
        );
    }

    @Nested
    class OAuth2FailureHandlerTests {

        @RegisterExtension
        final ExpectedErrorLogsExtension expectedLogs = new ExpectedErrorLogsExtension(OAuth2FailureHandler.class);

        @Test
        void accessDeniedShouldRedirectToOtpEntryPointWhenFailureRedirectIsStored() throws Exception {
            OAuth2FailureHandler handler = new OAuth2FailureHandler();
            MockHttpServletRequest request = new MockHttpServletRequest("GET", "/login/oauth2/code/franceconnect");
            request.setParameter("error", "access_denied");
            request.setParameter("error_description", "User auth aborted");
            request.getSession().setAttribute(OAuth2FailureHandler.AFTER_OAUTH_FAILURE_REDIRECT, "/otp-access/first/url-token");
            request.getSession().setAttribute("after_oauth_redirect", "/otp/signrequests/signbook-redirect/42");
            MockHttpServletResponse response = new MockHttpServletResponse();

            handler.onAuthenticationFailure(request, response, new AuthenticationServiceException("[access_denied] User auth aborted"));

            assertEquals("/otp-access/first/url-token?oauth2_cancelled=true", response.getRedirectedUrl());
            assertNull(request.getSession().getAttribute(OAuth2FailureHandler.AFTER_OAUTH_FAILURE_REDIRECT));
            assertNull(request.getSession().getAttribute("after_oauth_redirect"));
        }

        @Test
        void missingAuthorizationRequestShouldLogWarningWithoutStackTrace() throws Exception {
            Logger logger = (Logger)
                    LoggerFactory.getLogger(OAuth2FailureHandler.class);
            ListAppender<ILoggingEvent> appender =
                    new ListAppender<>();
            appender.start();
            logger.addAppender(appender);
            try {
                MockHttpServletResponse response = new MockHttpServletResponse();
                new OAuth2FailureHandler().onAuthenticationFailure(new MockHttpServletRequest(), response,
                        new OAuth2AuthenticationException(
                                new OAuth2Error("authorization_request_not_found"), "[authorization_request_not_found] "));

                assertTrue(response.getRedirectedUrl().contains("internal_error="));
                assertFalse(appender.list.isEmpty());
                for (ILoggingEvent event : appender.list) {
                    assertEquals(Level.WARN, event.getLevel());
                    assertNull(event.getThrowableProxy());
                }
                assertTrue(appender.list.get(0).getFormattedMessage().contains("[authorization_request_not_found]"));
                assertTrue(appender.list.get(0).getFormattedMessage().contains("login session expired or unavailable"));
            } finally {
                logger.detachAppender(appender);
                appender.stop();
            }
        }

        @Test
        void providerErrorShouldRedirectToOauthErrorPage() throws Exception {
            OAuth2FailureHandler handler = new OAuth2FailureHandler();
            MockHttpServletRequest request = new MockHttpServletRequest("GET", "/login/oauth2/code/franceconnect");
            request.setParameter("error", "server_error");
            request.setParameter("error_description", "Provider unavailable");
            request.setParameter("state", "state-123");
            MockHttpServletResponse response = new MockHttpServletResponse();

            AuthenticationServiceException expectedException = new AuthenticationServiceException(
                    "[EXPECTED TEST ERROR - no action required] Simulated OAuth2 provider failure");
            expectedException.setStackTrace(new StackTraceElement[0]);
            handler.onAuthenticationFailure(request, response, expectedException);

            assertNotNull(response.getRedirectedUrl());
            assertTrue(response.getRedirectedUrl().startsWith("/otp-access/oauth2?"));
            assertTrue(response.getRedirectedUrl().contains("error=server_error"));
            assertTrue(response.getRedirectedUrl().contains("state=state-123"));
        }
    }

    private Otp otp(String urlId, boolean forceSms, int tries, long signBookId) {
        User otpUser = new User();
        otpUser.setEppn("otp-user@example.org");
        otpUser.setEmail("otp-user@example.org");
        otpUser.setPhone("0600000000");

        SignBook signBook = new SignBook();
        signBook.setId(signBookId);
        signBook.setStatus(SignRequestStatus.pending);

        Otp otp = new Otp();
        otp.setUrlId(urlId);
        otp.setUser(otpUser);
        otp.setSignBook(signBook);
        otp.setSignature(true);
        otp.setForceSms(forceSms);
        otp.setTries(tries);
        return otp;
    }

    private void assertOtpAuthenticationStoredInSession(MockHttpServletRequest request) {
        HttpSession session = request.getSession(false);
        assertNotNull(session);
        SecurityContext sessionContext = (SecurityContext) session.getAttribute(SPRING_SECURITY_CONTEXT_KEY);
        assertNotNull(sessionContext);
        assertNotNull(sessionContext.getAuthentication());
        assertEquals("otp-user@example.org", sessionContext.getAuthentication().getName());
        assertTrue(sessionContext.getAuthentication().getAuthorities().contains(new SimpleGrantedAuthority("ROLE_OTP")));
    }

    private WebSecurityConfig webSecurityConfig() {
        return new WebSecurityConfig(
                new GlobalProperties(),
                mock(OAuthAuthenticationSuccessHandler.class),
                new WebSecurityProperties(),
                null,
                List.of(),
                mock(RegisterSessionAuthenticationStrategy.class),
                mock(SessionRegistryImpl.class),
                mock(LogoutHandlerImpl.class),
                mock(CasJwtDecoder.class),
                mock(OidcUserSecurityServiceResolver.class),
                mock(Environment.class),
                mock(org.esupportail.esupsignature.service.security.su.SuAuthenticationSuccessHandler.class),
                mock(org.esupportail.esupsignature.service.security.su.SuAuthenticationFailureHandler.class),
                mock(org.esupportail.esupsignature.service.security.su.SwitchUserDetailsService.class)
        );
    }
}
