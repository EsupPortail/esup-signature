package org.esupportail.esupsignature.web;

import org.esupportail.esupsignature.dto.validation.SimpleSignatureProof;
import org.esupportail.esupsignature.entity.Log;
import org.esupportail.esupsignature.entity.User;
import org.esupportail.esupsignature.entity.enums.BusinessActionType;
import org.esupportail.esupsignature.service.LogService;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Optional;
import java.util.concurrent.TimeUnit;

@RestController
@RequestMapping("/public/api/simple-signatures")
public class SimpleSignatureProofApiController {

    private final LogService logService;

    public SimpleSignatureProofApiController(LogService logService) {
        this.logService = logService;
    }

    @GetMapping("/{proofId}")
    public ResponseEntity<SimpleSignatureProof> getProof(@PathVariable String proofId) {
        Optional<Log> log = logService.getByEventId(proofId)
                .filter(this::isSimpleSignatureProof);
        if (log.isEmpty()) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok()
                .cacheControl(CacheControl.maxAge(5, TimeUnit.MINUTES).cachePublic())
                .body(toProof(log.get()));
    }

    private boolean isSimpleSignatureProof(Log log) {
        return BusinessActionType.SIGNATURE_APPLIED.name().equals(log.getEventType())
                && log.getProofVersion() != null
                && log.getDocumentDigest() != null;
    }

    private SimpleSignatureProof toProof(Log log) {
        SimpleSignatureProof proof = new SimpleSignatureProof();
        proof.setProofVersion(log.getProofVersion());
        proof.setProofId(log.getEventId());
        proof.setIssuer(log.getProofIssuer());
        proof.setDigestAlgorithm(log.getDigestAlgorithm());
        proof.setDigestScope(log.getDigestScope());
        proof.setRevisionLength(log.getRevisionLength());
        proof.setDocumentDigest(log.getDocumentDigest());
        proof.setCreatedAt(log.getOccurredAt());
        User signer = log.getUserFor() != null ? log.getUserFor() : log.getUser();
        if (signer != null) {
            String firstname = signer.getFirstname() != null ? signer.getFirstname().strip() : "";
            String name = signer.getName() != null ? signer.getName().strip() : "";
            String fullName = (firstname + " " + name).strip();
            proof.setSigner(!fullName.isEmpty() ? fullName : signer.getEppn());
            proof.setEmail(signer.getEmail());
        }
        return proof;
    }
}
