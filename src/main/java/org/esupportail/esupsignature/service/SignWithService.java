package org.esupportail.esupsignature.service;

import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.config.certificat.SealCertificatProperties;
import org.esupportail.esupsignature.entity.*;
import org.esupportail.esupsignature.entity.enums.SignLevel;
import org.esupportail.esupsignature.entity.enums.SignWith;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.EnumMap;
import java.util.Comparator;
import java.util.Date;
import java.util.EnumSet;
import java.util.Set;

@Service
public class SignWithService {

    private final UserService userService;
    private final CertificatService certificatService;
    private final GlobalProperties globalProperties;

    public SignWithService(UserService userService, CertificatService certificatService, GlobalProperties globalProperties) {
        this.userService = userService;
        this.certificatService = certificatService;
        this.globalProperties = globalProperties;
    }

    @Transactional(readOnly = true)
    public Map<SignWith, List<SignLevel>> getSignWithLevels(String userEppn, List<SignWith> signWiths,
                                                         List<SealCertificatProperties> seals) {
        Map<SignWith, List<SignLevel>> levels = new EnumMap<>(SignWith.class);
        for(SignWith signWith : signWiths) {
            List<SignLevel> availableLevels;
            if(signWith == SignWith.sealCert) {
                availableLevels = seals.stream().map(seal -> seal.eIDasValidity ? SignLevel.qualified
                        : (seal.dssPrivateKeyEntry == null ? SignLevel.advanced
                        : certificatService.getCertificateSignLevel(seal.dssPrivateKeyEntry.getCertificate()))).toList();
            } else if(signWith == SignWith.groupCert) {
                availableLevels = certificatService.getAvailableGroupCertificates(userEppn).stream()
                        .map(certificatService::getGroupCertificateSignLevel).toList();
            } else if(signWith == SignWith.nexuCert || signWith == SignWith.userCert) {
                availableLevels = List.of(SignLevel.advanced, SignLevel.qualified);
            } else {
                availableLevels = List.of(signWith == SignWith.imageStamp ? SignLevel.simple : SignLevel.advanced);
            }
            levels.put(signWith, availableLevels.stream().distinct().sorted(Comparator.comparingInt(SignLevel::getValue)).toList());
        }
        return levels;
    }

    @Transactional(readOnly = true)
    public Set<SignWith> getExpiredSignWiths(String userEppn, List<SignWith> signWiths,
                                           List<SealCertificatProperties> seals) {
        Set<SignWith> expiredSignWiths = EnumSet.noneOf(SignWith.class);
        Date now = new Date();
        if(signWiths.contains(SignWith.sealCert) && seals.stream().anyMatch(seal ->
                seal.dssPrivateKeyEntry != null && seal.dssPrivateKeyEntry.getCertificate().getNotAfter().before(now))) {
            expiredSignWiths.add(SignWith.sealCert);
        }
        if(signWiths.contains(SignWith.groupCert) && certificatService.getAvailableGroupCertificates(userEppn).stream()
                .anyMatch(certificate -> certificate.getExpireDate() != null && certificate.getExpireDate().before(now))) {
            expiredSignWiths.add(SignWith.groupCert);
        }
        return expiredSignWiths;
    }

    @Transactional
    public List<SignWith> getAuthorizedSignWiths(String userEppn, SignRequest signRequest, boolean isAlreadyCertSign) {
        List<SignWith> signWiths = getAuthorizedSignWiths(userEppn, isAlreadyCertSign);
        List<SealCertificatProperties> authorizedSealCertificates = certificatService.getAvailableAuthorizedSealCertificatProperties(userEppn, isAlreadyCertSign);
        if(signRequest.getCurrentSignType() != null) {
            signWiths.removeIf(signWith -> signWith.getValue() < signRequest.getCurrentSignType().getValue());
        }
        if(isFormInProgress(signRequest)) {
            signWiths.removeIf(signWith -> signWith.getValue() > 2);
        }
        if(signRequest.getOriginalDocuments().size() > 1 || (!signRequest.getOriginalDocuments().isEmpty() && !signRequest.getOriginalDocuments().get(0).isPdf())) {
            signWiths.remove(SignWith.imageStamp);
        }
        if(signRequest.getParentSignBook().getLiveWorkflow().getCurrentStep() != null) {
            LiveWorkflowStep currentLiveWorkflowStep = signRequest.getParentSignBook().getLiveWorkflow().getCurrentStep();
            signWiths.removeIf(signWith -> signWith.isCertificate()
                    ? currentLiveWorkflowStep.getMaxSignLevel().getValue() < SignLevel.advanced.getValue()
                    : signWith.getValue() > currentLiveWorkflowStep.getMaxSignLevel().getValue()
                        || signWith.getValue() < currentLiveWorkflowStep.getMinSignLevel().getValue());
            if(currentLiveWorkflowStep.getMinSignLevel().equals(SignLevel.qualified)
                    && authorizedSealCertificates.stream().noneMatch(v -> v.eIDasValidity
                            || (v.dssPrivateKeyEntry != null && certificatService.getCertificateSignLevel(v.dssPrivateKeyEntry.getCertificate()) == SignLevel.qualified))) {
                signWiths.remove(SignWith.sealCert);
            }
        }
        if(authorizedSealCertificates.isEmpty()) {
            signWiths.remove(SignWith.sealCert);
        }
        return signWiths;
    }

    public boolean isFormInProgress(SignRequest signRequest) {
        if(signRequest.getData() == null || signRequest.getData().getForm() == null) {
            return false;
        }
        LiveWorkflow liveWorkflow = signRequest.getParentSignBook().getLiveWorkflow();
        Workflow workflow = liveWorkflow.getWorkflow();
        if(workflow == null) {
            return false;
        }
        int stepNumber = liveWorkflow.getCurrentStepNumber();
        List<WorkflowStep> workflowSteps = workflow.getWorkflowSteps().stream()
                .filter(ws -> workflow.getWorkflowSteps().indexOf(ws) > stepNumber - 1).toList();
        return !workflowSteps.isEmpty() && signRequest.getData().getForm().getFields().stream()
                .anyMatch(f -> new HashSet<>(f.getWorkflowSteps()).containsAll(workflowSteps));
    }

    public List<SignWith> getAuthorizedSignWiths(String userEppn, boolean isAlreadyCertSign) {
        User user = userService.getByEppn(userEppn);
        List<SignWith> signWiths = new ArrayList<>(List.of(SignWith.values()));
        if(isAlreadyCertSign) signWiths.remove(SignWith.imageStamp);
        if(globalProperties.getDisableCertStorage() || user.getKeystore() == null) {
            signWiths.remove(SignWith.userCert);
        }
        signWiths.remove(SignWith.sealCert);
        if(!certificatService.getAvailableAuthorizedSealCertificatProperties(userEppn, isAlreadyCertSign).isEmpty()) {
            signWiths.add(SignWith.sealCert);
        }
        if(certificatService.getAvailableGroupCertificates(user.getEppn()).isEmpty()) {
            signWiths.remove(SignWith.groupCert);
        }
        if(globalProperties.getOpenXPKIServerUrl() == null) {
            signWiths.remove(SignWith.openPkiCert);
        }
        List<SignWith> toRemoveSignWiths = new ArrayList<>();
        for (SignWith signWith : signWiths) {
            if(!globalProperties.getAuthorizedSignTypes().contains(signWith)) {
                toRemoveSignWiths.add(signWith);
            }
        }
        signWiths.removeAll(toRemoveSignWiths);
        signWiths.remove(SignWith.autoCert);
        return signWiths;
    }

}
