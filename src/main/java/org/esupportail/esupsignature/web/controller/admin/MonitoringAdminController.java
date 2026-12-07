package org.esupportail.esupsignature.web.controller.admin;

import com.zaxxer.hikari.HikariDataSource;
import com.zaxxer.hikari.HikariPoolMXBean;
import jakarta.servlet.http.HttpServletResponse;
import org.esupportail.esupsignature.service.CertificatService;
import org.esupportail.esupsignature.service.utils.database.DatabaseDiskService;
import org.esupportail.esupsignature.service.FlywayStatusService;
import org.esupportail.esupsignature.service.utils.pdf.PdfService;
import org.springframework.beans.factory.BeanFactory;
import org.springframework.boot.health.actuate.endpoint.HealthDescriptor;
import org.springframework.boot.health.actuate.endpoint.HealthEndpoint;
import org.springframework.boot.health.contributor.HealthIndicator;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;

import javax.sql.DataSource;
import java.lang.management.ManagementFactory;
import java.lang.management.MemoryUsage;
import java.lang.management.ThreadInfo;
import java.lang.management.ThreadMXBean;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Controller
@RequestMapping("/admin/monitoring")
@PreAuthorize("hasRole('ROLE_ADMIN')")
public class MonitoringAdminController {

    private final PdfService pdfService;
    private final CertificatService certificatService;
    private final FlywayStatusService flywayStatusService;
    private final DatabaseDiskService databaseDiskService;
    private final DataSource dataSource;
    private final BeanFactory beanFactory;

    public MonitoringAdminController(PdfService pdfService, CertificatService certificatService,
                                     FlywayStatusService flywayStatusService, DataSource dataSource,
                                     BeanFactory beanFactory, DatabaseDiskService databaseDiskService) {
        this.pdfService = pdfService;
        this.certificatService = certificatService;
        this.flywayStatusService = flywayStatusService;
        this.dataSource = dataSource;
        this.beanFactory = beanFactory;
        this.databaseDiskService = databaseDiskService;
    }

    @GetMapping
    public String monitoring(Model model, HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
        model.addAttribute("adminMenu", "active");
        model.addAttribute("activeMenu", "monitoring");
        model.addAttribute("gsVersion", pdfService.getGhostscriptVersion());
        model.addAttribute("openscVersion", certificatService.getOpenSCVersion());
        model.addAttribute("flywayStatus", flywayStatusService.getStatus());
        addJvmMetrics(model);
        addPoolMetrics(model);
        addHealthStatuses(model);
        addDiskMetrics(model);
        model.addAttribute("databaseDisk", databaseDiskService.getDiskMetrics());
        return "admin/monitoring";
    }

    private void addJvmMetrics(Model model) {
        MemoryUsage heap = ManagementFactory.getMemoryMXBean().getHeapMemoryUsage();
        model.addAttribute("memory", Map.of("heapUsed", heap.getUsed(), "heapCommitted", heap.getCommitted(),
                "heapMax", heap.getMax(),
                "nonHeapUsed", ManagementFactory.getMemoryMXBean().getNonHeapMemoryUsage().getUsed()));
        if (heap.getMax() > 0) {
            model.addAttribute("heapPercent", Math.round(100.0 * heap.getUsed() / heap.getMax()));
        }

        ThreadMXBean threadMXBean = ManagementFactory.getThreadMXBean();
        Map<Thread.State, Integer> threadStates = new EnumMap<>(Thread.State.class);
        for (ThreadInfo threadInfo : threadMXBean.getThreadInfo(threadMXBean.getAllThreadIds(), 0)) {
            if (threadInfo != null) {
                threadStates.merge(threadInfo.getThreadState(), 1, Integer::sum);
            }
        }
        model.addAttribute("threadStates", threadStates);
        model.addAttribute("threads", Map.of("threadCount", threadMXBean.getThreadCount(),
                "threadPeak", threadMXBean.getPeakThreadCount(), "daemonCount", threadMXBean.getDaemonThreadCount()));
    }

    private void addPoolMetrics(Model model) {
        if (dataSource instanceof HikariDataSource hikariDataSource && hikariDataSource.getHikariPoolMXBean() != null) {
            HikariPoolMXBean pool = hikariDataSource.getHikariPoolMXBean();
            model.addAttribute("pool", Map.of("active", pool.getActiveConnections(), "idle", pool.getIdleConnections(),
                    "waiting", pool.getThreadsAwaitingConnection(), "total", pool.getTotalConnections(),
                    "max", hikariDataSource.getMaximumPoolSize()));
        }
    }

    private void addHealthStatuses(Model model) {
        Map<String, String> integrations = new LinkedHashMap<>();
        model.addAttribute("integrations", integrations);
        HealthEndpoint healthEndpoint = beanFactory.getBeanProvider(HealthEndpoint.class).getIfAvailable();
        model.addAttribute("healthEndpointAvailable", healthEndpoint != null);
        if (healthEndpoint != null) {
            model.addAttribute("databaseStatus", getStatus(healthEndpoint, "db"));
        }
        integrations.put("ldap", getConnectorStatus(healthEndpoint, "ldap", "ldapPersonService"));
        for (String component : List.of("smsu", "sympa", "smb", "vfs", "cmis")) {
            integrations.put(component, getConnectorStatus(healthEndpoint, component, component + "HealthIndicator"));
        }
    }

    private void addDiskMetrics(Model model) {
        if (beanFactory.containsBean("diskSpaceHealthIndicator")) {
            HealthIndicator healthIndicator = beanFactory.getBean("diskSpaceHealthIndicator", HealthIndicator.class);
            Map<String, Object> details = healthIndicator.health().getDetails();
            if (details.get("free") instanceof Number && details.get("total") instanceof Number) {
                model.addAttribute("disk", details);
            }
        }
    }

    private String getConnectorStatus(HealthEndpoint healthEndpoint, String component, String beanName) {
        if (!beanFactory.containsBean(beanName)) {
            return "notConfigured";
        }
        if (healthEndpoint != null) {
            String status = getStatus(healthEndpoint, component);
            if (status != null) {
                return status;
            }
        }
        return "unknown";
    }

    private String getStatus(HealthEndpoint endpoint, String component) {
        try {
            HealthDescriptor health = endpoint.healthForPath(component);
            if (health == null) {
                return null;
            }
            return switch (health.getStatus().getCode().toLowerCase(Locale.ROOT)) {
                case "up" -> "up";
                case "down" -> "down";
                case "out_of_service" -> "outOfService";
                default -> "unknown";
            };
        } catch (RuntimeException exception) {
            return null;
        }
    }
}
