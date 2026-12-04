package org.esupportail.esupsignature.service.security.oauth;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.esupportail.esupsignature.entity.enums.UserType;
import org.esupportail.esupsignature.exception.EsupSignatureUserException;
import org.esupportail.esupsignature.service.UserService;
import org.esupportail.esupsignature.service.security.OidcOtpSecurityService;
import org.esupportail.esupsignature.service.security.otp.OtpService;
import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContextHolder;
import org.esupportail.esupsignature.service.security.OidcUserSecurityService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.lang.Nullable;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.user.DefaultOAuth2User;
import org.springframework.security.web.authentication.SavedRequestAwareAuthenticationSuccessHandler;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.savedrequest.SavedRequest;
import org.springframework.security.web.savedrequest.SimpleSavedRequest;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.io.IOException;
import java.util.*;

@Service
public class OAuthAuthenticationSuccessHandler extends SavedRequestAwareAuthenticationSuccessHandler {

    public static final String PENDING_OTP_USER = "otp_pending_oidc_user";
    public static final String PENDING_OTP_PROVIDER = "otp_pending_oidc_provider";
    public static final String PENDING_OTP_URL = "otp_pending_oidc_url";

	private static final Logger logger = LoggerFactory.getLogger(OAuthAuthenticationSuccessHandler.class);

    private final UserService userService;
    private final List<OidcOtpSecurityService> oidcOtpSecurityServices;
    private final OidcUserSecurityServiceResolver oidcUserSecurityServiceResolver;
    private final OidcUserAuthoritiesService oidcUserAuthoritiesService;
    private final OidcAttributeService oidcAttributeService;

    private final OtpService otpService;
    private final MessageSource messageSource;

    public OAuthAuthenticationSuccessHandler(UserService userService,
                                             List<OidcOtpSecurityService> oidcOtpSecurityServices,
                                             OidcUserSecurityServiceResolver oidcUserSecurityServiceResolver,
                                             OidcUserAuthoritiesService oidcUserAuthoritiesService,
                                             @Nullable OidcAttributeService oidcAttributeService, OtpService otpService, MessageSource messageSource) {
        this.userService = userService;
        this.oidcOtpSecurityServices = oidcOtpSecurityServices;
        this.oidcUserSecurityServiceResolver = oidcUserSecurityServiceResolver;
        this.oidcUserAuthoritiesService = oidcUserAuthoritiesService;
        this.oidcAttributeService = oidcAttributeService;
        this.otpService = otpService;
        this.messageSource = messageSource;
    }

