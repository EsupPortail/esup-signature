package org.esupportail.esupsignature.service;

import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.ParameterizedTest;
import org.esupportail.esupsignature.web.SecurityControllerAdvice;
import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.entity.*;
import org.esupportail.esupsignature.entity.enums.ShareType;
import org.esupportail.esupsignature.repository.*;
import org.esupportail.esupsignature.service.security.PreAuthorizeService;
import org.esupportail.esupsignature.web.controller.user.UserShareController;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import java.util.Date;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Regression tests for delegation authorization, dates and notifications. */
class UserShareAuditTest {
    private final GlobalProperties globalProperties = mock(GlobalProperties.class);
    private final UserShareRepository userShareRepository = mock(UserShareRepository.class);
    private final UserService userService = mock(UserService.class);
    private final FormRepository formRepository = mock(FormRepository.class);
    private final DataRepository dataRepository = mock(DataRepository.class);
    private final UserShareService userShareService;
    private final User owner = new User();
    private final User delegate = new User();
    private final UserShare userShare = new UserShare();

    UserShareAuditTest() {
        owner.setId(101L);
        owner.setEppn("owner@example.org");
        delegate.setId(102L);
        delegate.setEppn("delegate@example.org");
        userShare.setId(201L);
        userShare.setUser(owner);
        userShare.getToUsers().add(delegate);
        when(globalProperties.getShareMode()).thenReturn(3);
        when(userShareRepository.findById(201L)).thenReturn(Optional.of(userShare));
        when(userService.getByEppn(owner.getEppn())).thenReturn(owner);
        when(userService.getByEppn(delegate.getEppn())).thenReturn(delegate);
        when(userShareRepository.findByUserEppnAndToUsersEppnInAndShareTypesContains(
                anyString(), anyList(), any())).thenReturn(List.of(userShare));
        org.springframework.context.support.ResourceBundleMessageSource messageSource = new org.springframework.context.support.ResourceBundleMessageSource();
        messageSource.setBasename("i18n/messages");
        messageSource.setDefaultEncoding("UTF-8");
        userShareService = new UserShareService(globalProperties, userShareRepository, formRepository,
                dataRepository, userService, messageSource, mock(WorkflowRepository.class));
    }

    @ParameterizedTest
    @EnumSource(ShareType.class)
    void activeDelegationRemainsAvailableForItsExistingPermissions(ShareType shareType) {
        userShare.getShareTypes().add(shareType);
        MockHttpSession httpSession = delegationSession();
        SecurityControllerAdvice securityControllerAdvice =
                new SecurityControllerAdvice(userService, userShareService);
        assertThat(securityControllerAdvice.getUserEppn(httpSession)).isEqualTo(owner.getEppn());
        assertThat(securityControllerAdvice.getAuthUserEppn(httpSession)).isEqualTo(delegate.getEppn());
        assertThat(httpSession.getAttribute("userShareId")).isEqualTo(201L);
    }

    @ParameterizedTest
    @ValueSource(strings = {"deleted", "expired", "future", "wrongRecipient", "wrongOwner", "missingId"})
    void staleDelegationIsClearedOnTheNextRequest(String state) {
        MockHttpSession httpSession = delegationSession();
        SecurityControllerAdvice securityControllerAdvice =
                new SecurityControllerAdvice(userService, userShareService);
        assertThat(securityControllerAdvice.getUserEppn(httpSession)).isEqualTo(owner.getEppn());
        if ("deleted".equals(state)) {
            when(userShareRepository.findById(201L)).thenReturn(Optional.empty());
        } else if ("expired".equals(state)) {
            userShare.setEndDate(new Date(0));
        } else if ("future".equals(state)) {
            userShare.setBeginDate(new Date(Long.MAX_VALUE));
        } else if ("wrongRecipient".equals(state)) {
            userShare.getToUsers().clear();
        } else if ("wrongOwner".equals(state)) {
            userShare.setUser(delegate);
        } else if ("missingId".equals(state)) {
            httpSession.removeAttribute("userShareId");
        }
        assertThat(securityControllerAdvice.getUserEppn(httpSession)).isEqualTo(delegate.getEppn());
        assertThat(httpSession.getAttribute("suEppn")).isNull();
        assertThat(httpSession.getAttribute("userShareId")).isNull();
        assertThat(securityControllerAdvice.getAuthUserEppn(httpSession)).isEqualTo(delegate.getEppn());
    }

