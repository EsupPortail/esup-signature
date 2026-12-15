package org.esupportail.esupsignature.service;

import org.esupportail.esupsignature.repository.SignBookRepository;
import org.esupportail.esupsignature.service.scheduler.ScheduledTaskService;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.stream.LongStream;

import static org.mockito.Mockito.*;

class ScheduledTaskServiceAutoReplayTest {

    @Test
    void processesFollowingBooksAndBatchesAfterFailure() throws Exception {
        SignBookRepository signBookRepository = mock(SignBookRepository.class);
        SignRequestService signRequestService = mock(SignRequestService.class);
        when(signBookRepository.findIdsForAutoReplay(eq(0L), any(), any()))
                .thenReturn(LongStream.rangeClosed(1, 100).boxed().toList());
        when(signBookRepository.findIdsForAutoReplay(eq(100L), any(), any())).thenReturn(List.of(101L));
        doThrow(new IllegalStateException("Unavailable")).when(signRequestService).autoReplaySignBook(1L);
        ScheduledTaskService scheduledTaskService = new ScheduledTaskService(null, signBookRepository, null,
                null, null, null, null, null, null, signRequestService, null, null, null);

        scheduledTaskService.autoReplaySignBooks();

        verify(signRequestService).autoReplaySignBook(2L);
        verify(signRequestService).autoReplaySignBook(101L);
        verify(signBookRepository, times(2)).findIdsForAutoReplay(anyLong(), any(), any());
    }
}
