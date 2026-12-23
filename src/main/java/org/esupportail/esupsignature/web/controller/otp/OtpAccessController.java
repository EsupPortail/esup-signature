package org.esupportail.esupsignature.web.controller.otp;

import com.google.i18n.phonenumbers.NumberParseException;
import com.google.i18n.phonenumbers.PhoneNumberUtil;
import com.google.i18n.phonenumbers.Phonenumber;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.apache.commons.lang3.BooleanUtils;
import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.dto.ui.global.UiGlobalPropertiesDto;
import org.esupportail.esupsignature.dto.ui.global.UiMessageDto;
import org.esupportail.esupsignature.entity.Otp;
import org.esupportail.esupsignature.entity.enums.ExternalAuth;
import org.esupportail.esupsignature.entity.User;
import org.esupportail.esupsignature.entity.enums.SignRequestStatus;
import org.esupportail.esupsignature.exception.EsupSignatureRuntimeException;
import org.esupportail.esupsignature.exception.EsupSignatureUserException;
import org.esupportail.esupsignature.service.SignBookService;
import org.esupportail.esupsignature.service.UserService;
import org.esupportail.esupsignature.service.security.OidcOtpSecurityService;
import org.esupportail.esupsignature.service.security.SecurityService;
import org.esupportail.esupsignature.service.security.oauth.OAuth2FailureHandler;
import org.esupportail.esupsignature.service.security.oauth.OAuthAuthenticationSuccessHandler;
import org.esupportail.esupsignature.entity.enums.UserType;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.esupportail.esupsignature.service.security.otp.OtpService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.Authentication;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.web.util.HtmlUtils;

import java.util.ArrayList;
import java.util.List;

import static org.springframework.security.web.context.HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY;

@RequestMapping("/otp-access")
@Controller
public class OtpAccessController {

    private static final Logger logger = LoggerFactory.getLogger(OtpAccessController.class);

    private static final PhoneNumberUtil phoneUtil = PhoneNumberUtil.getInstance();

    private final GlobalProperties globalProperties;
    private final OtpService otpService;
    private final SignBookService signBookService;
    private final UserService userService;
    private final List<SecurityService> securityServices;
    private final ClientRegistrationRepository clientRegistrationRepository;
    private final MessageSource messageSource;

    public OtpAccessController(GlobalProperties globalProperties, OtpService otpService, SignBookService signBookService, UserService userService, List<SecurityService> securityServices, @Autowired(required = false) ClientRegistrationRepository clientRegistrationRepository, MessageSource messageSource) {
        this.globalProperties = globalProperties;
        this.otpService = otpService;
        this.signBookService = signBookService;
        this.userService = userService;
        this.securityServices = securityServices;
        this.clientRegistrationRepository = clientRegistrationRepository;
        this.messageSource = messageSource;
    }

