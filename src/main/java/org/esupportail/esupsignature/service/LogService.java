package org.esupportail.esupsignature.service;

import org.esupportail.esupsignature.dto.projection.jpa.StepSignLevelProjection;
import jakarta.servlet.http.HttpServletRequest;
import org.esupportail.esupsignature.dto.audit.BusinessLogEventDto;
import org.esupportail.esupsignature.dto.audit.SignatureEvidenceDto;
import org.esupportail.esupsignature.dto.mapper.LegacyBusinessActionMapper;
import org.esupportail.esupsignature.dto.projection.jpa.AdminLogProjectionDto;
import org.esupportail.esupsignature.entity.Log;
import org.esupportail.esupsignature.entity.SignBook;
import org.esupportail.esupsignature.entity.SignRequest;
import org.esupportail.esupsignature.entity.User;
import org.esupportail.esupsignature.entity.enums.BusinessActionType;
import org.esupportail.esupsignature.entity.enums.SignRequestStatus;
import org.esupportail.esupsignature.repository.LogRepository;
import org.esupportail.esupsignature.repository.SignBookRepository;
import org.esupportail.esupsignature.repository.SignRequestRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.esupportail.esupsignature.service.utils.database.LikePatternUtils;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

@Service
public class LogService {

    private static final Logger logger = LoggerFactory.getLogger(LogService.class);

    private final LogRepository logRepository;
    private final UserService userService;
    private final SignRequestRepository signRequestRepository;
    private final SignBookRepository signBookRepository;
    private final HttpServletRequest request;

    public List<StepSignLevelProjection> getStepSignLevels(List<Long> signBookIds) {
        if (signBookIds.isEmpty()) {
            return List.of();
        }
        return logRepository.findStepSignLevels(signBookIds);
    }

    public LogService(LogRepository logRepository, UserService userService, SignRequestRepository signRequestRepository, SignBookRepository signBookRepository, @Autowired(required = false) HttpServletRequest request) {
        this.logRepository = logRepository;
        this.userService = userService;
        this.signRequestRepository = signRequestRepository;
        this.signBookRepository = signBookRepository;
        this.request = request;
    }

    public List<Log> getRefuseLogs(Long id) {
        List<Log> logs = logRepository.findBySignRequestIdAndFinalStatus(id, SignRequestStatus.refused.name());
        return setUsers(logs);
    }

    public List<Log> getSignLogs(Long id) {
        List<Log> logs = logRepository.findBySignRequestIdAndFinalStatus(id, SignRequestStatus.signed.name());
        return setUsers(logs);
    }

    public Page<Log> getAllLogs(Pageable pageable) {
        Page<Log> logs = logRepository.findAll(pageable);
        return logs;
    }

    public Page<Log> getAdminLogs(LocalDate date, String dateOperator, Long requestId, String subject,
                                  String workflow, String eppn, String eventType, String initialStatus,
                                  String finalStatus, Pageable pageable) {
        Date startDate = null;
        Date endDate = null;
        if (date != null) {
            if ("before".equals(dateOperator)) {
                endDate = Timestamp.valueOf(date.atStartOfDay());
            } else if ("after".equals(dateOperator)) {
                startDate = Timestamp.valueOf(date.plusDays(1).atStartOfDay());
            } else {
                startDate = Timestamp.valueOf(date.atStartOfDay());
                endDate = Timestamp.valueOf(date.plusDays(1).atStartOfDay());
            }
        }
        return logRepository.findAdminLogs(startDate, endDate, requestId, searchPattern(subject),
                searchPattern(workflow), searchPattern(eppn), eventType, initialStatus, finalStatus, pageable);
    }

    private String searchPattern(String text) {
        if (text.isBlank()) {
            return null;
        }
        return LikePatternUtils.containsPattern(text.strip().toLowerCase(Locale.ROOT));
    }

    public List<Log> getByEppn(String eppn) {
        return logRepository.findByEppn(eppn);
    }

