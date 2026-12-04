CREATE SEQUENCE IF NOT EXISTS hibernate_sequence START WITH 1 INCREMENT BY 1;

CREATE SEQUENCE IF NOT EXISTS revinfo_seq START WITH 1 INCREMENT BY 50;

CREATE TABLE action
(
    id          BIGINT NOT NULL,
    action_type VARCHAR(255),
    date        TIMESTAMP(6) WITHOUT TIME ZONE,
    user_ip     VARCHAR(255),
    CONSTRAINT pk_action PRIMARY KEY (id)
);

CREATE TABLE appli_version
(
    id                         BIGINT NOT NULL,
    esup_signature_version     VARCHAR(255),
    stop_check_seal_certificat BOOLEAN,
    CONSTRAINT pk_appliversion PRIMARY KEY (id)
);

CREATE TABLE audit_step
(
    id                     BIGINT NOT NULL,
    login                  VARCHAR(255),
    name                   VARCHAR(255),
    firstname              VARCHAR(255),
    email                  VARCHAR(255),
    page                   INTEGER,
    posx                   INTEGER,
    posy                   INTEGER,
    sign_id                TEXT,
    time_stamp_id          TEXT,
    sign_certificat        TEXT,
    time_stamp_certificat  TEXT,
    time_stamp_date        TIMESTAMP(6) WITHOUT TIME ZONE,
    all_scrolled           BOOLEAN,
    sign_request_params_id BIGINT,
    CONSTRAINT pk_auditstep PRIMARY KEY (id)
);

CREATE TABLE audit_step_authentication_details
(
    audit_step_id              BIGINT       NOT NULL,
    authentication_details     TEXT,
    authentication_details_key VARCHAR(255) NOT NULL,
    CONSTRAINT pk_auditstep_authenticationdetails PRIMARY KEY (audit_step_id, authentication_details_key)
);

CREATE TABLE audit_trail
(
    id                 BIGINT NOT NULL,
    token              VARCHAR(255),
    document_id        VARCHAR(255),
    document_name      VARCHAR(255),
    document_type      VARCHAR(255),
    document_size      BIGINT,
    document_check_sum VARCHAR(255),
    CONSTRAINT pk_audittrail PRIMARY KEY (id)
);

CREATE TABLE audit_trail_audit_steps
(
    audit_trail_id BIGINT NOT NULL,
    audit_steps_id BIGINT NOT NULL
);

CREATE TABLE big_file
(
    id          BIGINT NOT NULL,
    binary_file OID,
    CONSTRAINT pk_bigfile PRIMARY KEY (id)
);

CREATE TABLE certificat
(
    id          BIGINT NOT NULL,
    keystore_id BIGINT,
    password    VARCHAR(255),
    create_date TIMESTAMP(6) WITHOUT TIME ZONE,
    expire_date TIMESTAMP(6) WITHOUT TIME ZONE,
    CONSTRAINT pk_certificat PRIMARY KEY (id)
);

CREATE TABLE certificat_roles
(
    certificat_id BIGINT NOT NULL,
    roles         VARCHAR(255)
);

CREATE TABLE comment
(
    id           BIGINT NOT NULL,
    create_by_id BIGINT,
    create_date  TIMESTAMP(6) WITHOUT TIME ZONE,
    text         TEXT,
    page_number  INTEGER,
    step_number  INTEGER,
    posx         INTEGER,
    posy         INTEGER,
    sign_width   INTEGER,
    sign_height  INTEGER,
    is_postit    BOOLEAN,
    postit_color VARCHAR(255),
    refuse       BOOLEAN,
    CONSTRAINT pk_comment PRIMARY KEY (id)
);

CREATE TABLE config
(
    id                   BIGINT NOT NULL,
    hide_auto_sign       BOOLEAN,
    hide_wizard_workflow BOOLEAN,
    CONSTRAINT pk_config PRIMARY KEY (id)
);

CREATE TABLE config_group_mapping_spel
(
    config_id              BIGINT       NOT NULL,
    group_mapping_spel     TEXT,
    group_mapping_spel_key VARCHAR(255) NOT NULL,
    CONSTRAINT pk_config_groupmappingspel PRIMARY KEY (config_id, group_mapping_spel_key)
);

CREATE TABLE config_mapping_filters_groups
(
    config_id                  BIGINT       NOT NULL,
    mapping_filters_groups     TEXT,
    mapping_filters_groups_key VARCHAR(255) NOT NULL,
    CONSTRAINT pk_config_mappingfiltersgroups PRIMARY KEY (config_id, mapping_filters_groups_key)
);

CREATE TABLE config_mapping_groups_roles
(
    config_id                BIGINT       NOT NULL,
    mapping_groups_roles     TEXT,
    mapping_groups_roles_key VARCHAR(255) NOT NULL,
    CONSTRAINT pk_config_mappinggroupsroles PRIMARY KEY (config_id, mapping_groups_roles_key)
);

CREATE TABLE data
(
    id           BIGINT NOT NULL,
    form_id      BIGINT,
    form_name    VARCHAR(255),
    form_version INTEGER,
    name         VARCHAR(255),
    create_by_id BIGINT,
    update_by_id BIGINT,
    create_date  TIMESTAMP(6) WITHOUT TIME ZONE,
    update_date  TIMESTAMP(6) WITHOUT TIME ZONE,
    status       VARCHAR(255),
    sign_book_id BIGINT,
    CONSTRAINT pk_data PRIMARY KEY (id)
);

CREATE TABLE data_datas
(
    data_id   BIGINT       NOT NULL,
    datas     TEXT,
    datas_key VARCHAR(255) NOT NULL,
    CONSTRAINT pk_data_datas PRIMARY KEY (data_id, datas_key)
);

CREATE TABLE document
(
    id           BIGINT NOT NULL,
    file_name    VARCHAR(255),
    size         BIGINT,
    nb_pages     BIGINT,
    parent_id    BIGINT,
    content_type VARCHAR(255),
    pdfa_check   VARCHAR(255),
    create_by_id BIGINT,
    create_date  TIMESTAMP(6) WITHOUT TIME ZONE,
    big_file_id  BIGINT,
    CONSTRAINT pk_document PRIMARY KEY (id)
);

CREATE TABLE dss_client_device
(
    id             BIGINT       NOT NULL,
    user_id        BIGINT       NOT NULL,
    device_id      VARCHAR(64)  NOT NULL,
    display_name   VARCHAR(255),
    hostname       VARCHAR(255),
    os             VARCHAR(255),
    client_version VARCHAR(64),
    secret_hash    VARCHAR(128) NOT NULL,
    status         VARCHAR(32)  NOT NULL,
    created_date   TIMESTAMP(6) WITHOUT TIME ZONE,
    last_seen_date TIMESTAMP(6) WITHOUT TIME ZONE,
    revoked_date   TIMESTAMP(6) WITHOUT TIME ZONE,
    revoked_reason VARCHAR(255),
    CONSTRAINT pk_dss_client_device PRIMARY KEY (id)
);

CREATE TABLE dss_client_pairing_code
(
    id            BIGINT       NOT NULL,
    user_id       BIGINT       NOT NULL,
    code_hash     VARCHAR(128) NOT NULL,
    created_date  TIMESTAMP(6) WITHOUT TIME ZONE,
    expires_date  TIMESTAMP(6) WITHOUT TIME ZONE,
    consumed_date TIMESTAMP(6) WITHOUT TIME ZONE,
    consumed      BOOLEAN      NOT NULL,
    device_id     BIGINT,
    CONSTRAINT pk_dss_client_pairing_code PRIMARY KEY (id)
);

CREATE TABLE field
(
    id                     BIGINT NOT NULL,
    name                   VARCHAR(255),
    description            VARCHAR(255),
    label                  VARCHAR(255),
    fill_order             INTEGER,
    top_pos                INTEGER,
    left_pos               INTEGER,
    page                   INTEGER,
    required               BOOLEAN,
    read_only              BOOLEAN,
    step_zero              BOOLEAN,
    ext_value_service_name VARCHAR(255),
    ext_value_type         VARCHAR(255),
    ext_value_return       VARCHAR(255),
    search_service_name    VARCHAR(255),
    search_type            VARCHAR(255),
    search_return          VARCHAR(255),
    type                   VARCHAR(255),
    favorisable            BOOLEAN,
    CONSTRAINT pk_field PRIMARY KEY (id)
);

