package org.esupportail.esupsignature.service;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import com.google.common.cache.CacheLoader;
import com.google.common.cache.LoadingCache;
import eu.europa.esig.dss.enumerations.CertificateQualification;
import eu.europa.esig.dss.model.DSSException;
import eu.europa.esig.dss.model.x509.CertificateToken;
import eu.europa.esig.dss.simplecertificatereport.SimpleCertificateReport;
import eu.europa.esig.dss.spi.DSSUtils;
import eu.europa.esig.dss.spi.validation.CertificateVerifier;
import eu.europa.esig.dss.token.AbstractKeyStoreTokenConnection;
import eu.europa.esig.dss.token.DSSPrivateKeyEntry;
import eu.europa.esig.dss.token.Pkcs12SignatureToken;
import eu.europa.esig.dss.token.SignatureTokenConnection;
import eu.europa.esig.dss.validation.CertificateValidator;
import jakarta.annotation.PostConstruct;
import org.esupportail.esupsignature.dss.model.LocalCertificatesChangedEvent;
import org.springframework.context.ApplicationEventPublisher;
import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.config.certificat.SealCertificatProperties;
import org.esupportail.esupsignature.config.sign.SignProperties;
import org.esupportail.esupsignature.dto.ui.global.CertificatViewDto;
import org.esupportail.esupsignature.entity.AppliVersion;
import org.esupportail.esupsignature.entity.Certificat;
import org.esupportail.esupsignature.entity.User;
import org.esupportail.esupsignature.entity.WorkflowStep;
import org.esupportail.esupsignature.entity.enums.UserType;
import org.esupportail.esupsignature.entity.enums.SignLevel;
import org.esupportail.esupsignature.exception.EsupSignatureKeystoreException;
import org.esupportail.esupsignature.exception.EsupSignatureRuntimeException;
import org.esupportail.esupsignature.repository.AppliVersionRepository;
import org.esupportail.esupsignature.repository.CertificatRepository;
import org.esupportail.esupsignature.repository.WorkflowStepRepository;
import org.esupportail.esupsignature.service.mail.MailService;
import org.esupportail.esupsignature.service.utils.sign.OpenSCSignatureToken;
import org.jetbrains.annotations.NotNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.HealthIndicator;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.io.ByteArrayInputStream;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.Key;
import java.security.KeyStore;
import java.security.ProviderException;
import java.security.SecureRandom;
import java.util.*;
import java.util.concurrent.TimeUnit;

@Service
public class CertificatService implements HealthIndicator {

    private static final Logger logger = LoggerFactory.getLogger(CertificatService.class);

    private final OpenSCSignatureToken openSCSignatureToken;
    private static LoadingCache<String, List<DSSPrivateKeyEntry>> dssPrivateKeyEntriesCache;
    private static LoadingCache<String, List<SealCertificatProperties>> sealCertificatPropertiesCache;
    private final Cache<String, SignLevel> certificateSignLevels = CacheBuilder.newBuilder()
            .maximumSize(1000).expireAfterWrite(10, TimeUnit.MINUTES).build();
    private final Cache<Long, SignLevel> groupCertificateSignLevels = CacheBuilder.newBuilder()
            .maximumSize(1000).expireAfterWrite(10, TimeUnit.MINUTES).build();
    private static boolean isCertificatWasPresent = false;
    private static boolean firstStart = true;
    private final UserService userService;
    private final UserKeystoreService userKeystoreService;
    private final CertificateVerifier certificateVerifier;
    private final MailService mailService;
    private final CertificatRepository certificatRepository;
    private final DocumentService documentService;
    private final WorkflowStepRepository workflowStepRepository;
    private final GlobalProperties globalProperties;
    private final SignProperties signProperties;
    private final AppliVersionRepository appliVersionRepository;
    private final ApplicationEventPublisher applicationEventPublisher;

    public CertificatService(GlobalProperties globalProperties, SignProperties signProperties, UserService userService, @Autowired(required = false) UserKeystoreService userKeystoreService, CertificateVerifier certificateVerifier, MailService mailService, CertificatRepository certificatRepository, DocumentService documentService, WorkflowStepRepository workflowStepRepository, AppliVersionRepository appliVersionRepository, ApplicationEventPublisher applicationEventPublisher) {
        this.applicationEventPublisher = applicationEventPublisher;
        this.globalProperties = globalProperties;
        this.userService = userService;
        this.userKeystoreService = userKeystoreService;
        this.certificateVerifier = certificateVerifier;
        this.mailService = mailService;
        this.certificatRepository = certificatRepository;
        this.documentService = documentService;
        this.workflowStepRepository = workflowStepRepository;
        this.appliVersionRepository = appliVersionRepository;
        if(!globalProperties.getSealCertificatProperties().isEmpty()) {
            SealCertificatProperties defaultSeal = globalProperties.getSealCertificatProperties().get("default");
            if(defaultSeal == null) {
                defaultSeal = globalProperties.getSealCertificatProperties().values().iterator().next();
            }
            this.openSCSignatureToken = new OpenSCSignatureToken(new KeyStore.PasswordProtection(defaultSeal.getSealCertificatPin().toCharArray()), signProperties, defaultSeal.getSealCertificatDriver(), defaultSeal.getSealCertificatSlotId());
        } else {
            this.openSCSignatureToken = null;
        }
        this.signProperties = signProperties;
        dssPrivateKeyEntriesCache = CacheBuilder.newBuilder().expireAfterWrite(10, TimeUnit.MINUTES).build(new CacheLoader<>() {
            @Override
            public @NotNull List<DSSPrivateKeyEntry> load(@NotNull String s) {
                return new ArrayList<>();
            }
        });

        sealCertificatPropertiesCache = CacheBuilder.newBuilder().expireAfterWrite(10, TimeUnit.MINUTES).build(new CacheLoader<>() {
            @Override
            public @NotNull List<SealCertificatProperties> load(@NotNull String s) {
                return new ArrayList<>();
            }
        });
    }


