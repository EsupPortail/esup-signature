package org.esupportail.esupsignature;

import org.junit.jupiter.api.extension.RegisterExtension;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.esupportail.esupsignature.config.ldap.LdapProperties;
import org.esupportail.esupsignature.entity.User;
import org.esupportail.esupsignature.service.UserService;
import org.esupportail.esupsignature.service.interfaces.extvalue.impl.LdapExtValue;
import org.esupportail.esupsignature.service.ldap.LdapOrganizationalUnitService;
import org.esupportail.esupsignature.service.ldap.LdapPersonService;
import org.esupportail.esupsignature.service.ldap.entry.OrganizationalUnitLdap;
import org.esupportail.esupsignature.service.ldap.entry.PersonLdap;
import org.esupportail.esupsignature.service.ldap.mapper.PersonLdapAttributesMapper;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.ldap.core.LdapTemplate;

import javax.naming.directory.BasicAttribute;
import javax.naming.directory.BasicAttributes;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class LdapExtValueTest {

    @RegisterExtension
    final ExpectedErrorLogsExtension expectedLogs = new ExpectedErrorLogsExtension(
            LdapExtValue.class);

    @Test
    void startsWithLdapEnabled() {
        new ApplicationContextRunner()
                .withUserConfiguration(LdapExtValue.class, LdapPersonService.class, LdapOrganizationalUnitService.class)
                .withPropertyValues("spring.ldap.base=dc=example,dc=org")
                .withBean(UserService.class, () -> mock(UserService.class))
                .withBean(LdapProperties.class)
                .withBean(LdapTemplate.class, () -> mock(LdapTemplate.class))
                .run(context -> assertThat(context)
                        .hasSingleBean(LdapExtValue.class)
                        .hasSingleBean(LdapPersonService.class)
                        .hasSingleBean(LdapOrganizationalUnitService.class));
    }

    @Test
    void startsWithoutLdap() {
        new ApplicationContextRunner()
                .withUserConfiguration(LdapExtValue.class, LdapPersonService.class, LdapOrganizationalUnitService.class)
                .run(context -> assertThat(context)
                        .doesNotHaveBean(LdapExtValue.class)
                        .doesNotHaveBean(LdapPersonService.class)
                        .doesNotHaveBean(LdapOrganizationalUnitService.class));
    }

    @Test
    void attributesPreserveJacksonPropertyNamesTypesAndDefaults() throws Exception {
        BasicAttributes source = new BasicAttributes();
        source.put("uid", "alice");
        source.put("supannEtuAnneeInscription", "2026");
        source.put("mailuserquota", "1024");
        BasicAttribute affiliations = new BasicAttribute("eduPersonAffiliation");
        affiliations.add("staff");
        affiliations.add("member");
        source.put(affiliations);
        PersonLdap person = new PersonLdapAttributesMapper().mapFromAttributes(source);
        Map<String, Object> previousValues = new ObjectMapper().convertValue(person,
                new TypeReference<Map<String, Object>>() {});

        assertThat(person.getAttributes()).isEqualTo(previousValues);
        assertThat(person.getAttributes()).containsEntry("supannEtuAnneeInscription", "2026")
                .containsEntry("mailuserquota", 1024L)
                .containsEntry("eduPersonAffiliation", List.of("staff", "member"));
        assertThat(new PersonLdap().getAttributes()).isEqualTo(new ObjectMapper().convertValue(
                new PersonLdap(), new TypeReference<Map<String, Object>>() {}));

        person.setUid("bob");
        assertThat(person.getAttributes()).containsEntry("uid", "bob");
    }

    @Test
    void searchPreservesConcatenationListsQuotaAndOrganizationalUnitResolution() {
        PersonLdap person = new PersonLdap();
        person.setUid("alice");
        person.setEduPersonAffiliation(List.of("staff", "member"));
        person.setMailuserquota(1024L);
        person.setSupannEntiteAffectationPrincipale("unit");
        OrganizationalUnitLdap unit = new OrganizationalUnitLdap();
        unit.setDescription("University");
        LdapPersonService people = mock(LdapPersonService.class);
        LdapOrganizationalUnitService units = mock(LdapOrganizationalUnitService.class);
        when(people.search("alice")).thenReturn(List.of(person, person));
        when(units.getOrganizationalUnitLdaps("unit")).thenReturn(List.of(unit));
        LdapExtValue extValue = new LdapExtValue(mock(UserService.class), people, units);

        assertThat(extValue.search("person;person;person;organizationalUnit", "alice",
                "Uid;eduPersonAffiliation;mailuserquota;supannEntiteAffectationPrincipale"))
                .containsExactly(Map.of("value", "alice - [staff, member] - 1024 - University",
                        "text", "alice - [staff, member] - 1024 - University"));
        assertThat(extValue.search("person", "alice", "unknownAttribute")).isEmpty();
    }

    @Test
    void valuesPreservePostalAddressDateFormattingAndOrganizationalUnitValues() {
        PersonLdap person = new PersonLdap();
        person.setPostalAddress("Street$City");
        person.setSchacDateOfBirth("20000102");
        person.setSupannEntiteAffectationPrincipale("unit");
        User user = new User();
        user.setEppn("alice@example.org");
        UserService users = mock(UserService.class);
        LdapOrganizationalUnitService units = mock(LdapOrganizationalUnitService.class);
        OrganizationalUnitLdap unit = new OrganizationalUnitLdap();
        unit.setDescription("University");
        unit.setPostalAddress("Campus");
        when(users.findPersonLdapByUser(user)).thenReturn(person);
        when(units.getOrganizationalUnitLdap("unit")).thenReturn(unit);
        LdapExtValue extValue = new LdapExtValue(users, mock(LdapPersonService.class), units);

        assertThat(extValue.initValues(user, null)).containsEntry("postalAddress", "Street \nCity")
                .containsEntry("organizationalUnit-description", "University")
                .containsEntry("organizationalUnit-postalAddress", "Campus")
                .doesNotContainKey("attributes");
        assertThat(extValue.getValueByName("schacDateOfBirth", user, null)).isEqualTo("02/01/2000");
        assertThat(extValue.getValueByName("unknownAttribute", user, null)).isEmpty();
    }
}
