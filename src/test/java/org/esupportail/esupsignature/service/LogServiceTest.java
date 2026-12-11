package org.esupportail.esupsignature.service;

import jakarta.servlet.http.HttpServletRequest;
import org.esupportail.esupsignature.entity.Log;
import org.esupportail.esupsignature.entity.SignRequest;
import org.esupportail.esupsignature.entity.enums.SignLevel;
import org.esupportail.esupsignature.entity.enums.SignRequestStatus;
import org.esupportail.esupsignature.repository.LogRepository;
import org.esupportail.esupsignature.repository.SignBookRepository;
import org.esupportail.esupsignature.repository.SignRequestRepository;
import org.esupportail.esupsignature.dto.audit.BusinessLogEventDto;
import org.esupportail.esupsignature.dto.audit.SignatureEvidenceDto;
import org.esupportail.esupsignature.entity.enums.BusinessActionType;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Date;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.ArgumentMatchers.any;

class LogServiceTest {

    @Test
    void intermediateStepAndDefinitiveCompletionHaveDistinctStatusLabels() {
        Log log = new Log();
        assertThat(log.getHistoryStatusMessageKey()).isNull();
        log.setFinalStatus(SignRequestStatus.completed.name());
        log.setEventType(BusinessActionType.STEP_COMPLETED.name());
        assertThat(log.getHistoryStatusMessageKey()).isEqualTo("businessactiontype.STEP_COMPLETED");
        log.setEventType(BusinessActionType.REQUEST_COMPLETED.name());
        assertThat(log.getHistoryStatusMessageKey()).isEqualTo("signbook.status.completed");
    }

    @Test
    void newStepEventRemainsIdentifiableForALegacyRequest() {
        SignRequestService service = mock(SignRequestService.class, org.mockito.Mockito.CALLS_REAL_METHODS);
        LogService logService = mock(LogService.class);
        org.springframework.test.util.ReflectionTestUtils.setField(service, "logService", logService);
        SignRequest request = new SignRequest();
        request.setParentSignBook(new org.esupportail.esupsignature.entity.SignBook());
        org.mockito.Mockito.doReturn(request).when(service).getById(42L);
        Log log = new Log();
        log.setFinalStatus(SignRequestStatus.completed.name());
        when(logService.create(42L, null, null, SignRequestStatus.completed, "Step completed", null,
                "SUCCESS", null, null, null, 1, "user", "actor")).thenReturn(log);

        service.updateStatus(42L, SignRequestStatus.completed, BusinessActionType.STEP_COMPLETED,
                "Step completed", null, "SUCCESS", null, null, null, 1, "user", "actor");

        assertThat(log.getEventType()).isEqualTo(BusinessActionType.STEP_COMPLETED.name());
        assertThat(log.getHistoryStatusMessageKey()).isEqualTo("businessactiontype.STEP_COMPLETED");
    }

    @Test
    void requestHistoryIsChronologicalAndExcludesBooksWithTheSameNumericId() {
        LogRepository repository = mock(LogRepository.class);
        Log first = new Log();
        first.setLogDate(new Date(1000));
        first.setScopeType("SIGN_REQUEST");
        first.setAction("signRequest : Signature");
        Log second = new Log();
        second.setLogDate(new Date(2000));
        second.setScopeType("SIGN_REQUEST");
        Log book = new Log();
        book.setScopeType("SIGN_BOOK");
        Log legacyBook = new Log();
        legacyBook.setAction("signBookLight : Terminé");
        when(repository.findBySignRequestId(42L)).thenReturn(List.of(second, book, first, legacyBook));
        when(repository.findBySignRequestToken("token")).thenReturn(List.of(second, first));
        LogService service = new LogService(repository, mock(UserService.class),
                mock(SignRequestRepository.class), mock(SignBookRepository.class), mock(HttpServletRequest.class));

        assertThat(service.getFullBySignRequest(42L)).containsExactly(first, second);
        assertThat(service.getFullByToken("token")).containsExactly(first, second);
    }

    @Test
    void proofRecordingAndSignatureApplicationHaveDifferentDisplayLabels() {
        Log proof = new Log();
        proof.setEventType("SIGNATURE_APPLIED");
        proof.setAction("signRequest : Preuve de signature");
        Log application = new Log();
        application.setEventType("SIGNATURE_APPLIED");
        application.setAction("signRequest : Signature");

        assertThat(proof.getActionMessageKey()).isEqualTo("signRequestDetails.history.signatureProof");
        assertThat(application.getActionMessageKey()).isEqualTo(application.getEventTypeMessageKey());
        assertThat(proof.getActionMessageKey()).isNotEqualTo(application.getActionMessageKey());
    }

    @Test
    void legacyAdapterKeepsLegacyRowsUnstructured() {
        LogRepository repository = mock(LogRepository.class);
        SignRequestRepository signRequestRepository = mock(SignRequestRepository.class);
        SignRequest request = new SignRequest();
        request.setToken("legacy-token");
        request.setStatus(SignRequestStatus.pending);
        when(signRequestRepository.findById(42L)).thenReturn(Optional.of(request));
        when(repository.save(any(Log.class))).thenAnswer(invocation -> invocation.getArgument(0));

        LogService service = new LogService(repository, mock(UserService.class),
                signRequestRepository, mock(SignBookRepository.class), mock(HttpServletRequest.class));

        Log log = service.create(42L, "subject", "workflow", SignRequestStatus.pending,
                "Libellé historique libre", null, "SUCCESS", null, null, null, null,
                "user@example.org", "user@example.org");

        assertThat(log.getEventType()).isNull();
        assertThat(log.getEventId()).isNull();
        assertThat(log.getAction()).isEqualTo("signRequest : Libellé historique libre");
    }

