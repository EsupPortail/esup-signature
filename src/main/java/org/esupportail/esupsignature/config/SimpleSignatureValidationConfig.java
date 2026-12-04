package org.esupportail.esupsignature.config;

import org.springframework.boot.http.client.ClientHttpRequestFactoryBuilder;
import org.springframework.boot.http.client.HttpClientSettings;
import org.springframework.boot.http.client.HttpRedirects;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

import java.time.Duration;

@Configuration(proxyBeanMethods = false)
public class SimpleSignatureValidationConfig {

    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(5);

    @Bean
    public RestClient simpleSignatureValidationRestClient(RestClient.Builder restClientBuilder,
                                                          ClientHttpRequestFactoryBuilder<?> requestFactoryBuilder,
                                                          HttpClientSettings httpClientSettings) {
        return restClientBuilder.requestFactory(requestFactoryBuilder.build(httpClientSettings
                .withTimeouts(REQUEST_TIMEOUT, REQUEST_TIMEOUT)
                .withRedirects(HttpRedirects.DONT_FOLLOW))).build();
    }
}
