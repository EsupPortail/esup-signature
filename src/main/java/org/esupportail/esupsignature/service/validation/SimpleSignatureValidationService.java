package org.esupportail.esupsignature.service.validation;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.dto.validation.SimpleSignatureIdentity;
import org.esupportail.esupsignature.dto.validation.SimpleSignatureProof;
import org.esupportail.esupsignature.dto.validation.SimpleSignatureValidationResult;
import org.esupportail.esupsignature.dto.validation.SimpleSignatureValidationStatus;
import org.esupportail.esupsignature.service.security.TrustedDomainService;
import org.esupportail.esupsignature.service.utils.file.FileService;
import org.esupportail.esupsignature.service.utils.pdf.PdfService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.io.ByteArrayInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.net.URI;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

@Service
public class SimpleSignatureValidationService {

    private static final Logger logger = LoggerFactory.getLogger(SimpleSignatureValidationService.class);
    private static final String SUPPORTED_ALGORITHM = "SHA3-256";
    private static final String SUPPORTED_SCOPE = "SIGNED_REVISION";

    private static final int MAX_ATTEMPTS = 3;
    private static final int MAX_RESPONSE_BYTES = 65536;

    private final PdfService pdfService;
    private final FileService fileService;
    private final TrustedDomainService trustedDomainService;
    private final ObjectMapper objectMapper;
    private final GlobalProperties globalProperties;
    private final RestClient restClient;

    public SimpleSignatureValidationService(PdfService pdfService, FileService fileService,
                                            TrustedDomainService trustedDomainService, ObjectMapper objectMapper,
                                            GlobalProperties globalProperties,
                                            @Qualifier("simpleSignatureValidationRestClient") RestClient restClient) {
        this.pdfService = pdfService;
        this.fileService = fileService;
        this.trustedDomainService = trustedDomainService;
        this.objectMapper = objectMapper;
        this.globalProperties = globalProperties;
        this.restClient = restClient;
    }

    public List<SimpleSignatureValidationResult> validate(byte[] pdfBytes) throws IOException {
        Map<String, SimpleSignatureProof> proofsById = new LinkedHashMap<>();
        for (SimpleSignatureProof proof : pdfService.readSimpleSignatureProofs(pdfBytes)) {
            proofsById.put(proof.getProofId(), proof);
        }
        if (proofsById.isEmpty()) {
            logger.debug("Le contrôle des signatures simples ne dispose d'aucune preuve embarquée");
        } else {
            logger.debug("Contrôle de {} preuve(s) de signature simple", proofsById.size());
        }
        List<SimpleSignatureValidationResult> results = new ArrayList<>();
        for (SimpleSignatureProof proof : proofsById.values()) {
            results.add(validateProof(pdfBytes, proof));
        }
        return results;
    }

    private SimpleSignatureValidationResult validateProof(byte[] pdfBytes, SimpleSignatureProof proof) throws IOException {
        SimpleSignatureValidationResult result = new SimpleSignatureValidationResult();
        result.setProof(proof);
        if (!isSupported(proof)) {
            result.setStatus(SimpleSignatureValidationStatus.UNSUPPORTED);
            return result;
        }
        long revisionLength = proof.getRevisionLength();
        if (revisionLength <= 0 || revisionLength > pdfBytes.length || revisionLength > Integer.MAX_VALUE) {
            result.setStatus(SimpleSignatureValidationStatus.HISTORY_UNAVAILABLE);
            return result;
        }
        if (!hasRevisionBoundary(pdfBytes, (int) revisionLength)) {
            result.setStatus(SimpleSignatureValidationStatus.HISTORY_UNAVAILABLE);
            return result;
        }
        byte[] signedRevision = Arrays.copyOf(pdfBytes, (int) revisionLength);
        boolean tokenPresent = pdfService.containsSimpleSignatureToken(signedRevision, proof.getProofId());
        result.setSignatureTokenPresent(tokenPresent);
        if (!tokenPresent) {
            result.setStatus(SimpleSignatureValidationStatus.HISTORY_UNAVAILABLE);
            return result;
        }
        String calculatedDigest = fileService.getFileChecksum(new ByteArrayInputStream(signedRevision));
        result.setCalculatedDigest(calculatedDigest);
        if (!calculatedDigest.equalsIgnoreCase(proof.getDocumentDigest())) {
            result.setStatus(SimpleSignatureValidationStatus.ALTERED);
            return result;
        }
        VerificationResult verificationResult = verifyIssuer(proof);
        if (VerificationResult.VERIFIED.equals(verificationResult)) {
            SimpleSignatureIdentity identity = pdfService.readSimpleSignatureIdentity(
                    signedRevision, proof.getProofId());
            result.setSigner(identity != null && StringUtils.hasText(identity.getSigner())
                    ? identity.getSigner() : proof.getSigner());
            result.setEmail(identity != null && StringUtils.hasText(identity.getEmail())
                    ? identity.getEmail() : proof.getEmail());
            result.setStatus(SimpleSignatureValidationStatus.VERIFIED);
        } else if (VerificationResult.REJECTED.equals(verificationResult)) {
            result.setStatus(SimpleSignatureValidationStatus.UNKNOWN_PROOF);
        } else {
            result.setStatus(SimpleSignatureValidationStatus.EMBEDDED_ONLY);
        }
        return result;
    }

