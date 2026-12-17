package org.esupportail.esupsignature.dssclient.service;

import com.fasterxml.jackson.databind.JsonNode;
import eu.europa.esig.dss.model.ToBeSigned;
import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.dss.model.AbstractSignatureForm;
import org.esupportail.esupsignature.dss.model.SignatureDocumentForm;
import org.esupportail.esupsignature.dss.model.SignatureMultipleDocumentsForm;
import org.esupportail.esupsignature.dss.model.DssMultipartFile;
import org.esupportail.esupsignature.dssclient.dto.DssClientDocumentDto;
import org.apache.commons.codec.digest.DigestUtils;
import org.springframework.context.MessageSource;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.web.multipart.MultipartFile;
import org.esupportail.esupsignature.dss.model.SignDocumentResponse;
import org.esupportail.esupsignature.dss.model.SignResponse;
import org.esupportail.esupsignature.dssclient.exception.DssClientSignatureException;
import org.esupportail.esupsignature.entity.Document;
import org.esupportail.esupsignature.entity.SignRequest;
import org.esupportail.esupsignature.entity.enums.BusinessActionType;
import org.esupportail.esupsignature.entity.enums.ReportStatus;
import org.esupportail.esupsignature.entity.enums.SignRequestStatus;
import org.esupportail.esupsignature.entity.enums.SignType;
import org.esupportail.esupsignature.exception.EsupSignatureException;
import org.esupportail.esupsignature.exception.EsupSignatureRuntimeException;
import org.esupportail.esupsignature.repository.SignRequestRepository;
import org.esupportail.esupsignature.service.ReportService;
import org.esupportail.esupsignature.service.SignBookService;
import org.esupportail.esupsignature.service.SignRequestService;
import org.esupportail.esupsignature.service.security.PreAuthorizeService;
import org.esupportail.esupsignature.service.utils.StepStatus;
import org.esupportail.esupsignature.service.utils.sign.NexuService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class DssClientSignatureService {

    private static final Logger logger = LoggerFactory.getLogger(DssClientSignatureService.class);
    private static final Duration CLIENT_TIMEOUT = Duration.ofMinutes(5);
	private static final int MAX_BATCH_ITEMS = 100;
	private static final int MAX_DATA_TO_SIGN_BYTES = 64 * 1024;
	private static final int MAX_BATCH_BYTES = 1024 * 1024;

    private final DssClientConnectionRegistry connectionRegistry;
    private final DssClientDeviceService deviceService;
    private final NexuService nexuService;
    private final SignRequestService signRequestService;
    private final SignBookService signBookService;
    private final ReportService reportService;
    private final PreAuthorizeService preAuthorizeService;
    private final SignRequestRepository signRequestRepository;
    private final DssClientErrorMessageResolver errorMessageResolver;
    private final GlobalProperties globalProperties;
    private final MessageSource messageSource;
    private final Map<String, PreparedDocuments> preparedDocumentsByDevice = new ConcurrentHashMap<>();
    private final Set<String> signingDevices = ConcurrentHashMap.newKeySet();

    private final Map<String, SigningAttempt> signingAttemptsByDevice = new ConcurrentHashMap<>();
    private final Map<String, Instant> cancelledPreparations = new ConcurrentHashMap<>();

    public DssClientSignatureService(DssClientConnectionRegistry connectionRegistry, DssClientDeviceService deviceService, NexuService nexuService, SignRequestService signRequestService, SignBookService signBookService, ReportService reportService, PreAuthorizeService preAuthorizeService, SignRequestRepository signRequestRepository, DssClientErrorMessageResolver errorMessageResolver, GlobalProperties globalProperties, MessageSource messageSource) {
        this.connectionRegistry = connectionRegistry;
        this.deviceService = deviceService;
        this.nexuService = nexuService;
        this.signRequestService = signRequestService;
        this.signBookService = signBookService;
        this.reportService = reportService;
        this.preAuthorizeService = preAuthorizeService;
        this.signRequestRepository = signRequestRepository;
        this.errorMessageResolver = errorMessageResolver;
        this.globalProperties = globalProperties;
        this.messageSource = messageSource;
    }

    private void requireCompatible(String deviceId) {
        if (!"COMPATIBLE".equals(connectionRegistry.getProtocolState(deviceId))) {
            throw protocolError("protocol.unsupported");
        }
    }

    private DssClientSignatureException protocolError(String code) {
        return new DssClientSignatureException(code, messageSource.getMessage("dssclient.error." + code,
                null, messageSource.getMessage("dssclient.error.generic", null, Locale.getDefault()), Locale.getDefault()), null);
    }

    public JsonNode localModes(String deviceId) {
        requireCompatible(deviceId);
        JsonNode response = localCommand(deviceId, UUID.randomUUID().toString(), "local_modes_request", "local_modes_response", Duration.ofSeconds(10));
        if (!response.path("inventoryId").isTextual() || response.path("inventoryId").asText().isBlank()
                || !response.path("canAddPkcs12").isBoolean() || !response.path("modes").isArray()
                || response.path("modes").size() > 100) {
            throw protocolError("protocol.invalid");
        }
        Set<String> modeIds = new HashSet<>();
        for (JsonNode mode : response.path("modes")) {
            if (!mode.path("modeId").isTextual() || mode.path("modeId").asText().isBlank()
                    || !modeIds.add(mode.path("modeId").asText()) || !mode.path("displayName").isTextual()
                    || !mode.path("kind").isTextual()
                    || !Set.of("AVAILABLE", "REQUIRES_INTERACTION", "UNAVAILABLE").contains(mode.path("availability").asText())) {
                throw protocolError("protocol.invalid");
            }
        }
        return response;
    }

    public void addPkcs12(String deviceId, String correlationId) {
        requireCompatible(deviceId);
        if (!correlationId.matches("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")) {
            throw protocolError("protocol.invalid");
        }
        if (!signingDevices.add(deviceId)) {
            throw protocolError("client.busy");
        }
        try {
            JsonNode response = localCommand(deviceId, correlationId, "local_pkcs12_add_request", "local_pkcs12_add_response", CLIENT_TIMEOUT);
            if (!response.path("modeId").isTextual() || response.path("modeId").asText().isBlank()) {
                throw protocolError("protocol.invalid");
            }
        } finally {
            signingDevices.remove(deviceId);
        }
    }

    public void manageKeystores(String deviceId, String correlationId) {
        requireCompatible(deviceId);
        if (correlationId == null || !correlationId.matches("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")) {
            throw protocolError("protocol.invalid");
        }
        if (!signingDevices.add(deviceId)) {
            throw protocolError("client.busy");
        }
        try {
            localCommand(deviceId, correlationId, "local_keystores_manage_request", "local_keystores_manage_response", Duration.ofSeconds(10));
        } catch (RuntimeException exception) {
            Exception resolved = errorMessageResolver.resolveServerError(exception);
            if (resolved instanceof DssClientSignatureException signatureException) {
                throw signatureException;
            }
            throw exception;
        } finally {
            signingDevices.remove(deviceId);
        }
    }

    public void cancelPkcs12(String deviceId, String targetCorrelationId) {
        requireCompatible(deviceId);
        if (!targetCorrelationId.matches("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")) {
            throw protocolError("protocol.invalid");
        }
        connectionRegistry.send(deviceId, Map.of("type", "local_pkcs12_add_cancel", "correlationId",
                UUID.randomUUID().toString(), "targetCorrelationId", targetCorrelationId));
    }

    private JsonNode localCommand(String deviceId, String correlationId, String type, String responseType, Duration timeout) {
        JsonNode response = connectionRegistry.sendAndAwait(deviceId, null, correlationId,
                Map.of("type", type, "correlationId", correlationId), timeout);
        assertMessageType(response, responseType);
        return response;
    }

    public void sign(String userEppn, String authUserEppn, List<Long> ids, String deviceId, Long massSignReportId, String preparationId, String inventoryId, String modeId) {
        requireCompatible(deviceId);
        if (inventoryId == null || inventoryId.isBlank() || modeId == null || modeId.isBlank()
                || inventoryId.length() > 1024 || modeId.length() > 1024) {
            throw protocolError("protocol.invalid");
        }
        if (ids == null || ids.isEmpty()) {
            throw new EsupSignatureRuntimeException("Aucun document à signer");
        }
		if (ids.size() > MAX_BATCH_ITEMS) {
			throw new EsupSignatureRuntimeException("Une signature est limitée à " + MAX_BATCH_ITEMS + " documents");
		}
        if (deviceService.findActiveDevice(userEppn, deviceId).isEmpty()) {
            throw new EsupSignatureRuntimeException("Client Esup-DSS-Client non autorisé pour cet utilisateur");
        }
        if (!connectionRegistry.findConnectedDevices(userEppn).contains(deviceId)) {
            throw new EsupSignatureRuntimeException("Esup-DSS-Client non connecté");
        }
        for (Long id : ids) {
            if (!preAuthorizeService.signRequestSign(id, userEppn, authUserEppn)) {
                throw new EsupSignatureRuntimeException("Vous n'avez pas les droits pour signer ce document");
            }
        }
        reportService.checkReportOwner(massSignReportId, authUserEppn);
        if (!signingDevices.add(deviceId)) {
            throw documentError("busy");
        }
        preparedDocumentsByDevice.remove(deviceId);
        try {
            signBatch(userEppn, authUserEppn, ids, deviceId, massSignReportId, preparationId, inventoryId, modeId);
        } finally {
            synchronized (signingAttemptsByDevice) {
                SigningAttempt signingAttempt = signingAttemptsByDevice.remove(deviceId);
                if (signingAttempt != null) {
                    connectionRegistry.clearWorkflow(deviceId, signingAttempt.sessionId);
                }
            }
            signingDevices.remove(deviceId);
        }
    }

    private void signBatch(String userEppn, String authUserEppn, List<Long> ids, String deviceId, Long massSignReportId, String preparationId, String inventoryId, String modeId) {
		String sessionId = UUID.randomUUID().toString();
        String certificateCorrelationId = UUID.randomUUID().toString();
        List<Long> pendingIds = new ArrayList<>(ids);
        List<Integer> finalizedIndexes = new ArrayList<>();
        boolean cryptographicResponseReceived = false;
        try {
            synchronized (signingAttemptsByDevice) {
                SigningAttempt signingAttempt = new SigningAttempt(userEppn, preparationId, sessionId);
                Instant cancellation = cancelledPreparations.remove(cancellationKey(userEppn, deviceId, preparationId));
                if (cancellation != null && cancellation.isAfter(Instant.now())) {
                    signingAttempt.cancelled = true;
                }
                signingAttemptsByDevice.put(deviceId, signingAttempt);
            }
            assertNotCancelled(deviceId, false);
            connectionRegistry.beginWorkflow(deviceId, sessionId);
            logger.info("DSS client signature requested for user {} signRequests {} device {}", userEppn, ids, deviceId);
            List<SignRequest> signRequests = ids.stream()
                    .map(id -> signRequestRepository.findById(id).orElseThrow())
                    .toList();
            List<String> documentNames = signRequests.stream().map(this::getDocumentName).toList();
            Date signatureDate = new Date();
            List<PreparedSignature> preparedSignatures = new ArrayList<>(ids.size());
            for (Long id : ids) {
                assertNotCancelled(deviceId, false);
                List<String> sourceFingerprints = nexuService.getSourceFingerprints(id);
                AbstractSignatureForm signatureForm = nexuService.getSignatureForm(id, userEppn, signatureDate);
                List<DssClientDocumentDto> documents = prepareDocuments(signatureForm);
                assertUnchanged(id, sourceFingerprints);
                preparedSignatures.add(new PreparedSignature(id, signatureForm, documents, sourceFingerprints));
            }
            List<List<DssClientDocumentDto>> documents = preparedSignatures.stream().map(PreparedSignature::getDocuments).toList();
            preparedDocumentsByDevice.put(deviceId, new PreparedDocuments(ids, documents, preparationId));
			Map<String, Object> certificateMessage = clientMessage("certificate_request", sessionId,
					certificateCorrelationId, documentNames);
            certificateMessage.put("documents", documents);
            certificateMessage.put("selectedMode", Map.of("inventoryId", inventoryId, "modeId", modeId));
            assertNotCancelled(deviceId, false);
            JsonNode certificateResponse = connectionRegistry.sendAndAwait(deviceId, sessionId,
					certificateCorrelationId, certificateMessage, CLIENT_TIMEOUT);
            assertMessageType(certificateResponse, "certificate_response");
			assertSession(certificateResponse, sessionId);

            byte[] certificate = readBytes(certificateResponse, "certificate");
            List<byte[]> certificateChain = readBytesList(certificateResponse, "certificateChain");
            eu.europa.esig.dss.enumerations.EncryptionAlgorithm encryptionAlgorithm =
                    eu.europa.esig.dss.enumerations.EncryptionAlgorithm.forName(certificateResponse.path("encryptionAlgorithm").asText());
            long preparationDeadline = System.nanoTime() + CLIENT_TIMEOUT.toNanos();
            connectionRegistry.setWorkflowPhase(deviceId, "preparing");
			long batchBytes = 0;
            for (PreparedSignature draft : preparedSignatures) {
                assertNotCancelled(deviceId, false);
                Long id = draft.getId();
                List<String> sourceFingerprints = draft.sourceFingerprints;
                assertUnchanged(id, sourceFingerprints);
                AbstractSignatureForm signatureForm = draft.signatureForm;
                signatureForm.setCertificate(certificate);
                signatureForm.setCertificateChain(certificateChain);
                signatureForm.setEncryptionAlgorithm(encryptionAlgorithm);
                ToBeSigned dataToSign = nexuService.getDataToSign(id, userEppn, signatureForm);
				if (dataToSign.getBytes().length > MAX_DATA_TO_SIGN_BYTES) {
					throw new EsupSignatureRuntimeException("Les données à signer dépassent la limite autorisée");
				}
				batchBytes += dataToSign.getBytes().length;
				if (batchBytes > MAX_BATCH_BYTES) {
					throw new EsupSignatureRuntimeException("Le lot de données à signer dépasse la limite autorisée");
				}
                nexuService.saveNexuSignature(id, signatureForm, userEppn);
                String digestAlgorithm = "SHA256";
                if (signatureForm.getDigestAlgorithm() != null) {
                    digestAlgorithm = signatureForm.getDigestAlgorithm().getName();
                }
                draft.setDataToSign(dataToSign);
                draft.setDigestAlgorithm(digestAlgorithm);
            }

            String digestAlgorithm = preparedSignatures.get(0).getDigestAlgorithm();
            if (preparedSignatures.stream().anyMatch(signature -> !digestAlgorithm.equals(signature.getDigestAlgorithm()))) {
                throw new EsupSignatureRuntimeException("Les documents à signer n'utilisent pas le même algorithme de condensat");
            }

            String signCorrelationId = UUID.randomUUID().toString();
			Map<String, Object> signMessage = clientMessage("sign_request", sessionId, signCorrelationId, documentNames);
            List<String> encodedDataToSign = preparedSignatures.stream()
                    .map(signature -> Base64.getEncoder().encodeToString(signature.getDataToSign().getBytes()))
                    .toList();
            if (encodedDataToSign.size() == 1) {
                signMessage.put("dataToSign", encodedDataToSign.get(0));
            } else {
                signMessage.put("dataToSign", encodedDataToSign);
            }
            signMessage.put("documents", documents);
            signMessage.put("digestAlgo", digestAlgorithm);
            assertNotCancelled(deviceId, false);
            if (System.nanoTime() >= preparationDeadline) {
                throw protocolError("timeout");
            }
            connectionRegistry.startSignatureProgress(deviceId, signCorrelationId, encodedDataToSign.size());
			JsonNode signResponseNode = connectionRegistry.sendAndAwait(deviceId, sessionId,
					signCorrelationId, signMessage, CLIENT_TIMEOUT);
            assertMessageType(signResponseNode, "sign_response", documentNames);
            cryptographicResponseReceived = true;
			assertSession(signResponseNode, sessionId);
            assertNotCancelled(deviceId, true);
            connectionRegistry.startFinalization(deviceId, preparedSignatures.size());
            List<byte[]> signatureValues = readSignatureValues(signResponseNode, preparedSignatures.size());

            for (PreparedSignature preparedSignature : preparedSignatures) {
                assertUnchanged(preparedSignature.getId(), preparedSignature.sourceFingerprints);
            }
            for (int index = 0; index < preparedSignatures.size(); index++) {
                PreparedSignature preparedSignature = preparedSignatures.get(index);
                SignResponse signResponse = new SignResponse();
                signResponse.setSignatureValue(signatureValues.get(index));
                AbstractSignatureForm abstractSignatureForm = preparedSignature.signatureForm;
                abstractSignatureForm.setSignatureValue(signResponse.getSignatureValue());
                SignDocumentResponse ignored = nexuService.getSignDocumentResponse(preparedSignature.getId(), signResponse, abstractSignatureForm, userEppn);
                connectionRegistry.advanceFinalization(deviceId, 1);
                updateSignatureState(userEppn, authUserEppn, preparedSignature.getId(), massSignReportId);
                finalizedIndexes.add(index);
                pendingIds.remove(preparedSignature.getId());
                logger.info("DSS client signature confirmed for user {} signRequest {} device {}", userEppn, preparedSignature.getId(), deviceId);
            }
            connectionRegistry.retainResult(deviceId, sessionId, "SUCCEEDED", finalizedIndexes);
        } catch (Exception e) {
            preparedDocumentsByDevice.remove(deviceId);
            if (!cryptographicResponseReceived) {
                cancelSessionQuietly(deviceId, sessionId);
            }
            Exception resolvedError = errorMessageResolver.resolveServerError(e);
            String status = "FAILED";
            if (!finalizedIndexes.isEmpty()) {
                status = "PARTIALLY_SUCCEEDED";
            } else if (resolvedError instanceof DssClientSignatureException signatureException
                    && "user.cancel".equals(signatureException.getErrorCode())) {
                status = "CANCELLED";
            }
            if (cryptographicResponseReceived) {
                connectionRegistry.retainResult(deviceId, sessionId, status, finalizedIndexes);
            }
            handleSignatureError(pendingIds, massSignReportId, authUserEppn, resolvedError);
            DssClientSignatureException resultException;
            if (resolvedError instanceof DssClientSignatureException signatureException) {
                resultException = signatureException;
            } else if (!cryptographicResponseReceived && resolvedError instanceof EsupSignatureRuntimeException runtimeException) {
                throw runtimeException;
            } else {
                resultException = new DssClientSignatureException("server.finalization", messageSource.getMessage(
                        "dssclient.result.failed", null, Locale.getDefault()), null);
                resultException.initCause(resolvedError);
            }
            resultException.setSignatureResult(status, finalizedIndexes);
            throw resultException;
        }
    }

    public void cancel(String userEppn, String deviceId, String preparationId) {
        if (preparationId == null || !preparationId.matches("[0-9a-f]{32}")) {
            throw documentError("invalid");
        }
        synchronized (signingAttemptsByDevice) {
            SigningAttempt signingAttempt = signingAttemptsByDevice.get(deviceId);
            if (signingAttempt != null && signingAttempt.userEppn.equals(userEppn)
                    && signingAttempt.preparationId.equals(preparationId)) {
                if (!signingAttempt.finalizing) {
                    signingAttempt.cancelled = true;
                    connectionRegistry.cancelSession(deviceId, signingAttempt.sessionId);
                }
            } else {
                // The departure notification can arrive before the signing POST starts.
                cancelledPreparations.put(cancellationKey(userEppn, deviceId, preparationId), Instant.now().plus(Duration.ofMinutes(10)));
            }
        }
    }

    private String cancellationKey(String userEppn, String deviceId, String preparationId) {
        return userEppn + ":" + deviceId + ":" + preparationId;
    }

    private void assertNotCancelled(String deviceId, boolean finalizing) {
        synchronized (signingAttemptsByDevice) {
            SigningAttempt signingAttempt = signingAttemptsByDevice.get(deviceId);
            if (signingAttempt != null && !signingAttempt.cancelled && connectionRegistry.isSessionCancelled(signingAttempt.sessionId)) {
                throw protocolError("timeout");
            }
            if (signingAttempt != null && signingAttempt.cancelled) {
                throw new DssClientSignatureException("user.cancel", messageSource.getMessage(
                        "dssclient.error.user.cancel", null, Locale.getDefault()), null);
            }
            if (signingAttempt != null && finalizing) {
                signingAttempt.finalizing = true;
            }
        }
    }

    private static class SigningAttempt {
        private final String userEppn;
        private final String preparationId;
        private final String sessionId;
        private boolean cancelled;
        private boolean finalizing;

        private SigningAttempt(String userEppn, String preparationId, String sessionId) {
            this.userEppn = userEppn;
            this.preparationId = preparationId;
            this.sessionId = sessionId;
        }
    }

    String getDocumentName(SignRequest signRequest) {
        return signRequestService.getToSignDocuments(signRequest.getId()).stream()
                .findFirst()
                .map(Document::getFileName)
                .filter(fileName -> fileName != null && !fileName.isBlank())
                .orElseGet(() -> signRequest.getTitle() != null && !signRequest.getTitle().isBlank()
                        ? signRequest.getTitle()
                        : "Document " + signRequest.getId());
    }

    Map<String, Object> clientMessage(String type, String sessionId, String correlationId, String documentName) {
        return clientMessage(type, sessionId, correlationId, List.of(documentName));
    }

    Map<String, Object> clientMessage(String type, String sessionId, String correlationId, List<String> documentNames) {
        String documentName = String.join(", ", documentNames);
        Map<String, Object> message = new LinkedHashMap<>();
        message.put("type", type);
		message.put("sessionId", sessionId);
        message.put("correlationId", correlationId);
        message.put("documentName", documentName);
        if (documentNames.size() > 1) {
            message.put("documentNames", documentNames);
        }
        // Conservé pour les versions antérieures d'Esup-DSS-Client.
        message.put("documentTitle", documentName);
        if (globalProperties.getRootUrl() != null && !globalProperties.getRootUrl().isBlank()) {
            message.put("origin", globalProperties.getRootUrl());
        }
        return message;
    }

	private void assertSession(JsonNode message, String expectedSessionId) {
		if (!expectedSessionId.equals(message.path("sessionId").asText(null))) {
			throw new EsupSignatureRuntimeException("Réponse Esup-DSS-Client reçue pour une autre session");
		}
	}

	private void cancelSessionQuietly(String deviceId, String sessionId) {
		try {
			if (connectionRegistry.isConnected(deviceId)) {
				connectionRegistry.send(deviceId, Map.of("type", "cancel_session", "sessionId", sessionId));
			}
		} catch (RuntimeException cancelError) {
			logger.debug("Unable to cancel DSS client session {}: {}", sessionId, cancelError.getMessage());
		}
	}

    private void updateSignatureState(String userEppn, String authUserEppn, Long id, Long massSignReportId) throws EsupSignatureException {
        signRequestService.updateStatus(id, SignRequestStatus.signed, BusinessActionType.SIGNATURE_APPLIED, "Signature", null, "SUCCESS", null, null, null, null, userEppn, authUserEppn);
        StepStatus stepStatus = signRequestService.applyEndOfSignRules(id, userEppn, authUserEppn, SignType.signature, "");
        if (stepStatus.equals(StepStatus.last_end)) {
            signBookService.completeSignRequest(id, authUserEppn, "Tous les documents sont signés");
        } else if (stepStatus.equals(StepStatus.completed)) {
            signBookService.pendingSignRequest(id, null, userEppn, authUserEppn, false);
        }
        if (massSignReportId != null) {
            reportService.addSignRequestToReport(massSignReportId, id, ReportStatus.signed, authUserEppn);
        }
        signRequestService.deleteNexu(id);
    }

    private void handleSignatureError(List<Long> ids, Long massSignReportId, String authUserEppn, Exception e) {
        if (e instanceof DssClientSignatureException dssClientException) {
            logger.warn("DSS client signature stopped for signRequests {} [{}] at index {}: {}",
                    ids, dssClientException.getErrorCode(), dssClientException.getFailedIndex(),
                    dssClientException.getMessage());

        } else {
            logger.error("DSS client signature error for signRequests {}: {}", ids, e.getMessage(), e);
        }
        for (Long id : ids) {
            if (massSignReportId != null) {
                reportService.addSignRequestToReport(massSignReportId, id, ReportStatus.nexuError, authUserEppn);
            }
            try {
                signRequestService.cleanSignRequestParams(id);
            } catch (IOException ioException) {
                logger.warn("Unable to clean sign request params after DSS client error for {}: {}", id, ioException.getMessage());
            }
            signRequestService.deleteNexu(id);
        }
    }

    List<byte[]> readSignatureValues(JsonNode response, int expectedCount) throws IOException {
        JsonNode values = response.get("signatureValues");
        if (values == null && expectedCount == 1) {
            return List.of(readBytes(response, "signatureValue"));
        }
        if (values == null || !values.isArray()) {
            throw new EsupSignatureRuntimeException("Réponse Esup-DSS-Client invalide : signatures multiples manquantes");
        }
        if (values.size() != expectedCount) {
            throw new EsupSignatureRuntimeException("Réponse Esup-DSS-Client invalide : nombre de signatures inattendu");
        }
        List<byte[]> result = new ArrayList<>(expectedCount);
        for (JsonNode value : values) {
            if (!value.isTextual()) {
                throw new EsupSignatureRuntimeException("Réponse Esup-DSS-Client invalide : signature non textuelle");
            }
            result.add(Base64.getDecoder().decode(value.asText()));
        }
        return result;
    }

    private static class PreparedSignature {
        private final Long id;
        private ToBeSigned dataToSign;
        private String digestAlgorithm;
        private final AbstractSignatureForm signatureForm;
        private final List<DssClientDocumentDto> documents;
        private final List<String> sourceFingerprints;

        private PreparedSignature(Long id, AbstractSignatureForm signatureForm, List<DssClientDocumentDto> documents,
                                  List<String> sourceFingerprints) {
            this.id = id;
            this.signatureForm = signatureForm;
            this.documents = documents;
            this.sourceFingerprints = sourceFingerprints;
        }
        private Long getId() { return id; }
        private ToBeSigned getDataToSign() { return dataToSign; }
        private void setDataToSign(ToBeSigned dataToSign) { this.dataToSign = dataToSign; }
        private void setDigestAlgorithm(String digestAlgorithm) { this.digestAlgorithm = digestAlgorithm; }
        private String getDigestAlgorithm() { return digestAlgorithm; }
        private List<DssClientDocumentDto> getDocuments() { return documents; }
    }

    public static class PreparedDocuments {
        private final List<Long> ids;
        private final String preparationId;
        private final List<List<DssClientDocumentDto>> documents;
        private final Instant expiresAt = Instant.now().plus(Duration.ofMinutes(10));

        private PreparedDocuments(List<Long> ids, List<List<DssClientDocumentDto>> documents, String preparationId) {
            this.preparationId = preparationId;
            this.ids = List.copyOf(ids);
            this.documents = List.copyOf(documents);
        }
        public List<List<DssClientDocumentDto>> getDocuments() { return documents; }
        public int getSignatureCount() { return documents.size(); }
        public int getFileCount() { return documents.stream().mapToInt(List::size).sum(); }
    }

    public PreparedDocuments getPreparedDocuments(String deviceId, List<Long> ids, String preparationId) {
        PreparedDocuments preparedDocuments = preparedDocumentsByDevice.get(deviceId);
        if (preparedDocuments != null && (signingDevices.contains(deviceId) || preparedDocuments.expiresAt.isAfter(Instant.now()))
                && Objects.equals(preparedDocuments.preparationId, preparationId) && preparedDocuments.ids.equals(ids)) {
            return preparedDocuments;
        }
        return null;
    }

    @Scheduled(fixedDelay = 60000)
    public void cleanupPreparedDocuments() {
        cancelledPreparations.entrySet().removeIf(entry -> entry.getValue().isBefore(Instant.now()));
        preparedDocumentsByDevice.entrySet().removeIf(entry -> !signingDevices.contains(entry.getKey()) && entry.getValue().expiresAt.isBefore(Instant.now()));
    }

    List<DssClientDocumentDto> prepareDocuments(AbstractSignatureForm signatureForm) throws IOException {
        List<DssClientDocumentDto> documents = new ArrayList<>();
        if (signatureForm instanceof SignatureMultipleDocumentsForm multipleDocumentsForm) {
            List<DssMultipartFile> snapshots = new ArrayList<>();
            for (DssMultipartFile document : multipleDocumentsForm.getDocumentsToSign()) {
                snapshots.add(snapshot(document, documents));
            }
            if (snapshots.isEmpty()) {
                throw documentError("invalid");
            }
            multipleDocumentsForm.setDocumentsToSign(List.copyOf(snapshots));
        } else {
            SignatureDocumentForm documentForm = (SignatureDocumentForm) signatureForm;
            documentForm.setDocumentToSign(snapshot(documentForm.getDocumentToSign(), documents));
        }
        return List.copyOf(documents);
    }

    private DssMultipartFile snapshot(MultipartFile document, List<DssClientDocumentDto> documents) throws IOException {
        String name = document.getOriginalFilename();
        if (name == null || name.isBlank() || name.length() > 255
                || name.codePoints().anyMatch(Character::isISOControl)) {
            throw documentError("invalid");
        }
        byte[] source = document.getBytes();
        byte[] bytes = Arrays.copyOf(source, source.length);
        documents.add(new DssClientDocumentDto(name, DigestUtils.sha256Hex(bytes)));
        return new DssMultipartFile(name, name, document.getContentType(), bytes);
    }

    private void assertUnchanged(Long id, List<String> fingerprints) throws IOException {
        if (!fingerprints.equals(nexuService.getSourceFingerprints(id))) {
            throw documentError("changed");
        }
    }

    private EsupSignatureRuntimeException documentError(String code) {
        return new EsupSignatureRuntimeException(messageSource.getMessage(
                "dssclient.documents." + code, null, Locale.getDefault()));
    }

    private void assertMessageType(JsonNode message, String expectedType) {
        assertMessageType(message, expectedType, List.of());
    }

    private void assertMessageType(JsonNode message, String expectedType, List<String> documentNames) {
        String type = message.path("type").asText();
        if (!expectedType.equals(type)) {
            throw errorMessageResolver.toException(message, expectedType, documentNames);
        }
    }

    private byte[] readBytes(JsonNode node, String fieldName) throws IOException {
        JsonNode field = node.get(fieldName);
        if (field == null || field.isNull()) {
            throw new EsupSignatureRuntimeException("Champ Esup-DSS-Client manquant: " + fieldName);
        }
        if (field.isTextual()) {
            return Base64.getDecoder().decode(field.asText());
        }
        List<Byte> bytes = new ArrayList<>();
        field.forEach(value -> bytes.add((byte) value.asInt()));
        byte[] result = new byte[bytes.size()];
        for (int i = 0; i < bytes.size(); i++) {
            result[i] = bytes.get(i);
        }
        return result;
    }

    private List<byte[]> readBytesList(JsonNode node, String fieldName) throws IOException {
        JsonNode field = node.get(fieldName);
        if (field == null || !field.isArray()) {
            return List.of();
        }
        List<byte[]> result = new ArrayList<>();
        field.forEach(item -> {
            if (item.isTextual()) {
                result.add(Base64.getDecoder().decode(item.asText()));
            } else {
                List<Byte> bytes = new ArrayList<>();
                item.forEach(value -> bytes.add((byte) value.asInt()));
                byte[] byteArray = new byte[bytes.size()];
                for (int i = 0; i < bytes.size(); i++) {
                    byteArray[i] = bytes.get(i);
                }
                result.add(byteArray);
            }
        });
        return result;
    }
}
