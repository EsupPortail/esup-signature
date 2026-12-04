package org.esupportail.esupsignature.service;

import jakarta.mail.internet.AddressException;
import jakarta.mail.internet.InternetAddress;
import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.config.security.WebSecurityProperties;
import org.esupportail.esupsignature.dto.page.admin.AdminConfigViewDto;
import org.esupportail.esupsignature.entity.Config;
import org.esupportail.esupsignature.repository.ConfigRepository;
import org.esupportail.esupsignature.repository.OtpRepository;
import org.esupportail.esupsignature.service.interfaces.sms.SmsService;
import org.esupportail.esupsignature.service.ldap.LdapGroupService;
import org.esupportail.esupsignature.service.security.SpelGroupService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.net.URI;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.BiConsumer;

@Service
public class ConfigService {

    private static final Logger logger = LoggerFactory.getLogger(ConfigService.class);

    private final ConfigRepository configRepository;
    private final LdapGroupService ldapGroupService;
    private final WebSecurityProperties webSecurityProperties;
    private final SpelGroupService spelGroupService;
    private final GlobalProperties globalProperties;
    private final OtpRepository otpRepository;
    private final ObjectProvider<SmsService> smsServiceProvider;
    private final Boolean configuredSealAllDocs;
    private final Boolean configuredSealAuthorizedForSignedFiles;
    private final Boolean configuredSmsRequired;
    private final Boolean configuredUserCanChangePhone;
    private final Integer configuredOtpValidity;
    private final String configuredArchiveUri;
    private final Integer configuredDelayBeforeCleaning;
    private final Integer configuredDelayBeforeAnonymization;
    private final Integer configuredTrashKeepDelay;
    private final Integer configuredDocumentsHistoryDelay;
    private final String configuredApplicationEmail;
    private final String configuredNamingTemplate;
    private final String configuredNamingTemplateArchive;
    private final String configuredSignedSuffix;
    private final String configuredFileNameSpacesReplaceBy;
    private final Integer configuredDefaultFontSize;
    private final Float configuredSignatureExtraLineHeightFactor;
    private final Boolean configuredPdfOnly;
    private final Integer configuredHoursBeforeRefreshNotif;
    private final Boolean configuredHideWizard;
    private final Boolean configuredHideSendSignRequest;
    private final List<String> configuredHideWizardExceptRoles;
    private final List<String> configuredHideAutoSignExceptRoles;
    private final List<String> configuredHideSendSignExceptRoles;
    private final Boolean configuredHideAutoSign;
    private final Boolean configuredHideWizardWorkflow;
    private final Map<String, String> yamlMappingGroupsRoles = new HashMap<>();

