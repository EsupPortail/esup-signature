package org.esupportail.esupsignature.web.controller.admin;

import org.esupportail.esupsignature.config.ldap.LdapProperties;
import org.esupportail.esupsignature.config.security.oidc.OidcUserProperties;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class FormFieldSuggestionsTest {
    @Test
    void listsConfiguredKeysWithoutRequiringUserData() {
        LdapProperties ldapProperties = new LdapProperties();
        ldapProperties.setCustomAttributes(List.of("employeeCode", "mail"));
        OidcUserProperties oidcUserProperties = new OidcUserProperties();
        oidcUserProperties.setAttributesEnabled(true);
        OidcUserProperties.Service campus = new OidcUserProperties.Service();
        campus.setAttributesClaims(Map.of("titre", "position"));
        OidcUserProperties.Service association = new OidcUserProperties.Service();
        association.setAttributesClaims(Map.of("titre", "title", "fonction", "role"));
        oidcUserProperties.setServices(Map.of("campus", campus, "association", association));
        FormAdminController controller = new FormAdminController(null, null, null, null, null, null, null, null, null, null,
                ldapProperties, oidcUserProperties);
        Map<String, Set<String>> suggestions = ReflectionTestUtils.invokeMethod(controller, "getFieldAttributeSuggestions");
        assertThat(suggestions.get("default:system")).containsExactly("counter", "currentStepNumber", "currentUser", "date",
                "dateTime", "day", "id", "month", "signDate", "stepUsers", "time", "year");
        assertThat(suggestions.get("ldap:person")).contains("mail", "employeeCode");
        assertThat(suggestions.get("ldap:organizationalUnit")).contains("description").doesNotContain("employeeCode");
        assertThat(suggestions.get("oidc:claims")).containsExactly("fonction", "titre");
        oidcUserProperties.setAttributesEnabled(false);
        suggestions = ReflectionTestUtils.invokeMethod(controller, "getFieldAttributeSuggestions");
        assertThat(suggestions.get("oidc:claims")).isEmpty();
    }
}
