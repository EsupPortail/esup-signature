package org.esupportail.esupsignature.config.datasource;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.postgresql.ds.PGSimpleDataSource;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@EnabledIfSystemProperty(named = "migration.test.jdbc-url", matches = "jdbc:postgresql:.*")
class MigrationPrecheckTest {
    private PGSimpleDataSource pgSimpleDataSource;
    private String schema;

    @BeforeEach
    void createSchema() throws Exception {
        schema = "precheck_" + UUID.randomUUID().toString().replace("-", "");
        pgSimpleDataSource = new PGSimpleDataSource();
        pgSimpleDataSource.setURL(System.getProperty("migration.test.jdbc-url"));
        execute("CREATE SCHEMA " + schema);
        pgSimpleDataSource.setCurrentSchema(schema);
    }

    @AfterEach
    void dropSchema() throws Exception {
        execute("DROP SCHEMA " + schema + " CASCADE");
    }

    @Test
    void acceptsEmptyDatabaseWithoutCreatingHistory() throws Exception {
        assertThat(inspect().getErrors()).isEmpty();
        assertThat(scalar("SELECT count(*) FROM information_schema.tables WHERE table_schema = '" + schema + "'"))
                .isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {"empty", "1.37.35", "1.37.34"})
    void inspectsHikariConnectionWithoutAutoCommitOrExplicitSchema(String version) throws Exception {
        if (!version.equals("empty")) {
            legacy(version);
        }
        com.zaxxer.hikari.HikariConfig hikariConfig = new com.zaxxer.hikari.HikariConfig();
        hikariConfig.setDataSource(pgSimpleDataSource);
        hikariConfig.setAutoCommit(false);
        hikariConfig.setMaximumPoolSize(1);
        try (com.zaxxer.hikari.HikariDataSource hikariDataSource = new com.zaxxer.hikari.HikariDataSource(hikariConfig);
             Connection connection = hikariDataSource.getConnection()) {
            org.springframework.mock.env.MockEnvironment environment = new org.springframework.mock.env.MockEnvironment();
            assertThat(connection.getAutoCommit()).isFalse();
            MigrationPrecheck.Report report = new MigrationPrecheck().inspect(connection, environment);
            if (version.equals("1.37.34")) {
                assertThatThrownBy(report::requireCompatible).isInstanceOf(IllegalStateException.class)
                        .hasMessageContaining("Marqueur historique incompatible");
            } else {
                report.requireCompatible();
            }
            try (Statement statement = connection.createStatement();
                 ResultSet resultSet = statement.executeQuery(
                         "SELECT current_schema(), current_setting('transaction_read_only'), "
                                 + "current_setting('transaction_isolation')")) {
                assertThat(resultSet.next()).isTrue();
                assertThat(resultSet.getString(1)).isEqualTo(schema);
                assertThat(resultSet.getString(2)).isEqualTo("on");
                assertThat(resultSet.getString(3)).isEqualTo("repeatable read");
            } finally {
                connection.rollback();
            }
        }
        assertNoHistory();
        if (!version.equals("empty")) {
            assertThat(scalar("SELECT count(*) FROM appli_version")).isEqualTo(1);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"empty", "1.37.35", "1.37.34"})
    void migrationStrategyUsesHikariWithoutAutoCommitOrExplicitSchema(String version) throws Exception {
        if (!version.equals("empty")) {
            legacy(version);
        }
        com.zaxxer.hikari.HikariConfig hikariConfig = new com.zaxxer.hikari.HikariConfig();
        hikariConfig.setDataSource(pgSimpleDataSource);
        hikariConfig.setAutoCommit(false);
        hikariConfig.setMaximumPoolSize(2);
        try (com.zaxxer.hikari.HikariDataSource hikariDataSource = new com.zaxxer.hikari.HikariDataSource(hikariConfig)) {
            org.flywaydb.core.api.configuration.FluentConfiguration configuration = Flyway.configure()
                    .dataSource(hikariDataSource);
            new LegacyFlywayMigrationConfiguration().legacyBaselineConfigurationCustomizer().customize(configuration);
            Flyway flyway = configuration.load();
            assertThat(flyway.getConfiguration().getDefaultSchema()).isNull();
            LegacyFlywayMigrationConfiguration.LegacyFlywayMigrationStrategy strategy =
                    new LegacyFlywayMigrationConfiguration.LegacyFlywayMigrationStrategy();
            if (version.equals("1.37.34")) {
                assertThatThrownBy(() -> strategy.migrate(flyway)).isInstanceOf(IllegalStateException.class)
                        .hasMessageContaining("Marqueur historique incompatible");
                assertNoHistory();
            } else {
                strategy.migrate(flyway);
                assertThat(flyway.info().current().getVersion().getVersion()).isEqualTo("2.0.0.2");
                // A restart must also validate the managed database through the same pool.
                strategy.migrate(flyway);
                assertThat(flyway.info().applied()).hasSize(4);
            }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"1.37.35", "1.37.36", "1.37.35-SNAPSHOT-1"})
    void acceptsSupportedUpgradeMarkersAndCreatesBaselineOnlyAfterChecks(String version) throws Exception {
        legacy(version);
        assertThat(inspect().getErrors()).isEmpty();
        assertNoHistory();
        new LegacyFlywayMigrationConfiguration.LegacyFlywayMigrationStrategy().migrate(flyway());
        assertThat(flyway().info().current().getVersion().getVersion()).isEqualTo("2.0.0.2");
        assertThat(flyway().info().applied()[0].getVersion().getVersion()).isEqualTo("1.37.20");
    }

