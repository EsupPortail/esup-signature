package org.esupportail.esupsignature.service;

import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.dss.service.DSSService;
import org.esupportail.esupsignature.entity.SignBook;
import org.esupportail.esupsignature.entity.enums.ArchiveStatus;
import org.esupportail.esupsignature.repository.SignBookRepository;
import org.esupportail.esupsignature.service.scheduler.TaskActivity.Status;
import org.esupportail.esupsignature.service.scheduler.TaskService;
import org.esupportail.esupsignature.service.scheduler.TaskService.Task;
import org.esupportail.esupsignature.service.security.TrustedDomainService;
import org.esupportail.esupsignature.service.utils.AnonymizeService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.PageRequest;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verifyNoInteractions;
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
        when(signBookRepository.findByDeletedIsTrueAndIdGreaterThanOrderByIdAsc(0L, PageRequest.of(0, 100)))
                .thenReturn(List.of(first, second));
        doAnswer(invocation -> {
            assertThat(taskService.getActivities().get(Task.clean).getStatus()).isEqualTo(Status.running);
            assertThat(taskService.requestStop(Task.clean)).isTrue();
            assertThat(taskService.getActivities().get(Task.clean).getStatus()).isEqualTo(Status.stopping);
            taskService.initCleanning("system");
            return null;
        }).when(signBookService).deleteDefinitive(1L, "system");

        taskService.initCleanning("system");

        verify(signBookRepository).findByDeletedIsTrueAndIdGreaterThanOrderByIdAsc(0L, PageRequest.of(0, 100));
        verify(signBookService, never()).deleteDefinitive(2L, "system");
        assertThat(taskService.getActivities().get(Task.clean).getStatus()).isEqualTo(Status.stopped);
    }
    @Test
    void archivedCleanupProcessesChangingResultsWithoutSkippingOrRepeatingItems() {
        GlobalProperties globalProperties = new GlobalProperties();
        globalProperties.setDelayBeforeCleaning(0);
        globalProperties.setTrashKeepDelay(0);
        SignBookRepository signBookRepository = mock(SignBookRepository.class);
        SignBookService signBookService = mock(SignBookService.class);
        TaskService taskService = newTaskService(globalProperties, signBookRepository, signBookService);
        List<SignBook> signBooks = signBooks(235);
        signBooks.forEach(signBook -> signBook.setArchiveStatus(ArchiveStatus.archived));
        when(signBookRepository.findByArchiveStatusAndIdGreaterThanOrderByIdAsc(eq(ArchiveStatus.archived), anyLong(), any()))
                .thenAnswer(invocation -> batch(signBooks.stream()
                        .filter(signBook -> signBook.getArchiveStatus() == ArchiveStatus.archived).toList(),
                        invocation.getArgument(1), invocation.getArgument(2)));
        when(signBookRepository.findByDeletedIsTrueAndIdGreaterThanOrderByIdAsc(anyLong(), any())).thenReturn(List.of());
        doAnswer(invocation -> {
            Long id = invocation.getArgument(0);
            // Some archives still have files and remain eligible after cleaning.
            if (id % 4 == 0) {
                signBooks.stream().filter(signBook -> signBook.getId().equals(id)).findFirst().orElseThrow()
                        .setArchiveStatus(ArchiveStatus.cleaned);
            }
            return null;
        }).when(signBookService).cleanFiles(anyLong(), eq("system"));

        taskService.initCleanning("system");

        for (SignBook signBook : signBooks) {
            verify(signBookService).cleanFiles(signBook.getId(), "system");
        }
        verify(signBookService, times(235)).cleanFiles(anyLong(), eq("system"));
        verify(signBookRepository, times(3)).findByArchiveStatusAndIdGreaterThanOrderByIdAsc(
                eq(ArchiveStatus.archived), anyLong(), any());
        verify(signBookRepository).findByDeletedIsTrueAndIdGreaterThanOrderByIdAsc(0L, PageRequest.of(0, 100));
    }

    @Test
    void trashCleanupAdvancesPastRetainedItemsAndHandlesDeletedRowsWithoutSkipping() {
        GlobalProperties globalProperties = new GlobalProperties();
        globalProperties.setDelayBeforeCleaning(-1);
        globalProperties.setTrashKeepDelay(10);
        SignBookRepository signBookRepository = mock(SignBookRepository.class);
        SignBookService signBookService = mock(SignBookService.class);
        TaskService taskService = newTaskService(globalProperties, signBookRepository, signBookService);
        List<SignBook> signBooks = signBooks(235);
        Date oldDate = Date.from(Instant.now().minus(30, ChronoUnit.DAYS));
        for (int i = 0; i < signBooks.size(); i++) {
            signBooks.get(i).setCreateDate(oldDate);
            if (i < 100) {
                signBooks.get(i).setDeleteDate(new Date());
            }
        }
        List<SignBook> remaining = new ArrayList<>(signBooks);
        when(signBookRepository.findByDeletedIsTrueAndIdGreaterThanOrderByIdAsc(anyLong(), any()))
                .thenAnswer(invocation -> batch(remaining, invocation.getArgument(0), invocation.getArgument(1)));
        doAnswer(invocation -> {
            Long id = invocation.getArgument(0);
            remaining.removeIf(signBook -> signBook.getId().equals(id));
            return null;
        }).when(signBookService).deleteDefinitive(anyLong(), eq("system"));

        taskService.initCleanning("system");

        assertThat(remaining).containsExactlyElementsOf(signBooks.subList(0, 100));
        for (SignBook signBook : signBooks.subList(100, 235)) {
            verify(signBookService).deleteDefinitive(signBook.getId(), "system");
        }
        verify(signBookService, times(135)).deleteDefinitive(anyLong(), eq("system"));
        verify(signBookRepository, times(3)).findByDeletedIsTrueAndIdGreaterThanOrderByIdAsc(anyLong(), any());
    }

    @Test
    void stopAtArchiveBatchBoundaryPreventsNextBatchAndTrashCleanup() {
        GlobalProperties globalProperties = new GlobalProperties();
        globalProperties.setDelayBeforeCleaning(0);
        globalProperties.setTrashKeepDelay(0);
        SignBookRepository signBookRepository = mock(SignBookRepository.class);
        SignBookService signBookService = mock(SignBookService.class);
        TaskService taskService = newTaskService(globalProperties, signBookRepository, signBookService);
        when(signBookRepository.findByArchiveStatusAndIdGreaterThanOrderByIdAsc(eq(ArchiveStatus.archived), anyLong(), any()))
                .thenReturn(signBooks(100));
        doAnswer(invocation -> {
            taskService.requestStop(Task.clean);
            return null;
        }).when(signBookService).cleanFiles(200L, "system");

        taskService.initCleanning("system");

        verify(signBookService, times(100)).cleanFiles(anyLong(), eq("system"));
        verify(signBookRepository, times(1)).findByArchiveStatusAndIdGreaterThanOrderByIdAsc(
                eq(ArchiveStatus.archived), anyLong(), any());
        verify(signBookRepository, never()).findByDeletedIsTrueAndIdGreaterThanOrderByIdAsc(anyLong(), any());
        assertThat(taskService.getActivities().get(Task.clean).getStatus()).isEqualTo(Status.stopped);
    }

    @Test
    void disabledCleanupDoesNotReadAnyBatches() {
        GlobalProperties globalProperties = new GlobalProperties();
        globalProperties.setDelayBeforeCleaning(-1);
        globalProperties.setTrashKeepDelay(-1);
        SignBookRepository signBookRepository = mock(SignBookRepository.class);
        SignBookService signBookService = mock(SignBookService.class);

        newTaskService(globalProperties, signBookRepository, signBookService).initCleanning("system");

        verifyNoInteractions(signBookRepository, signBookService);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 100, 200})
    void emptyAndFullBatchesTerminateForBothCleanupPhases(int count) {
        GlobalProperties globalProperties = new GlobalProperties();
        globalProperties.setDelayBeforeCleaning(0);
        globalProperties.setTrashKeepDelay(0);
        SignBookRepository signBookRepository = mock(SignBookRepository.class);
        SignBookService signBookService = mock(SignBookService.class);
        List<SignBook> signBooks = signBooks(count);
        signBooks.forEach(signBook -> signBook.setCreateDate(new Date()));
        when(signBookRepository.findByArchiveStatusAndIdGreaterThanOrderByIdAsc(eq(ArchiveStatus.archived), anyLong(), any()))
                .thenAnswer(invocation -> batch(signBooks, invocation.getArgument(1), invocation.getArgument(2)));
        when(signBookRepository.findByDeletedIsTrueAndIdGreaterThanOrderByIdAsc(anyLong(), any()))
                .thenAnswer(invocation -> batch(signBooks, invocation.getArgument(0), invocation.getArgument(1)));

        newTaskService(globalProperties, signBookRepository, signBookService).initCleanning("system");

        verify(signBookService, times(count)).cleanFiles(anyLong(), eq("system"));
        verify(signBookService, times(count)).deleteDefinitive(anyLong(), eq("system"));
        verify(signBookRepository, times(count / 100 + 1)).findByArchiveStatusAndIdGreaterThanOrderByIdAsc(
                eq(ArchiveStatus.archived), anyLong(), any());
        verify(signBookRepository, times(count / 100 + 1)).findByDeletedIsTrueAndIdGreaterThanOrderByIdAsc(anyLong(), any());
    }

    private List<SignBook> batch(List<SignBook> signBooks, long lastProcessedId, Pageable pageable) {
        assertThat(pageable.getPageNumber()).isZero();
        assertThat(pageable.getPageSize()).isEqualTo(100);
        return signBooks.stream().filter(signBook -> signBook.getId() > lastProcessedId)
                .limit(pageable.getPageSize()).toList();
    }

    private List<SignBook> signBooks(int count) {
        List<SignBook> signBooks = new ArrayList<>();
        for (int i = 1; i <= count; i++) {
            SignBook signBook = new SignBook();
            signBook.setId(i * 2L);
            signBooks.add(signBook);
        }
        return signBooks;
    }

    private TaskService newTaskService(GlobalProperties globalProperties, SignBookRepository signBookRepository,
                                      SignBookService signBookService) {
        return new TaskService(globalProperties, new StaticListableBeanFactory().getBeanProvider(DSSService.class),
                mock(TrustedDomainService.class), mock(UserService.class), mock(AnonymizeService.class),
                signBookService, signBookRepository);
    }

}
