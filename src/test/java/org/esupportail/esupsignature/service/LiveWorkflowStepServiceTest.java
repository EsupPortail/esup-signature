package org.esupportail.esupsignature.service;

import org.esupportail.esupsignature.dto.ws.RecipientWsDto;
import org.esupportail.esupsignature.entity.*;
import org.esupportail.esupsignature.entity.enums.ActionType;
import org.esupportail.esupsignature.entity.enums.UserType;
import org.esupportail.esupsignature.repository.LiveWorkflowStepRepository;
import org.esupportail.esupsignature.repository.SignBookRepository;
import org.esupportail.esupsignature.service.security.otp.OtpService;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class LiveWorkflowStepServiceTest {

    @Test
    void replacingRecipientsPreservesActionsForRetainedUsers() throws Exception {
        SignBookRepository signBookRepository = mock(SignBookRepository.class);
        RecipientService recipientService = mock(RecipientService.class);
        UserService userService = mock(UserService.class);
        ActionService actionService = mock(ActionService.class);
        LiveWorkflowStepService service = new LiveWorkflowStepService(mock(LiveWorkflowStepRepository.class),
                recipientService, userService, mock(SignRequestService.class), signBookRepository, actionService,
                mock(OtpService.class), mock(LogService.class));

        Recipient signer = recipient(1L, "signer@example.org");
        signer.setSigned(true);
        Recipient removed = recipient(2L, "old@example.org");
        Recipient added = recipient(3L, "new@example.org");
        LiveWorkflowStep step = new LiveWorkflowStep();
        step.setId(10L);
        step.getRecipients().addAll(List.of(signer, removed));
        LiveWorkflow workflow = new LiveWorkflow();
        workflow.getLiveWorkflowSteps().add(step);
        workflow.setCurrentStep(step);

        SignRequest signRequest = new SignRequest();
        Action signed = new Action();
        signed.setActionType(ActionType.signed);
        Action pending = new Action();
        signRequest.getRecipientHasSigned().put(signer, signed);
        signRequest.getRecipientHasSigned().put(removed, new Action());

        SignBook signBook = new SignBook();
        signBook.setLiveWorkflow(workflow);
        signBook.getSignRequests().add(signRequest);
        signBook.getTeam().addAll(List.of(signer.getUser(), removed.getUser()));
        List<RecipientWsDto> replacement = List.of(new RecipientWsDto(signer.getUser().getEmail()),
                new RecipientWsDto(added.getUser().getEmail()));
        when(signBookRepository.findById(20L)).thenReturn(Optional.of(signBook));
        when(recipientService.getAllRecipientsEmails(replacement))
                .thenReturn(List.of(signer.getUser().getEmail(), added.getUser().getEmail()));
        when(userService.getUserByEmail(signer.getUser().getEmail())).thenReturn(signer.getUser());
        when(userService.getUserByEmail(added.getUser().getEmail())).thenReturn(added.getUser());
        when(recipientService.createRecipient(added.getUser())).thenReturn(added);
        when(actionService.getEmptyAction()).thenReturn(pending);

        service.replaceRecipientsToWorkflowStep(20L, 1, replacement);
        service.replaceRecipientsToWorkflowStep(20L, 1, replacement);

        assertThat(step.getRecipients()).containsExactly(signer, added);
        assertThat(signRequest.getRecipientHasSigned()).containsOnlyKeys(signer, added);
        assertThat(signRequest.getRecipientHasSigned().get(signer)).isSameAs(signed);
        assertThat(signRequest.getRecipientHasSigned().get(added)).isSameAs(pending);
        assertThat(signer.getSigned()).isTrue();
        assertThat(signBook.getTeam()).containsExactlyInAnyOrder(signer.getUser(), added.getUser());
        verify(actionService).getEmptyAction();
    }

    private Recipient recipient(Long id, String email) {
        User user = new User();
        user.setId(id);
        user.setEmail(email);
        user.setUserType(UserType.shib);
        Recipient recipient = new Recipient();
        recipient.setId(id);
        recipient.setUser(user);
        return recipient;
    }
}
