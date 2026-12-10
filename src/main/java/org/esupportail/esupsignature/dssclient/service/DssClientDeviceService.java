package org.esupportail.esupsignature.dssclient.service;

import org.apache.commons.codec.digest.DigestUtils;
import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.dssclient.dto.DssClientHelloMessage;
import org.esupportail.esupsignature.dssclient.dto.DssClientMetadata;
import org.esupportail.esupsignature.dssclient.dto.DssClientPairingCodeResponse;
import org.esupportail.esupsignature.entity.DssClientDevice;
import org.esupportail.esupsignature.entity.DssClientPairingCode;
import org.esupportail.esupsignature.entity.User;
import org.esupportail.esupsignature.entity.enums.DssClientDeviceStatus;
import org.esupportail.esupsignature.exception.EsupSignatureRuntimeException;
import org.esupportail.esupsignature.repository.DssClientDeviceRepository;
import org.esupportail.esupsignature.repository.DssClientPairingCodeRepository;
import org.esupportail.esupsignature.service.UserService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.context.MessageSource;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

@Service
public class DssClientDeviceService {

    private static final Logger logger = LoggerFactory.getLogger(DssClientDeviceService.class);
    private static final long PAIRING_TTL_MILLIS = 10 * 60 * 1000L;
    private static final Duration HELLO_TIMESTAMP_TOLERANCE = Duration.ofMinutes(2);
    private static final String CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";

    private final DssClientDeviceRepository deviceRepository;
    private final DssClientPairingCodeRepository pairingCodeRepository;
    private final UserService userService;
    private final GlobalProperties globalProperties;
    private final MessageSource messageSource;
    private final SecureRandom secureRandom = new SecureRandom();
    private final Map<String, Instant> usedHelloNonces = new ConcurrentHashMap<>();
    private final Map<String, AtomicInteger> approvalAttempts = new ConcurrentHashMap<>();

    public DssClientDeviceService(DssClientDeviceRepository deviceRepository, DssClientPairingCodeRepository pairingCodeRepository, UserService userService, GlobalProperties globalProperties, MessageSource messageSource) {
        this.deviceRepository = deviceRepository;
        this.pairingCodeRepository = pairingCodeRepository;
        this.userService = userService;
        this.globalProperties = globalProperties;
        this.messageSource = messageSource;
    }

    @Transactional
    public DssClientPairingCodeResponse createPairingCode(String userEppn) {
        User user = userService.getByEppn(userEppn);
        String code = generateReadableCode();
        DssClientPairingCode pairingCode = new DssClientPairingCode();
        pairingCode.setUser(user);
        pairingCode.setCodeHash(hash(code));
        pairingCode.setCreatedDate(new Date());
        pairingCode.setExpiresDate(new Date(System.currentTimeMillis() + PAIRING_TTL_MILLIS));
        pairingCodeRepository.save(pairingCode);
        String pairingUrl = getRootUrl() + "/dss-client/pair?code=" + code;
        logger.info("DSS client pairing created for user {}", userEppn);
        return new DssClientPairingCodeResponse(code, pairingUrl, pairingCode.getExpiresDate());
    }

