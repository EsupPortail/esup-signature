package org.esupportail.esupsignature.security;

import org.esupportail.esupsignature.ExpectedErrorLogsExtension;
import org.junit.jupiter.api.extension.RegisterExtension;

import org.esupportail.esupsignature.entity.User;
import org.esupportail.esupsignature.service.UserService;
import org.esupportail.esupsignature.service.security.su.SuAuthenticationFailureHandler;
import org.esupportail.esupsignature.service.security.su.SuAuthenticationSuccessHandler;
import org.esupportail.esupsignature.service.security.su.SwitchUserDetailsService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.switchuser.SwitchUserFilter;
import org.springframework.security.web.authentication.switchuser.SwitchUserGrantedAuthority;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class SwitchUserAuthenticationTest {

    @RegisterExtension
    final ExpectedErrorLogsExtension expectedLogs = new ExpectedErrorLogsExtension(SuAuthenticationFailureHandler.class);

    private final UserService userService = mock(UserService.class);

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void missingAccountPreservesAdministratorAndAllowsAnotherSwitch() throws Exception {
        Authentication administrator = administrator();
        MockHttpSession session = new MockHttpSession();
        saveAuthentication(session, administrator);
        session.setAttribute("userEppn", "admin@univ.fr");
        session.setAttribute("authUserEppn", "admin@univ.fr");
        when(userService.buildEppn("missing")).thenReturn("missing@univ.fr");
        SwitchUserFilter filter = filter();

        MockHttpServletResponse response = switchUser(filter, session, "missing");

        assertThat(response.getRedirectedUrl()).isEqualTo("/admin/su");
        assertThat(session.getAttribute("suErrorMsg"))
                .isEqualTo(SwitchUserDetailsService.USER_NEVER_LOGGED_IN_MESSAGE);
        assertThat(savedAuthentication(session)).isSameAs(administrator);
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isSameAs(administrator);
        assertThat(session.getAttribute("userEppn")).isEqualTo("admin@univ.fr");
        assertThat(session.getAttribute("authUserEppn")).isEqualTo("admin@univ.fr");

        User target = new User();
        target.setEppn("target@univ.fr");
        when(userService.buildEppn("target")).thenReturn(target.getEppn());
        when(userService.buildEppn(target.getEppn())).thenReturn(target.getEppn());
        when(userService.getByEppn(target.getEppn())).thenReturn(target);
        when(userService.getRoles(target.getEppn())).thenReturn(Set.of("ROLE_USER"));

        response = switchUser(filter, session, "target");

        assertThat(response.getRedirectedUrl()).isEqualTo("/");
        assertThat(savedAuthentication(session).getName()).isEqualTo(target.getEppn());
        assertThat(session.getAttribute("suErrorMsg")).isNull();
    }

    @Test
    void accountDisappearingDuringSwitchRestoresAdministratorInSession() throws Exception {
        Authentication administrator = administrator();
        Authentication switched = UsernamePasswordAuthenticationToken.authenticated("missing@univ.fr", "credentials",
                List.of(new SwitchUserGrantedAuthority("ROLE_PREVIOUS_ADMINISTRATOR", administrator)));
        MockHttpSession session = new MockHttpSession();
        saveAuthentication(session, switched);
        session.setAttribute("userEppn", "missing@univ.fr");
        session.setAttribute("authUserEppn", "missing@univ.fr");
        session.setAttribute("suEppn", "delegated@univ.fr");
        when(userService.buildEppn(switched.getName())).thenReturn(switched.getName());
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setSession(session);
        MockHttpServletResponse response = new MockHttpServletResponse();

        new SuAuthenticationSuccessHandler(userService).onAuthenticationSuccess(request, response, switched);

        assertThat(response.getRedirectedUrl()).isEqualTo("/admin/su");
        assertThat(savedAuthentication(session)).isSameAs(administrator);
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isSameAs(administrator);
        assertThat(session.getAttribute("userEppn")).isNull();
        assertThat(session.getAttribute("authUserEppn")).isNull();
        assertThat(session.getAttribute("suEppn")).isNull();
    }

    @Test
    void exitRestoresAdministratorWithoutRebuildingItsEppn() throws Exception {
        Authentication administrator = administrator();
        Authentication switched = UsernamePasswordAuthenticationToken.authenticated("target@univ.fr", "credentials",
                List.of(new SwitchUserGrantedAuthority("ROLE_PREVIOUS_ADMINISTRATOR", administrator)));
        MockHttpSession session = new MockHttpSession();
        saveAuthentication(session, switched);
        session.setAttribute("suEppn", "delegated@univ.fr");
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/su-logout");
        request.setServletPath("/su-logout");
        request.setSession(session);
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter().doFilter(request, response, (servletRequest, servletResponse) -> { });

        assertThat(response.getRedirectedUrl()).isEqualTo("/");
        assertThat(savedAuthentication(session)).isSameAs(administrator);
        assertThat(session.getAttribute("suErrorMsg")).isNull();
        assertThat(session.getAttribute("suEppn")).isNull();
        verifyNoInteractions(userService);
    }

    private Authentication administrator() {
        return UsernamePasswordAuthenticationToken.authenticated("admin", "credentials",
                List.of(new SimpleGrantedAuthority("ROLE_ADMIN")));
    }

    private void saveAuthentication(MockHttpSession session, Authentication authentication) {
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        SecurityContextHolder.setContext(context);
        session.setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY, context);
    }

    private Authentication savedAuthentication(MockHttpSession session) {
        SecurityContext context = (SecurityContext) session.getAttribute(
                HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY);
        return context.getAuthentication();
    }

    private SwitchUserFilter filter() {
        SwitchUserFilter filter = new SwitchUserFilter();
        filter.setUserDetailsService(new SwitchUserDetailsService(userService));
        filter.setSwitchUserUrl("/admin/su-login");
        filter.setExitUserUrl("/su-logout");
        filter.setSuccessHandler(new SuAuthenticationSuccessHandler(userService));
        filter.setFailureHandler(new SuAuthenticationFailureHandler());
        return filter;
    }

    private MockHttpServletResponse switchUser(SwitchUserFilter filter, MockHttpSession session, String username)
            throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/admin/su-login");
        request.setServletPath("/admin/su-login");
        request.setSession(session);
        request.setParameter("username", username);
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, (servletRequest, servletResponse) -> { });
        return response;
    }
}