    public Certificat getById(Long id) {
        return certificatRepository.findById(id).get();
    }

    @Transactional
    public List<Certificat> getCertificatByUser(String userEppn) {
        User user = userService.getByEppn(userEppn);
        Set<String> roles = user.getRoles();
        Set<Certificat> certificats = new HashSet<>(certificatRepository.findByRolesIn(roles));
        return certificats.stream().sorted(Comparator.comparing(Certificat::getId)).toList();
    }

    @Transactional(readOnly = true)
    public List<Certificat> getAvailableGroupCertificates(String userEppn) {
        return getCertificatByUser(userEppn).stream()
                .filter(certificate -> isCertificateExpirationAllowed(certificate.getExpireDate()))
                .toList();
    }

    private boolean isCertificateExpirationAllowed(Date expirationDate) {
        return Boolean.TRUE.equals(signProperties.getSignWithExpiredCertificate())
                || expirationDate == null || !expirationDate.before(new Date());
    }

    public List<Certificat> getAllCertificats() {
        List<Certificat> certificats = new ArrayList<>();
        certificatRepository.findAll().forEach(certificats::add);
        return certificats;
    }

    @Transactional(readOnly = true)
    public List<CertificatViewDto> getAllCertificatViews() {
        List<CertificatViewDto> certificats = new ArrayList<>();
        certificatRepository.findAll().forEach(certificat -> {
            CertificatViewDto certificatViewDto = new CertificatViewDto(
                certificat.getId(),
                certificat.getTitle(),
                certificat.getKeystore().getFileName(),
                certificat.getCreateDate(),
                certificat.getExpireDate(),
                certificat.getRoles());
            certificatViewDto.setEidasLevel(getGroupCertificateEidasLevel(certificat));
            certificats.add(certificatViewDto);
        });
        return certificats;
    }

    public boolean hasConfiguredSealCertificat(String sealCertificatName) {
        return StringUtils.hasText(sealCertificatName) && globalProperties.getSealCertificatProperties().containsKey(sealCertificatName);
    }

    public String getDefaultSealCertificatName() {
        if(globalProperties.getSealCertificatProperties().containsKey("default")) {
            return "default";
        }
        return globalProperties.getSealCertificatProperties().keySet().stream().findFirst().orElse(null);
    }

    public String resolveWorkflowStepSealCertificatName(WorkflowStep workflowStep) {
        if(workflowStep == null || workflowStep.getCertificat() != null || globalProperties.getSealCertificatProperties().isEmpty()) {
            return null;
        }
        if(hasConfiguredSealCertificat(workflowStep.getSealCertificatName())) {
            return workflowStep.getSealCertificatName();
        }
        return getDefaultSealCertificatName();
    }

    public String getSealCertificatDisplayName(String sealCertificatName) {
        if(!hasConfiguredSealCertificat(sealCertificatName)) {
            return null;
        }
        SealCertificatProperties sealCertificatProperties = globalProperties.getSealCertificatProperties().get(sealCertificatName);
        if(sealCertificatProperties != null && StringUtils.hasText(sealCertificatProperties.getSealCertificatTitle())) {
            return sealCertificatProperties.getSealCertificatTitle();
        }
        return sealCertificatName;
    }

    public void applyWorkflowStepCertificateSelection(WorkflowStep workflowStep, String certificatSelection) {
        if(workflowStep == null) {
            return;
        }
        if(!StringUtils.hasText(certificatSelection)) {
            workflowStep.setCertificat(null);
            workflowStep.setSealCertificatName(getDefaultSealCertificatName());
            return;
        }
        if(certificatSelection.startsWith("cert:")) {
            workflowStep.setCertificat(getById(Long.parseLong(certificatSelection.substring("cert:".length()))));
            workflowStep.setSealCertificatName(null);
            return;
        }
        if(certificatSelection.startsWith("seal:")) {
            String sealCertificatName = certificatSelection.substring("seal:".length());
            if(!hasConfiguredSealCertificat(sealCertificatName)) {
                throw new EsupSignatureRuntimeException("Certificat cachet inconnu : " + sealCertificatName);
            }
            workflowStep.setCertificat(null);
            workflowStep.setSealCertificatName(sealCertificatName);
            return;
        }
        try {
            workflowStep.setCertificat(getById(Long.parseLong(certificatSelection)));
            workflowStep.setSealCertificatName(null);
        } catch (NumberFormatException e) {
            if(hasConfiguredSealCertificat(certificatSelection)) {
                workflowStep.setCertificat(null);
                workflowStep.setSealCertificatName(certificatSelection);
            } else {
                throw new EsupSignatureRuntimeException("Sélection de certificat invalide : " + certificatSelection, e);
            }
        }
    }

