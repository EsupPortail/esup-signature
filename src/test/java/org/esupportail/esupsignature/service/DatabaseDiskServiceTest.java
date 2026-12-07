package org.esupportail.esupsignature.service;

import org.esupportail.esupsignature.service.utils.database.DatabaseDiskService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mockStatic;

class DatabaseDiskServiceTest {

    @TempDir
    Path dataDirectory;

    @Test
    void measuresLocalPostgresqlPartitionDirectlyWithJava() throws Exception {
        for (String url : new String[]{"jdbc:postgresql://localhost/db", "jdbc:postgresql://127.0.0.1/db",
                "jdbc:postgresql://[::1]/db", "jdbc:postgresql:db"}) {
            Map<String, Object> metrics = new DatabaseDiskService(url, dataDirectory.toString()).getDiskMetrics();
            assertThat(metrics).containsEntry("path", dataDirectory.toString())
                    .containsEntry("total", Files.getFileStore(dataDirectory).getTotalSpace());
            assertThat(((Number) metrics.get("free")).longValue()).isBetween(0L, (Long) metrics.get("total"));
        }
    }

    @Test
    void skipsRemoteAndAmbiguousDatabasesEvenWhenPathExistsLocally() {
        try (MockedStatic<Files> files = mockStatic(Files.class)) {
            for (String url : new String[]{"jdbc:postgresql://remote.example/db", "jdbc:postgresql://db/db", "jdbc:postgresql://192.0.2.1/db",
                    "jdbc:postgresql://localhost,remote.example/db", "jdbc:postgresql://[::1],remote.example/db",
                    "jdbc:h2:mem:test", "", null}) {
                assertThat(new DatabaseDiskService(url, dataDirectory.toString()).getDiskMetrics()).isNull();
            }
            files.verifyNoInteractions();
        }
    }

    @Test
    void silentlySkipsMissingOrInvalidPaths() {
        for (String path : new String[]{dataDirectory.resolve("missing").toString(), "relative/path", "", "bad\0path", null}) {
            assertThat(new DatabaseDiskService("jdbc:postgresql://localhost/db", path).getDiskMetrics()).isNull();
        }
    }
}