    @Transactional
    public PairingResult pairClient(String pairingUrlOrCode, DssClientMetadata metadata) {
        String code = extractCode(pairingUrlOrCode);
        DssClientPairingCode pairingCode = pairingCodeRepository.findByCodeHash(hash(code))
                .orElseThrow(() -> new EsupSignatureRuntimeException("Code d'association invalide"));
        Date now = new Date();
        if (pairingCode.isConsumed() || pairingCode.getConsumedDate() != null) {
            throw new EsupSignatureRuntimeException("Code d'association déjà consommé");
        }
        if (pairingCode.getExpiresDate() == null || pairingCode.getExpiresDate().before(now)) {
            throw new EsupSignatureRuntimeException("Code d'association expiré");
        }

        String deviceId = UUID.randomUUID().toString();
        String secret = generateSecret();
        String durableCredential = hash(secret);
        DssClientDevice device = new DssClientDevice();
        device.setUser(pairingCode.getUser());
        device.setDeviceId(deviceId);
        device.setDisplayName(limit(defaultString(metadata.getDisplayName(), metadata.getHostname(), "Esup-DSS-Client"), 255));
        device.setHostname(limit(metadata.getHostname(), 255));
        device.setOs(limit(metadata.getOs(), 255));
        device.setClientVersion(limit(metadata.getClientVersion(), 64));
        device.setSecretHash(durableCredential);
        device.setStatus(DssClientDeviceStatus.PENDING);
        device.setCreatedDate(now);
        deviceRepository.save(device);

        pairingCode.setConsumed(true);
        pairingCode.setConsumedDate(now);
        pairingCode.setDevice(device);
        pairingCodeRepository.save(pairingCode);

        logger.info("DSS client pairing consumed for user {} device {}", pairingCode.getUser().getEppn(), deviceId);
        return new PairingResult(deviceId, durableCredential, buildWebsocketUrl());
    }

    @Transactional(readOnly = true)
    public List<DssClientDevice> listDevices(String userEppn) {
        return deviceRepository.findByUserEppnOrderByCreatedDateDesc(userEppn);
    }

    @Transactional
    public void revokeDevice(String userEppn, String deviceId) {
        DssClientDevice device = requireOwnedDevice(userEppn, deviceId);
        revoke(device, "Révoqué depuis esup-signature");
        logger.info("DSS client revoked for user {} device {}", userEppn, deviceId);
    }

    @Transactional
    public void deleteRevokedDevice(String userEppn, String deviceId) {
        DssClientDevice device = requireOwnedDevice(userEppn, deviceId);
        if (device.getStatus() != DssClientDeviceStatus.REVOKED) {
            throw new EsupSignatureRuntimeException("Seul un client déjà révoqué peut être nettoyé");
        }
        approvalAttempts.remove(deviceId);
        pairingCodeRepository.findByDevice(device).forEach(pairingCode -> {
            pairingCode.setDevice(null);
            pairingCodeRepository.save(pairingCode);
        });
        deviceRepository.delete(device);
        logger.info("Revoked DSS client permanently deleted for user {} device {}", userEppn, deviceId);
    }

    @Transactional
    public Optional<AuthenticatedDevice> revokeAuthenticatedDevice(DssClientHelloMessage request) {
        Optional<DssClientDeviceRepository.DssClientHelloProjection> authenticated = authenticateProjection(
                request, EnumSet.allOf(DssClientDeviceStatus.class), "revoke");
        if (authenticated.isEmpty()) {
            return Optional.empty();
        }
        DssClientDeviceRepository.DssClientHelloProjection projection = authenticated.get();
        DssClientDevice device = deviceRepository.findByDeviceId(projection.getDeviceId()).orElse(null);
        if (device == null) {
            return Optional.empty();
        }
        if (device.getStatus() != DssClientDeviceStatus.REVOKED) {
            revoke(device, "Révoqué depuis Esup-DSS-Client");
        }
        logger.info("DSS client self-revoked for user {} device {}", projection.getUserEppn(), projection.getDeviceId());
        return Optional.of(new AuthenticatedDevice(projection.getDeviceId(), projection.getUserEppn()));
    }

