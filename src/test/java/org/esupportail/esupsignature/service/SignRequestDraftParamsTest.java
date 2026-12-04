package org.esupportail.esupsignature.service;

import org.esupportail.esupsignature.entity.LiveWorkflow;
import org.esupportail.esupsignature.entity.LiveWorkflowStep;
import org.esupportail.esupsignature.entity.Recipient;
import org.esupportail.esupsignature.entity.SignBook;
import org.esupportail.esupsignature.entity.SignRequest;
import org.esupportail.esupsignature.entity.SignRequestParams;
import org.esupportail.esupsignature.entity.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;

class SignRequestDraftParamsTest {

    private final SignRequestService service = mock(SignRequestService.class, CALLS_REAL_METHODS);
    private final SignRequest signRequest = new SignRequest();
    private final Recipient recipient = new Recipient();

    @BeforeEach
    void setUp() {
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
