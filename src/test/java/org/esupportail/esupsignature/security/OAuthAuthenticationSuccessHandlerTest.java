package org.esupportail.esupsignature.security;

import org.esupportail.esupsignature.ExpectedErrorLogsExtension;
import org.junit.jupiter.api.extension.RegisterExtension;

import org.esupportail.esupsignature.config.security.oidc.OidcUserProperties;
import org.esupportail.esupsignature.entity.User;
import org.esupportail.esupsignature.entity.enums.UserType;
import org.esupportail.esupsignature.repository.UserRepository;
import org.esupportail.esupsignature.service.UserService;
import org.esupportail.esupsignature.service.security.OidcOtpSecurityService;
import org.esupportail.esupsignature.service.security.OidcUserSecurityService;
import org.esupportail.esupsignature.service.security.oauth.ConfiguredOidcUserSecurityService;
import org.esupportail.esupsignature.service.security.oauth.OAuthAuthenticationSuccessHandler;
import org.esupportail.esupsignature.service.security.oauth.OidcUserAuthoritiesService;
import org.esupportail.esupsignature.service.security.oauth.OidcUserSecurityServiceResolver;
import org.esupportail.esupsignature.service.security.oauth.OidcAttributeService;
import org.esupportail.esupsignature.entity.enums.ExternalAuth;
import org.esupportail.esupsignature.service.security.oauth.CustomAuthorizationRequestResolver;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.InMemoryClientRegistrationRepository;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.OAuth2AuthorizationException;
import org.esupportail.esupsignature.service.security.otp.OtpService;
import org.springframework.context.support.StaticMessageSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.user.DefaultOAuth2User;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class OAuthAuthenticationSuccessHandlerTest {

    @RegisterExtension
    final ExpectedErrorLogsExtension expectedLogs = new ExpectedErrorLogsExtension(OAuthAuthenticationSuccessHandler.class);

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void oauthStartRequiresAnInvitationThatAllowsTheRequestedProvider() {
        OidcOtpSecurityService provider = mock(OidcOtpSecurityService.class);
        when(provider.getCode()).thenReturn("proconnect");
        when(provider.getExternalAuth()).thenReturn(ExternalAuth.proconnect);
        ClientRegistration registration = ClientRegistration.withRegistrationId("proconnect")
                .clientId("client")
                .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                .redirectUri("{baseUrl}/login/oauth2/code/{registrationId}")
                .authorizationUri("https://provider.example.org/authorize")
                .tokenUri("https://provider.example.org/token")
                .build();
        OtpService otpService = mock(OtpService.class);
        when(otpService.isOidcAllowed("valid-link", ExternalAuth.proconnect)).thenReturn(true);
        CustomAuthorizationRequestResolver resolver = new CustomAuthorizationRequestResolver(
                new InMemoryClientRegistrationRepository(registration), List.of(provider), otpService);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/oauth2/authorization/proconnect");
        request.setServletPath("/oauth2/authorization/proconnect");

        request.setParameter("otp", "disallowed-link");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> resolver.resolve(request))
                .isInstanceOf(OAuth2AuthorizationException.class);

        request.setParameter("otp", "valid-link");
        assertThat(resolver.resolve(request)).isNotNull();
    }

    @Test
    void externalOidcAuthenticationRequiresPinBeforeGrantingOtpAuthority() throws Exception {
        UserService users = mock(UserService.class);
        OidcOtpSecurityService provider = mock(OidcOtpSecurityService.class);
        when(provider.getCode()).thenReturn("franceconnect");
        when(provider.getExternalAuth()).thenReturn(ExternalAuth.franceconnect);
        OtpService otpService = mock(OtpService.class);
        when(otpService.isOidcAllowed("pin-link", ExternalAuth.franceconnect)).thenReturn(true);
        when(users.checkMailDomain("external@example.org")).thenReturn(UserType.external);
        DefaultOAuth2User principal = new DefaultOAuth2User(List.of(new SimpleGrantedAuthority("ROLE_OTP")),
                Map.of("sub", "external", "family_name", "Name", "given_name", "Firstname",
                        "email", "external@example.org"), "sub");
        OAuth2AuthenticationToken authentication = new OAuth2AuthenticationToken(principal, principal.getAuthorities(), "franceconnect");
        OAuthAuthenticationSuccessHandler handler = new OAuthAuthenticationSuccessHandler(users, List.of(provider),
                mock(OidcUserSecurityServiceResolver.class), mock(OidcUserAuthoritiesService.class), null, otpService, new StaticMessageSource());
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addParameter("state", "state");
        request.getSession().setAttribute("otp_oidc_authorization", Map.of("state", "pin-link"));
        request.getSession().setAttribute("after_oauth_redirect", "/otp/signrequests/signbook-redirect/42");
        MockHttpServletResponse response = new MockHttpServletResponse();
        SecurityContextHolder.getContext().setAuthentication(authentication);
        request.getSession().setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY,
                SecurityContextHolder.getContext());

        handler.onAuthenticationSuccess(request, response, authentication);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isInstanceOf(AnonymousAuthenticationToken.class);
        assertThat(request.getSession().getAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY)).isNull();
        assertThat(request.getSession().getAttribute(OAuthAuthenticationSuccessHandler.PENDING_OTP_USER)).isSameAs(principal);
        verify(users, never()).createUser(any(), any(), any(), any(), any(), anyBoolean());
        assertThat(response.getRedirectedUrl()).isEqualTo("/otp-access/first/pin-link");
    }

    @Test
    void databaseManagerRolesGrantManagerAuthority() throws Exception {
        UserService userService = mock(UserService.class);
        OidcUserSecurityServiceResolver resolver = mock(OidcUserSecurityServiceResolver.class);
        OidcUserAuthoritiesService authoritiesService = mock(OidcUserAuthoritiesService.class);
        OidcUserSecurityService securityService = mock(OidcUserSecurityService.class);
        Map<String, Object> claims = Map.of(
                "sub", "manager@univ.fr",
                "family_name", "Name",
                "given_name", "Firstname",
                "email", "manager@univ.fr"
        );
        DefaultOAuth2User principal = new DefaultOAuth2User(
                List.of(new SimpleGrantedAuthority("ROLE_USER")), claims, "sub");
        OAuth2AuthenticationToken authentication = new OAuth2AuthenticationToken(
                principal, principal.getAuthorities(), "oidc");
        when(resolver.resolve("oidc")).thenReturn(Optional.of(securityService));
        when(securityService.getPrincipalClaim()).thenReturn("sub");
        when(securityService.getLastnameClaim()).thenReturn("family_name");
        when(securityService.getFirstnameClaim()).thenReturn("given_name");
        when(securityService.getEmailClaim()).thenReturn("email");
        when(securityService.getUserType()).thenReturn(UserType.ldap);
        when(authoritiesService.buildAuthorities(claims, securityService))
                .thenReturn(Set.of(new SimpleGrantedAuthority("ROLE_USER")));
        when(userService.createUser("manager@univ.fr", "Name", "Firstname", "manager@univ.fr", UserType.ldap, true))
                .thenReturn(new User());
        when(userService.getManagersRoles("manager@univ.fr")).thenReturn(List.of("ROLE_MANAGED"));
        OAuthAuthenticationSuccessHandler handler = new OAuthAuthenticationSuccessHandler(
                userService,
                List.<OidcOtpSecurityService>of(),
                resolver,
                authoritiesService,
                null, mock(OtpService.class), new StaticMessageSource()
        );
        SecurityContextHolder.getContext().setAuthentication(authentication);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.getSession().setAttribute("after_oauth_redirect", "/user");
        MockHttpServletResponse response = new MockHttpServletResponse();

        handler.onAuthenticationSuccess(request, response, authentication);

        Authentication managerAuthentication = SecurityContextHolder.getContext().getAuthentication();
        assertThat(managerAuthentication.getAuthorities())
                .extracting(authority -> authority.getAuthority())
                .containsExactlyInAnyOrder("ROLE_USER", "ROLE_MANAGER");
    }
    @ParameterizedTest
    @CsvSource({"true,campus,true", "true,association,true", "false,campus,false", "true,other,false"})
    void nameFallbackAndAttributeStorageAreLimitedToTheEnabledProvider(boolean enabled, String registrationId, boolean accepted) throws Exception {
        UserService users = mock(UserService.class);
        OidcUserSecurityServiceResolver resolver = mock(OidcUserSecurityServiceResolver.class);
        OidcUserAuthoritiesService authorities = mock(OidcUserAuthoritiesService.class);
        OidcUserProperties.Service configuration =
                new OidcUserProperties.Service();
        configuration.setUserType(UserType.oidc);
        if (accepted) {
            configuration.setFullNameClaim("display_name");
        }
        configuration.setAttributesClaims(Map.of("fonction", "role_title"));
        OidcUserSecurityService provider = new ConfiguredOidcUserSecurityService(registrationId, configuration, null);
        when(resolver.resolve(registrationId)).thenReturn(Optional.of(provider));
        Map<String, Object> claims = Map.of("sub", "alice@example.org", "email", "alice@example.org", "display_name", "Alice Marie Durand");
        when(authorities.buildAuthorities(claims, provider)).thenReturn(Set.of(new SimpleGrantedAuthority("ROLE_USER")));
        OidcUserProperties settings = new OidcUserProperties();
        settings.setAttributesEnabled(enabled);
        settings.getServices().put("campus", configuration);
        settings.getServices().put("association", configuration);
        UserRepository repository = mock(UserRepository.class);
        OidcAttributeService profiles = spy(
                new OidcAttributeService(repository, settings, null));
        OAuthAuthenticationSuccessHandler handler = new OAuthAuthenticationSuccessHandler(users, List.of(), resolver, authorities, profiles, mock(OtpService.class), new StaticMessageSource());
        DefaultOAuth2User principal = new DefaultOAuth2User(List.of(new SimpleGrantedAuthority("ROLE_USER")), claims, "sub");
        OAuth2AuthenticationToken authentication = new OAuth2AuthenticationToken(principal, principal.getAuthorities(), registrationId);
        SecurityContextHolder.getContext().setAuthentication(authentication);
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();

        handler.onAuthenticationSuccess(request, response, authentication);

        if (accepted) {
            verify(users).createUser("alice@example.org", "Marie Durand", "Alice", "alice@example.org", UserType.oidc, true);
            verify(profiles).updateAttributes(registrationId, "alice@example.org", claims);
            assertThat(response.getRedirectedUrl()).isEqualTo("/user");
        } else {
            verify(users, never()).createUser(any(), any(), any(), any(), any(), anyBoolean());
            verify(profiles, never()).updateAttributes(any(), any(), any());
            assertThat(response.getRedirectedUrl()).isEqualTo("/");
        }
    }

}
