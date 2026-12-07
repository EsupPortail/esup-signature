package org.esupportail.esupsignature.web;

import jakarta.servlet.http.HttpServletRequest;
import org.esupportail.esupsignature.config.GlobalProperties;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.esupportail.esupsignature.service.utils.RgaaAuditService;
import java.io.IOException;

@ControllerAdvice(basePackages = "org.esupportail.esupsignature.web")
public class PageControllerAdvice {
    private final RgaaAuditService rgaaAuditService;
    private final GlobalProperties globalProperties;

    public PageControllerAdvice(RgaaAuditService rgaaAuditService, GlobalProperties globalProperties) {
        this.rgaaAuditService = rgaaAuditService;
        this.globalProperties = globalProperties;
    }

    @ModelAttribute("navbarDark")
    public boolean navbarDark() {
        return Boolean.TRUE.equals(globalProperties.getNavbarDark());
    }

    @ModelAttribute("rgaaConformityStatus")
    public String rgaaConformityStatus() {
        try {
            return rgaaAuditService.declarationStatus();
        } catch (IOException | IllegalArgumentException e) {
            org.slf4j.LoggerFactory.getLogger(PageControllerAdvice.class).warn("rgaa.declaration", e);
            return "noncompliant";
        }
    }

    @ModelAttribute("pageTitleKey")
    public String pageTitleKey(HttpServletRequest request) {
        String uri = request.getRequestURI();
        if ("/".equals(uri) || "/logged-out".equals(uri)) {
            return "page.title.login";
        } else if ("/rgpd".equals(uri)) {
            return "footer.personalData";
        } else if ("/rgaa".equals(uri)) {
            return "rgaa.declaration.title";
        } else if ("/rgaa/rapport".equals(uri)) {
            return "rgaa.report.title";
        } else if ("/plan-du-site".equals(uri)) {
            return "siteMap.title";
        } else if (uri.startsWith("/admin/rgaa")) {
            return "rgaa.title";
        } else if (uri.startsWith("/user/users")) {
            return "nav.userSettings";
        } else if (uri.startsWith("/user/signbooks")) {
            return "page.title.signbooks";
        } else if (uri.startsWith("/user/signrequests")) {
            return "page.title.signrequest";
        } else if ("/user".equals(uri) || "/user/".equals(uri)) {
            return "nav.home";
        }
        return null;
    }

    @ModelAttribute("currentUri")
    public String currentUri(HttpServletRequest request) {
        String currentUri = request.getRequestURI();
        if (request.getQueryString() != null && !request.getQueryString().isBlank()) {
            currentUri += "?" + request.getQueryString();
        }
        return currentUri;
    }
}