    private MockHttpSession delegationSession() {
        MockHttpSession httpSession = new MockHttpSession();
        httpSession.setAttribute("userEppn", delegate.getEppn());
        httpSession.setAttribute("authUserEppn", delegate.getEppn());
        httpSession.setAttribute("suEppn", owner.getEppn());
        httpSession.setAttribute("userShareId", 201L);
        return httpSession;
    }

    @Test
    void foreignOwnerCannotMutateOptions() {
        userShare.setSignWithOwnSign(true);
        assertThatThrownBy(() -> userShareService.updateUserShare(delegate.getEppn(), new String[0], new String[0],
                "", "", 201L, false, true, false)).isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
        assertThat(userShare.getSignWithOwnSign()).isTrue();
        assertThat(userShare.getForceTransmitEmails()).isFalse();
        assertThat(userShare.getToUsers()).containsExactly(delegate);
    }

    @Test
    void globalCreateShareAllowsForm() {
        userShare.setAllSignRequests(true);
        assertThat(userShareService.checkFormShare(owner.getEppn(),
                delegate.getEppn(), ShareType.create, new Form())).isTrue();
    }

    @Test
    void globalCreateShareAllowsWorkflow() {
        userShare.setAllSignRequests(true);
        assertThat(userShareService.checkWorkflowShare(owner.getEppn(),
                delegate.getEppn(), ShareType.create, new Workflow())).isTrue();
    }

    @Test
    void clearingBothDatesRemovesLimits() {
        userShare.setBeginDate(new Date(1000));
        userShare.setEndDate(new Date(2000));
        userShareService.updateUserShare(owner.getEppn(), new String[0], new String[0],
                "", "", 201L, true, false, false);
        assertThat(userShare.getBeginDate()).isNull();
        assertThat(userShare.getEndDate()).isNull();
    }

    @Test
    void creationWithOnlyEndDateKeepsEndLimit() throws Exception {
        userShareService.addUserShare(owner, true, false, new Long[0], new Long[0],
                new String[]{"sign"}, new String[0], "", "2030-01-01T10:00", false);
        org.mockito.ArgumentCaptor<UserShare> argumentCaptor = org.mockito.ArgumentCaptor.forClass(UserShare.class);
        verify(userShareRepository).save(argumentCaptor.capture());
        assertThat(argumentCaptor.getValue().getBeginDate()).isNull();
        assertThat(argumentCaptor.getValue().getEndDate()).isNotNull();
    }

    @Test
    void creationRejectsReversedDatesBeforeSaving() {
        assertThatThrownBy(() -> userShareService.addUserShare(owner, true, false, new Long[0], new Long[0],
                new String[]{"sign"}, new String[0], "2030-01-02T10:00", "2030-01-01T10:00", false))
                .isInstanceOf(org.esupportail.esupsignature.exception.EsupSignatureUserException.class);
        verify(userShareRepository, never()).save(any());
    }

    @Test
    void startIsInclusiveAndEndExclusive() {
        userShare.setBeginDate(new Date(1000));
        userShare.setEndDate(new Date(2000));
        assertThat(userShareService.checkUserShareDate(userShare, new Date(1000))).isTrue();
        assertThat(userShareService.checkUserShareDate(userShare, new Date(1500))).isTrue();
        assertThat(userShareService.checkUserShareDate(userShare, new Date(2000))).isFalse();
    }

    @Test
    void expiredShareDoesNotEnableTypeIndicator() {
        userShare.setEndDate(new Date(0));
        assertThat(userShareService.checkUserShareDate(userShare)).isFalse();
        assertThat(userShareService.isOneShareByType(owner.getEppn(), delegate.getEppn(), ShareType.sign)).isFalse();
    }

    @Test
    void signChecksRespectDatesAndScope() {
        userShare.setEndDate(new Date(0));
        assertThat(userShareService.checkFormShare(owner.getEppn(), delegate.getEppn(), ShareType.sign, new Form())).isFalse();
        assertThat(userShareService.checkWorkflowShare(owner.getEppn(), delegate.getEppn(), ShareType.sign, new Workflow())).isFalse();
    }

