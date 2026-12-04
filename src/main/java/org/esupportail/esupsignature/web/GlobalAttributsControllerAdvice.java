package org.esupportail.esupsignature.web;

import jakarta.annotation.PostConstruct;
import jakarta.servlet.ServletContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.dssclient.service.DssClientConnectionRegistry;
import org.esupportail.esupsignature.dto.ui.global.UiCountersDto;
import org.esupportail.esupsignature.dto.ui.global.UiDataDto;
import org.esupportail.esupsignature.dto.ui.global.UiGlobalPropertiesDto;
import org.esupportail.esupsignature.entity.User;
import org.esupportail.esupsignature.entity.enums.ShareType;
import org.esupportail.esupsignature.entity.enums.SignLevel;
import org.esupportail.esupsignature.entity.enums.SignType;
import org.esupportail.esupsignature.service.UserService;
import org.esupportail.esupsignature.service.SignTextpartPrefillService;
import org.esupportail.esupsignature.service.UserShareService;
import org.esupportail.esupsignature.service.ui.UiFetchService;
import org.esupportail.esupsignature.service.security.otp.OtpService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

import java.time.Duration;
import java.util.Arrays;
import java.util.Comparator;

@ControllerAdvice(basePackages = {"org.esupportail.esupsignature.web.controller"})
@EnableConfigurationProperties(GlobalProperties.class)
public class GlobalAttributsControllerAdvice {

    private static final Logger logger = LoggerFactory.getLogger(GlobalAttributsControllerAdvice.class);

    private final SignTextpartPrefillService signTextpartPrefillService;
    private final GlobalProperties globalProperties;
    private final UserShareService userShareService;
    private final UserService userService;
    private final ServletContext servletContext;
    private final UiFetchService uiFetchService;
    private final DssClientConnectionRegistry dssClientConnectionRegistry;

    private final OtpService otpService;

    public GlobalAttributsControllerAdvice(GlobalProperties globalProperties, UserShareService userShareService, UserService userService,
                                           ServletContext servletContext,
                                           UiFetchService uiFetchService,
                                           DssClientConnectionRegistry dssClientConnectionRegistry, SignTextpartPrefillService signTextpartPrefillService, OtpService otpService) {
        this.otpService = otpService;
        this.signTextpartPrefillService = signTextpartPrefillService;
        this.globalProperties = globalProperties;
        this.userShareService = userShareService;
        this.userService = userService;
        this.servletContext = servletContext;
        this.uiFetchService = uiFetchService;
        this.dssClientConnectionRegistry = dssClientConnectionRegistry;
    }

    @Value("${spring.session.timeout:#{null}}")
    private Duration sessionTimeout;

    @PostConstruct
    public void init() {
        if (sessionTimeout == null) {
            int defaultTimeoutMinutes = servletContext.getSessionTimeout();
            sessionTimeout = Duration.ofMinutes(defaultTimeoutMinutes);
        }
        logger.info("Session timeout is set to " + sessionTimeout.toMinutes() + " min");
    }

    @ModelAttribute
    public void globalAttributes(@ModelAttribute("userEppn") String userEppn, @ModelAttribute("authUserEppn") String authUserEppn, Model model, HttpServletRequest httpServletRequest) {
        model.addAttribute("userDocumentationUrl", globalProperties.getUserDocumentationUrl());
        String path = httpServletRequest.getServletPath();
        if ("GET".equals(httpServletRequest.getMethod())
                && (path.startsWith("/user/signrequests") || path.startsWith("/user/signbooks")
                    || path.startsWith("/user/wizard"))) {
            model.addAttribute("signTextpartPrefills", signTextpartPrefillService.resolve(authUserEppn));
        }
        model.addAttribute("otpService", otpService);
        model.addAttribute("navbarDark", Boolean.TRUE.equals(globalProperties.getNavbarDark()));
        HttpSession httpSession = httpServletRequest.getSession();
        httpSession.setMaxInactiveInterval((int) sessionTimeout.toSeconds());
        if(userEppn != null) {
            User user = userService.getFullUserByEppn(userEppn);
            if(user == null) {
                logger.error("user {} not found", userEppn);
                return;
            }
            UiGlobalPropertiesDto myGlobalProperties = uiFetchService.buildUiGlobalProperties(userEppn);
            UiCountersDto uiCounters = uiFetchService.buildGlobalUiCounters(userEppn, authUserEppn);
            UiDataDto.UiConfigDto uiConfig = uiFetchService.buildUiConfig(userEppn, httpSession.getMaxInactiveInterval());
            model.addAttribute("user", user);
            model.addAttribute("authUser", userService.getByEppn(authUserEppn));
            model.addAttribute("keystoreFileName", user.getKeystoreFileName());
            model.addAttribute("userImagesIds", user.getSignImagesIds());
            model.addAttribute("hasConnectedDssClient", !dssClientConnectionRegistry.findConnectedDevices(userEppn).isEmpty());
            model.addAttribute("suUsers", userShareService.getSuUsers(authUserEppn));
            model.addAttribute("isOneSignShare", userShareService.isOneShareByType(userEppn, authUserEppn, ShareType.sign));
            model.addAttribute("isOneReadShare", userShareService.isOneShareByType(userEppn, authUserEppn, ShareType.read));
            model.addAttribute("managedWorkflowsSize",  uiCounters.managedWorkflowsSize());
            model.addAttribute("isRoleManager", uiCounters.isRoleManager());
            model.addAttribute("infiniteScrolling", uiConfig.infiniteScrolling());
            model.addAttribute("validationToolsEnabled", uiConfig.validationToolsEnabled());
            model.addAttribute("globalProperties", myGlobalProperties);
            model.addAttribute("enableSms", uiConfig.enableSms());
            model.addAttribute("smsRequired", uiConfig.smsRequired());
            if (uiConfig.profile() != null) {
                model.addAttribute("profile", uiConfig.profile());
            }
            model.addAttribute("versionApp", uiConfig.versionApp());
            model.addAttribute("signTypes", Arrays.stream(SignType.values()).sorted(Comparator.comparingInt(SignType::getValue).reversed()).toList());
            model.addAttribute("signLevels", Arrays.stream(SignLevel.values()).sorted(Comparator.comparingInt(SignLevel::getValue)).toList());

            model.addAttribute("nbSignRequests", uiCounters.nbSignRequests());
            model.addAttribute("nbToSign", uiCounters.nbToSign());
            model.addAttribute("certificatProblem", uiCounters.certificatProblem());
        }
        model.addAttribute("maxInactiveInterval", httpSession.getMaxInactiveInterval());
        model.addAttribute("applicationEmail", globalProperties.getApplicationEmail());
    }


}
