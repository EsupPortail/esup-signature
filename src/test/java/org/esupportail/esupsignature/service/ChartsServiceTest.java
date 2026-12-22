package org.esupportail.esupsignature.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.esupportail.esupsignature.dto.projection.chart.CountByYearsChartProjectionDto;
import org.esupportail.esupsignature.dto.projection.chart.WorkflowStatusChartProjectionDto;
import org.esupportail.esupsignature.repository.AuditStepRepository;
import org.esupportail.esupsignature.repository.LogRepository;
import org.esupportail.esupsignature.repository.WorkflowRepository;
import org.esupportail.esupsignature.repository.SignBookRepository;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.StaticMessageSource;

import java.util.List;
import java.util.Date;
import java.time.LocalDate;
import java.time.ZoneId;
import java.math.BigDecimal;
import org.esupportail.esupsignature.dto.projection.chart.WorkflowDurationChartProjectionDto;
import org.esupportail.esupsignature.dto.projection.chart.SignatureLevelChartProjectionDto;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ChartsServiceTest {
    private final LogRepository logs = mock(LogRepository.class);
    private final AuditStepRepository audits = mock(AuditStepRepository.class);
    private final WorkflowRepository workflows = mock(WorkflowRepository.class);
    private final StaticMessageSource messages = new StaticMessageSource();
    private final SignBookRepository signBooks = mock(SignBookRepository.class);
    private final ChartsService service = new ChartsService(logs, audits, workflows, messages, signBooks);

    @Test
    void queriesAllDatesWithoutBounds() {
        service.getSignsByYears(null, null);
        service.getWorkflowDurations(null, null, "system");
        service.getDistributions(null, null);
        verify(logs).countAllByYears(null, null);
        verify(logs).countAllRefusedByYears(null, null);
        verify(audits).countAllByYears(null, null);
        verify(audits).countAllCertByYears(null, null);
        verify(audits).countSignatureLevelsByPeriod(null, null);
        verify(signBooks).findWorkflowDurations(null, null, "system");
        verify(signBooks).countStatusesByPeriod(null, null);
        verify(signBooks).countArchiveStatusesByPeriod(null, null);
    }

    @Test
    void alignsMissingYearsAndKeepsCertificateCountsSeparate() throws Exception {
        for (String key : List.of("documents", "certificates", "signatures", "refused", "documentsLine", "signaturesLine", "refusedLine")) {
            messages.addMessage("charts." + key, Locale.getDefault(), key);
        }
        CountByYearsChartProjectionDto documents = year("2025", "8");
        CountByYearsChartProjectionDto signatures = year("2024", "7");
        CountByYearsChartProjectionDto certificates = year("2024", "2");
        CountByYearsChartProjectionDto refused = year("2026", "1");
        when(logs.countAllByYears(any(Date.class), any(Date.class))).thenReturn(List.of(documents));
        when(audits.countAllByYears(any(Date.class), any(Date.class))).thenReturn(List.of(signatures));
        when(audits.countAllCertByYears(any(Date.class), any(Date.class))).thenReturn(List.of(certificates));
        when(logs.countAllRefusedByYears(any(Date.class), any(Date.class))).thenReturn(List.of(refused));
        JsonNode option = new ObjectMapper().readTree(service.getSignsByYears(LocalDate.of(2024, 1, 1), LocalDate.of(2026, 12, 31)));
        Date start = Date.from(LocalDate.of(2024, 1, 1).atStartOfDay(ZoneId.systemDefault()).toInstant());
        Date end = Date.from(LocalDate.of(2027, 1, 1).atStartOfDay(ZoneId.systemDefault()).toInstant());
        verify(logs).countAllByYears(start, end);
        verify(logs).countAllRefusedByYears(start, end);
        verify(audits).countAllByYears(start, end);
        verify(audits).countAllCertByYears(start, end);
        assertEquals("[\"2024\",\"2025\",\"2026\"]", option.path("xAxis").path("data").toString());
        assertEquals("[0,8,0]", option.path("series").get(0).path("data").toString());
        assertEquals("[2,0,0]", option.path("series").get(1).path("data").toString());
        assertEquals("[5,0,0]", option.path("series").get(2).path("data").toString());
        assertEquals("[0,0,1]", option.path("series").get(3).path("data").toString());
        JsonNode series = option.path("series");
        assertEquals(7, series.size());
        for (int index = 0; index < 4; index++) {
            assertEquals("bar", series.get(index).path("type").asText());
        }
        assertFalse(series.get(0).has("stack"));
        assertEquals("signatures", series.get(1).path("stack").asText());
        assertEquals("signatures", series.get(2).path("stack").asText());
        assertFalse(series.get(3).has("stack"));
        for (int index = 4; index < 7; index++) {
            assertEquals("line", series.get(index).path("type").asText());
        }
        assertEquals(series.get(0).path("data"), series.get(4).path("data"));
        assertEquals("[7,0,0]", series.get(5).path("data").toString());
        assertEquals(series.get(3).path("data"), series.get(6).path("data"));
    }

    @Test
    void handlesEmptyChartsAndTranslatesStatuses() throws Exception {
        assertEquals("", service.getSignsByYears(LocalDate.of(2024, 1, 1), LocalDate.of(2026, 12, 31)));
        assertNull(service.getWorkflowSignBooksStatus(1L));
        messages.addMessage("signbook.status.draft", Locale.getDefault(), "Brouillon");
        WorkflowStatusChartProjectionDto count = mock(WorkflowStatusChartProjectionDto.class);
        when(count.getStatus()).thenReturn("draft");
        when(count.getCount()).thenReturn(3);
        when(workflows.findWorkflowStatusCount(1L)).thenReturn(List.of(count));
        JsonNode data = new ObjectMapper().readTree(service.getWorkflowSignBooksStatus(1L))
                .path("series").get(0).path("data").get(0);
        assertEquals("Brouillon", data.path("name").asText());
        assertEquals(3, data.path("value").asInt());
    }

    @Test
    void workflowDurationsUseHorizontalBarsAndKeepTooltipCounts() throws Exception {
        for (String key : List.of("hours", "days", "count", "stepsMin", "stepsMax", "peopleMin", "peopleMax", "axisPeople")) {
            messages.addMessage("charts.workflowDuration." + key, Locale.getDefault(), key);
        }
        messages.addMessage("charts.workflowDuration.unnamed", Locale.getDefault(), "Sans nom");
        WorkflowDurationChartProjectionDto duration =
                mock(WorkflowDurationChartProjectionDto.class);
        when(duration.getDossiersReussis()).thenReturn(27L);
        when(duration.getTags()).thenReturn("Scolarité");
        when(duration.getNbEtapesMin()).thenReturn(1L);
        when(duration.getNbEtapesMax()).thenReturn(3L);
        when(duration.getNbIntervenantsMin()).thenReturn(1L);
        when(duration.getNbIntervenantsMax()).thenReturn(4L);
        when(duration.getDelaiMoyenHeures()).thenReturn(new BigDecimal("1.07"));
        when(duration.getDelaiMoyenJours()).thenReturn(new BigDecimal("0.04"));

        JsonNode option = new ObjectMapper().readTree(service.getWorkflowDurationChart(List.of(duration)));
        assertEquals("value", option.path("xAxis").get(0).path("type").asText());
        assertEquals("category", option.path("yAxis").path("type").asText());
        assertTrue(option.path("yAxis").path("inverse").asBoolean());
        assertEquals("Sans nom", option.path("yAxis").path("data").get(0).asText());
        JsonNode data = option.path("series").get(0).path("data").get(0);
        assertEquals(7, option.path("series").size());
        assertEquals(4, option.path("xAxis").size());
        assertEquals("hours", option.path("series").get(0).path("id").asText());
        assertEquals(3, option.path("series").get(4).path("data").get(0).path("value").asInt());
        assertEquals("Scolarité", data.path("tags").asText());
        assertEquals(1.07, data.path("value").asDouble());
        assertEquals(27, option.path("series").get(2).path("data").get(0).path("value").asInt());
        assertEquals(0.04, option.path("series").get(1).path("data").get(0).path("value").asDouble());
        assertTrue(new ObjectMapper().readTree(service.getWorkflowDurationChart(List.of()))
                .path("series").get(0).path("data").isEmpty());
    }

    @Test
    void filtersCreationDatesWithAnInclusiveEndDate() {
        LocalDate start = LocalDate.of(2026, 9, 1);
        LocalDate end = LocalDate.of(2027, 8, 31);
        service.getWorkflowDurations(start, end, "system");
        ZoneId zone = ZoneId.systemDefault();
        verify(signBooks).findWorkflowDurations(
                Date.from(start.atStartOfDay(zone).toInstant()),
                Date.from(end.plusDays(1).atStartOfDay(zone).toInstant()), "system");
    }

    @Test
    void distributionsIncludeExpiredCleanedAndUnknownSignatureLevels() throws Exception {
        for (String key : List.of("charts.distribution.unknown", "signbook.status.expired", "charts.archive.cleaned", "signlevelShort.unknown")) {
            messages.addMessage(key, Locale.getDefault(), key);
        }
        WorkflowStatusChartProjectionDto expired = mock(WorkflowStatusChartProjectionDto.class);
        when(expired.getStatus()).thenReturn("expired");
        when(expired.getCount()).thenReturn(7);
        WorkflowStatusChartProjectionDto cleaned = mock(WorkflowStatusChartProjectionDto.class);
        when(cleaned.getStatus()).thenReturn("cleaned");
        when(cleaned.getCount()).thenReturn(3);
        SignatureLevelChartProjectionDto unknown = mock(SignatureLevelChartProjectionDto.class);
        when(unknown.getSignLevel()).thenReturn(null);
        when(unknown.getCount()).thenReturn(2);
        when(signBooks.countStatusesByPeriod(any(), any())).thenReturn(List.of(expired));
        when(signBooks.countArchiveStatusesByPeriod(any(), any())).thenReturn(List.of(cleaned));
        SignatureLevelChartProjectionDto certificate = mock(SignatureLevelChartProjectionDto.class);
        when(certificate.getWithCertificate()).thenReturn(true);
        when(certificate.getCount()).thenReturn(4);
        messages.addMessage("signlevelShort.advanced", Locale.getDefault(), "Avancée");
        when(audits.countSignatureLevelsByPeriod(any(), any())).thenReturn(List.of(unknown, certificate));
        LocalDate start = LocalDate.of(2026, 9, 1);
        LocalDate end = LocalDate.of(2027, 8, 31);
        java.util.Map<String, String> charts = service.getDistributions(start, end);
        assertEquals(List.of("status", "archive", "signatureLevel"), new java.util.ArrayList<>(charts.keySet()));
        JsonNode pie = new ObjectMapper().readTree(charts.get("status")).path("series").get(0);
        JsonNode signatureData = new ObjectMapper().readTree(charts.get("signatureLevel")).path("series").get(0).path("data");
        assertEquals("Avancée", signatureData.get(1).path("name").asText());
        assertEquals(4, signatureData.get(1).path("value").asInt());
        assertEquals("pie", pie.path("type").asText());
        assertEquals(7, pie.path("data").get(0).path("value").asInt());
        assertEquals("signbook.status.expired", pie.path("data").get(0).path("name").asText());
        Date from = Date.from(start.atStartOfDay(ZoneId.systemDefault()).toInstant());
        Date to = Date.from(end.plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant());
        verify(signBooks).countStatusesByPeriod(from, to);
        verify(signBooks).countArchiveStatusesByPeriod(from, to);
        verify(audits).countSignatureLevelsByPeriod(from, to);
        when(signBooks.countStatusesByPeriod(any(), any())).thenReturn(List.of());
        assertEquals("", service.getDistributions(start, end).get("status"));
    }

    private CountByYearsChartProjectionDto year(String year, String count) {
        CountByYearsChartProjectionDto item = mock(CountByYearsChartProjectionDto.class);
        when(item.getYear()).thenReturn(year);
        when(item.getCount()).thenReturn(count);
        return item;
    }
}