    @Test
    void activeShareDoesNotCoverOlderSignBook() {
        SignBook signBook = new SignBook();
        signBook.setLiveWorkflow(new LiveWorkflow());
        signBook.setCreateDate(new Date(0));
        userShare.setBeginDate(new Date(1000));
        when(userShareRepository.findByUserEppnAndToUsersEppnInAndAllSignRequestsIsTrueAndShareTypesContains(
                anyString(), anyList(), any())).thenReturn(new java.util.ArrayList<>(List.of(userShare)));
        assertThat(userShareService.checkUserShareDate(userShare)).isTrue();
        assertThat(userShareService.checkShareForSignRequest(owner.getEppn(), delegate.getEppn(), signBook, ShareType.sign)).isFalse();
    }

    @Test
    void accountChangeRejectsUnrelatedShareId() {
        UserShareController userShareController = new UserShareController(
                userShareService, userService, mock(FormService.class), mock(WorkflowService.class));
        when(userShareRepository.findByUserEppnAndToUsersEppnIn(anyString(), anyList())).thenReturn(List.of(userShare));
        MockHttpSession httpSession = new MockHttpSession();
        userShareController.change(delegate.getEppn(), owner.getEppn(), 999L,
                new RedirectAttributesModelMap(), httpSession, new MockHttpServletRequest());
        assertThat(httpSession.getAttribute("suEppn")).isNull();
        assertThat(httpSession.getAttribute("userShareId")).isNull();
        verify(userShareRepository).findById(999L);
    }

    @Test
    void automaticShareLookupAcceptsGlobalShare() {
        SignBookService signBookService = mock(SignBookService.class);
        PreAuthorizeService preAuthorizeService = new PreAuthorizeService(userService, signBookService,
                mock(DataService.class), mock(SignRequestService.class), mock(DocumentService.class),
                mock(CommentService.class), mock(WorkflowService.class), mock(FormService.class),
                mock(ReportService.class), userShareService);
        when(userShareRepository.findByToUsersEppnInAndShareTypesContains(anyList(), eq(ShareType.sign)))
                .thenReturn(List.of(userShare));
        SignBook signBook = new SignBook();
        signBook.setLiveWorkflow(new LiveWorkflow());
        SignRequest signRequest = new SignRequest();
        signRequest.setParentSignBook(signBook);
        when(signBookService.checkUserSignRights(signRequest, owner.getEppn(), delegate.getEppn())).thenReturn(true);
        assertThat(preAuthorizeService.checkShareForSignRequest(signRequest, delegate.getEppn())).isSameAs(owner);
    }
    @Test
    void expiredWorkflowShareDoesNotSelectEmailRecipient() throws Exception {
        Workflow workflow = new Workflow();
        workflow.setId(301L);
        userShare.setWorkflow(workflow);
        assertExpiredMailSelection(workflow, null, false);
    }

    @Test
    void expiredFormShareDoesNotSelectEmailRecipient() throws Exception {
        Form form = new Form();
        form.setId(401L);
        userShare.setForm(form);
        Data data = new Data();
        data.setForm(form);
        assertExpiredMailSelection(null, data, false);
    }

    @Test
    void expiredGlobalShareDoesNotSelectEmailRecipient() throws Exception {
        userShare.setAllSignRequests(true);
        userShare.setForceTransmitEmails(true);
        assertExpiredMailSelection(null, null, false);
    }

    private void assertExpiredMailSelection(Workflow workflow, Data data, boolean selected) throws Exception {
        assertMailSelection(workflow, data, selected, new Date(0));
    }

    private void assertMailSelection(Workflow workflow, Data data, boolean selected, Date endDate) throws Exception {
        userShare.setEndDate(endDate);
        userShare.getShareTypes().add(ShareType.sign);
        User toUser = spy(delegate);
        toUser.setEmail("delegate@example.org");
        userShare.getToUsers().clear();
        userShare.getToUsers().add(toUser);
        when(userShareRepository.findByUserEppn(owner.getEppn())).thenReturn(List.of(userShare));
        SignBook signBook = new SignBook();
        LiveWorkflow liveWorkflow = new LiveWorkflow();
        liveWorkflow.setWorkflow(workflow);
        signBook.setLiveWorkflow(liveWorkflow);
        org.esupportail.esupsignature.service.mail.MailService mailService =
                new org.esupportail.esupsignature.service.mail.MailService(globalProperties, null, null,
                        null, userService, null, userShareService, null, null);
        mailService.sendSignRequestAlertsShare(signBook, owner, data);
        if (selected) {
            verify(toUser, atLeastOnce()).getEmail();
        } else {
            verify(toUser, never()).getEmail();
        }
    }