    @Transactional
    public void approveDevice(String userEppn, String deviceId, String approvalCode) {
        DssClientDevice device = requireOwnedDevice(userEppn, deviceId);
        if (device.getStatus() != DssClientDeviceStatus.PENDING) {
            throw new EsupSignatureRuntimeException("Client déjà validé ou révoqué");
        }
        AtomicInteger attempts = approvalAttempts.computeIfAbsent(deviceId, ignored -> new AtomicInteger());
        if (attempts.get() >= 5) {
            throw new EsupSignatureRuntimeException("Trop de codes incorrects ; révoquez cette association et recommencez");
        }
        String providedCode = approvalCode == null ? "" : approvalCode.trim();
        String expectedCode = approvalCode(device.getDeviceId(), device.getSecretHash());
        if (!providedCode.matches("[0-9]{6}") || !MessageDigest.isEqual(
                expectedCode.getBytes(StandardCharsets.UTF_8), providedCode.getBytes(StandardCharsets.UTF_8))) {
            attempts.incrementAndGet();
            throw new EsupSignatureRuntimeException("Code de validation incorrect");
        }
        approvalAttempts.remove(deviceId);
        device.setStatus(DssClientDeviceStatus.ACTIVE);
        deviceRepository.save(device);
        logger.info("DSS client approved for user {} device {}", userEppn, deviceId);
    }

    @Transactional(readOnly = true)
    public DssClientDevice requireOwnedDevice(String userEppn, String deviceId) {
        return deviceRepository.findByUserEppnAndDeviceId(userEppn, deviceId)
                .orElseThrow(() -> new EsupSignatureRuntimeException("Client introuvable"));
    }

    @Transactional
    public void touchDevice(String deviceId) {
        deviceRepository.findByDeviceId(deviceId).ifPresent(device -> {
            device.setLastSeenDate(new Date());
            deviceRepository.save(device);
        });
    }

    @Transactional(readOnly = true)
    public boolean hasRegisteredDevice(String userEppn) {
        User user = userService.getByEppn(userEppn);
        return deviceRepository.existsByUserAndStatusIn(user, List.of(DssClientDeviceStatus.ACTIVE));
    }

    @Transactional(readOnly = true)
    public Optional<DssClientDevice> findActiveDevice(String userEppn, String deviceId) {
        return deviceRepository.findByUserEppnAndDeviceIdAndStatus(userEppn, deviceId, DssClientDeviceStatus.ACTIVE);
    }

    @Transactional(readOnly = true)
    public Optional<DssClientDevice> findByDeviceId(String deviceId) {
        return deviceRepository.findByDeviceId(deviceId);
    }

    @Transactional(readOnly = true)
    public Optional<AuthenticatedDevice> authenticateHello(DssClientHelloMessage hello) {
        return authenticateProjection(hello, EnumSet.of(DssClientDeviceStatus.ACTIVE), "websocket")
                .map(device -> new AuthenticatedDevice(device.getDeviceId(), device.getUserEppn()));
    }

    @Transactional(readOnly = true)
    public boolean authenticatePendingHello(DssClientHelloMessage hello) {
        return authenticateProjection(hello, EnumSet.of(DssClientDeviceStatus.PENDING), "websocket").isPresent();
    }

    @Transactional(readOnly = true)
    public boolean authenticateRevokedHello(DssClientHelloMessage hello) {
        return authenticateProjection(hello, EnumSet.of(DssClientDeviceStatus.REVOKED), "websocket").isPresent();
    }

    private Optional<DssClientDeviceRepository.DssClientHelloProjection> authenticateProjection(
            DssClientHelloMessage hello, Set<DssClientDeviceStatus> acceptedStatuses, String operation) {
        if (hello == null || !StringUtils.hasText(hello.getDeviceId())
                || !StringUtils.hasText(hello.getTimestamp()) || !StringUtils.hasText(hello.getNonce())
                || !StringUtils.hasText(hello.getSignature())) {
            logAuthenticationFailure(hello, operation, acceptedStatuses, "missing_fields", null);
            return Optional.empty();
        }
        Instant now = Instant.now();
        if (!isFreshTimestamp(hello.getTimestamp(), now)) {
            logAuthenticationFailure(hello, operation, acceptedStatuses, "invalid_timestamp", now);
            return Optional.empty();
        }
        Optional<DssClientDeviceRepository.DssClientHelloProjection> projection =
                deviceRepository.findHelloProjectionByDeviceId(hello.getDeviceId());
        if (projection.isEmpty()) {
            logAuthenticationFailure(hello, operation, acceptedStatuses, "device_not_found", null);
            return Optional.empty();
        }
        DssClientDeviceRepository.DssClientHelloProjection device = projection.get();
        if (!acceptedStatuses.contains(device.getStatus())) {
            logAuthenticationFailure(hello, operation, acceptedStatuses, "status_not_accepted", null);
            return Optional.empty();
        }
        if (!verifyHelloSignature(device.getDeviceId(), device.getSecretHash(), hello.getTimestamp(), hello.getNonce(), hello.getSignature())) {
            logAuthenticationFailure(hello, operation, acceptedStatuses, "invalid_signature", null);
            return Optional.empty();
        }
        if (!rememberNonce(device.getDeviceId(), hello.getNonce())) {
            logAuthenticationFailure(hello, operation, acceptedStatuses, "nonce_reused", null);
            return Optional.empty();
        }
        return projection;
    }

