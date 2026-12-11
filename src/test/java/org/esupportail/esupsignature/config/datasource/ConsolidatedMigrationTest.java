package org.esupportail.esupsignature.config.datasource;

import jakarta.persistence.Entity;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.FlywayException;
import org.hibernate.SessionFactory;
import org.hibernate.boot.MetadataSources;
import org.hibernate.boot.registry.StandardServiceRegistry;
import org.hibernate.boot.registry.StandardServiceRegistryBuilder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.postgresql.ds.PGSimpleDataSource;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.AnnotationTypeFilter;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.UUID;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@EnabledIfSystemProperty(named = "migration.test.jdbc-url", matches = "jdbc:postgresql:.*")
class ConsolidatedMigrationTest {

    private PGSimpleDataSource pgSimpleDataSource;
    private String schema;

    @BeforeEach
    void createSchema() throws Exception {
        schema = "migration_test_" + UUID.randomUUID().toString().replace("-", "");
        pgSimpleDataSource = new PGSimpleDataSource();
        pgSimpleDataSource.setURL(System.getProperty("migration.test.jdbc-url"));
        try (Connection connection = pgSimpleDataSource.getConnection(); Statement statement = connection.createStatement()) {
            statement.execute("CREATE SCHEMA " + schema);
        }
        pgSimpleDataSource.setCurrentSchema(schema);
    }

    @AfterEach
    void dropSchema() throws Exception {
        if (pgSimpleDataSource != null && schema != null) {
            try (Connection connection = pgSimpleDataSource.getConnection(); Statement statement = connection.createStatement()) {
                statement.execute("DROP SCHEMA IF EXISTS " + schema + " CASCADE");
            }
        }
    }

    @Test
    void cancelledReportStatusMigratesExistingConstraintWithoutChangingOldValues() throws Exception {
        try (Connection connection = pgSimpleDataSource.getConnection(); Statement statement = connection.createStatement()) {
            statement.execute("CREATE TABLE report_sign_request_report_status_map (report_id bigint, "
                    + "sign_request_report_status_map_key bigint, sign_request_report_status_map smallint, "
                    + "CONSTRAINT report_sign_request_report_s_sign_request_report_status_m_check "
                    + "CHECK (sign_request_report_status_map BETWEEN 0 AND 7))");
            statement.execute("INSERT INTO report_sign_request_report_status_map VALUES (1, 10, 0), (1, 11, 7)");
            assertThatThrownBy(() -> statement.execute("INSERT INTO report_sign_request_report_status_map VALUES (1, 12, 8)"))
                    .isInstanceOf(java.sql.SQLException.class);
        }
        Flyway flyway = Flyway.configure().dataSource(pgSimpleDataSource).defaultSchema(schema)
                .baselineVersion("2.0.0").load();
        flyway.baseline();
        assertThat(flyway.migrate().migrationsExecuted).isEqualTo(1);
        try (Connection connection = pgSimpleDataSource.getConnection(); Statement statement = connection.createStatement()) {
            statement.execute("INSERT INTO report_sign_request_report_status_map VALUES (1, 12, 8)");
            try (java.sql.ResultSet resultSet = statement.executeQuery(
                    "SELECT sign_request_report_status_map FROM report_sign_request_report_status_map ORDER BY sign_request_report_status_map_key")) {
                for (int expected : new int[]{0, 7, 8}) {
                    assertThat(resultSet.next()).isTrue();
                    assertThat(resultSet.getInt(1)).isEqualTo(expected);
                }
                assertThat(resultSet.next()).isFalse();
            }
            assertThatThrownBy(() -> statement.execute("INSERT INTO report_sign_request_report_status_map VALUES (1, 13, 9)"))
                    .isInstanceOf(java.sql.SQLException.class);
            org.springframework.jdbc.datasource.init.ScriptUtils.executeSqlScript(connection,
                    new org.springframework.core.io.ClassPathResource("db/migration/V2.0.0.1__allow_cancelled_report_status.sql"));
        }
        assertThat(flyway.migrate().migrationsExecuted).isZero();
    }