    public List<Log> getBySignRequestId(Long id) {
        return logRepository.findBySignRequestId(id);
    }

    private List<Log> setUsers(List<Log> logs) {
        for (Log log :logs) {
            log.setUser(toLogUserSnapshot(log.getEppn()));
            log.setUserFor(toLogUserSnapshot(log.getEppnFor()));
        }
        return logs;
    }

    private User toLogUserSnapshot(String eppn) {
        if (eppn == null) {
            return null;
        }
        User source = userService.getByEppn(eppn);
        if (source == null) {
            return null;
        }
        User snapshot = new User();
        snapshot.setId(source.getId());
        snapshot.setEppn(source.getEppn());
        snapshot.setFirstname(source.getFirstname());
        snapshot.setName(source.getName());
        snapshot.setEmail(source.getEmail());
        return snapshot;
    }

    public List<Log> getBySignRequest(Long id) {
        return logRepository.findBySignRequestId(id);
    }

    @Transactional(readOnly = true)
    public Optional<Log> getByEventId(String eventId) {
        Optional<Log> log = logRepository.findByEventId(eventId);
        log.ifPresent(value -> setUsers(List.of(value)));
        return log;
    }

    @Transactional(readOnly = true)
    public List<AdminLogProjectionDto> getAdminLogsBySignRequest(Long id) {
        return logRepository.findAdminLogsBySignRequestId(id);
    }