CREATE TABLE field_propertie
(
    id       BIGINT NOT NULL,
    user_id  BIGINT,
    field_id BIGINT,
    CONSTRAINT pk_fieldpropertie PRIMARY KEY (id)
);

CREATE TABLE field_propertie_favorites
(
    field_propertie_id BIGINT       NOT NULL,
    favorites          TIMESTAMP(6) WITHOUT TIME ZONE,
    favorites_key      VARCHAR(255) NOT NULL,
    CONSTRAINT pk_fieldpropertie_favorites PRIMARY KEY (field_propertie_id, favorites_key)
);

CREATE TABLE field_workflow_steps
(
    field_id          BIGINT NOT NULL,
    workflow_steps_id BIGINT NOT NULL
);

CREATE TABLE form
(
    id             BIGINT NOT NULL,
    title          VARCHAR(255),
    name           VARCHAR(255),
    description    VARCHAR(500),
    message        TEXT,
    manager_role   VARCHAR(255),
    workflow_id    BIGINT,
    pre_fill_type  VARCHAR(255),
    public_usage   BOOLEAN,
    hide_button    BOOLEAN,
    pdf_display    BOOLEAN,
    active_version BOOLEAN,
    deleted        BOOLEAN,
    document_id    BIGINT,
    action         TEXT,
    is_featured    BOOLEAN,
    CONSTRAINT pk_form PRIMARY KEY (id)
);

CREATE TABLE form_authorized_share_types
(
    form_id                BIGINT NOT NULL,
    authorized_share_types SMALLINT
);

CREATE TABLE form_fields
(
    form_id      BIGINT  NOT NULL,
    fields_id    BIGINT  NOT NULL,
    fields_order INTEGER NOT NULL,
    CONSTRAINT pk_form_fields PRIMARY KEY (form_id, fields_order)
);

CREATE TABLE form_managers
(
    form_id  BIGINT NOT NULL,
    managers VARCHAR(255)
);

CREATE TABLE form_roles
(
    form_id BIGINT NOT NULL,
    roles   VARCHAR(255)
);

CREATE TABLE live_workflow
(
    id              BIGINT NOT NULL,
    title           VARCHAR(255),
    current_step_id BIGINT,
    workflow_id     BIGINT,
    CONSTRAINT pk_liveworkflow PRIMARY KEY (id)
);

CREATE TABLE live_workflow_live_workflow_steps
(
    live_workflow_id          BIGINT  NOT NULL,
    live_workflow_steps_id    BIGINT  NOT NULL,
    live_workflow_steps_order INTEGER NOT NULL,
    CONSTRAINT pk_liveworkflow_liveworkflowsteps PRIMARY KEY (live_workflow_id, live_workflow_steps_order)
);

CREATE TABLE live_workflow_step
(
    id                          BIGINT       NOT NULL,
    description                 VARCHAR(255),
    all_sign_to_complete        BOOLEAN,
    attachment_alert            BOOLEAN,
    attachment_require          BOOLEAN,
    repeatable                  BOOLEAN,
    repeatable_sign_type        VARCHAR(255),
    multi_sign                  BOOLEAN,
    single_sign_with_annotation BOOLEAN,
    auto_sign                   BOOLEAN,
    seal_visa                   BOOLEAN,
    sign_type                   VARCHAR(255) NOT NULL,
    min_sign_level              VARCHAR(255),
    max_sign_level              VARCHAR(255),
    convert_topdfa              BOOLEAN,
    workflow_step_id            BIGINT,
    CONSTRAINT pk_liveworkflowstep PRIMARY KEY (id)
);

CREATE TABLE live_workflow_step_recipients
(
    live_workflow_step_id BIGINT NOT NULL,
    recipients_id         BIGINT NOT NULL
);

CREATE TABLE live_workflow_step_sign_request_params
(
    live_workflow_step_id  BIGINT NOT NULL,
    sign_request_params_id BIGINT NOT NULL
);

CREATE TABLE live_workflow_targets
(
    live_workflow_id BIGINT NOT NULL,
    targets_id       BIGINT NOT NULL,
    CONSTRAINT pk_liveworkflow_targets PRIMARY KEY (live_workflow_id, targets_id)
);

CREATE TABLE log
(
    id                 BIGINT NOT NULL,
    sign_request_token VARCHAR(255),
    subject            TEXT,
    workflow_name      VARCHAR(255),
    log_date           TIMESTAMP(6) WITHOUT TIME ZONE,
    eppn               VARCHAR(255),
    eppn_for           VARCHAR(255),
    action             VARCHAR(255),
    initial_status     VARCHAR(255),
    final_status       VARCHAR(255),
    return_code        VARCHAR(255),
    ip                 VARCHAR(255),
    comment            TEXT,
    page_number        INTEGER,
    posx               INTEGER,
    posy               INTEGER,
    step_number        INTEGER,
    sign_request_id    BIGINT,
    CONSTRAINT pk_log PRIMARY KEY (id)
);

CREATE TABLE message
(
    id       BIGINT NOT NULL,
    end_date TIMESTAMP(6) WITHOUT TIME ZONE,
    text     TEXT,
    CONSTRAINT pk_message PRIMARY KEY (id)
);

CREATE TABLE message_users
(
    message_id BIGINT NOT NULL,
    users_id   BIGINT NOT NULL
);

CREATE TABLE nexu_signature
(
    id                   BIGINT NOT NULL,
    sign_request_id      BIGINT,
    signing_date         TIMESTAMP(6) WITHOUT TIME ZONE,
    signature_form       VARCHAR(255),
    signature_level      VARCHAR(255),
    container_type       VARCHAR(255),
    digest_algorithm     VARCHAR(255),
    certificate          BYTEA,
    encryption_algorithm VARCHAR(255),
    signature_value      BYTEA,
    CONSTRAINT pk_nexusignature PRIMARY KEY (id)
);

CREATE TABLE nexu_signature_certificate_chain
(
    nexu_signature_id BIGINT NOT NULL,
    certificate_chain BYTEA
);

CREATE TABLE nexu_signature_document_to_sign
(
    nexu_signature_id   BIGINT NOT NULL,
    document_to_sign_id BIGINT NOT NULL
);

CREATE TABLE otp
(
    id           BIGINT NOT NULL,
    signature    BOOLEAN,
    url_id       VARCHAR(255),
    phone_number VARCHAR(255),
    user_id      BIGINT,
    password     VARCHAR(255),
    sign_book_id BIGINT,
    create_date  TIMESTAMP(6) WITHOUT TIME ZONE,
    sms_sended   BOOLEAN,
    tries        INTEGER,
    force_sms    BOOLEAN,
    CONSTRAINT pk_otp PRIMARY KEY (id)
);

CREATE TABLE recipient
(
    id      BIGINT NOT NULL,
    user_id BIGINT,
    signed  BOOLEAN,
    CONSTRAINT pk_recipient PRIMARY KEY (id)
);

CREATE TABLE report
(
    id      BIGINT NOT NULL,
    date    TIMESTAMP(6) WITHOUT TIME ZONE,
    user_id BIGINT,
    CONSTRAINT pk_report PRIMARY KEY (id)
);

CREATE TABLE report_sign_request_report_status_map
(
    report_id                          BIGINT NOT NULL,
    sign_request_report_status_map     SMALLINT,
    sign_request_report_status_map_key BIGINT NOT NULL,
    CONSTRAINT pk_report_signrequestreportstatusmap PRIMARY KEY (report_id, sign_request_report_status_map_key)
);

CREATE TABLE revchanges
(
    rev        BIGINT NOT NULL,
    entityname VARCHAR(255)
);