    private boolean hasRevisionBoundary(byte[] pdfBytes, int revisionLength) {
        int index = revisionLength - 1;
        while (index >= 0 && isPdfWhitespace(pdfBytes[index])) {
            index--;
        }
        byte[] endMarker = "%%EOF".getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        int markerStart = index - endMarker.length + 1;
        if (markerStart < 0) {
            return false;
        }
        for (int markerIndex = 0; markerIndex < endMarker.length; markerIndex++) {
            if (pdfBytes[markerStart + markerIndex] != endMarker[markerIndex]) {
                return false;
            }
        }
        return true;
    }

    private boolean isPdfWhitespace(byte value) {
        return value == 0 || value == 9 || value == 10 || value == 12 || value == 13 || value == 32;
    }

    private boolean isSupported(SimpleSignatureProof proof) {
        return proof.getProofVersion() != null && proof.getProofVersion() == 1
                && StringUtils.hasText(proof.getProofId())
                && StringUtils.hasText(proof.getIssuer())
                && SUPPORTED_ALGORITHM.equalsIgnoreCase(proof.getDigestAlgorithm())
                && SUPPORTED_SCOPE.equals(proof.getDigestScope())
                && proof.getRevisionLength() != null
                && StringUtils.hasText(proof.getDocumentDigest());
    }

