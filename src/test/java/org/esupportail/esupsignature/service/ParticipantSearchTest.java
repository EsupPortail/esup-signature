package org.esupportail.esupsignature.service;

import org.esupportail.esupsignature.entity.User;
import org.esupportail.esupsignature.repository.SignBookRepository;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class ParticipantSearchTest {
    @Test
    void shortSearchWithoutSelectionDoesNotQueryTheDatabase() {
        SignBookRepository signBookRepository = mock(SignBookRepository.class);
        SignBookService signBookService = service(signBookRepository, mock(UserService.class));
        assertThat(signBookService.searchParticipants("owner", false, null, "ab", "all")).isEmpty();
        verifyNoInteractions(signBookRepository);
    }

    @Test
    void selectionIsResolvedInsideTheSameScopeAndSearchesAreBounded() {
        SignBookRepository signBookRepository = mock(SignBookRepository.class);
        UserService userService = mock(UserService.class);
        User user = new User();
        when(userService.getByEppn("owner")).thenReturn(user);
        SignBookService signBookService = service(signBookRepository, userService);
        signBookService.searchParticipants("owner", false, null, null, "alice@example.org");
        verify(signBookRepository).searchParticipants(false, null, user, null, "alice@example.org", PageRequest.of(0, 20));
        signBookService.searchParticipants("manager", false, 42L, " Bob ", null);
        verify(signBookRepository).searchParticipants(false, 42L, null, "%bob%", null, PageRequest.of(0, 20));
        signBookService.searchParticipants("admin", true, null, " Bob ", null);
        verify(signBookRepository).searchParticipants(true, null, null, "%bob%", null, PageRequest.of(0, 20));
    }

    private SignBookService service(SignBookRepository signBookRepository, UserService userService) {
        SignBookService signBookService = mock(SignBookService.class, CALLS_REAL_METHODS);
        ReflectionTestUtils.setField(signBookService, "signBookRepository", signBookRepository);
        ReflectionTestUtils.setField(signBookService, "userService", userService);
        return signBookService;
    }
}
