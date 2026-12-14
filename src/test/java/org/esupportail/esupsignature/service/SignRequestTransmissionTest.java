package org.esupportail.esupsignature.service;

import org.esupportail.esupsignature.entity.SignRequest;
import org.esupportail.esupsignature.entity.SignBook;
import org.esupportail.esupsignature.entity.User;
import org.esupportail.esupsignature.entity.enums.BusinessActionType;
import org.esupportail.esupsignature.entity.enums.SignRequestStatus;
import org.esupportail.esupsignature.service.interfaces.fs.FsFile;
import org.esupportail.esupsignature.service.mail.MailService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.InOrder;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.context.support.StaticMessageSource;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.util.ReflectionTestUtils;
import java.io.ByteArrayInputStream;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class SignRequestTransmissionTest {
    @ParameterizedTest
    @CsvSource({"true,true", "true,false", "false,true", "false,false"})
    void recordsRecipientAndDiscussionOnlyAfterSuccessfulDelivery(boolean delivered, boolean structuredLog) throws Exception {
        SignRequestService service = mock(SignRequestService.class, CALLS_REAL_METHODS);
        org.esupportail.esupsignature.config.GlobalProperties properties = new org.esupportail.esupsignature.config.GlobalProperties();
        properties.setEnableSendByEmail(true);
        ReflectionTestUtils.setField(service, "globalProperties", properties);
        UserService userService = mock(UserService.class);
        MailService mailService = mock(MailService.class);
        CommentService commentService = mock(CommentService.class);
        LogService logService = mock(LogService.class);
        ResourceBundleMessageSource resourceBundleMessageSource = new ResourceBundleMessageSource();
        resourceBundleMessageSource.setBasename("i18n/messages");
        resourceBundleMessageSource.setDefaultEncoding("UTF-8");
        ReflectionTestUtils.setField(service, "userService", userService);
        ReflectionTestUtils.setField(service, "mailService", mailService);
        ReflectionTestUtils.setField(service, "commentService", commentService);
        ReflectionTestUtils.setField(service, "logService", logService);
        ReflectionTestUtils.setField(service, "messageSource", resourceBundleMessageSource);
        SignRequest request = new SignRequest();
        request.setId(42L);
        request.setStatus(SignRequestStatus.completed);
        if (structuredLog) {
            request.setBusinessLogVersion(SignRequest.CURRENT_BUSINESS_LOG_VERSION);
        }
        SignBook signBook = new SignBook();
        signBook.setSubject("Document");
        signBook.setWorkflowName("Workflow");
        request.setParentSignBook(signBook);
        User sender = new User();
        FsFile file = new FsFile(new ByteArrayInputStream(new byte[]{1, 2}), "signed.pdf", "application/pdf");
        doReturn(request).when(service).getById(42L);
        doReturn(true).when(service).canDownloadDocument(request);
        doReturn(file).when(service).getLastSignedFsFile(request);
        when(userService.getByEppn("actual")).thenReturn(sender);
        when(mailService.transmitSignedFile(request, file, "recipient@example.org", sender, "Comment")).thenReturn(delivered);

        assertThat(service.transmitSignedDocument(42L, "recipient@example.org", "actual", "Comment")).isEqualTo(delivered);

        if (delivered) {
            String action = resourceBundleMessageSource.getMessage(
                    BusinessActionType.DOCUMENT_TRANSMITTED_BY_EMAIL.getMessageKey(), null, LocaleContextHolder.getLocale());
            String discussion = resourceBundleMessageSource.getMessage(
                    "signRequest.transmit.discussion", new Object[]{"recipient@example.org"}, LocaleContextHolder.getLocale());
            InOrder order = inOrder(mailService, logService, commentService);
            order.verify(mailService).transmitSignedFile(request, file, "recipient@example.org", sender, "Comment");
            if (structuredLog) {
                order.verify(logService).appendSignRequestAction(request, BusinessActionType.DOCUMENT_TRANSMITTED_BY_EMAIL,
                        SignRequestStatus.completed, SignRequestStatus.completed, action, discussion, "SUCCESS",
                        null, null, null, null, "actual", "actual");
            } else {
                order.verify(logService).create(42L, "Document", "Workflow", null, action, discussion,
                        "SUCCESS", null, null, null, null, "actual", "actual");
            }
            order.verify(commentService).create(42L, discussion, 0, 0, 0, null, false, null, "actual");
            verifyNoMoreInteractions(logService, commentService);
            assertThat(request.getStatus()).isEqualTo(SignRequestStatus.completed);
        } else {
            verifyNoInteractions(logService, commentService);
            when(mailService.transmitSignedFile(request, file, "recipient@example.org", sender, "Comment"))
                    .thenThrow(new jakarta.mail.MessagingException("SMTP failure"));
            assertThatThrownBy(() -> service.transmitSignedDocument(42L, "recipient@example.org", "actual", "Comment"))
                    .isInstanceOf(jakarta.mail.MessagingException.class);
            verifyNoInteractions(logService, commentService);
        }
    }

    @Test
    void refusesAnUnfinishedDocumentBeforeOpeningItsFile() throws Exception {
        SignRequestService service = mock(SignRequestService.class, CALLS_REAL_METHODS);
        ReflectionTestUtils.setField(service, "globalProperties", new org.esupportail.esupsignature.config.GlobalProperties());
        StaticMessageSource messages = new StaticMessageSource();
        messages.addMessage("signRequest.transmit.unavailable", org.springframework.context.i18n.LocaleContextHolder.getLocale(), "Unavailable");
        ReflectionTestUtils.setField(service, "messageSource", messages);
        SignRequest request = new SignRequest();
        request.setStatus(SignRequestStatus.pending);
        doReturn(request).when(service).getById(42L);
        assertThatThrownBy(() -> service.transmitSignedDocument(42L, "recipient@example.org", "actual", "Test comment"))
                .isInstanceOf(AccessDeniedException.class);
        verify(service, never()).getLastSignedFsFile(any());
    }

    @Test
    void usesTheAuthenticatedUserAndPropagatesDeliveryFailure() throws Exception {
        SignRequestService service = mock(SignRequestService.class, CALLS_REAL_METHODS);
        ReflectionTestUtils.setField(service, "globalProperties", new org.esupportail.esupsignature.config.GlobalProperties());
        UserService users = mock(UserService.class);
        MailService mail = mock(MailService.class);
        ReflectionTestUtils.setField(service, "userService", users);
        ReflectionTestUtils.setField(service, "mailService", mail);
        SignRequest request = new SignRequest();
        request.setStatus(SignRequestStatus.completed);
        User sender = new User();
        FsFile file = new FsFile(new ByteArrayInputStream(new byte[]{1, 2}), "signed.pdf", "application/pdf");
        doReturn(request).when(service).getById(42L);
        doReturn(true).when(service).canDownloadDocument(request);
        doReturn(file).when(service).getLastSignedFsFile(request);
        when(users.getByEppn("actual")).thenReturn(sender);
        when(mail.transmitSignedFile(request, file, "recipient@example.org", sender, "Test comment")).thenReturn(false);
        assertThat(service.transmitSignedDocument(42L, "recipient@example.org", "actual", "Test comment")).isFalse();
        verify(mail).transmitSignedFile(request, file, "recipient@example.org", sender, "Test comment");
    }
    @Test
    void disabledEmailTransmissionRejectsDirectServiceCalls() throws Exception {
        SignRequestService service = mock(SignRequestService.class, CALLS_REAL_METHODS);
        org.esupportail.esupsignature.config.GlobalProperties properties = new org.esupportail.esupsignature.config.GlobalProperties();
        properties.setEnableSendByEmail(false);
        ReflectionTestUtils.setField(service, "globalProperties", properties);
        StaticMessageSource messages = new StaticMessageSource();
        messages.addMessage("signRequest.transmit.unavailable", org.springframework.context.i18n.LocaleContextHolder.getLocale(), "Unavailable");
        ReflectionTestUtils.setField(service, "messageSource", messages);
        SignRequest request = new SignRequest();
        request.setStatus(SignRequestStatus.completed);
        doReturn(request).when(service).getById(42L);
        assertThatThrownBy(() -> service.transmitSignedDocument(42L, "recipient@example.org", "actual", "Test comment"))
                .isInstanceOf(AccessDeniedException.class);
        verify(service, never()).getLastSignedFsFile(any());
        verify(service, never()).canDownloadDocument(any());
    }

}
