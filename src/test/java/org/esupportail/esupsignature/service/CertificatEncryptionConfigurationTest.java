package org.esupportail.esupsignature.service;

import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.config.sign.SignProperties;
import org.esupportail.esupsignature.dto.ui.global.UiMessageDto;
import org.esupportail.esupsignature.entity.Certificat;
import org.esupportail.esupsignature.exception.EsupSignatureKeystoreException;
import org.esupportail.esupsignature.web.controller.admin.CertificatController;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

class CertificatEncryptionConfigurationTest {

    private CertificatService createService(SignProperties signProperties) {
        return new CertificatService(mock(GlobalProperties.class), signProperties, null, null,
                null, null, null, null, null, null, null);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   "})
    void rejectsMissingKeyBeforeReadingTheKeystore(String key) {
        SignProperties signProperties = new SignProperties();
        signProperties.setAes256Key(key);
        CertificatService certificatService = createService(signProperties);
        MultipartFile keystore = mock(MultipartFile.class);

        assertThatThrownBy(() -> certificatService.addCertificat(keystore, Set.of("ROLE_USER"), "password"))
                .isInstanceOf(EsupSignatureKeystoreException.class)
                .hasMessage("admin.certificats.error.aes256KeyMissing");
        verifyNoInteractions(keystore);
        assertThatThrownBy(() -> certificatService.encryptPassword("password"))
                .isInstanceOf(EsupSignatureKeystoreException.class)
                .hasMessage("admin.certificats.error.aes256KeyMissing");
    }

    @Test
    void redirectsWithAnExplicitAdminMessageWhenTheKeyIsMissing() {
        ResourceBundleMessageSource messageSource = new ResourceBundleMessageSource();
        messageSource.setBasename("i18n/messages");
        messageSource.setDefaultEncoding("UTF-8");
        CertificatController certificatController = new CertificatController(
                createService(new SignProperties()), mock(UserService.class), messageSource);
        RedirectAttributesModelMap redirectAttributes = new RedirectAttributesModelMap();

        assertThat(certificatController.addCertificat(mock(MultipartFile.class), Set.of("ROLE_USER"),
                "password", redirectAttributes)).isEqualTo("redirect:/admin/certificats");
        UiMessageDto message = (UiMessageDto) redirectAttributes.getFlashAttributes().get("message");
        assertThat(message.getType()).isEqualTo("error");
        assertThat(message.getText()).contains("sign.aes256-key", "32").doesNotContain("admin.certificats.error");
    }

    @Test
    void stillEncryptsAndDecryptsWithAConfiguredKey() {
        SignProperties signProperties = new SignProperties();
        signProperties.setAes256Key("0123456789abcdef0123456789abcdef");
        CertificatService certificatService = createService(signProperties);
        Certificat certificat = new Certificat();
        certificat.setPassword(certificatService.encryptPassword("password"));

        assertThat(certificatService.decryptPassword(certificat)).isEqualTo("password");
    }
}
