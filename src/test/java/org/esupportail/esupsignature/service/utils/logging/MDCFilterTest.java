package org.esupportail.esupsignature.service.utils.logging;

import jakarta.servlet.DispatcherType;
import jakarta.servlet.ServletException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.Map;

import static org.assertj.core.api.Assertions.*;

class MDCFilterTest {

    private final MDCFilter mdcFilter = new MDCFilter();

    @AfterEach
    void cleanUp() {
        MDC.clear();
        SecurityContextHolder.clearContext();
    }

    @Test
    void isolatesSuccessiveUsersAndAnonymousRequestsWithoutClearingOtherContext() throws Exception {
        MDC.put("traceId", "trace");
        for (String user : new String[]{"alice@example.org", "bob@example.org"}) {
            SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(user, null));
            MockHttpServletRequest request = new MockHttpServletRequest();
            mdcFilter.doFilter(request, new MockHttpServletResponse(), (req, res) -> {
                assertThat(MDC.get("userId")).isEqualTo(user);
                assertThat(MDC.get("traceId")).isEqualTo("trace");
            });
            assertThat(MDC.getCopyOfContextMap()).containsExactlyEntriesOf(Map.of("traceId", "trace"));
        }
        SecurityContextHolder.clearContext();
        mdcFilter.doFilter(new MockHttpServletRequest(), new MockHttpServletResponse(), (req, res) ->
                assertThat(MDC.get("userId")).isNull());
        assertThat(MDC.getCopyOfContextMap()).containsExactlyEntriesOf(Map.of("traceId", "trace"));
    }

    @Test
    void restoresTheCallingContextAfterAnExceptionWithoutAValve() {
        MDC.put("userId", "outer");
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken("alice@example.org", null));
        assertThatThrownBy(() -> mdcFilter.doFilter(new MockHttpServletRequest(), new MockHttpServletResponse(), (req, res) -> {
            assertThat(MDC.get("userId")).isEqualTo("alice@example.org");
            throw new ServletException("Expected failure");
        })).isInstanceOf(ServletException.class);
        assertThat(MDC.get("userId")).isEqualTo("outer");
    }

    @Test
    void restoresTheRequestIdentityForErrorAndAsyncDispatches() throws Exception {
        for (DispatcherType dispatcherType : new DispatcherType[]{DispatcherType.ERROR, DispatcherType.ASYNC}) {
            MockHttpServletRequest request = new MockHttpServletRequest();
            request.setDispatcherType(dispatcherType);
            request.setAttribute(MDCFilter.USER_ID_ATTRIBUTE, "alice@example.org");
            if (dispatcherType == DispatcherType.ERROR) {
                request.setAttribute("jakarta.servlet.error.request_uri", "/failure");
            }
            mdcFilter.doFilter(request, new MockHttpServletResponse(), (req, res) ->
                    assertThat(MDC.get("userId")).isEqualTo("alice@example.org"));
            assertThat(MDC.getCopyOfContextMap()).isNullOrEmpty();
        }
    }
}
