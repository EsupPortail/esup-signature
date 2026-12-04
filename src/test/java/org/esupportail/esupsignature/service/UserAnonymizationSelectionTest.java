package org.esupportail.esupsignature.service;

import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Calendar;
import java.util.Date;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class UserAnonymizationSelectionTest {

    @Test
    void disabledOrInvalidDelayNeverSelectsUsers() {
        GlobalProperties properties = new GlobalProperties();
        UserRepository repository = mock(UserRepository.class);
        UserService service = service(properties, repository);
        for (Integer delay : new Integer[]{null, -1, 0}) {
            properties.setDelayBeforeAnonymization(delay);
            assertThat(service.getUserIdsToAnonymize()).isEmpty();
        }
        verifyNoInteractions(repository);
    }

    @Test
    void selectsOnlyIdsUsingTheConfiguredCalendarDayCutoff() {
        GlobalProperties properties = new GlobalProperties();
        properties.setDelayBeforeAnonymization(365);
        UserRepository repository = mock(UserRepository.class);
        Calendar earliest = Calendar.getInstance();
        earliest.add(Calendar.DAY_OF_YEAR, -365);
        when(repository.findUserIdsToAnonymize(any(Date.class))).thenAnswer(invocation -> {
            Date cutoff = invocation.getArgument(0);
            Calendar latest = Calendar.getInstance();
            latest.add(Calendar.DAY_OF_YEAR, -365);
            assertThat(cutoff).isBetween(earliest.getTime(), latest.getTime(), true, true);
            return List.of(12L, 42L);
        });
        assertThat(service(properties, repository).getUserIdsToAnonymize()).containsExactly(12L, 42L);
        verify(repository).findUserIdsToAnonymize(any(Date.class));
        verifyNoMoreInteractions(repository);
    }

    private UserService service(GlobalProperties properties, UserRepository repository) {
        UserService service = mock(UserService.class, CALLS_REAL_METHODS);
        ReflectionTestUtils.setField(service, "globalProperties", properties);
        ReflectionTestUtils.setField(service, "userRepository", repository);
        return service;
    }
}
