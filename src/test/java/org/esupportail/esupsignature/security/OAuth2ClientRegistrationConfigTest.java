package org.esupportail.esupsignature.security;

import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import org.esupportail.esupsignature.config.security.OAuth2ClientRegistrationConfig;
import org.junit.jupiter.api.Test;
import org.esupportail.esupsignature.ExpectedErrorLogsExtension;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.AfterEach;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.security.oauth2.client.autoconfigure.OAuth2ClientAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.text.MessageFormat;
import java.util.ResourceBundle;

import static org.assertj.core.api.Assertions.assertThat;

class OAuth2ClientRegistrationConfigTest {

    @RegisterExtension
    final ExpectedErrorLogsExtension expectedLogs = new ExpectedErrorLogsExtension(
            OAuth2ClientRegistrationConfig.class, org.springframework.context.annotation.AnnotationConfigApplicationContext.class);

    private final Logger logger = (Logger) LoggerFactory.getLogger(OAuth2ClientRegistrationConfig.class);
    private final ListAppender<ILoggingEvent> listAppender = new ListAppender<>();

    @BeforeEach
    void captureDiscoveryLogs() {
        listAppender.start();
        logger.addAppender(listAppender);
    }

    @AfterEach
    void closeDiscoveryLogs() {
        logger.detachAppender(listAppender);
        listAppender.stop();
    }

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(OAuth2ClientAutoConfiguration.class))
            .withUserConfiguration(OAuth2ClientRegistrationConfig.class);

    @Test
    void startsWithAvailableClientsWhenDiscoveryConnectionCloses() throws IOException {
        assertStartsWithAvailableClients(exchange -> exchange.close());
        assertThat(listAppender.list).isNotEmpty().allSatisfy(event -> {
            assertThat(event.getLevel()).isEqualTo(ch.qos.logback.classic.Level.ERROR);
            assertThat(event.getFormattedMessage()).contains("OpenID Connect", "franceconnect");
            assertThat(event.getThrowableProxy().getCause().getClassName()).isEqualTo(
                    "org.springframework.web.client.ResourceAccessException");
        });
    }

    @Test
    void startsWithAvailableClientsWhenDiscoveryReturns503() throws IOException {
        String issuerUri = assertStartsWithAvailableClients(exchange -> {
            try (exchange) {
                exchange.sendResponseHeaders(503, -1);
            }
        });
        String message = MessageFormat.format(ResourceBundle.getBundle("i18n/messages").getString("oidc.discovery.httpError"),
                "franceconnect", issuerUri, "503");
        assertThat(listAppender.list).isNotEmpty().allSatisfy(event -> {
            assertThat(event.getLevel()).isEqualTo(ch.qos.logback.classic.Level.ERROR);
            assertThat(event.getFormattedMessage()).isEqualTo(message);
        });
    }

    private String assertStartsWithAvailableClients(HttpHandler discoveryHandler) throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", discoveryHandler);
        server.start();
        try {
            String issuerUri = "http://127.0.0.1:" + server.getAddress().getPort();
            ApplicationContextRunner unavailableIssuerContext = contextRunner.withPropertyValues(
                    "spring.security.oauth2.client.registration.franceconnect.client-id=test-client",
                    "spring.security.oauth2.client.registration.franceconnect.provider=test-provider",
                    "spring.security.oauth2.client.provider.test-provider.issuer-uri=" + issuerUri);

            unavailableIssuerContext.run(context -> {
                assertThat(context).hasSingleBean(ClientRegistrationRepository.class);
                assertThat(context.getBean(ClientRegistrationRepository.class).findByRegistrationId("franceconnect")).isNull();
            });

            unavailableIssuerContext.withPropertyValues(
                    "spring.security.oauth2.client.registration.google.client-id=test-client",
                    "spring.security.oauth2.client.registration.google.client-secret=test-secret")
                    .run(context -> {
                        assertThat(context).hasSingleBean(ClientRegistrationRepository.class);
                        ClientRegistrationRepository clientRegistrationRepository = context.getBean(ClientRegistrationRepository.class);
                        assertThat(clientRegistrationRepository.findByRegistrationId("franceconnect")).isNull();
                        assertThat(clientRegistrationRepository.findByRegistrationId("google")).isNotNull();
                    });
            return issuerUri;
        } finally {
            server.stop(0);
        }
    }

    @Test
    void leavesRepositoryAbsentWhenNoClientIsConfigured() {
        contextRunner.run(context -> assertThat(context).doesNotHaveBean(ClientRegistrationRepository.class));
    }

    @Test
    void rejectsInvalidClientConfiguration() {
        contextRunner.withPropertyValues("spring.security.oauth2.client.registration.invalid.client-id=test-client")
                .run(context -> assertThat(context).hasFailed());
    }
}
