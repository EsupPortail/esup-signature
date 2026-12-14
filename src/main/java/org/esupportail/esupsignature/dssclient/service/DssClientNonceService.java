package org.esupportail.esupsignature.dssclient.service;

import org.apache.commons.codec.digest.DigestUtils;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Instant;

@Service
public class DssClientNonceService {
    private static final int MAX_NONCES_PER_DEVICE = 256;
    private final JdbcTemplate jdbcTemplate;

    public DssClientNonceService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    // Commit independently: a later failure must not make a signed message reusable.
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean consume(String deviceId, String nonce, Instant expiresAt) {
        if (jdbcTemplate.queryForList("select id from dss_client_device where device_id = ? for update",
                Long.class, deviceId).isEmpty()) {
            return false;
        }
        if (expiresAt.isBefore(Instant.now())) {
            return false;
        }
        jdbcTemplate.update("delete from dss_client_nonce where device_id = ? and expires_at < ?",
                deviceId, Timestamp.from(Instant.now()));
        Long count = jdbcTemplate.queryForObject("select count(*) from dss_client_nonce where device_id = ?",
                Long.class, deviceId);
        if (count == null || count >= MAX_NONCES_PER_DEVICE) {
            return false;
        }
        String nonceHash = DigestUtils.sha256Hex(nonce);
        Long existing = jdbcTemplate.queryForObject(
                "select count(*) from dss_client_nonce where device_id = ? and nonce_hash = ?",
                Long.class, deviceId, nonceHash);
        if (existing == null || existing > 0) {
            return false;
        }
        return jdbcTemplate.update("insert into dss_client_nonce (device_id, nonce_hash, expires_at) "
                        + "values (?, ?, ?)",
                deviceId, nonceHash, Timestamp.from(expiresAt.plusMillis(1))) == 1;
    }

    @Scheduled(fixedDelay = 60000)
    public void cleanup() {
        jdbcTemplate.update("delete from dss_client_nonce where expires_at < ?", Timestamp.from(Instant.now()));
    }
}
