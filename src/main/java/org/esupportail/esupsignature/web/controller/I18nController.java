package org.esupportail.esupsignature.web.controller;

import java.util.Locale;
import java.util.Map;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.esupportail.esupsignature.service.I18nMessageService;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ResponseBody;

@Controller
public class I18nController {

    private static final MediaType JAVASCRIPT_MEDIA_TYPE = MediaType.parseMediaType("application/javascript");

    private final I18nMessageService i18nMessageService;

    private final ObjectMapper objectMapper;

    public I18nController(I18nMessageService i18nMessageService, ObjectMapper objectMapper) {
        this.i18nMessageService = i18nMessageService;
        this.objectMapper = objectMapper;
    }

    @GetMapping(value = "/i18n/messages.js", produces = "application/javascript")
    @ResponseBody
    public ResponseEntity<String> messages(Locale locale) throws JsonProcessingException {
        Map<String, String> messages = i18nMessageService.messages(locale);

        String body = "globalThis.esupLocale = " + objectMapper.writeValueAsString(locale.getLanguage()) + ";\n"
                + "globalThis.esupMessages = Object.freeze(" + objectMapper.writeValueAsString(messages) + ");\n"
                + "globalThis.esupMessage = (key, fallback = key) => globalThis.esupMessages[key] ?? fallback;\n";

        return ResponseEntity.ok()
                .contentType(JAVASCRIPT_MEDIA_TYPE)
                .cacheControl(CacheControl.noCache().cachePrivate())
                .header(HttpHeaders.CONTENT_LANGUAGE, locale.toLanguageTag())
                .body(body);
    }
}