    @Test
    void emptyDatabaseMigratesAndValidatesWithoutHibernateUpdate() throws Exception {
        Flyway flyway = flyway();
        LegacyFlywayMigrationConfiguration.LegacyFlywayMigrationStrategy legacyFlywayMigrationStrategy =
                new LegacyFlywayMigrationConfiguration.LegacyFlywayMigrationStrategy();

        legacyFlywayMigrationStrategy.migrate(flyway);

        assertThat(flyway.info().current().getVersion().getVersion()).isEqualTo("2.0.0.1");
        assertThat(flyway.info().applied()).hasSize(3);
        validateHibernateSchema();

        legacyFlywayMigrationStrategy.migrate(flyway);
        assertThat(flyway.info().pending()).isEmpty();
        assertThat(flyway.info().applied()).hasSize(3);
        assertThat(flyway.migrate().migrationsExecuted).isZero();
        validateHibernateSchema();
    }

    @Test
    void legacyBaselinePreservesDataAndMigratesFavoritesAndOidc() throws Exception {
        Flyway.configure().dataSource(pgSimpleDataSource).defaultSchema(schema)
                .target("1.37.20").load().migrate();
        try (Connection connection = pgSimpleDataSource.getConnection(); Statement statement = connection.createStatement()) {
            statement.execute("DROP TABLE flyway_schema_history");
            MigrationTestSupport.prepareV2(connection, "1.37.35");
            statement.execute("INSERT INTO user_account (id, eppn, email, user_type) VALUES (1, 'legacy@example.org', 'legacy@example.org', 'azuread') ON CONFLICT DO NOTHING");
            statement.execute("INSERT INTO workflow (id) VALUES (10) ON CONFLICT DO NOTHING");
            statement.execute("INSERT INTO form (id) VALUES (20) ON CONFLICT DO NOTHING");
            statement.execute("INSERT INTO user_ui_params (user_id, ui_params_key, ui_params) VALUES (1, 7, '10,999'), (1, 8, '20') ON CONFLICT DO NOTHING");
            statement.execute("INSERT INTO sign_book (id, deleted, create_date, update_date) VALUES (30, true, '2025-01-01', '2025-02-01') ON CONFLICT DO NOTHING");
        }

        Flyway flyway = flyway();
        new LegacyFlywayMigrationConfiguration.LegacyFlywayMigrationStrategy().migrate(flyway);

        try (Connection connection = pgSimpleDataSource.getConnection(); Statement statement = connection.createStatement()) {
            try (ResultSet resultSet = statement.executeQuery("SELECT user_type FROM user_account WHERE id = 1")) {
                assertThat(resultSet.next()).isTrue();
                assertThat(resultSet.getString(1)).isEqualTo("oidc");
            }
            try (ResultSet resultSet = statement.executeQuery("SELECT workflow_id FROM user_favorite_workflow WHERE user_id = 1")) {
                assertThat(resultSet.next()).isTrue();
                assertThat(resultSet.getLong(1)).isEqualTo(10);
                assertThat(resultSet.next()).isFalse();
            }
            try (ResultSet resultSet = statement.executeQuery("SELECT form_id FROM user_favorite_form WHERE user_id = 1")) {
                assertThat(resultSet.next()).isTrue();
                assertThat(resultSet.getLong(1)).isEqualTo(20);
            }
            try (ResultSet resultSet = statement.executeQuery("SELECT delete_date, update_date FROM sign_book WHERE id = 30")) {
                assertThat(resultSet.next()).isTrue();
                assertThat(resultSet.getTimestamp("delete_date").toLocalDateTime()).hasToString("2025-02-01T00:00");
                assertThat(resultSet.getTimestamp("update_date").toLocalDateTime()).hasToString("2025-01-01T00:00");
            }
        }
        validateHibernateSchema();
        assertThat(flyway.info().current().getVersion().getVersion()).isEqualTo("2.0.0.1");
        assertThat(flyway.migrate().migrationsExecuted).isZero();
    }