CREATE TABLE revinfo
(
    rev      BIGINT NOT NULL,
    revtstmp BIGINT,
    CONSTRAINT pk_revinfo PRIMARY KEY (rev)
);

CREATE TABLE sign_book
(
    id                  BIGINT NOT NULL,
    subject             TEXT,
    workflow_name       VARCHAR(255),
    name                VARCHAR(255),
    title               VARCHAR(255),
    description         TEXT,
    create_date         TIMESTAMP(6) WITHOUT TIME ZONE,
    create_by_id        BIGINT,
    deleted             BOOLEAN,
    archive_status      VARCHAR(255),
    update_date         TIMESTAMP(6) WITHOUT TIME ZONE,
    update_by           VARCHAR(255),
    status              VARCHAR(255),
    live_workflow_id    BIGINT,
    force_all_docs_sign BOOLEAN,
    end_date            TIMESTAMP(6) WITHOUT TIME ZONE,
    last_notif_date     TIMESTAMP(6) WITHOUT TIME ZONE,
    last_otp            VARCHAR(255),
    CONSTRAINT pk_signbook PRIMARY KEY (id)
);

CREATE TABLE sign_book_hided_by
(
    sign_book_id BIGINT NOT NULL,
    hided_by_id  BIGINT NOT NULL,
    CONSTRAINT pk_signbook_hidedby PRIMARY KEY (sign_book_id, hided_by_id)
);

CREATE TABLE sign_book_sign_requests
(
    sign_book_id        BIGINT  NOT NULL,
    sign_requests_id    BIGINT  NOT NULL,
    sign_requests_order INTEGER NOT NULL,
    CONSTRAINT pk_signbook_signrequests PRIMARY KEY (sign_book_id, sign_requests_order)
);

CREATE TABLE sign_book_team
(
    sign_book_id BIGINT NOT NULL,
    team_id      BIGINT NOT NULL,
    CONSTRAINT pk_signbook_team PRIMARY KEY (sign_book_id, team_id)
);

CREATE TABLE sign_book_viewers
(
    sign_book_id BIGINT NOT NULL,
    viewers_id   BIGINT NOT NULL,
    CONSTRAINT pk_signbook_viewers PRIMARY KEY (sign_book_id, viewers_id)
);

CREATE TABLE sign_request
(
    id                           BIGINT NOT NULL,
    token                        VARCHAR(255),
    title                        VARCHAR(255),
    create_date                  TIMESTAMP(6) WITHOUT TIME ZONE,
    create_by_id                 BIGINT,
    deleted                      BOOLEAN,
    archive_status               VARCHAR(255),
    exported_documenturi         TEXT,
    documents_history_id         BIGINT,
    status                       VARCHAR(255),
    parent_sign_book_id          BIGINT NOT NULL,
    cloned_from_id               BIGINT,
    warning_readed               BOOLEAN,
    audit_trail_id               BIGINT,
    clean_documents_history_date TIMESTAMP(6) WITHOUT TIME ZONE,
    CONSTRAINT pk_signrequest PRIMARY KEY (id)
);

CREATE TABLE sign_request_attachments
(
    sign_request_id   BIGINT  NOT NULL,
    attachments_id    BIGINT  NOT NULL,
    attachments_order INTEGER NOT NULL,
    CONSTRAINT pk_signrequest_attachments PRIMARY KEY (sign_request_id, attachments_order)
);

CREATE TABLE sign_request_comments
(
    sign_request_id BIGINT  NOT NULL,
    comments_id     BIGINT  NOT NULL,
    comments_order  INTEGER NOT NULL,
    CONSTRAINT pk_signrequest_comments PRIMARY KEY (sign_request_id, comments_order)
);

CREATE TABLE sign_request_links
(
    sign_request_id BIGINT NOT NULL,
    links           VARCHAR(255)
);

CREATE TABLE sign_request_original_documents
(
    sign_request_id          BIGINT  NOT NULL,
    original_documents_id    BIGINT  NOT NULL,
    original_documents_order INTEGER NOT NULL,
    CONSTRAINT pk_signrequest_originaldocuments PRIMARY KEY (sign_request_id, original_documents_order)
);

CREATE TABLE sign_request_params
(
    id                      BIGINT NOT NULL,
    pd_signature_field_name VARCHAR(255),
    sign_image_number       INTEGER,
    sign_page_number        INTEGER,
    sign_document_number    INTEGER,
    sign_width              INTEGER,
    sign_height             INTEGER,
    x_pos                   INTEGER,
    y_pos                   INTEGER,
    rotate                  INTEGER,
    extra_text              VARCHAR(255),
    is_extra_text           BOOLEAN,
    add_watermark           BOOLEAN,
    all_pages               BOOLEAN,
    add_image               BOOLEAN,
    add_extra               BOOLEAN,
    extra_type              BOOLEAN,
    extra_name              BOOLEAN,
    extra_date              BOOLEAN,
    extra_on_top            BOOLEAN,
    text_part               VARCHAR(255),
    sign_scale              FLOAT,
    red                     INTEGER,
    green                   INTEGER,
    blue                    INTEGER,
    font_size               INTEGER,
    restore_extra           BOOLEAN,
    recipient_id            BIGINT,
    CONSTRAINT pk_sign_request_params PRIMARY KEY (id)
);

CREATE TABLE sign_request_recipient_has_signed
(
    sign_request_id          BIGINT NOT NULL,
    recipient_has_signed_id  BIGINT NOT NULL,
    recipient_has_signed_key BIGINT NOT NULL,
    CONSTRAINT pk_signrequest_recipienthassigned PRIMARY KEY (sign_request_id, recipient_has_signed_key)
);

CREATE TABLE sign_request_sign_request_params
(
    sign_request_id           BIGINT  NOT NULL,
    sign_request_params_id    BIGINT  NOT NULL,
    sign_request_params_order INTEGER NOT NULL,
    CONSTRAINT pk_signrequest_signrequestparams PRIMARY KEY (sign_request_id, sign_request_params_order)
);

CREATE TABLE sign_request_signed_documents
(
    sign_request_id        BIGINT  NOT NULL,
    signed_documents_id    BIGINT  NOT NULL,
    signed_documents_order INTEGER NOT NULL,
    CONSTRAINT pk_signrequest_signeddocuments PRIMARY KEY (sign_request_id, signed_documents_order)
);

CREATE TABLE sign_request_viewed_by
(
    sign_request_id BIGINT NOT NULL,
    viewed_by_id    BIGINT NOT NULL,
    CONSTRAINT pk_signrequest_viewedby PRIMARY KEY (sign_request_id, viewed_by_id)
);

CREATE TABLE tag
(
    id            BIGINT NOT NULL,
    name          VARCHAR(255),
    color         VARCHAR(255),
    parent_tag_id BIGINT,
    CONSTRAINT pk_tag PRIMARY KEY (id)
);

CREATE TABLE target
(
    id              BIGINT NOT NULL,
    target_uri      VARCHAR(255),
    target_ok       BOOLEAN,
    send_document   BOOLEAN,
    send_report     BOOLEAN,
    send_attachment BOOLEAN,
    send_zip        BOOLEAN,
    nb_retry        INTEGER,
    CONSTRAINT pk_target PRIMARY KEY (id)
);

CREATE TABLE user_account
(
    id                              BIGINT       NOT NULL,
    name                            VARCHAR(255),
    firstname                       VARCHAR(255),
    eppn                            VARCHAR(255) NOT NULL,
    email                           VARCHAR(255) NOT NULL,
    phone                           VARCHAR(255),
    form_messages                   VARCHAR(255),
    user_type                       VARCHAR(255),
    default_sign_image_number       INTEGER,
    keystore_id                     BIGINT,
    email_alert_frequency           VARCHAR(255),
    email_alert_hour                INTEGER,
    email_alert_day                 VARCHAR(255),
    last_send_alert_date            TIMESTAMP(6) WITHOUT TIME ZONE,
    replace_by_user_id              BIGINT,
    replace_begin_date              TIMESTAMP(6) WITHOUT TIME ZONE,
    replace_end_date                TIMESTAMP(6) WITHOUT TIME ZONE,
    favorite_sign_request_params_id BIGINT,
    return_to_home_after_sign       BOOLEAN,
    force_sms                       BOOLEAN,
    access_token                    VARCHAR(255),
    CONSTRAINT pk_user_account PRIMARY KEY (id)
);

