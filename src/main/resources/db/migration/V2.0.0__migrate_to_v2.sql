ALTER TABLE sign_request ADD COLUMN business_log_version INTEGER;
ALTER TABLE audit_trail ADD COLUMN evidence_version INTEGER;

ALTER TABLE audit_step ADD COLUMN event_id VARCHAR(255);
ALTER TABLE audit_step ADD COLUMN event_version INTEGER;
ALTER TABLE audit_step ADD COLUMN event_type VARCHAR(255);
ALTER TABLE audit_step ADD COLUMN sign_level VARCHAR(255);
ALTER TABLE audit_step ADD COLUMN signature_qualification VARCHAR(255);
ALTER TABLE audit_step ADD COLUMN validation_indication VARCHAR(255);
ALTER TABLE audit_step ADD COLUMN validation_sub_indication VARCHAR(255);
ALTER TABLE audit_step ADD COLUMN signature_format VARCHAR(255);
ALTER TABLE audit_step ADD COLUMN document_digest VARCHAR(255);

ALTER TABLE log ADD COLUMN event_id VARCHAR(255);
ALTER TABLE log ADD COLUMN event_version INTEGER;
ALTER TABLE log ADD COLUMN event_type VARCHAR(255);
ALTER TABLE log ADD COLUMN scope_type VARCHAR(255);
ALTER TABLE log ADD COLUMN occurred_at TIMESTAMP(6) WITHOUT TIME ZONE;
ALTER TABLE log ADD COLUMN recorded_at TIMESTAMP(6) WITHOUT TIME ZONE;
ALTER TABLE log ADD COLUMN outcome VARCHAR(255);
ALTER TABLE log ADD COLUMN signature_id TEXT;
ALTER TABLE log ADD COLUMN sign_level VARCHAR(255);
ALTER TABLE log ADD COLUMN signature_qualification VARCHAR(255);
ALTER TABLE log ADD COLUMN validation_indication VARCHAR(255);
ALTER TABLE log ADD COLUMN validation_sub_indication VARCHAR(255);
ALTER TABLE log ADD COLUMN signature_format VARCHAR(255);
ALTER TABLE log ADD COLUMN certificate_id VARCHAR(255);
ALTER TABLE log ADD COLUMN document_digest VARCHAR(255);
ALTER TABLE log ADD COLUMN operation_id VARCHAR(255);

CREATE UNIQUE INDEX log_event_id_idx ON log (event_id) WHERE event_id IS NOT NULL;
CREATE INDEX audit_step_event_id_idx ON audit_step (event_id) WHERE event_id IS NOT NULL;

ALTER TABLE document
    ALTER COLUMN file_name TYPE TEXT;

CREATE SEQUENCE IF NOT EXISTS hibernate_sequence START WITH 1 INCREMENT BY 1;

CREATE TABLE IF NOT EXISTS config
(
    id BIGINT NOT NULL,
    CONSTRAINT pk_config PRIMARY KEY (id)
);

CREATE TABLE IF NOT EXISTS config_mapping_filters_groups
(
    config_id                  BIGINT       NOT NULL,
    mapping_filters_groups     TEXT,
    mapping_filters_groups_key VARCHAR(255) NOT NULL,
    CONSTRAINT pk_config_mappingfiltersgroups PRIMARY KEY (config_id, mapping_filters_groups_key),
    CONSTRAINT fk_config_mappingfiltersgroups_on_config FOREIGN KEY (config_id) REFERENCES config (id)
);

CREATE TABLE IF NOT EXISTS config_mapping_groups_roles
(
    config_id                BIGINT       NOT NULL,
    mapping_groups_roles     TEXT,
    mapping_groups_roles_key VARCHAR(255) NOT NULL,
    CONSTRAINT pk_config_mappinggroupsroles PRIMARY KEY (config_id, mapping_groups_roles_key),
    CONSTRAINT fk_config_mappinggroupsroles_on_config FOREIGN KEY (config_id) REFERENCES config (id)
);

DO $$
DECLARE
    target_config_id BIGINT;
    config_count BIGINT;
    conflicting_group VARCHAR(255);
