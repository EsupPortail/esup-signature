package org.esupportail.esupsignature.service;

import org.esupportail.esupsignature.config.*;
import org.esupportail.esupsignature.entity.User;
import org.esupportail.esupsignature.repository.UserRepository;
import org.esupportail.esupsignature.service.ldap.LdapPersonService;
import org.esupportail.esupsignature.service.ldap.entry.PersonLdap;
import org.esupportail.esupsignature.service.security.oauth.OidcAttributeService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.support.StaticMessageSource;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class SignTextpartPrefillServiceTest {
    private final GlobalProperties globalProperties = new GlobalProperties();
    private final UserRepository userRepository = mock(UserRepository.class);
    private final LdapPersonService ldapPersonService = mock(LdapPersonService.class);
    private final OidcAttributeService oidcAttributeService = mock(OidcAttributeService.class);
    private final User user = new User();
    private SignTextpartPrefillService signTextpartPrefillService;
    private ObjectProvider<LdapPersonService> ldapPersonServiceObjectProvider;
    private SignTextpartPrefillProperties title;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setup() {
        ldapPersonServiceObjectProvider = mock(ObjectProvider.class);
        ObjectProvider<OidcAttributeService> oidcAttributeServiceObjectProvider = mock(ObjectProvider.class);
        when(ldapPersonServiceObjectProvider.getIfAvailable()).thenReturn(ldapPersonService);
        when(oidcAttributeServiceObjectProvider.getIfAvailable()).thenReturn(oidcAttributeService);
        StaticMessageSource staticMessageSource = new StaticMessageSource();
        staticMessageSource.setUseCodeAsDefaultMessage(true);
        signTextpartPrefillService = new SignTextpartPrefillService(globalProperties, userRepository, ldapPersonServiceObjectProvider, oidcAttributeServiceObjectProvider, staticMessageSource);
        user.getPersonalProperties().put("title", "Personal title");
        when(userRepository.findByEppn("alice")).thenReturn(Optional.of(user));
        title = new SignTextpartPrefillProperties();
        title.setSource(SignTextpartPrefillProperties.Source.ldap);
        title.setAttribute("title");
        title.setLabelKey("signature.textpart.prefill.title");
        title.setProfileLabelKey("user.properties.title");
        title.setProfileFallbackEnabled(true);
        globalProperties.getSignTextpartPrefill().put("title", title);
    }

    @Test
    void emptyConfigurationDoesNotReadExternalSources() {
        globalProperties.getSignTextpartPrefill().clear();
        assertThat(signTextpartPrefillService.resolve("alice")).isEmpty();
        verifyNoInteractions(ldapPersonService, oidcAttributeService);
        verify(userRepository).findByEppn("alice");
    }

    @Test
    void institutionalValueLocksProfileAndRejectsForgedWrites() {
        PersonLdap person = new PersonLdap();
        person.setTitle("Director");
        when(ldapPersonService.getPersonLdapByEppn("alice")).thenReturn(List.of(person));
        assertThat(signTextpartPrefillService.resolve("alice").get("title").getValue()).isEqualTo("Director");
        assertThat(signTextpartPrefillService.resolve("alice").get("title").isEditable()).isFalse();
        assertThatThrownBy(() -> signTextpartPrefillService.updatePersonalProperties("alice", Map.of("title", "Override")))
                .isInstanceOf(ResponseStatusException.class).hasMessageContaining("403");
        assertThat(user.getPersonalProperties().get("title")).isEqualTo("Personal title");
    }

    @Test
    void absentSourceAllowsFallbackAndValidatesInput() {
        when(ldapPersonService.getPersonLdapByEppn("alice")).thenReturn(List.of());
        assertThat(signTextpartPrefillService.resolve("alice").get("title").getValue()).isEqualTo("Personal title");
        signTextpartPrefillService.updatePersonalProperties("alice", Map.of("title", " New title "));
        assertThat(user.getPersonalProperties().get("title")).isEqualTo("New title");
        assertThatThrownBy(() -> signTextpartPrefillService.updatePersonalProperties("alice", Map.of("title", "one\ntwo")))
                .isInstanceOf(ResponseStatusException.class).hasMessageContaining("400");
        title.setProfileFallbackEnabled(false);
        assertThat(signTextpartPrefillService.resolve("alice").get("title").getValue()).isNull();
    }

    @Test
    void unavailableAndAmbiguousSourcesNeverUnlockFallback() {
        when(ldapPersonService.getPersonLdapByEppn("alice")).thenThrow(new DataAccessResourceFailureException("offline"));
        assertThat(signTextpartPrefillService.resolve("alice").get("title").isAvailable()).isFalse();
        assertThatThrownBy(() -> signTextpartPrefillService.updatePersonalProperties("alice", Map.of("title", "Override")))
                .isInstanceOf(ResponseStatusException.class);
        PersonLdap person = new PersonLdap();
        title.setAttribute("eduPersonAffiliation");
        person.setEduPersonAffiliation(List.of("faculty", "staff"));
        doReturn(List.of(person)).when(ldapPersonService).getPersonLdapByEppn("alice");
        assertThat(signTextpartPrefillService.resolve("alice").get("title").isAvailable()).isFalse();
        assertThat(signTextpartPrefillService.resolve("alice").get("title").isEditable()).isFalse();
    }

    @Test
    void oidcUsesPersistedAttributeAndRejectsFlattenedCollections() {
        title.setSource(SignTextpartPrefillProperties.Source.oidc);
        when(oidcAttributeService.getAttributes("alice")).thenReturn(Map.of("title", "Director"));
        assertThat(signTextpartPrefillService.resolve("alice").get("title").getValue()).isEqualTo("Director");
        verifyNoInteractions(ldapPersonService);
        when(oidcAttributeService.getAttributes("alice")).thenReturn(Map.of("title", "Director,Teacher"));
        assertThat(signTextpartPrefillService.resolve("alice").get("title").isAvailable()).isFalse();
    }

    @Test
    void supportsFallbackForEveryConfiguredPropertyAndRejectsMissingProfileLabels() {
        signTextpartPrefillService.validateConfiguration();
        SignTextpartPrefillProperties department = new SignTextpartPrefillProperties();
        department.setSource(SignTextpartPrefillProperties.Source.none);
        department.setLabelKey("userProperties.department");
        department.setProfileFallbackEnabled(true);
        globalProperties.getSignTextpartPrefill().put("department", department);
        assertThatThrownBy(signTextpartPrefillService::validateConfiguration).isInstanceOf(IllegalArgumentException.class);
        department.setProfileLabelKey("userProperties.department");
        signTextpartPrefillService.validateConfiguration();
        when(ldapPersonService.getPersonLdapByEppn("alice")).thenReturn(List.of());
        signTextpartPrefillService.updatePersonalProperties("alice", Map.of("title", "Director", "department", "Research"));
        assertThat(signTextpartPrefillService.resolve("alice").get("department").getValue()).isEqualTo("Research");
        assertThat(user.getPersonalProperties()).containsEntry("title", "Director").containsEntry("department", "Research");
        department.setLabelKey(" ");
        assertThatThrownBy(signTextpartPrefillService::validateConfiguration).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsUnknownDisabledOrInvalidPropertiesBeforeApplyingAnyUpdates() {
        when(ldapPersonService.getPersonLdapByEppn("alice")).thenReturn(List.of());
        Map<String, String> submitted = new java.util.LinkedHashMap<>();
        submitted.put("title", "New title");
        submitted.put("unknown", "Forged value");
        assertThatThrownBy(() -> signTextpartPrefillService.updatePersonalProperties("alice", submitted))
                .isInstanceOf(ResponseStatusException.class).hasMessageContaining("403");
        assertThat(user.getPersonalProperties()).containsOnlyKeys("title").containsEntry("title", "Personal title");
        assertThatThrownBy(() -> signTextpartPrefillService.updatePersonalProperties("alice", Map.of("title", "x".repeat(256))))
                .isInstanceOf(ResponseStatusException.class).hasMessageContaining("400");
        title.setProfileFallbackEnabled(false);
        assertThatThrownBy(() -> signTextpartPrefillService.updatePersonalProperties("alice", Map.of("title", "Forged value")))
                .isInstanceOf(ResponseStatusException.class).hasMessageContaining("403");
    }

    @Test
    void clearingOnePropertyPreservesValuesRemovedFromConfiguration() {
        when(ldapPersonService.getPersonLdapByEppn("alice")).thenReturn(List.of());
        user.getPersonalProperties().put("old-property", "Preserved");
        signTextpartPrefillService.updatePersonalProperties("alice", Map.of("title", " "));
        assertThat(user.getPersonalProperties()).containsExactlyEntriesOf(Map.of("old-property", "Preserved"));
        globalProperties.getSignTextpartPrefill().clear();
        signTextpartPrefillService.updatePersonalProperties("alice", Map.of());
        assertThat(signTextpartPrefillService.resolve("alice")).isEmpty();
        assertThat(user.getPersonalProperties()).containsEntry("old-property", "Preserved");
    }
    @Test
    void ldapPrefillLoadsItsConfiguredAttributeWithoutGlobalCustomAttributes() {
        title.setAttribute("customOrganisation");
        globalProperties.getSignTextpartPrefill().clear();
        globalProperties.getSignTextpartPrefill().put("affectation", title);
        signTextpartPrefillService.validateConfiguration();
        PersonLdap person = new PersonLdap();
        person.getCustomAttributes().put("customOrganisation", List.of("Research"));
        when(ldapPersonService.getPersonLdapByEppn("alice", List.of("customOrganisation"))).thenReturn(List.of(person));
        assertThat(signTextpartPrefillService.resolve("alice").get("affectation").getValue()).isEqualTo("Research");
    }
    @Test
    void missingLdapServiceStillFailsWithAnExplicitDiagnostic() {
        when(ldapPersonServiceObjectProvider.getIfAvailable()).thenReturn(null);
        assertThatThrownBy(signTextpartPrefillService::validateConfiguration).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("signature.textpart.prefill.ldap.unavailable");
    }
    @Test
    void mappedAttributeTakesPriorityOverCustomValuesAndUsesTheStandardQuery() {
        title.setAttribute("eduPersonPrimaryAffiliation");
        PersonLdap person = new PersonLdap();
        person.setEduPersonPrimaryAffiliation("staff");
        person.getCustomAttributes().put("eduPersonPrimaryAffiliation", List.of("custom"));
        when(ldapPersonService.getPersonLdapByEppn("alice")).thenReturn(List.of(person));
        assertThat(signTextpartPrefillService.resolve("alice").get("title").getValue()).isEqualTo("staff");
        person.setEduPersonPrimaryAffiliation(null);
        assertThat(signTextpartPrefillService.resolve("alice").get("title").getValue()).isEqualTo("Personal title");
        verify(ldapPersonService, never()).getPersonLdapByEppn(anyString(), anyList());
    }
    @Test
    void customPropertiesWorkWithoutConfigurationAndKeepUserLabelsLiteral() {
        globalProperties.getSignTextpartPrefill().clear();
        String key = SignTextpartPrefillService.CUSTOM_PROPERTY_PREFIX + "Service [équipe]";
        signTextpartPrefillService.updatePersonalPropertiesTable("alice", Map.of(), List.of(" Service [équipe] "), List.of(" Informatique "));
        org.esupportail.esupsignature.dto.ui.global.SignTextpartPrefillDto property = signTextpartPrefillService.resolve("alice").get(key);
        assertThat(property.getLabel()).isEqualTo("Service [équipe]");
        assertThat(property.getValue()).isEqualTo("Informatique");
        assertThat(property.getId()).matches("custom_[A-Za-z0-9_-]+");
        assertThat(property.isEditable()).isTrue();
        verifyNoInteractions(ldapPersonService, oidcAttributeService);
        signTextpartPrefillService.updatePersonalProperties("alice", Map.of(key, "Support"));
        assertThat(user.getPersonalProperties()).containsEntry(key, "Support");
        assertThatThrownBy(() -> signTextpartPrefillService.updatePersonalPropertiesTable("alice", Map.of(), List.of("Service [équipe]"), List.of("")))
                .isInstanceOf(ResponseStatusException.class).hasMessageContaining("400");
        assertThat(user.getPersonalProperties()).containsEntry(key, "Support");
        signTextpartPrefillService.updatePersonalProperties("alice", Map.of(key, ""));
        assertThat(signTextpartPrefillService.resolve("alice")).isEmpty();
        assertThat(user.getPersonalProperties()).containsEntry("title", "Personal title");
    }

    @Test
    void customLabelsCannotOverwriteInstitutionalProperties() {
        PersonLdap person = new PersonLdap();
        person.setTitle("Director");
        when(ldapPersonService.getPersonLdapByEppn("alice")).thenReturn(List.of(person));
        signTextpartPrefillService.updatePersonalProperties("alice", Map.of("custom:title", "Personal information"));
        assertThat(signTextpartPrefillService.resolve("alice").get("title").getValue()).isEqualTo("Director");
        assertThat(signTextpartPrefillService.resolve("alice").get("title").isEditable()).isFalse();
        assertThat(signTextpartPrefillService.resolve("alice").get("custom:title").getValue()).isEqualTo("Personal information");
        assertThatThrownBy(() -> signTextpartPrefillService.updatePersonalProperties("alice", Map.of("title", "Override")))
                .isInstanceOf(ResponseStatusException.class).hasMessageContaining("403");
    }

    @Test
    void customPropertiesValidateLabelsAndValuesBeforeSaving() {
        globalProperties.getSignTextpartPrefill().clear();
        for (String key : List.of("custom:", "custom: ", "custom:Line\nBreak", "custom:" + "x".repeat(249))) {
            assertThatThrownBy(() -> signTextpartPrefillService.updatePersonalProperties("alice", Map.of(key, "Value")))
                    .isInstanceOf(ResponseStatusException.class).hasMessageContaining("400");
        }
        for (String value : List.of("", " ", "Line\nBreak", "x".repeat(256))) {
            assertThatThrownBy(() -> signTextpartPrefillService.updatePersonalProperties("alice", Map.of("custom:Service", value)))
                    .isInstanceOf(ResponseStatusException.class).hasMessageContaining("400");
        }
        assertThat(user.getPersonalProperties()).containsOnlyKeys("title");
    }
    @Test
    void tableSavesSeveralNewRowsAndEditsTogether() {
        globalProperties.getSignTextpartPrefill().clear();
        signTextpartPrefillService.updatePersonalPropertiesTable("alice", Map.of(),
                List.of(" Fonction ", "Site", "Service, équipe"), List.of(" Responsable ", "Paris", "Informatique"));
        assertThat(user.getPersonalProperties()).containsEntry("custom:Fonction", "Responsable")
                .containsEntry("custom:Site", "Paris").containsEntry("custom:Service, équipe", "Informatique");
        signTextpartPrefillService.updatePersonalPropertiesTable("alice", Map.of("custom:Site", ""),
                List.of("Fonction"), List.of("Directeur"));
        assertThat(user.getPersonalProperties()).doesNotContainKey("custom:Site")
                .containsEntry("custom:Fonction", "Directeur");
    }

    @Test
    void invalidTableRowPreventsAllChanges() {
        globalProperties.getSignTextpartPrefill().clear();
        Map<String, String> before = new LinkedHashMap<>(user.getPersonalProperties());
        assertThatThrownBy(() -> signTextpartPrefillService.updatePersonalPropertiesTable("alice", Map.of(),
                List.of("Valid", "Invalid\nlabel"), List.of("Value", "Value")))
                .isInstanceOf(ResponseStatusException.class);
        assertThat(user.getPersonalProperties()).isEqualTo(before);
        assertThatThrownBy(() -> signTextpartPrefillService.updatePersonalPropertiesTable("alice", Map.of(),
                List.of("Valid", "Incomplete"), List.of("Value")))
                .isInstanceOf(ResponseStatusException.class);
        assertThat(user.getPersonalProperties()).isEqualTo(before);
    }

}
