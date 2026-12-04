package org.esupportail.esupsignature;

import org.esupportail.esupsignature.service.ldap.LdapOrganizationalUnitService;
import org.esupportail.esupsignature.service.ldap.LdapPersonLightService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.ldap.core.support.LdapContextSource;
import org.springframework.lang.Nullable;
import org.springframework.test.context.TestConstructor;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.SpringExtension;

import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;

@ExtendWith(SpringExtension.class)
@SpringBootTest(classes = EsupSignatureApplication.class)
@TestPropertySource(properties = {"app.scheduling.enable=false"})
@TestConstructor(autowireMode = TestConstructor.AutowireMode.ALL)
public class LdapServiceTest {

    private final LdapContextSource ldapContextSource;
    private final LdapOrganizationalUnitService ldapOrganizationalUnitService;
    private final LdapPersonLightService ldapPersonLightService;

    LdapServiceTest(@Nullable LdapContextSource ldapContextSource,
                    @Nullable LdapOrganizationalUnitService ldapOrganizationalUnitService,
                    @Nullable LdapPersonLightService ldapPersonLightService) {
        this.ldapContextSource = ldapContextSource;
        this.ldapOrganizationalUnitService = ldapOrganizationalUnitService;
        this.ldapPersonLightService = ldapPersonLightService;
    }

    @Test
    public void testLdapPerson() {
        assumeTrue(ldapContextSource != null && ldapContextSource.getUserDn() != null && !ldapContextSource.getUserDn().isEmpty(), "LDAP not configured");
        assertDoesNotThrow(() -> ldapPersonLightService.getPersonLdapLight("test"),
                "La recherche LDAP d'une personne ne doit pas échouer avec la configuration fournie par l'exploitant.");
    }

    @Test
    public void testLdapOu() {
        assumeTrue(ldapContextSource != null && ldapContextSource.getUserDn() != null && !ldapContextSource.getUserDn().isEmpty(), "LDAP not configured");
        assertNotNull(ldapOrganizationalUnitService, "Le service LDAP des structures doit être disponible quand LDAP est configuré.");
        assertDoesNotThrow(() -> ldapOrganizationalUnitService.getOrganizationalUnitLdap("test"),
                "La recherche LDAP d'une structure ne doit pas échouer avec la configuration fournie par l'exploitant.");
    }

}
