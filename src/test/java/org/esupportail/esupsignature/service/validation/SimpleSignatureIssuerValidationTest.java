package org.esupportail.esupsignature.service.validation;

import org.esupportail.esupsignature.ExpectedErrorLogsExtension;
import org.junit.jupiter.api.extension.RegisterExtension;
import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.config.SimpleSignatureValidationConfig;
import org.esupportail.esupsignature.dto.validation.SimpleSignatureProof;
import org.esupportail.esupsignature.service.security.TrustedDomainService;
import org.esupportail.esupsignature.service.utils.file.FileService;
import org.esupportail.esupsignature.service.utils.pdf.PdfService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.http.client.autoconfigure.HttpClientAutoConfiguration;
import org.springframework.boot.http.client.autoconfigure.imperative.ImperativeHttpClientAutoConfiguration;
import org.springframework.boot.restclient.autoconfigure.RestClientAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.ExpectedCount;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class SimpleSignatureIssuerValidationTest {

    @RegisterExtension
    final ExpectedErrorLogsExtension expectedLogs = new ExpectedErrorLogsExtension(
            SimpleSignatureValidationService.class);

    private HttpServer server;
    private ListAppender<ILoggingEvent> logAppender;
    private final Logger validationLogger = (Logger) LoggerFactory.getLogger(SimpleSignatureValidationService.class);

    @BeforeEach
    void captureLogs() {
        logAppender = new ListAppender<>();
        logAppender.start();
        validationLogger.addAppender(logAppender);
    }

    @AfterEach
    void stopServer() {
        validationLogger.detachAppender(logAppender);
        logAppender.stop();
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void verifiesAProofReturnedByATrustedIssuer() throws Exception {
        String proofId = "4df0a303-0c10-4f78-a785-b2d32d6ae635";
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        String issuer = "http://127.0.0.1:" + server.getAddress().getPort();
        SimpleSignatureProof proof = createProof(proofId, issuer);
        ObjectMapper objectMapper = new ObjectMapper();
        SimpleSignatureProof remoteProof = createProof(proofId, issuer);
        remoteProof.setSigner("Alice Martin");
        remoteProof.setEmail("alice@example.org");
        byte[] response = objectMapper.writeValueAsBytes(remoteProof);
        server.createContext("/public/api/simple-signatures/" + proofId, exchange -> {
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, response.length);
            exchange.getResponseBody().write(response);
            exchange.close();
        });
        server.start();
        TrustedDomainService trustedDomainService = trustedDomainService(true, true);
        SimpleSignatureValidationService service = new SimpleSignatureValidationService(
                null, null, trustedDomainService, objectMapper, null, RestClient.create());

        SimpleSignatureValidationService.VerificationResult result = service.verifyIssuer(proof);

        assertThat(result).isEqualTo(SimpleSignatureValidationService.VerificationResult.VERIFIED);
        assertThat(proof.getSigner()).isEqualTo("Alice Martin");
        assertThat(proof.getEmail()).isEqualTo("alice@example.org");
    }

    @Test
    void doesNotCallAnUntrustedIssuer() {
        SimpleSignatureProof proof = createProof("79b4298e-c85c-4384-886d-c174f0b233c4",
                "https://signature.example.org");
        SimpleSignatureValidationService service = new SimpleSignatureValidationService(
                null, null, trustedDomainService(false, true), new ObjectMapper(), null, RestClient.create());

        SimpleSignatureValidationService.VerificationResult result = service.verifyIssuer(proof);

        assertThat(result).isEqualTo(SimpleSignatureValidationService.VerificationResult.UNTRUSTED);
    }

    @Test
    void rejectsAProofUnknownToAReachableIssuer() throws Exception {
        String proofId = "e90c954b-4e69-4f15-975e-ab72fb1b42b8";
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        String issuer = "http://127.0.0.1:" + server.getAddress().getPort();
        server.createContext("/public/api/simple-signatures/" + proofId, exchange -> {
            exchange.sendResponseHeaders(404, -1);
            exchange.close();
        });
        server.start();
        SimpleSignatureValidationService service = new SimpleSignatureValidationService(
                null, null, trustedDomainService(true, true), new ObjectMapper(), null, RestClient.create());

        SimpleSignatureValidationService.VerificationResult result = service.verifyIssuer(createProof(proofId, issuer));

        assertThat(result).isEqualTo(SimpleSignatureValidationService.VerificationResult.REJECTED);
    }

    @Test
    void verifiesTheConfiguredCurrentInstanceWithoutTrustedDomains() throws Exception {
        String proofId = "6c3eab68-fbea-4ac2-9d03-1bc8fe5e6298";
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        String issuer = "http://127.0.0.1:" + server.getAddress().getPort();
        SimpleSignatureProof proof = createProof(proofId, issuer);
        ObjectMapper objectMapper = new ObjectMapper();
        byte[] response = objectMapper.writeValueAsBytes(proof);
        server.createContext("/public/api/simple-signatures/" + proofId, exchange -> {
            exchange.sendResponseHeaders(200, response.length);
            exchange.getResponseBody().write(response);
            exchange.close();
        });
        server.start();
        GlobalProperties globalProperties = new GlobalProperties();
        globalProperties.setRootUrl(issuer + "/");
        SimpleSignatureValidationService service = new SimpleSignatureValidationService(
                null, null, trustedDomainService(false, false), objectMapper, globalProperties, RestClient.create());

        SimpleSignatureValidationService.VerificationResult result = service.verifyIssuer(proof);

        assertThat(result).isEqualTo(SimpleSignatureValidationService.VerificationResult.VERIFIED);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "https://signature.example.org/other",
            "https://signature.example.org/APP",
            "https://signature.example.org:8443/app",
            "https://other.signature.example.org/app",
            "http://signature.example.org/app"
    })
    void doesNotExtendCurrentInstanceTrustToOtherUrls(String issuer) {
        GlobalProperties globalProperties = new GlobalProperties();
        globalProperties.setRootUrl("https://signature.example.org/app");
        SimpleSignatureValidationService service = new SimpleSignatureValidationService(
                null, null, trustedDomainService(false, true), new ObjectMapper(), globalProperties, RestClient.create());

        assertThat(service.verifyIssuer(createProof("4df0a303-0c10-4f78-a785-b2d32d6ae635", issuer)))
                .isEqualTo(SimpleSignatureValidationService.VerificationResult.UNTRUSTED);
    }

    @Test
    void retriesBodyReadFailuresAndConnectionResetsWithoutWarningsWhenTheThirdAttemptSucceeds() throws Exception {
        SimpleSignatureProof proof = createProof("4df0a303-0c10-4f78-a785-b2d32d6ae635", "https://signature.example.org");
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer mockServer = MockRestServiceServer.bindTo(builder).build();
        URI endpoint = SimpleSignatureValidationService.verificationUri(proof.getIssuer(), proof.getProofId());
        InputStream closedBody = new InputStream() {
            @Override
            public int read() throws IOException {
                throw new IOException("closed", new EOFException("EOF reached while reading"));
            }
        };
        mockServer.expect(requestTo(endpoint)).andRespond(withSuccess(
                new InputStreamResource(closedBody), MediaType.APPLICATION_JSON));
        mockServer.expect(requestTo(endpoint)).andRespond(withException(new SocketException("Connection reset")));
        ObjectMapper objectMapper = new ObjectMapper();
        mockServer.expect(requestTo(endpoint)).andRespond(withSuccess(
                objectMapper.writeValueAsBytes(proof), MediaType.APPLICATION_JSON));
        SimpleSignatureValidationService service = new SimpleSignatureValidationService(
                null, null, trustedDomainService(true, true), objectMapper, null, builder.build());

        assertThat(service.verifyIssuer(proof)).isEqualTo(SimpleSignatureValidationService.VerificationResult.VERIFIED);
        mockServer.verify();
        assertThat(logAppender.list).noneMatch(event -> event.getLevel() == Level.WARN);
    }

    @Test
    void stopsAfterThreeNetworkFailuresAndLogsOnlyOneWarning() {
        SimpleSignatureProof proof = createProof("4df0a303-0c10-4f78-a785-b2d32d6ae635", "https://signature.example.org");
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer mockServer = MockRestServiceServer.bindTo(builder).build();
        mockServer.expect(ExpectedCount.times(3), requestTo(
                SimpleSignatureValidationService.verificationUri(proof.getIssuer(), proof.getProofId())))
                .andRespond(withException(new EOFException("EOF reached while reading")));
        SimpleSignatureValidationService service = new SimpleSignatureValidationService(
                null, null, trustedDomainService(true, true), new ObjectMapper(), null, builder.build());

        assertThat(service.verifyIssuer(proof)).isEqualTo(SimpleSignatureValidationService.VerificationResult.UNAVAILABLE);
        mockServer.verify();
        assertThat(logAppender.list.stream().filter(event -> event.getLevel() == Level.WARN)).hasSize(1);
    }

    @ParameterizedTest
    @EnumSource(value = HttpStatus.class, names = {"NOT_FOUND", "FOUND", "INTERNAL_SERVER_ERROR"})
    void doesNotRetryHttpErrorsOrRedirects(HttpStatus status) {
        SimpleSignatureProof proof = createProof("4df0a303-0c10-4f78-a785-b2d32d6ae635", "https://signature.example.org");
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer mockServer = MockRestServiceServer.bindTo(builder).build();
        mockServer.expect(requestTo(SimpleSignatureValidationService.verificationUri(proof.getIssuer(), proof.getProofId())))
                .andRespond(withStatus(status));
        SimpleSignatureValidationService service = new SimpleSignatureValidationService(
                null, null, trustedDomainService(true, true), new ObjectMapper(), null, builder.build());

        assertThat(service.verifyIssuer(proof)).isEqualTo(status.is5xxServerError()
                ? SimpleSignatureValidationService.VerificationResult.UNAVAILABLE
                : SimpleSignatureValidationService.VerificationResult.REJECTED);
        mockServer.verify();
    }

    @Test
    void doesNotRetryInvalidJson() {
        SimpleSignatureProof proof = createProof("4df0a303-0c10-4f78-a785-b2d32d6ae635", "https://signature.example.org");
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer mockServer = MockRestServiceServer.bindTo(builder).build();
        mockServer.expect(requestTo(SimpleSignatureValidationService.verificationUri(proof.getIssuer(), proof.getProofId())))
                .andRespond(withSuccess("invalid JSON", MediaType.APPLICATION_JSON));
        SimpleSignatureValidationService service = new SimpleSignatureValidationService(
                null, null, trustedDomainService(true, true), new ObjectMapper(), null, builder.build());

        assertThat(service.verifyIssuer(proof)).isEqualTo(SimpleSignatureValidationService.VerificationResult.UNAVAILABLE);
        mockServer.verify();
        assertThat(logAppender.list.stream().filter(event -> event.getLevel() == Level.WARN)).hasSize(1);
    }

    @Test
    void doesNotRetryTimeouts() {
        SimpleSignatureProof proof = createProof("4df0a303-0c10-4f78-a785-b2d32d6ae635", "https://signature.example.org");
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer mockServer = MockRestServiceServer.bindTo(builder).build();
        mockServer.expect(requestTo(SimpleSignatureValidationService.verificationUri(proof.getIssuer(), proof.getProofId())))
                .andRespond(withException(new SocketTimeoutException("Read timed out")));
        SimpleSignatureValidationService service = new SimpleSignatureValidationService(
                null, null, trustedDomainService(true, true), new ObjectMapper(), null, builder.build());

        assertThat(service.verifyIssuer(proof)).isEqualTo(SimpleSignatureValidationService.VerificationResult.UNAVAILABLE);
        mockServer.verify();
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void doesNotRetryOversizedOrMismatchedProofs(boolean oversized) throws Exception {
        SimpleSignatureProof proof = createProof("4df0a303-0c10-4f78-a785-b2d32d6ae635", "https://signature.example.org");
        SimpleSignatureProof remoteProof = createProof(proof.getProofId(), proof.getIssuer());
        remoteProof.setDocumentDigest("different-digest");
        ObjectMapper objectMapper = new ObjectMapper();
        byte[] body = oversized ? new byte[65537] : objectMapper.writeValueAsBytes(remoteProof);
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer mockServer = MockRestServiceServer.bindTo(builder).build();
        mockServer.expect(requestTo(SimpleSignatureValidationService.verificationUri(proof.getIssuer(), proof.getProofId())))
                .andRespond(withSuccess(body, MediaType.APPLICATION_JSON));
        SimpleSignatureValidationService service = new SimpleSignatureValidationService(
                null, null, trustedDomainService(true, true), objectMapper, null, builder.build());

        assertThat(service.verifyIssuer(proof)).isEqualTo(SimpleSignatureValidationService.VerificationResult.REJECTED);
        mockServer.verify();
    }

    @Test
    void usesSpringBootAutoConfigurationAndDoesNotFollowRedirects() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        String issuer = "http://127.0.0.1:" + server.getAddress().getPort();
        SimpleSignatureProof proof = createProof("4df0a303-0c10-4f78-a785-b2d32d6ae635", issuer);
        AtomicInteger redirectedCalls = new AtomicInteger();
        server.createContext("/public/api/simple-signatures/" + proof.getProofId(), exchange -> {
            exchange.getResponseHeaders().add("Location", issuer + "/redirected");
            exchange.sendResponseHeaders(302, -1);
            exchange.close();
        });
        server.createContext("/redirected", exchange -> {
            redirectedCalls.incrementAndGet();
            exchange.sendResponseHeaders(200, -1);
            exchange.close();
        });
        server.start();
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(HttpClientAutoConfiguration.class,
                        ImperativeHttpClientAutoConfiguration.class, RestClientAutoConfiguration.class))
                .withBean(PdfService.class, () -> mock(PdfService.class))
                .withBean(FileService.class, () -> mock(FileService.class))
                .withBean(TrustedDomainService.class, () -> trustedDomainService(true, true))
                .withBean(ObjectMapper.class, ObjectMapper::new)
                .withBean(GlobalProperties.class, GlobalProperties::new)
                .withUserConfiguration(SimpleSignatureValidationConfig.class, SimpleSignatureValidationService.class)
                .run(context -> {
                    assertThat(context).hasNotFailed().hasSingleBean(SimpleSignatureValidationService.class);
                    assertThat(context.getBean(SimpleSignatureValidationService.class).verifyIssuer(proof))
                            .isEqualTo(SimpleSignatureValidationService.VerificationResult.REJECTED);
                    assertThat(redirectedCalls).hasValue(0);
                });
    }

    private TrustedDomainService trustedDomainService(boolean trusted, boolean secure) {
        TrustedDomainService service = mock(TrustedDomainService.class);
        when(service.isTrustedIssuer(any(URI.class))).thenReturn(trusted);
        when(service.isSecureIssuer(any(URI.class))).thenReturn(secure);
        return service;
    }

    private SimpleSignatureProof createProof(String proofId, String issuer) {
        SimpleSignatureProof proof = new SimpleSignatureProof();
        proof.setProofVersion(1);
        proof.setProofId(proofId);
        proof.setIssuer(issuer);
        proof.setDigestAlgorithm("SHA3-256");
        proof.setDigestScope("SIGNED_REVISION");
        proof.setRevisionLength(1234L);
        proof.setDocumentDigest("abcdef");
        return proof;
    }
}
