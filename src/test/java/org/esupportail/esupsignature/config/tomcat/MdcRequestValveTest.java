package org.esupportail.esupsignature.config.tomcat;

import jakarta.servlet.ServletException;
import org.apache.catalina.Valve;
import org.apache.catalina.connector.Request;
import org.apache.catalina.connector.Response;
import org.esupportail.esupsignature.service.utils.logging.MDCFilter;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class MdcRequestValveTest {

    @AfterEach
    void cleanUp() {
        MDC.clear();
        SecurityContextHolder.clearContext();
    }

    @Test
    void keepsIdentityForContainerErrorLoggingThenIsolatesTheNextRequestOnTheSameThread() throws Exception {
        MdcRequestValve mdcRequestValve = new MdcRequestValve();
        Valve next = mock(Valve.class);
        mdcRequestValve.setNext(next);
        Request request = request();
        Response response = mock(Response.class);
        MDCFilter mdcFilter = new MDCFilter();
        doAnswer(invocation -> {
            MockHttpServletRequest servletRequest = new MockHttpServletRequest();
            servletRequest.setAttribute(MDCFilter.MANAGED_ATTRIBUTE, request.getAttribute(MDCFilter.MANAGED_ATTRIBUTE));
            SecurityContextHolder.getContext().setAuthentication(
                    new UsernamePasswordAuthenticationToken("alice@example.org", null));
            try {
                mdcFilter.doFilter(servletRequest, new MockHttpServletResponse(), (req, res) -> {
                    assertThat(MDC.get("userId")).isEqualTo("alice@example.org");
                    throw new ServletException("Expected failure");
                });
            } catch (ServletException exception) {
                // StandardWrapperValve logs here, after the servlet filters have unwound.
                SecurityContextHolder.clearContext();
                assertThat(MDC.get("userId")).isEqualTo("alice@example.org");
            }
            return null;
        }).doAnswer(invocation -> {
            assertThat(MDC.get("userId")).isNull();
            MockHttpServletRequest servletRequest = new MockHttpServletRequest();
            servletRequest.setAttribute(MDCFilter.MANAGED_ATTRIBUTE, request.getAttribute(MDCFilter.MANAGED_ATTRIBUTE));
            mdcFilter.doFilter(servletRequest, new MockHttpServletResponse(), (req, res) ->
                    assertThat(MDC.get("userId")).isNull());
            return null;
        }).when(next).invoke(request, response);
        mdcRequestValve.invoke(request, response);
        assertThat(MDC.getCopyOfContextMap()).isNullOrEmpty();
        mdcRequestValve.invoke(request, response);
        assertThat(MDC.getCopyOfContextMap()).isNullOrEmpty();
    }

    @Test
    void restoresTheCallingContextEvenWhenTheContainerThrows() throws Exception {
        MDC.put("traceId", "outer");
        MDC.put("userId", "outer-user");
        MdcRequestValve mdcRequestValve = new MdcRequestValve();
        Valve next = mock(Valve.class);
        mdcRequestValve.setNext(next);
        Request request = request();
        Response response = mock(Response.class);
        doAnswer(invocation -> {
            assertThat(MDC.get("userId")).isNull();
            MDC.put("userId", "request-user");
            throw new ServletException("Expected failure");
        }).when(next).invoke(request, response);
        assertThatThrownBy(() -> mdcRequestValve.invoke(request, response)).isInstanceOf(ServletException.class);
        assertThat(MDC.getCopyOfContextMap()).containsExactlyInAnyOrderEntriesOf(
                Map.of("traceId", "outer", "userId", "outer-user"));
        assertThat(request.getAttribute(MDCFilter.MANAGED_ATTRIBUTE)).isNull();
    }

    @Test
    void restoresIdentityFromTheSameRequestOnRedispatch() throws Exception {
        MdcRequestValve mdcRequestValve = new MdcRequestValve();
        Valve next = mock(Valve.class);
        mdcRequestValve.setNext(next);
        Request request = request();
        request.setAttribute(MDCFilter.USER_ID_ATTRIBUTE, "alice@example.org");
        Response response = mock(Response.class);
        doAnswer(invocation -> {
            assertThat(MDC.get("userId")).isEqualTo("alice@example.org");
            return null;
        }).when(next).invoke(request, response);
        mdcRequestValve.invoke(request, response);
        assertThat(MDC.getCopyOfContextMap()).isNullOrEmpty();
    }

    @Test
    void realTomcatErrorLogsKeepTheUserAcrossSuccessiveRequests() throws Exception {
        org.springframework.boot.tomcat.servlet.TomcatServletWebServerFactory factory =
                new org.springframework.boot.tomcat.servlet.TomcatServletWebServerFactory(0);
        factory.addEngineValves(new MdcRequestValve());
        factory.addConnectorCustomizers(connector -> {
            connector.setProperty("maxThreads", "1");
            connector.setProperty("minSpareThreads", "1");
        });
        java.util.List<String> errorUsers = new java.util.concurrent.CopyOnWriteArrayList<>();
        java.util.List<String> anonymousUsers = new java.util.concurrent.CopyOnWriteArrayList<>();
        java.util.logging.Logger containerLogger = java.util.logging.Logger.getLogger("org.apache.catalina.core.ContainerBase");
        java.util.logging.Handler handler = new java.util.logging.Handler() {
            @Override
            public void publish(java.util.logging.LogRecord record) {
                if (record.getThrown() != null && record.getMessage().contains("Servlet.service()")) {
                    errorUsers.add(MDC.get("userId"));
                }
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        };
        containerLogger.addHandler(handler);
        org.springframework.boot.web.server.WebServer server = factory.getWebServer(servletContext -> {
            servletContext.addServlet("failure", new jakarta.servlet.http.HttpServlet() {
                @Override
                protected void service(jakarta.servlet.http.HttpServletRequest request,
                                       jakarta.servlet.http.HttpServletResponse response) throws java.io.IOException, ServletException {
                    String user = request.getParameter("user");
                    if (user != null) {
                        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(user, null));
                    }
                    try {
                        new MDCFilter().doFilter(request, response, (req, res) -> {
                            if (user != null) {
                                throw new ServletException("Expected failure");
                            }
                            anonymousUsers.add(String.valueOf(MDC.get("userId")));
                            response.setStatus(204);
                        });
                    } finally {
                        SecurityContextHolder.clearContext();
                    }
                }
            }).addMapping("/failure");
        });
        try {
            server.start();
            java.net.http.HttpClient httpClient = java.net.http.HttpClient.newHttpClient();
            for (String query : new String[]{"?user=alice", "", "?user=bob"}) {
                java.net.URI uri = java.net.URI.create("http://localhost:" + server.getPort() + "/failure" + query);
                java.net.http.HttpResponse<String> response = httpClient.send(
                        java.net.http.HttpRequest.newBuilder(uri).timeout(java.time.Duration.ofSeconds(10)).build(),
                        java.net.http.HttpResponse.BodyHandlers.ofString());
                if (query.isEmpty()) {
                    assertThat(response.statusCode()).isEqualTo(204);
                } else {
                    assertThat(response.statusCode()).isEqualTo(500);
                }
            }
            assertThat(errorUsers).containsExactly("alice", "bob");
            assertThat(anonymousUsers).containsExactly("null");
        } finally {
            server.stop();
            server.destroy();
            containerLogger.removeHandler(handler);
        }
    }

    private Request request() {
        Request request = mock(Request.class);
        Map<String, Object> attributes = new HashMap<>();
        when(request.getAttribute(anyString())).thenAnswer(invocation -> attributes.get(invocation.getArgument(0)));
        doAnswer(invocation -> {
            attributes.put(invocation.getArgument(0), invocation.getArgument(1));
            return null;
        }).when(request).setAttribute(anyString(), any());
        return request;
    }
}
