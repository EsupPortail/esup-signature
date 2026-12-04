package org.esupportail.esupsignature.service;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.persistence.EntityManager;
import org.esupportail.esupsignature.entity.*;
import org.esupportail.esupsignature.entity.enums.ExternalAuth;
import org.esupportail.esupsignature.entity.enums.ShareType;
import org.esupportail.esupsignature.entity.enums.SignLevel;
import org.esupportail.esupsignature.entity.enums.SignType;
import org.esupportail.esupsignature.repository.WorkflowRepository;
import org.esupportail.esupsignature.repository.WorkflowStepRepository;
import org.esupportail.esupsignature.service.interfaces.listsearch.UserListService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.ByteArrayInputStream;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class WorkflowSetupImportExportTest {

    private final ObjectMapper objectMapper = new ObjectMapper()
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
    private final WorkflowRepository workflowRepository = mock(WorkflowRepository.class);
    private final UserService userService = mock(UserService.class);
    private final UserShareService userShareService = mock(UserShareService.class);
    private final TargetService targetService = mock(TargetService.class);
    private final EntityManager entityManager = mock(EntityManager.class);
    private final CertificatService certificatService = mock(CertificatService.class);
    private final UserListService userListService = mock(UserListService.class);
    private final WorkflowStepRepository stepRepository = mock(WorkflowStepRepository.class);
    private final WorkflowStepService stepService = new WorkflowStepService(stepRepository, userService, null,
            null, null, certificatService, workflowRepository, userListService, null);
    private final WorkflowService workflowService = new WorkflowService(List.of(), workflowRepository,
            stepService, null, null, null, userService, userShareService, null, targetService,
            null, null, userListService, null, objectMapper, null, mock(TagService.class), certificatService);
    private final User admin = new User();

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(workflowService, "entityManager", entityManager);
        admin.setName("Admin");
        admin.setFirstname("Test");
        admin.setEppn("admin");
        admin.setEmail("admin@example.org");
        admin.setRoles(new HashSet<>(Set.of("ROLE_ADMIN")));
        when(userService.getByEppn("admin")).thenReturn(admin);
        when(userService.getUserByEmail(admin.getEmail())).thenReturn(admin);
        when(userShareService.getByWorkflowId(anyLong())).thenReturn(List.of());
        when(userListService.getUsersEmailFromList(anyString())).thenReturn(List.of());
        when(stepRepository.save(any())).thenAnswer(invocation -> {
            WorkflowStep step = invocation.getArgument(0);
            step.setId(100L);
            return step;
        });
        when(workflowRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(targetService.createTarget(anyString(), anyBoolean(), anyBoolean(), anyBoolean(), anyBoolean()))
                .thenAnswer(invocation -> {
                    Target target = new Target();
                    target.setId(200L);
                    target.setTargetUri(invocation.getArgument(0));
                    target.setSendDocument(invocation.getArgument(1));
                    target.setSendReport(invocation.getArgument(2));
                    target.setSendAttachment(invocation.getArgument(3));
                    target.setSendZip(invocation.getArgument(4));
                    return target;
                });
    }

    @Test
    void exportAndImportPreserveStepAndWorkflowConfiguration() throws Exception {
        Workflow source = workflow(1L, "source");
        WorkflowStep step = new WorkflowStep();
        step.setId(10L);
        step.setName("step");
        step.setDescription("description");
        step.setSignType(SignType.signature);
        step.setChangeable(true);
        step.setRepeatable(true);
        step.setRepeatableSignType(SignType.visa);
        step.setMultiSign(false);
        step.setSingleSignWithAnnotation(true);
        step.setAllSignToComplete(true);
        step.setMaxRecipients(3);
        step.setAttachmentAlert(true);
        step.setAttachmentRequire(true);
        step.setMaxSignLevel(SignLevel.advanced);
        step.setMinSignLevel(SignLevel.advanced);
        step.getUsers().add(admin);
        SignRequestParams params = new SignRequestParams();
        params.setId(20L);
        params.setSignPageNumber(2);
        params.setxPos(42);
        params.setSignWidth(180);
        step.getSignRequestParams().add(params);
        SignRequestParams forcedParams = new SignRequestParams();
        forcedParams.setId(21L);
        forcedParams.setAddWatermark(true);
        forcedParams.setExtraText("Forced text");
        step.setForceSignRequestParams(forcedParams);
        source.getWorkflowSteps().add(step);
        WorkflowStep visaStep = new WorkflowStep();
        visaStep.setName("visa");
        visaStep.setSignType(SignType.visa);
        visaStep.setSealVisa(true);
        source.getWorkflowSteps().add(visaStep);
        source.setMessage("message");
        source.setMailFrom("sender@example.org");
        source.setDisableEmailAlerts(true);
        source.setDocumentsSourceUri("file:/source");
        source.setUnzip(true);
        source.setPublicUsage(true);
        source.setScanPdfMetadatas(true);
        source.setSendAlertToAllRecipients(true);
        source.setNamingTemplate("document");
        source.setTargetNamingTemplate("target");
        source.setOwnerSystem(true);
        source.setDisableDeleteByCreator(true);
        source.setDisableUpdateByCreator(true);
        source.setAuthorizeReplayByCreator(true);
        source.setForbidDownloadsBeforeEnd(true);
        source.setNbDaysBeforeExpire(30);
        source.setSealAtEnd(true);
        source.setSignRequestParamsDetectionPattern("pattern");
        source.setExternalCanEdit(true);
        source.setExternalCanEditAttachments(true);
        source.setDisableSidebarForExternal(true);
        source.setAuthorizeClone(true);
        source.setIsFeatured(true);
        source.setArchiveTarget("file:/archive");
        source.getRoles().add("ROLE_USER");
        source.getDashboardRoles().add("ROLE_USER");
        source.getAuthorizedShareTypes().add(ShareType.read);
        source.getManagers().add(admin.getEmail());
        source.getViewers().add(admin);
        source.getSharedToUsers().add(admin);
        Target target = new Target();
        target.setId(30L);
        target.setTargetUri("file:/target");
        target.setSendReport(true);
        target.setSendAttachment(true);
        target.setSendZip(true);
        source.getTargets().add(target);
        Workflow destination = workflow(2L, "destination");
        WorkflowStep oldStep = new WorkflowStep();
        oldStep.setSignType(SignType.visa);
        destination.getWorkflowSteps().add(oldStep);
        when(workflowRepository.findById(1L)).thenReturn(Optional.of(source));
        when(workflowRepository.findById(2L)).thenReturn(Optional.of(destination));

        byte[] exported = workflowService.getJsonWorkflowSetup(1L).readAllBytes();
        JsonNode exportedJson = objectMapper.readTree(exported);
        assertThat(exportedJson.path("workflowSteps").get(0).path("description").asText()).isEqualTo("description");
        assertThat(exportedJson.path("workflowSteps").get(0).path("multiSign").asBoolean()).isFalse();
        workflowService.setWorkflowSetupFromJson(2L, new ByteArrayInputStream(exported), "admin");

        assertThat(destination.getWorkflowSteps()).hasSize(2);
        assertThat(stepConfiguration(destination.getWorkflowSteps().get(1))).isEqualTo(stepConfiguration(visaStep));
        assertThat(stepConfiguration(destination.getWorkflowSteps().get(0))).isEqualTo(stepConfiguration(step));
        assertThat(workflowConfiguration(destination)).isEqualTo(workflowConfiguration(source));
        assertThat(destination.getName()).isEqualTo("destination");
        assertThat(destination.getDescription()).isEqualTo("destination");
        assertThat(destination.getToken()).isEqualTo("destination");
        assertThat(destination.getTargets()).hasSize(1);
        assertThat(destination.getTargets().get(0)).isNotSameAs(target);
        SignRequestParams importedForced = destination.getWorkflowSteps().get(0).getForceSignRequestParams();
        assertThat(importedForced).isNotNull().isNotSameAs(forcedParams);
        assertThat(importedForced.getId()).isNull();
        assertThat(importedForced.getAddWatermark()).isTrue();
        assertThat(importedForced.getExtraText()).isEqualTo("Forced text");
        verify(entityManager, times(2)).persist(any(SignRequestParams.class));
    }

    @Test
    void automaticStepResolvesConfiguredCertificateAndKeepsOptions() throws Exception {
        WorkflowStep setup = new WorkflowStep();
        setup.setName("automatic");
        setup.setDescription("description");
        setup.setSignType(SignType.signature);
        setup.setAutoSign(true);
        setup.setMultiSign(false);
        setup.setSealCertificatName("default");
        setup.getUsers().add(admin);

        Workflow source = workflow(1L, "source");
        source.getWorkflowSteps().add(setup);
        Workflow destination = workflow(2L, "destination");
        when(workflowRepository.findById(1L)).thenReturn(Optional.of(source));
        when(workflowRepository.findById(2L)).thenReturn(Optional.of(destination));
        workflowService.setWorkflowSetupFromJson(2L, workflowService.getJsonWorkflowSetup(1L), "admin");
        WorkflowStep imported = destination.getWorkflowSteps().get(0);

        assertThat(imported.getAutoSign()).isTrue();
        assertThat(imported.getMultiSign()).isFalse();
        assertThat(imported.getDescription()).isEqualTo(setup.getDescription());
        assertThat(imported.getUsers()).isEmpty();
        verify(certificatService).applyWorkflowStepCertificateSelection(imported, "seal:default");
    }

    @Test
    void olderExportUsesDefaultsForMissingOptions() throws Exception {
        Workflow destination = workflow(2L, "destination");
        destination.setToken("destination_2");
        destination.setExternalAuths(null);
        when(workflowRepository.findById(2L)).thenReturn(Optional.of(destination));
        ObjectNode json = objectMapper.createObjectNode();
        json.putArray("workflowSteps").addObject().put("signType", "signature");

        workflowService.setWorkflowSetupFromJson(2L,
                new ByteArrayInputStream(objectMapper.writeValueAsBytes(json)), "admin");

        assertThat(destination.getToken()).isEqualTo("destination_2");
        assertThat(destination.getExternalAuths()).isEmpty();
        assertThat(destination.getWorkflowSteps()).hasSize(1);
        WorkflowStep imported = destination.getWorkflowSteps().get(0);
        assertThat(imported.getMultiSign()).isTrue();
        assertThat(imported.getRepeatable()).isFalse();
        assertThat(imported.getMaxRecipients()).isEqualTo(99);
        assertThat(imported.getMinSignLevel()).isEqualTo(SignLevel.simple);
        assertThat(imported.getMaxSignLevel()).isEqualTo(SignLevel.qualified);
    }

    @Test
    void automaticStepResolvesExistingCertificate() throws Exception {
        WorkflowStep setup = new WorkflowStep();
        setup.setSignType(SignType.signature);
        setup.setAutoSign(true);
        Certificat certificat = new Certificat();
        certificat.setId(42L);
        setup.setCertificat(certificat);

        Workflow source = workflow(1L, "source");
        source.getWorkflowSteps().add(setup);
        Workflow destination = workflow(2L, "destination");
        when(workflowRepository.findById(1L)).thenReturn(Optional.of(source));
        when(workflowRepository.findById(2L)).thenReturn(Optional.of(destination));
        workflowService.setWorkflowSetupFromJson(2L, workflowService.getJsonWorkflowSetup(1L), "admin");
        WorkflowStep imported = destination.getWorkflowSteps().get(0);

        verify(certificatService).applyWorkflowStepCertificateSelection(imported, "cert:42");
    }

    private Workflow workflow(Long id, String name) {
        Workflow workflow = new Workflow();
        workflow.setId(id);
        workflow.setName(name);
        workflow.setDescription(name);
        workflow.setToken(name);
        workflow.setCreateBy(admin);
        workflow.setExternalAuths(new HashSet<ExternalAuth>());
        return workflow;
    }

    private ObjectNode stepConfiguration(WorkflowStep step) {
        ObjectNode json = objectMapper.valueToTree(step);
        json.remove("id");
        for (JsonNode params : json.withArray("signRequestParams")) {
            ((ObjectNode) params).remove("id");
        }
        if (json.get("forceSignRequestParams") instanceof ObjectNode forcedParams) {
            forcedParams.remove("id");
        }
        return json;
    }

    private ObjectNode workflowConfiguration(Workflow workflow) {
        ObjectNode json = objectMapper.valueToTree(workflow);
        json.remove(List.of("id", "name", "description", "token", "title", "createBy", "createDate",
                "updateBy", "updateDate", "counter", "fromCode", "managerRole", "wsAccessTokens", "workflowSteps",
                "targetsOrdered"));
        for (JsonNode target : json.withArray("targets")) {
            ((ObjectNode) target).remove("id");
        }
        return json;
    }
}
