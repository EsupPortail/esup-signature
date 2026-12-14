package org.esupportail.esupsignature.config.tomcat;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.apache.catalina.Valve;
import org.apache.catalina.LifecycleState;
import org.apache.catalina.connector.Request;
import org.apache.catalina.connector.Response;
import org.apache.catalina.valves.RemoteIpValve;
import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.config.security.WebSecurityProperties;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.LoggerFactory;
import org.springframework.boot.tomcat.TomcatWebServer;
import org.springframework.boot.tomcat.servlet.TomcatServletWebServerFactory;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.mock.env.MockEnvironment;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class ProxyAccessValveTest {
    private final WebSecurityProperties webSecurityProperties = new WebSecurityProperties();
    private final MockEnvironment environment = new MockEnvironment();
    private final ResourceBundleMessageSource messageSource = new ResourceBundleMessageSource();
    private final AtomicLong nanoTime = new AtomicLong();
    private final Logger logger = (Logger) LoggerFactory.getLogger(ProxyAccessValve.class);
    private final ListAppender<ILoggingEvent> listAppender = new ListAppender<>();
    private boolean additive;

    @BeforeEach
    void setUp() {
        messageSource.setBasename("i18n/messages");
        messageSource.setDefaultEncoding("UTF-8");
        additive = logger.isAdditive();
        listAppender.start();
        logger.addAppender(listAppender);
        logger.setAdditive(false);
    }

    @AfterEach
    void tearDown() {
        logger.detachAppender(listAppender);
        logger.setAdditive(additive);
        listAppender.stop();
    }

    @ParameterizedTest
    @ValueSource(strings = {"127.0.0.1", "127.0.0.2", "::1", "0:0:0:0:0:0:0:1"})
    void loopbackIsAllowedWithoutAnyYamlConfiguration(String peer) throws Exception {
        ProxyAccessValve proxyAccessValve = valve();
        Valve next = mock(Valve.class);
        proxyAccessValve.setNext(next);
        Request request = request(peer);
        Response response = mock(Response.class);
        proxyAccessValve.invoke(request, response);
        verify(next).invoke(request, response);
        verifyNoInteractions(response);
    }

    @ParameterizedTest
    @ValueSource(strings = {"10.197.1.25", "192.168.1.2", "203.0.113.8"})
    void networkPeersAreRejectedEvenIfTheClientAddressLooksLocal(String peer) throws Exception {
        ProxyAccessValve proxyAccessValve = valve();
        Valve next = mock(Valve.class);
        proxyAccessValve.setNext(next);
        Request request = request(peer);
        when(request.getRemoteAddr()).thenReturn("127.0.0.1");
        Response response = mock(Response.class);
        proxyAccessValve.invoke(request, response);
        verify(response).sendError(403);
        verifyNoInteractions(next);
        verify(request, never()).getRemoteAddr();
    }

    @ParameterizedTest
    @ValueSource(strings = {"trusted-proxies", "internal-proxies"})
    void explicitProxyConfigurationAllowsOnlyMatchingPeers(String property) throws Exception {
        environment.setProperty("server.tomcat.remoteip." + property, "192\\.0\\.2\\.20");
        ProxyAccessValve proxyAccessValve = valve();
        Valve next = mock(Valve.class);
        proxyAccessValve.setNext(next);
        Request allowed = request("192.0.2.20");
        proxyAccessValve.invoke(allowed, mock(Response.class));
        verify(next).invoke(eq(allowed), any());
        Response refused = mock(Response.class);
        proxyAccessValve.invoke(request("192.0.2.21"), refused);
        verify(refused).sendError(403);
    }

    @Test
    void directAccessRequiresAnExplicitOptInAndLogsItsRisks() throws Exception {
        webSecurityProperties.setAllowDirectConnections(true);
        ProxyAccessValve proxyAccessValve = valve();
        Valve next = mock(Valve.class);
        proxyAccessValve.setNext(next);
        Request request = request("203.0.113.8");
        proxyAccessValve.invoke(request, mock(Response.class));
        verify(next).invoke(eq(request), any());
        proxyAccessValve.logConfiguration();
        assertThat(listAppender.list).anySatisfy(event -> {
            assertThat(event.getLevel()).isEqualTo(Level.WARN);
            assertThat(event.getFormattedMessage()).contains("security.web.allow-direct-connections=true");
        });
    }

    @Test
    void errorsAreRateLimitedAcrossPeersWithASuppressedCount() throws Exception {
        ProxyAccessValve proxyAccessValve = valve();
        for (int i = 0; i < 10; i++) {
            proxyAccessValve.invoke(request("192.0.2." + (i + 1)), mock(Response.class));
        }
        assertThat(listAppender.list).hasSize(1);
        nanoTime.set(Duration.ofMinutes(1).toNanos());
        proxyAccessValve.invoke(request("192.0.2.20"), mock(Response.class));
        assertThat(listAppender.list).hasSize(2);
        assertThat(listAppender.list.get(1).getLevel()).isEqualTo(Level.ERROR);
        assertThat(listAppender.list.get(1).getFormattedMessage()).contains("9", "trusted-proxies", "allow-direct-connections", "RemoteIpValve.html");
    }

    @Test
    void messagesUseFrenchOrEnglishRegardlessOfRequestLanguage() throws Exception {
        Locale previous = Locale.getDefault();
        try {
            for (String language : new String[]{"fr", "en", "es", "de"}) {
                Locale.setDefault(Locale.forLanguageTag(language));
                listAppender.list.clear();
                valve().invoke(request("192.0.2.20"), mock(Response.class));
                String message = listAppender.list.getFirst().getFormattedMessage();
                if ("fr".equals(language)) {
                    assertThat(message).contains("connexion refusée");
                } else {
                    assertThat(message).contains("connection refused");
                }
            }
        } finally {
            Locale.setDefault(previous);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"[", ".*"})
    void invalidOrUniversalPatternsFailAtStartup(String pattern) {
        environment.setProperty("server.tomcat.remoteip.trusted-proxies", pattern);
        assertThatThrownBy(this::valve).isInstanceOf(IllegalArgumentException.class).hasMessage(messageSource.getMessage("tomcat.access.invalidPattern", null, Locale.getDefault()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"framework", "none"})
    void conflictingForwardingStrategiesFailAtStartup(String strategy) {
        environment.setProperty("server.forward-headers-strategy", strategy);
        assertThatThrownBy(this::valve).isInstanceOf(IllegalArgumentException.class).hasMessage(messageSource.getMessage("tomcat.access.forwardingStrategy", null, Locale.getDefault()));
    }

    @Test
    void existingRemoteIpValveIsPlacedAfterAccessControlAndLosesImplicitPrivateTrust() {
        RemoteIpValve remoteIpValve = new RemoteIpValve();
        List<Valve> engineValves = new ArrayList<>(List.of(remoteIpValve));
        ProxyAccessValve proxyAccessValve = valve();
        TomcatConfig.configureProxyAccess(engineValves, proxyAccessValve);
        assertThat(engineValves).containsExactly(proxyAccessValve, remoteIpValve);
        assertThat(remoteIpValve.getState()).isEqualTo(LifecycleState.NEW);
        assertThat(remoteIpValve.getInternalProxies()).isNullOrEmpty();
        assertThat(remoteIpValve.getTrustedProxies()).contains("127");
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void embeddedFactoryInstallsBothValvesWithoutYamlOrAjp(boolean existingRemoteIpValve) throws Exception {
        TomcatConfig tomcatConfig = new TomcatConfig(new TomcatAjpProperties(), mock(GlobalProperties.class),
                environment, webSecurityProperties, messageSource);
        TomcatServletWebServerFactory factory = tomcatConfig.servletContainer();
        factory.setPort(0);
        RemoteIpValve configuredRemoteIpValve = new RemoteIpValve();
        configuredRemoteIpValve.setProtocolHeader("X-Forwarded-Proto");
        if (existingRemoteIpValve) {
            factory.addEngineValves(configuredRemoteIpValve);
        }
        TomcatWebServer server = (TomcatWebServer) factory.getWebServer();
        try {
            Valve first = server.getTomcat().getEngine().getPipeline().getFirst();
            assertThat(first).isInstanceOf(ProxyAccessValve.class);
            assertThat(first.getNext()).isInstanceOf(MdcRequestValve.class);
            assertThat(first.getNext().getNext()).isInstanceOf(RemoteIpValve.class);
            RemoteIpValve remoteIpValve = (RemoteIpValve) first.getNext().getNext();
            assertThat(remoteIpValve.getInternalProxies()).isNullOrEmpty();
            assertThat(remoteIpValve.getState()).isEqualTo(LifecycleState.STARTED);
            if (existingRemoteIpValve) {
                assertThat(remoteIpValve).isSameAs(configuredRemoteIpValve);
                assertThat(remoteIpValve.getProtocolHeader()).isEqualTo("X-Forwarded-Proto");
            }
        } finally {
            server.stop();
            server.destroy();
        }
    }

    private ProxyAccessValve valve() {
        return new ProxyAccessValve(webSecurityProperties, environment, messageSource, nanoTime::get);
    }

    private Request request(String peer) {
        Request request = mock(Request.class);
        when(request.getPeerAddr()).thenReturn(peer);
        return request;
    }
}