    @Override
	public void onAuthenticationSuccess(HttpServletRequest httpServletRequest, HttpServletResponse httpServletResponse, Authentication authentication) throws IOException, ServletException {
		DefaultOAuth2User defaultOidcUser = ((DefaultOAuth2User) authentication.getPrincipal());
		String registrationId;
		if (authentication instanceof OAuth2AuthenticationToken oauth2Token) {
			registrationId = oauth2Token.getAuthorizedClientRegistrationId();
		} else {
			registrationId = "";
		}
		try {
            Optional<OidcOtpSecurityService> otpProvider = oidcOtpSecurityServices.stream()
                    .filter(service -> service.getCode().equals(registrationId))
                    .findFirst();
            if (otpProvider.isPresent()) {
                Object pendingAuthorization = httpServletRequest.getSession().getAttribute(CustomAuthorizationRequestResolver.OTP_AUTHORIZATION);
                httpServletRequest.getSession().removeAttribute(CustomAuthorizationRequestResolver.OTP_AUTHORIZATION);
                String state = httpServletRequest.getParameter("state");
                if (state == null || !(pendingAuthorization instanceof Map<?, ?> links)
                        || !(links.get(state) instanceof String urlId)
                        || !otpService.isOidcAllowed(urlId, otpProvider.get().getExternalAuth())) {
                    throw new EsupSignatureUserException(messageSource.getMessage("otp.methods.invalid", null, LocaleContextHolder.getLocale()));
                }
                handleOtpAuthentication(httpServletRequest, defaultOidcUser, registrationId, urlId);
                clearAuthentication(httpServletRequest);
                httpServletRequest.getSession().removeAttribute("after_oauth_redirect");
                httpServletResponse.sendRedirect(httpServletRequest.getContextPath()
                        + "/otp-access/first/" + urlId);
                return;
			} else {
				Optional<OidcUserSecurityService> oidcUserSecurityService = oidcUserSecurityServiceResolver.resolve(registrationId);
				if(oidcUserSecurityService.isPresent()) {
					handleUserAuthentication(httpServletRequest, authentication, defaultOidcUser, registrationId, oidcUserSecurityService.get());
				}
			}
			Object targetUrlAttr = httpServletRequest.getSession().getAttribute("after_oauth_redirect");
			httpServletRequest.getSession().removeAttribute("after_oauth_redirect");
			String targetUrl = targetUrlAttr != null ? targetUrlAttr.toString() : "/user";
			if (targetUrl.isBlank()) {
				targetUrl = "/user";
			}
			SavedRequest savedRequest = new SimpleSavedRequest(targetUrl);
			httpServletRequest.getSession().setAttribute("SPRING_SECURITY_SAVED_REQUEST", savedRequest);
			super.onAuthenticationSuccess(httpServletRequest, httpServletResponse, authentication);
		} catch (EsupSignatureUserException e) {
			logger.warn("OIDC authentication refused for registrationId={} : {}", registrationId, e.getMessage());
			clearAuthentication(httpServletRequest);
			httpServletRequest.getSession(true).setAttribute("errorMsg", e.getMessage());
			httpServletResponse.sendRedirect("/");
		}

	}

