package org.esupportail.esupsignature.web.controller.admin;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.esupportail.esupsignature.service.utils.RgaaAuditService;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class RgaaAdminControllerTest {
    @Test
    void completeCorrectionRemainsAvailableAsASeparateDownload() throws Exception {
        RgaaAuditService service = mock(RgaaAuditService.class);
        ObjectMapper mapper = new ObjectMapper();
        when(service.exportCorrection()).thenReturn(mapper.createObjectNode().put("app:kind", "correction"));
        org.springframework.http.ResponseEntity<byte[]> response = new RgaaAdminController(service, mapper).exportCorrectionComplete();
        assertThat(response.getHeaders().getContentType().toString()).isEqualTo("application/ld+json");
        assertThat(response.getHeaders().getCacheControl()).isEqualTo("no-store");
        assertThat(response.getHeaders().getFirst("Content-Disposition")).contains("rgaa-correction-complete.jsonld");
        assertThat(mapper.readTree(response.getBody()).path("app:kind").asText()).isEqualTo("correction");
        verify(service).exportCorrection();
        verify(service, never()).exportCorrectionCompact();
    }
    @Test
    void correctionDownloadUsesJsonLdAndPreventsCaching() throws Exception {
        RgaaAuditService service = mock(RgaaAuditService.class);
        ObjectMapper mapper = new ObjectMapper();
        when(service.exportCorrectionCompact()).thenReturn(mapper.createObjectNode().put("app:kind", "correction-compact"));
        org.springframework.http.ResponseEntity<byte[]> response = new RgaaAdminController(service, mapper).exportCorrection();
        assertThat(response.getHeaders().getContentType().toString()).isEqualTo("application/ld+json");
        assertThat(response.getHeaders().getCacheControl()).isEqualTo("no-store");
        assertThat(response.getHeaders().getFirst("Content-Disposition")).contains("rgaa-correction.jsonld");
        assertThat(mapper.readTree(response.getBody()).path("app:kind").asText()).isEqualTo("correction-compact");
        verify(service).exportCorrectionCompact();
    }
    @Test
    void referenceFiltersTheCatalogueWithoutLoadingOrUpdatingAnAudit() throws Exception {
        RgaaAuditService service = mock(RgaaAuditService.class);
        ObjectMapper mapper = new ObjectMapper();
        com.fasterxml.jackson.databind.node.ObjectNode reference = mapper.createObjectNode().put("total", 258);
        reference.putArray("tests").addObject().put("id", "8.2.1").put("criterion", "8.2").put("manual", true);
        reference.withArray("tests").addObject().put("id", "8.5.1").put("criterion", "8.5").put("full", true);
        when(service.reference()).thenAnswer(invocation -> reference.deepCopy());
        RgaaAdminController controller = new RgaaAdminController(service, mapper);
        ExtendedModelMap model = new ExtendedModelMap();
        assertThat(controller.reference("8", "manual", model)).isEqualTo("admin/rgaa/reference");
        com.fasterxml.jackson.databind.JsonNode displayed = mapper.valueToTree(model.get("reference"));
        assertThat(displayed.path("tests")).hasSize(1);
        assertThat(displayed.path("tests").get(0).path("id").asText()).isEqualTo("8.2.1");
        assertThat(displayed.path("total").asInt()).isEqualTo(258);
        controller.reference("invalid", "invalid", model);
        assertThat(mapper.valueToTree(model.get("reference")).path("tests")).hasSize(2);
        verify(service, times(2)).reference();
        verifyNoMoreInteractions(service);
    }

    @Test
    void criterionSelectionLimitsColumnsWithoutChangingTheGlobalSummary() throws Exception {
        RgaaAuditService service = mock(RgaaAuditService.class);
        ObjectMapper mapper = new ObjectMapper();
        com.fasterxml.jackson.databind.node.ObjectNode matrix = mapper.createObjectNode();
        matrix.putObject("summary").put("pending", 7);
        matrix.putArray("criteria").addObject().put("id", "1.1");
        matrix.withArray("criteria").addObject().put("id", "8.5");
        matrix.withArray("criteria").addObject().put("id", "8.6");
        when(service.matrix(false)).thenAnswer(invocation -> matrix.deepCopy());
        when(service.matrix(true)).thenAnswer(invocation -> matrix.deepCopy());
        RgaaAdminController controller = new RgaaAdminController(service, mapper);
        ExtendedModelMap model = new ExtendedModelMap();
        controller.dashboard(null, null, "all", "8.5", false, model);
        com.fasterxml.jackson.databind.JsonNode displayed = mapper.valueToTree(model.get("audit"));
        assertThat(displayed.path("criteria")).hasSize(1);
        assertThat(displayed.path("criteria").get(0).path("id").asText()).isEqualTo("8.5");
        assertThat(displayed.path("allCriteria")).hasSize(3);
        assertThat(displayed.path("summary").path("pending").asInt()).isEqualTo(7);
        controller.dashboard(null, null, "all", "8.5", true, model);
        assertThat(model.get("auditOnly")).isEqualTo(true);
        controller.dashboard(null, null, "all", "8.999", false, model);
        assertThat(model.get("theme")).isEqualTo("1");
    }

    @TestConfiguration
    @EnableMethodSecurity
    static class SecurityConfiguration {
    }

    @Test
    void everyEndpointRequiresTheAdministratorRole() throws Exception {
        RgaaAuditService service = mock(RgaaAuditService.class);
        ObjectMapper mapper = new ObjectMapper();
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext()) {
            context.register(SecurityConfiguration.class);
            context.registerBean(RgaaAdminController.class, () -> new RgaaAdminController(service, mapper));
            context.refresh();
            RgaaAdminController controller = context.getBean(RgaaAdminController.class);
            SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                    "user", "unused", List.of(new SimpleGrantedAuthority("ROLE_USER"))));
            assertThatThrownBy(() -> controller.edit(null, null, new ExtendedModelMap())).isInstanceOf(AccessDeniedException.class);
            assertThatThrownBy(controller::export).isInstanceOf(AccessDeniedException.class);
            assertThatThrownBy(controller::exportCorrection).isInstanceOf(AccessDeniedException.class);
            assertThatThrownBy(controller::exportCorrectionComplete).isInstanceOf(AccessDeniedException.class);
            assertThatThrownBy(() -> controller.dashboard(null, null, "all", "", false, new ExtendedModelMap())).isInstanceOf(AccessDeniedException.class);
            assertThatThrownBy(() -> controller.reference("", "all", new ExtendedModelMap())).isInstanceOf(AccessDeniedException.class);
            assertThatThrownBy(() -> controller.criterion(null, "8.5", new ExtendedModelMap())).isInstanceOf(AccessDeniedException.class);
            assertThatThrownBy(() -> controller.cell("home", "8.5.1", false, new ExtendedModelMap())).isInstanceOf(AccessDeniedException.class);
            assertThatThrownBy(() -> controller.saveCell("home", "8.5.1", Map.of(), () -> "user", new ExtendedModelMap())).isInstanceOf(AccessDeniedException.class);
            assertThatThrownBy(() -> controller.submit("home-desktop", "8.5", "", Map.of(), null, true, () -> "user",
                    new ExtendedModelMap(), new RedirectAttributesModelMap())).isInstanceOf(AccessDeniedException.class);
            assertThatThrownBy(() -> controller.save("home-desktop", "8.5", "", Map.of(), () -> "user",
                    new ExtendedModelMap(), new RedirectAttributesModelMap())).isInstanceOf(AccessDeniedException.class);
            verifyNoInteractions(service);
            SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                    "admin", "unused", List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))));
            when(service.editor(null, null)).thenReturn(mapper.createObjectNode());
            assertThat(controller.edit(null, null, new ExtendedModelMap())).isEqualTo("admin/rgaa/update");
            verify(service).editor(null, null);
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    @Test
    void rejectedSavePreservesSubmittedEvidenceAndOriginalRevision() throws Exception {
        RgaaAuditService service = mock(RgaaAuditService.class);
        ObjectMapper mapper = new ObjectMapper();
        when(service.editor("home-desktop", "8.5")).thenReturn(mapper.createObjectNode());
        Map<String, String> values = Map.of("revision", "old", "evidence.8.5.1", "typed evidence");
        doThrow(new IllegalArgumentException("rgaa.admin.error.conflict")).when(service)
                .save("home-desktop", "8.5", "old", values, "admin");
        ExtendedModelMap model = new ExtendedModelMap();
        RgaaAdminController controller = new RgaaAdminController(service, mapper);
        assertThat(controller.save("home-desktop", "8.5", "old", values, () -> "admin", model,
                new RedirectAttributesModelMap())).isEqualTo("admin/rgaa/update");
        assertThat(model.get("submitted")).isEqualTo(values);
        assertThat(model.get("rgaaError")).isEqualTo("rgaa.admin.error.conflict");
    }
}
