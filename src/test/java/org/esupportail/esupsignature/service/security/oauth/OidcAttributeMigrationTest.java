package org.esupportail.esupsignature.service.security.oauth;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@EnabledIfSystemProperty(named = "oidc.test.jdbc-url", matches = "jdbc:postgresql:.*")
class OidcAttributeMigrationTest {

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void migratesStandardAndAfpiSchemasWithoutLosingAccountsOrAttributes(boolean afpi) throws Exception {
        String url = System.getProperty("oidc.test.jdbc-url");
        String schema = "oidc_test_" + UUID.randomUUID().toString().replace("-", "");
        try (Connection connection = DriverManager.getConnection(url); Statement sql = connection.createStatement()) {
            sql.execute("CREATE SCHEMA " + schema);
            try {
                Flyway.configure().dataSource(url, null, null).schemas(schema).defaultSchema(schema)
                        .target("1.37.20").load().migrate();
                connection.setSchema(schema);
                String type = "ldap";
                if (afpi) {
                    type = "azuread";
                }
                if (afpi) {
                    sql.execute("CREATE TABLE user_oidc_attributes (user_id BIGINT NOT NULL REFERENCES user_account(id), attribute_key VARCHAR(255) NOT NULL, attribute_value VARCHAR(1000), PRIMARY KEY(user_id, attribute_key))");
                    sql.execute("ALTER TABLE user_account ADD CONSTRAINT user_account_user_type_check CHECK (user_type IN ('ldap', 'shib', 'external', 'system', 'group', 'azuread'))");
                }
                sql.execute("INSERT INTO user_account(id, eppn, email, user_type) VALUES (900, 'legacy@example.org', 'legacy@example.org', '" + type + "')");
                sql.execute("INSERT INTO user_roles(user_id, roles) VALUES (900, 'ROLE_USER')");
                if (afpi) {
                    sql.execute("INSERT INTO user_oidc_attributes VALUES (900, 'titre', 'Responsable')");
                    sql.execute("INSERT INTO field(id, ext_value_service_name, ext_value_type, ext_value_return) VALUES (901, 'azuread', 'claims', 'titre')");
                }
                sql.execute("INSERT INTO field(id, ext_value_service_name, ext_value_type, ext_value_return) VALUES (902, 'ldap', 'person', 'title')");
                Flyway flyway = Flyway.configure().dataSource(url, null, null).schemas(schema).defaultSchema(schema).load();
                flyway.migrate();
                flyway.validate();
                assertThat(flyway.migrate().migrationsExecuted).isZero();
                try (ResultSet rows = sql.executeQuery("SELECT id, eppn, user_type FROM user_account WHERE id=900")) {
                    assertThat(rows.next()).isTrue();
                    assertThat(rows.getString("eppn")).isEqualTo("legacy@example.org");
                    String expectedType = "ldap";
                    if (afpi) {
                        expectedType = "oidc";
                    }
                    assertThat(rows.getString("user_type")).isEqualTo(expectedType);
                }
                try (ResultSet rows = sql.executeQuery("SELECT roles FROM user_roles WHERE user_id=900")) {
                    assertThat(rows.next()).isTrue();
                    assertThat(rows.getString(1)).isEqualTo("ROLE_USER");
                }
                try (ResultSet rows = sql.executeQuery("SELECT ext_value_service_name FROM field WHERE id=902")) {
                    assertThat(rows.next()).isTrue();
                    assertThat(rows.getString(1)).isEqualTo("ldap");
                }
                if (afpi) {
                    try (ResultSet rows = sql.executeQuery("SELECT ext_value_service_name, ext_value_return FROM field WHERE id=901")) {
                        assertThat(rows.next()).isTrue();
                        assertThat(rows.getString(1)).isEqualTo("oidc");
                        assertThat(rows.getString(2)).isEqualTo("titre");
                    }
                    try (ResultSet rows = sql.executeQuery("SELECT attribute_value FROM user_oidc_attributes WHERE user_id=900 AND attribute_key='titre'")) {
                        assertThat(rows.next()).isTrue();
                        assertThat(rows.getString(1)).isEqualTo("Responsable");
                    }
                } else {
                    sql.execute("INSERT INTO user_oidc_attributes VALUES (900, 'titre', 'Responsable')");
                    sql.execute("UPDATE user_account SET user_type='oidc' WHERE id=900");
                }
            } finally {
                connection.setSchema("public");
                sql.execute("DROP SCHEMA " + schema + " CASCADE");
            }
        }
    }
}
