package org.esupportail.esupsignature.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.entity.AuditTrail;
import org.esupportail.esupsignature.entity.Document;
import org.esupportail.esupsignature.entity.LiveWorkflow;
import org.esupportail.esupsignature.entity.LiveWorkflowStep;
import org.esupportail.esupsignature.entity.SignBook;
import org.esupportail.esupsignature.entity.SignRequest;
import org.esupportail.esupsignature.entity.SignRequestParams;
import org.esupportail.esupsignature.entity.WorkflowStep;
import org.esupportail.esupsignature.entity.enums.SignRequestStatus;
import org.esupportail.esupsignature.entity.enums.SignType;
import org.esupportail.esupsignature.repository.SignBookRepository;
import org.esupportail.esupsignature.repository.SignRequestParamsRepository;
import org.esupportail.esupsignature.repository.SignRequestRepository;
import org.esupportail.esupsignature.service.utils.StepStatus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class ForcedSignatureParamsEnforcementTest {

    private final SignRequestRepository requests = mock(SignRequestRepository.class);
    private final SignRequestParamsService paramsService = new SignRequestParamsService(
            mock(SignRequestParamsRepository.class), null, new GlobalProperties(), requests);

    @ParameterizedTest
    @ValueSource(strings = {"imageStamp", "nexuCert"})
    void replacesInjectedAppearanceBeforeSigningIncludingNexuWorkflowPlacements(String signWith) throws Exception {
        SignRequest request = requestWithForcedAppearance();
        SignRequestParams injected = new ObjectMapper().readValue("""
                {"signPageNumber":3,"xPos":45,"yPos":67,"signImageNumber":2,
                 "signScale":0.75,"signWidth":150,"signHeight":80,"rotate":90,
                 "pdSignatureFieldName":"Signature1","constrainToSignatureField":true,
                 "addWatermark":false,"extraType":false,"extraName":false,"extraDate":true,
                 "addExtra":false,"extraText":"Injected","isExtraText":false,
                 "extraOnTop":false,"addImage":false,"textPart":"Injected annotation"}
                """, SignRequestParams.class);
        WorkflowStep step = request.getParentSignBook().getLiveWorkflow().getCurrentStep().getWorkflowStep();
        step.getSignRequestParams().add(injected);
        SignRequestService signing = mock(SignRequestService.class);
        UserService users = mock(UserService.class);
        Document document = new Document();
        document.setContentType("application/pdf");
        when(signing.getById(10L)).thenReturn(request);
        when(signing.getToSignDocuments(10L)).thenReturn(List.of(document));
        when(users.getSignRequestParamsesFromJson("injected", "alice")).thenReturn(List.of(injected));
        when(signing.sign(eq(request), any(), any(), any(), any(), any(), any(), any(), any(), any(), anyBoolean()))
                .thenReturn(StepStatus.not_completed);
        SignBookRepository signBookRepository = mock(SignBookRepository.class);
        when(signBookRepository.findBySignRequestIdForUpdate(10L)).thenReturn(Optional.of(request.getParentSignBook()));
        SignBookService books = mock(SignBookService.class, CALLS_REAL_METHODS);
        ReflectionTestUtils.setField(books, "signBookRepository", signBookRepository);
        ReflectionTestUtils.setField(books, "globalProperties", new GlobalProperties());
        ReflectionTestUtils.setField(books, "signRequestService", signing);
        ReflectionTestUtils.setField(books, "userService", users);
        ReflectionTestUtils.setField(books, "signRequestParamsService", paramsService);

        StepStatus status = books.initSign(10L, "injected", null, null, "", signWith, null,
                null, "alice", "alice", false);

        StepStatus expectedStatus = StepStatus.not_completed;
        if ("nexuCert".equals(signWith)) {
            expectedStatus = StepStatus.nexu_redirect;
        }
        assertThat(status).isEqualTo(expectedStatus);
        assertThat(request.getSignRequestParams()).hasSize(1);
        SignRequestParams actual = request.getSignRequestParams().get(0);
        assertForcedAppearance(actual);
        assertThat(actual.getSignImageNumber()).isEqualTo(2);
        assertThat(actual.getSignPageNumber()).isEqualTo(3);
        assertThat(actual.getxPos()).isEqualTo(45);
        assertThat(actual.getyPos()).isEqualTo(67);
        assertThat(actual.getSignScale()).isEqualTo(0.75f);
        assertThat(actual.getSignWidth()).isEqualTo(150);
        assertThat(actual.getSignHeight()).isEqualTo(80);
        assertThat(actual.getRotate()).isEqualTo(90);
        assertThat(actual.getPdSignatureFieldName()).isEqualTo("Signature1");
        assertThat(actual.getConstrainToSignatureField()).isTrue();
        assertThat(injected.getExtraText()).isEqualTo("Injected");
        assertThat(step.getForceSignRequestParams().getSignImageNumber()).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {"imageStamp", "nexuCert"})
    void rejectsForbiddenAnnotationsBeforeCopyingParametersOrSigning(String signWith) throws Exception {
        SignRequest request = requestWithForcedAppearance();
        SignRequestParams annotation = new SignRequestParams();
        annotation.setSignImageNumber(-1);
        List<SignRequestParams> submitted = List.of(annotation);
        SignRequestService signing = mock(SignRequestService.class);
        UserService users = mock(UserService.class);
        SignRequestParamsService parameters = mock(SignRequestParamsService.class);
        Document document = new Document();
        document.setContentType("application/pdf");
        when(signing.getToSignDocuments(10L)).thenReturn(List.of(document));
        when(signing.getById(10L)).thenReturn(request);
        when(users.getSignRequestParamsesFromJson("injected", "alice")).thenReturn(submitted);
        doThrow(new org.springframework.security.access.AccessDeniedException("Denied"))
                .when(signing).checkAnnotationPermission(request, submitted, "alice");
        SignBookRepository signBookRepository = mock(SignBookRepository.class);
        when(signBookRepository.findBySignRequestIdForUpdate(10L)).thenReturn(Optional.of(request.getParentSignBook()));
        SignBookService books = mock(SignBookService.class, CALLS_REAL_METHODS);
        ReflectionTestUtils.setField(books, "signBookRepository", signBookRepository);
        ReflectionTestUtils.setField(books, "globalProperties", new GlobalProperties());
        ReflectionTestUtils.setField(books, "signRequestService", signing);
        ReflectionTestUtils.setField(books, "userService", users);
        ReflectionTestUtils.setField(books, "signRequestParamsService", parameters);

        assertThatThrownBy(() -> books.initSign(10L, "injected", null, null, "", signWith, null,
                null, "alice", "alice", false))
                .isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
        verifyNoInteractions(parameters);
        verify(signing, never()).sign(any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), anyBoolean());
    }

    @Test
    void enforcesAppearanceBeforeDirectServiceSigning() throws Exception {
        SignRequest request = requestWithForcedAppearance();
        request.getSignRequestParams().add(new SignRequestParams());
        UserService users = mock(UserService.class);
        IllegalStateException stopAfterEnforcement = new IllegalStateException("stop before document processing");
        when(users.getByEppn("alice")).thenThrow(stopAfterEnforcement);
        SignRequestService signing = mock(SignRequestService.class, CALLS_REAL_METHODS);
        ReflectionTestUtils.setField(signing, "signRequestParamsService", paramsService);
        ReflectionTestUtils.setField(signing, "userService", users);

        assertThatThrownBy(() -> signing.sign(request, "", "imageStamp", null, null, null,
                "alice", "alice", null, null, false)).isSameAs(stopAfterEnforcement);

        assertForcedAppearance(request.getSignRequestParams().get(0));
    }

    @ParameterizedTest
    @ValueSource(strings = {"parent", "liveWorkflow", "currentStep", "workflowStep", "forced"})
    void preservesExistingParametersWhenThereIsNoForcedConfiguration(String missing) {
        SignRequest request = requestWithForcedAppearance();
        LiveWorkflow workflow = request.getParentSignBook().getLiveWorkflow();
        switch (missing) {
            case "parent" -> request.setParentSignBook(null);
            case "liveWorkflow" -> request.getParentSignBook().setLiveWorkflow(null);
            case "currentStep" -> workflow.setCurrentStep(null);
            case "workflowStep" -> workflow.getCurrentStep().setWorkflowStep(null);
            case "forced" -> workflow.getCurrentStep().getWorkflowStep().setForceSignRequestParams(null);
            default -> throw new IllegalArgumentException(missing);
        }
        SignRequestParams params = new SignRequestParams();
        params.setExtraText("Personal text");
        params.setAddWatermark(false);
        request.getSignRequestParams().add(params);

        paramsService.applyForcedSignatureParams(request);

        assertThat(params.getExtraText()).isEqualTo("Personal text");
        assertThat(params.getAddWatermark()).isFalse();
    }

    @Test
    void removesInjectedExtrasWhenTheStepDisablesThemAndPreservesAnnotationsAndInitials() {
        SignRequest request = requestWithForcedAppearance();
        request.getParentSignBook().getLiveWorkflow().getCurrentStep().getWorkflowStep()
                .setForceSignRequestParams(new SignRequestParams());
        SignRequestParams signature = new SignRequestParams();
        signature.setAddExtra(true);
        signature.setExtraName(true);
        signature.setExtraDate(true);
        signature.setExtraType(true);
        signature.setExtraText("Injected");
        signature.setIsExtraText(true);
        SignRequestParams annotation = new SignRequestParams();
        annotation.setSignImageNumber(-1);
        annotation.setTextPart("Annotation");
        SignRequestParams initials = new SignRequestParams();
        initials.setSignImageNumber(999997);
        initials.setExtraText("Initials");
        request.getSignRequestParams().addAll(List.of(signature, annotation, initials));

        paramsService.applyForcedSignatureParams(request);

        assertThat(signature.getAddExtra()).isFalse();
        assertThat(signature.getExtraName()).isFalse();
        assertThat(signature.getExtraDate()).isFalse();
        assertThat(signature.getExtraType()).isFalse();
        assertThat(signature.getIsExtraText()).isFalse();
        assertThat(signature.getExtraText()).isEmpty();
        assertThat(annotation.getTextPart()).isEqualTo("Annotation");
        assertThat(initials.getExtraText()).isEqualTo("Initials");
    }

    private SignRequest requestWithForcedAppearance() {
        SignRequestParams forced = new SignRequestParams();
        forced.setAddWatermark(true);
        forced.setExtraType(true);
        forced.setExtraName(true);
        forced.setExtraDate(false);
        forced.setExtraText("Required");
        forced.setAddExtra(true);
        WorkflowStep step = new WorkflowStep();
        step.setForceSignRequestParams(forced);
        LiveWorkflowStep liveStep = new LiveWorkflowStep();
        liveStep.setSignType(SignType.signature);
        liveStep.setWorkflowStep(step);
        LiveWorkflow workflow = new LiveWorkflow();
        workflow.setCurrentStep(liveStep);
        SignBook book = new SignBook();
        book.setLiveWorkflow(workflow);
        SignRequest request = new SignRequest();
        request.setId(10L);
        request.setStatus(SignRequestStatus.pending);
        request.setAuditTrail(new AuditTrail());
        request.setParentSignBook(book);
        when(requests.findById(10L)).thenReturn(Optional.of(request));
        return request;
    }

    private void assertForcedAppearance(SignRequestParams params) {
        assertThat(params.getAddWatermark()).isTrue();
        assertThat(params.getExtraType()).isTrue();
        assertThat(params.getExtraName()).isTrue();
        assertThat(params.getExtraDate()).isFalse();
        assertThat(params.getExtraText()).isEqualTo("Required");
        assertThat(params.getIsExtraText()).isTrue();
        assertThat(params.getAddExtra()).isTrue();
        assertThat(params.getExtraOnTop()).isTrue();
        assertThat(params.getAddImage()).isTrue();
        assertThat(params.getTextPart()).isNull();
    }
}