    @Transactional
    public void addCertificat(MultipartFile keystore, Set<String> roles, String password, String title) throws IOException, EsupSignatureKeystoreException {
        validateEncryptionKey();
        if(userKeystoreService != null) {
            Certificat certificat = new Certificat();
            byte[] keystoreBytes = keystore.getBytes();
            Pkcs12SignatureToken pkcs12SignatureToken = userKeystoreService.getPkcs12Token(new ByteArrayInputStream(keystoreBytes), password);
            CertificateToken certificateToken = userKeystoreService.getCertificateToken(pkcs12SignatureToken);
            certificat.setKeystore(documentService.createDocument(new ByteArrayInputStream(keystoreBytes), userService.getSystemUser(), certificateToken.getSubject().getPrincipal().getName("CANONICAL"), keystore.getContentType()));
            certificat.setRoles(roles);
            if (StringUtils.hasText(title)) {
                certificat.setTitle(title.trim());
            }
            certificat.setPassword(encryptPassword(password));
            certificat.setCreateDate(certificateToken.getCreationDate());
            certificat.setExpireDate(certificateToken.getNotAfter());
            certificatRepository.save(certificat);
            applicationEventPublisher.publishEvent(new LocalCertificatesChangedEvent());
        } else {
            logger.warn("impossible to add certificat without certificat verifier");
        }
    }

    @Transactional
    public void delete(Long id) {
        Certificat certificat = getById(id);
        workflowStepRepository.detachCertificat(id);
        certificatRepository.delete(certificat);
        applicationEventPublisher.publishEvent(new LocalCertificatesChangedEvent());
        if (certificat.getKeystore().getId() != null) {
            groupCertificateSignLevels.invalidate(certificat.getKeystore().getId());
        }
    }

    public String decryptPassword(Certificat certificat) {
        try {
            return decryptPasswordGCM(certificat.getPassword());
        } catch (Exception e) {
            logger.warn(e.getMessage() + " : convert to new encryption method");
            try {
                String decrypted = decryptPasswordLegacyECB(certificat.getPassword());
                String reencrypted = encryptPassword(decrypted);
                certificat.setPassword(reencrypted);
                certificatRepository.save(certificat);
                logger.info("Certificat migré: " + certificat.getId());
                return decrypted;
            } catch (Exception e2) {
                logger.error("Déchiffrement échoué", e2);
                throw new RuntimeException("Déchiffrement échoué", e2);
            }
        }
    }

    private String decryptPasswordLegacyECB(String encodedData) throws Exception {
        Key aesKey = new SecretKeySpec(signProperties.getAesKey().getBytes(StandardCharsets.UTF_8), "AES");
        Cipher cipher = Cipher.getInstance("AES/ECB/PKCS5Padding");
        cipher.init(Cipher.DECRYPT_MODE, aesKey);
        return new String(cipher.doFinal(Base64.getDecoder().decode(encodedData)), StandardCharsets.UTF_8);
    }

    private String decryptPasswordGCM(String encodedData) throws Exception {
        Key aes256Key = new SecretKeySpec(signProperties.getAes256Key().getBytes(StandardCharsets.UTF_8), 0, 32, "AES");
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");

        byte[] data = Base64.getDecoder().decode(encodedData);
        byte[] iv = Arrays.copyOfRange(data, 0, 12);
        byte[] ciphertext = Arrays.copyOfRange(data, 12, data.length);

        GCMParameterSpec spec = new GCMParameterSpec(128, iv);
        cipher.init(Cipher.DECRYPT_MODE, aes256Key, spec);

        return new String(cipher.doFinal(ciphertext), StandardCharsets.UTF_8);
    }

    private void validateEncryptionKey() {
        if (!StringUtils.hasText(signProperties.getAes256Key())) {
            throw new EsupSignatureKeystoreException("admin.certificats.error.aes256KeyMissing");
        }
    }

    public String encryptPassword(String password) {
        validateEncryptionKey();
        try {
            Key aes256Key = new SecretKeySpec(signProperties.getAes256Key().getBytes(StandardCharsets.UTF_8), 0, 32, "AES");
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");

            byte[] iv = new byte[12];
            SecureRandom.getInstanceStrong().nextBytes(iv);
            GCMParameterSpec spec = new GCMParameterSpec(128, iv);

            cipher.init(Cipher.ENCRYPT_MODE, aes256Key, spec);
            byte[] encrypted = cipher.doFinal(password.getBytes(StandardCharsets.UTF_8));

            byte[] result = new byte[iv.length + encrypted.length];
            System.arraycopy(iv, 0, result, 0, iv.length);
            System.arraycopy(encrypted, 0, result, iv.length, encrypted.length);

            return Base64.getEncoder().encodeToString(result);
        } catch (Exception e) {
            logger.error("Erreur chiffrement", e);
            throw new RuntimeException("Chiffrement échoué", e);
        }
    }