    private void logAuthenticationFailure(DssClientHelloMessage hello, String operation,
                                          Set<DssClientDeviceStatus> acceptedStatuses, String reason, Instant serverTime) {
        if (!"revoke".equals(operation) && !logger.isDebugEnabled()) {
            return;
        }
        String deviceId = "-";
        if (hello != null && StringUtils.hasText(hello.getDeviceId())) {
            deviceId = safeLogValue(hello.getDeviceId(), 8);
        }
        String timestamp = "-";
        if (serverTime != null && hello != null) {
            timestamp = safeLogValue(hello.getTimestamp(), 40);
        }
        String message = messageSource.getMessage("dssclient.log.authentication.refused",
                new Object[]{operation, deviceId, reason, acceptedStatuses, timestamp, serverTime}, Locale.ROOT);
        if ("revoke".equals(operation)) {
            logger.warn(message);
        } else {
            logger.debug(message);
        }
    }

    private String safeLogValue(String value, int maxLength) {
        return value.substring(0, Math.min(value.length(), maxLength)).replaceAll("[^a-zA-Z0-9T:Z+.,_ -]", "_");
    }

    private void revoke(DssClientDevice device, String reason) {
        approvalAttempts.remove(device.getDeviceId());
        device.setStatus(DssClientDeviceStatus.REVOKED);
        device.setRevokedDate(new Date());
        device.setRevokedReason(reason);
        deviceRepository.save(device);
    }

    private boolean isFreshTimestamp(String timestamp, Instant now) {
        if (!StringUtils.hasText(timestamp)) {
            return false;
        }
        try {
            Instant instant = Instant.parse(timestamp);
            return !instant.isBefore(now.minus(HELLO_TIMESTAMP_TOLERANCE)) && !instant.isAfter(now.plus(HELLO_TIMESTAMP_TOLERANCE));
        } catch (DateTimeParseException e) {
            try {
                long epochMillis = Long.parseLong(timestamp);
                Instant instant = Instant.ofEpochMilli(epochMillis);
                return !instant.isBefore(now.minus(HELLO_TIMESTAMP_TOLERANCE)) && !instant.isAfter(now.plus(HELLO_TIMESTAMP_TOLERANCE));
            } catch (NumberFormatException ignored) {
                return false;
            }
        }
    }

    private boolean rememberNonce(String deviceId, String nonce) {
        purgeExpiredNonces();
        String key = deviceId + ":" + nonce;
        Instant expiresAt = Instant.now().plus(HELLO_TIMESTAMP_TOLERANCE);
        return usedHelloNonces.putIfAbsent(key, expiresAt) == null;
    }

    private void purgeExpiredNonces() {
        Instant now = Instant.now();
        usedHelloNonces.entrySet().removeIf(entry -> entry.getValue().isBefore(now));
    }

