package org.esupportail.esupsignature.config;

import java.util.Locale;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Controller;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.servlet.LocaleResolver;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class I18nConfigTest {

    private final I18nConfig i18nConfig = new I18nConfig();

    @Test
    void frenchIsTheDefaultAndLanguageChoicePersistsInCookie() throws Exception {
        LocaleResolver localeResolver = i18nConfig.localeResolver();
        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new LocaleTestController())
                .setLocaleResolver(localeResolver)
                .addInterceptors(i18nConfig.localeChangeInterceptor())
                .build();

        mockMvc.perform(MockMvcRequestBuilders.get("/test/locale"))
                .andExpect(status().isOk())
                .andExpect(content().string("fr"));

        Cookie localeCookie = mockMvc.perform(MockMvcRequestBuilders.get("/test/locale").param("lang", "en"))
                .andExpect(status().isOk())
                .andExpect(content().string("en"))
                .andExpect(cookie().value("ESUP_SIGNATURE_LOCALE", "en"))
                .andReturn()
                .getResponse()
                .getCookie("ESUP_SIGNATURE_LOCALE");

        assertThat(localeCookie).isNotNull();
        assertThat(localeCookie.isHttpOnly()).isTrue();
        assertThat(localeCookie.getMaxAge()).isEqualTo(365 * 24 * 60 * 60);

        mockMvc.perform(MockMvcRequestBuilders.get("/test/locale").cookie(localeCookie))
                .andExpect(status().isOk())
                .andExpect(content().string("en"));

        mockMvc.perform(MockMvcRequestBuilders.get("/test/locale").cookie(localeCookie).param("lang", "de"))
                .andExpect(status().isOk())
                .andExpect(content().string("en"));
    }

    @Controller
    private static class LocaleTestController {

        @GetMapping(value = "/test/locale", produces = MediaType.TEXT_PLAIN_VALUE)
        @ResponseBody
        public String locale(Locale locale) {
            return locale.getLanguage();
        }
    }
}