CREATE TABLE user_account_sign_images
(
    user_id           BIGINT  NOT NULL,
    sign_images_id    BIGINT  NOT NULL,
    sign_images_order INTEGER NOT NULL,
    CONSTRAINT pk_user_account_signimages PRIMARY KEY (user_id, sign_images_order)
);

CREATE TABLE user_managers_roles
(
    user_id        BIGINT NOT NULL,
    managers_roles VARCHAR(255)
);

CREATE TABLE user_propertie
(
    id      BIGINT NOT NULL,
    user_id BIGINT,
    CONSTRAINT pk_userpropertie PRIMARY KEY (id)
);

CREATE TABLE user_propertie_favorites
(
    user_propertie_id BIGINT NOT NULL,
    favorites         TIMESTAMP(6) WITHOUT TIME ZONE,
    favorites_key     BIGINT NOT NULL,
    CONSTRAINT pk_userpropertie_favorites PRIMARY KEY (user_propertie_id, favorites_key)
);

CREATE TABLE user_roles
(
    user_id BIGINT NOT NULL,
    roles   VARCHAR(255)
);

CREATE TABLE user_share
(
    id                    BIGINT NOT NULL,
    user_id               BIGINT,
    sign_with_own_sign    BOOLEAN,
    force_transmit_emails BOOLEAN,
    form_id               BIGINT,
    workflow_id           BIGINT,
    all_sign_requests     BOOLEAN,
    begin_date            TIMESTAMP(6) WITHOUT TIME ZONE,
    end_date              TIMESTAMP(6) WITHOUT TIME ZONE,
    create_date           TIMESTAMP(6) WITHOUT TIME ZONE,
    CONSTRAINT pk_usershare PRIMARY KEY (id)
);

CREATE TABLE user_share_share_types
(
    user_share_id BIGINT NOT NULL,
    share_types   SMALLINT
);

CREATE TABLE user_share_to_users
(
    to_users_id   BIGINT NOT NULL,
    user_share_id BIGINT NOT NULL
);

CREATE TABLE user_transmitted_sign_request_ids
(
    user_id                      BIGINT NOT NULL,
    transmitted_sign_request_ids BIGINT
);

CREATE TABLE user_ui_params
(
    user_id       BIGINT       NOT NULL,
    ui_params     VARCHAR(255) NOT NULL,
    ui_params_key SMALLINT     NOT NULL,
    CONSTRAINT pk_user_ui_params PRIMARY KEY (user_id, ui_params_key)
);

CREATE TABLE workflow
(
    id                                    BIGINT NOT NULL,
    token                                 VARCHAR(255),
    name                                  VARCHAR(255),
    description                           VARCHAR(255),
    message                               TEXT,
    disable_email_alerts                  BOOLEAN,
    mail_from                             VARCHAR(255),
    counter                               INTEGER,
    create_date                           TIMESTAMP(6) WITHOUT TIME ZONE,
    create_by_id                          BIGINT,
    update_date                           TIMESTAMP(6) WITHOUT TIME ZONE,
    update_by                             VARCHAR(255),
    manager_role                          VARCHAR(255),
    public_usage                          BOOLEAN,
    scan_pdf_metadatas                    BOOLEAN,
    send_alert_to_all_recipients          BOOLEAN,
    documents_source_uri                  VARCHAR(255),
    unzip                                 BOOLEAN,
    forbid_downloads_before_end           BOOLEAN,
    from_code                             BOOLEAN,
    naming_template                       VARCHAR(255),
    target_naming_template                VARCHAR(255),
    owner_system                          BOOLEAN,
    disable_delete_by_creator             BOOLEAN,
    disable_update_by_creator             BOOLEAN,
    authorize_replay_by_creator           BOOLEAN,
    seal_at_end                           BOOLEAN,
    sign_request_params_detection_pattern VARCHAR(255),
    external_can_edit                     BOOLEAN,
    external_can_edit_attachments         BOOLEAN,
    external_can_reader_attachments       BOOLEAN,
    external_can_reader_annotations       BOOLEAN,
    disable_sidebar_for_external          BOOLEAN,
    authorize_clone                       BOOLEAN,
    start_archive_date                    TIMESTAMP(6) WITHOUT TIME ZONE,
    archive_target                        VARCHAR(255),
    is_featured                           BOOLEAN,
    CONSTRAINT pk_workflow PRIMARY KEY (id)
);

CREATE TABLE workflow_authorized_share_types
(
    workflow_id            BIGINT NOT NULL,
    authorized_share_types SMALLINT
);

CREATE TABLE workflow_dashboard_roles
(
    workflow_id     BIGINT NOT NULL,
    dashboard_roles VARCHAR(255)
);

CREATE TABLE workflow_external_auths
(
    workflow_id    BIGINT NOT NULL,
    external_auths VARCHAR(255)
);

CREATE TABLE workflow_managers
(
    workflow_id BIGINT NOT NULL,
    managers    VARCHAR(255)
);

CREATE TABLE workflow_roles
(
    workflow_id BIGINT NOT NULL,
    roles       VARCHAR(255)
);

CREATE TABLE workflow_shared_to_users
(
    workflow_id        BIGINT NOT NULL,
    shared_to_users_id BIGINT NOT NULL
);

CREATE TABLE workflow_step
(
    id                          BIGINT       NOT NULL,
    name                        VARCHAR(255),
    description                 VARCHAR(255),
    max_recipients              INTEGER,
    changeable                  BOOLEAN,
    repeatable                  BOOLEAN,
    repeatable_sign_type        VARCHAR(255),
    all_sign_to_complete        BOOLEAN,
    attachment_alert            BOOLEAN,
    attachment_require          BOOLEAN,
    multi_sign                  BOOLEAN,
    single_sign_with_annotation BOOLEAN,
    auto_sign                   BOOLEAN,
    seal_visa                   BOOLEAN,
    certificat_id               BIGINT,
    seal_certificat_name        VARCHAR(255),
    sign_type                   VARCHAR(255) NOT NULL,
    min_sign_level              VARCHAR(255),
    max_sign_level              VARCHAR(255),
    CONSTRAINT pk_workflowstep PRIMARY KEY (id)
);

CREATE TABLE workflow_step_sign_request_params
(
    workflow_step_id       BIGINT NOT NULL,
    sign_request_params_id BIGINT NOT NULL
);

CREATE TABLE workflow_step_users
(
    workflow_step_id BIGINT NOT NULL,
    users_id         BIGINT NOT NULL,
    CONSTRAINT pk_workflowstep_users PRIMARY KEY (workflow_step_id, users_id)
);

CREATE TABLE workflow_tags
(
    workflow_id BIGINT NOT NULL,
    tags_id     BIGINT NOT NULL
);

CREATE TABLE workflow_targets
(
    workflow_id BIGINT NOT NULL,
    targets_id  BIGINT NOT NULL
);

CREATE TABLE workflow_viewers
(
    workflow_id BIGINT NOT NULL,
    viewers_id  BIGINT NOT NULL
);

CREATE TABLE workflow_workflow_steps
(
    workflow_id          BIGINT  NOT NULL,
    workflow_steps_id    BIGINT  NOT NULL,
    workflow_steps_order INTEGER NOT NULL,
    CONSTRAINT pk_workflow_workflowsteps PRIMARY KEY (workflow_id, workflow_steps_order)
);

CREATE TABLE ws_access_token
(
    id                 BIGINT NOT NULL,
    app_name           VARCHAR(255),
    token              VARCHAR(255),
    public_access      BOOLEAN,
    create_signrequest BOOLEAN,
    read_signrequest   BOOLEAN,
    update_signrequest BOOLEAN,
    CONSTRAINT pk_wsaccesstoken PRIMARY KEY (id)
);

