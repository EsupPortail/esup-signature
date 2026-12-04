package org.esupportail.esupsignature;

import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.config.WebAppConfig;
import org.esupportail.esupsignature.config.security.WebSecurityProperties;
import org.esupportail.esupsignature.dto.page.admin.AdminConfigViewDto;
import org.esupportail.esupsignature.dto.ui.global.SignatureUiConfigDto;
import org.esupportail.esupsignature.entity.Config;
import org.esupportail.esupsignature.entity.SignRequestParams;
import org.esupportail.esupsignature.entity.enums.SignType;
import org.esupportail.esupsignature.repository.ConfigRepository;
import org.esupportail.esupsignature.repository.OtpRepository;
import org.esupportail.esupsignature.service.ConfigService;
import org.esupportail.esupsignature.service.DocumentService;
import org.esupportail.esupsignature.service.interfaces.sms.SmsService;
import org.esupportail.esupsignature.service.ldap.LdapGroupService;
import org.esupportail.esupsignature.service.security.SpelGroupService;
import org.esupportail.esupsignature.service.utils.file.FileService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ConfigServiceTest {

    @Test
    void clearingHideAutoSignRestoresTheConfiguredValue() {
        GlobalProperties globalProperties = new GlobalProperties();
        globalProperties.setHideAutoSign(true);
        Config config = new Config();
        ConfigRepository configRepository = mock(ConfigRepository.class);
        when(configRepository.findAll()).thenReturn(List.of(config));
        ConfigService service = new ConfigService(
                configRepository, null, new WebSecurityProperties(), mock(SpelGroupService.class), globalProperties, null, null);

        service.updateHideAutoSign(false);
        assertThat(config.getHideAutoSign()).isFalse();
        assertThat(globalProperties.getHideAutoSign()).isFalse();

        service.updateHideAutoSign(true);
        assertThat(config.getHideAutoSign()).isTrue();
        assertThat(globalProperties.getHideAutoSign()).isTrue();

        service.updateHideAutoSign(false);

        service.updateHideAutoSign(null);
        assertThat(config.getHideAutoSign()).isNull();
        assertThat(globalProperties.getHideAutoSign()).isTrue();
        verify(configRepository, times(4)).save(config);
    }


    @Test
    void bothVisibilityOverridesLoadedAtStartupCanBeCleared() {
        GlobalProperties globalProperties = new GlobalProperties();
        globalProperties.setHideAutoSign(false);
        globalProperties.setHideWizardWorkflow(true);
        Config config = new Config();
        config.setHideAutoSign(true);
        config.setHideWizardWorkflow(false);
        ConfigRepository configRepository = mock(ConfigRepository.class);
        when(configRepository.findAll()).thenReturn(List.of(config));
        SpelGroupService spelGroupService = mock(SpelGroupService.class);
        when(spelGroupService.getGroups4eppnSpel()).thenReturn(new HashMap<>());
        ConfigService service = new ConfigService(
                configRepository, null, new WebSecurityProperties(), spelGroupService, globalProperties, null, null);

        new WebAppConfig(globalProperties, service);
        assertThat(globalProperties.getHideAutoSign()).isTrue();
        assertThat(globalProperties.getHideWizardWorkflow()).isFalse();

        service.updateHideAutoSign(null);
        service.updateHideWizardWorkflow(null);

        AdminConfigViewDto view = service.getAdminConfigView();
        assertThat(view.getHideAutoSign()).isNull();
        assertThat(view.getActiveHideAutoSign()).isFalse();
        assertThat(view.getHideWizardWorkflow()).isNull();
        assertThat(view.getActiveHideWizardWorkflow()).isTrue();
        verify(configRepository, times(2)).save(config);
    }

    @Test
    void savedVisibilityAndRoleExceptionsCanBeRestoredToTheirOriginalConfiguration() {
        GlobalProperties globalProperties = new GlobalProperties();
        globalProperties.setHideWizard(true);
        globalProperties.setHideSendSignRequest(false);
        globalProperties.setHideWizardExceptRoles(new ArrayList<>(List.of("ROLE_WIZARD_FILE")));
        globalProperties.setHideAutoSignExceptRoles(List.of("ROLE_AUTO_FILE"));
        globalProperties.setHideSendSignExceptRoles(List.of("ROLE_SEND_FILE"));
        Config config = new Config();
        config.setHideWizard(false);
        config.setHideSendSignRequest(true);
        config.setHideWizardExceptRoles("ROLE_WIZARD_DB");
        config.setHideAutoSignExceptRoles("");
        ConfigRepository repository = mock(ConfigRepository.class);
        when(repository.findAll()).thenReturn(List.of(config));
        SpelGroupService spelGroupService = mock(SpelGroupService.class);
        when(spelGroupService.getGroups4eppnSpel()).thenReturn(new HashMap<>());
        ConfigService service = new ConfigService(repository, null, new WebSecurityProperties(), spelGroupService, globalProperties, null, null);

        new WebAppConfig(globalProperties, service);
        assertThat(globalProperties.getHideWizard()).isFalse();
        assertThat(globalProperties.getHideSendSignRequest()).isTrue();
        assertThat(globalProperties.getHideWizardExceptRoles()).containsExactly("ROLE_WIZARD_DB");
        assertThat(globalProperties.getHideAutoSignExceptRoles()).isEmpty();
        assertThat(globalProperties.getHideSendSignExceptRoles()).containsExactly("ROLE_SEND_FILE");

        service.updateHideSendSignExceptRoles(" ROLE_ONE \r\n\r\nROLE_TWO\nROLE_ONE");
        AdminConfigViewDto view = service.getAdminConfigView();
        assertThat(view.getActiveHideSendSignExceptRoles()).isEqualTo("ROLE_ONE\nROLE_TWO");
        assertThat(view.getHideAutoSignExceptRoles()).isEmpty();

        service.updateHideWizard(null);
        service.updateHideSendSignRequest(null);
        service.updateHideWizardExceptRoles(null);
        service.updateHideAutoSignExceptRoles(null);
        service.updateHideSendSignExceptRoles(null);

        view = service.getAdminConfigView();
        assertThat(view.getHideWizard()).isNull();
        assertThat(view.getActiveHideWizard()).isTrue();
        assertThat(view.getHideSendSignRequest()).isNull();
        assertThat(view.getActiveHideSendSignRequest()).isFalse();
        assertThat(view.getHideWizardExceptRoles()).isNull();
        assertThat(view.getActiveHideWizardExceptRoles()).isEqualTo("ROLE_WIZARD_FILE");
        assertThat(view.getHideAutoSignExceptRoles()).isNull();
        assertThat(view.getActiveHideAutoSignExceptRoles()).isEqualTo("ROLE_AUTO_FILE");
        assertThat(view.getHideSendSignExceptRoles()).isNull();
        assertThat(view.getActiveHideSendSignExceptRoles()).isEqualTo("ROLE_SEND_FILE");
    }

    @Test
    void uploadAndReminderOverridesSupportZeroAndRestoreTheOriginalConfiguration() {
        GlobalProperties globalProperties = new GlobalProperties();
        globalProperties.setPdfOnly(false);
        globalProperties.setHoursBeforeRefreshNotif(24);
        Config config = new Config();
        config.setPdfOnly(true);
        config.setHoursBeforeRefreshNotif(12);
        ConfigRepository repository = mock(ConfigRepository.class);
        when(repository.findAll()).thenReturn(List.of(config));
        SpelGroupService spelGroupService = mock(SpelGroupService.class);
        when(spelGroupService.getGroups4eppnSpel()).thenReturn(new HashMap<>());
        ConfigService service = new ConfigService(repository, null, new WebSecurityProperties(), spelGroupService, globalProperties, null, null);

        new WebAppConfig(globalProperties, service);
        assertThat(service.getAdminConfigView().getActivePdfOnly()).isTrue();
        assertThat(service.getAdminConfigView().getActiveHoursBeforeRefreshNotif()).isEqualTo(12);

        assertThat(service.updateHoursBeforeRefreshNotif(0)).isTrue();
        assertThat(service.updateHoursBeforeRefreshNotif(-1)).isFalse();
        assertThat(config.getHoursBeforeRefreshNotif()).isZero();
        assertThat(service.getAdminConfigView().getActiveHoursBeforeRefreshNotif()).isZero();

        service.updatePdfOnly(null);
        assertThat(service.updateHoursBeforeRefreshNotif(null)).isTrue();

        AdminConfigViewDto view = service.getAdminConfigView();
        assertThat(view.getPdfOnly()).isNull();
        assertThat(view.getActivePdfOnly()).isFalse();
        assertThat(view.getHoursBeforeRefreshNotif()).isNull();
        assertThat(view.getActiveHoursBeforeRefreshNotif()).isEqualTo(24);
        verify(repository, times(3)).save(config);
    }

    @Test
    void documentOverridesPreserveLiteralFileNamesAndFeedSignaturePreviewAndRendering() throws Exception {
        GlobalProperties globalProperties = new GlobalProperties();
        Config config = new Config();
        ConfigRepository repository = mock(ConfigRepository.class);
        when(repository.findAll()).thenReturn(List.of(config));
        ConfigService service = new ConfigService(repository, null, new WebSecurityProperties(),
                mock(SpelGroupService.class), globalProperties, null, null);
        FileService fileService = new FileService(globalProperties);
        DocumentService documentService = new DocumentService(globalProperties, null, fileService, null, null);

        assertThat(service.updateDocumentSetting("applicationEmail", "not-an-email")).isFalse();
        assertThat(service.updateDocumentSetting("applicationEmail", "support@example.org")).isTrue();
        assertThat(service.updateDocumentSetting("fileNameSpacesReplaceBy", "$\\")).isTrue();
        assertThat(service.updateDocumentSetting("signedSuffix", "")).isTrue();
        assertThat(documentService.getSignedName("Nom fichier.pdf")).isEqualTo("Nom$\\fichier.pdf");
        assertThat(documentService.previewSignedName("Nom fichier.pdf", "_visa", null)).isEqualTo("Nom$\\fichier_visa.pdf");

        assertThat(service.updateDocumentSetting("defaultFontSize", "0")).isFalse();
        assertThat(service.updateDocumentSetting("signatureExtraLineHeightFactor", "NaN")).isFalse();
        assertThat(service.updateDocumentSetting("defaultFontSize", "20")).isTrue();
        assertThat(service.updateDocumentSetting("signatureExtraLineHeightFactor", "2")).isTrue();
        SignatureUiConfigDto preview = SignatureUiConfigDto.fromGlobalProperties(globalProperties);
        assertThat(preview.getDefaultFontSize()).isEqualTo(20);
        assertThat(preview.getSignatureExtraLineHeightFactor()).isEqualTo(2f);

        ByteArrayOutputStream image = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(200, 100, BufferedImage.TYPE_INT_ARGB), "png", image);
        SignRequestParams oneLine = new SignRequestParams();
        oneLine.setAddExtra(true);
        oneLine.setExtraText("Nom");
        SignRequestParams twoLines = new SignRequestParams();
        twoLines.setAddExtra(true);
        twoLines.setExtraText("Nom\nDate");
        BufferedImage oneLineImage = ImageIO.read(fileService.addTextToImage(new ByteArrayInputStream(image.toByteArray()),
                oneLine, SignType.signature, null, null, false));
        BufferedImage twoLineImage = ImageIO.read(fileService.addTextToImage(new ByteArrayInputStream(image.toByteArray()),
                twoLines, SignType.signature, null, null, false));
        int imageScale = globalProperties.getSignatureImageDpi() / 100;
        assertThat(twoLineImage.getHeight() - oneLineImage.getHeight())
                .isEqualTo(Math.round(preview.getDefaultFontSize() * preview.getSignatureExtraLineHeightFactor() * imageScale));

        assertThat(service.updateDocumentSetting("defaultFontSize", null)).isTrue();
        assertThat(service.updateDocumentSetting("fileNameSpacesReplaceBy", null)).isTrue();
        assertThat(config.getDefaultFontSize()).isNull();
        assertThat(globalProperties.getDefaultFontSize()).isEqualTo(14);
        assertThat(documentService.getSignedName("Nom fichier.pdf")).isEqualTo("Nom_fichier.pdf");
    }

    @Test
    void retentionOverridesValidateDaysAndRestoreOriginalValues() {
        GlobalProperties globalProperties = new GlobalProperties();
        globalProperties.setArchiveUri("file:/archives");
        globalProperties.setDelayBeforeCleaning(30);
        globalProperties.setDelayBeforeAnonymization(90);
        globalProperties.setTrashKeepDelay(45);
        globalProperties.setDocumentsHistoryDelay(60);
        Config config = new Config();
        config.setArchiveUri("smb://storage/archives");
        config.setTrashKeepDelay(10);
        ConfigRepository repository = mock(ConfigRepository.class);
        when(repository.findAll()).thenReturn(List.of(config));
        SpelGroupService spelGroupService = mock(SpelGroupService.class);
        when(spelGroupService.getGroups4eppnSpel()).thenReturn(new HashMap<>());
        ConfigService service = new ConfigService(repository, null, new WebSecurityProperties(), spelGroupService, globalProperties, null, null);

        new WebAppConfig(globalProperties, service);
        assertThat(service.getAdminConfigView().getActiveArchiveUri()).isEqualTo("smb://storage/archives");
        assertThat(service.getAdminConfigView().getActiveTrashKeepDelay()).isEqualTo(10);
        assertThat(service.updateDocumentSetting("archiveUri", "https://storage/archives")).isFalse();
        assertThat(service.updateDocumentSetting("archiveUri", "")).isTrue();
        assertThat(globalProperties.getArchiveUri()).isEmpty();
        assertThat(service.updateDocumentSetting("delayBeforeCleaning", "-2")).isFalse();
        assertThat(service.updateDocumentSetting("delayBeforeCleaning", "0")).isTrue();
        assertThat(service.updateDocumentSetting("delayBeforeAnonymization", "-1")).isTrue();
        assertThat(service.updateDocumentSetting("trashKeepDelay", "-1")).isTrue();
        assertThat(service.updateDocumentSetting("documentsHistoryDelay", "-1")).isTrue();

        AdminConfigViewDto updated = service.getAdminConfigView();
        assertThat(updated.getActiveDelayBeforeCleaning()).isZero();
        assertThat(updated.getActiveDelayBeforeAnonymization()).isEqualTo(-1);
        assertThat(updated.getActiveTrashKeepDelay()).isEqualTo(-1);
        assertThat(updated.getActiveDocumentsHistoryDelay()).isEqualTo(-1);

        for (String setting : List.of("archiveUri", "delayBeforeCleaning", "delayBeforeAnonymization", "trashKeepDelay", "documentsHistoryDelay")) {
            assertThat(service.updateDocumentSetting(setting, null)).isTrue();
        }
        AdminConfigViewDto restored = service.getAdminConfigView();
        assertThat(restored.getArchiveUri()).isNull();
        assertThat(restored.getDelayBeforeCleaning()).isNull();
        assertThat(restored.getDelayBeforeAnonymization()).isNull();
        assertThat(restored.getTrashKeepDelay()).isNull();
        assertThat(restored.getDocumentsHistoryDelay()).isNull();
        assertThat(restored.getActiveArchiveUri()).isEqualTo("file:/archives");
        assertThat(restored.getActiveDelayBeforeCleaning()).isEqualTo(30);
        assertThat(restored.getActiveDelayBeforeAnonymization()).isEqualTo(90);
        assertThat(restored.getActiveTrashKeepDelay()).isEqualTo(45);
        assertThat(restored.getActiveDocumentsHistoryDelay()).isEqualTo(60);
    }

    @Test
    void externalAccessOverridesKeepThePriorOtpPolicyAndValidateSmsAvailability() {
        GlobalProperties globalProperties = new GlobalProperties();
        globalProperties.setSmsRequired(false);
        globalProperties.setUserCanChangePhone(true);
        globalProperties.setOtpValidity(10);
        Config config = new Config();
        ConfigRepository repository = mock(ConfigRepository.class);
        when(repository.findAll()).thenReturn(List.of(config));
        OtpRepository otpRepository = mock(OtpRepository.class);
        ObjectProvider<SmsService> smsProvider = new DefaultListableBeanFactory()
                .getBeanProvider(SmsService.class);
        ConfigService service = new ConfigService(repository, null, new WebSecurityProperties(),
                mock(SpelGroupService.class), globalProperties, otpRepository, smsProvider);

        assertThat(service.updateDocumentSetting("smsRequired", "true")).isFalse();
        assertThat(service.updateDocumentSetting("otpValidity", "0")).isFalse();
        assertThat(config.getSmsRequired()).isNull();

        assertThat(service.updateDocumentSetting("otpValidity", "25")).isTrue();
        verify(otpRepository).preserveLegacyPolicies(10, false, true);
        assertThat(globalProperties.getOtpValidity()).isEqualTo(25);
        assertThat(service.updateDocumentSetting("userCanChangePhone", "false")).isTrue();
        verify(otpRepository).preserveLegacyPolicies(25, false, true);
        assertThat(globalProperties.getUserCanChangePhone()).isFalse();

        assertThat(service.updateDocumentSetting("sealAllDocs", "true")).isTrue();
        assertThat(service.updateDocumentSetting("sealAuthorizedForSignedFiles", "true")).isTrue();
        assertThat(globalProperties.getSealAllDocs()).isTrue();
        assertThat(globalProperties.getSealAuthorizedForSignedFiles()).isTrue();

        for (String setting : List.of("sealAllDocs", "sealAuthorizedForSignedFiles", "otpValidity", "userCanChangePhone")) {
            assertThat(service.updateDocumentSetting(setting, null)).isTrue();
        }
        assertThat(config.getOtpValidity()).isNull();
        assertThat(globalProperties.getOtpValidity()).isEqualTo(10);
        assertThat(globalProperties.getUserCanChangePhone()).isTrue();
        assertThat(globalProperties.getSealAllDocs()).isFalse();
        assertThat(globalProperties.getSealAuthorizedForSignedFiles()).isFalse();
    }

    @Test
    void adminViewShowsOnlyActiveMappingsMissingFromTheDatabaseRows() {
        GlobalProperties globalProperties = new GlobalProperties();
        globalProperties.setHideAutoSign(true);
        globalProperties.setHideWizardWorkflow(false);
        WebSecurityProperties webSecurityProperties = new WebSecurityProperties();
        webSecurityProperties.setMappingGroupsRoles(new HashMap<>(Map.of(
                "shared", "ROLE_FILE", "file-only", "ROLE_FILE_ONLY")));
        webSecurityProperties.setGroupMappingSpel(Map.of("ROLE_SHARED", "false", "ROLE_FILE_ONLY", "true"));

        Config config = new Config();
        config.setHideWizardWorkflow(true);
        config.getMappingGroupsRoles().put("shared", "ROLE_DATABASE");
        config.getGroupMappingSpel().put("ROLE_SHARED", "true");
        config.getMappingFiltersGroups().put("shared", "(cn=database)");
        ConfigRepository configRepository = mock(ConfigRepository.class);
        when(configRepository.findAll()).thenReturn(List.of(config));
        LdapGroupService ldapGroupService = mock(LdapGroupService.class);
        when(ldapGroupService.getLdapFiltersGroups()).thenReturn(Map.of(
                "(cn=database)", "shared", "(cn=file)", "shared", "(cn=file-only)", "file-only"));
        SpelGroupService spelGroupService = new SpelGroupService(globalProperties, webSecurityProperties, configRepository);
        ConfigService service = new ConfigService(configRepository, ldapGroupService, webSecurityProperties, spelGroupService, globalProperties, null, null);
        service.refreshMappings();

        AdminConfigViewDto view = service.getAdminConfigView();

        assertThat(view.getHideAutoSign()).isNull();
        assertThat(view.getActiveHideAutoSign()).isTrue();
        assertThat(view.getHideWizardWorkflow()).isTrue();
        assertThat(view.getActiveHideWizardWorkflow()).isFalse();
        assertThat(view.getMappingGroupsRoles()).containsExactlyEntriesOf(Map.of("shared", "ROLE_DATABASE"));
        assertThat(view.getRuntimeMappingGroupsRoles()).containsExactlyEntriesOf(Map.of("file-only", "ROLE_FILE_ONLY"));
        assertThat(view.getRuntimeGroupMappingSpel()).containsExactlyEntriesOf(Map.of("ROLE_FILE_ONLY", "true"));
        assertThat(view.getRuntimeLdapFiltersGroups()).containsExactlyInAnyOrderEntriesOf(
                Map.of("(cn=file)", "shared", "(cn=file-only)", "file-only"));
        assertThat(webSecurityProperties.getMappingGroupsRoles()).containsEntry("shared", "ROLE_DATABASE");
        assertThat(spelGroupService.getGroups4eppnSpel()).containsEntry("ROLE_SHARED", "true");
    }

    @Test
    void editingMappingsReplacesTheOriginalKeyAndProtectsOtherRows() {
        Config config = new Config();
        config.getMappingFiltersGroups().put("old", "(cn=old)");
        config.getMappingGroupsRoles().put("old", "ROLE_OLD");
        config.getMappingGroupsRoles().put("taken", "ROLE_TAKEN");
        config.getGroupMappingSpel().put("ROLE_OLD", "false");
        ConfigRepository configRepository = mock(ConfigRepository.class);
        when(configRepository.findAll()).thenReturn(List.of(config));
        WebSecurityProperties webSecurityProperties = new WebSecurityProperties();
        SpelGroupService spelGroupService = new SpelGroupService(new GlobalProperties(), webSecurityProperties, configRepository);
        ConfigService service = new ConfigService(configRepository, null, webSecurityProperties, spelGroupService, new GlobalProperties(), null, null);

        assertThat(service.updateMappingFiltersGroups("old", "new", "(cn=new)")).isTrue();
        assertThat(service.updateMappingGroupsRoles("old", "taken", "ROLE_NEW")).isFalse();
        assertThat(service.updateMappingGroupsRoles("missing", "new", "ROLE_NEW")).isFalse();
        assertThat(service.updateMappingGroupsRoles("old", "old", "ROLE_NEW")).isTrue();
        assertThat(service.updateGroupMappingSpel("ROLE_OLD", "ROLE_NEW", "true")).isTrue();

        assertThat(config.getMappingFiltersGroups()).containsExactlyEntriesOf(Map.of("new", "(cn=new)"));
        assertThat(config.getMappingGroupsRoles()).containsExactlyInAnyOrderEntriesOf(Map.of("old", "ROLE_NEW", "taken", "ROLE_TAKEN"));
        assertThat(config.getGroupMappingSpel()).containsExactlyEntriesOf(Map.of("ROLE_NEW", "true"));
        assertThat(spelGroupService.getGroups4eppnSpel()).containsExactlyEntriesOf(Map.of("ROLE_NEW", "true"));
    }

    @Test
    void refreshMappingsReloadsEveryMappingAndKeepsTheEffectiveRoleMapReference() {
        WebSecurityProperties webSecurityProperties = new WebSecurityProperties();
        webSecurityProperties.setMappingGroupsRoles(new HashMap<>(Map.of(
                "yaml-only", "ROLE_YAML",
                "shared-group", "ROLE_FROM_YAML")));
        Map<String, String> effectiveMappings = webSecurityProperties.getMappingGroupsRoles();

        Config config = new Config();
        config.getMappingGroupsRoles().put("shared-group", "ROLE_FROM_CONFIG");
        config.getMappingGroupsRoles().put("database-only", "ROLE_DATABASE");
        ConfigRepository configRepository = mock(ConfigRepository.class);
        when(configRepository.findAll()).thenReturn(List.of(config));

        LdapGroupService ldapGroupService = mock(LdapGroupService.class);
        SpelGroupService spelGroupService = mock(SpelGroupService.class);
        ConfigService service = new ConfigService(
                configRepository,
                ldapGroupService,
                webSecurityProperties,
                spelGroupService,
                mock(GlobalProperties.class), null, null);

        service.refreshMappings();

        assertThat(webSecurityProperties.getMappingGroupsRoles()).containsExactlyInAnyOrderEntriesOf(Map.of(
                "yaml-only", "ROLE_YAML",
                "shared-group", "ROLE_FROM_CONFIG",
                "database-only", "ROLE_DATABASE"));
        assertThat(webSecurityProperties.getMappingGroupsRoles()).isSameAs(effectiveMappings);
        verify(ldapGroupService).loadLdapFiltersGroups();
        verify(spelGroupService).initGroupMappingSpel();
    }
}
