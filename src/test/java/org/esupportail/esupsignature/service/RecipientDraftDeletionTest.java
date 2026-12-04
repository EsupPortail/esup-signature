package org.esupportail.esupsignature.service;

import jakarta.persistence.EntityManager;
import org.esupportail.esupsignature.entity.DataDraft;
import org.esupportail.esupsignature.entity.Recipient;
import org.esupportail.esupsignature.entity.SignRequest;
import org.esupportail.esupsignature.entity.SignRequestParams;
import org.esupportail.esupsignature.repository.RecipientRepository;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class RecipientDraftDeletionTest {
    @Test
    void removesOnlyTargetRequestDraftsFromAllOwnersBeforeFlushing() {
        RecipientRepository repository = mock(RecipientRepository.class);
        EntityManager entityManager = mock(EntityManager.class);
        RecipientService service = new RecipientService(repository, null, null, null, null, null);
        ReflectionTestUtils.setField(service, "entityManager", entityManager);
        SignRequest removed = request(3412L);
        SignRequest retained = request(3413L);
        Recipient currentRecipient = recipientWithDrafts(removed, retained);
        Recipient formerRecipient = recipientWithDrafts(removed, retained);
        when(repository.findWithDraftsBySignRequestId(3412L)).thenReturn(List.of(currentRecipient, formerRecipient));
        doAnswer(invocation -> {
            for (Recipient recipient : List.of(currentRecipient, formerRecipient)) {
                assertThat(recipient.getDraftSignRequestParams()).hasSize(1)
                        .allMatch(params -> params.getSignRequest() == retained);
                assertThat(recipient.getDataDrafts()).hasSize(1)
                        .allMatch(draft -> draft.getSignRequest() == retained);
            }
            return null;
        }).when(entityManager).flush();

        service.deleteDraftsBySignRequestId(3412L);

        verify(entityManager).flush();
    }

    @Test
    void requestWithoutDraftsDoesNotRequireFlush() {
        RecipientRepository repository = mock(RecipientRepository.class);
        EntityManager entityManager = mock(EntityManager.class);
        RecipientService service = new RecipientService(repository, null, null, null, null, null);
        ReflectionTestUtils.setField(service, "entityManager", entityManager);
        when(repository.findWithDraftsBySignRequestId(3412L)).thenReturn(List.of());
        service.deleteDraftsBySignRequestId(3412L);
        verifyNoInteractions(entityManager);
    }

    private SignRequest request(Long id) {
        SignRequest request = new SignRequest();
        request.setId(id);
        return request;
    }

    private Recipient recipientWithDrafts(SignRequest... requests) {
        Recipient recipient = new Recipient();
        for (SignRequest request : requests) {
            SignRequestParams params = new SignRequestParams();
            params.setSignRequest(request);
            recipient.getDraftSignRequestParams().add(params);
            DataDraft draft = new DataDraft();
            draft.setSignRequest(request);
            draft.setRecipient(recipient);
            recipient.getDataDrafts().add(draft);
        }
        return recipient;
    }
}
