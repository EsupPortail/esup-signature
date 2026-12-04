package org.esupportail.esupsignature.service;

import org.esupportail.esupsignature.entity.Message;
import org.esupportail.esupsignature.entity.User;
import org.esupportail.esupsignature.repository.MessageRepository;
import org.esupportail.esupsignature.service.security.HtmlSanitizerService;
import org.esupportail.esupsignature.web.controller.admin.MessageAdminController;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Date;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class MessageServiceTest {
    @Mock private MessageRepository messageRepository;
    @Mock private UserService userService;
    @Mock private HtmlSanitizerService htmlSanitizerService;
    @InjectMocks private MessageService messageService;

    @Test
    void updatesExistingMessageThroughAdminAndPreservesAcknowledgements() throws Exception {
        Message message = new Message();
        User reader = new User();
        message.getUsers().add(reader);
        when(messageRepository.findById(42L)).thenReturn(Optional.of(message));
        when(htmlSanitizerService.sanitize("<p>Edited</p>")).thenReturn("Edited");
        MessageAdminController controller = new MessageAdminController(messageService);
        assertThat(controller.updateMessage(42L, "<p>Edited</p>", "2030-12-15", " Maintenance "))
                .isEqualTo("redirect:/admin/messages");
        assertThat(message.getTitle()).isEqualTo("Maintenance");
        assertThat(message.getText()).isEqualTo("Edited");
        assertThat(message.getEndDate()).isEqualTo(new java.text.SimpleDateFormat("yyyy-MM-dd").parse("2030-12-15"));
        assertThat(message.getUsers()).containsExactly(reader);
        verify(messageRepository).save(message);
    }

    @Test
    void rejectsMissingMessageWithoutCreatingOne() {
        when(messageRepository.findById(42L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> messageService.updateMessage(42L, "2030-12-15", "Edited", "Maintenance"))
                .isInstanceOf(ResponseStatusException.class);
        verify(messageRepository, never()).save(any());
    }

    @Test
    void createsMessageWithTitleThroughAdmin() throws Exception {
        when(htmlSanitizerService.sanitize("<p>News</p>")).thenReturn("News");
        MessageAdminController controller = new MessageAdminController(messageService);
        assertThat(controller.addMessage("<p>News</p>", "2030-12-15", " Information "))
                .isEqualTo("redirect:/admin/messages");
        org.mockito.ArgumentCaptor<Message> argument = org.mockito.ArgumentCaptor.forClass(Message.class);
        verify(messageRepository).save(argument.capture());
        assertThat(argument.getValue().getTitle()).isEqualTo("Information");
        assertThat(argument.getValue().getText()).isEqualTo("News");
    }

    @Test
    void rejectsMissingBlankAndOverlongTitlesWithoutSaving() {
        for (String title : java.util.Arrays.asList(null, "", "   ", "x".repeat(256))) {
            assertThatThrownBy(() -> messageService.createMessage("2030-12-15", "News", title))
                    .isInstanceOf(ResponseStatusException.class)
                    .satisfies(exception -> assertThat(((ResponseStatusException) exception).getStatusCode())
                            .isEqualTo(org.springframework.http.HttpStatus.BAD_REQUEST));
        }
        verify(messageRepository, never()).save(any());
    }

    @Test
    void includesMessagesExpiringTodayAndSanitizesTheirContent() {
        User user = new User();
        Date today = Date.from(LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant());
        Message message = new Message();
        message.setText("<p>News</p>");
        when(messageRepository.findByUsersNotContainsAndEndDateGreaterThanEqual(user, today)).thenReturn(List.of(message));
        when(htmlSanitizerService.sanitize("<p>News</p>")).thenReturn("News");
        assertThat(messageService.getByUserNeverRead(user)).containsExactly(message);
        assertThat(message.getText()).isEqualTo("News");
    }
}