    @Test
    void earlierSignBooksRequireExplicitChoiceAndStillRequireActiveDates() {
        SignBook signBook = signBookWithGlobalShare();
        userShare.setBeginDate(new Date(1000));
        assertThat(userShareService.checkShareForSignRequest(owner.getEppn(), delegate.getEppn(), signBook, ShareType.sign)).isFalse();
        userShare.setIncludePreviousSignBooks(true);
        assertThat(userShareService.checkShareForSignRequest(owner.getEppn(), delegate.getEppn(), signBook, ShareType.sign)).isTrue();
        userShare.setEndDate(new Date(2000));
        assertThat(userShareService.checkShareForSignRequest(owner.getEppn(), delegate.getEppn(), signBook, ShareType.sign)).isFalse();
        userShare.setEndDate(null);
        userShare.setBeginDate(new Date(System.currentTimeMillis() + 3600000));
        assertThat(userShareService.checkShareForSignRequest(owner.getEppn(), delegate.getEppn(), signBook, ShareType.sign)).isFalse();
    }

    @Test
    void signingUsesApplicableShareRatherThanUnrelatedSessionId() {
        SignBook signBook = signBookWithGlobalShare();
        assertThat(userShareService.getSigningShare(owner.getEppn(), delegate.getEppn(), signBook, 999L)).isSameAs(userShare);
        verify(userShareRepository, never()).findById(999L);
    }

    @Test
    void signingWithoutSessionShareResolvesApplicableShare() {
        SignBook signBook = signBookWithGlobalShare();
        assertThat(userShareService.getSigningShare(owner.getEppn(), delegate.getEppn(), signBook, null)).isSameAs(userShare);
    }

    @Test
    void expiredOrRevokedDelegationCannotDetermineSigner() {
        SignBook signBook = signBookWithGlobalShare();
        userShare.setEndDate(new Date(0));
        assertThatThrownBy(() -> userShareService.getSigningShare(owner.getEppn(), delegate.getEppn(), signBook, 201L))
                .isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
        when(userShareRepository.findByUserEppnAndToUsersEppnInAndAllSignRequestsIsTrueAndShareTypesContains(
                anyString(), anyList(), any())).thenReturn(List.of());
        assertThatThrownBy(() -> userShareService.getSigningShare(owner.getEppn(), delegate.getEppn(), signBook, 201L))
                .isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
    }

    @Test
    void conflictingApplicableSharesRequireAnApplicableExplicitId() {
        SignBook signBook = signBookWithGlobalShare();
        UserShare otherShare = new UserShare();
        otherShare.setId(202L);
        otherShare.setSignWithOwnSign(false);
        when(userShareRepository.findByUserEppnAndToUsersEppnInAndAllSignRequestsIsTrueAndShareTypesContains(
                anyString(), anyList(), any())).thenReturn(List.of(userShare, otherShare));
        assertThatThrownBy(() -> userShareService.getSigningShare(owner.getEppn(), delegate.getEppn(), signBook, null))
                .isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
        assertThat(userShareService.getSigningShare(owner.getEppn(), delegate.getEppn(), signBook, 201L)).isSameAs(userShare);
        assertThat(userShareService.getSigningShare(owner.getEppn(), delegate.getEppn(), signBook, 202L)).isSameAs(otherShare);
    }

    @Test
    void accountChangeAcceptsOnlyActiveShareForCorrectOwnerAndBeneficiary() {
        assertThat(userShareService.isActiveShare(201L, owner.getEppn(), delegate.getEppn())).isTrue();
        assertThat(userShareService.isActiveShare(201L, delegate.getEppn(), delegate.getEppn())).isFalse();
        assertThat(userShareService.isActiveShare(201L, owner.getEppn(), "other@example.org")).isFalse();
        userShare.setEndDate(new Date(0));
        assertThat(userShareService.isActiveShare(201L, owner.getEppn(), delegate.getEppn())).isFalse();
    }

