package org.esupportail.esupsignature.dssclient.service;

import eu.europa.esig.dss.alert.exception.AlertException;
import org.esupportail.esupsignature.dssclient.exception.DssClientSignatureException;
import org.junit.jupiter.api.Test;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.context.support.ResourceBundleMessageSource;

import java.util.Locale;
import java.util.concurrent.TimeoutException;

import static org.assertj.core.api.Assertions.assertThat;

class DssClientErrorMessageResolverTest {

    @Test
    void busyMessagesDescribeTemporaryUnavailabilityInEveryLanguage() {
        ResourceBundleMessageSource messageSource = new ResourceBundleMessageSource();
        messageSource.setBasename("i18n/messages");
        messageSource.setDefaultEncoding("UTF-8");
        messageSource.setFallbackToSystemLocale(false);
        for (Locale locale : java.util.List.of(Locale.FRENCH, Locale.ENGLISH, Locale.forLanguageTag("es"))) {
            String expected = "Le poste est temporairement indisponible. Réessayez ultérieurement.";
            if (Locale.ENGLISH.equals(locale)) {
                expected = "The workstation is temporarily unavailable. Please try again later.";
            } else if ("es".equals(locale.getLanguage())) {
                expected = "El equipo no está disponible temporalmente. Vuelva a intentarlo más tarde.";
            }
            assertThat(messageSource.getMessage("dssclient.error.client.busy", null, locale)).isEqualTo(expected);
            assertThat(messageSource.getMessage("dssclient.manage.client.busy", null, locale)).isEqualTo(expected);
        }
    }

    @Test
    void serverAlertsProvideTranslatedTitleAndOriginalDetail() {
        ResourceBundleMessageSource messageSource = new ResourceBundleMessageSource();
        messageSource.setBasename("i18n/messages");
        messageSource.setDefaultEncoding("UTF-8");
        messageSource.setFallbackToSystemLocale(false);
        DssClientErrorMessageResolver resolver = new DssClientErrorMessageResolver(messageSource);
        Locale previousLocale = LocaleContextHolder.getLocale();
        LocaleContextHolder.setLocale(Locale.FRENCH);
        try {
            assertAlert(resolver, "Expired certificate found. [The signing certificate has expired]",
                    "certificate.expired", "Votre certificat de signature est expiré. Sélectionnez un certificat valide.");
            assertAlert(resolver, "Revoked/Suspended certificate(s) detected.",
                    "certificate.revoked", "Votre certificat de signature est révoqué ou suspendu. Sélectionnez un autre certificat.");
            assertAlert(resolver, "Not yet valid certificate found.",
                    "certificate.not-yet-valid", "Votre certificat de signature n’est pas encore valide.");
            assertAlert(resolver, "Revocation data is missing for one or more certificate(s).",
                    "signature.alert", "Le certificat ou les conditions de signature ne permettent pas de signer ce document. Consultez les détails techniques.");
            Exception timeout = resolver.resolveServerError(new RuntimeException(new TimeoutException()));
            assertThat(timeout).isInstanceOf(DssClientSignatureException.class);
            assertThat(((DssClientSignatureException) timeout).getErrorCode()).isEqualTo("timeout");
            Exception unexpected = new IllegalStateException("unexpected");
            assertThat(resolver.resolveServerError(unexpected)).isSameAs(unexpected);
            assertThat(resolver.resolveServerError(timeout)).isSameAs(timeout);
        } finally {
            LocaleContextHolder.setLocale(previousLocale);
        }
    }

    @Test
    void localSigningErrorsAndSessionExpirationHaveTranslatedMessages() {
        ResourceBundleMessageSource messageSource = new ResourceBundleMessageSource();
        messageSource.setBasename("i18n/messages");
        messageSource.setDefaultEncoding("UTF-8");
        DssClientErrorMessageResolver resolver = new DssClientErrorMessageResolver(messageSource);
        com.fasterxml.jackson.databind.ObjectMapper objectMapper = new com.fasterxml.jackson.databind.ObjectMapper();
        for (String code : java.util.List.of("protocol.invalid", "protocol.unsupported", "session.invalid", "documents.mismatch",
                "mode.unknown", "mode.unavailable", "client.busy", "command.replay_conflict")) {
            DssClientSignatureException exception = resolver.toException(objectMapper.createObjectNode()
                    .put("type", "error").put("errorCode", code), "certificate_response");
            assertThat(exception.getErrorCode()).isEqualTo(code);
            assertThat(exception.getMessage()).isNotBlank().doesNotContain("dssclient.error.");
        }
        assertThat(resolver.toException(objectMapper.createObjectNode().put("type", "session_expired"), "certificate_response")
                .getErrorCode()).isEqualTo("timeout");
        assertThat(((DssClientSignatureException) resolver.resolveServerError(
                new org.esupportail.esupsignature.exception.EsupSignatureRuntimeException("protocol.invalid")))
                .getErrorCode()).isEqualTo("protocol.invalid");
    }

    private void assertAlert(DssClientErrorMessageResolver resolver, String detail, String code, String title) {
        Exception result = resolver.resolveServerError(new RuntimeException(new AlertException(detail)));
        assertThat(result).isInstanceOf(DssClientSignatureException.class);
        DssClientSignatureException exception = (DssClientSignatureException) result;
        assertThat(exception.getErrorCode()).isEqualTo(code);
        assertThat(exception.getMessage()).isEqualTo(title);
        assertThat(exception.getTechnicalDetail()).isEqualTo(detail);
    }
}
