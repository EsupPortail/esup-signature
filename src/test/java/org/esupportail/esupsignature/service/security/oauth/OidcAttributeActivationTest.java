package org.esupportail.esupsignature.service.security.oauth;

import org.esupportail.esupsignature.config.security.oidc.OidcUserProperties;
import org.esupportail.esupsignature.repository.UserRepository;
import org.esupportail.esupsignature.service.interfaces.extvalue.impl.OidcExtValue;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.MessageSource;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.support.StaticMessageSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class OidcAttributeActivationTest {
    private final UserRepository users = mock(UserRepository.class);
    private final ApplicationContextRunner context = new ApplicationContextRunner()
            .withUserConfiguration(PropertiesConfiguration.class, OidcAttributeService.class, OidcExtValue.class)
            .withBean(UserRepository.class, () -> users)
            .withBean(MessageSource.class, StaticMessageSource::new);

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(OidcUserProperties.class)
    static class PropertiesConfiguration {
    }

    @Test
    void absentAndDisabledOptionsDoNotCreateServicesOrAccessTheDatabase() {
        context.run(app -> assertThat(app).doesNotHaveBean(OidcAttributeService.class).doesNotHaveBean(OidcExtValue.class));
        context.withPropertyValues("security.oidc-user.attributes-enabled=false",
                "security.oidc-user.services.campus.attributes-claims.fonction=role_title").run(app -> {
            assertThat(app).doesNotHaveBean(OidcAttributeService.class).doesNotHaveBean(OidcExtValue.class);
        });
        verifyNoInteractions(users);
    }

    @Test
    void claimSelectionIsConfiguredIndependentlyForEachProvider() {
        context.withPropertyValues("security.oidc-user.attributes-enabled=true",
                "security.oidc-user.services.campus.attributes-claims.fonction=role_title",
                "security.oidc-user.services.association.attributes-claims.fonction=title",
                "security.oidc-user.services.unconfigured.title=Unconfigured").run(app -> {
            assertThat(app).hasSingleBean(OidcAttributeService.class).hasSingleBean(OidcExtValue.class);
            OidcAttributeService profiles = app.getBean(OidcAttributeService.class);
            assertThat(profiles.supports("campus")).isTrue();
            assertThat(profiles.supports("association")).isTrue();
            assertThat(profiles.supports("unconfigured")).isFalse();
            assertThat(profiles.supports("other")).isFalse();
            profiles.updateAttributes("other", "person@example.org", java.util.Map.of("title", "Ignored"));
            profiles.updateAttributes("unconfigured", "person@example.org", java.util.Map.of("title", "Ignored"));
        });
        verifyNoInteractions(users);
    }
}