    @Test
    void resumesAfterBaselineWasCommittedBeforeAnInterruption() throws Exception {
        Flyway.configure().dataSource(pgSimpleDataSource).defaultSchema(schema)
                .target("1.37.20").load().migrate();

        Flyway flyway = flyway();
        new LegacyFlywayMigrationConfiguration.LegacyFlywayMigrationStrategy().migrate(flyway);

        validateHibernateSchema();
        assertThat(flyway.info().current().getVersion().getVersion()).isEqualTo("2.0.0.1");
        assertThat(flyway.info().applied()).hasSize(3);
    }

    @Test
    void failedMigrationRollsBackAndCanBeRetriedWithoutRepair() throws Exception {
        Flyway.configure().dataSource(pgSimpleDataSource).defaultSchema(schema)
                .target("1.37.20").load().migrate();
        try (Connection connection = pgSimpleDataSource.getConnection(); Statement statement = connection.createStatement()) {
            MigrationTestSupport.prepareV2(connection, "1.37.35");
            statement.execute("INSERT INTO sign_book (id, status) VALUES (1, 'unsupported') ON CONFLICT DO NOTHING");
        }
        Flyway flyway = flyway();

        assertThatThrownBy(flyway::migrate).isInstanceOf(FlywayException.class).hasMessageContaining("sign_book_status_check");

        assertThat(flyway.info().current().getVersion().getVersion()).isEqualTo("1.37.20");
        try (Connection connection = pgSimpleDataSource.getConnection(); Statement statement = connection.createStatement()) {
            try (ResultSet resultSet = statement.executeQuery("SELECT count(*) FROM information_schema.columns WHERE table_schema = '"
                    + schema + "' AND table_name = 'sign_request' AND column_name = 'business_log_version'")) {
                assertThat(resultSet.next()).isTrue();
                assertThat(resultSet.getInt(1)).isZero();
            }
            statement.execute("UPDATE sign_book SET status = 'pending' WHERE id = 1");
        }

        new LegacyFlywayMigrationConfiguration.LegacyFlywayMigrationStrategy().migrate(flyway);
        validateHibernateSchema();
        assertThat(flyway.migrate().migrationsExecuted).isZero();
    }

    @Test
    @EnabledIfSystemProperty(named = "migration.test.production-copy-jdbc-url", matches = "jdbc:postgresql:.*")
    void productionCopyResumesAfterBaselineAndAfterMigrationWithoutHibernateUpdate() throws Exception {
        PGSimpleDataSource productionCopyDataSource = new PGSimpleDataSource();
        productionCopyDataSource.setURL(System.getProperty("migration.test.production-copy-jdbc-url"));
        Flyway flyway = Flyway.configure().dataSource(productionCopyDataSource).defaultSchema("public")
                .baselineVersion("1.37.20").load();
        // A schema-only dump has no application marker; a full legacy database must have one.
        try (Connection connection = productionCopyDataSource.getConnection()) {
            assertThat(new MigrationPrecheck().inspect(connection, "public", "flyway_schema_history").getErrors())
                    .anyMatch(message -> message.contains("Marqueur appli_version"));
        }
        try (Connection connection = productionCopyDataSource.getConnection(); Statement statement = connection.createStatement()) {
            MigrationTestSupport.prepareV2(connection, "1.37.35");
        }
        try (Connection connection = productionCopyDataSource.getConnection()) {
            assertThat(new MigrationPrecheck().inspect(connection, "public", "flyway_schema_history").getErrors()).isEmpty();
        }
        flyway.baseline();

        // A new strategy represents a new process after the baseline was committed.
        new LegacyFlywayMigrationConfiguration.LegacyFlywayMigrationStrategy().migrate(flyway);

        validateHibernateSchema(productionCopyDataSource);
        assertThat(flyway.info().current().getVersion().getVersion()).isEqualTo("2.0.0.1");
        assertThat(flyway.info().applied()).hasSize(3);

        // Flyway has committed V2.0.0, but no Hibernate update has run before restarting.
        LegacyFlywayMigrationConfiguration.LegacyFlywayMigrationStrategy legacyFlywayMigrationStrategy =
                new LegacyFlywayMigrationConfiguration.LegacyFlywayMigrationStrategy();
        legacyFlywayMigrationStrategy.migrate(flyway);
        Map<String, Object> hibernateProperties = new HashMap<>();
        hibernateProperties.put("hibernate.hbm2ddl.auto", "update");
        legacyFlywayMigrationStrategy.customize(hibernateProperties);
        assertThat(hibernateProperties).containsEntry("hibernate.hbm2ddl.auto", "validate");
        validateHibernateSchema(productionCopyDataSource);
        assertThat(flyway.migrate().migrationsExecuted).isZero();
    }