    public SignatureTokenConnection getSealToken(SealCertificatProperties sealCertificatProperties) {
        if((StringUtils.hasText(sealCertificatProperties.getSealCertificatDriver()) && sealCertificatProperties.getSealCertificatType().equals(SealCertificatProperties.TokenType.PKCS11)) || sealCertificatProperties.getSealCertificatType().equals(org.esupportail.esupsignature.config.certificat.SealCertificatProperties.TokenType.PKCS12)) {
            return getPkcsToken(sealCertificatProperties);
        } else if(sealCertificatProperties.getSealCertificatType().equals(SealCertificatProperties.TokenType.OPENSC)){
            return openSCSignatureToken;
        }
        return null;
    }

    public AbstractKeyStoreTokenConnection getPkcsToken(SealCertificatProperties sealCertificatProperties) throws EsupSignatureKeystoreException {
        if (StringUtils.hasText(sealCertificatProperties.getSealCertificatPin())) {
            if (StringUtils.hasText(sealCertificatProperties.getSealCertificatDriver()) && sealCertificatProperties.getSealCertificatType().equals(SealCertificatProperties.TokenType.PKCS11)) {
                KeyStore.PasswordProtection passwordProtection = new KeyStore.PasswordProtection(sealCertificatProperties.getSealCertificatPin().toCharArray());
                try {
                    return new eu.europa.esig.dss.token.Pkcs11SignatureToken(sealCertificatProperties.getSealCertificatDriver(), passwordProtection, sealCertificatProperties.getSealCertificatSlotId());
                } catch (ProviderException | NullPointerException e) {
                    throw new EsupSignatureKeystoreException("Impossible d'initialiser le token PKCS#11", e);
                }
            } else if (StringUtils.hasText(sealCertificatProperties.getSealCertificatFile()) && sealCertificatProperties.getSealCertificatType().equals(SealCertificatProperties.TokenType.PKCS12)) {
                try (FileInputStream fileInputStream = new FileInputStream(sealCertificatProperties.getSealCertificatFile())) {
                    return userKeystoreService.getPkcs12Token(fileInputStream, sealCertificatProperties.getSealCertificatPin());
                } catch (FileNotFoundException e) {
                    logger.error(e.getMessage());
                } catch (IOException e) {
                    throw new EsupSignatureKeystoreException("Impossible de lire le fichier PKCS#12", e);
                }
            }
        }
        throw new EsupSignatureKeystoreException("no seal certificat present (no type or no pin");
    }

    private DSSPrivateKeyEntry getFirstPrivateKeyEntry(SignatureTokenConnection tokenConnection, SealCertificatProperties sealCertificatProperties) throws EsupSignatureKeystoreException {
        List<DSSPrivateKeyEntry> keys = tokenConnection.getKeys();
        if (keys == null || keys.isEmpty()) {
            throw new EsupSignatureKeystoreException("Aucune clé privée trouvée pour le certificat cachet " + getSealCertificatLogName(sealCertificatProperties));
        }
        return keys.get(0);
    }

    private DSSPrivateKeyEntry probePkcsPrivateKeyEntry(SealCertificatProperties sealCertificatProperties) throws EsupSignatureKeystoreException {
        AbstractKeyStoreTokenConnection tokenConnection = null;
        try {
            tokenConnection = getPkcsToken(sealCertificatProperties);
            return getFirstPrivateKeyEntry(tokenConnection, sealCertificatProperties);
        } catch (ProviderException | NullPointerException e) {
            logger.warn("Erreur PKCS#11 transitoire pendant la sonde du certificat cachet {}", getSealCertificatLogName(sealCertificatProperties), e);
            throw new EsupSignatureKeystoreException("Erreur PKCS#11 transitoire pendant la lecture du certificat cachet", e);
        } finally {
            closeTokenQuietly(tokenConnection, sealCertificatProperties);
        }
    }

    private void closeTokenQuietly(SignatureTokenConnection tokenConnection, SealCertificatProperties sealCertificatProperties) {
        if (tokenConnection == null) {
            return;
        }
        try {
            tokenConnection.close();
        } catch (Exception e) {
            logger.debug("Impossible de fermer proprement le token pour le certificat cachet {}", getSealCertificatLogName(sealCertificatProperties), e);
        }
    }

    private String getSealCertificatLogName(SealCertificatProperties sealCertificatProperties) {
        if (sealCertificatProperties == null) {
            return "inconnu";
        }
        if (StringUtils.hasText(sealCertificatProperties.getSealCertificatName())) {
            return sealCertificatProperties.getSealCertificatName();
        }
        if (StringUtils.hasText(sealCertificatProperties.getSealCertificatTitle())) {
            return sealCertificatProperties.getSealCertificatTitle();
        }
        if (StringUtils.hasText(sealCertificatProperties.getSealCertificatDriver())) {
            return sealCertificatProperties.getSealCertificatDriver();
        }
        if (StringUtils.hasText(sealCertificatProperties.getSealCertificatFile())) {
            return sealCertificatProperties.getSealCertificatFile();
        }
        return "inconnu";
    }

