package org.esupportail.esupsignature.service;

import org.esupportail.esupsignature.entity.SignRequest;
import org.esupportail.esupsignature.entity.User;
import org.esupportail.esupsignature.repository.SignRequestRepository;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class SignRequestAnonymizationTest {

    @Test
    void anonymizesAuthorAndRemovesViewsIncludingRequestsCreatedByOtherUsers() {
        User user = new User();
        user.setEppn("deleted@example.org");
        User other = new User();
        other.setEppn("other@example.org");
        User anonymous = new User();
        anonymous.setEppn("anonymous");
        SignRequest authored = new SignRequest();
        authored.setCreateBy(user);
        authored.getViewedBy().add(user);
        SignRequest viewed = new SignRequest();
        viewed.setCreateBy(other);
        viewed.getViewedBy().add(user);
        viewed.getViewedBy().add(other);
        SignRequestRepository signRequestRepository = mock(SignRequestRepository.class);
        when(signRequestRepository.findByCreateByEppn(user.getEppn())).thenReturn(List.of(authored));
        when(signRequestRepository.findByViewedByEppn(user.getEppn())).thenReturn(List.of(authored, viewed));
        SignRequestService signRequestService = mock(SignRequestService.class, CALLS_REAL_METHODS);
        ReflectionTestUtils.setField(signRequestService, "signRequestRepository", signRequestRepository);

        signRequestService.anonymize(user.getEppn(), anonymous);

        assertThat(authored.getCreateBy()).isSameAs(anonymous);
        assertThat(authored.getViewedBy()).isEmpty();
        assertThat(viewed.getCreateBy()).isSameAs(other);
        assertThat(viewed.getViewedBy()).containsExactly(other);
    }
}