CREATE TABLE ws_access_token_workflows
(
    workflows_id       BIGINT NOT NULL,
    ws_access_token_id BIGINT NOT NULL,
    CONSTRAINT pk_ws_access_token_workflows PRIMARY KEY (workflows_id, ws_access_token_id)
);

ALTER TABLE audit_trail_audit_steps
    ADD CONSTRAINT uc_audit_trail_audit_steps_auditsteps UNIQUE (audit_steps_id);

ALTER TABLE audit_trail
    ADD CONSTRAINT uc_audittrail_token UNIQUE (token);

ALTER TABLE dss_client_device
    ADD CONSTRAINT uc_dss_client_device_deviceid UNIQUE (device_id);

ALTER TABLE dss_client_pairing_code
    ADD CONSTRAINT uc_dss_client_pairing_code_codehash UNIQUE (code_hash);

ALTER TABLE live_workflow_live_workflow_steps
    ADD CONSTRAINT uc_live_workflow_live_workflow_steps_liveworkflowsteps UNIQUE (live_workflow_steps_id);

ALTER TABLE live_workflow_step_recipients
    ADD CONSTRAINT uc_live_workflow_step_recipients_recipients UNIQUE (recipients_id);

ALTER TABLE live_workflow_targets
    ADD CONSTRAINT uc_live_workflow_targets_targets UNIQUE (targets_id);

ALTER TABLE nexu_signature_document_to_sign
    ADD CONSTRAINT uc_nexu_signature_document_to_sign_documenttosign UNIQUE (document_to_sign_id);

ALTER TABLE sign_book_sign_requests
    ADD CONSTRAINT uc_sign_book_sign_requests_signrequests UNIQUE (sign_requests_id);

ALTER TABLE sign_request_attachments
    ADD CONSTRAINT uc_sign_request_attachments_attachments UNIQUE (attachments_id);

ALTER TABLE sign_request_comments
    ADD CONSTRAINT uc_sign_request_comments_comments UNIQUE (comments_id);

ALTER TABLE sign_request_original_documents
    ADD CONSTRAINT uc_sign_request_original_documents_originaldocuments UNIQUE (original_documents_id);

ALTER TABLE sign_request_recipient_has_signed
    ADD CONSTRAINT uc_sign_request_recipient_has_signed_recipienthassigned UNIQUE (recipient_has_signed_id);

ALTER TABLE sign_request_sign_request_params
    ADD CONSTRAINT uc_sign_request_sign_request_params_signrequestparams UNIQUE (sign_request_params_id);

ALTER TABLE sign_request_signed_documents
    ADD CONSTRAINT uc_sign_request_signed_documents_signeddocuments UNIQUE (signed_documents_id);

ALTER TABLE sign_request
    ADD CONSTRAINT uc_signrequest_token UNIQUE (token);

ALTER TABLE user_account
    ADD CONSTRAINT uc_user_account_email UNIQUE (email);

ALTER TABLE user_account
    ADD CONSTRAINT uc_user_account_eppn UNIQUE (eppn);

ALTER TABLE user_account
    ADD CONSTRAINT uc_user_account_phone UNIQUE (phone);

ALTER TABLE user_account_sign_images
    ADD CONSTRAINT uc_user_account_sign_images_signimages UNIQUE (sign_images_id);

ALTER TABLE workflow_targets
    ADD CONSTRAINT uc_workflow_targets_targets UNIQUE (targets_id);

ALTER TABLE workflow
    ADD CONSTRAINT uc_workflow_token UNIQUE (token);

ALTER TABLE workflow_workflow_steps
    ADD CONSTRAINT uc_workflow_workflow_steps_workflowsteps UNIQUE (workflow_steps_id);

ALTER TABLE ws_access_token
    ADD CONSTRAINT uc_wsaccesstoken_token UNIQUE (token);

CREATE INDEX idx_action_action_type ON action (action_type);

CREATE UNIQUE INDEX idx_dss_client_device_device_id ON dss_client_device (device_id);

CREATE INDEX idx_dss_client_device_user_status ON dss_client_device (user_id, status);

CREATE UNIQUE INDEX idx_dss_client_pairing_code_hash ON dss_client_pairing_code (code_hash);

CREATE INDEX idx_recipient_has_signed_recipient_has_signed_key ON sign_request_recipient_has_signed (recipient_has_signed_key);

CREATE INDEX idx_rhs_key_sign_request_action ON sign_request_recipient_has_signed (recipient_has_signed_key, sign_request_id, recipient_has_signed_id);

CREATE INDEX idx_sb_create_date ON sign_book (create_date);

CREATE INDEX idx_sb_create_date_status ON sign_book (create_date, status, deleted);

CREATE INDEX idx_sb_deleted ON sign_book (deleted);

CREATE INDEX idx_sb_status_deleted ON sign_book (status, deleted);

CREATE INDEX idx_sb_status_deleted_create_date ON sign_book (status, deleted, create_date);

CREATE INDEX idx_sb_workflow_name ON sign_book (workflow_name);

CREATE INDEX idx_sign_book_sign_requests_sign_book_id_order ON sign_book_sign_requests (sign_book_id, sign_requests_order);

CREATE INDEX idx_sign_request_recipient_has_signed_sign_request_id_key ON sign_request_recipient_has_signed (sign_request_id, recipient_has_signed_key);

CREATE INDEX idx_user_roles_role ON user_roles (roles);

CREATE INDEX idx_user_share_share_types_share_types ON user_share_share_types (share_types);

CREATE INDEX idx_user_transmitted_sign_request_id ON user_transmitted_sign_request_ids (transmitted_sign_request_ids);

CREATE INDEX log_sign_request_id ON log (sign_request_id);

CREATE INDEX sign_book_status ON sign_book (status);

CREATE INDEX sign_request_create_by_create_date ON sign_request (create_by_id, create_date);

CREATE INDEX sign_request_status_idx ON sign_request (status);

CREATE UNIQUE INDEX user_email ON user_account (email);

CREATE UNIQUE INDEX user_eppn ON user_account (eppn);

ALTER TABLE audit_step
    ADD CONSTRAINT FK_AUDITSTEP_ON_SIGNREQUESTPARAMS FOREIGN KEY (sign_request_params_id) REFERENCES sign_request_params (id);

ALTER TABLE certificat
    ADD CONSTRAINT FK_CERTIFICAT_ON_KEYSTORE FOREIGN KEY (keystore_id) REFERENCES document (id);

ALTER TABLE comment
    ADD CONSTRAINT FK_COMMENT_ON_CREATEBY FOREIGN KEY (create_by_id) REFERENCES user_account (id);

ALTER TABLE data
    ADD CONSTRAINT FK_DATA_ON_CREATEBY FOREIGN KEY (create_by_id) REFERENCES user_account (id);

ALTER TABLE data
    ADD CONSTRAINT FK_DATA_ON_FORM FOREIGN KEY (form_id) REFERENCES form (id);

ALTER TABLE data
    ADD CONSTRAINT FK_DATA_ON_SIGNBOOK FOREIGN KEY (sign_book_id) REFERENCES sign_book (id);

ALTER TABLE data
    ADD CONSTRAINT FK_DATA_ON_UPDATEBY FOREIGN KEY (update_by_id) REFERENCES user_account (id);

ALTER TABLE document
    ADD CONSTRAINT FK_DOCUMENT_ON_BIGFILE FOREIGN KEY (big_file_id) REFERENCES big_file (id);

ALTER TABLE document
    ADD CONSTRAINT FK_DOCUMENT_ON_CREATEBY FOREIGN KEY (create_by_id) REFERENCES user_account (id);

ALTER TABLE dss_client_device
    ADD CONSTRAINT FK_DSS_CLIENT_DEVICE_ON_USER FOREIGN KEY (user_id) REFERENCES user_account (id);