    private void invalidateSealCaches() {
        dssPrivateKeyEntriesCache.invalidate("keys");
        sealCertificatPropertiesCache.invalidate("keys");
    }

    public CertificateToken getOpenSCKey() throws DSSException {
        try {
            return DSSUtils.loadCertificate(openSCSignatureToken.getKey().getCertificate().getEncoded());
        } catch (Exception e) {
            logger.error(e.getMessage());
        }
        return null;
    }

    public String getOpenSCVersion() {
        if(openSCSignatureToken != null) {
            return openSCSignatureToken.getOpenSCVersion();
        }
        return null;
    }

    @PostConstruct
    public synchronized List<DSSPrivateKeyEntry> getSealCertificats() {
        List<AppliVersion> appliVersions = new ArrayList<>();
        appliVersionRepository.findAll().forEach(appliVersions::add);
        if(appliVersions.isEmpty()) {
            AppliVersion appliVersion = new AppliVersion("0.1");
            appliVersions.add(appliVersion);
        }
        if(appliVersions.get(0).isStopCheckSealCertificat()) {
            logger.error("no seal certificat found or configuration error");
            logger.error("La vérification du certificat cachet est bloquée, probablement pour cause de mauvais mot de passe.\n" +
                    "Après contrôle de votre installation/configuration, lancer cette requête pour débloqué la vérification : 'UPDATE appli_version set stop_check_seal_certificat = false;'");
            return new ArrayList<>();
        }
        List<DSSPrivateKeyEntry> cachedPrivateKeyEntries = dssPrivateKeyEntriesCache.getIfPresent("keys");
        if(cachedPrivateKeyEntries != null) return cachedPrivateKeyEntries;
        List<SealCertificatProperties> cachedSealCertificatProperties = sealCertificatPropertiesCache.getIfPresent("keys");
        if(cachedSealCertificatProperties != null && cachedSealCertificatProperties.isEmpty()) {
            List<DSSPrivateKeyEntry> emptyPrivateKeyEntries = new ArrayList<>();
            dssPrivateKeyEntriesCache.put("keys", emptyPrivateKeyEntries);
            return emptyPrivateKeyEntries;
        }
        List<DSSPrivateKeyEntry> dssPrivateKeyEntries = new ArrayList<>();
        for(SealCertificatProperties sealCertificatProperties : globalProperties.getSealCertificatProperties().values()) {
            try {
                if (sealCertificatProperties.getSealCertificatType() != null &&
                        ((sealCertificatProperties.getSealCertificatType().equals(SealCertificatProperties.TokenType.PKCS11) && StringUtils.hasText(sealCertificatProperties.getSealCertificatDriver()))
                                ||
                                (sealCertificatProperties.getSealCertificatType().equals(SealCertificatProperties.TokenType.PKCS12) && StringUtils.hasText(sealCertificatProperties.getSealCertificatFile())))
                ) {
                    dssPrivateKeyEntries.add(probePkcsPrivateKeyEntry(sealCertificatProperties));
                } else if (sealCertificatProperties.getSealCertificatType() != null && sealCertificatProperties.getSealCertificatType().equals(SealCertificatProperties.TokenType.OPENSC)) {
                    dssPrivateKeyEntries.add(openSCSignatureToken.getKeys().get(0));
                }
            } catch (Exception e) {
                logger.debug("no seal certificat found or configuration error : " + e.getMessage(), e);
                Throwable cause = e;
                while (cause != null) {
                    String pkcs11Error = cause.getMessage();
                    if (pkcs11Error != null && pkcs11Error.contains("PIN")) {
                        logger.error("seal certificat PIN error");
                        appliVersions.get(0).setStopCheckSealCertificat(true);
                        appliVersionRepository.save(appliVersions.get(0));
                        mailService.sendAdminError("email.admin.sealPin.subject", "email.admin.sealPin.body");
                        break;
                    }
                    cause = cause.getCause();
                }
            }
        }
        if(!dssPrivateKeyEntries.isEmpty()) {
            if(!isCertificatWasPresent) {
                if(!firstStart) {
                    mailService.sendAdminError("email.admin.sealUp.subject", "email.admin.sealUp.body", globalProperties.getRootUrl());
                } else {
                    firstStart = false;
                }
            }
            isCertificatWasPresent = true;
        } else if(isCertificatWasPresent) {
            String message = "certificat was present but not found on " + globalProperties.getRootUrl();
            mailService.sendAdminError("email.admin.sealDown.subject", "email.admin.sealDown.body", globalProperties.getRootUrl());
            isCertificatWasPresent = false;
            logger.error(message);
        }
        dssPrivateKeyEntriesCache.put("keys", dssPrivateKeyEntries);
        if(dssPrivateKeyEntries.isEmpty()) {
            sealCertificatPropertiesCache.put("keys", new ArrayList<>());
        }
        return dssPrivateKeyEntries;
    }

