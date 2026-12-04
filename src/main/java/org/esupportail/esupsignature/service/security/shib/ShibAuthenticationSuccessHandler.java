package org.esupportail.esupsignature.service.security.shib;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.esupportail.esupsignature.entity.enums.UserType;
import org.esupportail.esupsignature.exception.EsupSignatureRuntimeException;
import org.esupportail.esupsignature.exception.EsupSignatureUserException;
import org.esupportail.esupsignature.service.UserService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.preauth.PreAuthenticatedAuthenticationToken;
import org.springframework.security.web.authentication.SavedRequestAwareAuthenticationSuccessHandler;
import org.springframework.security.web.authentication.session.RegisterSessionAuthenticationStrategy;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.savedrequest.DefaultSavedRequest;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

@Service
public class ShibAuthenticationSuccessHandler extends SavedRequestAwareAuthenticationSuccessHandler {

	private static final Logger logger = LoggerFactory.getLogger(ShibAuthenticationSuccessHandler.class);

	private final UserService userService;
	private final RegisterSessionAuthenticationStrategy registerSessionAuthenticationStrategy;

	public ShibAuthenticationSuccessHandler(UserService userService,
	                                        RegisterSessionAuthenticationStrategy registerSessionAuthenticationStrategy) {
		this.userService = userService;
		this.registerSessionAuthenticationStrategy = registerSessionAuthenticationStrategy;
	}

	@Override
	public void onAuthenticationSuccess(HttpServletRequest httpServletRequest, HttpServletResponse httpServletResponse, Authentication authentication) throws IOException {
		Authentication sessionAuthentication = authentication;
		String eppn = authentication.getName();
        String email = httpServletRequest.getHeader("mail");
        String name = httpServletRequest.getHeader("sn");
		String firstname = httpServletRequest.getHeader("givenName");
		logger.info("shib auth with - eppn : " + eppn + ", mail : " + email + ", name : " + name + ", givenName : " + firstname);
		if(StringUtils.hasText(eppn) && StringUtils.hasText(name) && StringUtils.hasText(firstname)) {
			name = new String(name.getBytes(StandardCharsets.ISO_8859_1), StandardCharsets.UTF_8);
			firstname = new String(firstname.getBytes(StandardCharsets.ISO_8859_1), StandardCharsets.UTF_8);
			try {
				userService.createUserWithAuthentication(eppn, name, firstname, email, authentication, UserType.shib);
				if(!userService.getManagersRoles(eppn).isEmpty()) {
					List<GrantedAuthority> authorities = new ArrayList<>(authentication.getAuthorities());
					if(authorities.stream().noneMatch(authority -> "ROLE_MANAGER".equals(authority.getAuthority()))) {
						authorities.add(new SimpleGrantedAuthority("ROLE_MANAGER"));
					}
					PreAuthenticatedAuthenticationToken managerAuthentication = new PreAuthenticatedAuthenticationToken(authentication.getPrincipal(), authentication.getCredentials(), authorities);
					managerAuthentication.setDetails(authentication.getDetails());
					sessionAuthentication = managerAuthentication;
					SecurityContextHolder.getContext().setAuthentication(sessionAuthentication);
				}
			} catch (EsupSignatureUserException e) {
				logger.warn("Shibboleth authentication refused for {}: {}", authentication.getName(), e.getMessage());
				clearAuthentication(httpServletRequest);
				httpServletRequest.getSession(true).setAttribute("errorMsg", e.getMessage());
				httpServletResponse.sendRedirect("/");
				return;
			}
		} else {
			throw new EsupSignatureRuntimeException("At least one shib attribut is missing. Needed attributs are eppn, sn and givenName");
		}
		registerSessionAuthenticationStrategy.onAuthentication(sessionAuthentication, httpServletRequest, httpServletResponse);
		httpServletRequest.getSession().setAttribute("securityServiceName", "shib");
		DefaultSavedRequest defaultSavedRequest = (DefaultSavedRequest) httpServletRequest.getSession().getAttribute("SPRING_SECURITY_SAVED_REQUEST");
		if(defaultSavedRequest != null) {
			String queryString = defaultSavedRequest.getRequestURL();
			if(StringUtils.hasText(queryString)) {
				logger.info("redirect to saved signRequestLight : " + queryString);
				httpServletResponse.sendRedirect(queryString);
				return;
			}
		}
		logger.info("redirect to /user");
		httpServletResponse.sendRedirect("/user");
	}

	private void clearAuthentication(HttpServletRequest request) {
		SecurityContextHolder.clearContext();
		if (request.getSession(false) != null) {
			request.getSession(false).removeAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY);
			request.getSession(false).removeAttribute("userEppn");
			request.getSession(false).removeAttribute("authUserEppn");
			request.getSession(false).removeAttribute("SPRING_SECURITY_SAVED_REQUEST");
		}
	}
	
}