    @ParameterizedTest
    @CsvSource({"mapping_filters_groups,query,true", "mapping_groups_roles,role,true",
            "mapping_filters_groups,query,false", "mapping_groups_roles,role,false"})
    void mergesIdenticalMappingsAndPreservesAdditionalMappings(String table, String column, boolean existingConfig) throws Exception {
        createLegacyMappingFixture(table, column);
        if (existingConfig) {
            execute("INSERT INTO config (id) VALUES (42) ON CONFLICT DO NOTHING",
                    "INSERT INTO config_" + table + " (config_id, " + table + "_key, " + table
                            + ") VALUES (42, 'group-a', 'value-a') ON CONFLICT DO NOTHING");
        }
        execute("INSERT INTO " + table + " (id, groupe, " + column
                + ") VALUES (1, 'group-a', 'value-a'), (2, 'group-a', 'value-a'), (3, 'group-b', 'value-b') ON CONFLICT DO NOTHING");

        new LegacyFlywayMigrationConfiguration.LegacyFlywayMigrationStrategy().migrate(flyway());

        assertThat(queryInt("SELECT count(*) FROM config")).isEqualTo(1);
        assertThat(queryInt("SELECT count(*) FROM config_" + table)).isEqualTo(2);
        assertThat(queryString("SELECT " + table + " FROM config_" + table + " WHERE " + table + "_key = 'group-a'"))
                .isEqualTo("value-a");
        assertThat(queryString("SELECT " + table + " FROM config_" + table + " WHERE " + table + "_key = 'group-b'"))
                .isEqualTo("value-b");
        assertThat(queryString("SELECT to_regclass('" + table + "')::text")).isNull();
        if (existingConfig) {
            assertThat(queryInt("SELECT id FROM config")).isEqualTo(42);
        }
        assertThat(flyway().migrate().migrationsExecuted).isZero();
    }

    @ParameterizedTest
    @CsvSource({"mapping_filters_groups,query", "mapping_groups_roles,role"})
    void rejectsConflictingLegacyMappingsWithoutDroppingSources(String table, String column) throws Exception {
        createLegacyMappingFixture(table, column);
        execute("INSERT INTO " + table + " (id, groupe, " + column
                + ") VALUES (1, 'group-a', 'value-a'), (2, 'group-a', 'value-b') ON CONFLICT DO NOTHING");

        assertMappingMigrationRejected(table, "Conflicting legacy mappings");

        assertThat(queryInt("SELECT count(*) FROM " + table)).isEqualTo(2);
        assertThat(queryInt("SELECT count(*) FROM config")).isZero();
        assertThat(queryInt("SELECT count(*) FROM config_" + table)).isZero();
    }