    @ParameterizedTest
    @ValueSource(strings = {"1.36.26", "1.37.3", "1.37.34", "0.1", "unknown", "2.0.0", "99999999999999999999.37.3"})
    void rejectsUnsupportedOrMalformedUpgradeMarkerBeforeBaseline(String version) throws Exception {
        legacy(version);
        assertBlocked("Marqueur historique incompatible");
    }

    @Test
    void rejectsAbsentAndAmbiguousUpgradeMarkers() throws Exception {
        legacy("1.37.35");
        execute("DELETE FROM appli_version");
        assertBlocked("Marqueur appli_version");
        execute("INSERT INTO appli_version (id, esup_signature_version) VALUES (1, '1.37.3'), (2, '1.37.30') ON CONFLICT DO NOTHING");
        assertBlocked("Marqueur appli_version");
    }

    @Test
    void rejectsMissingSchemaAndWrongTypesBeforeBaseline() throws Exception {
        legacy("1.37.35");
        execute("ALTER TABLE log DROP COLUMN action", "ALTER TABLE sign_book ALTER COLUMN update_date TYPE text");
        assertBlocked("log.action");
        assertThat(inspect().getErrors()).anyMatch(message -> message.contains("sign_book.update_date"));
    }

    @Test
    void rejectsUnknownStatusesAndUserTypesButAllowsAzuread() throws Exception {
        legacy("1.37.35");
        execute("INSERT INTO user_account (id, eppn, email, user_type) VALUES (1, 'legacy@example.org', 'legacy@example.org', 'azuread') ON CONFLICT DO NOTHING");
        assertThat(inspect().getErrors()).isEmpty();
        execute("UPDATE user_account SET user_type = 'unknown'", "INSERT INTO sign_book (id, status) VALUES (2, 'unknown') ON CONFLICT DO NOTHING");
        assertBlocked("statuts non reconnus");
        assertThat(inspect().getErrors()).anyMatch(message -> message.contains("types utilisateur"));
    }