ALTER TABLE dss_client_pairing_code
    ADD CONSTRAINT FK_DSS_CLIENT_PAIRING_CODE_ON_DEVICE FOREIGN KEY (device_id) REFERENCES dss_client_device (id);

ALTER TABLE dss_client_pairing_code
    ADD CONSTRAINT FK_DSS_CLIENT_PAIRING_CODE_ON_USER FOREIGN KEY (user_id) REFERENCES user_account (id);

CREATE INDEX idx_dss_client_pairing_code_user ON dss_client_pairing_code (user_id);

ALTER TABLE field_propertie
    ADD CONSTRAINT FK_FIELDPROPERTIE_ON_FIELD FOREIGN KEY (field_id) REFERENCES field (id);

ALTER TABLE field_propertie
    ADD CONSTRAINT FK_FIELDPROPERTIE_ON_USER FOREIGN KEY (user_id) REFERENCES user_account (id);

ALTER TABLE form
    ADD CONSTRAINT FK_FORM_ON_DOCUMENT FOREIGN KEY (document_id) REFERENCES document (id);

ALTER TABLE form
    ADD CONSTRAINT FK_FORM_ON_WORKFLOW FOREIGN KEY (workflow_id) REFERENCES workflow (id);

ALTER TABLE live_workflow_step
    ADD CONSTRAINT FK_LIVEWORKFLOWSTEP_ON_WORKFLOWSTEP FOREIGN KEY (workflow_step_id) REFERENCES workflow_step (id);

ALTER TABLE live_workflow
    ADD CONSTRAINT FK_LIVEWORKFLOW_ON_CURRENTSTEP FOREIGN KEY (current_step_id) REFERENCES live_workflow_step (id);

ALTER TABLE live_workflow
    ADD CONSTRAINT FK_LIVEWORKFLOW_ON_WORKFLOW FOREIGN KEY (workflow_id) REFERENCES workflow (id);

CREATE INDEX idx_live_workflow_workflow_id ON live_workflow (workflow_id);

ALTER TABLE nexu_signature
    ADD CONSTRAINT FK_NEXUSIGNATURE_ON_SIGNREQUEST FOREIGN KEY (sign_request_id) REFERENCES sign_request (id);

ALTER TABLE otp
    ADD CONSTRAINT FK_OTP_ON_SIGNBOOK FOREIGN KEY (sign_book_id) REFERENCES sign_book (id);

ALTER TABLE otp
    ADD CONSTRAINT FK_OTP_ON_USER FOREIGN KEY (user_id) REFERENCES user_account (id);

ALTER TABLE recipient
    ADD CONSTRAINT FK_RECIPIENT_ON_USER FOREIGN KEY (user_id) REFERENCES user_account (id);

CREATE INDEX recipient_user_id ON recipient (user_id);

ALTER TABLE report
    ADD CONSTRAINT FK_REPORT_ON_USER FOREIGN KEY (user_id) REFERENCES user_account (id);

ALTER TABLE sign_book
    ADD CONSTRAINT FK_SIGNBOOK_ON_CREATEBY FOREIGN KEY (create_by_id) REFERENCES user_account (id);

CREATE INDEX sign_book_create_by ON sign_book (create_by_id);

ALTER TABLE sign_book
    ADD CONSTRAINT FK_SIGNBOOK_ON_LIVEWORKFLOW FOREIGN KEY (live_workflow_id) REFERENCES live_workflow (id);

CREATE INDEX sign_book_live_workflow ON sign_book (live_workflow_id);

ALTER TABLE sign_request
    ADD CONSTRAINT FK_SIGNREQUEST_ON_AUDITTRAIL FOREIGN KEY (audit_trail_id) REFERENCES audit_trail (id);

ALTER TABLE sign_request
    ADD CONSTRAINT FK_SIGNREQUEST_ON_CLONEDFROM FOREIGN KEY (cloned_from_id) REFERENCES sign_request (id);

ALTER TABLE sign_request
    ADD CONSTRAINT FK_SIGNREQUEST_ON_CREATEBY FOREIGN KEY (create_by_id) REFERENCES user_account (id);

ALTER TABLE sign_request
    ADD CONSTRAINT FK_SIGNREQUEST_ON_DOCUMENTSHISTORY FOREIGN KEY (documents_history_id) REFERENCES document (id);

ALTER TABLE sign_request
    ADD CONSTRAINT FK_SIGNREQUEST_ON_PARENTSIGNBOOK FOREIGN KEY (parent_sign_book_id) REFERENCES sign_book (id);

CREATE INDEX sign_request_parent_sign_book ON sign_request (parent_sign_book_id);

ALTER TABLE sign_request_params
    ADD CONSTRAINT FK_SIGN_REQUEST_PARAMS_ON_RECIPIENT FOREIGN KEY (recipient_id) REFERENCES recipient (id);

ALTER TABLE tag
    ADD CONSTRAINT FK_TAG_ON_PARENTTAG FOREIGN KEY (parent_tag_id) REFERENCES tag (id);

ALTER TABLE user_propertie
    ADD CONSTRAINT FK_USERPROPERTIE_ON_USER FOREIGN KEY (user_id) REFERENCES user_account (id);

CREATE INDEX user_properties_user ON user_propertie (user_id);

ALTER TABLE user_share
    ADD CONSTRAINT FK_USERSHARE_ON_FORM FOREIGN KEY (form_id) REFERENCES form (id);

CREATE INDEX idx_user_share_form_id ON user_share (form_id);

ALTER TABLE user_share
    ADD CONSTRAINT FK_USERSHARE_ON_USER FOREIGN KEY (user_id) REFERENCES user_account (id);

CREATE INDEX idx_user_share_user_id ON user_share (user_id);

ALTER TABLE user_share
    ADD CONSTRAINT FK_USERSHARE_ON_WORKFLOW FOREIGN KEY (workflow_id) REFERENCES workflow (id);

CREATE INDEX idx_user_share_workflow_id ON user_share (workflow_id);

ALTER TABLE user_account
    ADD CONSTRAINT FK_USER_ACCOUNT_ON_FAVORITESIGNREQUESTPARAMS FOREIGN KEY (favorite_sign_request_params_id) REFERENCES sign_request_params (id);

ALTER TABLE user_account
    ADD CONSTRAINT FK_USER_ACCOUNT_ON_KEYSTORE FOREIGN KEY (keystore_id) REFERENCES document (id);

ALTER TABLE user_account
    ADD CONSTRAINT FK_USER_ACCOUNT_ON_REPLACEBYUSER FOREIGN KEY (replace_by_user_id) REFERENCES user_account (id);

ALTER TABLE workflow_step
    ADD CONSTRAINT FK_WORKFLOWSTEP_ON_CERTIFICAT FOREIGN KEY (certificat_id) REFERENCES certificat (id);

ALTER TABLE workflow
    ADD CONSTRAINT FK_WORKFLOW_ON_CREATEBY FOREIGN KEY (create_by_id) REFERENCES user_account (id);

ALTER TABLE audit_step_authentication_details
    ADD CONSTRAINT fk_auditstep_authenticationdetails_on_audit_step FOREIGN KEY (audit_step_id) REFERENCES audit_step (id);

ALTER TABLE audit_trail_audit_steps
    ADD CONSTRAINT fk_audtraaudste_on_audit_step FOREIGN KEY (audit_steps_id) REFERENCES audit_step (id);

ALTER TABLE audit_trail_audit_steps
    ADD CONSTRAINT fk_audtraaudste_on_audit_trail FOREIGN KEY (audit_trail_id) REFERENCES audit_trail (id);

CREATE INDEX idx_audit_steps_audit_trail_id ON audit_trail_audit_steps (audit_trail_id);

ALTER TABLE certificat_roles
    ADD CONSTRAINT fk_certificat_roles_on_certificat FOREIGN KEY (certificat_id) REFERENCES certificat (id);

ALTER TABLE config_group_mapping_spel
    ADD CONSTRAINT fk_config_groupmappingspel_on_config FOREIGN KEY (config_id) REFERENCES config (id);

