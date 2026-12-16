package org.esupportail.esupsignature.service;

import org.esupportail.esupsignature.dto.ws.WorkflowStepDto;
import org.junit.jupiter.api.Test;
import java.util.List;
import org.esupportail.esupsignature.entity.SignBook;
import org.esupportail.esupsignature.entity.User;
import org.esupportail.esupsignature.entity.Workflow;
import org.esupportail.esupsignature.repository.SignBookRepository;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class WorkflowDefaultCommentTest {
    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"Custom comment"})
    void appliesDefaultOnlyWhenCommentIsNull(String comment) {
        SignBookService service = mock(SignBookService.class, CALLS_REAL_METHODS);
        UserService userService = mock(UserService.class);
        User user = new User();
        user.setEppn("creator");
        when(userService.getByEppn("creator")).thenReturn(user);
        LiveWorkflowService liveWorkflowService = mock(LiveWorkflowService.class);
        Workflow workflow = new Workflow();
        workflow.setFromCode(false);
        workflow.setDefaultCommentMessage("Default\ncomment <test>");
        ReflectionTestUtils.setField(service, "userService", userService);
        ReflectionTestUtils.setField(service, "liveWorkflowService", liveWorkflowService);
        ReflectionTestUtils.setField(service, "signBookRepository", mock(SignBookRepository.class));

        SignBook result = service.createSignBook("Title", workflow, "Workflow", "creator", false, comment);

        String expected = comment;
        if (comment == null) {
            expected = workflow.getDefaultCommentMessage();
        }
        assertThat(result.getDescription()).isEqualTo(expected);
    }
    @Test
    void storesTheSubmittedCommentBeforeSendingTheInvitation() throws Exception {
        SignBookService service = mock(SignBookService.class, CALLS_REAL_METHODS);
        UserService userService = mock(UserService.class);
        UserPropertieService userPropertieService = mock(UserPropertieService.class);
        ReflectionTestUtils.setField(service, "userService", userService);
        ReflectionTestUtils.setField(service, "userPropertieService", userPropertieService);
        SignBook book = new SignBook();
        book.setId(7L);
        book.setDescription("Previous comment");
        List<WorkflowStepDto> steps = List.of();
        doNothing().when(service).importWorkflowFromWorkflowStepDto(7L, steps, "creator");
        doAnswer(invocation -> {
            assertThat(book.getDescription()).isEqualTo("Submitted comment");
            return null;
        }).when(service).pendingSignBook(book, null, "creator", "creator", false, true);

        service.sendSignBook(book, true, "Submitted comment", steps, "creator", "creator", false);

        verify(service).pendingSignBook(book, null, "creator", "creator", false, true);
    }

}
