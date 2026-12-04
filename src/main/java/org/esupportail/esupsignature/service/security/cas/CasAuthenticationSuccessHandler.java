package org.esupportail.esupsignature.service.security.cas;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.esupportail.esupsignature.entity.User;
import org.esupportail.esupsignature.entity.enums.UserType;
import org.esupportail.esupsignature.exception.EsupSignatureUserException;
import org.esupportail.esupsignature.service.UserService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.cas.authentication.CasAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.SavedRequestAwareAuthenticationSuccessHandler;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.savedrequest.DefaultSavedRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

@Service
public class CasAuthenticationSuccessHandler extends SavedRequestAwareAuthenticationSuccessHandler {

	private static final Logger logger = LoggerFactory.getLogger(CasAuthenticationSuccessHandler.class);

	private final UserService userService;

    public CasAuthenticationSuccessHandler(UserService userService) {
        this.userService = userService;
    }

    @Override
	@Transactional
	public void onAuthenticationSuccess(HttpServletRequest httpServletRequest, HttpServletResponse httpServletResponse, Authentication authentication) throws IOException {
		logger.info("authentication success for " + authentication.getName());
		String name = httpServletRequest.getHeader("sn");
		String firstname = httpServletRequest.getHeader("givenName");
		String email = httpServletRequest.getHeader("mail");
		User user;
		try {
			user = userService.createUserWithAuthentication(null, name, firstname, email, authentication, UserType.ldap);
		} catch (EsupSignatureUserException e) {
			logger.warn("CAS authentication refused for {}: {}", authentication.getName(), e.getMessage());
			clearAuthentication(httpServletRequest);
			httpServletRequest.getSession(true).setAttribute("errorMsg", e.getMessage());
			httpServletResponse.sendRedirect("/");
			return;
		}
		if(!userService.getManagersRoles(user.getEppn()).isEmpty()) {
			CasAuthenticationToken auth = (CasAuthenticationToken) authentication;
			List<GrantedAuthority> updatedAuthorities = new ArrayList<>(auth.getAuthorities());
			if(updatedAuthorities.stream().noneMatch(authority -> "ROLE_MANAGER".equals(authority.getAuthority()))) {
				updatedAuthorities.add(new SimpleGrantedAuthority("ROLE_MANAGER"));
			}
			Authentication newAuth = new CasAuthenticationToken("EsupSignatureCAS", auth.getPrincipal(), auth.getCredentials(), updatedAuthorities, auth.getUserDetails(), auth.getAssertion());
			SecurityContextHolder.getContext().setAuthentication(newAuth);
		}
		httpServletRequest.getSession().setAttribute("securityServiceName", "cas");
		DefaultSavedRequest defaultSavedRequest = (DefaultSavedRequest) httpServletRequest.getSession().getAttribute("SPRING_SECURITY_SAVED_REQUEST");
		if(defaultSavedRequest != null) {
			String queryString = defaultSavedRequest.getQueryString();
			if (queryString != null && queryString.split("=")[0].equals("redirect")) {
				if(!queryString.split("=", 2)[1].equals("null")) {
					String url = queryString.split("=", 2)[1];
					httpServletResponse.sendRedirect(url);
					return;
				}
			}
		}
		httpServletResponse.sendRedirect("/");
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