    @GetMapping(value = "/first/{urlId}")
    public String signin(@PathVariable String urlId, Model model, HttpServletRequest httpServletRequest, RedirectAttributes redirectAttributes) {
        clearSessionAuthentication(httpServletRequest);
        if (otpService.hasLostAccess(urlId)) {
            return "redirect:/logged-out?otp=true&unsubscribed=true";
        }
        HttpSession session = httpServletRequest.getSession(false);
        if (session != null && !urlId.equals(session.getAttribute(OAuthAuthenticationSuccessHandler.PENDING_OTP_URL))) {
            clearPendingOidc(session);
        }
        model.addAttribute("urlId", urlId);
        List<OidcOtpSecurityService> oidcOtpSecurityServices = getActiveOidcSecurityServices();
        Otp otp = otpService.getAndCheckOtpFromDatabase(urlId);
        if(otp != null && ((otp.isSignature() && otp.getTries() < globalProperties.getNbSignOtpTries()) || (!otp.isSignature() && otp.getTries() < globalProperties.getNbViewOtpTries()))) {
            if(!otp.getSignBook().getStatus().equals(SignRequestStatus.pending) && otp.isSignature()) {
                return "redirect:/otp-access/completed";
            }
            List<ExternalAuth> externalAuths = signBookService.getExternalAuths(otp, oidcOtpSecurityServices);
            if ((!otp.isSignature() || otp.getAllowedExternalAuths() != null) && session != null
                    && urlId.equals(session.getAttribute(OAuthAuthenticationSuccessHandler.PENDING_OTP_URL))
                    && session.getAttribute(OAuthAuthenticationSuccessHandler.PENDING_OTP_USER) instanceof OAuth2User oidcUser) {
                Object provider = session.getAttribute(OAuthAuthenticationSuccessHandler.PENDING_OTP_PROVIDER);
                boolean allowed = oidcOtpSecurityServices.stream().anyMatch(service -> service.getCode().equals(provider)
                        && externalAuths.contains(service.getExternalAuth()) && otpService.isOidcAllowed(urlId, service.getExternalAuth()));
                String email = oidcUser.getAttribute("email");
                if (!allowed || Boolean.FALSE.equals(oidcUser.getAttribute("email_verified"))
                        || email == null || !email.equalsIgnoreCase(otp.getUser().getEmail())) {
                    clearPendingOidc(session);
                    redirectAttributes.addFlashAttribute("message", new UiMessageDto("error", message("otp.pin.identityMismatch")));
                    return "redirect:/otp-access/first/" + urlId;
                }
                authOtp(model, httpServletRequest, otp, otpRole(otp));
                return "redirect:/otp/signrequests/signbook-redirect/" + otp.getSignBook().getId();
            }
            model.addAttribute("otp", otp);
            model.addAttribute("smsRequired", otpService.isSmsRequired(otp));
            model.addAttribute("enableSms", otpService.getDeliveryChannel(otp));
            model.addAttribute("externalAuths", externalAuths);
            model.addAttribute("pinAllowed", externalAuths.contains(ExternalAuth.sms));
            model.addAttribute("securityServices", oidcOtpSecurityServices.stream()
                    .filter(service -> externalAuths.contains(service.getExternalAuth())).toList());
            httpServletRequest.getSession().setAttribute("after_oauth_redirect", "/otp-access/first/" + urlId);
            httpServletRequest.getSession().setAttribute(OAuth2FailureHandler.AFTER_OAUTH_FAILURE_REDIRECT, "/otp-access/first/" + urlId);
            if("true".equals(httpServletRequest.getParameter("oauth2_cancelled"))) {
                model.addAttribute("message", new UiMessageDto("info", "Authentification FranceConnect annulée. Vous pouvez réessayer ou choisir une autre méthode."));
            }
            model.addAttribute("globalProperties", UiGlobalPropertiesDto.fromGlobalProperties(globalProperties));
            return "otp/signin";
        }
        otp = otpService.getOtpFromDatabase(urlId);
        if (otp != null && !otp.isRevoked()) {
            if (otpService.isRenewalBlocked(otp)) {
                return "redirect:/otp-access/completed";
            }
            model.addAttribute("otp", otp);
            return "otp/expired";
        } else {
            redirectAttributes.addFlashAttribute("errorMsg", """
                    <h5>Lien de signature erroné</h5>
                    <p>Le lien que vous utilisez n’existe plus, merci de contacter le créateur de la demande (son nom est présent dans le premier mail que vous avez reçu).</p>
                    <p>Si cette demande a déjà été signée, vous devriez avoir reçu un email de téléchargement.</p>
                    """);
            return "redirect:/otp-access/error";
        }
    }

    private List<OidcOtpSecurityService> getActiveOidcSecurityServices() {
        return securityServices.stream()
                .filter(OidcOtpSecurityService.class::isInstance)
                .map(OidcOtpSecurityService.class::cast)
                .filter(this::hasClientRegistration)
                .toList();
    }

    private boolean hasClientRegistration(OidcOtpSecurityService securityService) {
        return clientRegistrationRepository != null && clientRegistrationRepository.findByRegistrationId(securityService.getCode()) != null;
    }

    @GetMapping(value = "/completed")
    public String completed() {
        return "otp/completed";
    }

    @GetMapping(value = "/transferred")
    public String transferred() {
        return "otp/transferred";
    }