    public boolean checkCertificatProblem(Set<String> roles) {
        if(!roles.contains("ROLE_ADMIN")) return false;
        if(globalProperties.getSealCertificatProperties() == null || globalProperties.getSealCertificatProperties().isEmpty()) return false;
        boolean certificatProblem = false;
        List<SealCertificatProperties> cachedSealCertificatProperties = sealCertificatPropertiesCache.getIfPresent("keys");
        if(!isCertificatWasPresent && cachedSealCertificatProperties != null && cachedSealCertificatProperties.isEmpty()) {
            return true;
        }
        List<DSSPrivateKeyEntry> dssPrivateKeyEntries = getSealCertificats();
        if(isCertificatWasPresent && dssPrivateKeyEntries.isEmpty()) {
            certificatProblem = true;
        }
        Date lastDate = new Date(System.currentTimeMillis() + TimeUnit.DAYS.toMillis(globalProperties.getNbDaysBeforeCertifWarning()));
        for(Certificat certificat : getAllCertificats()) {
            if(certificat.getExpireDate().before(lastDate)) {
                certificatProblem = true;
                break;
            }
        }
        for(eu.europa.esig.dss.token.DSSPrivateKeyEntry dssPrivateKeyEntry : dssPrivateKeyEntries) {
            if(dssPrivateKeyEntry.getCertificate().getNotAfter().before(lastDate)) {
                certificatProblem = true;
                break;
            }
        }
        return certificatProblem;
    }

    public synchronized List<SealCertificatProperties> getCheckedSealCertificates() {
        List<SealCertificatProperties> cachedSealCertificatProperties = sealCertificatPropertiesCache.getIfPresent("keys");
        if(cachedSealCertificatProperties != null) return cachedSealCertificatProperties;
        List<DSSPrivateKeyEntry> cachedPrivateKeyEntries = dssPrivateKeyEntriesCache.getIfPresent("keys");
        if(cachedPrivateKeyEntries != null && cachedPrivateKeyEntries.isEmpty()) {
            List<SealCertificatProperties> emptySealCertificatProperties = new ArrayList<>();
            sealCertificatPropertiesCache.put("keys", emptySealCertificatProperties);
            return emptySealCertificatProperties;
        }
        List<SealCertificatProperties> sealCertificatPropertieses = new ArrayList<>();
        for(Map.Entry<String, SealCertificatProperties> sealCertificatProperties : globalProperties.getSealCertificatProperties().entrySet()) {
            try {
                sealCertificatProperties.getValue().sealCertificatName = sealCertificatProperties.getKey();
                DSSPrivateKeyEntry dssPrivateKeyEntry = null;
                if (sealCertificatProperties.getValue().getSealCertificatType() != null &&
                        ((sealCertificatProperties.getValue().getSealCertificatType().equals(SealCertificatProperties.TokenType.PKCS11) && StringUtils.hasText(sealCertificatProperties.getValue().getSealCertificatDriver()))
                                ||
                                (sealCertificatProperties.getValue().getSealCertificatType().equals(SealCertificatProperties.TokenType.PKCS12) && StringUtils.hasText(sealCertificatProperties.getValue().getSealCertificatFile())))
                ) {
                    dssPrivateKeyEntry = probePkcsPrivateKeyEntry(sealCertificatProperties.getValue());
                } else if (sealCertificatProperties.getValue().getSealCertificatType() != null && sealCertificatProperties.getValue().getSealCertificatType().equals(SealCertificatProperties.TokenType.OPENSC)) {
                    List<DSSPrivateKeyEntry> keys = openSCSignatureToken.getKeys();
                    if(keys != null && !keys.isEmpty()) {
                        dssPrivateKeyEntry = keys.get(0);
                    }
                }
                if(dssPrivateKeyEntry == null) continue;
                sealCertificatProperties.getValue().dssPrivateKeyEntry = dssPrivateKeyEntry;
                sealCertificatProperties.getValue().setEidasLevel(null);
                try {
                    CertificateQualification qualification = evaluateCertificateQualification(dssPrivateKeyEntry.getCertificate());
                    sealCertificatProperties.getValue().eIDasValidity = isQualifiedCertificateQualification(qualification);
                    sealCertificatProperties.getValue().setEidasLevel(getEidasLevel(qualification));
                } catch (Exception e) {
                    sealCertificatProperties.getValue().eIDasValidity = false;
                    logger.warn("Impossible de contrôler la qualification eIDAS du certificat cachet {}", sealCertificatProperties.getKey(), e);
                }
                sealCertificatPropertieses.add(sealCertificatProperties.getValue());
            } catch (Exception e) {
                logger.debug(e.getMessage());
            }
        }
        sealCertificatPropertieses = sealCertificatPropertieses.stream().sorted(Comparator.comparing(SealCertificatProperties::getSealCertificatName)).toList();
        sealCertificatPropertiesCache.put("keys", sealCertificatPropertieses);
        if(sealCertificatPropertieses.isEmpty()) {
            dssPrivateKeyEntriesCache.put("keys", new ArrayList<>());
        }
        return sealCertificatPropertieses;
    }