    @Transactional
    public List<Log> getFullBySignRequest(Long id) {
        List<Log> logs = logRepository.findBySignRequestId(id).stream()
                .filter(log -> !"SIGN_BOOK".equals(log.getScopeType()))
                .filter(log -> log.getScopeType() != null || log.getAction() == null || !log.getAction().startsWith("signBookLight : "))
                .sorted(Comparator.comparing(Log::getLogDate, Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(Log::getId, Comparator.nullsLast(Comparator.naturalOrder())))
                .toList();
        return setUsers(logs);
    }

    @Transactional
    public List<Log> getFullByToken(String token) {
        List<Log> logs = logRepository.findBySignRequestToken(token);
        setUsers(logs);
        return logs.stream().sorted(Comparator.comparing(Log::getLogDate, Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(Log::getId, Comparator.nullsLast(Comparator.naturalOrder()))).toList();
    }

    @Transactional
    @Deprecated(forRemoval = false)
    public Log create(Long id, String subject, String workflowName, SignRequestStatus signRequestStatus, String action, String comment, String returnCode, Integer pageNumber, Integer posX, Integer posY, Integer stepNumber, String userEppn, String authUserEppn) {
        Optional<SignRequest> signRequest = signRequestRepository.findById(id);
        if (signRequest.isPresent() && signRequest.get().usesStructuredBusinessLog()) {
            SignRequest requestToLog = signRequest.get();
            SignRequestStatus initialStatus = requestToLog.getStatus();
            SignRequestStatus finalStatus;
            if (signRequestStatus != null) {
                finalStatus = signRequestStatus;
                requestToLog.setStatus(signRequestStatus);
            } else {
                finalStatus = initialStatus;
            }
            return append(new BusinessLogEventDto(
                    java.util.UUID.randomUUID().toString(), SignRequest.CURRENT_BUSINESS_LOG_VERSION,
                    LegacyBusinessActionMapper.map(action, finalStatus),
                    "SIGN_REQUEST", id, requestToLog.getToken(), subject, workflowName,
                    new Date(), authUserEppn, userEppn, "signRequest : " + action,
                    initialStatus, finalStatus,
                    "SUCCESS".equals(returnCode) || "SUCCES".equals(returnCode) ? "SUCCESS" : "FAILURE",
                    returnCode, comment, pageNumber, posX, posY, stepNumber, null));
        }
        Log log = new Log();
        log.setSignRequestId(id);
        if(signRequest.isPresent()) {
            action = "signRequest : " + action;
            log.setSignRequestToken(signRequest.get().getToken());
            log.setInitialStatus(signRequest.get().getStatus().name());
            if(signRequestStatus != null) {
                log.setFinalStatus(signRequestStatus.toString());
                signRequest.get().setStatus(signRequestStatus);
            } else {
                log.setFinalStatus(signRequest.get().getStatus().name());
            }
        } else  {
            action = "signBookLight : " + action;
            SignBook signBook = signBookRepository.findById(id).get();
            log.setInitialStatus(signBook.getStatus().name());
        }
        log.setEppn(authUserEppn);
        log.setEppnFor(userEppn);
        log.setSubject(subject);
        log.setWorkflowName(workflowName);
        User user = userService.getByEppn(authUserEppn);
        if(user == null) {
            user = userService.getByEppn(userEppn);
        }
        log.setUser(user);
        setClientIp(log);
        log.setLogDate(new Date());
        log.setAction(action);
        log.setReturnCode(returnCode);
        log.setComment(comment);
        if(pageNumber != null) {
            log.setPageNumber(pageNumber);
            log.setPosX(posX);
            log.setPosY(posY);
        }
        if(stepNumber != null) {
            log.setStepNumber(stepNumber);
        }
        logRepository.save(log);
        return log;
    }

    /**
     * Persists a structured business fact without changing the SignRequest or
     * SignBook. Domain state transitions must happen before this call.
     */
    @Transactional
    public Log append(BusinessLogEventDto event) {
        Log log = new Log();
        Date recordedAt = new Date();
        log.setEventId(event.getEventId());
        log.setOperationId(event.getEventId());
        log.setEventVersion(event.getEventVersion());
        log.setEventType(event.getEventType().name());
        log.setScopeType(event.getScopeType());
        log.setSignRequestId(event.getSignRequestId());
        log.setSignRequestToken(event.getSignRequestToken());
        log.setSubject(event.getSubject());
        log.setWorkflowName(event.getWorkflowName());
        log.setOccurredAt(event.getOccurredAt());
        log.setRecordedAt(recordedAt);
        // Keep the historical date/action/status columns populated for existing
        // repositories, projections, exports and views.
        log.setLogDate(event.getOccurredAt() != null ? event.getOccurredAt() : recordedAt);
        log.setEppn(event.getActorEppn());
        log.setEppnFor(event.getRecipientEppn());
        log.setAction(event.getAction());
        log.setInitialStatus(event.getInitialStatus() != null ? event.getInitialStatus().name() : null);
        log.setFinalStatus(event.getFinalStatus() != null ? event.getFinalStatus().name() : null);
        log.setOutcome(event.getOutcome());
        log.setReturnCode(event.getReturnCode());
        log.setComment(event.getComment());
        log.setPageNumber(event.getPageNumber());
        log.setPosX(event.getPosX());
        log.setPosY(event.getPosY());
        log.setStepNumber(event.getStepNumber());
        applySignatureEvidence(log, event.getSignatureEvidence());
        setClientIp(log);
        return logRepository.save(log);
    }

    private void applySignatureEvidence(Log log, SignatureEvidenceDto evidence) {
        if (evidence == null) {
            return;
        }
        log.setSignatureId(evidence.getSignatureId());
        log.setSignLevel(evidence.getSignLevel() != null ? evidence.getSignLevel().name() : null);
        log.setSignatureQualification(evidence.getQualification());
        log.setValidationIndication(evidence.getIndication());
        log.setValidationSubIndication(evidence.getSubIndication());
        log.setSignatureFormat(evidence.getSignatureFormat());
        log.setCertificateId(evidence.getCertificateId());
        log.setDocumentDigest(evidence.getDocumentDigest());
        log.setProofIssuer(evidence.getProofIssuer());
        log.setDigestAlgorithm(evidence.getDigestAlgorithm());
        log.setDigestScope(evidence.getDigestScope());
        log.setRevisionLength(evidence.getRevisionLength());
        log.setProofVersion(evidence.getProofVersion());
    }

    /** Canonical collection point for a SignRequest business action. */
    @Transactional
    public Log appendSignRequestAction(SignRequest signRequest, BusinessActionType eventType,
                                       SignRequestStatus initialStatus, SignRequestStatus finalStatus,
                                       String action, String comment, String returnCode,
                                       Integer pageNumber, Integer posX, Integer posY, Integer stepNumber,
                                       String userEppn, String authUserEppn) {
        SignBook signBook = signRequest.getParentSignBook();
        return append(new BusinessLogEventDto(java.util.UUID.randomUUID().toString(),
                SignRequest.CURRENT_BUSINESS_LOG_VERSION, eventType, "SIGN_REQUEST",
                signRequest.getId(), signRequest.getToken(), signBook.getSubject(), signBook.getWorkflowName(),
                new Date(), authUserEppn, userEppn, "signRequest : " + action,
                initialStatus, finalStatus, outcome(returnCode), returnCode, comment,
                pageNumber, posX, posY, stepNumber, null));
    }

    @Transactional
    public Log appendSignBookAction(SignBook signBook, BusinessActionType eventType, SignRequestStatus initialStatus,
                                    SignRequestStatus finalStatus, String action, String comment,
                                    String returnCode, String userEppn, String authUserEppn) {
        return append(new BusinessLogEventDto(java.util.UUID.randomUUID().toString(),
                SignRequest.CURRENT_BUSINESS_LOG_VERSION, eventType, "SIGN_BOOK",
                // Retained for compatibility with historical projections of SignBook logs.
                signBook.getId(), null, signBook.getSubject(), signBook.getWorkflowName(), new Date(),
                authUserEppn, userEppn, "signBookLight : " + action, initialStatus, finalStatus,
                outcome(returnCode),
                returnCode, comment, null, null, null, null, null));
    }

    /** Keeps the historical SignBook row shape for books containing only legacy requests. */
    @Transactional
    public Log appendLegacySignBookAction(SignBook signBook, SignRequestStatus initialStatus,
                                          SignRequestStatus finalStatus, String action, String comment,
                                          String returnCode, String userEppn, String authUserEppn) {
        Log log = new Log();
        log.setSignRequestId(signBook.getId());
        log.setSubject(signBook.getSubject());
        log.setWorkflowName(signBook.getWorkflowName());
        log.setInitialStatus(initialStatus != null ? initialStatus.name() : null);
        log.setFinalStatus(finalStatus != null ? finalStatus.name() : null);
        log.setEppn(authUserEppn);
        log.setEppnFor(userEppn);
        log.setAction("signBookLight : " + action);
        log.setComment(comment);
        log.setReturnCode(returnCode);
        log.setLogDate(new Date());
        User user = userService.getByEppn(authUserEppn);
        if (user == null) user = userService.getByEppn(userEppn);
        log.setUser(user);
        setClientIp(log);
        return logRepository.save(log);
    }

    private String outcome(String returnCode) {
        return "SUCCESS".equals(returnCode) || "SUCCES".equals(returnCode) ? "SUCCESS" : "FAILURE";
    }

    public void setClientIp(Log log) {
        if (request != null) {
            try {
                log.setIp(request.getRemoteAddr());
            } catch (IllegalStateException e) {
                logger.debug("unable to get IP (maybe it was launched by scheduler)");
            }
        }
    }

    public void delete(Log log) {
        logRepository.delete(log);
    }

    public String getIp() {
        if(request != null) {
            return request.getRemoteAddr();
        }
        return "?";
    }

    @Transactional
    public void anonymize(String userEppn) {
        List<Log> logs = logRepository.findByEppnOrEppnFor(userEppn, userEppn);
        for(Log log : logs) {
            if (userEppn.equals(log.getEppn())) {
                log.setEppn("anonymous");
            }
            if (userEppn.equals(log.getEppnFor())) {
                log.setEppnFor("anonymous");
            }
        }
    }

}