    VerificationResult verifyIssuer(SimpleSignatureProof embeddedProof) {
        URI issuer = parseIssuer(embeddedProof.getIssuer());
        if (issuer == null || !trustedDomainService.isTrustedIssuer(issuer)
                || (!trustedDomainService.isSecureIssuer(issuer) && !isCurrentInstance(issuer))) {
            return VerificationResult.UNTRUSTED;
        }
        if (!isUuid(embeddedProof.getProofId())) {
            return VerificationResult.REJECTED;
        }
        URI endpoint = verificationUri(issuer.toString(), embeddedProof.getProofId());
        if (endpoint == null) return VerificationResult.UNTRUSTED;
        long startedAt = System.nanoTime();
        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            try {
                VerificationResult result = restClient.get().uri(endpoint).accept(MediaType.APPLICATION_JSON)
                        .exchange((request, response) -> {
                            int statusCode = response.getStatusCode().value();
                            logger.debug("Réponse pour la preuve {} auprès de {} : statut={}",
                                    embeddedProof.getProofId(), issuer, statusCode);
                            if (statusCode >= 500) {
                                return VerificationResult.UNAVAILABLE;
                            }
                            if (statusCode < 200 || statusCode >= 300) {
                                return VerificationResult.REJECTED;
                            }
                            byte[] body = response.getBody().readNBytes(MAX_RESPONSE_BYTES + 1);
                            if (body.length > MAX_RESPONSE_BYTES) {
                                return VerificationResult.REJECTED;
                            }
                            SimpleSignatureProof remoteProof;
                            try {
                                remoteProof = objectMapper.readValue(body, SimpleSignatureProof.class);
                            } catch (IOException exception) {
                                throw new RestClientException("Réponse JSON illisible", exception);
                            }
                            if (!matches(embeddedProof, remoteProof)) {
                                return VerificationResult.REJECTED;
                            }
                            embeddedProof.setSigner(remoteProof.getSigner());
                            embeddedProof.setEmail(remoteProof.getEmail());
                            return VerificationResult.VERIFIED;
                        });
                logger.debug("Fin du contrôle de la preuve {} auprès de {} : résultat={}, tentative={}, durée={} ms",
                        embeddedProof.getProofId(), issuer, result, attempt,
                        Duration.ofNanos(System.nanoTime() - startedAt).toMillis());
                if (result == VerificationResult.UNAVAILABLE) {
                    logger.warn("Issuer indisponible pour la preuve {} auprès de {}", embeddedProof.getProofId(), issuer);
                }
                return result;
            } catch (RestClientException exception) {
                if (exception instanceof ResourceAccessException && isTransientNetworkFailure(exception)
                        && !Thread.currentThread().isInterrupted() && attempt < MAX_ATTEMPTS) {
                    logger.debug("Nouvelle tentative de contrôle de la preuve {} auprès de {} après l'échec {}/{}",
                            embeddedProof.getProofId(), issuer, attempt, MAX_ATTEMPTS, exception);
                    continue;
                }
                logger.warn("Impossible de contrôler la preuve {} auprès de {} après {} tentative(s), durée={} ms",
                        embeddedProof.getProofId(), issuer, attempt,
                        Duration.ofNanos(System.nanoTime() - startedAt).toMillis(), exception);
                return VerificationResult.UNAVAILABLE;
            }
        }
        return VerificationResult.UNAVAILABLE;
    }

    private boolean isTransientNetworkFailure(Throwable exception) {
        Throwable cause = exception;
        boolean transientFailure = false;
        while (cause != null) {
            if (cause instanceof SocketTimeoutException || cause instanceof InterruptedException) {
                return false;
            }
            if (cause instanceof EOFException || cause instanceof SocketException
                    || (cause instanceof IOException && "closed".equals(cause.getMessage()))) {
                transientFailure = true;
            }
            cause = cause.getCause();
        }
        return transientFailure;
    }

    /** Endpoint used by the verifier; derived only from the recorded issuer and a valid proof UUID. */
    public static URI verificationUri(String issuer, String proofId) {
        if (issuer == null || proofId == null) return null;
        try {
            if (!UUID.fromString(proofId).toString().equalsIgnoreCase(proofId)) return null;
            URI origin = URI.create(issuer.strip().replaceAll("/+$", ""));
            if (origin.getHost() == null || (!"https".equalsIgnoreCase(origin.getScheme())
                    && !"http".equalsIgnoreCase(origin.getScheme())) || origin.getRawQuery() != null
                    || origin.getRawFragment() != null || origin.getUserInfo() != null) return null;
            return URI.create(origin + "/public/api/simple-signatures/" + proofId);
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }

    private boolean matches(SimpleSignatureProof embeddedProof, SimpleSignatureProof remoteProof) {
        return remoteProof != null
                && Objects.equals(embeddedProof.getProofVersion(), remoteProof.getProofVersion())
                && Objects.equals(embeddedProof.getProofId(), remoteProof.getProofId())
                && sameIssuer(embeddedProof.getIssuer(), remoteProof.getIssuer())
                && equalsIgnoreCase(embeddedProof.getDigestAlgorithm(), remoteProof.getDigestAlgorithm())
                && Objects.equals(embeddedProof.getDigestScope(), remoteProof.getDigestScope())
                && Objects.equals(embeddedProof.getRevisionLength(), remoteProof.getRevisionLength())
                && equalsIgnoreCase(embeddedProof.getDocumentDigest(), remoteProof.getDocumentDigest());
    }

    private URI parseIssuer(String value) {
        if (!StringUtils.hasText(value)) {
            return null;
        }
        try {
            URI issuer = URI.create(removeTrailingSlash(value.strip()));
            if (!issuer.isAbsolute() || issuer.getHost() == null) {
                return null;
            }
            return issuer;
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private boolean isUuid(String value) {
        try {
            return value != null && UUID.fromString(value).toString().equalsIgnoreCase(value);
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private boolean sameIssuer(String first, String second) {
        return removeTrailingSlash(first).equalsIgnoreCase(removeTrailingSlash(second));
    }

    private boolean isCurrentInstance(URI issuer) {
        return globalProperties != null && StringUtils.hasText(globalProperties.getRootUrl())
                && sameIssuer(issuer.toString(), globalProperties.getRootUrl());
    }

    private boolean equalsIgnoreCase(String first, String second) {
        return first != null && second != null && first.equalsIgnoreCase(second);
    }

    private String removeTrailingSlash(String value) {
        if (value == null) {
            return "";
        }
        return value.replaceAll("/+$", "");
    }

    enum VerificationResult {
        VERIFIED,
        UNTRUSTED,
        UNAVAILABLE,
        REJECTED
    }
}