    @ParameterizedTest
    @CsvSource({"mapping_filters_groups,query,false", "mapping_groups_roles,role,false",
            "mapping_filters_groups,query,true", "mapping_groups_roles,role,true"})
    void rejectsConflictsWithExistingMappingsIncludingNullValues(String table, String column, boolean nullValue) throws Exception {
        createLegacyMappingFixture(table, column);
        String existingValue = "'value-b'";
        if (nullValue) {
            existingValue = "NULL";
        }
        execute("INSERT INTO config (id) VALUES (42) ON CONFLICT DO NOTHING",
                "INSERT INTO config_" + table + " (config_id, " + table + "_key, " + table
                        + ") VALUES (42, 'group-a', " + existingValue + ") ON CONFLICT DO NOTHING",
                "INSERT INTO " + table + " (id, groupe, " + column + ") VALUES (1, 'group-a', 'value-a') ON CONFLICT DO NOTHING");

        assertMappingMigrationRejected(table, "Conflicting existing mappings");

        assertThat(queryInt("SELECT count(*) FROM config_" + table)).isEqualTo(1);
        String persistedValue = queryString("SELECT " + table + " FROM config_" + table);
        if (nullValue) {
            assertThat(persistedValue).isNull();
        } else {
            assertThat(persistedValue).isEqualTo("value-b");
        }
    }