    public SignLevel getCertificateSignLevel(CertificateToken certificateToken) {
        String certificateId = certificateToken.getDSSId().asXmlId();
        SignLevel cachedLevel = certificateSignLevels.getIfPresent(certificateId);
        if(cachedLevel != null) return cachedLevel;
        SignLevel level = SignLevel.advanced;
        try {
            CertificateValidator validator = CertificateValidator.fromCertificate(certificateToken);
            validator.setCertificateVerifier(certificateVerifier);
            SimpleCertificateReport report = validator.validate().getSimpleReport();
            // Qualification is independent of expiry; availability follows the signing configuration.
            CertificateQualification qualification;
            if (certificateToken.getNotAfter().before(new Date())) {
                qualification = report.getQualificationAtCertificateIssuance();
            } else {
                qualification = report.getQualificationAtValidationTime();
            }
            if(isQualifiedCertificateQualification(qualification)) level = SignLevel.qualified;
        } catch (Exception e) {
            logger.warn("Unable to determine qualification for certificate {}", certificateId, e);
        }
        certificateSignLevels.put(certificateId, level);
        return level;
    }

    public SignLevel getGroupCertificateEidasLevel(Certificat certificat) {
        try (Pkcs12SignatureToken pkcs12SignatureToken = userKeystoreService.getPkcs12Token(
                certificat.getKeystore().getInputStream(), decryptPassword(certificat))) {
            return getEidasLevel(evaluateCertificateQualification(userKeystoreService.getCertificateToken(pkcs12SignatureToken)));
        } catch (Exception e) {
            logger.warn("Unable to determine display qualification for certificate {}", certificat.getId(), e);
            return null;
        }
    }

    @Transactional(readOnly = true)
    public DSSPrivateKeyEntry getGroupCertificateEntry(Long id) throws EsupSignatureKeystoreException {
        Certificat certificat = getById(id);
        try (Pkcs12SignatureToken pkcs12SignatureToken = userKeystoreService.getPkcs12Token(
                certificat.getKeystore().getInputStream(), decryptPassword(certificat))) {
            return pkcs12SignatureToken.getKeys().get(0);
        }
    }

    public SimpleCertificateReport getCertificateReport(CertificateToken certificateToken) {
        CertificateValidator certificateValidator = CertificateValidator.fromCertificate(certificateToken);
        certificateValidator.setCertificateVerifier(certificateVerifier);
        return certificateValidator.validate().getSimpleReport();
    }

    public SignLevel getGroupCertificateSignLevel(Certificat certificat) {
        Long keystoreId = certificat.getKeystore().getId();
        if (keystoreId != null) {
            SignLevel cachedLevel = groupCertificateSignLevels.getIfPresent(keystoreId);
            if (cachedLevel != null) {
                return cachedLevel;
            }
        }
        try (Pkcs12SignatureToken token = userKeystoreService.getPkcs12Token(
                certificat.getKeystore().getInputStream(), decryptPassword(certificat))) {
            SignLevel level = getCertificateSignLevel(userKeystoreService.getCertificateToken(token));
            if (keystoreId != null) {
                groupCertificateSignLevels.put(keystoreId, level);
            }
            return level;
        } catch (Exception e) {
            logger.warn("Unable to determine qualification for group certificate {}", certificat.getId(), e);
            return SignLevel.advanced;
        }
    }

    @Transactional(readOnly = true)
    public Certificat getSigningGroupCertificate(String userEppn, SignLevel minimum) {
        List<Certificat> certificates = getAvailableGroupCertificates(userEppn);
        return certificates.stream().filter(certificate -> getGroupCertificateSignLevel(certificate).getValue() >= minimum.getValue())
                .findFirst().orElseGet(() -> certificates.get(0));
    }

    public boolean isQualifiedCertificate(CertificateToken certificateToken, boolean useSealCache) {
        if(useSealCache) {
            List<SealCertificatProperties> cachedSealCertificates = sealCertificatPropertiesCache.getIfPresent("keys");
            if(cachedSealCertificates != null) {
                Optional<SealCertificatProperties> cachedSealCertificate = cachedSealCertificates.stream()
                        .filter(sc -> sc.dssPrivateKeyEntry != null)
                        .filter(sc -> Arrays.equals(sc.dssPrivateKeyEntry.getCertificate().getEncoded(), certificateToken.getEncoded()))
                        .findFirst();
                if(cachedSealCertificate.isPresent()) {
                    return cachedSealCertificate.get().eIDasValidity;
                }
            }
        }
        return evaluateQualifiedCertificate(certificateToken);
    }

    private boolean evaluateQualifiedCertificate(CertificateToken certificateToken) {
        return isQualifiedCertificateQualification(evaluateCertificateQualification(certificateToken));
    }

    private CertificateQualification evaluateCertificateQualification(CertificateToken certificateToken) {
        SimpleCertificateReport simpleReport = getCertificateReport(certificateToken);
        CertificateQualification qualification;
        if (Boolean.TRUE.equals(signProperties.getSignWithExpiredCertificate())
                && certificateToken.getNotAfter().before(new Date())) {
            qualification = simpleReport.getQualificationAtCertificateIssuance();
        } else {
            qualification = simpleReport.getQualificationAtValidationTime();
        }
        return qualification;
    }

