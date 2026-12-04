package org.esupportail.esupsignature;

import org.junit.jupiter.api.extension.RegisterExtension;
import org.esupportail.esupsignature.config.ldap.LdapProperties;
import org.esupportail.esupsignature.service.interfaces.extvalue.impl.LdapExtValue;
import org.esupportail.esupsignature.service.UserService;
import org.esupportail.esupsignature.service.ldap.LdapOrganizationalUnitService;
import org.esupportail.esupsignature.service.ldap.LdapPersonService;
import org.esupportail.esupsignature.service.ldap.entry.PersonLdap;
import org.esupportail.esupsignature.service.ldap.mapper.PersonLdapAttributesMapper;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;
import org.springframework.ldap.core.AttributesMapper;
import org.springframework.ldap.core.LdapTemplate;
import org.springframework.ldap.query.LdapQuery;

import javax.naming.NamingException;
import javax.naming.directory.Attribute;
import javax.naming.directory.BasicAttribute;
import javax.naming.directory.BasicAttributes;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class LdapCustomAttributesTest {

    @RegisterExtension
    final ExpectedErrorLogsExtension expectedLogs = new ExpectedErrorLogsExtension(
            PersonLdapAttributesMapper.class, LdapExtValue.class);

    @Test
    void customAttributesBindWithEmptyDefault() {
        LdapProperties defaults = new LdapProperties();
        assertThat(defaults.getCustomAttributes()).isEmpty();
        MapConfigurationPropertySource source = new MapConfigurationPropertySource();
        source.put("ldap.custom-attributes[0]", "unilimCode");
        LdapProperties properties = new Binder(source).bind("ldap", Bindable.of(LdapProperties.class)).get();
        assertThat(properties.getCustomAttributes()).containsExactly("unilimCode");
        properties.setCustomAttributes(null);
        assertThat(properties.getCustomAttributes()).isEmpty();
    }

    @Test
    void mapperIgnoresMissingUnreadableAndInvalidAttributesAndKeepsOtherValues() throws Exception {
        BasicAttributes source = new BasicAttributes();
        source.put("uid", "alice");
        source.put("unilimCode", "ABC");
        source.put("unilimBinary", new byte[] {1, 2});
        BasicAttribute roles = new BasicAttribute("unilimRoles");
        roles.add("role1");
        roles.add("role2");
        source.put(roles);
        Attribute broken = mock(Attribute.class);
        when(broken.getID()).thenReturn("unilimBroken");
        when(broken.getAll()).thenThrow(new NamingException("unavailable"));
        source.put(broken);
        PersonLdap person = new PersonLdapAttributesMapper(Arrays.asList(
                "unilimBroken", "unilimBinary", "unilimMissing", null, " ", " unilimCode ", "unilimRoles", "uid"))
                .mapFromAttributes(source);

        assertThat(person.getAttributes()).containsEntry("uid", "alice")
                .containsEntry("unilimCode", "ABC")
                .containsEntry("unilimRoles", List.of("role1", "role2"))
                .containsEntry("unilimBroken", "")
                .containsEntry("unilimBinary", "")
                .containsEntry("unilimMissing", "");
        person.getCustomAttributes().put("uid", List.of("override"));
        assertThat(person.getAttributes()).containsEntry("uid", "alice");

        LdapPersonService people = mock(LdapPersonService.class);
        when(people.search("ABC")).thenReturn(List.of(person));
        LdapExtValue extValue = new LdapExtValue(
                mock(UserService.class), people, mock(LdapOrganizationalUnitService.class));
        assertThat(extValue.search("person", "ABC", "unilimCode")).hasSize(1);
        assertThat(extValue.search("person", "ABC", "unilimBroken")).isEmpty();
    }

    @Test
    @SuppressWarnings("unchecked")
    void allPersonQueriesUseConfiguredMapper() throws Exception {
        LdapProperties properties = new LdapProperties();
        properties.setCustomAttributes(List.of("unilimCode"));
        LdapTemplate template = mock(LdapTemplate.class);
        LdapPersonService service = new LdapPersonService(properties, template);
        service.search("alice");
        service.getPersonLdapByEppn("alice@example.org");
        service.getPersonLdapByMail("alice@example.org");

        ArgumentCaptor<AttributesMapper<PersonLdap>> captor = ArgumentCaptor.forClass(AttributesMapper.class);
        verify(template, org.mockito.Mockito.times(3)).search(any(LdapQuery.class), captor.capture());
        BasicAttributes source = new BasicAttributes();
        source.put("unilimCode", "ABC");
        for (AttributesMapper<PersonLdap> mapper : captor.getAllValues()) {
            assertThat(mapper.mapFromAttributes(source).getAttributes()).containsEntry("unilimCode", "ABC");
        }
    }
    @Test
    @SuppressWarnings("unchecked")
    void querySpecificAttributesDoNotChangeTheGlobalConfigurationOrOtherQueries() throws Exception {
        LdapProperties properties = new LdapProperties();
        properties.setCustomAttributes(List.of("unilimCode"));
        LdapTemplate template = mock(LdapTemplate.class);
        LdapPersonService service = new LdapPersonService(properties, template);
        service.getPersonLdapByEppn("alice@example.org", List.of("supannEntiteAffectation"));
        service.getPersonLdapByEppn("alice@example.org");
        ArgumentCaptor<AttributesMapper<PersonLdap>> captor = ArgumentCaptor.forClass(AttributesMapper.class);
        verify(template, org.mockito.Mockito.times(2)).search(any(LdapQuery.class), captor.capture());
        BasicAttributes source = new BasicAttributes();
        source.put("unilimCode", "ABC");
        source.put("supannEntiteAffectation", "Research");
        assertThat(captor.getAllValues().getFirst().mapFromAttributes(source).getCustomAttributes())
                .containsEntry("supannEntiteAffectation", List.of("Research"))
                .containsEntry("unilimCode", List.of("ABC"));
        assertThat(captor.getAllValues().getLast().mapFromAttributes(source).getCustomAttributes())
                .doesNotContainKey("supannEntiteAffectation");
        assertThat(properties.getCustomAttributes()).containsExactly("unilimCode");
    }
}
