package org.esupportail.esupsignature.service;

import org.esupportail.esupsignature.entity.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;
import java.util.List;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class SignRequestUnsubscribeTest {
    private final SignRequestService signRequestService = mock(SignRequestService.class, CALLS_REAL_METHODS);
    private final SignBook signBook = new SignBook();
    private final SignRequest signRequest = new SignRequest();
    private final User observer = user("observer");

    private User user(String eppn) {
        User user = new User();
        user.setEppn(eppn);
        user.setEmail(eppn + "@example.org");
        return user;
    }

    @BeforeEach
    void setUp() {
        signBook.setCreateBy(user("creator"));
        signBook.setInitiateBy(user("initiator"));
        signBook.setLiveWorkflow(new LiveWorkflow());
        signRequest.setCreateBy(signBook.getCreateBy());
        signRequest.setInitiateBy(signBook.getInitiateBy());
        signRequest.setParentSignBook(signBook);
        signBook.getSignRequests().add(signRequest);
        signBook.getViewers().add(observer);
        signBook.getTeam().add(observer);
        doReturn(signRequest).when(signRequestService).getById(42L);
    }

    @Test
    void removesOnlySelfFromBookAndTeam() {
        User other = user("other");
        signBook.getViewers().add(other);
        signBook.getTeam().add(other);
        signRequestService.unsubscribe(42L, "observer");
        assertThat(signBook.getViewers()).containsExactly(other);
        assertThat(signBook.getTeam()).containsExactly(other);
        assertThat(signRequestService.canUnsubscribe(42L, "observer")).isFalse();
    }

    @Test
    void rejectsCreatorsInitiatorsAndNonObservers() {
        for (String eppn : List.of("creator", "initiator")) {
            signBook.getViewers().add(user(eppn));
            assertThatThrownBy(() -> signRequestService.unsubscribe(42L, eppn)).isInstanceOf(AccessDeniedException.class);
        }
        assertThatThrownBy(() -> signRequestService.unsubscribe(42L, "unknown")).isInstanceOf(AccessDeniedException.class);
        assertThat(signBook.getViewers()).contains(observer);
    }

    @Test
    void rejectsParticipantInAnyStep() {
        LiveWorkflowStep liveWorkflowStep = new LiveWorkflowStep();
        Recipient recipient = new Recipient();
        recipient.setUser(observer);
        liveWorkflowStep.getRecipients().add(recipient);
        signBook.getLiveWorkflow().getLiveWorkflowSteps().add(liveWorkflowStep);
        assertThatThrownBy(() -> signRequestService.unsubscribe(42L, "observer")).isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void rejectsHistoricalParticipant() {
        Recipient recipient = new Recipient();
        recipient.setUser(observer);
        signRequest.getRecipientHasSigned().put(recipient, new Action());
        assertThat(signRequestService.canUnsubscribe(42L, "observer")).isFalse();
    }
}