BEGIN
    LOCK TABLE config, config_mapping_filters_groups, config_mapping_groups_roles
        IN SHARE ROW EXCLUSIVE MODE;

    SELECT count(*), min(id) INTO config_count, target_config_id FROM config;
    IF config_count > 1 THEN
        RAISE EXCEPTION 'Ambiguous config: expected at most one row, found %', config_count;
    END IF;

    IF to_regclass('mapping_filters_groups') IS NOT NULL
       OR to_regclass('mapping_groups_roles') IS NOT NULL THEN
        IF target_config_id IS NULL THEN
            target_config_id := nextval('hibernate_sequence');
            INSERT INTO config (id) VALUES (target_config_id)
                ON CONFLICT (id) DO NOTHING;
        END IF;

        IF to_regclass('mapping_filters_groups') IS NOT NULL THEN
            LOCK TABLE mapping_filters_groups IN SHARE ROW EXCLUSIVE MODE;
            IF EXISTS (SELECT 1 FROM mapping_filters_groups WHERE groupe IS NULL OR query IS NULL) THEN
                RAISE EXCEPTION 'Invalid mappings in mapping_filters_groups: groupe and query must not be null';
            END IF;

            SELECT groupe INTO conflicting_group
            FROM mapping_filters_groups
            GROUP BY groupe
            HAVING count(DISTINCT query) > 1
            ORDER BY groupe
            LIMIT 1;
            IF FOUND THEN
                RAISE EXCEPTION 'Conflicting legacy mappings in mapping_filters_groups for group %', conflicting_group;
            END IF;

            SELECT legacy.groupe INTO conflicting_group
            FROM mapping_filters_groups legacy
            JOIN config_mapping_filters_groups current_mapping
                ON current_mapping.config_id = target_config_id
                AND current_mapping.mapping_filters_groups_key = legacy.groupe
            WHERE current_mapping.mapping_filters_groups IS DISTINCT FROM legacy.query
            ORDER BY legacy.groupe
            LIMIT 1;
            IF FOUND THEN
                RAISE EXCEPTION 'Conflicting existing mappings in config_mapping_filters_groups for group %', conflicting_group;
            END IF;

            INSERT INTO config_mapping_filters_groups
                (config_id, mapping_filters_groups_key, mapping_filters_groups)
            SELECT DISTINCT target_config_id, groupe, query
            FROM mapping_filters_groups
            ON CONFLICT (config_id, mapping_filters_groups_key) DO NOTHING;
        END IF;

        IF to_regclass('mapping_groups_roles') IS NOT NULL THEN
            LOCK TABLE mapping_groups_roles IN SHARE ROW EXCLUSIVE MODE;
            IF EXISTS (SELECT 1 FROM mapping_groups_roles WHERE groupe IS NULL OR role IS NULL) THEN
                RAISE EXCEPTION 'Invalid mappings in mapping_groups_roles: groupe and role must not be null';
            END IF;

            SELECT groupe INTO conflicting_group
            FROM mapping_groups_roles
            GROUP BY groupe
            HAVING count(DISTINCT role) > 1
            ORDER BY groupe
            LIMIT 1;
            IF FOUND THEN
                RAISE EXCEPTION 'Conflicting legacy mappings in mapping_groups_roles for group %', conflicting_group;
            END IF;

            SELECT legacy.groupe INTO conflicting_group
            FROM mapping_groups_roles legacy
            JOIN config_mapping_groups_roles current_mapping
                ON current_mapping.config_id = target_config_id
                AND current_mapping.mapping_groups_roles_key = legacy.groupe
            WHERE current_mapping.mapping_groups_roles IS DISTINCT FROM legacy.role
            ORDER BY legacy.groupe
            LIMIT 1;
            IF FOUND THEN
                RAISE EXCEPTION 'Conflicting existing mappings in config_mapping_groups_roles for group %', conflicting_group;
            END IF;

            INSERT INTO config_mapping_groups_roles
                (config_id, mapping_groups_roles_key, mapping_groups_roles)
            SELECT DISTINCT target_config_id, groupe, role
            FROM mapping_groups_roles
            ON CONFLICT (config_id, mapping_groups_roles_key) DO NOTHING;
        END IF;
    END IF;
END $$;

DROP TABLE IF EXISTS mapping_filters_groups;
DROP TABLE IF EXISTS mapping_groups_roles;

ALTER TABLE sign_request_params
    ADD COLUMN IF NOT EXISTS sign_request_id BIGINT;

CREATE INDEX IF NOT EXISTS idx_sign_request_params_draft_sign_request_id
    ON sign_request_params (sign_request_id);

