package org.esupportail.esupsignature.dto.page.admin;

import java.util.List;

public record FlywayStatusDto(
        boolean available,
        boolean healthy,
        String currentVersion,
        int pendingCount,
        String error,
        List<Migration> migrations
) {

    public record Migration(
            String version,
            String description,
            String type,
            String state,
            String installedOn,
            Integer executionTime
    ) {
    }
}
