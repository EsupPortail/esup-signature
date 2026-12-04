package org.esupportail.esupsignature.service;

import org.esupportail.esupsignature.entity.Comment;
import org.esupportail.esupsignature.entity.SignRequest;
import org.esupportail.esupsignature.entity.User;
import org.esupportail.esupsignature.repository.CommentRepository;
import org.esupportail.esupsignature.repository.SignRequestRepository;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import java.util.Optional;
import java.util.ArrayList;
import java.util.Collections;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class CommentServiceTest {

    @Test
    void conversationCanContainMoreThanNineMessages() {
        SignRequest signRequest = new SignRequest();
        Comment existing = new Comment();
        existing.setPostit(true);
        signRequest.setComments(new ArrayList<>(Collections.nCopies(12, existing)));
        SignRequestRepository requests = mock(SignRequestRepository.class);
        UserService users = mock(UserService.class);
        when(requests.findByIdForUpdate(42L)).thenReturn(Optional.of(signRequest));
        when(users.getByEppn("user")).thenReturn(new User());
        CommentService service = new CommentService(mock(CommentRepository.class), requests, users);

        service.create(42L, "Message", null, null, null, null, true, null, "user");

        assertThat(signRequest.getComments()).hasSize(13);
    }

    @Test
    void locksSignRequestBeforeAddingComment() {
        SignRequest signRequest = new SignRequest();
        User user = new User();
        SignRequestRepository signRequestRepository = mock(SignRequestRepository.class);
        UserService userService = mock(UserService.class);
        CommentRepository commentRepository = mock(CommentRepository.class);
        when(signRequestRepository.findByIdForUpdate(42L)).thenReturn(Optional.of(signRequest));
        when(userService.getByEppn("user")).thenReturn(user);
        CommentService commentService = new CommentService(commentRepository, signRequestRepository, userService);

        Comment comment = commentService.create(42L, "Commentaire", 10, 20, 1, null, true, null, "user");

        InOrder inOrder = inOrder(signRequestRepository, userService, commentRepository);
        inOrder.verify(signRequestRepository).findByIdForUpdate(42L);
        inOrder.verify(userService).getByEppn("user");
        inOrder.verify(commentRepository).save(comment);
        assertThat(signRequest.getComments()).containsExactly(comment);
    }
}
