package org.esupportail.esupsignature.service;

import org.esupportail.esupsignature.entity.Message;
import org.esupportail.esupsignature.entity.User;
import org.esupportail.esupsignature.repository.MessageRepository;
import org.esupportail.esupsignature.service.security.HtmlSanitizerService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.time.LocalDate;
import java.time.ZoneId;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import java.util.List;

@Service
public class MessageService {

    private final MessageRepository messageRepository;
    private final UserService userService;
    private final HtmlSanitizerService htmlSanitizerService;

    public MessageService(MessageRepository messageRepository,
                          UserService userService,
                          HtmlSanitizerService htmlSanitizerService) {
        this.messageRepository = messageRepository;
        this.userService = userService;
        this.htmlSanitizerService = htmlSanitizerService;
    }

    public void createMessage(String endDate, String text, String title) throws ParseException {
        Message message = new Message();
        Date date = new SimpleDateFormat("yyyy-MM-dd").parse(endDate);
        message.setTitle(validateTitle(title));
        message.setEndDate(date);
        message.setText(htmlSanitizerService.sanitize(text));
        messageRepository.save(message);
    }

    @Transactional
    public void updateMessage(Long id, String endDate, String text, String title) throws ParseException {
        Message message = messageRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        Date date = new SimpleDateFormat("yyyy-MM-dd").parse(endDate);
        message.setTitle(validateTitle(title));
        message.setEndDate(date);
        message.setText(htmlSanitizerService.sanitize(text));
        messageRepository.save(message);
    }

    @Transactional
    public void deleteMessage(Long id) {
        messageRepository.deleteById(id);
    }

    public Page<Message> getAll(Pageable pageable) {
        Page<Message> messages = messageRepository.findAll(pageable);
        messages.forEach(this::sanitizeMessage);
        return messages;
    }

    public List<Message> getByUserNeverRead(User user) {
        return sanitizeMessages(messageRepository.findByUsersNotContainsAndEndDateGreaterThanEqual(user,
                Date.from(LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant())));
    }

    public List<Message> getByUserAlreadyRead(User user) {
        return sanitizeMessages(messageRepository.findByUsersContains(user));
    }

    @Transactional
    public void disableMessageForUser(String authUserEppn, long id) {
        User authUser = userService.getByEppn(authUserEppn);
        Message message = messageRepository.findById(id).get();
        message.getUsers().add(authUser);
    }

    @Transactional
    public void anonymize(User user) {
        for(Message message : getByUserAlreadyRead(user)) {
            message.getUsers().remove(user);
        }
    }

    private String validateTitle(String title) {
        if (title == null || title.isBlank() || title.strip().length() > 255) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        return title.strip();
    }

    private List<Message> sanitizeMessages(List<Message> messages) {
        messages.forEach(this::sanitizeMessage);
        return messages;
    }

    private void sanitizeMessage(Message message) {
        if(message != null) {
            message.setText(htmlSanitizerService.sanitize(message.getText()));
        }
    }

}
