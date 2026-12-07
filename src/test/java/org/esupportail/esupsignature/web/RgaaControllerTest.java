package org.esupportail.esupsignature.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.esupportail.esupsignature.service.utils.RgaaAuditService;
import org.junit.jupiter.api.Test;
import org.springframework.boot.info.BuildProperties;
import org.springframework.ui.ConcurrentModel;

import java.util.List;
import java.util.Properties;
import java.nio.file.Path;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class RgaaControllerTest {
    @TempDir
    Path directory;

    @Test
    void publicPagesUseTheSameLiveAssessmentInsteadOfTheWeightedAxeScore() throws Exception {
        RgaaAuditService service = mock(RgaaAuditService.class);
        when(service.assessment()).thenReturn(new ObjectMapper().createObjectNode()
                .put("conform", 3).put("nonconform", 3).put("inapplicable", 0).put("pending", 100));
        IndexController controller = controller("4.1.2", service);
        ConcurrentModel declaration = new ConcurrentModel();
        ConcurrentModel report = new ConcurrentModel();
        controller.rgaa(declaration);
        controller.rgaaReport(report);
        assertThat(declaration.getAttribute("rgaaAssessment")).isEqualTo(report.getAttribute("rgaaAssessment"));
        assertThat(declaration.getAttribute("rgaaAssessment").toString()).contains("nonconform=3", "pending=100");
    }

    @Test
    void currentReportsAreDisplayedButOldReportsAreHiddenAfterAnUpgrade() throws Exception {
        ConcurrentModel current = new ConcurrentModel();
        assertThat(controller("4.1.2").rgaa(current)).isEqualTo("rgaa");
        assertThat(current.getAttribute("rgaaAudit")).isNotNull();

        ConcurrentModel upgraded = new ConcurrentModel();
        assertThat(controller("5.0").rgaaReport(upgraded)).isEqualTo("rgaa-report");
        assertThat(upgraded.getAttribute("rgaaVersion")).isEqualTo("5.0");
        assertThat(upgraded.getAttribute("rgaaReport")).isNull();
        assertThat(upgraded.getAttribute("rgaaReportOutdated")).isEqualTo(true);
    }

    private IndexController controller(String version) throws Exception {
        return controller(version, null);
    }

    private IndexController controller(String version, RgaaAuditService service) throws Exception {
        Properties properties = new Properties();
        properties.setProperty("rgaa.version", version);
        if (service == null) {
            service = new RgaaAuditService(new ObjectMapper(), new BuildProperties(properties), directory.toString());
        }
        return new IndexController(null, null, List.of(), null, null, null, null,
                new ObjectMapper(), new BuildProperties(properties), service);
    }
}
