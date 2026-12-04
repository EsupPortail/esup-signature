package org.esupportail.esupsignature.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

import java.util.Locale;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class GlobalPropertiesTest {

    @Test
    void userDocumentationUrlDefaultsToVersionTwoAndCanBeOverridden() {
        assertThat(new GlobalProperties().getUserDocumentationUrl())
                .isEqualTo("https://www.esup-portail.org/wiki/spaces/SIGN/pages/1817280530/2.0+Documentation+utilisateur");

        String localGuide = "https://documentation.example.org/signature";
        Binder binder = new Binder(new MapConfigurationPropertySource(Map.of("global.user-documentation-url", localGuide)));
        assertThat(binder.bind("global", GlobalProperties.class).get().getUserDocumentationUrl()).isEqualTo(localGuide);
    }

    @Test
    void mailLanguageDefaultsToFrenchAndCanBeConfigured() {
        assertThat(new GlobalProperties().getDefaultLanguage()).isEqualTo(Locale.FRENCH);

        Binder binder = new Binder(new MapConfigurationPropertySource(Map.of("global.default-language", "es")));
        assertThat(binder.bind("global", GlobalProperties.class).get().getDefaultLanguage())
                .isEqualTo(Locale.forLanguageTag("es"));
    }

	@Test
	void legacyNexuIsEnabledByDefault() {
		assertThat(new GlobalProperties().isNexuEnabled()).isTrue();
	}

	@Test
	void noneDisablesLegacyNexu() {
		GlobalProperties properties = new GlobalProperties();
		properties.setNexuUrl("none");

		assertThat(properties.isNexuEnabled()).isFalse();
	}
    @Test
    void emailTransmissionIsEnabledAndUsesTheUserByDefault() {
        GlobalProperties properties = new GlobalProperties();
        assertThat(properties.getEnableSendByEmail()).isTrue();
        assertThat(properties.getSendByEmailFromUser()).isTrue();
        org.esupportail.esupsignature.dto.ui.global.UiGlobalPropertiesDto ui =
                org.esupportail.esupsignature.dto.ui.global.UiGlobalPropertiesDto.fromGlobalProperties(properties);
        assertThat(ui.getEnableSendByEmail()).isTrue();
        assertThat(ui.getSendByEmailFromUser()).isTrue();
    }

    @Test
    void emailTransmissionFlagsBindAndReachTheUi() {
        org.springframework.boot.context.properties.bind.Binder binder = new org.springframework.boot.context.properties.bind.Binder(
                new org.springframework.boot.context.properties.source.MapConfigurationPropertySource(java.util.Map.of(
                        "global.enable-send-by-email", "false", "global.send-by-email-from-user", "false")));
        GlobalProperties properties = binder.bind("global", GlobalProperties.class).get();
        assertThat(properties.getEnableSendByEmail()).isFalse();
        assertThat(properties.getSendByEmailFromUser()).isFalse();
        org.esupportail.esupsignature.dto.ui.global.UiGlobalPropertiesDto ui =
                org.esupportail.esupsignature.dto.ui.global.UiGlobalPropertiesDto.fromGlobalProperties(properties);
        assertThat(ui.getEnableSendByEmail()).isFalse();
        assertThat(ui.getSendByEmailFromUser()).isFalse();
    }

    @Test
    void textpartPrefillBindsTypedEntriesAndDefaultsToDisabled() {
        assertThat(new GlobalProperties().getSignTextpartPrefill()).isEmpty();
        java.util.Map<String, Object> configuration = new java.util.LinkedHashMap<>();
        configuration.put("global.sign-textpart-prefill.title.source", "ldap");
        configuration.put("global.sign-textpart-prefill.title.attribute", "title");
        configuration.put("global.sign-textpart-prefill.title.profile-fallback-enabled", "true");
        configuration.put("global.sign-textpart-prefill.title.label-key", "signature.textpart.prefill.title");
        configuration.put("global.sign-textpart-prefill.title.profile-label-key", "user.properties.title");
        configuration.put("global.sign-textpart-prefill.department.source", "oidc");
        org.springframework.boot.context.properties.bind.Binder binder = new org.springframework.boot.context.properties.bind.Binder(
                new org.springframework.boot.context.properties.source.MapConfigurationPropertySource(configuration));
        GlobalProperties properties = binder.bind("global", GlobalProperties.class).get();
        assertThat(properties.getSignTextpartPrefill().keySet()).containsExactly("title", "department");
        SignTextpartPrefillProperties title = properties.getSignTextpartPrefill().get("title");
        assertThat(title.getSource()).isEqualTo(SignTextpartPrefillProperties.Source.ldap);
        assertThat(title.getAttribute()).isEqualTo("title");
        assertThat(title.isProfileFallbackEnabled()).isTrue();
        assertThat(title.getLabelKey()).isEqualTo("signature.textpart.prefill.title");
        assertThat(title.getProfileLabelKey()).isEqualTo("user.properties.title");
        assertThat(properties.getSignTextpartPrefill().get("department").isProfileFallbackEnabled()).isFalse();
    }

}
