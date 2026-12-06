package org.esupportail.esupsignature.service;

import org.esupportail.esupsignature.ExpectedErrorLogsExtension;
import org.junit.jupiter.api.extension.RegisterExtension;

import com.sun.net.httpserver.HttpServer;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.config.sms.SmsProperties;
import org.esupportail.esupsignature.entity.User;
import org.esupportail.esupsignature.exception.EsupSignatureRuntimeException;
import org.esupportail.esupsignature.service.interfaces.certificat.impl.OpenXPKICertificatGenerationService;
import org.esupportail.esupsignature.service.interfaces.extvalue.impl.RestExtValue;
import org.esupportail.esupsignature.service.interfaces.sms.impl.SMSUSmsService;
import org.esupportail.esupsignature.service.security.oauth.ValidatingOAuth2UserService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.LoggerFactory;
import org.springframework.security.oauth2.core.OAuth2AuthorizationException;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class RestClientMigrationTest {

    @RegisterExtension
    final ExpectedErrorLogsExtension expectedLogs = new ExpectedErrorLogsExtension(SMSUSmsService.class);

    private HttpServer httpServer;
    private String url;
    private String responseBody;
    private String contentType;
    private int status;
    private final List<String> requests = new ArrayList<>();
    private final List<String> authorizations = new ArrayList<>();
    private final List<String> requestContentTypes = new ArrayList<>();

    @BeforeEach
    void startServer() throws Exception {
        status = 200;
        responseBody = "OK";
        contentType = "text/plain";
        httpServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        httpServer.createContext("/api", exchange -> {
            requests.add(exchange.getRequestMethod() + " " + exchange.getRequestURI() + " "
                    + new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            authorizations.add(exchange.getRequestHeaders().getFirst("Authorization"));
            requestContentTypes.add(exchange.getRequestHeaders().getFirst("Content-Type"));
            byte[] body = responseBody.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", contentType);
            exchange.sendResponseHeaders(status, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        httpServer.start();
        url = "http://127.0.0.1:" + httpServer.getAddress().getPort() + "/api";
    }

    @AfterEach
    void stopServer() {
        httpServer.stop(0);
    }

    @Test
    void externalValuesPreserveFormAndMapResponse() {
        GlobalProperties globalProperties = mock(GlobalProperties.class);
        when(globalProperties.getRestExtValueUrl()).thenReturn(url);
        User user = mock(User.class);
        when(user.getEppn()).thenReturn("user@example.org");
        responseBody = "{\"department\":\"IT\"}";
        contentType = "application/json";

        assertEquals("IT", new RestExtValue(globalProperties).initValues(user, null).get("department"));
        assertEquals(List.of("POST /api eppn=user%40example.org"), requests);
        assertEquals(List.of("application/x-www-form-urlencoded"), requestContentTypes);
    }

    @Test
    void externalValuesEncodeSpecialCharactersAndRequestId() {
        GlobalProperties globalProperties = mock(GlobalProperties.class);
        when(globalProperties.getRestExtValueUrl()).thenReturn(url);
        User user = mock(User.class);
        when(user.getEppn()).thenReturn("user+tag&admin=true@example.org");
        org.esupportail.esupsignature.entity.SignRequest signRequest = new org.esupportail.esupsignature.entity.SignRequest();
        signRequest.setId(42L);
        responseBody = "{\"department\":\"IT\"}";
        contentType = "application/json";

        assertEquals("IT", new RestExtValue(globalProperties).initValues(user, signRequest).get("department"));
        assertEquals(List.of("POST /api eppn=user%2Btag%26admin%3Dtrue%40example.org&signRequestId=42"), requests);
    }

    @Test
    void externalValuesStillRejectHttpErrors() {
        GlobalProperties globalProperties = mock(GlobalProperties.class);
        when(globalProperties.getRestExtValueUrl()).thenReturn(url);
        User user = mock(User.class);
        when(user.getEppn()).thenReturn("user@example.org");
        status = 403;
        assertThrows(org.springframework.web.client.HttpClientErrorException.Forbidden.class,
                () -> new RestExtValue(globalProperties).initValues(user, null));
    }

    @Test
    void smsPreservesBasicAuthAndStringUriEncoding() {
        SmsProperties smsProperties = smsProperties();
        new SMSUSmsService(smsProperties).sendSms("unused", "0123456789", "hello world");

        assertEquals(List.of("Basic dXNlcjpwYXNz"), authorizations);
        assertTrue(requests.get(0).startsWith("GET /api?action=SendSms&phoneNumber=0123456789&message=hello%20world"));
    }

    @Test
    void smsStillWrapsHttpErrors() {
        status = 503;
        assertThrows(EsupSignatureRuntimeException.class,
                () -> new SMSUSmsService(smsProperties()).sendSms("unused", "0123456789", "hello"));
    }

    @ParameterizedTest
    @ValueSource(ints = {200, 400})
    void smsHealthAcceptsAvailableServiceWithoutParsingResponse(int httpStatus) throws Exception {
        status = httpStatus;
        responseBody = "not JSON";

        assertTrue(new SMSUSmsService(smsProperties()).testSms());
        assertEquals(List.of("GET /api "), requests);
        assertEquals(List.of("Basic dXNlcjpwYXNz"), authorizations);
    }

    @ParameterizedTest
    @ValueSource(ints = {201, 302, 401, 403, 404, 500, 503})
    void smsHealthRejectsOtherHttpStatuses(int httpStatus) throws Exception {
        status = httpStatus;

        assertFalse(new SMSUSmsService(smsProperties()).testSms());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "ERROR quota exceeded"})
    void smsRejectsAnEmptyOrUnsuccessfulProviderResponse(String providerResponse) {
        responseBody = providerResponse;
        assertThrows(EsupSignatureRuntimeException.class,
                () -> new SMSUSmsService(smsProperties()).sendSms("unused", "0123456789", "Your code: 042 - 987654"));
    }

    @ParameterizedTest
    @ValueSource(ints = {200, 400, 503})
    void smsLogsTheProviderResponseWithoutCredentialsOrOtp(int httpStatus) {
        status = httpStatus;
        responseBody = "OK id=42 code=987654 login=user secret=pass\r\nprovider-detail";
        Logger logger = (Logger) LoggerFactory.getLogger(SMSUSmsService.class);
        ListAppender<ILoggingEvent> listAppender = new ListAppender<>();
        listAppender.start();
        logger.addAppender(listAppender);
        try {
            SMSUSmsService smsUSmsService = new SMSUSmsService(smsProperties());
            if (httpStatus == 200) {
                smsUSmsService.sendSms("unused", "0123456789", "Your code: 042 - 987654");
            } else {
                assertThrows(EsupSignatureRuntimeException.class,
                        () -> smsUSmsService.sendSms("unused", "0123456789", "Your code: 042 - 987654"));
            }
            String logs = String.join("\n", listAppender.list.stream()
                    .map(ILoggingEvent::getFormattedMessage).toList());
            assertTrue(logs.contains("statut HTTP=" + httpStatus));
            assertTrue(logs.contains("numéro=0123456789"));
            assertTrue(logs.contains("id=42"));
            assertTrue(logs.contains("provider-detail"));
            assertFalse(logs.contains("987654"));
            assertFalse(logs.contains("secret=pass"));
            assertFalse(logs.contains("login=user"));
            assertFalse(logs.contains("\r"));
            assertFalse(logs.contains("\nprovider-detail"));
        } finally {
            logger.detachAppender(listAppender);
            listAppender.stop();
        }
    }

    @Test
    void certificateRequestStillPropagatesHttpErrors() {
        GlobalProperties globalProperties = mock(GlobalProperties.class);
        when(globalProperties.getOpenXPKIServerUrl()).thenReturn(url);
        when(globalProperties.getDomain()).thenReturn("example.org");
        User user = mock(User.class);
        when(user.getEmail()).thenReturn("user@example.org");
        when(user.getFirstname()).thenReturn("First");
        when(user.getName()).thenReturn("Last");
        status = 503;

        assertThrows(RestClientException.class,
                () -> new OpenXPKICertificatGenerationService(globalProperties).generateTokenForUser(user));
        assertEquals(1, requests.size());
        assertTrue(requests.get(0).startsWith("POST /api "));
        assertTrue(requests.get(0).contains("RequestCertificate"));
        assertTrue(requests.get(0).contains("pkcs10"));
    }

    @Test
    void oauthClientPreservesJwtTextConverter() {
        responseBody = "header.payload.signature";
        contentType = "application/jwt";

        assertEquals(responseBody, oauthRestClient().get().uri(url).retrieve().body(String.class));
    }

    @Test
    void oauthClientPreservesOAuthErrorConversion() {
        status = 400;
        responseBody = "{\"error\":\"invalid_token\",\"error_description\":\"expired\"}";
        contentType = "application/json";

        OAuth2AuthorizationException exception = assertThrows(OAuth2AuthorizationException.class,
                () -> oauthRestClient().get().uri(url).retrieve().body(String.class));
        assertEquals("invalid_token", exception.getError().getErrorCode());
        assertEquals("expired", exception.getError().getDescription());
    }

    private RestClient oauthRestClient() {
        ValidatingOAuth2UserService service = new ValidatingOAuth2UserService(List.of(), null, false);
        return (RestClient) ReflectionTestUtils.getField(service, "restClient");
    }

    private SmsProperties smsProperties() {
        SmsProperties smsProperties = mock(SmsProperties.class);
        when(smsProperties.getUrl()).thenReturn(url);
        when(smsProperties.getUsername()).thenReturn("user");
        when(smsProperties.getPassword()).thenReturn("pass");
        return smsProperties;
    }
}
