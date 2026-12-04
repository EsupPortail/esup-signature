package org.esupportail.esupsignature.web.controller.admin;

import org.esupportail.esupsignature.dto.page.admin.AdminWorkflowUpdateViewDto;
import org.esupportail.esupsignature.service.ChartsService;
import org.esupportail.esupsignature.service.UserService;
import org.esupportail.esupsignature.service.ui.UiFetchService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class WorkflowAdminControllerStatsTest {

    @ParameterizedTest
    @ValueSource(strings = {"admin", "manager"})
    void exposesExistingRequestCountAndSupervisorChart(String role) {
        assertStatsModel(role, 7L, "{\"type\":\"doughnut\"}");
    }

    @ParameterizedTest
    @ValueSource(strings = {"admin", "manager"})
    void exposesZeroCountWithoutAChartForAnEmptyWorkflow(String role) {
        assertStatsModel(role, 0L, null);
    }

    @Test
    void doesNotFetchStatisticsWhenAdminAccessIsDenied() {
        UserService users = mock(UserService.class);
        UiFetchService views = mock(UiFetchService.class);
        ChartsService charts = mock(ChartsService.class);
        WorkflowAdminController controller = controller(users, views, charts);
        when(users.getRoles("user")).thenReturn(Set.of());

        String result = controller.updateForm("user", 42L, new ExtendedModelMap(),
                new RedirectAttributesModelMap(), new MockHttpServletRequest("GET", "/admin/workflows/update/42"));

        assertThat(result).isEqualTo("redirect:/user");
        verifyNoInteractions(views, charts);
    }

    private void assertStatsModel(String role, Long count, String chart) {
        UserService users = mock(UserService.class);
        UiFetchService views = mock(UiFetchService.class);
        ChartsService charts = mock(ChartsService.class);
        WorkflowAdminController controller = controller(users, views, charts);
        if ("admin".equals(role)) {
            when(users.getRoles("user")).thenReturn(Set.of("ROLE_ADMIN"));
        }
        AdminWorkflowUpdateViewDto view = new AdminWorkflowUpdateViewDto();
        view.setWorkflowRole(role);
        view.setWorkflow(new AdminWorkflowUpdateViewDto.WorkflowDto());
        view.setNbWorkflowSignRequests(count);
        when(views.buildAdminWorkflowUpdateView("user", role, 42L)).thenReturn(view);
        when(charts.getWorkflowSignBooksStatus(42L)).thenReturn(chart);
        ExtendedModelMap model = new ExtendedModelMap();

        String result = controller.updateForm("user", 42L, model, new RedirectAttributesModelMap(),
                new MockHttpServletRequest("GET", "/" + role + "/workflows/update/42"));

        assertThat(result).isEqualTo("admin/workflows/update");
        assertThat(model.get("nbWorkflowSignRequests")).isEqualTo(count);
        assertThat(model.get("chartWorkflowSignBooksStatus")).isEqualTo(chart);
        verify(charts).getWorkflowSignBooksStatus(42L);
    }

    private WorkflowAdminController controller(UserService users, UiFetchService views, ChartsService charts) {
        return new WorkflowAdminController(null, users, null, null, null, null, null, null,
                List.of(), views, mock(org.esupportail.esupsignature.service.TagService.class), charts, null);
    }
}
