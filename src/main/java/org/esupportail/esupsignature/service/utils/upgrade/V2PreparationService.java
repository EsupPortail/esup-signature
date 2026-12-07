package org.esupportail.esupsignature.service.utils.upgrade;

import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.info.BuildProperties;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class V2PreparationService {

    private static final Logger logger = LoggerFactory.getLogger(V2PreparationService.class);

    public static final String MARKER_KEY = "v2_ready_from_1_37_35";

    private final EntityManagerFactory entityManagerFactory;
    private final UpgradeService upgradeService;
    private final BuildProperties buildProperties;
    private final JdbcTemplate jdbcTemplate;
    private final MessageSource messageSource;

    public V2PreparationService(EntityManagerFactory entityManagerFactory, UpgradeService upgradeService,
                                BuildProperties buildProperties, JdbcTemplate jdbcTemplate, MessageSource messageSource) {
        this.entityManagerFactory = entityManagerFactory;
        this.upgradeService = upgradeService;
        this.buildProperties = buildProperties;
        this.jdbcTemplate = jdbcTemplate;
        this.messageSource = messageSource;
    }

    private boolean isSupportedVersion(String version) {
        java.util.regex.Matcher matcher = java.util.regex.Pattern
                .compile("^1\\.37\\.(\\d+)(?:-[A-Za-z0-9.-]+)?$").matcher(version);
        if (!matcher.matches()) {
            return false;
        }
        try {
            return Integer.parseInt(matcher.group(1)) >= 35;
        } catch (NumberFormatException exception) {
            return false;
        }
    }

    @Transactional
    public void prepare() {
        prepare(true);
    }

    @Transactional
    public void prepareAtStartup() {
        prepare(false);
    }

    private void prepare(boolean requireChecksums) {
        entityManagerFactory.unwrap(SessionFactory.class).getSchemaManager().validateMappedObjects();
        if (!upgradeService.isHistoricalUpToDate()) {
            throw new IllegalStateException(messageSource.getMessage("v2.preparation.upgradesRequired",
                    null, "v2.preparation.upgradesRequired", LocaleContextHolder.getLocale()));
        }
        if (!upgradeService.isPreparationUpToDate()) {
            if (requireChecksums) {
                throw new IllegalStateException(messageSource.getMessage("v2.preparation.upgradesRequired",
                        null, "v2.preparation.upgradesRequired", LocaleContextHolder.getLocale()));
            }
            logger.warn(messageSource.getMessage("v2.preparation.checksumsPending",
                    null, "v2.preparation.checksumsPending", LocaleContextHolder.getLocale()));
            return;
        }
        String applicationVersion = buildProperties.getVersion();
        if (applicationVersion == null || applicationVersion.isBlank() || applicationVersion.length() > 100
                || !isSupportedVersion(applicationVersion)) {
            throw new IllegalStateException(messageSource.getMessage("v2.preparation.versionRequired",
                    null, "v2.preparation.versionRequired", LocaleContextHolder.getLocale()));
        }
        // Hibernate owns creation of appli_version; extend it transactionally after validation.
        jdbcTemplate.execute("LOCK TABLE appli_version IN EXCLUSIVE MODE");
        jdbcTemplate.execute("""
                ALTER TABLE appli_version
                    ADD COLUMN IF NOT EXISTS marker_key VARCHAR(100),
                    ADD COLUMN IF NOT EXISTS application_version VARCHAR(100),
                    ADD COLUMN IF NOT EXISTS prepared_at TIMESTAMP WITHOUT TIME ZONE
                """);
        jdbcTemplate.execute("""
                DO $$ BEGIN
                    IF NOT EXISTS (SELECT 1 FROM pg_constraint
                        WHERE conrelid = 'appli_version'::regclass AND conname = 'appli_version_marker_key_unique') THEN
                        ALTER TABLE appli_version ADD CONSTRAINT appli_version_marker_key_unique UNIQUE (marker_key);
                    END IF;
                    IF NOT EXISTS (SELECT 1 FROM pg_constraint
                        WHERE conrelid = 'appli_version'::regclass AND conname = 'appli_version_marker_complete') THEN
                        ALTER TABLE appli_version ADD CONSTRAINT appli_version_marker_complete CHECK
                            (marker_key IS NULL OR (application_version IS NOT NULL AND prepared_at IS NOT NULL));
                    END IF;
                END $$
                """);
        Integer validColumns = jdbcTemplate.queryForObject("""
                SELECT count(*) FROM information_schema.columns
                WHERE table_schema = current_schema() AND table_name = 'appli_version'
                  AND ((column_name IN ('marker_key', 'application_version')
                        AND data_type = 'character varying' AND character_maximum_length = 100)
                    OR (column_name = 'prepared_at' AND data_type = 'timestamp without time zone'))
                """, Integer.class);
        if (!Integer.valueOf(3).equals(validColumns)) {
            throw new IllegalStateException(messageSource.getMessage("v2.preparation.invalidStructure",
                    null, "v2.preparation.invalidStructure", LocaleContextHolder.getLocale()));
        }
        jdbcTemplate.update("""
                UPDATE appli_version SET marker_key = ?, application_version = ?, prepared_at = LOCALTIMESTAMP
                WHERE id = (SELECT min(id) FROM appli_version WHERE esup_signature_version IS NOT NULL)
                  AND marker_key IS NULL
                  AND NOT EXISTS (SELECT 1 FROM appli_version WHERE marker_key = ?)
                """, MARKER_KEY, applicationVersion, MARKER_KEY);
        Integer markerCount = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM appli_version WHERE marker_key = ?", Integer.class, MARKER_KEY);
        if (!Integer.valueOf(1).equals(markerCount)) {
            throw new IllegalStateException(messageSource.getMessage("v2.preparation.markerMissing",
                    null, "v2.preparation.markerMissing", LocaleContextHolder.getLocale()));
        }
    }
}
