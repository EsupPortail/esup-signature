CREATE TABLE IF NOT EXISTS dss_client_nonce (
    device_id VARCHAR(64) NOT NULL REFERENCES dss_client_device(device_id) ON DELETE CASCADE,
    nonce_hash VARCHAR(64) NOT NULL,
    expires_at TIMESTAMP WITH TIME ZONE NOT NULL,
    PRIMARY KEY (device_id, nonce_hash)
);
CREATE INDEX IF NOT EXISTS idx_dss_client_nonce_expiry ON dss_client_nonce (expires_at);
