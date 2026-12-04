package org.esupportail.esupsignature.service.utils.upgrade;

import org.esupportail.esupsignature.config.GlobalProperties;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.info.BuildProperties;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.util.Properties;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.headerDoesNotExist;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class UpgradeServiceTest {

    @ParameterizedTest
    @ValueSource(strings = {"text/plain", "application/json"})
    void postsEmptyBodyAndReadsVersionAsTextRegardlessOfResponseContentType(String contentType) throws Exception {
        RestClient.Builder restClientBuilder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(restClientBuilder).build();
        GlobalProperties globalProperties = mock(GlobalProperties.class);
        when(globalProperties.getDomain()).thenReturn("https://signature.example.org");
        Properties properties = new Properties();
        properties.setProperty("version", "1.37.28");
        CountDownLatch responseStarted = new CountDownLatch(1);
        AtomicReference<Thread> requestThread = new AtomicReference<>();
        server.expect(requestTo("https://esup-signature-demo.univ-rouen.fr/webhook"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().bytes(new byte[0]))
                .andExpect(headerDoesNotExist(HttpHeaders.CONTENT_TYPE))
                .andExpect(header(HttpHeaders.REFERER, "https://signature.example.org"))
                .andExpect(header("X-API-Version", "1.37.28"))
                .andExpect(header(HttpHeaders.ACCEPT, "text/plain"))
                .andRespond(request -> {
                    requestThread.set(Thread.currentThread());
                    responseStarted.countDown();
                    return withSuccess("1.37.29", MediaType.parseMediaType(contentType))
                            .createResponse(request);
                });
        UpgradeService upgradeService = new UpgradeService(null, globalProperties, null, null,
                new BuildProperties(properties), null, null, null, restClientBuilder);

        upgradeService.checkVersion();

        assertThat(responseStarted.await(5, TimeUnit.SECONDS)).isTrue();
        requestThread.get().join(5000);
        assertThat(requestThread.get().isAlive()).isFalse();
        assertThat(globalProperties.newVersion).isEqualTo("1.37.29");
        server.verify();
    }
}
