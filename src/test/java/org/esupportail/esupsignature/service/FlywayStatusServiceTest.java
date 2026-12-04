package org.esupportail.esupsignature.service;

import org.esupportail.esupsignature.dto.page.admin.FlywayStatusDto;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationInfo;
import org.flywaydb.core.api.MigrationInfoService;
import org.flywaydb.core.api.MigrationState;
import org.flywaydb.core.api.MigrationVersion;
import org.flywaydb.core.extensibility.MigrationType;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;

import java.util.Date;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class FlywayStatusServiceTest {

    @Test
    void reportsFlywayAsUnavailableWhenThereIsNoBean() {
        FlywayStatusService service = new FlywayStatusService(
                new DefaultListableBeanFactory().getBeanProvider(Flyway.class));

        FlywayStatusDto status = service.getStatus();

        assertFalse(status.available());
        assertFalse(status.healthy());
        assertNotNull(status.error());
    }

    @Test
    void exposesCurrentVersionAndAppliedHistory() {
        Flyway flyway = mock(Flyway.class);
        MigrationInfoService infoService = mock(MigrationInfoService.class);
        MigrationInfo migration = mock(MigrationInfo.class);
        when(flyway.info()).thenReturn(infoService);
        when(infoService.current()).thenReturn(migration);
        when(infoService.pending()).thenReturn(new MigrationInfo[0]);
        when(infoService.all()).thenReturn(new MigrationInfo[]{migration});
        when(infoService.applied()).thenReturn(new MigrationInfo[]{migration});
        when(migration.getVersion()).thenReturn(MigrationVersion.fromVersion("1.37.20"));
        when(migration.getDescription()).thenReturn("Initial schema");
        MigrationType migrationType = mock(MigrationType.class);
        when(migrationType.name()).thenReturn("SQL");
        when(migration.getType()).thenReturn(migrationType);
        when(migration.getState()).thenReturn(MigrationState.SUCCESS);
        when(migration.getInstalledRank()).thenReturn(1);
        when(migration.getInstalledOn()).thenReturn(new Date());
        when(migration.getExecutionTime()).thenReturn(123);
        DefaultListableBeanFactory beanFactory = new DefaultListableBeanFactory();
        beanFactory.registerSingleton("flyway", flyway);

        FlywayStatusDto status = new FlywayStatusService(
                beanFactory.getBeanProvider(Flyway.class)).getStatus();

        assertTrue(status.available());
        assertTrue(status.healthy());
        assertEquals("1.37.20", status.currentVersion());
        assertEquals(0, status.pendingCount());
        assertEquals(1, status.migrations().size());
        assertEquals(123, status.migrations().getFirst().executionTime());
    }
}
