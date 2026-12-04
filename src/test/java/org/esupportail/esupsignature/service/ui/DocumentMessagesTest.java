package org.esupportail.esupsignature.service.ui;

import org.esupportail.esupsignature.dto.mapper.UiFetchSignRequestMapper;
import org.esupportail.esupsignature.dto.page.user.signrequest.*;
import org.esupportail.esupsignature.entity.*;
import org.esupportail.esupsignature.entity.enums.UserType;
import org.esupportail.esupsignature.entity.enums.SignRequestStatus;
import org.esupportail.esupsignature.service.*;
import org.esupportail.esupsignature.service.security.PreAuthorizeService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.*;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DocumentMessagesTest {
    @Mock private SignRequestService signRequestService;
    @Mock private UserService userService;
    @Mock private PreAuthorizeService preAuthorizeService;
    @Spy private UiFetchSignRequestMapper mapper = new UiFetchSignRequestMapper();
    @InjectMocks private UiFetchSignRequestService service;

    @Test
    void mergesDescriptionNotesAndAnchorsWithoutTreatingSignaturePlacementsAsMessages() {
        SignRequest request = request(UserType.ldap);
        request.getParentSignBook().setDescription("Consigne générale");
        Comment later = comment(2L, true, 200);
        Comment earlier = comment(1L, false, 100);
        earlier.setPageNumber(3);
        earlier.setPosX(30);
        earlier.setPosY(40);
        Comment placement = comment(3L, false, 300);
        placement.setStepNumber(2);
        request.setComments(List.of(later, placement, earlier));
        when(signRequestService.isEditable(42L, "alice")).thenReturn(true);
        when(preAuthorizeService.signRequestRecipientAndViewers(42L, "alice")).thenReturn(true);

        SignRequestMessagesDto view = service.getMessages(42L, "alice", "alice");

        assertThat(view.getMessages()).extracting(DocumentMessageViewDto::getViewId)
                .containsExactly("signbook-7", "comment-1", "comment-2");
        DocumentMessageViewDto annotation = view.getMessages().get(1);
        assertThat(annotation.getPageNumber()).isEqualTo(3);
        assertThat(annotation.getPosX()).isEqualTo(30);
        assertThat(annotation.getContext()).isEqualTo("request");
        assertThat(annotation.isEditable()).isTrue();
        assertThat(view.getMessages().getFirst().getCreatedAt()).isNull();
    }

    @Test
    void externalReaderCannotReadHiddenExchanges() {
        SignRequest request = request(UserType.external);
        Workflow workflow = new Workflow();
        workflow.setExternalCanReaderAnnotations(false);
        request.getParentSignBook().getLiveWorkflow().setWorkflow(workflow);
        request.setComments(List.of(comment(1L, true, 100)));
        SignRequestMessagesDto view = service.getMessages(42L, "alice", "alice");
        assertThat(view.isReadable()).isFalse();
        assertThat(view.isWritable()).isFalse();
        assertThat(view.getMessages()).isEmpty();
    }

    @Test
    void keepsTheExistingManagerPermissionToDeleteAnAnnotationInReadOnlyMode() {
        SignRequest request = request(UserType.ldap);
        Comment annotation = comment(1L, false, 100);
        annotation.setPageNumber(1);
        annotation.setPosX(10);
        annotation.setPosY(20);
        request.setComments(List.of(annotation));
        when(preAuthorizeService.signRequestCommentDelete(42L, 1L, "alice")).thenReturn(true);

        SignRequestMessagesDto view = service.getMessages(42L, "alice", "alice");

        assertThat(view.isWritable()).isFalse();
        assertThat(view.getMessages().getFirst().isEditable()).isFalse();
        assertThat(view.getMessages().getFirst().isDeletable()).isTrue();
    }

    @Test
    void identifiesLegacyPinkStatusNotesWithoutChangingOrdinaryMessages() {
        SignRequest request = request(UserType.ldap);
        Comment statusComment = comment(1L, true, 100);
        statusComment.setPostitColor("#ff7eb9");
        Comment ordinary = comment(2L, true, 200);
        request.setComments(List.of(statusComment, ordinary));
        request.setStatus(SignRequestStatus.refused);

        SignRequestMessagesDto refused = service.getMessages(42L, "alice", "alice");
        assertThat(refused.getMessages()).extracting(DocumentMessageViewDto::getType).containsExactly("refusal", "note");
        assertThat(refused.getMessages().getFirst().getContext()).isEqualTo("refusal");
        assertThat(refused.getMessages().getFirst().isEditable()).isFalse();
        assertThat(refused.getMessages().getFirst().isDeletable()).isFalse();

        request.setStatus(SignRequestStatus.expired);
        SignRequestMessagesDto expired = service.getMessages(42L, "alice", "alice");
        assertThat(expired.getMessages()).extracting(DocumentMessageViewDto::getType).containsExactly("expiration", "note");
        assertThat(expired.getMessages().getFirst().getContext()).isEqualTo("expiration");

        request.setStatus(SignRequestStatus.pending);
        assertThat(service.getMessages(42L, "alice", "alice").getMessages())
                .extracting(DocumentMessageViewDto::getType).containsExactly("note", "note");
    }

    @Test
    void retainsTheRefusalOrExpirationOfAnArchivedRequestWhoseStatusIsCompleted() {
        SignRequest request = request(UserType.ldap);
        request.setStatus(SignRequestStatus.completed);
        request.setArchiveStatus(org.esupportail.esupsignature.entity.enums.ArchiveStatus.archived);
        Comment statusComment = comment(7610L, true, 100);
        statusComment.setPostitColor("#FF7EB9");
        statusComment.setRefuse(false);
        statusComment.setText("non");
        statusComment.setPageNumber(0);
        request.setComments(List.of(statusComment, comment(7611L, true, 200)));
        request.getParentSignBook().setStatus(SignRequestStatus.refused);

        SignRequestMessagesDto refused = service.getMessages(42L, "alice", "alice");
        assertThat(refused.getMessages()).extracting(DocumentMessageViewDto::getType).containsExactly("refusal", "note");
        assertThat(refused.getMessages().getFirst().getContext()).isEqualTo("refusal");
        assertThat(refused.getMessages().getFirst().isEditable()).isFalse();
        assertThat(refused.getMessages().getFirst().isDeletable()).isFalse();

        request.getParentSignBook().setStatus(SignRequestStatus.expired);
        SignRequestMessagesDto expired = service.getMessages(42L, "alice", "alice");
        assertThat(expired.getMessages()).extracting(DocumentMessageViewDto::getType).containsExactly("expiration", "note");
        assertThat(expired.getMessages().getFirst().getContext()).isEqualTo("expiration");

        request.setStatus(SignRequestStatus.refused);
        assertThat(service.getMessages(42L, "alice", "alice").getMessages().getFirst().getType()).isEqualTo("refusal");
    }

    @Test
    void refusalsAndOtherAuthorsMessagesAreNeverEditable() {
        Comment refusal = comment(1L, true, 100);
        refusal.setRefuse(true);
        assertThat(mapper.toDocumentMessage(refusal, "alice", true).isEditable()).isFalse();
        assertThat(mapper.toDocumentMessage(refusal, "alice", true).getContext()).isEqualTo("refusal");
        Comment other = comment(2L, true, 200);
        assertThat(mapper.toDocumentMessage(other, "bob", true).isEditable()).isFalse();
        assertThat(mapper.toDocumentMessage(other, "alice", false).isEditable()).isFalse();
    }

    private SignRequest request(UserType type) {
        User user = new User();
        user.setEppn("alice");
        user.setUserType(type);
        when(userService.getByEppn("alice")).thenReturn(user);
        SignBook book = new SignBook();
        book.setId(7L);
        book.setLiveWorkflow(new LiveWorkflow());
        SignRequest request = new SignRequest();
        request.setId(42L);
        request.setParentSignBook(book);
        when(signRequestService.getById(42L)).thenReturn(request);
        return request;
    }

    private Comment comment(Long id, boolean postit, long date) {
        User author = new User();
        author.setEppn("alice");
        author.setFirstname("Alice");
        Comment comment = new Comment();
        comment.setId(id);
        comment.setCreateBy(author);
        comment.setCreateDate(new Date(date));
        comment.setText("Message " + id);
        comment.setPostit(postit);
        return comment;
    }
}
