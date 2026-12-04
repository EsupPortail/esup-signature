package org.esupportail.esupsignature.web.template;

import org.esupportail.esupsignature.dto.page.user.signrequest.*;
import org.esupportail.esupsignature.service.*;
import org.esupportail.esupsignature.service.ui.UiFetchSignRequestService;
import org.esupportail.esupsignature.web.controller.UserAndOtpSignRequestController;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.*;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class DocumentMessagesControllerTest {
    @Mock private SignRequestService requests;
    @Mock private CommentService comments;
    @Mock private UiFetchSignRequestService views;
    @Mock private SignRequestCommentNotificationService signRequestCommentNotificationService;
    @InjectMocks private UserAndOtpSignRequestController controller;

    @Test
    void acknowledgesOnlyCommentsVisibleInThisRequest() {
        SignRequestMessagesDto visible = view(true, true);
        DocumentMessageViewDto message = new DocumentMessageViewDto();
        message.setCommentId(1L);
        visible.setMessages(List.of(message));
        when(views.getMessages(42L, "alice", "alice")).thenReturn(visible);
        assertThatThrownBy(() -> controller.acknowledgeMessages("alice", "alice", 42L, 99L))
                .isInstanceOf(ResponseStatusException.class);
        verifyNoInteractions(signRequestCommentNotificationService);
        controller.acknowledgeMessages("alice", "alice", 42L, 1L);
        verify(signRequestCommentNotificationService).acknowledgeMessages(42L, "alice", 1L);
    }

    @Test
    void rejectsMessagesFromAnotherRequestBeforeChangingAnything() {
        when(views.getMessages(42L, "alice", "alice")).thenReturn(view(true, true));
        assertThatThrownBy(() -> controller.updateMessage("alice", "alice", 42L, 99L, "Text", new ExtendedModelMap(), request()))
                .isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> controller.deleteMessage("alice", "alice", 42L, 99L, new ExtendedModelMap(), request()))
                .isInstanceOf(ResponseStatusException.class);
        verifyNoInteractions(comments);
    }

    @Test
    void deniesReadingHiddenMessages() {
        when(views.getMessages(42L, "alice", "alice")).thenReturn(view(false, false));
        assertThatThrownBy(() -> controller.messages("alice", "alice", 42L, new ExtendedModelMap(), request()))
                .isInstanceOf(ResponseStatusException.class);
    }

    @Test
    void rejectsBlankTextAndIncompleteAnchorsBeforeWriting() {
        when(views.getMessages(42L, "alice", "alice")).thenReturn(view(true, true));
        assertThatThrownBy(() -> controller.addMessage("alice", "alice", 42L, " ", null, null, null, false, new ExtendedModelMap(), request()))
                .isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> controller.addMessage("alice", "alice", 42L, "Text", 1, null, 20, false, new ExtendedModelMap(), request()))
                .isInstanceOf(ResponseStatusException.class);
        verifyNoInteractions(requests);
    }

    @Test
    void sendsAnAnnotationAndReturnsTheOtpThreadWithoutRedirect() throws Exception {
        when(views.getMessages(42L, "alice", "alice")).thenReturn(view(true, true));
        when(requests.addComment(42L, "Text", 2, 10, 20, null, null, null, null, "alice", "alice", false)).thenReturn(99L);
        ExtendedModelMap model = new ExtendedModelMap();
        String response = controller.addMessage("alice", "alice", 42L, "Text", 2, 10, 20, false, model, request());
        assertThat(response).isEqualTo("user/signrequests/cards/messages :: update");
        assertThat(model.get("messageProfile")).isEqualTo("otp");
    }

    @Test
    void returnsTheCounterWithTheSameVisibilityRulesAsTheThread() {
        when(views.getMessages(42L, "alice", "alice")).thenReturn(view(true, false));
        ExtendedModelMap model = new ExtendedModelMap();
        assertThat(controller.messageCount("alice", "alice", 42L, model, request()))
                .isEqualTo("user/signrequests/cards/messages :: count");
        assertThat(model.get("outOfBand")).isNull();
        when(views.getMessages(42L, "alice", "alice")).thenReturn(view(false, false));
        assertThatThrownBy(() -> controller.messageCount("alice", "alice", 42L, model, request()))
                .isInstanceOf(ResponseStatusException.class);
    }

    private SignRequestMessagesDto view(boolean readable, boolean writable) {
        SignRequestMessagesDto view = new SignRequestMessagesDto();
        view.setSignRequestId(42L);
        view.setReadable(readable);
        view.setWritable(writable);
        view.setMessages(List.of());
        return view;
    }

    private MockHttpServletRequest request() {
        return new MockHttpServletRequest("POST", "/otp/signrequests/42/messages");
    }
}