    public ConfigService(ConfigRepository configRepository, @Autowired(required = false) LdapGroupService ldapGroupService,
                         WebSecurityProperties webSecurityProperties, SpelGroupService spelGroupService,
                         GlobalProperties globalProperties, OtpRepository otpRepository,
                         @Qualifier("smsService") ObjectProvider<SmsService> smsServiceProvider) {
        this.configRepository = configRepository;
        this.ldapGroupService = ldapGroupService;
        this.webSecurityProperties = webSecurityProperties;
        this.spelGroupService = spelGroupService;
        this.globalProperties = globalProperties;
        this.otpRepository = otpRepository;
        this.smsServiceProvider = smsServiceProvider;
        if(globalProperties != null) {
            configuredSealAllDocs = globalProperties.getSealAllDocs();
            configuredSealAuthorizedForSignedFiles = globalProperties.getSealAuthorizedForSignedFiles();
            configuredSmsRequired = globalProperties.getSmsRequired();
            configuredUserCanChangePhone = globalProperties.getUserCanChangePhone();
            configuredOtpValidity = globalProperties.getOtpValidity();
            configuredArchiveUri = globalProperties.getArchiveUri();
            configuredDelayBeforeCleaning = globalProperties.getDelayBeforeCleaning();
            configuredDelayBeforeAnonymization = globalProperties.getDelayBeforeAnonymization();
            configuredTrashKeepDelay = globalProperties.getTrashKeepDelay();
            configuredDocumentsHistoryDelay = globalProperties.getDocumentsHistoryDelay();
            configuredApplicationEmail = globalProperties.getApplicationEmail();
            configuredNamingTemplate = globalProperties.getNamingTemplate();
            configuredNamingTemplateArchive = globalProperties.getNamingTemplateArchive();
            configuredSignedSuffix = globalProperties.getSignedSuffix();
            configuredFileNameSpacesReplaceBy = globalProperties.getFileNameSpacesReplaceBy();
            configuredDefaultFontSize = globalProperties.getDefaultFontSize();
            configuredSignatureExtraLineHeightFactor = globalProperties.getSignatureExtraLineHeightFactor();
            configuredPdfOnly = globalProperties.getPdfOnly();
            configuredHoursBeforeRefreshNotif = globalProperties.getHoursBeforeRefreshNotif();
            configuredHideWizard = globalProperties.getHideWizard();
            configuredHideSendSignRequest = globalProperties.getHideSendSignRequest();
            configuredHideWizardExceptRoles = List.copyOf(globalProperties.getHideWizardExceptRoles());
            configuredHideAutoSignExceptRoles = List.copyOf(globalProperties.getHideAutoSignExceptRoles());
            configuredHideSendSignExceptRoles = List.copyOf(globalProperties.getHideSendSignExceptRoles());
            configuredHideAutoSign = globalProperties.getHideAutoSign();
            configuredHideWizardWorkflow = globalProperties.getHideWizardWorkflow();
        } else {
            configuredSealAllDocs = null;
            configuredSealAuthorizedForSignedFiles = null;
            configuredSmsRequired = null;
            configuredUserCanChangePhone = null;
            configuredOtpValidity = null;
            configuredArchiveUri = null;
            configuredDelayBeforeCleaning = null;
            configuredDelayBeforeAnonymization = null;
            configuredTrashKeepDelay = null;
            configuredDocumentsHistoryDelay = null;
            configuredApplicationEmail = null;
            configuredNamingTemplate = null;
            configuredNamingTemplateArchive = null;
            configuredSignedSuffix = null;
            configuredFileNameSpacesReplaceBy = null;
            configuredDefaultFontSize = null;
            configuredSignatureExtraLineHeightFactor = null;
            configuredPdfOnly = null;
            configuredHoursBeforeRefreshNotif = null;
            configuredHideWizard = null;
            configuredHideSendSignRequest = null;
            configuredHideWizardExceptRoles = List.of();
            configuredHideAutoSignExceptRoles = List.of();
            configuredHideSendSignExceptRoles = List.of();
            configuredHideAutoSign = null;
            configuredHideWizardWorkflow = null;
        }
        yamlMappingGroupsRoles.putAll(webSecurityProperties.getMappingGroupsRoles());
    }

    @EventListener(ApplicationReadyEvent.class)
    @Transactional
    public void loadMappingGroupsRoles() {
        Map<String, String> effectiveMappings = webSecurityProperties.getMappingGroupsRoles();
        effectiveMappings.clear();
        yamlMappingGroupsRoles.forEach((group, role) -> {
            if(validateGroupName(group, "security.web.mapping-groups-roles")) {
                effectiveMappings.put(group, role);
            }
        });
        Iterator<Config> configs = configRepository.findAll().iterator();
        if(configs.hasNext()) {
            configs.next().getMappingGroupsRoles()
                    .forEach((group, role) -> {
                        if(validateGroupName(group, "config_mapping_groups_roles")) {
                            effectiveMappings.put(group, role);
                        }
                    });
        }
    }

    @Transactional
    public synchronized void refreshMappings() {
        loadMappingGroupsRoles();
        spelGroupService.initGroupMappingSpel();
        if(ldapGroupService != null) {
            ldapGroupService.loadLdapFiltersGroups();
        }
    }