DO $migration$
BEGIN
    IF NOT EXISTS (
        SELECT 1
        FROM pg_constraint constraint_info
        JOIN pg_attribute column_info
            ON column_info.attrelid = constraint_info.conrelid
            AND column_info.attnum = ANY (constraint_info.conkey)
        WHERE constraint_info.conrelid = 'sign_request_params'::regclass
          AND constraint_info.confrelid = 'sign_request'::regclass
          AND constraint_info.contype = 'f'
          AND column_info.attname = 'sign_request_id'
    ) THEN
        ALTER TABLE sign_request_params
            ADD CONSTRAINT fk_sign_request_params_draft_sign_request
                FOREIGN KEY (sign_request_id) REFERENCES sign_request (id) ON DELETE CASCADE;
    END IF;
END;
$migration$;

CREATE TABLE IF NOT EXISTS recipient_draft_sign_request_params
(
    recipient_id                 BIGINT NOT NULL,
    draft_sign_request_params_id BIGINT NOT NULL
);

DO $migration$
BEGIN
    IF NOT EXISTS (
        SELECT 1
        FROM pg_constraint
        WHERE conrelid = 'recipient_draft_sign_request_params'::regclass
          AND contype = 'p'
    ) THEN
        ALTER TABLE recipient_draft_sign_request_params
            ADD CONSTRAINT pk_recipient_draft_sign_request_params
                PRIMARY KEY (recipient_id, draft_sign_request_params_id);
    END IF;

    IF NOT EXISTS (
        SELECT 1
        FROM pg_constraint constraint_info
        JOIN pg_attribute column_info
            ON column_info.attrelid = constraint_info.conrelid
            AND column_info.attnum = ANY (constraint_info.conkey)
        WHERE constraint_info.conrelid = 'recipient_draft_sign_request_params'::regclass
          AND constraint_info.contype = 'u'
          AND cardinality(constraint_info.conkey) = 1
          AND column_info.attname = 'draft_sign_request_params_id'
    ) THEN
        ALTER TABLE recipient_draft_sign_request_params
            ADD CONSTRAINT uc_recipient_draft_sign_request_params
                UNIQUE (draft_sign_request_params_id);
    END IF;

    IF NOT EXISTS (
        SELECT 1
        FROM pg_constraint constraint_info
        JOIN pg_attribute column_info
            ON column_info.attrelid = constraint_info.conrelid
            AND column_info.attnum = ANY (constraint_info.conkey)
        WHERE constraint_info.conrelid = 'recipient_draft_sign_request_params'::regclass
          AND constraint_info.confrelid = 'recipient'::regclass
          AND constraint_info.contype = 'f'
          AND column_info.attname = 'recipient_id'
    ) THEN
        ALTER TABLE recipient_draft_sign_request_params
            ADD CONSTRAINT fk_recipient_draft_params_recipient
                FOREIGN KEY (recipient_id) REFERENCES recipient (id);
    END IF;

    IF NOT EXISTS (
        SELECT 1
        FROM pg_constraint constraint_info
        JOIN pg_attribute column_info
            ON column_info.attrelid = constraint_info.conrelid
            AND column_info.attnum = ANY (constraint_info.conkey)
        WHERE constraint_info.conrelid = 'recipient_draft_sign_request_params'::regclass
          AND constraint_info.confrelid = 'sign_request_params'::regclass
          AND constraint_info.contype = 'f'
          AND column_info.attname = 'draft_sign_request_params_id'
    ) THEN
        ALTER TABLE recipient_draft_sign_request_params
            ADD CONSTRAINT fk_recipient_draft_params_sign_request_params
                FOREIGN KEY (draft_sign_request_params_id) REFERENCES sign_request_params (id) ON DELETE CASCADE;
    END IF;
END;
$migration$;

CREATE INDEX IF NOT EXISTS idx_recipient_draft_sign_request_params_recipient_id
    ON recipient_draft_sign_request_params (recipient_id);

ALTER TABLE live_workflow_step
    ADD COLUMN IF NOT EXISTS auto_sign_status BOOLEAN;

ALTER TABLE audit_step ADD COLUMN IF NOT EXISTS proof_issuer VARCHAR(255);
ALTER TABLE audit_step ADD COLUMN IF NOT EXISTS digest_algorithm VARCHAR(255);
ALTER TABLE audit_step ADD COLUMN IF NOT EXISTS digest_scope VARCHAR(255);
ALTER TABLE audit_step ADD COLUMN IF NOT EXISTS revision_length BIGINT;
ALTER TABLE audit_step ADD COLUMN IF NOT EXISTS proof_version INTEGER;

