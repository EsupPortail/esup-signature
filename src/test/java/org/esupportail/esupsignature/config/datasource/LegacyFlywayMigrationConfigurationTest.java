package org.esupportail.esupsignature.config.datasource;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.configuration.Configuration;
import org.flywaydb.core.api.configuration.FluentConfiguration;
import org.hsqldb.jdbc.JDBCDataSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.flyway.autoconfigure.FlywayConfigurationCustomizer;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class LegacyFlywayMigrationConfigurationTest {

    @Test
    void migratesEmptySchemaWithoutBaseline() {
        Flyway flyway = flyway(dataSource());
        LegacyFlywayMigrationConfiguration.LegacyFlywayMigrationStrategy strategy =
                new LegacyFlywayMigrationConfiguration.LegacyFlywayMigrationStrategy();

        strategy.migrate(flyway);

        verify(flyway, never()).baseline();
        verify(flyway).migrate();
    }

    @Test
    void refusesIncompleteLegacySchemaBeforeBaseline() throws SQLException {
        DataSource dataSource = dataSource();
        execute(dataSource,
                "create table appli_version (id bigint primary key)",
                "create table document (id bigint primary key)",
                "create table sign_book (id bigint primary key)",
                "create table sign_request (id bigint primary key)",
                "create table user_account (id bigint primary key)",
                "create table workflow (id bigint primary key)");
        Flyway flyway = flyway(dataSource);
        LegacyFlywayMigrationConfiguration.LegacyFlywayMigrationStrategy strategy =
                new LegacyFlywayMigrationConfiguration.LegacyFlywayMigrationStrategy();

        org.junit.jupiter.api.Assertions.assertThrows(IllegalStateException.class, () -> strategy.migrate(flyway));
        verify(flyway, never()).baseline();
        verify(flyway, never()).migrate();
    }

    @Test
    void refusesUnrecognizedNonEmptySchema() throws SQLException {
        DataSource dataSource = dataSource();
        execute(dataSource, "create table unrelated_table (id bigint primary key)");
        Flyway flyway = flyway(dataSource);
        LegacyFlywayMigrationConfiguration.LegacyFlywayMigrationStrategy strategy =
                new LegacyFlywayMigrationConfiguration.LegacyFlywayMigrationStrategy();

        org.junit.jupiter.api.Assertions.assertThrows(IllegalStateException.class, () -> strategy.migrate(flyway));

        verify(flyway, never()).baseline();
        verify(flyway, never()).migrate();
        Map<String, Object> hibernateProperties = new HashMap<>();
        strategy.customize(hibernateProperties);
        assertEquals("validate", hibernateProperties.get("hibernate.hbm2ddl.auto"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"update", "create", "create-drop", "none", "validate"})
    void forcesValidationWhenFlywayHistoryAlreadyExists(String configuredDdlAuto) throws SQLException {
        DataSource dataSource = dataSource();
        execute(dataSource,
                "create table appli_version (id bigint primary key)",
                "create table document (id bigint primary key)",
                "create table sign_book (id bigint primary key)",
                "create table sign_request (id bigint primary key)",
                "create table user_account (id bigint primary key)",
                "create table workflow (id bigint primary key)",
                "create table \"flyway_schema_history\" (installed_rank integer primary key, version varchar(50), success boolean)",
                "insert into \"flyway_schema_history\" values (1, '2.0.0', true)");
        Flyway flyway = flyway(dataSource);
        LegacyFlywayMigrationConfiguration.LegacyFlywayMigrationStrategy strategy =
                new LegacyFlywayMigrationConfiguration.LegacyFlywayMigrationStrategy();

        strategy.migrate(flyway);

        verify(flyway, never()).baseline();
        verify(flyway).migrate();
        Map<String, Object> hibernateProperties = new HashMap<>();
        hibernateProperties.put("hibernate.hbm2ddl.auto", configuredDdlAuto);
        strategy.customize(hibernateProperties);
        assertEquals("validate", hibernateProperties.get("hibernate.hbm2ddl.auto"));
    }

    @Test
    void configuresTheExpectedBaselineVersion() {
        FlywayConfigurationCustomizer customizer =
                new LegacyFlywayMigrationConfiguration().legacyBaselineConfigurationCustomizer();
        FluentConfiguration configuration = Flyway.configure();

        customizer.customize(configuration);

        assertEquals(LegacyFlywayMigrationConfiguration.BASELINE_VERSION,
                configuration.getBaselineVersion().getVersion());
        assertEquals(LegacyFlywayMigrationConfiguration.BASELINE_DESCRIPTION,
                configuration.getBaselineDescription());
    }

    private Flyway flyway(DataSource dataSource) {
        Configuration configuration = mock(Configuration.class);
        when(configuration.getDataSource()).thenReturn(dataSource);
        when(configuration.getDefaultSchema()).thenReturn(null);
        when(configuration.getTable()).thenReturn("flyway_schema_history");
        Flyway flyway = mock(Flyway.class);
        when(flyway.getConfiguration()).thenReturn(configuration);
        return flyway;
    }

    private DataSource dataSource() {
        JDBCDataSource dataSource = new JDBCDataSource();
        dataSource.setUrl("jdbc:hsqldb:mem:" + UUID.randomUUID());
        dataSource.setUser("sa");
        dataSource.setPassword("");
        return dataSource;
    }

    private void execute(DataSource dataSource, String... statements) throws SQLException {
        try (Connection connection = dataSource.getConnection();
             Statement statement = connection.createStatement()) {
            for (String sql : statements) {
                statement.execute(sql);
            }
        }
    }
}