    public boolean verifyHelloSignature(DssClientDevice device, String timestamp, String nonce, String signature) {
        if (device == null || device.getStatus() != DssClientDeviceStatus.ACTIVE || !StringUtils.hasText(timestamp)
                || !StringUtils.hasText(nonce) || !StringUtils.hasText(signature)) {
            return false;
        }
        return verifyHelloSignature(device.getDeviceId(), device.getSecretHash(), timestamp, nonce, signature);
    }

    private boolean verifyHelloSignature(String deviceId, String secretHash, String timestamp, String nonce, String signature) {
        if (!StringUtils.hasText(deviceId) || !StringUtils.hasText(secretHash) || !StringUtils.hasText(timestamp)
                || !StringUtils.hasText(nonce) || !StringUtils.hasText(signature)) {
            return false;
        }
        String data = deviceId + "|" + timestamp + "|" + nonce;
        String expected = hmacHex(secretHash, data);
        return MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8), signature.getBytes(StandardCharsets.UTF_8));
    }

    private String hmacHex(String secretHash, String data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secretHash.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] hmac = mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hmac);
        } catch (Exception e) {
            throw new EsupSignatureRuntimeException("Erreur HMAC DSS client", e);
        }
    }

    static String approvalCode(String deviceId, String secret) {
        String hex = hmacHexStatic(secret, "approval|" + deviceId);
        long value = Long.parseLong(hex.substring(0, 12), 16) % 1_000_000L;
        return String.format(Locale.ROOT, "%06d", value);
    }

    private static String hmacHexStatic(String secret, String data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(data.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new EsupSignatureRuntimeException("Erreur HMAC DSS client", e);
        }
    }

    public String hash(String value) {
        return DigestUtils.sha256Hex(value == null ? "" : value);
    }

    private String generateReadableCode() {
        StringBuilder code = new StringBuilder();
        for (int i = 0; i < 10; i++) {
            if (i == 5) {
                code.append("-");
            }
            code.append(CODE_ALPHABET.charAt(secureRandom.nextInt(CODE_ALPHABET.length())));
        }
        return code.toString();
    }

    private String generateSecret() {
        byte[] bytes = new byte[32];
        secureRandom.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private String extractCode(String pairingUrlOrCode) {
        if (!StringUtils.hasText(pairingUrlOrCode)) {
            throw new EsupSignatureRuntimeException("Code d'association manquant");
        }
        String value = pairingUrlOrCode.trim();
        if (value.startsWith("http://") || value.startsWith("https://")) {
            try {
                String query = URI.create(value).getQuery();
                if (query != null) {
                    for (String part : query.split("&")) {
                        String[] keyValue = part.split("=", 2);
                        if (keyValue.length == 2 && "code".equals(keyValue[0])) {
                            return keyValue[1];
                        }
                    }
                }
            } catch (IllegalArgumentException e) {
                throw new EsupSignatureRuntimeException("URL d'association invalide", e);
            }
        }
        return value;
    }

    private String buildWebsocketUrl() {
        String rootUrl = getRootUrl();
        if (rootUrl.startsWith("https://")) {
            return "wss://" + rootUrl.substring("https://".length()) + "/dss-client/ws";
        }
        if (rootUrl.startsWith("http://")) {
            return "ws://" + rootUrl.substring("http://".length()) + "/dss-client/ws";
        }
        return rootUrl + "/dss-client/ws";
    }

    private String getRootUrl() {
        return StringUtils.hasText(globalProperties.getRootUrl()) ? globalProperties.getRootUrl().replaceAll("/+$", "") : "";
    }

    private String defaultString(String first, String second, String fallback) {
        if (StringUtils.hasText(first)) {
            return first;
        }
        if (StringUtils.hasText(second)) {
            return second;
        }
        return fallback;
    }

    private String limit(String value, int max) {
        if (value == null || value.length() <= max) {
            return value;
        }
        return value.substring(0, max);
    }

    public record PairingResult(String deviceId, String secret, String websocketUrl) {}

    public record AuthenticatedDevice(String deviceId, String userEppn) {}
}
