package org.esupportail.esupsignature.dssclient.service;

import com.fasterxml.jackson.databind.JsonNode;
import eu.europa.esig.dss.alert.exception.AlertException;
import org.esupportail.esupsignature.dssclient.exception.DssClientSignatureException;
import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.concurrent.TimeoutException;

@Service
public class DssClientErrorMessageResolver {

    private static final String MESSAGE_PREFIX = "dssclient.error.";
    private static final String GENERIC_ERROR_CODE = "generic";
    private static final Pattern VALID_ERROR_CODE = Pattern.compile("[a-z0-9._-]{1,80}");

    private static final Map<String, String> LEGACY_MESSAGE_CODES = Map.ofEntries(
            Map.entry("the user has cancelled the operation", "user.cancel"),
            Map.entry("the provided product is not supported by this version of esup-dss-client", "unsupported.product"),
            Map.entry("the product adapter did not return any token", "no.token"),
            Map.entry("no token id was returned after having registered the token", "no.token.id"),
            Map.entry("no product was found", "no.product.found"),
            Map.entry("there is no registered token for the given token id", "unknown.token.id"),
            Map.entry("no key was retrieved from the given token", "no.key"),
            Map.entry("no card or certificate key was found", "no.card.or.key"),
            Map.entry("no card or certificate key found", "no.card.or.key"),
            Map.entry("cannot automatically select key because of missing or invalid key filter", "cannot.select.key"),
            Map.entry("no key was selected by the user", "no.key.selected"),
            Map.entry("no response returned from the flow", "no.response"),
            Map.entry("user wants to go backward in the flow operations", "back")
    );

    private final MessageSource messageSource;

    public DssClientErrorMessageResolver(MessageSource messageSource) {
        this.messageSource = messageSource;
    }

    public DssClientSignatureException toException(JsonNode message, String expectedType) {
        return toException(message, expectedType, List.of());
    }

    public DssClientSignatureException toException(JsonNode message, String expectedType, List<String> documentNames) {
        Integer failedIndex = readFailedIndex(message);
        String failedDocumentName = null;
        if (failedIndex != null && failedIndex < documentNames.size()) {
            failedDocumentName = documentNames.get(failedIndex);
        }
        String type = message.path("type").asText();
        if ("session_expired".equals(type)) {
            return exception("timeout", null, failedIndex, failedDocumentName);
        }
        if ("user_cancel".equals(type)) {
            return exception("user.cancel", null, failedIndex, failedDocumentName);
        }
        if ("error".equals(type)) {
            String technicalDetail = message.path("errorMessage").asText(null);
            String errorCode = readErrorCode(message, technicalDetail);
            return exception(errorCode, technicalDetail, failedIndex, failedDocumentName);
        }
        String technicalDetail = "Expected message type " + expectedType + ", received " + type;
        return exception("unexpected.response", technicalDetail, failedIndex, failedDocumentName);
    }

    public Exception resolveServerError(Exception error) {
        if (error instanceof DssClientSignatureException) {
            return error;
        }
        Throwable cause = error;
        while (cause != null) {
            if (cause instanceof AlertException) {
                String detail = cause.getMessage();
                String normalized = "";
                if (detail != null) {
                    normalized = detail.toLowerCase(Locale.ROOT);
                }
                String code = "signature.alert";
                if (normalized.contains("expired certificate found")) {
                    code = "certificate.expired";
                } else if (normalized.contains("revoked/suspended certificate(s) detected")) {
                    code = "certificate.revoked";
                } else if (normalized.contains("not yet valid certificate found")) {
                    code = "certificate.not-yet-valid";
                }
                return exception(code, detail, null, null);
            }
            if (cause instanceof org.esupportail.esupsignature.exception.EsupSignatureRuntimeException
                    && "protocol.invalid".equals(cause.getMessage())) {
                return exception("protocol.invalid", null, null, null);
            }
            if (cause instanceof TimeoutException) {
                return exception("timeout", cause.getMessage(), null, null);
            }
            cause = cause.getCause();
        }
        return error;
    }

    private Integer readFailedIndex(JsonNode message) {
        JsonNode failedIndex = message.get("failedIndex");
        if (failedIndex == null || !failedIndex.canConvertToInt() || failedIndex.intValue() < 0) {
            return null;
        }
        return failedIndex.intValue();
    }

    private String readErrorCode(JsonNode message, String technicalDetail) {
        String errorCode = message.path("errorCode").asText(null);
        if (StringUtils.hasText(errorCode)) {
            String normalizedCode = errorCode.trim().toLowerCase(Locale.ROOT);
            if (VALID_ERROR_CODE.matcher(normalizedCode).matches()) {
                return normalizedCode;
            }
            return GENERIC_ERROR_CODE;
        }
        if (!StringUtils.hasText(technicalDetail)) {
            return GENERIC_ERROR_CODE;
        }
        return LEGACY_MESSAGE_CODES.getOrDefault(normalizeLegacyMessage(technicalDetail), GENERIC_ERROR_CODE);
    }

    private String normalizeLegacyMessage(String message) {
        return message.trim()
                .toLowerCase(Locale.ROOT)
                .replaceFirst("[.!]+$", "")
                .trim();
    }

    private DssClientSignatureException exception(String errorCode, String technicalDetail,
                                                   Integer failedIndex, String failedDocumentName) {
        Locale locale = LocaleContextHolder.getLocale();
        String genericMessage = messageSource.getMessage(MESSAGE_PREFIX + GENERIC_ERROR_CODE, null, locale);
        String userMessage = messageSource.getMessage(MESSAGE_PREFIX + errorCode, null, genericMessage, locale);
        if (StringUtils.hasText(failedDocumentName)) {
            userMessage = messageSource.getMessage(
                    MESSAGE_PREFIX + "batch.failed-document",
                    new Object[]{userMessage, failedDocumentName},
                    userMessage,
                    locale);
        }
        return new DssClientSignatureException(
                errorCode, userMessage, technicalDetail, failedIndex, failedDocumentName);
    }
}
