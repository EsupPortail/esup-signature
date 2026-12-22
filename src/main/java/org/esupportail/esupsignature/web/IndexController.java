/**
 * Licensed to ESUP-Portail under one or more contributor license
 * agreements. See the NOTICE file distributed with this work for
 * additional information regarding copyright ownership.
 *
 * ESUP-Portail licenses this file to you under the Apache License,
 * Version 2.0 (the "License"); you may not use this file except in
 * compliance with the License. You may obtain a copy of the License at:
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.esupportail.esupsignature.web;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.dto.ui.global.UiGlobalPropertiesDto;
import org.esupportail.esupsignature.dto.ui.global.UiMessageDto;
import org.esupportail.esupsignature.entity.SignRequest;
import org.esupportail.esupsignature.entity.User;
import org.esupportail.esupsignature.service.SignRequestService;
import org.esupportail.esupsignature.service.utils.RgaaAuditService;
import org.esupportail.esupsignature.service.UserService;
import org.esupportail.esupsignature.service.ldap.LdapPersonLightService;
import org.esupportail.esupsignature.service.ldap.entry.PersonLightLdap;
import org.esupportail.esupsignature.service.security.OidcOtpSecurityService;
import org.esupportail.esupsignature.service.security.PreAuthorizeService;
import org.esupportail.esupsignature.service.security.SecurityService;
import org.esupportail.esupsignature.service.security.cas.CasSecurityServiceImpl;
import org.esupportail.esupsignature.service.security.oauth.OidcUserSecurityServiceResolver;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.info.BuildProperties;
import org.springframework.core.io.ClassPathResource;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.security.web.savedrequest.SavedRequest;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.net.URI;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Objects;

@RequestMapping("/")
@Controller
public class IndexController {

	private static final Logger logger = LoggerFactory.getLogger(IndexController.class);

	@ModelAttribute("activeMenu")
	public String getActiveMenu() {
		return "home";
	}

	private final GlobalProperties globalProperties;
	private final PreAuthorizeService preAuthorizeService;
	private final List<SecurityService> securityServices;
	private final OidcUserSecurityServiceResolver oidcUserSecurityServiceResolver;
	private final UserService userService;
	private final SignRequestService signRequestService;
	private final LdapPersonLightService ldapPersonLightService;
	private final ObjectMapper objectMapper;
	private final BuildProperties buildProperties;
	private final RgaaAuditService rgaaAuditService;

	public IndexController(GlobalProperties globalProperties, PreAuthorizeService preAuthorizeService, List<SecurityService> securityServices, UserService userService, SignRequestService signRequestService, @Autowired(required = false) LdapPersonLightService ldapPersonLightService, OidcUserSecurityServiceResolver oidcUserSecurityServiceResolver, ObjectMapper objectMapper, @Autowired(required = false) BuildProperties buildProperties, RgaaAuditService rgaaAuditService) {
		this.globalProperties = globalProperties;
        this.preAuthorizeService = preAuthorizeService;
        this.securityServices = securityServices;
        this.oidcUserSecurityServiceResolver = oidcUserSecurityServiceResolver;
        this.userService = userService;
        this.signRequestService = signRequestService;
        this.ldapPersonLightService = ldapPersonLightService;
        this.objectMapper = objectMapper;
        this.buildProperties = buildProperties;
        this.rgaaAuditService = rgaaAuditService;
	}

	@GetMapping
	public String index(@ModelAttribute("authUserEppn") String authUserEppn, Model model, HttpServletRequest httpServletRequest) {
		String savedQueryString = null;
		HttpSession httpSession = httpServletRequest.getSession(false);
		if(httpSession != null) {
			Object savedRequest = httpSession.getAttribute("SPRING_SECURITY_SAVED_REQUEST");
			if (savedRequest instanceof SavedRequest) {
				savedQueryString = ((SavedRequest) savedRequest).getRedirectUrl();
			} else if(savedRequest != null) {
				logger.warn("invalide saved url type : {}", savedRequest.getClass().getName());
			}
		}
		Authentication auth = SecurityContextHolder.getContext().getAuthentication();
		if(StringUtils.hasText(authUserEppn) && !authUserEppn.equals("system")) {
			model.asMap().clear();
			return "redirect:/user";
		} else {
			if("anonymousUser".equals(auth.getName())) {
				logger.trace("auth user : " + auth.getName());
				List<SecurityService> loginSecurityServices = getLoginSecurityServices();
				model.addAttribute("securityServices", loginSecurityServices);
				model.addAttribute("userDocumentationUrl", globalProperties.getUserDocumentationUrl());
				model.addAttribute("globalProperties", UiGlobalPropertiesDto.fromGlobalProperties(globalProperties));
				if(StringUtils.hasText(savedQueryString)) {
					model.addAttribute("redirect", savedQueryString);
					if(!savedQueryString.contains("/casentry") && loginSecurityServices.size() == 1 && loginSecurityServices.get(0) instanceof CasSecurityServiceImpl) {
						return "redirect:/login/casentry?redirect=" + savedQueryString;
					}
				}
				if(httpSession != null && httpSession.getAttribute("errorMsg") != null) {
					model.addAttribute("message", new UiMessageDto("error", httpSession.getAttribute("errorMsg").toString()));
				}
				return "signin";
			} else {
				logger.info("auth user : " + auth.getName());
				if(isUsableSavedRedirect(savedQueryString)) {
					return "redirect:" + savedQueryString;
				} else {
					return "redirect:/user";
				}
			}
		}
	}

	private boolean isUsableSavedRedirect(String savedQueryString) {
		if(!StringUtils.hasText(savedQueryString)) {
			return false;
		}
		try {
			String path = URI.create(savedQueryString).getPath();
			if(!StringUtils.hasText(path)) {
				path = "/";
			}
			return !path.equals("/") && !path.equals("/login/casentry");
		} catch (IllegalArgumentException e) {
			logger.warn("invalide saved url: {}", savedQueryString);
			return false;
		}
	}

	private List<SecurityService> getLoginSecurityServices() {
		List<SecurityService> loginSecurityServices = new java.util.ArrayList<>(securityServices.stream()
				.filter(s -> !(s instanceof OidcOtpSecurityService))
				.toList());
		loginSecurityServices.addAll(oidcUserSecurityServiceResolver.getConfiguredServices());
		return loginSecurityServices;
	}

	@RequestMapping(value = "/denied/**", method = {RequestMethod.GET, RequestMethod.POST})
	public String denied(HttpSession httpSession, HttpServletRequest httpServletRequest, RedirectAttributes redirectAttributes) {
		httpServletRequest.getSession().removeAttribute("SPRING_SECURITY_SAVED_REQUEST");
		Authentication auth = SecurityContextHolder.getContext().getAuthentication();
		User authUser = getAuthUser(auth);
		Object forwardObject = httpServletRequest.getAttribute("jakarta.servlet.forward.request_uri");
		if(forwardObject != null) {
			String forwardUri = httpServletRequest.getAttribute("jakarta.servlet.forward.request_uri").toString();
			String[] uriParams = forwardUri.split("/");
			if (uriParams.length == 4 && uriParams[1].equals("user") && uriParams[2].equals("signrequests")) {
				try {
					SignRequest signRequest = signRequestService.getById(Long.parseLong(uriParams[3]));
					if (signRequest != null) {
						User suUser = preAuthorizeService.checkShareForSignRequest(signRequest, authUser.getEppn());
						if (suUser != null) {
							httpSession.setAttribute("suEppn", suUser.getEppn());
							redirectAttributes.addFlashAttribute("message", new UiMessageDto("success", "Délégation activée : " + suUser.getEppn()));
							return "redirect:" + forwardUri;
						}
					} else {
						redirectAttributes.addFlashAttribute("message", new UiMessageDto("error", "Demande non trouvée"));
						return "redirect:/user";
					}
				} catch (Exception e) {
					logger.warn(e.getMessage());
				}
			}
		}
		return "denied";
	}

	@GetMapping("/login/casentry")
	public String loginRedirection() {
		return "redirect:/user";
	}

	@GetMapping("/login/{registrationId}-entry")
	public String loginOidcUserRedirection(@PathVariable String registrationId) {
		if(oidcUserSecurityServiceResolver.isConfigured(registrationId)) {
			return "redirect:/user";
		}
		return "redirect:/";
	}

	@RequestMapping(
			value = {"/login/proconnectentry", "/login/franceconnectentry"},
			method = {RequestMethod.GET, RequestMethod.POST}
	)	public String loginFranceConnectRedirectionPost(Authentication authentication, Model model) {
        String name = authentication.getName();
        if(authentication.getPrincipal() instanceof DefaultOidcUser defaultOidcUser) {
            name = defaultOidcUser.getAttributes().get("given_name").toString() + " ";
            name += defaultOidcUser.getAttributes().containsKey("family_name")
                    ? defaultOidcUser.getAttributes().get("family_name").toString()
                    : defaultOidcUser.getAttributes().get("usual_name").toString();
        }
        model.addAttribute("errorMsg", "Bonjour " + name + ",<br>" +
                "Merci de vous déconnecter et d'utiliser de nouveau le lien d'accès présent dans le mail que vous avez reçu pour signer votre document." +
                "Une nouvelle connexion est necessaire pour chaque nouvelle demande à signer");
        return "otp/error";
	}

	public User getAuthUser(Authentication auth) {
		User user = null;
		if (auth != null && !auth.getName().equals("anonymousUser")) {
			if(ldapPersonLightService != null) {
				List<PersonLightLdap> personLdaps =  ldapPersonLightService.getPersonLdapLight(auth.getName());
				if(personLdaps.size() == 1) {
					String eppn = personLdaps.get(0).getEduPersonPrincipalName();
					if (!StringUtils.hasText(eppn)) {
						eppn = userService.buildEppn(auth.getName());
					}
					user = userService.getByEppn(eppn);
				} else {
					if (personLdaps.isEmpty()) {
						logger.debug("no result on ldap search for " + auth.getName());
					} else {
						logger.debug("more than one result on ldap search for " + auth.getName());
					}
				}
			} else {
				logger.debug("Try to retrieve "+ auth.getName() + " without ldap");
				user = userService.getByEppn(auth.getName());
			}
		}
		return user;
	}

	@GetMapping("/logged-out")
	public String loggedOut(HttpServletRequest httpServletRequest, HttpServletResponse httpServletResponse, Model model) {
		String returnedState = httpServletRequest.getParameter("state");
		String expectedState = null;
		boolean hasOtpLogoutCookie = false;
		boolean unsubscribed = "true".equals(httpServletRequest.getParameter("unsubscribed"));
		if (httpServletRequest.getCookies() != null) {
			for (Cookie cookie : httpServletRequest.getCookies()) {
				if ("logout_unsubscribed".equals(cookie.getName()) && "true".equals(cookie.getValue())) {
					unsubscribed = true;
				}
				if ("logout_state".equals(cookie.getName())) {
					expectedState = cookie.getValue();
				}
				if ("logout_user_type".equals(cookie.getName()) && "otp".equals(cookie.getValue())) {
					hasOtpLogoutCookie = true;
				}
			}
		}
		if (returnedState != null && !Objects.equals(returnedState, expectedState)) {
			throw new IllegalStateException("Échec vérification du state !");
		}

		boolean otpLoggedOut = "true".equals(httpServletRequest.getParameter("otp")) || hasOtpLogoutCookie;
		boolean requiresRedirect = httpServletRequest.getParameter("otp") == null && (returnedState != null || hasOtpLogoutCookie);

		expireCookie(httpServletResponse, "logout_state");
		expireCookie(httpServletResponse, "logout_user_type");
		expireCookie(httpServletResponse, "logout_unsubscribed");
		HttpSession httpSession = httpServletRequest.getSession(false);
		if (httpSession != null) {
			httpSession.invalidate();
		}
		if (requiresRedirect) {
			String redirect = "redirect:/logged-out?otp=" + otpLoggedOut;
			if (unsubscribed) {
				redirect += "&unsubscribed=true";
			}
			return redirect;
		}
		model.addAttribute("unsubscribed", unsubscribed);
		model.addAttribute("otpLoggedOut", otpLoggedOut);
		return "logged-out";
	}

    private void expireCookie(HttpServletResponse httpServletResponse, String name) {
        Cookie cookie = new Cookie(name, "");
        cookie.setHttpOnly(true);
        cookie.setPath("/");
        cookie.setMaxAge(0);
        httpServletResponse.addCookie(cookie);
    }

    @GetMapping("/plan-du-site")
    public String siteMap() {
        return "site-map";
    }

    @GetMapping("/rgpd")
    public String rgpd() {
        return "rgpd";
    }

    @GetMapping("/rgaa")
    public String rgaa(Model model) {
        addRgaaReport(model, "rgaaAudit", "audit-summary.json");
        addRgaaAssessment(model);
        return "rgaa";
    }

    @GetMapping("/rgaa/rapport")
    public String rgaaReport(Model model) {
        addRgaaReport(model, "rgaaReport", "audit-details.json");
        addRgaaAssessment(model);
        return "rgaa-report";
    }

    private void addRgaaAssessment(Model model) {
        if (rgaaAuditService != null && !Boolean.TRUE.equals(model.getAttribute("rgaaAssessmentUnavailable"))) {
            try {
                model.addAttribute("rgaaAssessment", objectMapper.convertValue(rgaaAuditService.assessment(),
                        new TypeReference<Map<String, Object>>() {}));
            } catch (IOException | IllegalArgumentException e) {
                model.addAttribute("rgaaAssessmentUnavailable", true);
                logger.warn("rgaa.assessment", e);
            }
        }
    }

    private void addRgaaReport(Model model, String attribute, String filename) {
        String version = null;
        if (buildProperties != null) {
            version = buildProperties.get("rgaa.version");
        }
        model.addAttribute("rgaaVersion", version);
        try {
            JsonNode report = rgaaAuditService.automaticReport();
            if (report != null && !report.isEmpty() && StringUtils.hasText(version)
                    && version.equals(report.path("rgaaVersion").asText())) {
                com.fasterxml.jackson.databind.node.ObjectNode detailed = report.deepCopy();
                detailed.set("findings", rgaaAuditService.findings(report));
                JsonNode content = detailed;
                if ("audit-summary.json".equals(filename)) {
                    content = rgaaAuditService.publicSummary();
                }
                model.addAttribute(attribute, objectMapper.convertValue(content, new TypeReference<Map<String, Object>>() {}));
            } else if (new ClassPathResource("accessibility/audit-details.json").exists()) {
                model.addAttribute("rgaaReportOutdated", true);
            }
        } catch (IOException e) {
            model.addAttribute("rgaaAssessmentUnavailable", true);
            logger.warn("accessibility/{}", filename, e);
        }
    }

	@RequestMapping(value={"/robots.txt", "/robot.txt"}, produces = "text/plain")
	@ResponseBody
	public String getRobotsTxt() {
		return "User-agent: *\n" +
				"Disallow: /\n";
	}

}