ALTER TABLE log ADD COLUMN IF NOT EXISTS proof_issuer VARCHAR(255);
ALTER TABLE log ADD COLUMN IF NOT EXISTS digest_algorithm VARCHAR(255);
ALTER TABLE log ADD COLUMN IF NOT EXISTS digest_scope VARCHAR(255);
ALTER TABLE log ADD COLUMN IF NOT EXISTS revision_length BIGINT;
ALTER TABLE log ADD COLUMN IF NOT EXISTS proof_version INTEGER;

ALTER TABLE sign_book
    ADD COLUMN IF NOT EXISTS expire_date TIMESTAMP(6) WITHOUT TIME ZONE;

CREATE INDEX IF NOT EXISTS idx_sign_book_pending_expire_date
    ON sign_book (expire_date)
    WHERE status = 'pending' AND (deleted IS NULL OR deleted = false);

ALTER TABLE sign_book DROP CONSTRAINT IF EXISTS sign_book_status_check;
ALTER TABLE sign_book ADD CONSTRAINT sign_book_status_check
    CHECK (status IN ('uploading', 'draft', 'pending', 'checked', 'signed', 'refused',
                      'expired', 'deleted', 'completed', 'exported', 'archived', 'cleaned'));

ALTER TABLE sign_request DROP CONSTRAINT IF EXISTS sign_request_status_check;
ALTER TABLE sign_request ADD CONSTRAINT sign_request_status_check
    CHECK (status IN ('uploading', 'draft', 'pending', 'checked', 'signed', 'refused',
                      'expired', 'deleted', 'completed', 'exported', 'archived', 'cleaned'));

ALTER TABLE data DROP CONSTRAINT IF EXISTS data_status_check;
ALTER TABLE data ADD CONSTRAINT data_status_check
    CHECK (status IN ('uploading', 'draft', 'pending', 'checked', 'signed', 'refused',
                      'expired', 'deleted', 'completed', 'exported', 'archived', 'cleaned'));

ALTER TABLE workflow
    ADD COLUMN IF NOT EXISTS nb_days_before_expire INTEGER;

CREATE TABLE IF NOT EXISTS data_draft
(
    id BIGINT NOT NULL PRIMARY KEY,
    recipient_id BIGINT NOT NULL REFERENCES recipient (id) ON DELETE CASCADE,
    sign_request_id BIGINT NOT NULL REFERENCES sign_request (id) ON DELETE CASCADE,
    CONSTRAINT uc_data_draft_recipient_sign_request UNIQUE (recipient_id, sign_request_id)
);

CREATE INDEX IF NOT EXISTS idx_data_draft_sign_request_id ON data_draft (sign_request_id);

CREATE TABLE IF NOT EXISTS data_draft_datas
(
    data_draft_id BIGINT NOT NULL REFERENCES data_draft (id) ON DELETE CASCADE,
    datas_key VARCHAR(255) NOT NULL,
    datas TEXT,
    PRIMARY KEY (data_draft_id, datas_key)
);

-- Additive migration: legacy requests keep their existing document selection.
ALTER TABLE sign_request ADD COLUMN IF NOT EXISTS workflow_pass INTEGER;
ALTER TABLE log ADD COLUMN IF NOT EXISTS workflow_pass INTEGER;

CREATE TABLE IF NOT EXISTS sign_request_checkpoint (
    id BIGINT NOT NULL PRIMARY KEY,
    sign_request_id BIGINT NOT NULL REFERENCES sign_request(id),
    step_id BIGINT NOT NULL,
    workflow_pass INTEGER NOT NULL,
    has_form_data BOOLEAN,
    CONSTRAINT uc_sign_request_checkpoint_step_pass UNIQUE (sign_request_id, step_id, workflow_pass)
);
CREATE TABLE IF NOT EXISTS sign_request_checkpoint_documents (
    checkpoint_id BIGINT NOT NULL REFERENCES sign_request_checkpoint(id),
    document_id BIGINT NOT NULL UNIQUE REFERENCES document(id),
    document_order INTEGER NOT NULL,
    PRIMARY KEY (checkpoint_id, document_order)
);
CREATE TABLE IF NOT EXISTS sign_request_checkpoint_data (
    checkpoint_id BIGINT NOT NULL REFERENCES sign_request_checkpoint(id),
    field_name VARCHAR(255) NOT NULL,
    field_value TEXT,
    PRIMARY KEY (checkpoint_id, field_name)
);
CREATE TABLE IF NOT EXISTS sign_request_active_documents (
    sign_request_id BIGINT NOT NULL REFERENCES sign_request(id),
    document_id BIGINT NOT NULL REFERENCES document(id),
    document_order INTEGER NOT NULL,
    PRIMARY KEY (sign_request_id, document_order)
);

