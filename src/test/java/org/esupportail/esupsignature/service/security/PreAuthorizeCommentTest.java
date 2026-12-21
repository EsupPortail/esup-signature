package org.esupportail.esupsignature.service.security;

import org.esupportail.esupsignature.entity.Comment;
import org.esupportail.esupsignature.entity.SignRequest;
import org.esupportail.esupsignature.entity.User;
import org.esupportail.esupsignature.service.CommentService;
import org.esupportail.esupsignature.service.SignRequestService;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class PreAuthorizeCommentTest {
    @Test
    void editingOwnPostitRequiresItToBelongToTheRequestedDocument() {
        PreAuthorizeService service = mock(PreAuthorizeService.class, CALLS_REAL_METHODS);
        SignRequestService signRequestService = mock(SignRequestService.class);
        CommentService commentService = mock(CommentService.class);
        ReflectionTestUtils.setField(service, "signRequestService", signRequestService);
        ReflectionTestUtils.setField(service, "commentService", commentService);
        User user = new User();
        user.setEppn("viewer");
        Comment comment = new Comment();
        comment.setId(7L);
        comment.setCreateBy(user);
        SignRequest signRequest = new SignRequest();
        signRequest.getComments().add(comment);
        when(signRequestService.getById(42L)).thenReturn(signRequest);
        when(signRequestService.getById(43L)).thenReturn(new SignRequest());
        when(commentService.getById(7L)).thenReturn(comment);

        assertThat(service.commentCreator(7L, "viewer", 42L)).isTrue();
        assertThat(service.commentCreator(7L, "someone-else", 42L)).isFalse();
        assertThat(service.commentCreator(7L, "viewer", 43L)).isFalse();
        assertThat(service.commentCreator(7L, "viewer", 44L)).isFalse();
    }
}
