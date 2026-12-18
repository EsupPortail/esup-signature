package org.esupportail.esupsignature.service;

import org.esupportail.esupsignature.entity.LiveWorkflow;
import org.esupportail.esupsignature.entity.SignBook;
import org.esupportail.esupsignature.entity.SignRequest;
import org.esupportail.esupsignature.entity.User;
import org.esupportail.esupsignature.entity.Workflow;
import org.esupportail.esupsignature.entity.enums.SignRequestStatus;
import org.esupportail.esupsignature.entity.enums.UserType;
import org.esupportail.esupsignature.repository.SignRequestRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.mock.web.MockMultipartFile;
import org.mockito.InOrder;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class ExternalAttachmentPermissionTest {
    private final SignRequestService service = mock(SignRequestService.class, CALLS_REAL_METHODS);
    private final UserService userService = mock(UserService.class);
    private final SignRequestRepository signRequestRepository = mock(SignRequestRepository.class);
    private final DocumentService documentService = mock(DocumentService.class);
    private final Workflow workflow = new Workflow();
    private final SignRequest signRequest = new SignRequest();
    private final User user = new User();

    @BeforeEach
    void setUp() {
        user.setUserType(UserType.external);
        when(userService.getByEppn("recipient")).thenReturn(user);
        workflow.setExternalCanEdit(true);
        workflow.setExternalCanEditAttachments(false);
        LiveWorkflow liveWorkflow = new LiveWorkflow();
        liveWorkflow.setWorkflow(workflow);
        SignBook signBook = new SignBook();
        signBook.setLiveWorkflow(liveWorkflow);
        signRequest.setId(42L);
        signRequest.setParentSignBook(signBook);
        signRequest.setStatus(SignRequestStatus.pending);
        doReturn(signRequest).when(service).getById(42L);
        doReturn(true).when(service).isEditable(42L, "recipient");
        when(signRequestRepository.findByIdForUpdate(42L)).thenReturn(Optional.of(signRequest));
        ReflectionTestUtils.setField(service, "signRequestRepository", signRequestRepository);
        ReflectionTestUtils.setField(service, "userService", userService);
        ReflectionTestUtils.setField(service, "documentService", documentService);
        ResourceBundleMessageSource messageSource = new ResourceBundleMessageSource();
        messageSource.setBasename("i18n/messages");
        messageSource.setDefaultEncoding("UTF-8");
        ReflectionTestUtils.setField(service, "messageSource", messageSource);
    }

    @Test
    void fileOnlyAdditionLocksRequestBeforeReadingOrderedAttachments() throws Exception {
        MockMultipartFile file = new MockMultipartFile("multipartFiles", "test.pdf", "application/pdf", new byte[]{1});
        assertThat(service.addAttachement(new MockMultipartFile[]{file}, null, 42L, "recipient")).isFalse();
        InOrder inOrder = inOrder(signRequestRepository, service);
        inOrder.verify(signRequestRepository).findByIdForUpdate(42L);
        inOrder.verify(service).getById(42L);
        verifyNoInteractions(documentService);
    }

    @Test
    void generalEditingPermissionDoesNotOverrideDisabledAttachmentPermission() throws Exception {
        assertThat(service.canAddAttachment(42L, "recipient")).isFalse();
        assertThat(service.addAttachement(null, "https://example.org", 42L, "recipient")).isFalse();
        assertThat(signRequest.getLinks()).isEmpty();
        verifyNoInteractions(documentService);
    }

    @Test
    void forbidsDeletingAttachmentsAndLinksBeforeMutation() {
        signRequest.getLinks().add("https://example.org");
        assertThatThrownBy(() -> service.removeAttachement(42L, 7L, "recipient"))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.removeLink(42L, 0, "recipient", "recipient"))
                .isInstanceOf(AccessDeniedException.class);
        assertThat(signRequest.getLinks()).containsExactly("https://example.org");
        verify(signRequestRepository, times(2)).findByIdForUpdate(42L);
        verifyNoInteractions(documentService);
    }

    @Test
    void attachmentPermissionIsIndependentOfAnnotationPermission() {
        workflow.setExternalCanEdit(false);
        workflow.setExternalCanEditAttachments(true);
        doReturn(false).when(service).isEditable(42L, "recipient");
        doReturn(true).when(service).isUserInRecipients(signRequest, "recipient");
        assertThat(service.canAddAttachment(42L, "recipient")).isTrue();
    }

    @Test
    void enabledAttachmentPermissionAndInternalUsersRetainAccess() {
        workflow.setExternalCanEditAttachments(true);
        assertThat(service.canAddAttachment(42L, "recipient")).isTrue();
        workflow.setExternalCanEditAttachments(false);
        user.setUserType(UserType.ldap);
        assertThat(service.canAddAttachment(42L, "recipient")).isTrue();
    }
}
