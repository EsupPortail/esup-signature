package org.esupportail.esupsignature.service;

import org.esupportail.esupsignature.dto.page.admin.FlywayStatusDto;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationInfo;
import org.flywaydb.core.api.MigrationInfoService;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.Date;
import java.util.List;

@Service
public class FlywayStatusService {

    private static final DateTimeFormatter DATE_FORMATTER =
            DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss");

    private final ObjectProvider<Flyway> flywayProvider;

    public FlywayStatusService(ObjectProvider<Flyway> flywayProvider) {
        this.flywayProvider = flywayProvider;
    }

    public FlywayStatusDto getStatus() {
        Flyway flyway = flywayProvider.getIfAvailable();
        if (flyway == null) {
            return new FlywayStatusDto(false, false, null, 0,
                    "Flyway n'est pas activé pour cette instance.", List.of());
        }

        try {
            MigrationInfoService info = flyway.info();
            MigrationInfo current = info.current();
            MigrationInfo[] pending = info.pending();
            boolean failed = Arrays.stream(info.all())
                    .anyMatch(migration -> migration.getState().isFailed());
            List<FlywayStatusDto.Migration> migrations = Arrays.stream(info.applied())
                    .sorted((left, right) -> Integer.compare(
                            rank(right), rank(left)))
                    .map(this::toDto)
                    .toList();

            return new FlywayStatusDto(
                    true,
                    !failed && pending.length == 0,
                    current != null && current.getVersion() != null
                            ? current.getVersion().getVersion() : null,
                    pending.length,
                    null,
                    migrations
            );
        } catch (RuntimeException e) {
            return new FlywayStatusDto(true, false, null, 0,
                    e.getMessage(), List.of());
        }
    }

    private FlywayStatusDto.Migration toDto(MigrationInfo migration) {
        return new FlywayStatusDto.Migration(
                migration.getVersion() != null ? migration.getVersion().getVersion() : "—",
                migration.getDescription(),
                migration.getType().name(),
                migration.getState().getDisplayName(),
                formatDate(migration.getInstalledOn()),
                migration.getExecutionTime()
        );
    }

    private static int rank(MigrationInfo migration) {
        return migration.getInstalledRank() != null ? migration.getInstalledRank() : 0;
    }

    private static String formatDate(Date date) {
        if (date == null) {
            return "—";
        }
        return DATE_FORMATTER.format(date.toInstant().atZone(ZoneId.systemDefault()));
    }
}