ALTER TABLE config_mapping_filters_groups
    ADD CONSTRAINT fk_config_mappingfiltersgroups_on_config FOREIGN KEY (config_id) REFERENCES config (id);

ALTER TABLE config_mapping_groups_roles
    ADD CONSTRAINT fk_config_mappinggroupsroles_on_config FOREIGN KEY (config_id) REFERENCES config (id);

ALTER TABLE data_datas
    ADD CONSTRAINT fk_data_datas_on_data FOREIGN KEY (data_id) REFERENCES data (id);

ALTER TABLE field_propertie_favorites
    ADD CONSTRAINT fk_fieldpropertie_favorites_on_field_propertie FOREIGN KEY (field_propertie_id) REFERENCES field_propertie (id);

ALTER TABLE field_workflow_steps
    ADD CONSTRAINT fk_fieworste_on_field FOREIGN KEY (field_id) REFERENCES field (id);

CREATE INDEX idx_workflow_steps_field_id ON field_workflow_steps (field_id);

ALTER TABLE field_workflow_steps
    ADD CONSTRAINT fk_fieworste_on_workflow_step FOREIGN KEY (workflow_steps_id) REFERENCES workflow_step (id);

ALTER TABLE form_fields
    ADD CONSTRAINT fk_forfie_on_field FOREIGN KEY (fields_id) REFERENCES field (id);

ALTER TABLE form_fields
    ADD CONSTRAINT fk_forfie_on_form FOREIGN KEY (form_id) REFERENCES form (id);

ALTER TABLE form_authorized_share_types
    ADD CONSTRAINT fk_form_authorizedsharetypes_on_form FOREIGN KEY (form_id) REFERENCES form (id);

ALTER TABLE form_managers
    ADD CONSTRAINT fk_form_managers_on_form FOREIGN KEY (form_id) REFERENCES form (id);

ALTER TABLE form_roles
    ADD CONSTRAINT fk_form_roles_on_form FOREIGN KEY (form_id) REFERENCES form (id);

ALTER TABLE live_workflow_live_workflow_steps
    ADD CONSTRAINT fk_livworlivworste_on_live_workflow FOREIGN KEY (live_workflow_id) REFERENCES live_workflow (id);

ALTER TABLE live_workflow_live_workflow_steps
    ADD CONSTRAINT fk_livworlivworste_on_live_workflow_step FOREIGN KEY (live_workflow_steps_id) REFERENCES live_workflow_step (id);

ALTER TABLE live_workflow_step_recipients
    ADD CONSTRAINT fk_livworsterec_on_live_workflow_step FOREIGN KEY (live_workflow_step_id) REFERENCES live_workflow_step (id);

CREATE INDEX idx_recipients_live_workflow_step_id ON live_workflow_step_recipients (live_workflow_step_id);

ALTER TABLE live_workflow_step_recipients
    ADD CONSTRAINT fk_livworsterec_on_recipient FOREIGN KEY (recipients_id) REFERENCES recipient (id);

ALTER TABLE live_workflow_step_sign_request_params
    ADD CONSTRAINT fk_livworstesigreqpar_on_live_workflow_step FOREIGN KEY (live_workflow_step_id) REFERENCES live_workflow_step (id);

ALTER TABLE live_workflow_step_sign_request_params
    ADD CONSTRAINT fk_livworstesigreqpar_on_sign_request_params FOREIGN KEY (sign_request_params_id) REFERENCES sign_request_params (id);

ALTER TABLE live_workflow_targets
    ADD CONSTRAINT fk_livwortar_on_live_workflow FOREIGN KEY (live_workflow_id) REFERENCES live_workflow (id);

CREATE INDEX idx_targets_live_workflow_id ON live_workflow_targets (live_workflow_id);

ALTER TABLE live_workflow_targets
    ADD CONSTRAINT fk_livwortar_on_target FOREIGN KEY (targets_id) REFERENCES target (id);

ALTER TABLE message_users
    ADD CONSTRAINT fk_mesuse_on_message FOREIGN KEY (message_id) REFERENCES message (id);

ALTER TABLE message_users
    ADD CONSTRAINT fk_mesuse_on_user FOREIGN KEY (users_id) REFERENCES user_account (id);

ALTER TABLE nexu_signature_document_to_sign
    ADD CONSTRAINT fk_nexsigdoctosig_on_document FOREIGN KEY (document_to_sign_id) REFERENCES document (id);

ALTER TABLE nexu_signature_document_to_sign
    ADD CONSTRAINT fk_nexsigdoctosig_on_nexu_signature FOREIGN KEY (nexu_signature_id) REFERENCES nexu_signature (id);

ALTER TABLE nexu_signature_certificate_chain
    ADD CONSTRAINT fk_nexusignature_certificatechain_on_nexu_signature FOREIGN KEY (nexu_signature_id) REFERENCES nexu_signature (id);

ALTER TABLE report_sign_request_report_status_map
    ADD CONSTRAINT fk_report_signrequestreportstatusmap_on_report FOREIGN KEY (report_id) REFERENCES report (id);

ALTER TABLE revchanges
    ADD CONSTRAINT fk_revchanges_on_default_tracking_modified_entities_changelog FOREIGN KEY (rev) REFERENCES revinfo (rev);

ALTER TABLE sign_book_hided_by
    ADD CONSTRAINT fk_sigboohidby_on_sign_book FOREIGN KEY (sign_book_id) REFERENCES sign_book (id);

CREATE INDEX idx_hided_by_sign_book_id ON sign_book_hided_by (sign_book_id);

ALTER TABLE sign_book_hided_by
    ADD CONSTRAINT fk_sigboohidby_on_user FOREIGN KEY (hided_by_id) REFERENCES user_account (id);

ALTER TABLE sign_book_sign_requests
    ADD CONSTRAINT fk_sigboosigreq_on_sign_book FOREIGN KEY (sign_book_id) REFERENCES sign_book (id);

ALTER TABLE sign_book_sign_requests
    ADD CONSTRAINT fk_sigboosigreq_on_sign_request FOREIGN KEY (sign_requests_id) REFERENCES sign_request (id);

ALTER TABLE sign_book_team
    ADD CONSTRAINT fk_sigbootea_on_sign_book FOREIGN KEY (sign_book_id) REFERENCES sign_book (id);

CREATE INDEX idx_team_sign_book_id ON sign_book_team (sign_book_id);

ALTER TABLE sign_book_team
    ADD CONSTRAINT fk_sigbootea_on_user FOREIGN KEY (team_id) REFERENCES user_account (id);

ALTER TABLE sign_book_viewers
    ADD CONSTRAINT fk_sigboovie_on_sign_book FOREIGN KEY (sign_book_id) REFERENCES sign_book (id);

ALTER TABLE sign_book_viewers
    ADD CONSTRAINT fk_sigboovie_on_user FOREIGN KEY (viewers_id) REFERENCES user_account (id);

ALTER TABLE sign_request_links
    ADD CONSTRAINT fk_signrequest_links_on_sign_request FOREIGN KEY (sign_request_id) REFERENCES sign_request (id);

ALTER TABLE sign_request_attachments
    ADD CONSTRAINT fk_sigreqatt_on_document FOREIGN KEY (attachments_id) REFERENCES document (id);

ALTER TABLE sign_request_attachments
    ADD CONSTRAINT fk_sigreqatt_on_sign_request FOREIGN KEY (sign_request_id) REFERENCES sign_request (id);

ALTER TABLE sign_request_comments
    ADD CONSTRAINT fk_sigreqcom_on_comment FOREIGN KEY (comments_id) REFERENCES comment (id);

ALTER TABLE sign_request_comments
    ADD CONSTRAINT fk_sigreqcom_on_sign_request FOREIGN KEY (sign_request_id) REFERENCES sign_request (id);

ALTER TABLE sign_request_original_documents
    ADD CONSTRAINT fk_sigreqoridoc_on_document FOREIGN KEY (original_documents_id) REFERENCES document (id);