ALTER TABLE workflow_step
    ADD COLUMN IF NOT EXISTS force_sign_request_params_id BIGINT;

DO $migration$
BEGIN
    IF NOT EXISTS (
        SELECT 1
        FROM pg_constraint constraint_info
        JOIN pg_attribute column_info
            ON column_info.attrelid = constraint_info.conrelid
            AND column_info.attnum = ANY (constraint_info.conkey)
        WHERE constraint_info.conrelid = 'workflow_step'::regclass
          AND constraint_info.contype = 'u'
          AND cardinality(constraint_info.conkey) = 1
          AND column_info.attname = 'force_sign_request_params_id'
    ) THEN
        ALTER TABLE workflow_step
            ADD CONSTRAINT uc_workflow_step_force_sign_request_params
                UNIQUE (force_sign_request_params_id);
    END IF;

    IF NOT EXISTS (
        SELECT 1
        FROM pg_constraint constraint_info
        JOIN pg_attribute column_info
            ON column_info.attrelid = constraint_info.conrelid
            AND column_info.attnum = ANY (constraint_info.conkey)
        WHERE constraint_info.conrelid = 'workflow_step'::regclass
          AND constraint_info.confrelid = 'sign_request_params'::regclass
          AND constraint_info.contype = 'f'
          AND column_info.attname = 'force_sign_request_params_id'
    ) THEN
        ALTER TABLE workflow_step
            ADD CONSTRAINT fk_workflow_step_force_sign_request_params
                FOREIGN KEY (force_sign_request_params_id) REFERENCES sign_request_params (id);
    END IF;
END;
$migration$;

-- No historical backfill: notification tracking starts with newly queued messages.
CREATE TABLE IF NOT EXISTS sign_request_comment_read_state (
    id BIGINT NOT NULL PRIMARY KEY,
    sign_request_id BIGINT NOT NULL REFERENCES sign_request(id) ON DELETE CASCADE,
    user_id BIGINT NOT NULL REFERENCES user_account(id) ON DELETE CASCADE,
    last_acknowledged_comment_id BIGINT NOT NULL DEFAULT 0,
    notification_due_at TIMESTAMP,
    CONSTRAINT uc_sign_request_comment_read_state UNIQUE (sign_request_id, user_id)
);

CREATE INDEX IF NOT EXISTS idx_sign_request_comment_notification_due
    ON sign_request_comment_read_state(notification_due_at);

-- Section: personal_properties
CREATE TABLE IF NOT EXISTS user_personal_properties
(
    user_id BIGINT NOT NULL,
    property_key VARCHAR(255) NOT NULL,
    property_value VARCHAR(255) NOT NULL,
    PRIMARY KEY (user_id, property_key),
    CONSTRAINT fk_user_personal_properties_user FOREIGN KEY (user_id) REFERENCES user_account (id)
);

-- Section: form_document_upload
ALTER TABLE form
    ADD COLUMN IF NOT EXISTS require_document_upload BOOLEAN NOT NULL DEFAULT FALSE;

-- Section: request_tags
ALTER TABLE tag
    ADD COLUMN IF NOT EXISTS available_for_requests BOOLEAN NOT NULL DEFAULT FALSE;

CREATE TABLE IF NOT EXISTS sign_book_tags (
    sign_book_id BIGINT NOT NULL,
    tags_id BIGINT NOT NULL,
    CONSTRAINT uk_sign_book_tags UNIQUE (sign_book_id, tags_id),
    CONSTRAINT fk_sign_book_tags_sign_book FOREIGN KEY (sign_book_id) REFERENCES sign_book (id),
    CONSTRAINT fk_sign_book_tags_tag FOREIGN KEY (tags_id) REFERENCES tag (id)
);

CREATE INDEX IF NOT EXISTS idx_sign_book_tags_tag ON sign_book_tags (tags_id);