    @Test
    void acceptsIdenticalMappingsButRejectsConflictsBeforeBaseline() throws Exception {
        legacy("1.37.35");
        execute("CREATE TABLE mapping_filters_groups (id bigint PRIMARY KEY, groupe varchar(255), query text)",
                "INSERT INTO mapping_filters_groups VALUES (1, 'group', 'same'), (2, 'group', 'same') ON CONFLICT DO NOTHING");
        assertThat(inspect().getErrors()).isEmpty();
        execute("UPDATE mapping_filters_groups SET query = 'different' WHERE id = 2");
        assertBlocked("valeurs contradictoires");
        assertThat(scalar("SELECT count(*) FROM mapping_filters_groups")).isEqualTo(2);
    }

    @Test
    void rejectsNullMappingsAndConflictingDestinationAndMultipleConfigs() throws Exception {
        legacy("1.37.35");
        execute("CREATE TABLE mapping_groups_roles (id bigint PRIMARY KEY, groupe varchar(255), role text)",
                "INSERT INTO mapping_groups_roles VALUES (1, NULL, 'role'), (2, 'group', 'role') ON CONFLICT DO NOTHING",
                "INSERT INTO config (id) VALUES (1), (2) ON CONFLICT DO NOTHING",
                "INSERT INTO config_mapping_groups_roles VALUES (1, NULL, 'group') ON CONFLICT DO NOTHING");
        MigrationPrecheck.Report report = inspect();
        assertThat(report.getErrors()).anyMatch(message -> message.contains("NULL"))
                .anyMatch(message -> message.contains("Configuration ambiguë"))
                .anyMatch(message -> message.contains("destination"));
        assertBlocked("Migration bloquée");
    }

