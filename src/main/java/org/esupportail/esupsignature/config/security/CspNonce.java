package org.esupportail.esupsignature.config.security;

import jakarta.servlet.http.HttpServletRequest;

import java.security.SecureRandom;
import java.util.Base64;

public final class CspNonce {

    private static final String REQUEST_ATTRIBUTE = CspNonce.class.getName();
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private CspNonce() {
    }

    public static String create(HttpServletRequest request) {
        byte[] randomBytes = new byte[18];
        SECURE_RANDOM.nextBytes(randomBytes);
        String nonce = Base64.getEncoder().encodeToString(randomBytes);
        request.setAttribute(REQUEST_ATTRIBUTE, nonce);
        return nonce;
    }

    public static String get(HttpServletRequest request) {
        Object nonce = request.getAttribute(REQUEST_ATTRIBUTE);
        return nonce instanceof String ? (String) nonce : null;
    }
}
