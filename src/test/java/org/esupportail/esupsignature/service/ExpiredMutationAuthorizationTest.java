package org.esupportail.esupsignature.service;

import org.esupportail.esupsignature.service.security.PreAuthorizeService;
import org.esupportail.esupsignature.entity.SignBook;
import org.esupportail.esupsignature.entity.Log;
import org.esupportail.esupsignature.entity.SignRequest;
import org.esupportail.esupsignature.entity.enums.SignRequestStatus;
import org.esupportail.esupsignature.repository.SignBookRepository;
import org.esupportail.esupsignature.repository.SignRequestRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Date;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Answers.CALLS_REAL_METHODS;
import static org.mockito.Mockito.*;

class ExpiredMutationAuthorizationTest {
    private final SignRequestService requests = mock(SignRequestService.class, CALLS_REAL_METHODS);
    private final SignBookService books = mock(SignBookService.class, CALLS_REAL_METHODS);
    private final SignBookRepository bookRepository = mock(SignBookRepository.class);
    private final SignRequestRepository requestRepository = mock(SignRequestRepository.class);
    private final SignRequestParamsService params = mock(SignRequestParamsService.class);
    private final UserService users = mock(UserService.class);
    private final LogService logs = mock(LogService.class);
    private final SignBook book = new SignBook();
    private final SignRequest request = new SignRequest();

    ExpiredMutationAuthorizationTest() {
        book.setId(7L);
        book.setStatus(SignRequestStatus.pending);
        book.setDeleted(false);
        request.setId(42L);
        request.setStatus(SignRequestStatus.pending);
        request.setDeleted(false);
        request.setParentSignBook(book);
        book.getSignRequests().add(request);
        when(bookRepository.findBySignRequestIdForUpdate(42L)).thenReturn(Optional.of(book));
        when(bookRepository.findByIdForUpdate(7L)).thenReturn(Optional.of(book));
        when(requestRepository.findByIdForUpdate(42L)).thenReturn(Optional.of(request));
        doReturn(request).when(requests).getById(42L);
        doReturn(book).when(books).getById(7L);
        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("i18n/messages");
        messages.setDefaultEncoding("UTF-8");
        ReflectionTestUtils.setField(requests, "messageSource", messages);
        ReflectionTestUtils.setField(requests, "signBookRepository", bookRepository);
        ReflectionTestUtils.setField(requests, "signRequestRepository", requestRepository);
        ReflectionTestUtils.setField(requests, "signRequestParamsService", params);
        ReflectionTestUtils.setField(requests, "userService", users);
        ReflectionTestUtils.setField(requests, "logService", logs);
        ReflectionTestUtils.setField(books, "messageSource", messages);
        ReflectionTestUtils.setField(books, "signBookRepository", bookRepository);
        ReflectionTestUtils.setField(books, "signRequestService", requests);
        ReflectionTestUtils.setField(books, "userService", users);
        ReflectionTestUtils.setField(books, "signRightsService", new SignRightsService(mock(UserShareService.class)));
    }

    @Test
    void onlyTheMostRecentLinkUploaderCanDeleteIt() {
        String link = "https://example.test/document";
        request.getLinks().add(link);
        Log firstAddition = linkAddition(1L, link, "first-uploader");
        Log secondAddition = linkAddition(3L, link, "current-uploader");

        assertThatThrownBy(() -> requests.removeLink(42L, 0, "reader", "reader"))
                .isInstanceOf(AccessDeniedException.class);
        when(logs.getBySignRequest(42L)).thenReturn(List.of(secondAddition, firstAddition));
        assertThatThrownBy(() -> requests.removeLink(42L, 0, "first-uploader", "first-uploader"))
                .isInstanceOf(AccessDeniedException.class);
        assertThat(request.getLinks()).containsExactly(link);

        requests.removeLink(42L, 0, "current-uploader", "current-uploader");
        assertThat(request.getLinks()).isEmpty();
    }

    private Log linkAddition(Long id, String link, String uploader) {
        Log log = new Log();
        log.setId(id);
        log.setAction("signRequest : Ajout d'un lien");
        log.setReturnCode("SUCCESS");
        log.setComment(link);
        log.setEppn(uploader);
        return log;
    }

    @ParameterizedTest
    @EnumSource(value = SignRequestStatus.class, names = {"expired", "refused", "completed", "signed", "exported"})
    void terminalRequestsCannotAddSpotsEvenThroughDirectServiceCall(SignRequestStatus status) {
        request.setStatus(status);
        assertSpotRejected();
    }