    private boolean validateGroupName(String groupName, String source) {
        if(groupName != null && groupName.trim().endsWith(":")) {
            logger.error("Invalid group name [{}] in {}: the trailing ':' is YAML syntax and must not be part of the group name",
                    groupName, source);
            return false;
        }
        return true;
    }

    @Transactional
    public Config getConfig() {
        Iterator<Config> configs = configRepository.findAll().iterator();
        if(configs.hasNext()) {
            return configs.next();
        } else {
            return configRepository.save(new Config());
        }
    }

    @Transactional(readOnly = true)
    public synchronized AdminConfigViewDto getAdminConfigView() {
        Config config = getConfig();
        AdminConfigViewDto dto = new AdminConfigViewDto();
        dto.setMappingFiltersGroups(new LinkedHashMap<>(config.getMappingFiltersGroups()));
        dto.setMappingGroupsRoles(new LinkedHashMap<>(config.getMappingGroupsRoles()));
        dto.setGroupMappingSpel(new LinkedHashMap<>(config.getGroupMappingSpel()));
        Map<String, String> runtimeLdapFiltersGroups = new LinkedHashMap<>();
        if(ldapGroupService != null) {
            ldapGroupService.getLdapFiltersGroups().forEach((filter, group) -> {
                if(!dto.getMappingFiltersGroups().containsKey(group)
                        || !Objects.equals(filter, dto.getMappingFiltersGroups().get(group))) {
                    runtimeLdapFiltersGroups.put(filter, group);
                }
            });
        }
        dto.setRuntimeLdapFiltersGroups(runtimeLdapFiltersGroups);

        Map<String, String> runtimeMappingGroupsRoles = new LinkedHashMap<>(webSecurityProperties.getMappingGroupsRoles());
        runtimeMappingGroupsRoles.keySet().removeAll(dto.getMappingGroupsRoles().keySet());
        dto.setRuntimeMappingGroupsRoles(runtimeMappingGroupsRoles);

        Map<String, String> runtimeGroupMappingSpel = spelGroupService.getGroups4eppnSpel();
        runtimeGroupMappingSpel.keySet().removeAll(dto.getGroupMappingSpel().keySet());
        dto.setRuntimeGroupMappingSpel(runtimeGroupMappingSpel);

        dto.setSealAllDocs(config.getSealAllDocs());
        dto.setSealAuthorizedForSignedFiles(config.getSealAuthorizedForSignedFiles());
        dto.setSmsRequired(config.getSmsRequired());
        dto.setUserCanChangePhone(config.getUserCanChangePhone());
        dto.setOtpValidity(config.getOtpValidity());
        dto.setArchiveUri(config.getArchiveUri());
        dto.setDelayBeforeCleaning(config.getDelayBeforeCleaning());
        dto.setDelayBeforeAnonymization(config.getDelayBeforeAnonymization());
        dto.setTrashKeepDelay(config.getTrashKeepDelay());
        dto.setDocumentsHistoryDelay(config.getDocumentsHistoryDelay());
        dto.setApplicationEmail(config.getApplicationEmail());
        dto.setNamingTemplate(config.getNamingTemplate());
        dto.setNamingTemplateArchive(config.getNamingTemplateArchive());
        dto.setSignedSuffix(config.getSignedSuffix());
        dto.setFileNameSpacesReplaceBy(config.getFileNameSpacesReplaceBy());
        dto.setDefaultFontSize(config.getDefaultFontSize());
        dto.setSignatureExtraLineHeightFactor(config.getSignatureExtraLineHeightFactor());
        dto.setPdfOnly(config.getPdfOnly());
        dto.setHoursBeforeRefreshNotif(config.getHoursBeforeRefreshNotif());
        dto.setHideWizard(config.getHideWizard());
        dto.setHideSendSignRequest(config.getHideSendSignRequest());
        dto.setHideWizardExceptRoles(config.getHideWizardExceptRoles());
        dto.setHideAutoSignExceptRoles(config.getHideAutoSignExceptRoles());
        dto.setHideSendSignExceptRoles(config.getHideSendSignExceptRoles());
        dto.setHideAutoSign(config.getHideAutoSign());
        dto.setHideWizardWorkflow(config.getHideWizardWorkflow());
        if(globalProperties != null) {
            dto.setActiveSealAllDocs(globalProperties.getSealAllDocs());
            dto.setActiveSealAuthorizedForSignedFiles(globalProperties.getSealAuthorizedForSignedFiles());
            dto.setActiveSmsRequired(globalProperties.getSmsRequired());
            dto.setActiveUserCanChangePhone(globalProperties.getUserCanChangePhone());
            dto.setActiveOtpValidity(globalProperties.getOtpValidity());
            dto.setActiveArchiveUri(globalProperties.getArchiveUri());
            dto.setActiveDelayBeforeCleaning(globalProperties.getDelayBeforeCleaning());
            dto.setActiveDelayBeforeAnonymization(globalProperties.getDelayBeforeAnonymization());
            dto.setActiveTrashKeepDelay(globalProperties.getTrashKeepDelay());
            dto.setActiveDocumentsHistoryDelay(globalProperties.getDocumentsHistoryDelay());
            dto.setActiveApplicationEmail(globalProperties.getApplicationEmail());
            dto.setActiveNamingTemplate(globalProperties.getNamingTemplate());
            dto.setActiveNamingTemplateArchive(globalProperties.getNamingTemplateArchive());
            dto.setActiveSignedSuffix(globalProperties.getSignedSuffix());
            dto.setActiveFileNameSpacesReplaceBy(globalProperties.getFileNameSpacesReplaceBy());
            dto.setActiveDefaultFontSize(globalProperties.getDefaultFontSize());
            dto.setActiveSignatureExtraLineHeightFactor(globalProperties.getSignatureExtraLineHeightFactor());
            dto.setActivePdfOnly(globalProperties.getPdfOnly());
            dto.setActiveHoursBeforeRefreshNotif(globalProperties.getHoursBeforeRefreshNotif());
            dto.setActiveHideWizard(globalProperties.getHideWizard());
            dto.setActiveHideSendSignRequest(globalProperties.getHideSendSignRequest());
            dto.setActiveHideWizardExceptRoles(String.join("\n", globalProperties.getHideWizardExceptRoles()));
            dto.setActiveHideAutoSignExceptRoles(String.join("\n", globalProperties.getHideAutoSignExceptRoles()));
            dto.setActiveHideSendSignExceptRoles(String.join("\n", globalProperties.getHideSendSignExceptRoles()));
            dto.setActiveHideAutoSign(globalProperties.getHideAutoSign());
            dto.setActiveHideWizardWorkflow(globalProperties.getHideWizardWorkflow());
        }
        return dto;
    }

