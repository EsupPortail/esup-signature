package org.esupportail.esupsignature.service.interfaces.sms.impl;

import org.apache.hc.client5.http.classic.methods.HttpGet;
import org.apache.hc.client5.http.config.ConnectionConfig;
import org.apache.hc.client5.http.config.RequestConfig;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.impl.classic.HttpClientBuilder;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManagerBuilder;
import org.apache.hc.core5.http.HttpStatus;
import org.apache.hc.core5.util.Timeout;
import org.esupportail.esupsignature.config.sms.SmsProperties;
import org.esupportail.esupsignature.exception.EsupSignatureRuntimeException;
import org.esupportail.esupsignature.service.interfaces.sms.SmsService;
import org.esupportail.esupsignature.service.utils.HttpAcceptUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.DefaultResponseErrorHandler;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.util.DefaultUriBuilderFactory;

import java.io.IOException;
import java.net.URI;

@Service
public class SMSUSmsService implements SmsService {

    private static final Logger logger = LoggerFactory.getLogger(SMSUSmsService.class);

    private final SmsProperties smsProperties;

    public SMSUSmsService(SmsProperties smsProperties) {
        this.smsProperties = smsProperties;
    }


    @Override
    public String getName() {
        return "SMSU";
    }

    @Override
    public void sendSms(String userEmail, String phoneNumber, String message) throws EsupSignatureRuntimeException {
        logger.info("SMSU : demande d'envoi au numéro {}", phoneNumber);
        try {
            DefaultUriBuilderFactory defaultUriBuilderFactory = new DefaultUriBuilderFactory();
            defaultUriBuilderFactory.setEncodingMode(DefaultUriBuilderFactory.EncodingMode.URI_COMPONENT);
            RestClient restClient = RestClient.builder()
                    .uriBuilderFactory(defaultUriBuilderFactory)
                    .requestFactory(new SimpleClientHttpRequestFactory())
                    .defaultStatusHandler(new DefaultResponseErrorHandler())
                    .build();
            ResponseEntity<String> responseEntity = restClient.get()
                    .uri(smsProperties.getUrl() + "?action=SendSms&phoneNumber=" + phoneNumber + "&message=" + message)
                    .headers(httpHeaders -> httpHeaders.setBasicAuth(smsProperties.getUsername(), smsProperties.getPassword()))
                    .accept(HttpAcceptUtils.forResponseType(String.class))
                    .retrieve().toEntity(String.class);
            String response = responseEntity.getBody();
            logger.info("SMSU : numéro={}, statut HTTP={}, content-type={}, réponse={}", phoneNumber,
                    responseEntity.getStatusCode().value(), responseEntity.getHeaders().getContentType(),
                    sanitizeResponse(response, message));
            if (response == null || !response.contains("OK")) {
                throw new EsupSignatureRuntimeException("Problème d'envoi sms");
            } else {
                logger.info("SMSU : envoi accepté pour {} (réponse contenant OK, livraison non confirmée)", phoneNumber);
            }
        } catch (RestClientResponseException e) {
            logger.warn("SMSU : numéro={}, statut HTTP={}, réponse={}", phoneNumber,
                    e.getStatusCode().value(), sanitizeResponse(e.getResponseBodyAsString(), message));
            throw new EsupSignatureRuntimeException("Problème d'envoi sms : HTTP " + e.getStatusCode().value(), e);
        } catch (Exception e) {
            logger.warn("SMSU : échec d'envoi au numéro {}, type={}", phoneNumber, e.getClass().getSimpleName());
            throw new EsupSignatureRuntimeException("Problème d'envoi sms : " + e.getClass().getSimpleName(), e);
        }

    }

    private String sanitizeResponse(String response, String message) {
        if (response == null) {
            return "";
        }
        String sanitized = response;
        for (String secret : new String[]{message, smsProperties.getUsername(), smsProperties.getPassword()}) {
            if (secret != null && !secret.isEmpty()) {
                sanitized = sanitized.replace(secret, "[redacted]");
            }
        }
        sanitized = sanitized.replaceAll("(?<![0-9])[0-9]{6}(?![0-9])", "[redacted]");
        sanitized = sanitized.replace('\r', ' ').replace('\n', ' ');
        if (sanitized.length() > 4096) {
            sanitized = sanitized.substring(0, 4096) + " [truncated]";
        }
        return sanitized;
    }

    @Override
    public boolean testSms() throws IOException {
        HttpGet request = new HttpGet(URI.create(smsProperties.getUrl()));
        request.setHeader(HttpHeaders.AUTHORIZATION,
                "Basic " + HttpHeaders.encodeBasicAuth(smsProperties.getUsername(), smsProperties.getPassword(), null));
        Timeout timeout = Timeout.ofSeconds(1);
        ConnectionConfig connectionConfig = ConnectionConfig.custom()
                .setConnectTimeout(timeout)
                .setSocketTimeout(timeout)
                .build();
        RequestConfig requestConfig = RequestConfig.custom().setResponseTimeout(timeout).build();
        try (CloseableHttpClient client = HttpClientBuilder.create()
                .setConnectionManager(PoolingHttpClientConnectionManagerBuilder.create()
                        .setDefaultConnectionConfig(connectionConfig)
                        .build())
                .setDefaultRequestConfig(requestConfig)
                .disableRedirectHandling()
                .disableAutomaticRetries()
                .build()) {
            return client.execute(request, response -> response.getCode() == HttpStatus.SC_OK
                    || response.getCode() == HttpStatus.SC_BAD_REQUEST);
        }
    }
}
