package org.esupportail.esupsignature.web;

import org.esupportail.esupsignature.dto.validation.SimpleSignatureProof;
import org.esupportail.esupsignature.entity.Log;
import org.esupportail.esupsignature.entity.User;
import org.esupportail.esupsignature.entity.enums.BusinessActionType;
import org.esupportail.esupsignature.service.LogService;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;

import java.util.Date;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SimpleSignatureProofApiControllerTest {

    @Test
    void returnsTheAttestedDigestForAProofId() {
        String proofId = "3c11605c-49eb-4f02-974d-f88fd60fd3d8";
        Log log = new Log();
        log.setEventId(proofId);
        log.setEventType(BusinessActionType.SIGNATURE_APPLIED.name());
        log.setProofIssuer("https://signature.example.org");
        log.setProofVersion(1);
        log.setDigestAlgorithm("SHA3-256");
        log.setDigestScope("SIGNED_REVISION");
        log.setRevisionLength(4567L);
        log.setDocumentDigest("digest");
        log.setOccurredAt(new Date(123456789L));
        User signer = new User();
        signer.setFirstname("Alice");
        signer.setName("Martin");
        signer.setEmail("alice@example.org");
        log.setUserFor(signer);
        LogService logService = mock(LogService.class);
        when(logService.getByEventId(proofId)).thenReturn(Optional.of(log));
        SimpleSignatureProofApiController controller = new SimpleSignatureProofApiController(logService);

        ResponseEntity<SimpleSignatureProof> response = controller.getProof(proofId);

        assertThat(response.getStatusCode().value()).isEqualTo(200);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().getProofId()).isEqualTo(proofId);
        assertThat(response.getBody().getDocumentDigest()).isEqualTo("digest");
        assertThat(response.getBody().getRevisionLength()).isEqualTo(4567L);
        assertThat(response.getBody().getSigner()).isEqualTo("Alice Martin");
        assertThat(response.getBody().getEmail()).isEqualTo("alice@example.org");
    }

    @Test
    void doesNotExposeAnUnknownProof() {
        LogService logService = mock(LogService.class);
        when(logService.getByEventId("unknown")).thenReturn(Optional.empty());
        SimpleSignatureProofApiController controller = new SimpleSignatureProofApiController(logService);

        ResponseEntity<SimpleSignatureProof> response = controller.getProof("unknown");

        assertThat(response.getStatusCode().value()).isEqualTo(404);
    }
}