    @ParameterizedTest
    @EnumSource(value = SignRequestStatus.class, names = {"expired", "refused", "completed", "exported"})
    void terminalParentCannotAddSpotsToPendingChild(SignRequestStatus status) {
        book.setStatus(status);
        assertSpotRejected();
    }

    @Test
    void deadlineBlocksSpotsBeforeSchedulerRuns() {
        book.setExpireDate(new Date(0));
        assertSpotRejected();
    }

    @ParameterizedTest
    @EnumSource(value = SignRequestStatus.class, names = {"draft", "pending"})
    void activeRequestsKeepSpotPermission(SignRequestStatus status) {
        request.setStatus(status);
        book.setStatus(status);
        book.setExpireDate(new Date(System.currentTimeMillis() + 60000));
        assertThat(requests.canManageSpots(request)).isTrue();
        request.setDeleted(true);
        assertThat(requests.canManageSpots(request)).isFalse();
    }

    @ParameterizedTest
    @EnumSource(value = SignRequestStatus.class, names = {"pending", "expired"})
    void expiredStatusOrElapsedDeadlineBlocksMutationsAndSignatures(SignRequestStatus status) {
        book.setStatus(status);
        book.setExpireDate(new Date(0));
        assertThat(books.checkUserSignRights(request, "owner", "owner")).isFalse();
        assertThat(books.checkUserUpdateRights(7L, "admin")).isFalse();
        assertThat(requests.isEditable(42L, "admin")).isFalse();
        assertThatThrownBy(() -> requests.saveDraftSignRequestParams(42L, List.of(), "owner")).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> requests.removeLink(42L, 0, "owner", "owner")).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> requests.removeAttachement(42L, 1L, "owner")).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> requests.addComment(42L, "text", 1, 0, 0, 10, 10, "on", null, "owner", "owner", false)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> books.updateSignBook(7L, "title", "description", List.of())).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> books.removeStep(7L, 1, "owner")).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> books.addDocumentsToSignBook(7L, null, "owner", null, false, false)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> books.resetAutoSignStatus(7L, 1L, "owner")).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> books.addWorkflowToSignBook(book, "owner", 1L)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> books.nextStepAndPending(7L, null, "owner", "owner")).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> books.startLiveWorkflow(7L, "owner", "owner", true)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> books.initSign(42L, null, null, null, null, null, null, null, "owner", "owner", false)).isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(params, users);
        assertThat(request.getStatus()).isEqualTo(SignRequestStatus.pending);
        assertThat(book.getStatus()).isEqualTo(status);
    }

    @Test
    void completedDocumentDoesNotBecomeExpiredFromOldDeadline() {
        book.setStatus(SignRequestStatus.completed);
        book.setExpireDate(new Date(0));
        assertThat(book.hasExpired()).isFalse();
    }

    @Test
    void spotAuthorizationRequiresActiveRequestAndAuthenticatedManager() {
        PreAuthorizeService authorization = mock(PreAuthorizeService.class, CALLS_REAL_METHODS);
        ReflectionTestUtils.setField(authorization, "signRequestService", requests);
        ReflectionTestUtils.setField(authorization, "signBookService", books);
        doReturn(true).when(books).checkUserManageRights(7L, "manager");
        doReturn(false).when(books).checkUserManageRights(7L, "other");
        assertThat(authorization.signRequestSpotUpdate(42L, "manager")).isTrue();
        assertThat(authorization.signRequestSpotUpdate(42L, "other")).isFalse();
        assertThat(authorization.signRequestSpotUpdate(42L, null)).isFalse();
        book.setStatus(SignRequestStatus.expired);
        assertThat(authorization.signRequestSpotUpdate(42L, "manager")).isFalse();
        book.setStatus(SignRequestStatus.pending);
        book.setExpireDate(new Date(0));
        assertThat(authorization.signRequestSpotUpdate(42L, "manager")).isFalse();
    }

    private void assertSpotRejected() {
        assertThatThrownBy(() -> requests.addSpot(42L, 1, 0, 0, 10, 10, 1, null)).isInstanceOf(AccessDeniedException.class);
        verify(bookRepository).findBySignRequestIdForUpdate(42L);
        verifyNoInteractions(params);
    }
}
