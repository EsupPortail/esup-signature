package org.esupportail.esupsignature.security;

import org.esupportail.esupsignature.entity.LiveWorkflow;
import org.esupportail.esupsignature.entity.SignBook;
import org.esupportail.esupsignature.entity.SignRequest;
import org.esupportail.esupsignature.entity.User;
import org.esupportail.esupsignature.entity.Workflow;
import org.esupportail.esupsignature.entity.enums.SignLevel;
import org.esupportail.esupsignature.entity.enums.SignRequestStatus;
import org.esupportail.esupsignature.entity.enums.SignType;
import org.esupportail.esupsignature.service.SignBookService;
import org.esupportail.esupsignature.service.UserService;
import org.esupportail.esupsignature.service.WorkflowService;
import org.esupportail.esupsignature.service.security.PreAuthorizeService;
import org.esupportail.esupsignature.web.controller.user.SignBookController;
import org.esupportail.esupsignature.web.SecurityControllerAdvice;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.access.ExceptionTranslationFilter;
import org.springframework.security.web.authentication.Http403ForbiddenEntryPoint;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class SignBookStepAuthorizationTest {

    private final SignBookService books = mock(SignBookService.class, CALLS_REAL_METHODS);
    private final UserService users = mock(UserService.class);
    private final SignBook book = new SignBook();
    private AnnotationConfigApplicationContext context;
    private SignBookController controller;

    @BeforeEach
    void setUp() throws Exception {
        User creator = new User();
        creator.setEppn("creator");
        book.setCreateBy(creator);
        book.setId(7L);
        book.setStatus(SignRequestStatus.pending);
        LiveWorkflow liveWorkflow = new LiveWorkflow();
        liveWorkflow.setWorkflow(new Workflow());
        book.setLiveWorkflow(liveWorkflow);
        book.getSignRequests().add(new SignRequest());
        doReturn(book).when(books).getById(7L);
        doNothing().when(books).addLiveStep(anyLong(), any(), anyInt(), anyString());
        ReflectionTestUtils.setField(books, "userService", users);
        WorkflowService workflowService = mock(WorkflowService.class, CALLS_REAL_METHODS);
        book.getLiveWorkflow().getWorkflow().setId(3L);
        doReturn(book.getLiveWorkflow().getWorkflow()).when(workflowService).getById(3L);
        ReflectionTestUtils.setField(workflowService, "userService", users);
        PreAuthorizeService authorization = new PreAuthorizeService(users, books, null, null,
                null, null, workflowService, null, null, null);
        context = new AnnotationConfigApplicationContext();
        context.register(MethodSecurityConfiguration.class);
        context.registerBean("preAuthorizeService", PreAuthorizeService.class, () -> authorization);
        context.registerBean(SignBookController.class, () -> new SignBookController(null, null, null,
                authorization, null, books, null, null, null, null, null, null, null, null));
        context.refresh();
        controller = context.getBean(SignBookController.class);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
        context.close();
    }

    @ParameterizedTest
    @CsvSource({"draft,ROLE_USER", "pending,ROLE_USER", "draft,ROLE_ADMIN", "pending,ROLE_ADMIN"})
    void viewerCannotAddLiveStepEvenWhenAdmin(SignRequestStatus status, String role) throws Exception {
        book.setStatus(status);
        User viewer = authenticate("viewer", Set.of(role));
        book.getViewers().add(viewer);
        book.getTeam().add(viewer);

        assertThatThrownBy(() -> addStep("viewer")).isInstanceOf(AccessDeniedException.class);

        MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new SecurityControllerAdvice(users, mock(org.esupportail.esupsignature.service.UserShareService.class)))
                .addFilters(new ExceptionTranslationFilter(new Http403ForbiddenEntryPoint()))
                .build().perform(post("/user/signbooks/add-live-step/7")
                        .sessionAttr("authUserEppn", "viewer")
                        .param("authUserEppn", "creator")
                        .param("stepNumber", "-1")
                        .param("signType", SignType.values()[0].name())
                        .param("minSignLevel", "simple")
                        .param("maxSignLevel", "qualified"))
                .andExpect(status().isForbidden());

        verify(books, never()).addLiveStep(anyLong(), any(), anyInt(), anyString());
    }

    @ParameterizedTest
    @CsvSource({"creator,ROLE_USER", "manager,ROLE_USER", "creator,ROLE_ADMIN", "manager,ROLE_ADMIN"})
    void authorizedViewerCanStillAddLiveStep(String eppn, String role) throws Exception {
        User user = authenticate(eppn, Set.of(role));
        book.getViewers().add(user);
        if ("manager".equals(eppn)) {
            book.getLiveWorkflow().getWorkflow().getManagers().add(user.getEmail());
        }

        addStep(eppn);

        verify(books).addLiveStep(eq(7L), any(), eq(-1), eq(eppn));
    }

    @Test
    void bulkReportChecksEveryBookBeforeWritingTheResponse() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        doReturn(true).when(books).checkUserViewRights("viewer", "viewer", 7L);
        doReturn(false).when(books).checkUserViewRights("viewer", "viewer", 8L);
        doNothing().when(books).getMultipleSignedDocumentsWithReport(anyList(), eq(request), eq(response));

        assertThatThrownBy(() -> controller.downloadMultipleWithReport("viewer", List.of(7L, 8L), request, response))
                .isInstanceOf(AccessDeniedException.class);
        assertThat(response.getContentType()).isNull();
        verify(books, never()).getMultipleSignedDocumentsWithReport(anyList(), any(), any());

        controller.downloadMultipleWithReport("viewer", List.of(7L), request, response);
        verify(books).getMultipleSignedDocumentsWithReport(List.of(7L), request, response);
    }

    @ParameterizedTest
    @CsvSource({"creator,1", "named,1", "role,1", "creator,2", "named,2", "role,2"})
    void creatorAndSupervisorsCanRestoreIndividuallyAndInBulk(String eppn, int requestCount) {
        User user = authenticate(eppn, Set.of("ROLE_SUPERVISOR"));
        if ("named".equals(eppn)) {
            book.getLiveWorkflow().getWorkflow().getManagers().add(user.getEmail());
        }
        if ("role".equals(eppn)) {
            book.getLiveWorkflow().getWorkflow().getDashboardRoles().add("ROLE_SUPERVISOR");
        }
        if (requestCount == 2) {
            book.getSignRequests().add(new SignRequest());
        }
        doNothing().when(books).restore(7L, eppn);

        controller.restore(eppn, 7L, new MockHttpServletRequest(), new RedirectAttributesModelMap());
        controller.restoreMultiple(eppn, List.of(7L), new RedirectAttributesModelMap());

        verify(books, times(2)).restore(7L, eppn);
    }

    @Test
    void unrelatedUserCannotRestoreIndividuallyOrInBulk() {
        authenticate("viewer", Set.of("ROLE_USER"));
        book.getLiveWorkflow().getWorkflow().getDashboardRoles().add("ROLE_SUPERVISOR");

        assertThatThrownBy(() -> controller.restore("viewer", 7L, new MockHttpServletRequest(), new RedirectAttributesModelMap()))
                .isInstanceOf(AccessDeniedException.class);
        controller.restoreMultiple("viewer", List.of(7L), new RedirectAttributesModelMap());

        verify(books, never()).restore(anyLong(), anyString());
    }

    @Test
    void roleSupervisorPassesIndividualAndBulkDeletionAuthorization() {
        authenticate("supervisor", Set.of("ROLE_SUPERVISOR"));
        book.getLiveWorkflow().getWorkflow().getDashboardRoles().add("ROLE_SUPERVISOR");
        doReturn(false).when(books).delete(7L, "supervisor");

        controller.delete("supervisor", 7L, new MockHttpServletRequest(), new RedirectAttributesModelMap());
        controller.deleteMultiple("supervisor", List.of(7L), new RedirectAttributesModelMap());

        verify(books, times(2)).delete(7L, "supervisor");
    }

    private User authenticate(String eppn, Set<String> roles) {
        User user = new User();
        user.setEppn(eppn);
        user.setEmail(eppn + "@example.org");
        user.setRoles(roles);
        when(users.getByEppn(eppn)).thenReturn(user);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(eppn, null, List.of()));
        return user;
    }

    private void addStep(String eppn) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Referer", "/user/signrequests/42");
        controller.addStep(eppn, 7L, null, null, null, null, null, -1, false, false,
                SignType.visa, SignLevel.simple, SignLevel.qualified, request,
                new RedirectAttributesModelMap());
    }

    @Configuration
    @EnableMethodSecurity
    static class MethodSecurityConfiguration {
    }
}
