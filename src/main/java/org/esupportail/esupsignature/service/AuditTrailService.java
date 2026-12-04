package org.esupportail.esupsignature.service;

import eu.europa.esig.dss.diagnostic.DiagnosticData;
import eu.europa.esig.dss.validation.reports.Reports;
import org.esupportail.esupsignature.service.validation.DssSignatureValidationService;
import org.esupportail.esupsignature.dto.audit.BusinessLogEventDto;
import org.esupportail.esupsignature.dto.audit.ReferenceSignatureDto;
import org.esupportail.esupsignature.dto.validation.SimpleSignatureProof;
import org.esupportail.esupsignature.dto.audit.SignatureEvidenceDto;
import org.esupportail.esupsignature.dto.mapper.SignatureEvidenceMapper;
import org.esupportail.esupsignature.entity.*;
import org.esupportail.esupsignature.entity.enums.ActionType;
import org.esupportail.esupsignature.entity.enums.BusinessActionType;
import org.esupportail.esupsignature.repository.AuditStepRepository;
import org.esupportail.esupsignature.repository.AuditTrailRepository;
import org.esupportail.esupsignature.repository.UserRepository;
import org.esupportail.esupsignature.service.utils.file.FileService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.io.InputStream;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class AuditTrailService {

    private static final Logger logger = LoggerFactory.getLogger(AuditTrailService.class);

    private final AuditTrailRepository auditTrailRepository;

    private final AuditStepRepository auditStepRepository;

    private final UserService userService;

    private final FileService fileService;

    private final LogService logService;

    private final DssSignatureValidationService validationService;

    private final UserRepository userRepository;

    public AuditTrailService(AuditTrailRepository auditTrailRepository, AuditStepRepository auditStepRepository, UserService userService, FileService fileService, LogService logService, DssSignatureValidationService validationService, UserRepository userRepository) {
        this.auditTrailRepository = auditTrailRepository;
        this.auditStepRepository = auditStepRepository;
        this.userService = userService;
        this.fileService = fileService;
        this.logService = logService;
        this.validationService = validationService;
        this.userRepository = userRepository;
    }

    public AuditTrail create(String token) {
        return create(token, null);
    }

    public AuditTrail create(String token, Integer evidenceVersion) {
        AuditTrail auditTrail = new AuditTrail();
        auditTrail.setToken(token);
        auditTrail.setEvidenceVersion(evidenceVersion);
        auditTrailRepository.save(auditTrail);
        return auditTrail;
    }

    public void  closeAuditTrail(String token, Document document, InputStream inputStream) throws IOException {
        AuditTrail auditTrail = auditTrailRepository.findByToken(token);
        if(auditTrail == null) {
            logger.warn("unable to close audit trail, no audit trail for token {}", token);
            return;
        }
        auditTrail.setDocumentCheckSum(fileService.getFileChecksum(inputStream));
        auditTrail.setDocumentName(document.getFileName());
        auditTrail.setDocumentType(document.getContentType());
        auditTrail.setDocumentSize(document.getSize());
        auditTrail.setDocumentId(document.getId().toString());
    }

    @Transactional
    public void addAuditStep(String token, String userEppn, String signId, String timeStampId, String certificat, String timeStampCertificat, Date timeStampDate, Boolean allScrolled, Integer page, Integer posX, Integer posY) {
        AuditTrail auditTrail = auditTrailRepository.findByToken(token);
        if(auditTrail == null) auditTrail = create(token);
        AuditStep auditStep = createAuditStep(userEppn, signId, timeStampId, certificat, timeStampCertificat, timeStampDate, allScrolled, page, posX, posY);
        auditTrail.getAuditSteps().add(auditStep);
    }

    public AuditStep createAuditStep(String userEppn, String signId, String timeStampId, String certificat, String timeStampCertificat, Date timeStampDate, Boolean allScrolled, Integer page, Integer posX, Integer posY) {
        User user = userService.getByEppn(userEppn);
        AuditStep auditStep = new AuditStep();
        auditStep.setName(user.getName());
        auditStep.setFirstname(user.getFirstname());
        auditStep.setEmail(user.getEmail());
        auditStep.setPage(page);
        auditStep.setPosX(posX);
        auditStep.setPosY(posY);
        auditStep.setLogin(user.getEppn());
        auditStep.setSignId(signId);
        auditStep.setTimeStampId(timeStampId);
        auditStep.setSignCertificat(certificat);
        auditStep.setTimeStampCertificat(timeStampCertificat);
        auditStep.setTimeStampDate(timeStampDate);
        auditStep.setAllScrolled(allScrolled);
        Map<String, String> authenticationDetails = new HashMap<>();
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if(authentication != null) {
            authenticationDetails.put("name", authentication.getName());
            authenticationDetails.put("type", authentication.getClass().getName());
            authenticationDetails.put("registration", authentication.getClass().getSimpleName());
            if(authentication instanceof OAuth2AuthenticationToken oAuth2AuthenticationToken) {
                authenticationDetails.put("registration", oAuth2AuthenticationToken.getAuthorizedClientRegistrationId());
            }
        }
        auditStep.setAuthenticationDetails(authenticationDetails);
        auditStepRepository.save(auditStep);
        return auditStep;
    }

    @Transactional
    public AuditTrail getAuditTrailFromCheksum(String checkSum) {
        return initializeAuditTrail(auditTrailRepository.findByDocumentCheckSum(checkSum));
    }

    @Transactional(readOnly = true)
    public List<ReferenceSignatureDto> getReferenceSignatures(String token) {
        AuditTrail auditTrail = auditTrailRepository.findByToken(token);
        List<ReferenceSignatureDto> signatures = new ArrayList<>();
        if (auditTrail != null && auditTrail.getAuditSteps() != null) {
            for (AuditStep step : auditTrail.getAuditSteps()) {
                ReferenceSignatureDto signature = new ReferenceSignatureDto();
                signature.setName(step.getName());
                signature.setFirstname(step.getFirstname());
                signature.setEmail(step.getEmail());
                signature.setDate(step.getTimeStampDate());
                signatures.add(signature);
            }
        }
        return signatures;
    }

    @Transactional
    public AuditTrail getAuditTrailByToken(String token) {
        return initializeAuditTrail(auditTrailRepository.findByToken(token));
    }

    @Transactional
    public AuditTrail getAuditTrailByDocumentId(String id) {
        return initializeAuditTrail(auditTrailRepository.findByDocumentId(id));
    }

    private AuditTrail initializeAuditTrail(AuditTrail auditTrail) {
        if (auditTrail == null) {
            return null;
        }
        auditTrail.getAuditSteps().forEach(auditStep -> {
            auditStep.getId();
            if (auditStep.getAuthenticationDetails() != null) {
                auditStep.getAuthenticationDetails().size();
            }
            if (auditStep.getSignRequestParams() != null) {
                auditStep.getSignRequestParams().getId();
            }
        });
        return auditTrail;
    }


    @Transactional(readOnly = true)
    public List<org.esupportail.esupsignature.dto.projection.jpa.UserProjectionDto> checkUserResponseRefused(SignRequest signRequest) {
        if (signRequest == null || signRequest.getRecipientHasSigned() == null || signRequest.getRecipientHasSigned().isEmpty()) {
            return List.of();
        }

        List<Long> userIds = signRequest.getRecipientHasSigned().entrySet().stream()
                .filter(entry -> entry.getValue() != null && ActionType.refused.equals(entry.getValue().getActionType()))
                .map(Map.Entry::getKey)
                .map(Recipient::getUser)
                .filter(Objects::nonNull)
                .map(User::getId) // safe on Hibernate proxies
                .filter(Objects::nonNull)
                .distinct()
                .collect(Collectors.toList());

        if (userIds.isEmpty()) {
            return List.of();
        }

        return userRepository.findUsersDtoByIdIn(userIds);
    }

    public void createSignAuditStep(SignRequest signRequest, String userEppn, Document signedDocument, boolean isViewed) {
        createSignAuditStep(signRequest, userEppn, signedDocument, isViewed, Set.of());
    }

    @Transactional
    public void createSignAuditStep(SignRequest signRequest, String userEppn, Document signedDocument,
                                    boolean isViewed, Set<String> previousSignatureIds) {
        AuditTrail auditTrail = auditTrailRepository.findByToken(signRequest.getToken());
        if (auditTrail == null) {
            auditTrail = create(signRequest.getToken(), signRequest.getBusinessLogVersion());
            signRequest.setAuditTrail(auditTrail);
        }
        if (auditTrail.isLegacy()) {
            createLegacySignAuditStep(signRequest, userEppn, signedDocument, isViewed);
            return;
        }
        Reports reports = validationService.validate(signedDocument.getInputStream(), null);
        try {
            String digest = fileService.getFileChecksum(signedDocument.getInputStream());
            SignatureEvidenceDto evidence = SignatureEvidenceMapper.fromReports(reports, previousSignatureIds, digest);
            recordSignatureEvidence(signRequest, userEppn, isViewed, evidence);
        } catch (IOException e) {
            throw new IllegalStateException("Unable to compute signed document digest", e);
        }
    }

    @Transactional
    public void createSimpleSignAuditStep(SignRequest signRequest, String userEppn, Date date, boolean isViewed,
                                          Integer page, Integer posX, Integer posY) {
        AuditTrail auditTrail = auditTrailRepository.findByToken(signRequest.getToken());
        if (auditTrail == null) {
            auditTrail = create(signRequest.getToken(), signRequest.getBusinessLogVersion());
            signRequest.setAuditTrail(auditTrail);
        }
        if (auditTrail.isLegacy()) {
            addAuditStep(signRequest.getToken(), userEppn, "Signature simple", "Pas de timestamp", "", "",
                    date, isViewed, page, posX, posY);
            return;
        }
        recordSignatureEvidence(signRequest, userEppn, isViewed,
                SignatureEvidenceMapper.simple(date, null), page, posX, posY);
    }

    @Transactional
    public void createSimpleSignAuditStep(SignRequest signRequest, String userEppn, Date date, boolean isViewed,
                                          Integer page, Integer posX, Integer posY,
                                          SimpleSignatureProof proof) {
        AuditTrail auditTrail = auditTrailRepository.findByToken(signRequest.getToken());
        if (auditTrail == null) {
            auditTrail = create(signRequest.getToken(), signRequest.getBusinessLogVersion());
            signRequest.setAuditTrail(auditTrail);
        }
        SignatureEvidenceDto evidence = SignatureEvidenceMapper.simple(date, proof.getDocumentDigest());
        evidence.setProofIssuer(proof.getIssuer());
        evidence.setDigestAlgorithm(proof.getDigestAlgorithm());
        evidence.setDigestScope(proof.getDigestScope());
        evidence.setRevisionLength(proof.getRevisionLength());
        evidence.setProofVersion(proof.getProofVersion());
        recordSignatureEvidence(signRequest, userEppn, isViewed, evidence, page, posX, posY,
                proof.getProofId());
    }

    private void recordSignatureEvidence(SignRequest signRequest, String userEppn, boolean isViewed,
                                         SignatureEvidenceDto evidence) {
        SignRequestParams params = currentSignRequestParams(signRequest);
        recordSignatureEvidence(signRequest, userEppn, isViewed, evidence,
                params != null ? params.getSignPageNumber() : 0,
                params != null ? params.getxPos() : 0,
                params != null ? params.getyPos() : 0);
    }

    private void recordSignatureEvidence(SignRequest signRequest, String userEppn, boolean isViewed,
                                         SignatureEvidenceDto evidence, Integer page, Integer posX, Integer posY) {
        recordSignatureEvidence(signRequest, userEppn, isViewed, evidence, page, posX, posY,
                UUID.randomUUID().toString());
    }

    private void recordSignatureEvidence(SignRequest signRequest, String userEppn, boolean isViewed,
                                         SignatureEvidenceDto evidence, Integer page, Integer posX, Integer posY,
                                         String eventId) {
        AuditStep auditStep = createAuditStep(userEppn, evidence.getSignatureId(), evidence.getTimestampId(),
                evidence.getCertificateId(), evidence.getTimestampCertificateId(), evidence.getSignatureDate(),
                isViewed, page, posX, posY);
        auditStep.setEventId(eventId);
        auditStep.setEventVersion(SignRequest.CURRENT_BUSINESS_LOG_VERSION);
        auditStep.setEventType(BusinessActionType.SIGNATURE_APPLIED.name());
        auditStep.setSignLevel(evidence.getSignLevel() != null ? evidence.getSignLevel().name() : null);
        auditStep.setSignatureQualification(evidence.getQualification());
        auditStep.setValidationIndication(evidence.getIndication());
        auditStep.setValidationSubIndication(evidence.getSubIndication());
        auditStep.setSignatureFormat(evidence.getSignatureFormat());
        auditStep.setDocumentDigest(evidence.getDocumentDigest());
        auditStep.setProofIssuer(evidence.getProofIssuer());
        auditStep.setDigestAlgorithm(evidence.getDigestAlgorithm());
        auditStep.setDigestScope(evidence.getDigestScope());
        auditStep.setRevisionLength(evidence.getRevisionLength());
        auditStep.setProofVersion(evidence.getProofVersion());
        AuditTrail auditTrail = auditTrailRepository.findByToken(signRequest.getToken());
        auditTrail.getAuditSteps().add(auditStep);

        SignBook signBook = signRequest.getParentSignBook();
        Date occurredAt = evidence.getSignatureDate() != null ? evidence.getSignatureDate() : new Date();
        logService.append(new BusinessLogEventDto(eventId, SignRequest.CURRENT_BUSINESS_LOG_VERSION,
                BusinessActionType.SIGNATURE_APPLIED, "SIGN_REQUEST", signRequest.getId(), signRequest.getToken(),
                signBook.getSubject(), signBook.getWorkflowName(), occurredAt, userEppn, userEppn,
                "signRequest : Preuve de signature", signRequest.getStatus(), signRequest.getStatus(),
                "SUCCESS", "SUCCESS", null, page, posX, posY,
                signBook.getLiveWorkflow() != null ? signBook.getLiveWorkflow().getCurrentStepNumber() : null,
                evidence));
    }

    private SignRequestParams currentSignRequestParams(SignRequest signRequest) {
        if (signRequest.getParentSignBook().getLiveWorkflow() == null
                || signRequest.getParentSignBook().getLiveWorkflow().getCurrentStep() == null
                || signRequest.getParentSignBook().getLiveWorkflow().getCurrentStep().getSignRequestParams().isEmpty()) {
            return null;
        }
        return signRequest.getParentSignBook().getLiveWorkflow().getCurrentStep().getSignRequestParams().get(0);
    }

    private void createLegacySignAuditStep(SignRequest signRequest, String userEppn, Document signedDocument, boolean isViewed) {
        DiagnosticData diagnosticData;
        Reports reports;
        reports = validationService.validate(signedDocument.getInputStream(), null);
        diagnosticData = reports.getDiagnosticData();
        String signId = new ArrayList<>(diagnosticData.getAllSignatures()).get(diagnosticData.getAllSignatures().size() - 1).getId();
        String timestampId = "no timestamp found";
        String certificat = new ArrayList<>(diagnosticData.getAllSignatures()).get(diagnosticData.getAllSignatures().size() - 1).getSigningCertificate().getId();
        String timestamp = "no timestamp found";
        if(!diagnosticData.getTimestampList().isEmpty()) {
            timestampId = diagnosticData.getTimestampList().get(0).getId();
            timestamp = diagnosticData.getTimestampList().get(0).getSigningCertificate().getId();
        }
        if (!signRequest.getParentSignBook().getLiveWorkflow().getCurrentStep().getSignRequestParams().isEmpty()) {
            SignRequestParams signRequestParams = signRequest.getParentSignBook().getLiveWorkflow().getCurrentStep().getSignRequestParams().get(0);
            addAuditStep(signRequest.getToken(), userEppn, signId, timestampId, certificat, timestamp, reports.getSimpleReport().getBestSignatureTime(reports.getSimpleReport().getFirstSignatureId()), isViewed, signRequestParams.getSignPageNumber(), signRequestParams.getxPos(), signRequestParams.getyPos());
        } else {
            addAuditStep(signRequest.getToken(), userEppn, signId, timestampId, certificat, timestamp, reports.getSimpleReport().getBestSignatureTime(reports.getSimpleReport().getFirstSignatureId()), isViewed, 0, 0, 0);
        }
    }

}
