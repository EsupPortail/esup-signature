package org.esupportail.esupsignature.entity;

import org.esupportail.esupsignature.dto.ws.WorkflowStepDto;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LiveWorkflowStepMultiSignTest {

    @Test
    void shouldLimitSignatureImagesWhenMultiSignIsDisabledWithoutSpots() {
        LiveWorkflowStep step = new LiveWorkflowStep();
        step.setMultiSign(false);

        assertFalse(step.allowsMultipleSignatureImages());
    }

    @Test
    void shouldAllowSignatureImagesForEverySpotWhenMultiSignIsDisabled() {
        LiveWorkflowStep step = new LiveWorkflowStep();
        step.setMultiSign(false);
        step.getSignRequestParams().add(new SignRequestParams());

        assertTrue(step.allowsMultipleSignatureImages());
    }

    @Test
    void shouldAllowMultipleSignatureImagesByDefault() {
        assertTrue(new LiveWorkflowStep().allowsMultipleSignatureImages());
    }

    @Test
    void shouldKeepMissingDtoValueUnsetSoThatModelWorkflowValueIsInherited() {
        assertNull(new WorkflowStepDto().getMultiSign());
    }
}
