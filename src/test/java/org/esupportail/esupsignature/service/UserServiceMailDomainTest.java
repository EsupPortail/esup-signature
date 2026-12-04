package org.esupportail.esupsignature.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Validator;
import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.config.security.WebSecurityProperties;
import org.esupportail.esupsignature.config.security.shib.ShibProperties;
import org.esupportail.esupsignature.entity.enums.UserType;
import org.esupportail.esupsignature.repository.RecipientRepository;
import org.esupportail.esupsignature.repository.SignRequestParamsRepository;
import org.esupportail.esupsignature.repository.UserRepository;
import org.esupportail.esupsignature.service.interfaces.listsearch.UserListService;
import org.esupportail.esupsignature.service.ldap.LdapPersonService;
import org.esupportail.esupsignature.service.security.TrustedDomainService;
import org.esupportail.esupsignature.service.utils.file.FileService;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class UserServiceMailDomainTest {

    @Test
    void keepsExistingPriorityAndUsesTheCachedCommunityList() {
        GlobalProperties globalProperties = new GlobalProperties();
        globalProperties.setDomain("local.example.org");
        globalProperties.setForcedExternalsDomainList(List.of("blocked.example.org"));
        ShibProperties shibProperties = new ShibProperties();
        shibProperties.setPrincipalRequestHeader("REMOTE_USER");
        TrustedDomainService trustedDomainService = mock(TrustedDomainService.class);
        when(trustedDomainService.isTrusted("community.example.org")).thenReturn(true);
        when(trustedDomainService.isTrusted("blocked.example.org")).thenReturn(true);
        UserService service = createService(globalProperties, shibProperties, trustedDomainService,
                mock(LdapPersonService.class));

        assertThat(service.checkMailDomain("user@local.example.org")).isEqualTo(UserType.ldap);
        assertThat(service.checkMailDomain("user@blocked.example.org")).isEqualTo(UserType.external);
        assertThat(service.checkMailDomain("user@community.example.org")).isEqualTo(UserType.shib);
        assertThat(service.checkMailDomain("user@sub.community.example.org")).isEqualTo(UserType.external);
        assertThat(service.checkMailDomain("user@unknown.example.org")).isEqualTo(UserType.external);
    }

    @Test
    void keepsLocalShibbolethFallbackWhenLdapIsDisabled() {
        GlobalProperties globalProperties = new GlobalProperties();
        globalProperties.setDomain("local.example.org");
        ShibProperties shibProperties = new ShibProperties();
        shibProperties.setPrincipalRequestHeader("REMOTE_USER");
        UserService service = createService(globalProperties, shibProperties,
                mock(TrustedDomainService.class), null);

        assertThat(service.checkMailDomain("user@local.example.org")).isEqualTo(UserType.shib);
    }

    private UserService createService(GlobalProperties globalProperties, ShibProperties shibProperties,
                                      TrustedDomainService trustedDomainService,
                                      LdapPersonService ldapPersonService) {
        return new UserService(globalProperties, new WebSecurityProperties(), ldapPersonService,
                null, null, null, null, shibProperties, trustedDomainService,
                mock(UserRepository.class), mock(FileService.class), mock(DocumentService.class),
                mock(UserListService.class), new ObjectMapper(), mock(SignRequestParamsRepository.class),
                mock(RecipientRepository.class), mock(Validator.class));
    }
}