	private void clearAuthentication(HttpServletRequest httpServletRequest) {
        SecurityContextHolder.getContext().setAuthentication(new AnonymousAuthenticationToken("otp", "anonymousUser",
                List.of(new SimpleGrantedAuthority("ROLE_ANONYMOUS"))));
		try {
			if(httpServletRequest.getSession(false) != null) {
				httpServletRequest.getSession(false).removeAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY);
			}
		} catch (IllegalStateException e) {
			logger.debug("Session already cleared during OIDC authentication cleanup");
		}
	}

	private void handleOtpAuthentication(HttpServletRequest httpServletRequest, DefaultOAuth2User defaultOidcUser, String registrationId, String urlId) {
		String id = getRequiredClaim(defaultOidcUser.getAttributes(), "sub");
		String name = defaultOidcUser.getAttributes().containsKey("family_name")
				? getRequiredClaim(defaultOidcUser.getAttributes(), "family_name")
				: getRequiredClaim(defaultOidcUser.getAttributes(), "usual_name");
		String firstName = getRequiredClaim(defaultOidcUser.getAttributes(), "given_name");
		String email = getRequiredClaim(defaultOidcUser.getAttributes(), "email");
		logSuspiciousUserFieldLength("sub", id);
		logSuspiciousUserFieldLength("family_name", name);
		logSuspiciousUserFieldLength("given_name", firstName);
		logSuspiciousUserFieldLength("email", email);
		if(userService.checkMailDomain(email) != UserType.external) {
			httpServletRequest.getSession().invalidate();
			SecurityContextHolder.clearContext();
			throw new EsupSignatureUserException("L'authentification via OTP (ProConnect ou autre) n'est pas supportée pour les utilisateurs internes.");
		}
        httpServletRequest.getSession().setAttribute(PENDING_OTP_USER, defaultOidcUser);
        httpServletRequest.getSession().setAttribute(PENDING_OTP_PROVIDER, registrationId);
        httpServletRequest.getSession().setAttribute(PENDING_OTP_URL, urlId);
	}

	private void handleUserAuthentication(HttpServletRequest httpServletRequest, Authentication authentication, DefaultOAuth2User defaultOidcUser, String registrationId, OidcUserSecurityService oidcUserSecurityService) {
		String id = getRequiredClaim(defaultOidcUser.getAttributes(), oidcUserSecurityService.getPrincipalClaim());
        Map<String, Object> claims = new HashMap<>(defaultOidcUser.getAttributes());
        if (StringUtils.hasText(oidcUserSecurityService.getFullNameClaim())) {
            applyNameFallback(claims, oidcUserSecurityService);
        }
        String name = getRequiredClaim(claims, oidcUserSecurityService.getLastnameClaim());
        String firstName = getRequiredClaim(claims, oidcUserSecurityService.getFirstnameClaim());
		String email = getRequiredClaim(defaultOidcUser.getAttributes(), oidcUserSecurityService.getEmailClaim());
		logSuspiciousUserFieldLength(oidcUserSecurityService.getPrincipalClaim(), id);
		logSuspiciousUserFieldLength(oidcUserSecurityService.getLastnameClaim(), name);
		logSuspiciousUserFieldLength(oidcUserSecurityService.getFirstnameClaim(), firstName);
		logSuspiciousUserFieldLength(oidcUserSecurityService.getEmailClaim(), email);
        if (oidcAttributeService != null && oidcAttributeService.supports(registrationId)) {
            oidcAttributeService.validateIdentity(id, email);
        }
		Collection<GrantedAuthority> authorities = oidcUserAuthoritiesService.buildAuthorities(defaultOidcUser.getAttributes(), oidcUserSecurityService);
		Authentication newAuth = buildAuthentication(authentication, authorities, registrationId);
		SecurityContextHolder.getContext().setAuthentication(newAuth);
		httpServletRequest.getSession().setAttribute("securityServiceName", registrationId);
		userService.createUser(id, name, firstName, email, oidcUserSecurityService.getUserType(), true);
        if (oidcAttributeService != null && oidcAttributeService.supports(registrationId)) {
            oidcAttributeService.updateAttributes(registrationId, id, defaultOidcUser.getAttributes());
        }
		if(!userService.getManagersRoles(id).isEmpty()) {
			List<GrantedAuthority> managerAuthorities = new ArrayList<>(authorities);
			if(managerAuthorities.stream().noneMatch(authority -> "ROLE_MANAGER".equals(authority.getAuthority()))) {
				managerAuthorities.add(new SimpleGrantedAuthority("ROLE_MANAGER"));
			}
			SecurityContextHolder.getContext().setAuthentication(buildAuthentication(authentication, managerAuthorities, registrationId));
		}
	}

    private void applyNameFallback(Map<String, Object> claims, OidcUserSecurityService service) {
        Object fullName = claims.get(service.getFullNameClaim());
        if (fullName != null && !fullName.toString().isBlank()) {
            String[] parts = fullName.toString().trim().split("\\s+", 2);
            Object firstName = claims.get(service.getFirstnameClaim());
            if (firstName == null || firstName.toString().isBlank()) {
                claims.put(service.getFirstnameClaim(), parts[0]);
            }
            Object lastName = claims.get(service.getLastnameClaim());
            if (lastName == null || lastName.toString().isBlank()) {
                String name = parts[0];
                if (parts.length == 2) {
                    name = parts[1];
                }
                claims.put(service.getLastnameClaim(), name);
            }
        }
    }

	private Authentication buildAuthentication(Authentication authentication, Collection<? extends GrantedAuthority> authorities, String registrationId) {
		if (authentication instanceof OAuth2AuthenticationToken oauth2Token) {
			return new OAuth2AuthenticationToken(oauth2Token.getPrincipal(), authorities, registrationId);
		}
		return new UsernamePasswordAuthenticationToken(authentication.getPrincipal(), authentication.getCredentials(), authorities);
	}


	private String getRequiredClaim(Map<String, Object> claims, String claimName) {
		Object value = claims.get(claimName);
		if(value == null || value.toString().isBlank()) {
			throw new EsupSignatureUserException("Attribut OIDC manquant : " + claimName);
		}
		return value.toString();
	}

	private void logSuspiciousUserFieldLength(String field, String value) {
		if (value != null && value.length() > 255) {
			logger.warn("Attribut OIDC trop long pour User [{}] length={}", field, value.length());
		}
	}

}