-- Section: tag_parent_index
CREATE INDEX IF NOT EXISTS idx_tag_parent ON tag (parent_tag_id);

-- Section: share_previous_signbooks
ALTER TABLE user_share
    ADD COLUMN IF NOT EXISTS include_previous_sign_books BOOLEAN NOT NULL DEFAULT FALSE;

-- Section: oidc_attributes
-- Additive compatibility with the AFPI 1.37.29 patch: existing rows are kept.
CREATE TABLE IF NOT EXISTS user_oidc_attributes
(
    user_id BIGINT NOT NULL,
    attribute_key VARCHAR(255) NOT NULL,
    attribute_value VARCHAR(1000),
    PRIMARY KEY (user_id, attribute_key),
    CONSTRAINT fk_user_oidc_attributes_user FOREIGN KEY (user_id) REFERENCES user_account (id)
);

ALTER TABLE user_account DROP CONSTRAINT IF EXISTS user_account_user_type_check;

UPDATE user_account SET user_type = 'oidc' WHERE user_type = 'azuread';
UPDATE field SET ext_value_service_name = 'oidc' WHERE ext_value_service_name = 'azuread';
UPDATE field SET search_service_name = 'oidc' WHERE search_service_name = 'azuread';

ALTER TABLE user_account ADD CONSTRAINT user_account_user_type_check
    CHECK (user_type IN ('ldap', 'shib', 'external', 'system', 'group', 'oidc'));

-- Section: separate_sign_book_trash_and_activity_dates
ALTER TABLE sign_book ADD COLUMN IF NOT EXISTS delete_date TIMESTAMP(6) WITHOUT TIME ZONE;

UPDATE sign_book
SET delete_date = update_date
WHERE deleted IS TRUE AND delete_date IS NULL AND update_date IS NOT NULL;

WITH activity AS (
    SELECT sr.parent_sign_book_id AS sign_book_id, max(a.date) AS activity_date
    FROM sign_request_recipient_has_signed rhs
    JOIN action a ON a.id = rhs.recipient_has_signed_id
    JOIN sign_request sr ON sr.id = rhs.sign_request_id
    WHERE a.action_type = 'signed' AND a.date IS NOT NULL
    GROUP BY sr.parent_sign_book_id

    UNION ALL

    SELECT sr.parent_sign_book_id, max(coalesce(l.occurred_at, l.log_date))
    FROM log l
    JOIN sign_request sr ON sr.id = l.sign_request_id
    WHERE (l.scope_type = 'SIGN_REQUEST' OR (l.scope_type IS NULL AND l.action NOT LIKE 'signBookLight : %'))
      AND coalesce(l.outcome, l.return_code) IN ('SUCCESS', 'SUCCES')
      AND (
          l.event_type IN ('SIGNATURE_APPLIED', 'VISA_APPLIED')
          OR (l.event_type IS NULL AND l.action IN ('Signature', 'Visa'))
          OR ((l.event_type = 'STEP_CHANGED' OR l.event_type IS NULL)
              AND l.final_status = 'draft'
              AND (l.action LIKE 'Reprise de l’étape %'
                   OR l.action LIKE 'Resuming from step %'
                   OR l.action LIKE 'Reanudación de la etapa %'))
      )
    GROUP BY sr.parent_sign_book_id

    UNION ALL

    -- These events give the step that actually started. Generic STEP_CHANGED events
    -- also describe incomplete requests and edits to the step configuration.
    SELECT l.sign_request_id, max(coalesce(l.occurred_at, l.log_date))
    FROM log l
    WHERE (l.scope_type = 'SIGN_BOOK' OR l.scope_type IS NULL)
      AND (l.event_type = 'REQUEST_SENT' OR l.event_type IS NULL)
      AND coalesce(l.outcome, l.return_code) IN ('SUCCESS', 'SUCCES')
      AND l.action ~ '^signBookLight : Circuit démarré pour signature de l''étape ([2-9]|[1-9][0-9]+)$'
    GROUP BY l.sign_request_id
), latest_activity AS (
    SELECT sign_book_id, max(activity_date) AS activity_date
    FROM activity
    GROUP BY sign_book_id
), backfill AS (
    SELECT sb.id, greatest(latest_activity.activity_date, sb.end_date, sb.create_date) AS activity_date
    FROM sign_book sb
    LEFT JOIN latest_activity ON latest_activity.sign_book_id = sb.id
)
UPDATE sign_book sb
SET update_date = backfill.activity_date
FROM backfill
WHERE sb.id = backfill.id
  AND sb.update_date IS DISTINCT FROM backfill.activity_date;

