-- Preserve existing ordinal values (0..7); cancelled is appended at ordinal 8.
ALTER TABLE report_sign_request_report_status_map
    DROP CONSTRAINT IF EXISTS report_sign_request_report_s_sign_request_report_status_m_check;
ALTER TABLE report_sign_request_report_status_map
    DROP CONSTRAINT IF EXISTS report_sign_request_report_status_map_status_check;
ALTER TABLE report_sign_request_report_status_map
    ADD CONSTRAINT report_sign_request_report_status_map_status_check
    CHECK (sign_request_report_status_map BETWEEN 0 AND 8);