    @PostMapping(value = "/resend")
    public String resend(@RequestParam String urlId, Model model) {
        if (otpService.hasLostAccess(urlId)) {
            return "redirect:/logged-out?otp=true&unsubscribed=true";
        }
        Otp otp = signBookService.renewOtp(urlId);
        if (otp == null || otp.isRevoked()) {
            return "redirect:/otp-access/first/" + urlId;
        }
        model.addAttribute("otp", otp);
        return "otp/resend";
    }

    @GetMapping(value = "/error")
    public String error(HttpServletRequest httpServletRequest, Model model) {
        if(!StringUtils.hasText((String) model.getAttribute("errorMsg"))) {
            model.addAttribute("errorMsg", httpServletRequest.getSession().getAttribute("errorMsg"));
        }
        return "otp/error";
    }

    @PostMapping(value = "/phone")
    @ResponseBody
    public ResponseEntity<?> phone(@RequestParam String urlId, @RequestParam(defaultValue = "") String phone) {
        Otp otp = otpService.getAndCheckOtpFromDatabase(urlId);
        if (otp == null || !otp.allowsExternalAuth(ExternalAuth.sms)) {
            return ResponseEntity.badRequest().body(message("otp.pin.unavailable"));
        }
        User user = otp.getUser();
        if (otpService.isSmsRequired(otp)) {
            if (!StringUtils.hasText(phone)) {
                phone = otp.getPhoneNumber();
            }
            try {
                Phonenumber.PhoneNumber number = phoneUtil.parse(phone, null);
                PhoneNumberUtil.PhoneNumberType numberType = phoneUtil.getNumberType(number);
                if (!phoneUtil.isValidNumber(number)
                        || (numberType != PhoneNumberUtil.PhoneNumberType.MOBILE
                        && numberType != PhoneNumberUtil.PhoneNumberType.FIXED_LINE_OR_MOBILE)) {
                    return ResponseEntity.badRequest().body(message("otp.pin.invalidPhone"));
                }
                phone = phoneUtil.format(number, PhoneNumberUtil.PhoneNumberFormat.E164);
            } catch (NumberParseException e) {
                return ResponseEntity.badRequest().body(message("otp.pin.invalidPhone"));
            }
            User userTest = userService.getUserByPhone(phone);
            if (userTest != null && !user.getEppn().equals(userTest.getEppn())) {
                return ResponseEntity.badRequest().body(message("otp.pin.phoneAssigned"));
            }
            if (!otp.allowsPhoneChange(globalProperties.getUserCanChangePhone()) && !phone.equals(user.getPhone())) {
                return ResponseEntity.badRequest().body(message("otp.pin.invalidPhone"));
            }
        } else {
            phone = null;
        }
        try {
            boolean sent = otpService.sendOtpCode(urlId, phone);
            Otp deliveredOtp = otpService.getOtpFromDatabase(urlId);
            if (deliveredOtp == null) {
                return ResponseEntity.badRequest().body(message("otp.pin.unavailable"));
            }
            String destination = deliveredOtp.getUser().getEmail();
            String messageKey = "otp.pin.sentEmail";
            if (!sent) {
                messageKey = "otp.pin.alreadySentEmail";
            }
            if (otpService.isSmsRequired(deliveredOtp)) {
                destination = deliveredOtp.getPhoneNumber();
                messageKey = "otp.pin.sentSms";
                if (sent) {
                    userService.updatePhone(user.getEppn(), phone);
                } else {
                    messageKey = "otp.pin.alreadySentSms";
                }
            }
            return ResponseEntity.ok(new org.esupportail.esupsignature.dto.ui.OtpCodeResponseDto(
                    message(messageKey, HtmlUtils.htmlEscape(destination)), otpService.getPinPrefix(deliveredOtp)));
        } catch (EsupSignatureRuntimeException e) {
            logger.error("OTP delivery failed", e);
            return ResponseEntity.internalServerError().body(message("otp.pin.sendFailed"));
        }
    }