-- Section: visibility_overrides
ALTER TABLE config ADD COLUMN IF NOT EXISTS hide_wizard BOOLEAN;
ALTER TABLE config ADD COLUMN IF NOT EXISTS hide_send_sign_request BOOLEAN;
ALTER TABLE config ADD COLUMN IF NOT EXISTS hide_wizard_except_roles TEXT;
ALTER TABLE config ADD COLUMN IF NOT EXISTS hide_auto_sign_except_roles TEXT;
ALTER TABLE config ADD COLUMN IF NOT EXISTS hide_send_sign_except_roles TEXT;

-- Section: upload_and_reminder_overrides
ALTER TABLE config ADD COLUMN IF NOT EXISTS pdf_only BOOLEAN;
ALTER TABLE config ADD COLUMN IF NOT EXISTS hours_before_refresh_notif INTEGER;

-- Section: document_settings_overrides
ALTER TABLE config ADD COLUMN IF NOT EXISTS application_email TEXT;
ALTER TABLE config ADD COLUMN IF NOT EXISTS naming_template TEXT;
ALTER TABLE config ADD COLUMN IF NOT EXISTS naming_template_archive TEXT;
ALTER TABLE config ADD COLUMN IF NOT EXISTS signed_suffix TEXT;
ALTER TABLE config ADD COLUMN IF NOT EXISTS file_name_spaces_replace_by TEXT;
ALTER TABLE config ADD COLUMN IF NOT EXISTS default_font_size INTEGER;
ALTER TABLE config ADD COLUMN IF NOT EXISTS signature_extra_line_height_factor REAL;

-- Section: archive_and_retention_overrides
ALTER TABLE config ADD COLUMN IF NOT EXISTS archive_uri TEXT;
ALTER TABLE config ADD COLUMN IF NOT EXISTS delay_before_cleaning INTEGER;
ALTER TABLE config ADD COLUMN IF NOT EXISTS delay_before_anonymization INTEGER;
ALTER TABLE config ADD COLUMN IF NOT EXISTS trash_keep_delay INTEGER;
ALTER TABLE config ADD COLUMN IF NOT EXISTS documents_history_delay INTEGER;

-- Section: seal_and_external_access_overrides
ALTER TABLE config ADD COLUMN IF NOT EXISTS seal_all_docs BOOLEAN;
ALTER TABLE config ADD COLUMN IF NOT EXISTS seal_authorized_for_signed_files BOOLEAN;
ALTER TABLE config ADD COLUMN IF NOT EXISTS sms_required BOOLEAN;
ALTER TABLE config ADD COLUMN IF NOT EXISTS user_can_change_phone BOOLEAN;
ALTER TABLE config ADD COLUMN IF NOT EXISTS otp_validity INTEGER;

ALTER TABLE otp ADD COLUMN IF NOT EXISTS validity_minutes INTEGER;
ALTER TABLE otp ADD COLUMN IF NOT EXISTS sms_required BOOLEAN;
ALTER TABLE otp ADD COLUMN IF NOT EXISTS user_can_change_phone BOOLEAN;

-- Section: user_favorites
CREATE TABLE IF NOT EXISTS user_favorite_workflow
(
    user_id BIGINT NOT NULL REFERENCES user_account (id) ON DELETE CASCADE,
    workflow_id BIGINT NOT NULL REFERENCES workflow (id) ON DELETE CASCADE,
    PRIMARY KEY (user_id, workflow_id)
);

CREATE INDEX IF NOT EXISTS idx_user_favorite_workflow_workflow_id ON user_favorite_workflow (workflow_id);

CREATE TABLE IF NOT EXISTS user_favorite_form
(
    user_id BIGINT NOT NULL REFERENCES user_account (id) ON DELETE CASCADE,
    form_id BIGINT NOT NULL REFERENCES form (id) ON DELETE CASCADE,
    PRIMARY KEY (user_id, form_id)
);

CREATE INDEX IF NOT EXISTS idx_user_favorite_form_form_id ON user_favorite_form (form_id);