    @Transactional
    public void addMappingFiltersGroups(String group, String filter) {
        validateGroupName(group, "config_mapping_filters_groups");
        getConfig().getMappingFiltersGroups().put(group, filter);
        refreshMappings();
    }

    @Transactional
    public boolean updateMappingFiltersGroups(String originalGroup, String group, String filter) {
        if(!validateGroupName(group, "config_mapping_filters_groups")) {
            return false;
        }
        return updateMapping(getConfig().getMappingFiltersGroups(), originalGroup, group, filter);
    }

    @Transactional
    public void deleteMappingFiltersGroups(String group) {
        getConfig().getMappingFiltersGroups().remove(group);
        refreshMappings();
    }

    @Transactional
    public void addMappingGroupsRoles(String group, String role) {
        validateGroupName(group, "config_mapping_groups_roles");
        getConfig().getMappingGroupsRoles().put(group, role);
        refreshMappings();
    }

    @Transactional
    public boolean updateMappingGroupsRoles(String originalGroup, String group, String role) {
        if(!validateGroupName(group, "config_mapping_groups_roles")) {
            return false;
        }
        return updateMapping(getConfig().getMappingGroupsRoles(), originalGroup, group, role);
    }

    @Transactional
    public void deleteMappingGroupsRoles(String group) {
        getConfig().getMappingGroupsRoles().remove(group);
        refreshMappings();
    }