    @PostMapping
    public String auth(@RequestParam String urlId, @RequestParam String password, Model model, RedirectAttributes redirectAttributes, HttpServletRequest httpServletRequest) throws EsupSignatureUserException {
        clearSessionAuthentication(httpServletRequest);
        if (otpService.hasLostAccess(urlId)) {
            return "redirect:/logged-out?otp=true&unsubscribed=true";
        }
        Otp otp = otpService.getAndCheckOtpFromDatabase(urlId);
        if (otp == null || !otp.allowsExternalAuth(ExternalAuth.sms)) {
            return "redirect:/otp-access/first/" + urlId;
        }
        HttpSession session = httpServletRequest.getSession(false);
        if (otp.getAllowedExternalAuths() != null && session != null) {
            clearPendingOidc(session);
        }
        OAuth2User pendingUser = session != null
                && session.getAttribute(OAuthAuthenticationSuccessHandler.PENDING_OTP_USER) instanceof OAuth2User oidcUser
                ? oidcUser : null;
        if (pendingUser != null) {
            String email = pendingUser.getAttribute("email");
            if (!urlId.equals(session.getAttribute(OAuthAuthenticationSuccessHandler.PENDING_OTP_URL))
                    || email == null || !email.equalsIgnoreCase(otp.getUser().getEmail())) {
                redirectAttributes.addFlashAttribute("errorMsg", message("otp.pin.identityMismatch"));
                return "redirect:/otp-access/error";
            }
        }
        Boolean testOtp = otpService.checkOtp(urlId, password);
        if (BooleanUtils.isTrue(testOtp)) {
            logger.info("otp success for : " + urlId);
            authOtp(model, httpServletRequest, otp, otpRole(otp));
            return "redirect:/otp/signrequests/signbook-redirect/" + otp.getSignBook().getId();
        }
        redirectAttributes.addFlashAttribute("message", new UiMessageDto("error", message(
                testOtp == null ? "otp.pin.unavailable" : "otp.pin.invalid")));
        return "redirect:/otp-access/first/" + urlId;
    }

    private String message(String key, Object... arguments) {
        return messageSource.getMessage(key, arguments, LocaleContextHolder.getLocale());
    }

    @GetMapping(value = "/oauth2")
    public String oauth2Error(
            @RequestParam(required = false) String error,
            @RequestParam(required = false) String error_description,
            @RequestParam(required = false) String internal_error,
            @RequestParam(required = false) String state,
            Model model) {
        logger.warn("OAuth2/OIDC error received - error: {}, description: {}, internal_error: {}, state: {}", error, error_description, internal_error, state);
        model.addAttribute("oauth2Error", error);
        model.addAttribute("oauth2ErrorDescription", error_description);
        model.addAttribute("oauth2InternalError", internal_error);
        model.addAttribute("oauth2State", state);
        boolean oauth2SessionUnavailable = internal_error != null
                && ("[" + OAuth2FailureHandler.AUTHORIZATION_REQUEST_NOT_FOUND + "]").equals(internal_error.trim());
        model.addAttribute("oauth2SessionUnavailable", oauth2SessionUnavailable);
        String errorMessage;
        if (oauth2SessionUnavailable) {
            errorMessage = message("otp.oauth2.sessionUnavailable");
        } else if (StringUtils.hasText(internal_error)) {
            errorMessage = internal_error;
        } else {
            errorMessage = mapOAuth2ErrorToMessage(error);
        }
        model.addAttribute("errorMessage", errorMessage);
        return "otp/oauth2-error";
    }

    public String oauth2Error(String error, String error_description, String state, Model model) {
        return oauth2Error(error, error_description, null, state, model);
    }

