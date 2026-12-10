package org.esupportail.esupsignature.service;

import org.esupportail.esupsignature.entity.LiveWorkflow;
import org.esupportail.esupsignature.entity.LiveWorkflowStep;
import org.esupportail.esupsignature.entity.Recipient;
import org.esupportail.esupsignature.entity.SignBook;
import org.esupportail.esupsignature.entity.SignRequest;
import org.esupportail.esupsignature.entity.SignRequestParams;
import org.esupportail.esupsignature.entity.User;
import org.springframework.context.support.StaticMessageSource;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.util.ReflectionTestUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;

class SignRequestDraftParamsTest {

    private final SignRequestService service = mock(SignRequestService.class, CALLS_REAL_METHODS);
    private final SignRequest signRequest = new SignRequest();
    private final Recipient recipient = new Recipient();

    @BeforeEach
    void setUp() {
        StaticMessageSource messageSource = new StaticMessageSource();
        messageSource.addMessage("page.denied.title", java.util.Locale.getDefault(), "Denied");
        ReflectionTestUtils.setField(service, "messageSource", messageSource);
        signRequest.setId(42L);
        doReturn(true).when(service).isEditable(42L, "user@example.org");
        User user = new User();
        user.setEppn("user@example.org");
        recipient.setUser(user);

        LiveWorkflowStep currentStep = new LiveWorkflowStep();
        currentStep.getRecipients().add(recipient);
        LiveWorkflow liveWorkflow = new LiveWorkflow();
        liveWorkflow.setCurrentStep(currentStep);
        SignBook signBook = new SignBook();
        signBook.setLiveWorkflow(liveWorkflow);
        signBook.getSignRequests().add(signRequest);
        signRequest.setParentSignBook(signBook);

        doReturn(signRequest).when(service).getById(42L);
    }

    @Test
    void updatesExistingDraftWithoutReplacingItsEntity() {
        SignRequestParams existing = draftParams(101L, 10, 20);
        existing.setSignRequest(signRequest);
        recipient.getDraftSignRequestParams().add(existing);

        SignRequestParams update = draftParams(null, 30, 40);
        service.saveDraftSignRequestParams(42L, List.of(update), "user@example.org");

        assertThat(recipient.getDraftSignRequestParams()).containsExactly(existing);
        assertThat(existing.getId()).isEqualTo(101L);
        assertThat(existing.getxPos()).isEqualTo(30);
        assertThat(existing.getyPos()).isEqualTo(40);
    }

    @Test
    void rejectsAnnotationsBeforeChangingTheDraftWhenEditingIsForbidden() {
        doReturn(false).when(service).isEditable(42L, "user@example.org");
        SignRequestParams existing = draftParams(101L, 10, 20);
        existing.setSignRequest(signRequest);
        recipient.getDraftSignRequestParams().add(existing);
        for (Integer imageNumber : java.util.Arrays.asList(null, -1, -2, -3, -4)) {
            SignRequestParams annotation = draftParams(null, 30, 40);
            annotation.setSignImageNumber(imageNumber);
            assertThatThrownBy(() -> service.saveDraftSignRequestParams(42L, List.of(annotation), "user@example.org"))
                    .isInstanceOf(AccessDeniedException.class);
            assertThat(recipient.getDraftSignRequestParams()).containsExactly(existing);
            assertThat(existing.getxPos()).isEqualTo(10);
        }
    }

    @Test
    void allowsSignaturesAndParaphsWithoutAnnotationPermission() {
        doReturn(false).when(service).isEditable(42L, "user@example.org");
        for (int imageNumber : new int[]{0, 1, 999999}) {
            SignRequestParams signature = draftParams(null, 30, 40);
            signature.setSignImageNumber(imageNumber);
            service.saveDraftSignRequestParams(42L, List.of(signature), "user@example.org");
            assertThat(recipient.getDraftSignRequestParams()).hasSize(1);
            assertThat(recipient.getDraftSignRequestParams().get(0).getSignImageNumber()).isEqualTo(imageNumber);
        }
    }

    @Test
    void workflowPermissionIsEnforcedForAnExternalRecipient() {
        User user = recipient.getUser();
        user.setUserType(org.esupportail.esupsignature.entity.enums.UserType.external);
        signRequest.setStatus(org.esupportail.esupsignature.entity.enums.SignRequestStatus.pending);
        signRequest.setCreateBy(user);
        org.esupportail.esupsignature.entity.Workflow workflow = new org.esupportail.esupsignature.entity.Workflow();
        workflow.setExternalCanEdit(false);
        signRequest.getParentSignBook().getLiveWorkflow().setWorkflow(workflow);
        UserService userService = mock(UserService.class);
        doReturn(user).when(userService).getByEppn("user@example.org");
        ReflectionTestUtils.setField(service, "userService", userService);
        org.mockito.Mockito.doCallRealMethod().when(service).isEditable(42L, "user@example.org");
        SignRequestParams annotation = draftParams(null, 30, 40);
        annotation.setSignImageNumber(-1);
        assertThatThrownBy(() -> service.saveDraftSignRequestParams(42L, List.of(annotation), "user@example.org"))
                .isInstanceOf(AccessDeniedException.class);
        workflow.setExternalCanEdit(true);
        service.saveDraftSignRequestParams(42L, List.of(annotation), "user@example.org");
        assertThat(recipient.getDraftSignRequestParams()).containsExactly(annotation);
    }

    private SignRequestParams draftParams(Long id, int xPos, int yPos) {
        SignRequestParams signRequestParams = new SignRequestParams();
        signRequestParams.setId(id);
        signRequestParams.setxPos(xPos);
        signRequestParams.setyPos(yPos);
        signRequestParams.setSignPageNumber(1);
        signRequestParams.setSignWidth(200);
        signRequestParams.setSignHeight(100);
        return signRequestParams;
    }
}