    @Transactional
    public void addGroupMappingSpel(String group, String spel) {
        getConfig().getGroupMappingSpel().put(group, spel);
        refreshMappings();
    }

    @Transactional
    public boolean updateGroupMappingSpel(String originalGroup, String group, String spel) {
        return updateMapping(getConfig().getGroupMappingSpel(), originalGroup, group, spel);
    }

    @Transactional
    public void deleteGroupMappingSpel(String group) {
        getConfig().getGroupMappingSpel().remove(group);
        refreshMappings();
    }

    private boolean updateMapping(Map<String, String> mappings, String originalGroup, String group, String value) {
        if(group.isBlank() || value.isBlank() || !mappings.containsKey(originalGroup)
                || (!originalGroup.equals(group) && mappings.containsKey(group))) {
            return false;
        }
        if(!originalGroup.equals(group)) {
            mappings.remove(originalGroup);
        }
        mappings.put(group, value);
        refreshMappings();
        return true;
    }

    public void applyConfigurationOverrides(Config config) {
        globalProperties.setSealAllDocs(configurationOverride(config.getSealAllDocs(), configuredSealAllDocs));
        globalProperties.setSealAuthorizedForSignedFiles(configurationOverride(config.getSealAuthorizedForSignedFiles(), configuredSealAuthorizedForSignedFiles));
        globalProperties.setSmsRequired(configurationOverride(config.getSmsRequired(), configuredSmsRequired));
        globalProperties.setUserCanChangePhone(configurationOverride(config.getUserCanChangePhone(), configuredUserCanChangePhone));
        globalProperties.setOtpValidity(configurationOverride(config.getOtpValidity(), configuredOtpValidity));
        globalProperties.setArchiveUri(configurationOverride(config.getArchiveUri(), configuredArchiveUri));
        globalProperties.setDelayBeforeCleaning(configurationOverride(config.getDelayBeforeCleaning(), configuredDelayBeforeCleaning));
        globalProperties.setDelayBeforeAnonymization(configurationOverride(config.getDelayBeforeAnonymization(), configuredDelayBeforeAnonymization));
        globalProperties.setTrashKeepDelay(configurationOverride(config.getTrashKeepDelay(), configuredTrashKeepDelay));
        globalProperties.setDocumentsHistoryDelay(configurationOverride(config.getDocumentsHistoryDelay(), configuredDocumentsHistoryDelay));
        globalProperties.setApplicationEmail(configurationOverride(config.getApplicationEmail(), configuredApplicationEmail));
        globalProperties.setNamingTemplate(configurationOverride(config.getNamingTemplate(), configuredNamingTemplate));
        globalProperties.setNamingTemplateArchive(configurationOverride(config.getNamingTemplateArchive(), configuredNamingTemplateArchive));
        globalProperties.setSignedSuffix(configurationOverride(config.getSignedSuffix(), configuredSignedSuffix));
        globalProperties.setFileNameSpacesReplaceBy(configurationOverride(config.getFileNameSpacesReplaceBy(), configuredFileNameSpacesReplaceBy));
        globalProperties.setDefaultFontSize(configurationOverride(config.getDefaultFontSize(), configuredDefaultFontSize));
        globalProperties.setSignatureExtraLineHeightFactor(configurationOverride(config.getSignatureExtraLineHeightFactor(), configuredSignatureExtraLineHeightFactor));
        globalProperties.setPdfOnly(configurationOverride(config.getPdfOnly(), configuredPdfOnly));
        globalProperties.setHoursBeforeRefreshNotif(configurationOverride(config.getHoursBeforeRefreshNotif(), configuredHoursBeforeRefreshNotif));
        globalProperties.setHideAutoSign(configurationOverride(config.getHideAutoSign(), configuredHideAutoSign));
        globalProperties.setHideWizardWorkflow(configurationOverride(config.getHideWizardWorkflow(), configuredHideWizardWorkflow));
        globalProperties.setHideWizard(configurationOverride(config.getHideWizard(), configuredHideWizard));
        globalProperties.setHideSendSignRequest(configurationOverride(config.getHideSendSignRequest(), configuredHideSendSignRequest));
        globalProperties.setHideWizardExceptRoles(roleExceptionsOverride(config.getHideWizardExceptRoles(), configuredHideWizardExceptRoles));
        globalProperties.setHideAutoSignExceptRoles(roleExceptionsOverride(config.getHideAutoSignExceptRoles(), configuredHideAutoSignExceptRoles));
        globalProperties.setHideSendSignExceptRoles(roleExceptionsOverride(config.getHideSendSignExceptRoles(), configuredHideSendSignExceptRoles));
    }

