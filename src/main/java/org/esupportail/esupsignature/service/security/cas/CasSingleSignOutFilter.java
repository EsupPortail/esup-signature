package org.esupportail.esupsignature.service.security.cas;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.apereo.cas.client.session.SingleSignOutHandler;
import org.apereo.cas.client.util.AbstractConfigurationFilter;
import org.apereo.cas.client.util.XmlUtils;
import org.esupportail.esupsignature.service.security.LocalSessionLogoutService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.reflect.Field;
import java.util.Map;

/**
 * Wraps the CAS single logout handler so we can explicitly target /login/cas
 * and log what happens when CAS posts a back-channel logout request.
 */
public class CasSingleSignOutFilter extends AbstractConfigurationFilter {

	private static final Logger logger = LoggerFactory.getLogger(CasSingleSignOutFilter.class);

	private final SingleSignOutHandler singleSignOutHandler = new SingleSignOutHandler();
	private final LocalSessionLogoutService localSessionLogoutService;

	public CasSingleSignOutFilter(String logoutCallbackPath, LocalSessionLogoutService localSessionLogoutService) {
		this.localSessionLogoutService = localSessionLogoutService;
		singleSignOutHandler.setLogoutCallbackPath(logoutCallbackPath);
		singleSignOutHandler.init();
	}

	@Override
	public void doFilter(ServletRequest servletRequest, ServletResponse servletResponse, FilterChain filterChain)
			throws IOException, ServletException {
		HttpServletRequest request = (HttpServletRequest) servletRequest;
		HttpServletResponse response = (HttpServletResponse) servletResponse;
		String logoutRequest = request.getParameter("logoutRequest");
		String sessionIndex = extractSessionIndex(logoutRequest);
		HttpSession managedSession = getManagedSession(sessionIndex);
		String managedSessionId;
		if (managedSession != null) {
			managedSessionId = managedSession.getId();
		} else {
			managedSessionId = null;
		}

		if ("POST".equalsIgnoreCase(request.getMethod()) && "/login/cas".equals(request.getServletPath())) {
			logger.debug("CAS POST received on [{}], logoutRequest present: {}, ticket present: {}, sessionIndex: {}, managedSessionId: {}",
					request.getRequestURI(),
					logoutRequest != null,
					request.getParameter("ticket") != null,
					sessionIndex,
					managedSessionId);
		}

		boolean continueChain = singleSignOutHandler.process(request, response);
		if (!continueChain) {
			if (managedSessionId != null) {
				localSessionLogoutService.logoutSessionById(managedSessionId);
				logger.debug("Deleted Spring Session [{}] after CAS single logout", managedSessionId);
			}
			logger.debug("CAS single logout processed for [{}]", request.getRequestURI());
			return;
		}

		filterChain.doFilter(servletRequest, servletResponse);
	}

	private String extractSessionIndex(String logoutRequest) {
		if (logoutRequest == null || !logoutRequest.contains("SessionIndex")) {
			return null;
		}
		try {
			return XmlUtils.getTextForElement(logoutRequest, "SessionIndex");
		} catch (RuntimeException e) {
			logger.warn("Unable to extract SessionIndex from CAS logoutRequest", e);
			return null;
		}
	}

	@SuppressWarnings("unchecked")
	private HttpSession getManagedSession(String mappingId) {
		if (mappingId == null) {
			return null;
		}
		try {
			Field managedSessionsField = singleSignOutHandler.getSessionMappingStorage().getClass().getDeclaredField("MANAGED_SESSIONS");
			managedSessionsField.setAccessible(true);
			Map<String, HttpSession> managedSessions =
					(Map<String, HttpSession>) managedSessionsField.get(singleSignOutHandler.getSessionMappingStorage());
			return managedSessions.get(mappingId);
		} catch (ReflectiveOperationException e) {
			logger.warn("Unable to resolve CAS-managed session for mapping [{}]", mappingId, e);
			return null;
		}
	}
}