    private String mapOAuth2ErrorToMessage(String error) {
        if (error == null) {
            return "Une erreur inconnue s'est produite lors de l'authentification.";
        }
        return switch (error) {
            case "access_denied" -> "Votre authentification n'a pas pu être complétée. Veuillez vérifier vos informations et réessayer, ou choisir un autre mode de connexion.";
            case "invalid_request" -> "La connexion via ce service d'authentification n'est pas disponible. Veuillez choisir un autre mode de connexion ou contacter le support.";
            case "invalid_scope" -> "La connexion via ce service d'authentification n'est pas disponible. Veuillez choisir un autre mode de connexion ou contacter le support.";
            case "invalid_client" -> "La connexion via ce service d'authentification n'est pas disponible. Veuillez choisir un autre mode de connexion ou contacter le support.";
            case "unauthorized_client" -> "La connexion via ce service d'authentification n'est pas disponible. Veuillez choisir un autre mode de connexion ou contacter le support.";
            case "server_error" -> "Le service d'authentification rencontre un problème technique. Veuillez réessayer ou choisir un autre mode de connexion.";
            case "temporarily_unavailable" -> "Le service d'authentification est temporairement indisponible. Veuillez réessayer dans quelques instants ou choisir un autre mode de connexion.";
            case "unsupported_response_type" -> "La connexion via ce service d'authentification n'est pas disponible. Veuillez choisir un autre mode de connexion ou contacter le support.";
            case "unsupported_grant_type" -> "La connexion via ce service d'authentification n'est pas disponible. Veuillez choisir un autre mode de connexion ou contacter le support.";
            default -> "Une erreur s'est produite lors de l'authentification. Veuillez réessayer ou choisir un autre mode de connexion.";
        };
    }

    private void clearSessionAuthentication(HttpServletRequest request) {
        SecurityContextHolder.getContext().setAuthentication(new AnonymousAuthenticationToken("otp", "anonymousUser",
                List.of(new SimpleGrantedAuthority("ROLE_ANONYMOUS"))));
        HttpSession session = request.getSession(false);
        if (session != null) {
            session.removeAttribute(SPRING_SECURITY_CONTEXT_KEY);
        }
    }

    private void clearPendingOidc(HttpSession session) {
        session.removeAttribute(OAuthAuthenticationSuccessHandler.PENDING_OTP_USER);
        session.removeAttribute(OAuthAuthenticationSuccessHandler.PENDING_OTP_PROVIDER);
        session.removeAttribute(OAuthAuthenticationSuccessHandler.PENDING_OTP_URL);
    }

    private String otpRole(Otp otp) {
        if (otp.isSignature()) {
            return "ROLE_OTP";
        }
        return "ROLE_OTP_VIEWER";
    }

    private void authOtp(Model model, HttpServletRequest httpServletRequest, Otp otp, String role) {
        User user = otp.getUser();
        HttpSession previousSession = httpServletRequest.getSession(false);
        List<SimpleGrantedAuthority> authorities = List.of(new SimpleGrantedAuthority(role));
        Authentication authentication;
        String securityServiceName;
        if (previousSession != null
                && previousSession.getAttribute(OAuthAuthenticationSuccessHandler.PENDING_OTP_USER) instanceof OAuth2User oidcUser
                && previousSession.getAttribute(OAuthAuthenticationSuccessHandler.PENDING_OTP_PROVIDER) instanceof String provider) {
            String name = oidcUser.getAttribute("family_name");
            if (!StringUtils.hasText(name)) {
                name = oidcUser.getAttribute("usual_name");
            }
            userService.createUser(oidcUser.getName(), name, oidcUser.getAttribute("given_name"),
                    oidcUser.getAttribute("email"), UserType.external, false);
            authentication = new OAuth2AuthenticationToken(oidcUser, authorities, provider);
            securityServiceName = provider;
        } else {
            authentication = new UsernamePasswordAuthenticationToken(user.getEppn(), null, authorities);
            securityServiceName = "sms";
        }
        if (previousSession != null) {
            previousSession.invalidate();
        }
        HttpSession session = httpServletRequest.getSession(true);
        session.setAttribute(OtpService.AUTHENTICATED_OTP_URL, otp.getUrlId());
        session.setAttribute("securityServiceName", securityServiceName);
        SecurityContext securityContext = SecurityContextHolder.createEmptyContext();
        securityContext.setAuthentication(authentication);
        SecurityContextHolder.setContext(securityContext);
        session.setAttribute(SPRING_SECURITY_CONTEXT_KEY, securityContext);
        model.addAttribute("user", user);
        model.addAttribute("authUser", user);
    }

}
