package org.esupportail.esupsignature.service;

import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.dss.service.DSSService;
import org.esupportail.esupsignature.entity.SignBook;
import org.esupportail.esupsignature.repository.SignBookRepository;
import org.esupportail.esupsignature.service.scheduler.TaskActivity.Status;
import org.esupportail.esupsignature.service.scheduler.TaskService;
import org.esupportail.esupsignature.service.scheduler.TaskService.Task;
import org.esupportail.esupsignature.service.security.TrustedDomainService;
import org.esupportail.esupsignature.service.utils.AnonymizeService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.StaticListableBeanFactory;

import java.util.Date;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TaskServiceTest {

    @Test
    void trashOnlyCleanupRemainsActiveUntilItsStopRequestIsProcessed() {
        GlobalProperties properties = new GlobalProperties();
        properties.setTrashKeepDelay(0);
        SignBookRepository signBookRepository = mock(SignBookRepository.class);
        SignBookService signBookService = mock(SignBookService.class);
        TaskService taskService = new TaskService(properties, new StaticListableBeanFactory().getBeanProvider(DSSService.class),
                mock(TrustedDomainService.class), mock(UserService.class), mock(AnonymizeService.class),
                signBookService, signBookRepository);

        SignBook first = new SignBook();
        first.setId(1L);
        first.setCreateDate(new Date());
        SignBook second = new SignBook();
        second.setId(2L);
        second.setCreateDate(new Date());
        when(signBookRepository.findByDeletedIsTrue()).thenReturn(List.of(first, second));
        doAnswer(invocation -> {
            assertThat(taskService.getActivities().get(Task.clean).getStatus()).isEqualTo(Status.running);
            assertThat(taskService.requestStop(Task.clean)).isTrue();
            assertThat(taskService.getActivities().get(Task.clean).getStatus()).isEqualTo(Status.stopping);
            taskService.initCleanning("system");
            return null;
        }).when(signBookService).deleteDefinitive(1L, "system");

        taskService.initCleanning("system");

        verify(signBookRepository).findByDeletedIsTrue();
        verify(signBookService, never()).deleteDefinitive(2L, "system");
        assertThat(taskService.getActivities().get(Task.clean).getStatus()).isEqualTo(Status.stopped);
    }
}
