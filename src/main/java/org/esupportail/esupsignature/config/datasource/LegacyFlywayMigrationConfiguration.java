package org.esupportail.esupsignature.config.datasource;

import org.flywaydb.core.Flyway;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.flyway.autoconfigure.FlywayConfigurationCustomizer;
import org.springframework.boot.flyway.autoconfigure.FlywayMigrationStrategy;
import org.springframework.boot.hibernate.autoconfigure.HibernatePropertiesCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Configuration(proxyBeanMethods = false)
public class LegacyFlywayMigrationConfiguration {

    static final String BASELINE_VERSION = "1.37.20";
    static final String BASELINE_DESCRIPTION = "Pre-Flyway schema managed by Hibernate";

    @Bean
    FlywayConfigurationCustomizer legacyBaselineConfigurationCustomizer() {
        return configuration -> configuration
                .baselineVersion(BASELINE_VERSION)
                .baselineDescription(BASELINE_DESCRIPTION);
    }

    @Bean
    LegacyFlywayMigrationStrategy legacyFlywayMigrationStrategy() {
        return new LegacyFlywayMigrationStrategy();
    }

    static final class LegacyFlywayMigrationStrategy
            implements FlywayMigrationStrategy, HibernatePropertiesCustomizer {

        private static final Logger logger = LoggerFactory.getLogger(LegacyFlywayMigrationStrategy.class);
        private static final String HIBERNATE_DDL_AUTO = "hibernate.hbm2ddl.auto";
        private static final Set<String> LEGACY_SCHEMA_MARKERS = Set.of(
                "appli_version",
                "document",
                "sign_book",
                "sign_request",
                "user_account",
                "workflow"
        );

        @Override
        public void migrate(Flyway flyway) {
            try (Connection connection = flyway.getConfiguration().getDataSource().getConnection()) {
                String schema = flyway.getConfiguration().getDefaultSchema();
                MigrationPrecheck.Report report = new MigrationPrecheck().inspect(connection, schema,
                        flyway.getConfiguration().getTable());
                for (String warning : report.getWarnings()) {
                    logger.warn("{}", warning);
                }
                report.requireCompatible();
            } catch (SQLException e) {
                throw new IllegalStateException(MigrationPrecheck.message("inspection"), e);
            }
            if (isLegacySchemaWithoutFlywayHistory(flyway)) {
                logger.warn("Legacy esup-signature schema detected without Flyway history; " +
                        "creating the automatic {} baseline", BASELINE_VERSION);
                flyway.baseline();
            }
            flyway.migrate();
        }

        @Override
        public void customize(Map<String, Object> hibernateProperties) {
            hibernateProperties.put(HIBERNATE_DDL_AUTO, "validate");
        }

        private boolean isLegacySchemaWithoutFlywayHistory(Flyway flyway) {
            try (Connection connection = flyway.getConfiguration().getDataSource().getConnection()) {
                Set<String> tables = tableNames(connection, flyway.getConfiguration().getDefaultSchema());
                String historyTable = flyway.getConfiguration().getTable().toLowerCase(Locale.ROOT);
                return !tables.contains(historyTable) && tables.containsAll(LEGACY_SCHEMA_MARKERS);
            } catch (SQLException e) {
                throw new IllegalStateException("Unable to inspect the database before Flyway migration", e);
            }
        }

        private Set<String> tableNames(Connection connection, String configuredSchema) throws SQLException {
            String schema = configuredSchema;
            if (schema == null) {
                schema = connection.getSchema();
            }
            DatabaseMetaData metadata = connection.getMetaData();
            Set<String> tables = new HashSet<>();
            try (ResultSet resultSet = metadata.getTables(connection.getCatalog(), schema, null,
                    new String[]{"TABLE"})) {
                while (resultSet.next()) {
                    tables.add(resultSet.getString("TABLE_NAME").toLowerCase(Locale.ROOT));
                }
            }
            return tables;
        }
    }
}
