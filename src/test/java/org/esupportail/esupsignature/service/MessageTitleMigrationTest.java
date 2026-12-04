package org.esupportail.esupsignature.service;

import org.esupportail.esupsignature.config.datasource.MigrationTestSupport;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@EnabledIfSystemProperty(named = "message.test.jdbc-url", matches = "jdbc:postgresql:.*")
class MessageTitleMigrationTest {
    @Test
    void addsTitleWithoutChangingExistingMessagesAndCanBeReapplied() throws Exception {
        String schema = "message_test_" + UUID.randomUUID().toString().replace("-", "");
        try (Connection connection = DriverManager.getConnection(System.getProperty("message.test.jdbc-url"));
             Statement statement = connection.createStatement()) {
            statement.execute("CREATE SCHEMA " + schema);
            try {
                connection.setSchema(schema);
                statement.execute("CREATE TABLE message (id BIGINT PRIMARY KEY, text TEXT)");
                statement.execute("INSERT INTO message (id, text) SELECT 1, '<p>Information</p>' WHERE NOT EXISTS (SELECT 1 FROM message WHERE id = 1)");
                String migration = MigrationTestSupport.section("message_title")
                        .getContentAsString(StandardCharsets.UTF_8);
                statement.execute(migration);
                statement.execute("UPDATE message SET title = 'Maintenance' WHERE id = 1");
                statement.execute(migration);
                try (ResultSet rows = statement.executeQuery("SELECT text, title FROM message WHERE id = 1")) {
                    assertThat(rows.next()).isTrue();
                    assertThat(rows.getString("text")).isEqualTo("<p>Information</p>");
                    assertThat(rows.getString("title")).isEqualTo("Maintenance");
                }
            } finally {
                statement.execute("DROP SCHEMA " + schema + " CASCADE");
            }
        }
    }
}