    @Transactional
    public void updateHideAutoSign(Boolean hideAutoSign) {
        Config config = getConfig();
        config.setHideAutoSign(hideAutoSign);
        configRepository.save(config);
        if(globalProperties != null) {
            if(hideAutoSign == null) {
                globalProperties.setHideAutoSign(configuredHideAutoSign);
            } else {
                globalProperties.setHideAutoSign(hideAutoSign);
            }
        }
    }

    @Transactional
    public void updateHideWizardWorkflow(Boolean hideWizardWorkflow) {
        Config config = getConfig();
        config.setHideWizardWorkflow(hideWizardWorkflow);
        configRepository.save(config);
        if(globalProperties != null) {
            if(hideWizardWorkflow == null) {
                globalProperties.setHideWizardWorkflow(configuredHideWizardWorkflow);
            } else {
                globalProperties.setHideWizardWorkflow(hideWizardWorkflow);
            }
        }
    }

    @Transactional
    public void updateHideWizard(Boolean hideWizard) {
        Config config = getConfig();
        config.setHideWizard(hideWizard);
        configRepository.save(config);
        publishConfigurationChange(() -> globalProperties.setHideWizard(configurationOverride(hideWizard, configuredHideWizard)));
    }

    @Transactional
    public void updateHideSendSignRequest(Boolean hideSendSignRequest) {
        Config config = getConfig();
        config.setHideSendSignRequest(hideSendSignRequest);
        configRepository.save(config);
        publishConfigurationChange(() -> globalProperties.setHideSendSignRequest(configurationOverride(hideSendSignRequest, configuredHideSendSignRequest)));
    }

    @Transactional
    public void updateHideWizardExceptRoles(String roles) {
        Config config = getConfig();
        config.setHideWizardExceptRoles(roles);
        configRepository.save(config);
        publishConfigurationChange(() -> globalProperties.setHideWizardExceptRoles(roleExceptionsOverride(roles, configuredHideWizardExceptRoles)));
    }

    @Transactional
    public void updateHideAutoSignExceptRoles(String roles) {
        Config config = getConfig();
        config.setHideAutoSignExceptRoles(roles);
        configRepository.save(config);
        publishConfigurationChange(() -> globalProperties.setHideAutoSignExceptRoles(roleExceptionsOverride(roles, configuredHideAutoSignExceptRoles)));
    }

    @Transactional
    public void updateHideSendSignExceptRoles(String roles) {
        Config config = getConfig();
        config.setHideSendSignExceptRoles(roles);
        configRepository.save(config);
        publishConfigurationChange(() -> globalProperties.setHideSendSignExceptRoles(roleExceptionsOverride(roles, configuredHideSendSignExceptRoles)));
    }

    @Transactional
    public void updatePdfOnly(Boolean pdfOnly) {
        Config config = getConfig();
        config.setPdfOnly(pdfOnly);
        configRepository.save(config);
        publishConfigurationChange(() -> globalProperties.setPdfOnly(configurationOverride(pdfOnly, configuredPdfOnly)));
    }

