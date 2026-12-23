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

        assertThatThrownBy(() -> certificatService.addCertificat(keystore, Set.of("ROLE_USER"), "password", null))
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
                "password", null, redirectAttributes)).isEqualTo("redirect:/admin/certificats");
        UiMessageDto message = (UiMessageDto) redirectAttributes.getFlashAttributes().get("message");
        assertThat(message.getType()).isEqualTo("error");
        assertThat(message.getText()).contains("sign.aes256-key", "32").doesNotContain("admin.certificats.error");
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.NullSource
    @ValueSource(strings = {"Cachet du service"})
    void additionAcceptsAnOptionalTitle(String title) throws Exception {
        CertificatService certificatService = mock(CertificatService.class);
        CertificatController certificatController = new CertificatController(
                certificatService, mock(UserService.class), new ResourceBundleMessageSource());
        org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder request =
                org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart("/admin/certificats")
                        .file("keystore", new byte[0]);
        request.param("roleNames", "ROLE_USER").param("password", "password");
        if (title != null) {
            request.param("title", title);
        }
        org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup(certificatController).build()
                .perform(request)
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl("/admin/certificats"));
        org.mockito.Mockito.verify(certificatService).addCertificat(org.mockito.ArgumentMatchers.any(MultipartFile.class),
                org.mockito.ArgumentMatchers.eq(Set.of("ROLE_USER")), org.mockito.ArgumentMatchers.eq("password"),
                org.mockito.ArgumentMatchers.eq(title));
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
