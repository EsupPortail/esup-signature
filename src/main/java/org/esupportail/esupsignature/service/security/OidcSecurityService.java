package org.esupportail.esupsignature.service.security;

import org.esupportail.esupsignature.entity.enums.ExternalAuth;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;

import java.net.URI;
import java.util.Map;

public interface OidcSecurityService extends SecurityService {
    String getLogoutUrl();

    default String getPostLogoutRedirectUrl(String applicationRootUrl) {
        String loggedOutUrl = getLoggedOutUrl();
        if (URI.create(loggedOutUrl).isAbsolute()) {
            return loggedOutUrl;
        }
        return applicationRootUrl.replaceAll("/+$", "") + "/" + loggedOutUrl.replaceAll("^/+", "");
    }

    ExternalAuth getExternalAuth();
    SignatureAlgorithm getSignatureAlgorithm();
    Map<String, Object> getAdditionalAuthorizationParameters();
}