    @Test
    void legacyAdapterClassifiesKnownActionForStructuredRequest() {
        LogRepository repository = mock(LogRepository.class);
        SignRequestRepository signRequestRepository = mock(SignRequestRepository.class);
        SignRequest request = new SignRequest();
        request.setBusinessLogVersion(SignRequest.CURRENT_BUSINESS_LOG_VERSION);
        request.setToken("structured-token");
        request.setStatus(SignRequestStatus.draft);
        when(signRequestRepository.findById(42L)).thenReturn(Optional.of(request));
        when(repository.save(any(Log.class))).thenAnswer(invocation -> invocation.getArgument(0));

        LogService service = new LogService(repository, mock(UserService.class),
                signRequestRepository, mock(SignBookRepository.class), mock(HttpServletRequest.class));

        Log log = service.create(42L, "subject", "workflow", SignRequestStatus.pending,
                "Envoyé pour signature", null, "SUCCESS", null, null, null, null,
                "user@example.org", "user@example.org");

        assertThat(log.getEventType()).isEqualTo("REQUEST_SENT");
        assertThat(log.getEventId()).isNotBlank();
        assertThat(request.getStatus()).isEqualTo(SignRequestStatus.pending);
    }

    @Test
    void appendsStructuredEventWithoutLoadingOrChangingDomainState() {
        LogRepository repository = mock(LogRepository.class);
        when(repository.save(any(Log.class))).thenAnswer(invocation -> invocation.getArgument(0));
        LogService service = new LogService(repository, mock(UserService.class),
                mock(SignRequestRepository.class), mock(SignBookRepository.class), mock(HttpServletRequest.class));
        Date occurredAt = new Date(123456789L);
        SignatureEvidenceDto evidence = new SignatureEvidenceDto("S-123", "T-123", "C-123", "TC-123",
                occurredAt, SignLevel.qualified, "QESIG", "TOTAL_PASSED", null,
                "PAdES_BASELINE_LT", "sha3-256");
        evidence.setProofIssuer("https://signature.example.org");
        evidence.setDigestAlgorithm("SHA3-256");
        evidence.setDigestScope("SIGNED_REVISION");
        evidence.setRevisionLength(1234L);
        evidence.setProofVersion(1);

        Log log = service.append(new BusinessLogEventDto("event-1", 2, BusinessActionType.SIGNATURE_APPLIED,
                "SIGN_REQUEST", 42L, "token", "subject", "workflow", occurredAt,
                "actor@example.org", "signer@example.org", "signRequest : Preuve de signature",
                SignRequestStatus.pending, SignRequestStatus.pending, "SUCCESS", "SUCCESS", null,
                3, 100, 200, 4, evidence));

        assertThat(log.getEventId()).isEqualTo("event-1");
        assertThat(log.getOperationId()).isEqualTo("event-1");
        assertThat(log.getEventType()).isEqualTo("SIGNATURE_APPLIED");
        assertThat(log.getSignatureId()).isEqualTo("S-123");
        assertThat(log.getSignLevel()).isEqualTo("qualified");
        assertThat(log.getSignatureQualification()).isEqualTo("QESIG");
        assertThat(log.getPageNumber()).isEqualTo(3);
        assertThat(log.getPosX()).isEqualTo(100);
        assertThat(log.getPosY()).isEqualTo(200);
        assertThat(log.getInitialStatus()).isEqualTo("pending");
        assertThat(log.getFinalStatus()).isEqualTo("pending");
        assertThat(log.getRecordedAt()).isNotNull();
        assertThat(log.getProofIssuer()).isEqualTo("https://signature.example.org");
        assertThat(log.getDigestAlgorithm()).isEqualTo("SHA3-256");
        assertThat(log.getDigestScope()).isEqualTo("SIGNED_REVISION");
        assertThat(log.getRevisionLength()).isEqualTo(1234L);
        assertThat(log.getProofVersion()).isEqualTo(1);
        verify(repository).save(log);
    }

    @Test
    void anonymizesActorAndRepresentedUser() {
        LogRepository repository = mock(LogRepository.class);
        Log actorLog = new Log();
        actorLog.setEppn("user@example.org");
        actorLog.setEppnFor("another@example.org");
        Log representedUserLog = new Log();
        representedUserLog.setEppn("another@example.org");
        representedUserLog.setEppnFor("user@example.org");
        when(repository.findByEppnOrEppnFor("user@example.org", "user@example.org"))
                .thenReturn(List.of(actorLog, representedUserLog));

        LogService service = new LogService(repository, mock(UserService.class),
                mock(SignRequestRepository.class), mock(SignBookRepository.class), mock(HttpServletRequest.class));

        service.anonymize("user@example.org");

        assertThat(actorLog.getEppn()).isEqualTo("anonymous");
        assertThat(actorLog.getEppnFor()).isEqualTo("another@example.org");
        assertThat(representedUserLog.getEppn()).isEqualTo("another@example.org");
        assertThat(representedUserLog.getEppnFor()).isEqualTo("anonymous");
        verify(repository).findByEppnOrEppnFor("user@example.org", "user@example.org");
    }
}
