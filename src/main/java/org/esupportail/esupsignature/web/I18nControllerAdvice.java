package org.esupportail.esupsignature.web;

import jakarta.servlet.http.HttpServletRequest;
import org.esupportail.esupsignature.config.security.CspNonce;

import java.util.Locale;
import java.util.Map;

import org.esupportail.esupsignature.service.I18nMessageService;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

@ControllerAdvice(basePackages = "org.esupportail.esupsignature.web.controller", assignableTypes = IndexController.class)
public class I18nControllerAdvice {

    private final I18nMessageService i18nMessageService;

    public I18nControllerAdvice(I18nMessageService i18nMessageService) {
        this.i18nMessageService = i18nMessageService;
    }

    @ModelAttribute("i18nScriptNonce")
    public String scriptNonce(HttpServletRequest request) {
        String nonce = CspNonce.get(request);
        if (nonce == null) {
            nonce = CspNonce.create(request);
        }
        return nonce;
    }

    @ModelAttribute("esupMessages")
    public Map<String, String> messages(Locale locale) {
        return i18nMessageService.messages(locale);
    }
}