    @ParameterizedTest
    @CsvSource({"mapping_filters_groups,query,true", "mapping_groups_roles,role,true",
            "mapping_filters_groups,query,false", "mapping_groups_roles,role,false"})
    void rejectsNullLegacyKeysAndValues(String table, String column, boolean nullKey) throws Exception {
        createLegacyMappingFixture(table, column);
        String group = "'group-a'";
        String value = "NULL";
        if (nullKey) {
            group = "NULL";
            value = "'value-a'";
        }
        execute("INSERT INTO " + table + " (id, groupe, " + column + ") VALUES (1, " + group + ", " + value + ") ON CONFLICT DO NOTHING");

        assertMappingMigrationRejected(table, "Invalid mappings");
        assertThat(queryInt("SELECT count(*) FROM " + table)).isEqualTo(1);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void rejectsMultipleConfigurationsEvenWithoutLegacyTables(boolean withLegacyTable) throws Exception {
        if (withLegacyTable) {
            createLegacyMappingFixture("mapping_filters_groups", "query");
        } else {
            Flyway.configure().dataSource(pgSimpleDataSource).defaultSchema(schema)
                    .target("1.37.20").load().migrate();
        }
        execute("INSERT INTO config (id) VALUES (41), (42) ON CONFLICT DO NOTHING");

        assertThatThrownBy(() -> flyway().migrate()).isInstanceOf(FlywayException.class).hasMessageContaining("Ambiguous config");
        assertThat(queryInt("SELECT count(*) FROM config")).isEqualTo(2);
        if (withLegacyTable) {
            assertThat(queryString("SELECT to_regclass('mapping_filters_groups')::text")).isNotNull();
        }
    }

    @Test
    void conflictInRolesRollsBackFilterCopyAndPreservesBothSources() throws Exception {
        createLegacyMappingFixture("mapping_filters_groups", "query");
        execute("CREATE TABLE mapping_groups_roles (id BIGINT PRIMARY KEY, groupe VARCHAR(255), role TEXT)",
                "INSERT INTO mapping_filters_groups VALUES (1, 'group-a', 'filter-a') ON CONFLICT DO NOTHING",
                "INSERT INTO mapping_groups_roles VALUES (1, 'group-a', 'role-a'), (2, 'group-a', 'role-b') ON CONFLICT DO NOTHING");

        assertMappingMigrationRejected("mapping_groups_roles", "Conflicting legacy mappings");

        assertThat(queryInt("SELECT count(*) FROM mapping_filters_groups")).isEqualTo(1);
        assertThat(queryInt("SELECT count(*) FROM mapping_groups_roles")).isEqualTo(2);
        assertThat(queryInt("SELECT count(*) FROM config_mapping_filters_groups")).isZero();
        assertThat(queryInt("SELECT count(*) FROM config_mapping_groups_roles")).isZero();
        execute("UPDATE mapping_groups_roles SET role = 'role-a' WHERE id = 2");
        new LegacyFlywayMigrationConfiguration.LegacyFlywayMigrationStrategy().migrate(flyway());
        assertThat(queryInt("SELECT count(*) FROM config_mapping_filters_groups")).isEqualTo(1);
        assertThat(queryInt("SELECT count(*) FROM config_mapping_groups_roles")).isEqualTo(1);
        assertThat(queryString("SELECT to_regclass('mapping_filters_groups')::text")).isNull();
        assertThat(queryString("SELECT to_regclass('mapping_groups_roles')::text")).isNull();
    }

    private void createLegacyMappingFixture(String table, String column) throws Exception {
        Flyway.configure().dataSource(pgSimpleDataSource).defaultSchema(schema)
                .target("1.37.20").load().migrate();
        execute("CREATE TABLE " + table + " (id BIGINT PRIMARY KEY, groupe VARCHAR(255), " + column + " TEXT)");
    }

    private void assertMappingMigrationRejected(String table, String message) throws Exception {
        assertThatThrownBy(() -> flyway().migrate()).isInstanceOf(FlywayException.class).hasMessageContaining(message);
        assertThat(queryString("SELECT to_regclass('" + table + "')::text")).isNotNull();
        assertThat(flyway().info().current().getVersion().getVersion()).isEqualTo("1.37.20");
    }

    private void execute(String... statements) throws Exception {
        try (Connection connection = pgSimpleDataSource.getConnection(); Statement statement = connection.createStatement()) {
            for (String sql : statements) {
                statement.execute(sql);
            }
        }
    }

    private int queryInt(String sql) throws Exception {
        try (Connection connection = pgSimpleDataSource.getConnection(); Statement statement = connection.createStatement();
             ResultSet resultSet = statement.executeQuery(sql)) {
            assertThat(resultSet.next()).isTrue();
            return resultSet.getInt(1);
        }
    }

    private String queryString(String sql) throws Exception {
        try (Connection connection = pgSimpleDataSource.getConnection(); Statement statement = connection.createStatement();
             ResultSet resultSet = statement.executeQuery(sql)) {
            assertThat(resultSet.next()).isTrue();
            return resultSet.getString(1);
        }
    }

    private Flyway flyway() {
        return Flyway.configure().dataSource(pgSimpleDataSource).defaultSchema(schema)
                .baselineVersion("1.37.20").load();
    }

    private void validateHibernateSchema() throws Exception {
        validateHibernateSchema(pgSimpleDataSource);
    }

    private void validateHibernateSchema(PGSimpleDataSource pgSimpleDataSource) throws Exception {
        StandardServiceRegistry standardServiceRegistry = new StandardServiceRegistryBuilder()
                .applySetting("hibernate.connection.datasource", pgSimpleDataSource)
                .applySetting("hibernate.hbm2ddl.auto", "validate")
                .applySetting("hibernate.implicit_naming_strategy", "org.springframework.boot.hibernate.SpringImplicitNamingStrategy")
                .applySetting("hibernate.physical_naming_strategy", "org.hibernate.boot.model.naming.PhysicalNamingStrategySnakeCaseImpl")
                .applySetting("hibernate.cache.use_second_level_cache", "false").build();
        try {
            MetadataSources metadataSources = new MetadataSources(standardServiceRegistry);
            ClassPathScanningCandidateComponentProvider classPathScanningCandidateComponentProvider =
                    new ClassPathScanningCandidateComponentProvider(false);
            classPathScanningCandidateComponentProvider.addIncludeFilter(new AnnotationTypeFilter(Entity.class));
            for (BeanDefinition beanDefinition : classPathScanningCandidateComponentProvider
                    .findCandidateComponents("org.esupportail.esupsignature.entity")) {
                metadataSources.addAnnotatedClass(Class.forName(beanDefinition.getBeanClassName()));
            }
            try (SessionFactory sessionFactory = metadataSources.buildMetadata().buildSessionFactory()) {
                assertThat(sessionFactory.isOpen()).isTrue();
            }
        } finally {
            StandardServiceRegistryBuilder.destroy(standardServiceRegistry);
        }
    }
}
