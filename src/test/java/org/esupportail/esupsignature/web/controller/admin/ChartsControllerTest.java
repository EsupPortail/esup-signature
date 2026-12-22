package org.esupportail.esupsignature.web.controller.admin;

import org.esupportail.esupsignature.service.ChartsService;
import org.junit.jupiter.api.Test;
import org.springframework.ui.ExtendedModelMap;
import java.time.LocalDate;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ChartsControllerTest {
    private final ChartsService service = mock(ChartsService.class);
    private final ChartsController controller = new ChartsController(service);

    @Test
    void clearsDatesForAllCharts() {
        ExtendedModelMap model = new ExtendedModelMap();
        controller.index(model, LocalDate.now(), LocalDate.now(), "system", true, true);
        assertNull(model.get("startDate"));
        assertNull(model.get("endDate"));
        verify(service).getWorkflowDurations(null, null, "system");
        verify(service).getSignsByYears(null, null);
        verify(service).getDistributions(null, null);
    }

    @Test
    void partialRefreshFiltersBothCharts() {
        LocalDate start = LocalDate.of(2026, 9, 1);
        LocalDate end = LocalDate.of(2027, 8, 31);
        when(service.getWorkflowDurations(start, end, "system")).thenReturn(List.of());
        ExtendedModelMap model = new ExtendedModelMap();
        assertEquals("admin/charts :: chartsContent", controller.index(model, start, end, "system", false, true));
        assertEquals(start, model.get("startDate"));
        assertEquals(end, model.get("endDate"));
        assertEquals("system", model.get("workflowType"));
        verify(service).getWorkflowDurations(start, end, "system");
        verify(service).getSignsByYears(start, end);
        verify(service).getDistributions(start, end);
    }

    @Test
    void rejectsInvalidRangesAndTypesBeforeQuerying() {
        LocalDate start = LocalDate.of(2026, 9, 1);
        ExtendedModelMap model = new ExtendedModelMap();
        controller.index(model, start, start.minusDays(1), "all", false, true);
        assertEquals("charts.workflowDuration.invalidDates", model.get("durationError"));
        controller.index(model, start, start, "unknown", false, true);
        assertEquals("charts.workflowDuration.invalidType", model.get("durationError"));
        verify(service, never()).getWorkflowDurations(any(), any(), any());
    }

    @Test
    void defaultsToCurrentAcademicYear() {
        LocalDate today = LocalDate.now();
        LocalDate start = LocalDate.of(today.getYear(), 9, 1);
        if (today.isBefore(start)) {
            start = start.minusYears(1);
        }
        when(service.getWorkflowDurations(start, start.plusYears(1).minusDays(1), "all")).thenReturn(List.of());
        ExtendedModelMap model = new ExtendedModelMap();
        assertEquals("admin/charts", controller.index(model, null, null, "all", false, false));
        verify(service).getWorkflowDurations(start, start.plusYears(1).minusDays(1), "all");
        verify(service).getSignsByYears(start, start.plusYears(1).minusDays(1));
    }
}
