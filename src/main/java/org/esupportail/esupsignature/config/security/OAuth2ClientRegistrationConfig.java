package org.esupportail.esupsignature.config.security;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.security.oauth2.client.autoconfigure.ConditionalOnOAuth2ClientRegistrationProperties;
import org.springframework.boot.security.oauth2.client.autoconfigure.OAuth2ClientProperties;
import org.springframework.boot.security.oauth2.client.autoconfigure.OAuth2ClientPropertiesMapper;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.InMemoryClientRegistrationRepository;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;

import java.text.MessageFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.ResourceBundle;

@Configuration(proxyBeanMethods = false)
@ConditionalOnOAuth2ClientRegistrationProperties
@EnableConfigurationProperties(OAuth2ClientProperties.class)
public class OAuth2ClientRegistrationConfig {

    private static final Logger logger = LoggerFactory.getLogger(OAuth2ClientRegistrationConfig.class);

    @Bean
    InMemoryClientRegistrationRepository clientRegistrationRepository(OAuth2ClientProperties properties) {
        Map<String, ClientRegistration> registrations = new LinkedHashMap<>();
        ResourceBundle messages = ResourceBundle.getBundle("i18n/messages");
        properties.getRegistration().forEach((registrationId, registration) -> {
            OAuth2ClientProperties clientProperties = new OAuth2ClientProperties();
            clientProperties.getRegistration().put(registrationId, registration);
            clientProperties.getProvider().putAll(properties.getProvider());
            try {
                registrations.putAll(new OAuth2ClientPropertiesMapper(clientProperties).asClientRegistrations());
            } catch (IllegalArgumentException exception) {
                if (exception.getCause() instanceof HttpServerErrorException httpServerErrorException) {
                    String providerId = Objects.requireNonNullElse(registration.getProvider(), registrationId);
                    String issuerUri = properties.getProvider().get(providerId).getIssuerUri();
                    logger.error(MessageFormat.format(messages.getString("oidc.discovery.httpError"),
                            registrationId, issuerUri, String.valueOf(httpServerErrorException.getStatusCode().value())));
                } else if (exception.getCause() instanceof ResourceAccessException resourceAccessException) {
                    logger.error(MessageFormat.format(messages.getString("oidc.discovery.connectionError"),
                            registrationId, resourceAccessException.getMessage()), exception);
                } else {
                    throw exception;
                }
            }
        });
        return new InMemoryClientRegistrationRepository(registrations);
    }
}
