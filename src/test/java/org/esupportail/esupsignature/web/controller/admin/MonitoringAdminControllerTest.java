package org.esupportail.esupsignature.web.controller.admin;

import org.esupportail.esupsignature.service.CertificatService;
import org.esupportail.esupsignature.service.utils.database.DatabaseDiskService;
import org.esupportail.esupsignature.service.FlywayStatusService;
import org.esupportail.esupsignature.service.ldap.LdapPersonService;
import org.esupportail.esupsignature.service.utils.pdf.PdfService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.boot.health.actuate.endpoint.IndicatedHealthDescriptor;
import org.springframework.boot.health.actuate.endpoint.HealthEndpoint;
import org.springframework.boot.health.contributor.HealthIndicator;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.Status;

import javax.sql.DataSource;
import java.util.Map;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

class MonitoringAdminControllerTest {

    @Test
    void monitoringDisplaysInstanceDiagnosticsAndActivatesItsMenu() throws Exception {
        PdfService pdfService = mock(PdfService.class);
        CertificatService certificatService = mock(CertificatService.class);
        FlywayStatusService flywayStatusService = mock(FlywayStatusService.class);
        DatabaseDiskService databaseDiskService = mock(DatabaseDiskService.class);
        Map<String, Object> databaseDisk = Map.of("free", 1073741824L, "total", 2147483648L, "path", "/postgres");
        when(databaseDiskService.getDiskMetrics()).thenReturn(databaseDisk);
        StaticListableBeanFactory beans = new StaticListableBeanFactory();
        beans.addBean("ldapPersonService", mock(LdapPersonService.class));
        when(pdfService.getGhostscriptVersion()).thenReturn("10");
        when(certificatService.getOpenSCVersion()).thenReturn("0.26");
        MockMvc mvc = MockMvcBuilders.standaloneSetup(
                new MonitoringAdminController(pdfService, certificatService, flywayStatusService,
                        mock(DataSource.class), beans, databaseDiskService)).build();

        mvc.perform(get("/admin/monitoring"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(model().attributeDoesNotExist("databaseStatus", "disk"))
                .andExpect(model().attribute("healthEndpointAvailable", false))
                .andExpect(model().attribute("databaseDisk", databaseDisk))
                .andExpect(model().attribute("integrations", Map.of("ldap", "unknown",
                        "smsu", "notConfigured", "sympa", "notConfigured", "smb", "notConfigured",
                        "vfs", "notConfigured", "cmis", "notConfigured")))
                .andExpect(view().name("admin/monitoring"))
                .andExpect(model().attribute("adminMenu", "active"))
                .andExpect(model().attribute("activeMenu", "monitoring"))
                .andExpect(model().attribute("gsVersion", "10"))
                .andExpect(model().attribute("openscVersion", "0.26"));
        verify(flywayStatusService).getStatus();

        HealthEndpoint healthEndpoint = mock(HealthEndpoint.class);
        IndicatedHealthDescriptor health = mock(IndicatedHealthDescriptor.class);
        when(health.getStatus()).thenReturn(Status.UP);
        when(healthEndpoint.healthForPath("db")).thenReturn(health);
        when(healthEndpoint.healthForPath("ldap")).thenReturn(health);
        HealthIndicator diskSpaceHealthIndicator = mock(HealthIndicator.class);
        Map<String, Object> diskDetails = Map.of("free", 1073741824L, "total", 2147483648L, "path", "/data");
        when(diskSpaceHealthIndicator.health()).thenReturn(Health.up().withDetails(diskDetails).build());
        beans.addBean("diskSpaceHealthIndicator", diskSpaceHealthIndicator);
        IndicatedHealthDescriptor down = mock(IndicatedHealthDescriptor.class);
        when(down.getStatus()).thenReturn(Status.DOWN);
        when(healthEndpoint.healthForPath("smsu")).thenReturn(down);
        when(healthEndpoint.healthForPath("sympa")).thenThrow(new IllegalStateException());
        beans.addBean("healthEndpoint", healthEndpoint);
        beans.addBean("smsuHealthIndicator", mock(HealthIndicator.class));
        beans.addBean("sympaHealthIndicator", mock(HealthIndicator.class));
        mvc.perform(get("/admin/monitoring"))
                .andExpect(model().attribute("databaseStatus", "up"))
                .andExpect(model().attribute("disk", diskDetails))
                .andExpect(model().attribute("healthEndpointAvailable", true))
                .andExpect(model().attribute("integrations", Map.of("ldap", "up",
                        "smsu", "down", "sympa", "unknown", "smb", "notConfigured",
                        "vfs", "notConfigured", "cmis", "notConfigured")));
        verify(healthEndpoint, never()).healthForPath("smb");
        when(diskSpaceHealthIndicator.health()).thenReturn(Health.down().build());
        mvc.perform(get("/admin/monitoring"))
                .andExpect(model().attributeDoesNotExist("disk"));
    }
}