    static SignLevel getEidasLevel(CertificateQualification qualification) {
        if (qualification == null || qualification == CertificateQualification.NA) {
            return null;
        }
        if (isQualifiedCertificateQualification(qualification)) {
            return SignLevel.qualified;
        }
        return SignLevel.advanced;
    }

    static boolean isQualifiedCertificateQualification(CertificateQualification qualification) {
        return qualification != null
                && qualification.isQc()
                && qualification.isQscd()
                && (qualification.isForEsig() || qualification.isForEseal());
    }

    @Override
    public Health health() {
        if(globalProperties.getSealCertificatProperties().isEmpty()) return Health.up().build();
        if(isCertificatWasPresent) {
            return Health.up().withDetail("seal certificat", "UP").build();
        } else {
            return Health.down().withDetail("seal certificat", "DOWN").build();
        }
    }

    public List<SealCertificatProperties> getAuthorizedSealCertificatProperties(String userEppn) {
        return getAuthorizedSealCertificatProperties(userEppn, false);
    }

    public List<SealCertificatProperties> getAuthorizedSealCertificatProperties(String userEppn, boolean isAlreadyCertSign) {
        User user = userService.getByEppn(userEppn);
        return globalProperties.getSealCertificatProperties().values().stream()
                .filter(sc -> isSealCertificatDirectlyAuthorized(user, sc, isAlreadyCertSign))
                .sorted(Comparator.comparing(SealCertificatProperties::getSealCertificatName))
                .toList();
    }

    public boolean isSealCertificatAvailable() {
        return !getCheckedSealCertificates().isEmpty();
    }

    public boolean isSealCertificatAvailable(String sealCertificatName) {
        if (!hasConfiguredSealCertificat(sealCertificatName)) {
            return false;
        }
        return isSealCertificatAvailable(sealCertificatName, getCheckedSealCertificates());
    }

    public List<SealCertificatProperties> getAvailableAuthorizedSealCertificatProperties(String userEppn) {
        return getAvailableAuthorizedSealCertificatProperties(userEppn, false);
    }

    public List<SealCertificatProperties> getAvailableAuthorizedSealCertificatProperties(String userEppn, boolean isAlreadyCertSign) {
        List<SealCertificatProperties> authorizedSealCertificatProperties = getAuthorizedSealCertificatProperties(userEppn, isAlreadyCertSign);
        if (authorizedSealCertificatProperties.isEmpty()) {
            return authorizedSealCertificatProperties;
        }
        List<SealCertificatProperties> availableSealCertificatProperties = getCheckedSealCertificates();
        return authorizedSealCertificatProperties.stream()
                .filter(sc -> isSealCertificatAvailable(sc.getSealCertificatName(), availableSealCertificatProperties))
                .toList();
    }

    public boolean isSealCertificatAuthorized(String userEppn, String sealCertificatName, boolean isAlreadyCertSign) {
        if (!StringUtils.hasText(sealCertificatName)) {
            return false;
        }
        List<SealCertificatProperties> authorizedSealCertificatProperties = getAuthorizedSealCertificatProperties(userEppn, isAlreadyCertSign);
        if (authorizedSealCertificatProperties.stream()
                .anyMatch(sc -> Objects.equals(sc.getSealCertificatName(), sealCertificatName))) {
            return true;
        }
        SealCertificatProperties requestedSealCertificatProperties = globalProperties.getSealCertificatProperties().get(sealCertificatName);
        return requestedSealCertificatProperties != null
                && authorizedSealCertificatProperties.stream()
                .anyMatch(sc -> Objects.equals(sc.getSealCertificatName(), requestedSealCertificatProperties.getSealSpareOf()));
    }

    private boolean isSealCertificatDirectlyAuthorized(User user, SealCertificatProperties sealCertificatProperties, boolean isAlreadyCertSign) {
        if (sealCertificatProperties.containsRole(user.getRoles().stream().toList())) {
            return true;
        }
        if (!isAlreadyCertSign) {
            return false;
        }
        if (UserType.external.equals(user.getUserType())) {
            return Boolean.TRUE.equals(sealCertificatProperties.getSealForExternals());
        }
        return Boolean.TRUE.equals(globalProperties.getSealAuthorizedForSignedFiles());
    }

    private boolean isSealCertificatAvailable(String sealCertificatName, List<SealCertificatProperties> availableSealCertificatProperties) {
        return availableSealCertificatProperties.stream()
                .filter(sc -> sc.dssPrivateKeyEntry == null
                        || isCertificateExpirationAllowed(sc.dssPrivateKeyEntry.getCertificate().getNotAfter()))
                .anyMatch(sc ->
                Objects.equals(sc.getSealCertificatName(), sealCertificatName)
                        || Objects.equals(sc.getSealSpareOf(), sealCertificatName));
    }

    public void clearSealCertificatsCache() {
        invalidateSealCaches();
    }
}