    @Transactional
    public boolean updateHoursBeforeRefreshNotif(Integer hoursBeforeRefreshNotif) {
        if(hoursBeforeRefreshNotif != null && hoursBeforeRefreshNotif < 0) {
            return false;
        }
        Config config = getConfig();
        config.setHoursBeforeRefreshNotif(hoursBeforeRefreshNotif);
        configRepository.save(config);
        publishConfigurationChange(() -> globalProperties.setHoursBeforeRefreshNotif(
                configurationOverride(hoursBeforeRefreshNotif, configuredHoursBeforeRefreshNotif)));
        return true;
    }

    @Transactional
    public boolean updateDocumentSetting(String setting, String value) {
        try {
            switch (setting) {
                case "sealAllDocs" -> updateDocumentOverride(booleanOverride(value), configuredSealAllDocs,
                        Config::setSealAllDocs, GlobalProperties::setSealAllDocs);
                case "sealAuthorizedForSignedFiles" -> updateDocumentOverride(booleanOverride(value), configuredSealAuthorizedForSignedFiles,
                        Config::setSealAuthorizedForSignedFiles, GlobalProperties::setSealAuthorizedForSignedFiles);
                case "smsRequired" -> {
                    Boolean override = booleanOverride(value);
                    if(Boolean.TRUE.equals(configurationOverride(override, configuredSmsRequired))) {
                        SmsService smsService = smsServiceProvider.getIfAvailable();
                        if(smsService == null || "EMAIL".equals(smsService.getName())) {
                            return false;
                        }
                    }
                    preserveLegacyOtpPolicies();
                    updateDocumentOverride(override, configuredSmsRequired, Config::setSmsRequired, GlobalProperties::setSmsRequired);
                }
                case "userCanChangePhone" -> {
                    Boolean override = booleanOverride(value);
                    preserveLegacyOtpPolicies();
                    updateDocumentOverride(override, configuredUserCanChangePhone, Config::setUserCanChangePhone, GlobalProperties::setUserCanChangePhone);
                }
                case "otpValidity" -> {
                    Integer override = positiveIntegerOverride(value);
                    preserveLegacyOtpPolicies();
                    updateDocumentOverride(override, configuredOtpValidity, Config::setOtpValidity, GlobalProperties::setOtpValidity);
                }
                case "archiveUri" -> updateDocumentOverride(archiveUriOverride(value), configuredArchiveUri,
                        Config::setArchiveUri, GlobalProperties::setArchiveUri);
                case "delayBeforeCleaning" -> updateDocumentOverride(retentionDelayOverride(value), configuredDelayBeforeCleaning,
                        Config::setDelayBeforeCleaning, GlobalProperties::setDelayBeforeCleaning);
                case "delayBeforeAnonymization" -> updateDocumentOverride(retentionDelayOverride(value), configuredDelayBeforeAnonymization,
                        Config::setDelayBeforeAnonymization, GlobalProperties::setDelayBeforeAnonymization);
                case "trashKeepDelay" -> updateDocumentOverride(retentionDelayOverride(value), configuredTrashKeepDelay,
                        Config::setTrashKeepDelay, GlobalProperties::setTrashKeepDelay);
                case "documentsHistoryDelay" -> updateDocumentOverride(retentionDelayOverride(value), configuredDocumentsHistoryDelay,
                        Config::setDocumentsHistoryDelay, GlobalProperties::setDocumentsHistoryDelay);
                case "applicationEmail" -> updateDocumentOverride(contactEmail(value), configuredApplicationEmail,
                        Config::setApplicationEmail, GlobalProperties::setApplicationEmail);
                case "namingTemplate" -> updateDocumentOverride(namingTemplateOverride(value), configuredNamingTemplate,
                        Config::setNamingTemplate, GlobalProperties::setNamingTemplate);
                case "namingTemplateArchive" -> updateDocumentOverride(value, configuredNamingTemplateArchive,
                        Config::setNamingTemplateArchive, GlobalProperties::setNamingTemplateArchive);
                case "signedSuffix" -> updateDocumentOverride(value, configuredSignedSuffix,
                        Config::setSignedSuffix, GlobalProperties::setSignedSuffix);
                case "fileNameSpacesReplaceBy" -> updateDocumentOverride(value, configuredFileNameSpacesReplaceBy,
                        Config::setFileNameSpacesReplaceBy, GlobalProperties::setFileNameSpacesReplaceBy);
                case "defaultFontSize" -> updateDocumentOverride(positiveIntegerOverride(value), configuredDefaultFontSize,
                        Config::setDefaultFontSize, GlobalProperties::setDefaultFontSize);
                case "signatureExtraLineHeightFactor" -> updateDocumentOverride(lineHeightOverride(value), configuredSignatureExtraLineHeightFactor,
                        Config::setSignatureExtraLineHeightFactor, GlobalProperties::setSignatureExtraLineHeightFactor);
                default -> {
                    return false;
                }
            }
            return true;
        } catch (IllegalArgumentException exception) {
            return false;
        }
    }

