package org.esupportail.esupsignature.config;

import java.time.Duration;
import java.util.Locale;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.LocaleResolver;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.i18n.CookieLocaleResolver;
import org.springframework.web.servlet.i18n.LocaleChangeInterceptor;

@Configuration
public class I18nConfig implements WebMvcConfigurer {

    @Bean
    public LocaleResolver localeResolver() {
        CookieLocaleResolver localeResolver = new CookieLocaleResolver("ESUP_SIGNATURE_LOCALE");
        localeResolver.setDefaultLocale(Locale.FRENCH);
        localeResolver.setCookieMaxAge(Duration.ofDays(365));
        localeResolver.setCookieHttpOnly(true);
        localeResolver.setCookieSameSite("Lax");
        return localeResolver;
    }

    @Bean
    public LocaleChangeInterceptor localeChangeInterceptor() {
        LocaleChangeInterceptor localeChangeInterceptor = new SupportedLocaleChangeInterceptor();
        localeChangeInterceptor.setParamName("lang");
        localeChangeInterceptor.setHttpMethods("GET");
        localeChangeInterceptor.setIgnoreInvalidLocale(true);
        return localeChangeInterceptor;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(localeChangeInterceptor());
    }

    private static class SupportedLocaleChangeInterceptor extends LocaleChangeInterceptor {

        @Override
        protected Locale parseLocaleValue(String localeValue) {
            Locale locale = super.parseLocaleValue(localeValue);
            if (locale == null) {
                throw new IllegalArgumentException("Locale must not be empty");
            }
            return switch (locale.getLanguage()) {
                case "fr" -> Locale.FRENCH;
                case "en" -> Locale.ENGLISH;
                case "es" -> Locale.forLanguageTag("es");
                default -> throw new IllegalArgumentException("Unsupported locale: " + localeValue);
            };
        }
    }
}