    @Test
    void wrongScopeDoesNotThrowOrGrantCreation() {
        userShare.setForm(new Form());
        assertThat(userShareService.checkWorkflowShare(owner.getEppn(), delegate.getEppn(), ShareType.create, new Workflow())).isFalse();
        userShare.setForm(null);
        userShare.setWorkflow(new Workflow());
        assertThat(userShareService.checkFormShare(owner.getEppn(), delegate.getEppn(), ShareType.create, new Form())).isFalse();
    }

    @Test
    void invalidDatesAreRejectedBeforeAnyOptionChanges() {
        assertThatThrownBy(() -> userShareService.updateUserShare(owner.getEppn(), new String[0], new String[0],
                "2030-02-30T10:00", "", 201L, false, true, true))
                .isInstanceOf(org.esupportail.esupsignature.exception.EsupSignatureUserException.class);
        assertThat(userShare.getSignWithOwnSign()).isTrue();
        assertThat(userShare.getForceTransmitEmails()).isFalse();
        assertThat(userShare.getIncludePreviousSignBooks()).isFalse();
        assertThat(userShare.getToUsers()).containsExactly(delegate);
    }

    @Test
    void previousSignBooksChoiceIsSavedAndDisplayed() throws Exception {
        userShareService.addUserShare(owner, true, false, new Long[0], new Long[0],
                new String[]{"sign"}, new String[0], "", "", true);
        org.mockito.ArgumentCaptor<UserShare> argumentCaptor = org.mockito.ArgumentCaptor.forClass(UserShare.class);
        verify(userShareRepository).save(argumentCaptor.capture());
        assertThat(argumentCaptor.getValue().getIncludePreviousSignBooks()).isTrue();
        userShareService.updateUserShare(owner.getEppn(), new String[0], new String[0], "", "", 201L, true, false, true);
        when(userShareRepository.findViewByIdAndUserEppn(201L, owner.getEppn())).thenReturn(Optional.of(userShare));
        assertThat(userShareService.getUserShareViewByIdAndUser(201L, owner.getEppn()).orElseThrow().getIncludePreviousSignBooks()).isTrue();
    }

    @Test
    void activeWorkflowShareStillSelectsEmailRecipient() throws Exception {
        Workflow workflow = new Workflow();
        workflow.setId(301L);
        userShare.setWorkflow(workflow);
        assertMailSelection(workflow, null, true, null);
    }

    @Test
    void futureWorkflowShareDoesNotSelectEmailRecipient() throws Exception {
        Workflow workflow = new Workflow();
        workflow.setId(301L);
        userShare.setWorkflow(workflow);
        userShare.setBeginDate(new Date(System.currentTimeMillis() + 3600000));
        assertMailSelection(workflow, null, false, null);
    }

    private SignBook signBookWithGlobalShare() {
        SignBook signBook = new SignBook();
        signBook.setCreateDate(new Date(0));
        signBook.setLiveWorkflow(new LiveWorkflow());
        userShare.setAllSignRequests(true);
        when(userShareRepository.findByUserEppnAndToUsersEppnInAndAllSignRequestsIsTrueAndShareTypesContains(
                anyString(), anyList(), any())).thenReturn(List.of(userShare));
        return signBook;
    }

    @Test
    void signingEntryPointRejectsExpiredDelegationBeforeProcessingDocuments() {
        SignBook signBook = signBookWithGlobalShare();
        userShare.setEndDate(new Date(0));
        SignRequest signRequest = new SignRequest();
        signRequest.setId(501L);
        signRequest.setParentSignBook(signBook);
        signRequest.setAuditTrail(new AuditTrail());
        SignRequestService signRequestService = mock(SignRequestService.class, org.mockito.Answers.CALLS_REAL_METHODS);
        ReflectionTestUtils.setField(signRequestService, "signRequestParamsService", mock(SignRequestParamsService.class));
        ReflectionTestUtils.setField(signRequestService, "userService", userService);
        ReflectionTestUtils.setField(signRequestService, "userShareService", userShareService);
        assertThatThrownBy(() -> signRequestService.sign(signRequest, null, "imageStamp", null, null, null,
                owner.getEppn(), delegate.getEppn(), null, null, false))
                .isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
        verify(signRequestService, never()).getToSignDocuments(anyLong());
    }

}