ALTER TABLE sign_request_original_documents
    ADD CONSTRAINT fk_sigreqoridoc_on_sign_request FOREIGN KEY (sign_request_id) REFERENCES sign_request (id);

ALTER TABLE sign_request_recipient_has_signed
    ADD CONSTRAINT fk_sigreqrechassig_on_action FOREIGN KEY (recipient_has_signed_id) REFERENCES action (id);

ALTER TABLE sign_request_recipient_has_signed
    ADD CONSTRAINT fk_sigreqrechassig_on_sign_request FOREIGN KEY (sign_request_id) REFERENCES sign_request (id);

ALTER TABLE sign_request_signed_documents
    ADD CONSTRAINT fk_sigreqsigdoc_on_document FOREIGN KEY (signed_documents_id) REFERENCES document (id);

ALTER TABLE sign_request_signed_documents
    ADD CONSTRAINT fk_sigreqsigdoc_on_sign_request FOREIGN KEY (sign_request_id) REFERENCES sign_request (id);

ALTER TABLE sign_request_sign_request_params
    ADD CONSTRAINT fk_sigreqsigreqpar_on_sign_request FOREIGN KEY (sign_request_id) REFERENCES sign_request (id);

CREATE INDEX idx_sign_request_params_sign_request_id ON sign_request_sign_request_params (sign_request_id);

ALTER TABLE sign_request_sign_request_params
    ADD CONSTRAINT fk_sigreqsigreqpar_on_sign_request_params FOREIGN KEY (sign_request_params_id) REFERENCES sign_request_params (id);

ALTER TABLE sign_request_viewed_by
    ADD CONSTRAINT fk_sigreqvieby_on_sign_request FOREIGN KEY (sign_request_id) REFERENCES sign_request (id);

ALTER TABLE sign_request_viewed_by
    ADD CONSTRAINT fk_sigreqvieby_on_user FOREIGN KEY (viewed_by_id) REFERENCES user_account (id);

ALTER TABLE user_account_sign_images
    ADD CONSTRAINT fk_useaccsigima_on_document FOREIGN KEY (sign_images_id) REFERENCES document (id);

ALTER TABLE user_account_sign_images
    ADD CONSTRAINT fk_useaccsigima_on_user FOREIGN KEY (user_id) REFERENCES user_account (id);

ALTER TABLE user_managers_roles
    ADD CONSTRAINT fk_user_managersroles_on_user FOREIGN KEY (user_id) REFERENCES user_account (id);

ALTER TABLE user_roles
    ADD CONSTRAINT fk_user_roles_on_user FOREIGN KEY (user_id) REFERENCES user_account (id);

ALTER TABLE user_share_share_types
    ADD CONSTRAINT fk_user_share_share_types_on_user_share FOREIGN KEY (user_share_id) REFERENCES user_share (id);

CREATE INDEX idx_user_share_share_types_user_share_id ON user_share_share_types (user_share_id);

ALTER TABLE user_transmitted_sign_request_ids
    ADD CONSTRAINT fk_user_transmitted_sign_request_ids_on_user FOREIGN KEY (user_id) REFERENCES user_account (id);

ALTER TABLE user_ui_params
    ADD CONSTRAINT fk_user_ui_params_on_user FOREIGN KEY (user_id) REFERENCES user_account (id);

ALTER TABLE user_propertie_favorites
    ADD CONSTRAINT fk_userpropertie_favorites_on_user FOREIGN KEY (favorites_key) REFERENCES user_account (id);

ALTER TABLE user_propertie_favorites
    ADD CONSTRAINT fk_userpropertie_favorites_on_user_propertie FOREIGN KEY (user_propertie_id) REFERENCES user_propertie (id);

ALTER TABLE user_share_to_users
    ADD CONSTRAINT fk_useshatouse_on_user FOREIGN KEY (to_users_id) REFERENCES user_account (id);

CREATE INDEX idx_user_share_to_users_to_users_id ON user_share_to_users (to_users_id);

ALTER TABLE user_share_to_users
    ADD CONSTRAINT fk_useshatouse_on_user_share FOREIGN KEY (user_share_id) REFERENCES user_share (id);

CREATE INDEX idx_user_share_to_users_user_share_id ON user_share_to_users (user_share_id);

ALTER TABLE workflow_authorized_share_types
    ADD CONSTRAINT fk_workflow_authorizedsharetypes_on_workflow FOREIGN KEY (workflow_id) REFERENCES workflow (id);

ALTER TABLE workflow_dashboard_roles
    ADD CONSTRAINT fk_workflow_dashboardroles_on_workflow FOREIGN KEY (workflow_id) REFERENCES workflow (id);

ALTER TABLE workflow_external_auths
    ADD CONSTRAINT fk_workflow_externalauths_on_workflow FOREIGN KEY (workflow_id) REFERENCES workflow (id);

ALTER TABLE workflow_managers
    ADD CONSTRAINT fk_workflow_managers_on_workflow FOREIGN KEY (workflow_id) REFERENCES workflow (id);

ALTER TABLE workflow_roles
    ADD CONSTRAINT fk_workflow_roles_on_workflow FOREIGN KEY (workflow_id) REFERENCES workflow (id);

ALTER TABLE workflow_shared_to_users
    ADD CONSTRAINT fk_worshatouse_on_user FOREIGN KEY (shared_to_users_id) REFERENCES user_account (id);

ALTER TABLE workflow_shared_to_users
    ADD CONSTRAINT fk_worshatouse_on_workflow FOREIGN KEY (workflow_id) REFERENCES workflow (id);

ALTER TABLE workflow_step_sign_request_params
    ADD CONSTRAINT fk_worstesigreqpar_on_sign_request_params FOREIGN KEY (sign_request_params_id) REFERENCES sign_request_params (id);

ALTER TABLE workflow_step_sign_request_params
    ADD CONSTRAINT fk_worstesigreqpar_on_workflow_step FOREIGN KEY (workflow_step_id) REFERENCES workflow_step (id);

ALTER TABLE workflow_step_users
    ADD CONSTRAINT fk_worsteuse_on_user FOREIGN KEY (users_id) REFERENCES user_account (id);

ALTER TABLE workflow_step_users
    ADD CONSTRAINT fk_worsteuse_on_workflow_step FOREIGN KEY (workflow_step_id) REFERENCES workflow_step (id);

ALTER TABLE workflow_tags
    ADD CONSTRAINT fk_wortag_on_tag FOREIGN KEY (tags_id) REFERENCES tag (id);

ALTER TABLE workflow_tags
    ADD CONSTRAINT fk_wortag_on_workflow FOREIGN KEY (workflow_id) REFERENCES workflow (id);

ALTER TABLE workflow_targets
    ADD CONSTRAINT fk_wortar_on_target FOREIGN KEY (targets_id) REFERENCES target (id);

ALTER TABLE workflow_targets
    ADD CONSTRAINT fk_wortar_on_workflow FOREIGN KEY (workflow_id) REFERENCES workflow (id);

ALTER TABLE workflow_viewers
    ADD CONSTRAINT fk_worvie_on_user FOREIGN KEY (viewers_id) REFERENCES user_account (id);

ALTER TABLE workflow_viewers
    ADD CONSTRAINT fk_worvie_on_workflow FOREIGN KEY (workflow_id) REFERENCES workflow (id);

ALTER TABLE workflow_workflow_steps
    ADD CONSTRAINT fk_worworste_on_workflow FOREIGN KEY (workflow_id) REFERENCES workflow (id);

ALTER TABLE workflow_workflow_steps
    ADD CONSTRAINT fk_worworste_on_workflow_step FOREIGN KEY (workflow_steps_id) REFERENCES workflow_step (id);

ALTER TABLE ws_access_token_workflows
    ADD CONSTRAINT fk_wsacctokwor_on_workflow FOREIGN KEY (workflows_id) REFERENCES workflow (id);

ALTER TABLE ws_access_token_workflows
    ADD CONSTRAINT fk_wsacctokwor_on_ws_access_token FOREIGN KEY (ws_access_token_id) REFERENCES ws_access_token (id);