-- The legacy map keys are the ordinals of UiParams.favoriteWorkflows and UiParams.favoriteForms.
WITH legacy_favorites AS (
    SELECT p.user_id, p.ui_params_key,
           CASE WHEN item.value ~ '^[+-]?0*[0-9]{1,19}$' THEN item.value::NUMERIC END AS favorite_id
    FROM user_ui_params p
    CROSS JOIN LATERAL regexp_split_to_table(p.ui_params, ',') AS item(value)
    WHERE p.ui_params_key IN (7, 8)
), workflow_favorites AS (
    INSERT INTO user_favorite_workflow (user_id, workflow_id)
    SELECT p.user_id, w.id
    FROM legacy_favorites p
    JOIN workflow w ON w.id = CASE
        WHEN p.favorite_id BETWEEN -9223372036854775808 AND 9223372036854775807 THEN p.favorite_id::BIGINT
    END
    WHERE p.ui_params_key = 7
    ON CONFLICT DO NOTHING
)
INSERT INTO user_favorite_form (user_id, form_id)
SELECT p.user_id, f.id
FROM legacy_favorites p
JOIN form f ON f.id = CASE
    WHEN p.favorite_id BETWEEN -9223372036854775808 AND 9223372036854775807 THEN p.favorite_id::BIGINT
END
WHERE p.ui_params_key = 8
ON CONFLICT DO NOTHING;

-- Section: otp_external_auths
ALTER TABLE recipient ADD COLUMN IF NOT EXISTS allowed_external_auths VARCHAR(255);
ALTER TABLE otp ADD COLUMN IF NOT EXISTS allowed_external_auths VARCHAR(255);
ALTER TABLE otp ADD COLUMN IF NOT EXISTS revoked BOOLEAN NOT NULL DEFAULT FALSE;

-- Section: annotation_stroke_width
ALTER TABLE sign_request_params ADD COLUMN IF NOT EXISTS stroke_width REAL;

-- Section: message_title
ALTER TABLE message ADD COLUMN IF NOT EXISTS title VARCHAR(255);

-- Section: legacy_schema_completion
ALTER TABLE config ADD COLUMN IF NOT EXISTS hide_wizard_workflow BOOLEAN;

CREATE TABLE IF NOT EXISTS dss_client_device
(
    id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    device_id VARCHAR(64) NOT NULL,
    display_name VARCHAR(255),
    hostname VARCHAR(255),
    os VARCHAR(255),
    client_version VARCHAR(64),
    secret_hash VARCHAR(128) NOT NULL,
    status VARCHAR(32) NOT NULL,
    created_date TIMESTAMP(6) WITHOUT TIME ZONE,
    last_seen_date TIMESTAMP(6) WITHOUT TIME ZONE,
    revoked_date TIMESTAMP(6) WITHOUT TIME ZONE,
    revoked_reason VARCHAR(255),
    CONSTRAINT pk_dss_client_device PRIMARY KEY (id),
    CONSTRAINT uc_dss_client_device_deviceid UNIQUE (device_id),
    CONSTRAINT fk_dss_client_device_on_user FOREIGN KEY (user_id) REFERENCES user_account (id)
);

CREATE TABLE IF NOT EXISTS dss_client_pairing_code
(
    id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    code_hash VARCHAR(128) NOT NULL,
    created_date TIMESTAMP(6) WITHOUT TIME ZONE,
    expires_date TIMESTAMP(6) WITHOUT TIME ZONE,
    consumed_date TIMESTAMP(6) WITHOUT TIME ZONE,
    consumed BOOLEAN NOT NULL,
    device_id BIGINT,
    CONSTRAINT pk_dss_client_pairing_code PRIMARY KEY (id),
    CONSTRAINT uc_dss_client_pairing_code_codehash UNIQUE (code_hash),
    CONSTRAINT fk_dss_client_pairing_code_on_user FOREIGN KEY (user_id) REFERENCES user_account (id),
    CONSTRAINT fk_dss_client_pairing_code_on_device FOREIGN KEY (device_id) REFERENCES dss_client_device (id)
);

CREATE UNIQUE INDEX IF NOT EXISTS idx_dss_client_device_device_id ON dss_client_device (device_id);
CREATE INDEX IF NOT EXISTS idx_dss_client_device_user_status ON dss_client_device (user_id, status);
CREATE UNIQUE INDEX IF NOT EXISTS idx_dss_client_pairing_code_hash ON dss_client_pairing_code (code_hash);
CREATE INDEX IF NOT EXISTS idx_dss_client_pairing_code_user ON dss_client_pairing_code (user_id);
