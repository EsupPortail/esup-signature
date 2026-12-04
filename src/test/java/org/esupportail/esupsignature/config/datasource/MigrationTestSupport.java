package org.esupportail.esupsignature.config.datasource;

import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

public final class MigrationTestSupport {

    private MigrationTestSupport() {
    }

    public static void prepareV2(java.sql.Connection connection, String version) throws java.sql.SQLException {
        try (java.sql.Statement statement = connection.createStatement()) {
            statement.execute("ALTER TABLE appli_version ADD COLUMN IF NOT EXISTS marker_key VARCHAR(100)");
            statement.execute("ALTER TABLE appli_version ADD COLUMN IF NOT EXISTS application_version VARCHAR(100)");
            statement.execute("ALTER TABLE appli_version ADD COLUMN IF NOT EXISTS prepared_at TIMESTAMP WITHOUT TIME ZONE");
            statement.execute("INSERT INTO appli_version (id, esup_signature_version) SELECT 999, '1.37.30' "
                    + "WHERE NOT EXISTS (SELECT 1 FROM appli_version) ON CONFLICT DO NOTHING");
        }
        try (java.sql.PreparedStatement preparedStatement = connection.prepareStatement(
                "UPDATE appli_version SET marker_key = 'v2_ready_from_1_37_35', application_version = ?, "
                        + "prepared_at = TIMESTAMP '2026-01-01 12:00:00' WHERE id = (SELECT min(id) FROM appli_version)")) {
            preparedStatement.setString(1, version);
            preparedStatement.executeUpdate();
        }
    }

    public static ByteArrayResource section(String name) throws IOException {
        String migration = new ClassPathResource("db/migration/V2.0.0__migrate_to_v2.sql")
                .getContentAsString(StandardCharsets.UTF_8);
        String marker = "-- Section: " + name + "\n";
        int start = migration.indexOf(marker);
        if (start < 0) {
            throw new IllegalArgumentException("Missing migration section: " + name);
        }
        start += marker.length();
        int end = migration.indexOf("-- Section: ", start);
        if (end < 0) {
            end = migration.length();
        }
        return new ByteArrayResource(migration.substring(start, end).getBytes(StandardCharsets.UTF_8));
    }
}