    private <T> void updateDocumentOverride(T value, T configured, BiConsumer<Config, T> store, BiConsumer<GlobalProperties, T> apply) {
        Config config = getConfig();
        store.accept(config, value);
        configRepository.save(config);
        publishConfigurationChange(() -> apply.accept(globalProperties, configurationOverride(value, configured)));
    }

    private void preserveLegacyOtpPolicies() {
        otpRepository.preserveLegacyPolicies(globalProperties.getOtpValidity(),
                Boolean.TRUE.equals(globalProperties.getSmsRequired()), Boolean.TRUE.equals(globalProperties.getUserCanChangePhone()));
    }

    private Boolean booleanOverride(String value) {
        if(value == null) {
            return null;
        }
        if(!"true".equals(value) && !"false".equals(value)) {
            throw new IllegalArgumentException();
        }
        return Boolean.valueOf(value);
    }

    private String archiveUriOverride(String value) {
        if(value == null) {
            return null;
        }
        String destination = value.strip();
        String scheme = URI.create(destination.replace(" ", "%20")).getScheme();
        if(scheme != null && !Set.of("file", "sftp", "ftp", "smb", "cmis").contains(scheme)) {
            throw new IllegalArgumentException();
        }
        return destination;
    }

    private Integer retentionDelayOverride(String value) {
        if(value == null) {
            return null;
        }
        int delay = Integer.parseInt(value);
        if(delay < -1) {
            throw new IllegalArgumentException();
        }
        return delay;
    }

    private String contactEmail(String value) {
        if(value == null) {
            return null;
        }
        String email = value.strip();
        try {
            InternetAddress address = new InternetAddress(email, true);
            address.validate();
            if(!email.equals(address.getAddress()) || address.isGroup()) {
                throw new IllegalArgumentException();
            }
            return email;
        } catch (AddressException exception) {
            throw new IllegalArgumentException(exception);
        }
    }

    private String namingTemplateOverride(String value) {
        if(value != null && value.isBlank()) {
            throw new IllegalArgumentException();
        }
        return value;
    }

    private Integer positiveIntegerOverride(String value) {
        if(value == null) {
            return null;
        }
        int size = Integer.parseInt(value);
        if(size <= 0) {
            throw new IllegalArgumentException();
        }
        return size;
    }

    private Float lineHeightOverride(String value) {
        if(value == null) {
            return null;
        }
        float factor = Float.parseFloat(value);
        if(!Float.isFinite(factor) || factor <= 0) {
            throw new IllegalArgumentException();
        }
        return factor;
    }

    private <T> T configurationOverride(T override, T configured) {
        if(override != null) {
            return override;
        }
        return configured;
    }

    private List<String> roleExceptionsOverride(String override, List<String> configured) {
        if(override != null) {
            return override.lines().map(String::strip).filter(role -> !role.isEmpty()).distinct().toList();
        }
        return configured;
    }

    private void publishConfigurationChange(Runnable change) {
        if(globalProperties != null && TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    change.run();
                }
            });
        } else if(globalProperties != null) {
            change.run();
        }
    }
}