    @Test
    void reportsHistoricalWarningsWithoutChangingDatesFavoritesOrMappings() throws Exception {
        legacy("1.37.35");
        execute("INSERT INTO user_account (id, eppn, email) VALUES (1, 'legacy@example.org', 'legacy@example.org') ON CONFLICT DO NOTHING",
                "INSERT INTO user_ui_params VALUES (1, '999,invalid', 7) ON CONFLICT DO NOTHING",
                "INSERT INTO sign_book (id, status, deleted, create_date, update_date) VALUES "
                        + "(1, 'deleted', true, '2020-01-01', NULL),"
                        + "(2, 'pending', false, '2020-01-01', '2020-02-01'),"
                        + "(3, 'pending', false, '2099-01-01', NULL) ON CONFLICT DO NOTHING");
        MigrationPrecheck.Report report = inspect();
        assertThat(report.getErrors()).isEmpty();
        assertThat(report.getWarnings()).anyMatch(message -> message.contains("suppressions sans date"))
                .anyMatch(message -> message.contains("dates futures"))
                .anyMatch(message -> message.contains("date reculerait"))
                .anyMatch(message -> message.contains("favoris"));
        assertThat(scalar("SELECT count(*) FROM sign_book WHERE id = 1 AND update_date IS NULL")).isEqualTo(1);
        assertNoHistory();
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void diagnosticEntrypointRunsWithoutSpringOrWritingHistory(boolean compatible) throws Exception {
        if (compatible) {
            legacy("1.37.35");
        } else {
            legacy("1.36.26");
        }
        ProcessBuilder processBuilder = new ProcessBuilder(System.getProperty("java.home") + "/bin/java", "-cp",
                System.getProperty("surefire.test.class.path"), "org.esupportail.esupsignature.EsupSignatureApplication",
                "--migration-diagnostic");
        processBuilder.environment().put("ESUP_MIGRATION_JDBC_URL", System.getProperty("migration.test.jdbc-url"));
        processBuilder.environment().put("ESUP_MIGRATION_SCHEMA", schema);
        processBuilder.redirectErrorStream(true);
        Process process = processBuilder.start();
        String output = new String(process.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        int exitCode = process.waitFor();
        if (compatible) {
            assertThat(exitCode).as(output).isZero();
            assertThat(output).contains("aucune incompatibilité bloquante");
        } else {
            assertThat(exitCode).as(output).isNotZero();
            assertThat(output).contains("Migration bloquée");
        }
        assertThat(output).doesNotContain("Starting EsupSignatureApplication");
        assertNoHistory();
    }

    @Test
    void readOnlyTransactionRejectsWritesAndLeavesNoHistoryOnFailure() throws Exception {
        legacy("1.37.35");
        try (Connection connection = pgSimpleDataSource.getConnection()) {
            new MigrationPrecheck().inspect(connection, schema, "flyway_schema_history");
            try (Statement statement = connection.createStatement()) {
                assertThatThrownBy(() -> statement.execute("DELETE FROM appli_version"))
                        .isInstanceOf(java.sql.SQLException.class).hasMessageContaining("read-only");
            } finally {
                connection.rollback();
            }
        }
        assertThat(scalar("SELECT count(*) FROM appli_version")).isEqualTo(1);
        assertNoHistory();
    }

    @Test
    void detectsUntrackedV2ColumnsBeforeBaseline() throws Exception {
        legacy("1.37.35");
        execute("ALTER TABLE sign_request ADD COLUMN business_log_version integer");
        assertThatThrownBy(() -> new LegacyFlywayMigrationConfiguration.LegacyFlywayMigrationStrategy().migrate(flyway()))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("sign_request.business_log_version");
        assertNoHistory();
    }

    @Test
    void resumesUsingACustomCaseSensitiveHistoryTable() throws Exception {
        legacy("1.37.35");
        Flyway flyway = Flyway.configure().dataSource(pgSimpleDataSource).defaultSchema(schema)
                .baselineVersion("1.37.20").table("MigrationHistory").load();
        flyway.baseline();
        execute("DELETE FROM appli_version");
        try (Connection connection = pgSimpleDataSource.getConnection()) {
            assertThat(new MigrationPrecheck().inspect(connection, schema, "MigrationHistory").getErrors()).isEmpty();
        }
        new LegacyFlywayMigrationConfiguration.LegacyFlywayMigrationStrategy().migrate(flyway);
        assertThat(flyway.info().current().getVersion().getVersion()).isEqualTo("2.0.0.2");
    }

    @Test
    void rejectsIncompatibleV2StructuresFromLocalPatchesBeforeBaseline() throws Exception {
        legacy("1.37.35");
        execute("CREATE TABLE user_favorite_form (user_id bigint)",
                "ALTER TABLE config ADD COLUMN trash_keep_delay text");
        assertBlocked("user_favorite_form.form_id");
        assertThat(inspect().getErrors()).anyMatch(message -> message.contains("config.trash_keep_delay"));
    }

    @Test
    void committedBaselineDoesNotBypassMissingUpgradeMarkerOnPopulatedDatabase() throws Exception {
        legacy("1.37.35");
        Flyway flyway = flyway();
        flyway.baseline();
        execute("DELETE FROM appli_version", "INSERT INTO sign_book (id, status) VALUES (1, 'pending') ON CONFLICT DO NOTHING");
        assertThatThrownBy(() -> new LegacyFlywayMigrationConfiguration.LegacyFlywayMigrationStrategy().migrate(flyway))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("Marqueur appli_version");
        assertThat(flyway.info().current().getVersion().getVersion()).isEqualTo("1.37.20");
        try (Connection connection = pgSimpleDataSource.getConnection()) {
            MigrationTestSupport.prepareV2(connection, "1.37.35");
        }
        new LegacyFlywayMigrationConfiguration.LegacyFlywayMigrationStrategy().migrate(flyway);
        assertThat(flyway.info().current().getVersion().getVersion()).isEqualTo("2.0.0.2");
    }

    @Test
    void datasourceInitializationRejectsIncompatibleDatabaseBeforeReturningIt() throws Exception {
        legacy("1.37.35");
        execute("INSERT INTO sign_book (id, status) VALUES (1, 'unknown') ON CONFLICT DO NOTHING");
        org.springframework.mock.env.MockEnvironment environment = new org.springframework.mock.env.MockEnvironment()
                .withProperty("spring.flyway.default-schema", schema);
        assertThatThrownBy(() -> createApplicationDataSource(environment))
                .isInstanceOf(IllegalStateException.class).hasStackTraceContaining("statuts non reconnus");
        assertNoHistory();
    }

    @Test
    void disablingFlywayCannotBypassDatasourceGuard() throws Exception {
        org.springframework.mock.env.MockEnvironment environment = new org.springframework.mock.env.MockEnvironment()
                .withProperty("spring.flyway.default-schema", schema)
                .withProperty("spring.flyway.enabled", "false");
        assertThatThrownBy(() -> createApplicationDataSource(environment))
                .isInstanceOf(IllegalStateException.class).hasStackTraceContaining("Flyway est désactivé");
        assertNoHistory();
    }

    @Test
    void validDatasourceInitializationDoesNotCreateHistory() throws Exception {
        legacy("1.37.35");
        org.springframework.mock.env.MockEnvironment environment = new org.springframework.mock.env.MockEnvironment()
                .withProperty("spring.flyway.default-schema", schema);
        try (com.zaxxer.hikari.HikariDataSource hikariDataSource = createApplicationDataSource(environment)) {
            assertThat(hikariDataSource.isClosed()).isFalse();
        }
        assertNoHistory();
    }

    @Test
    void diagnosticLoadsExternalYamlAndActiveProfileWithoutStartingSpring() throws Exception {
        legacy("1.37.35");
        java.nio.file.Path configuration = java.nio.file.Files.createTempFile("migration-diagnostic-", ".yml");
        try {
            java.nio.file.Files.writeString(configuration, "spring:\n  datasource:\n    url: '"
                    + System.getProperty("migration.test.jdbc-url") + "'\n---\nspring:\n  config:\n    activate:\n      on-profile: migration-test\n  flyway:\n    default-schema: '" + schema + "'\n");
            ProcessBuilder processBuilder = new ProcessBuilder(System.getProperty("java.home") + "/bin/java",
                    "-Dspring.config.location=" + configuration.toUri(), "-Dspring.profiles.active=migration-test", "-cp",
                    System.getProperty("surefire.test.class.path"), "org.esupportail.esupsignature.EsupSignatureApplication",
                    "--migration-diagnostic");
            processBuilder.environment().remove("ESUP_MIGRATION_JDBC_URL");
            processBuilder.environment().remove("ESUP_MIGRATION_SCHEMA");
            processBuilder.redirectErrorStream(true);
            Process process = processBuilder.start();
            String output = new String(process.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
            assertThat(process.waitFor()).as(output).isZero();
            assertThat(output).contains("1.37.35", "aucune incompatibilité bloquante")
                    .doesNotContain("Starting EsupSignatureApplication");
            assertNoHistory();
        } finally {
            java.nio.file.Files.deleteIfExists(configuration);
        }
    }

    private com.zaxxer.hikari.HikariDataSource createApplicationDataSource(org.springframework.core.env.Environment environment) {
        return (com.zaxxer.hikari.HikariDataSource) new DataSourceConfig().dataSource("org.postgresql.Driver",
                System.getProperty("migration.test.jdbc-url"), "postgres", "", false, 1, 0, 1000, 1000, environment);
    }

    @ParameterizedTest
    @ValueSource(strings = {"missing-columns", "wrong-key", "null-version", "null-date", "duplicate"})
    void rejectsMissingIncompleteAndDuplicatePreparationMarkers(String scenario) throws Exception {
        legacy("1.37.35");
        if (scenario.equals("missing-columns")) {
            execute("ALTER TABLE appli_version DROP COLUMN marker_key");
        } else if (scenario.equals("wrong-key")) {
            execute("UPDATE appli_version SET marker_key = 'another_marker'");
        } else if (scenario.equals("null-version")) {
            execute("UPDATE appli_version SET application_version = NULL");
        } else if (scenario.equals("null-date")) {
            execute("UPDATE appli_version SET prepared_at = NULL");
        } else {
            execute("INSERT INTO appli_version (id, marker_key, application_version, prepared_at) "
                    + "SELECT 2, marker_key, application_version, prepared_at FROM appli_version ON CONFLICT DO NOTHING");
        }
        assertBlocked("Marqueur appli_version");
    }

    @Test
    void findsMarkerByKeyAmongHistoricalRowsAndPreservesIt() throws Exception {
        legacy("1.37.35");
        execute("UPDATE appli_version SET esup_signature_version = '1.37.30'",
                "INSERT INTO appli_version (id, esup_signature_version) VALUES (2, '0.1') ON CONFLICT DO NOTHING",
                "ALTER TABLE appli_version ADD CONSTRAINT appli_version_marker_key_unique UNIQUE (marker_key)",
                "ALTER TABLE appli_version ADD CONSTRAINT appli_version_marker_complete CHECK (marker_key IS NULL "
                        + "OR (application_version IS NOT NULL AND prepared_at IS NOT NULL))");
        assertThat(inspect().getErrors()).isEmpty();
        new LegacyFlywayMigrationConfiguration.LegacyFlywayMigrationStrategy().migrate(flyway());
        assertThat(scalar("SELECT count(*) FROM appli_version WHERE marker_key = 'v2_ready_from_1_37_35' "
                + "AND application_version = '1.37.35' AND prepared_at = TIMESTAMP '2026-01-01 12:00:00'"))
                .isEqualTo(1);
    }

    private void legacy(String version) throws Exception {
        Flyway.configure().dataSource(pgSimpleDataSource).defaultSchema(schema).target("1.37.20").load().migrate();
        execute("DROP TABLE flyway_schema_history",
                "INSERT INTO appli_version (id, esup_signature_version) VALUES (1, '" + version + "') ON CONFLICT DO NOTHING");
        try (Connection connection = pgSimpleDataSource.getConnection()) {
            MigrationTestSupport.prepareV2(connection, version);
        }
    }

    private MigrationPrecheck.Report inspect() throws Exception {
        try (Connection connection = pgSimpleDataSource.getConnection()) {
            return new MigrationPrecheck().inspect(connection, schema, "flyway_schema_history");
        }
    }

    private void assertBlocked(String message) throws Exception {
        assertThatThrownBy(() -> new LegacyFlywayMigrationConfiguration.LegacyFlywayMigrationStrategy().migrate(flyway()))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining(message);
        assertNoHistory();
        assertThat(scalar("SELECT count(*) FROM information_schema.columns WHERE table_schema = '" + schema
                + "' AND table_name = 'sign_request' AND column_name = 'business_log_version'"))
                .isZero();
    }

    private void assertNoHistory() throws Exception {
        assertThat(scalar("SELECT count(*) FROM information_schema.tables WHERE table_schema = '" + schema
                + "' AND table_name = 'flyway_schema_history'"))
                .isZero();
    }

    private Flyway flyway() {
        return Flyway.configure().dataSource(pgSimpleDataSource).defaultSchema(schema).baselineVersion("1.37.20").load();
    }

    private void execute(String... statements) throws Exception {
        try (Connection connection = pgSimpleDataSource.getConnection(); Statement statement = connection.createStatement()) {
            for (String sql : statements) {
                statement.execute(sql);
            }
        }
    }

    private long scalar(String sql) throws Exception {
        try (Connection connection = pgSimpleDataSource.getConnection(); Statement statement = connection.createStatement();
             ResultSet resultSet = statement.executeQuery(sql)) {
            resultSet.next();
            return resultSet.getLong(1);
        }
    }
}
