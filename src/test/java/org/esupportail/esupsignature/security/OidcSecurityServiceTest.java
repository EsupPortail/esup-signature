package org.esupportail.esupsignature.security;

import org.esupportail.esupsignature.config.security.oidc.OidcUserProperties;
import org.esupportail.esupsignature.service.security.oauth.ConfiguredOidcUserSecurityService;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class OidcSecurityServiceTest {

    @Test
    void buildsAbsolutePostLogoutRedirectUrlFromApplicationRoot() {
        OidcUserProperties.Service properties = new OidcUserProperties.Service();
        ConfiguredOidcUserSecurityService securityService =
                new ConfiguredOidcUserSecurityService("cas-oidc", properties, null);

        assertEquals("https://signature.example.org/logged-out",
                securityService.getPostLogoutRedirectUrl("https://signature.example.org/"));
    }

    @Test
    void preservesConfiguredAbsolutePostLogoutRedirectUrl() {
        OidcUserProperties.Service properties = new OidcUserProperties.Service();
        properties.setLoggedOutUrl("https://signature.example.org/custom-logout");
        ConfiguredOidcUserSecurityService securityService =
                new ConfiguredOidcUserSecurityService("cas-oidc", properties, null);

        assertEquals("https://signature.example.org/custom-logout",
                securityService.getPostLogoutRedirectUrl("https://ignored.example.org"));
    }
}
