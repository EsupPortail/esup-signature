package org.esupportail.esupsignature.service.security.oauth;

import org.esupportail.esupsignature.config.security.oidc.OidcUserProperties;
import org.esupportail.esupsignature.exception.EsupSignatureUserException;
import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContextHolder;
import org.esupportail.esupsignature.repository.UserRepository;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@ConditionalOnProperty(prefix = "security.oidc-user", name = "attributes-enabled", havingValue = "true")
public class OidcAttributeService {

    private final UserRepository users;
    private final OidcUserProperties properties;
    private final MessageSource messages;

    public OidcAttributeService(UserRepository users, OidcUserProperties properties, MessageSource messages) {
        this.users = users;
        this.properties = properties;
        this.messages = messages;
    }

    public boolean supports(String registrationId) {
        OidcUserProperties.Service service = properties.getServices().get(registrationId);
        return properties.isAttributesEnabled() && service != null && !service.getAttributesClaims().isEmpty();
    }

    @Transactional(readOnly = true)
    public void validateIdentity(String eppn, String email) {
        users.findByEmailIgnoreCase(email).ifPresent(user -> {
            if (!eppn.equals(user.getEppn())) {
                throw new EsupSignatureUserException(messages.getMessage("oidc.identityConflict", null,
                        LocaleContextHolder.getLocale()));
            }
        });
    }

    @Transactional(readOnly = true)
    public Map<String, String> getAttributes(String eppn) {
        return users.findByEppn(eppn)
                .map(user -> new LinkedHashMap<>(user.getOidcAttributes()))
                .orElseGet(LinkedHashMap::new);
    }

    @Transactional
    public void updateAttributes(String registrationId, String eppn, Map<String, ?> claims) {
        if (!supports(registrationId)) {
            return;
        }
        Map<String, String> values = new LinkedHashMap<>();
        properties.getServices().get(registrationId).getAttributesClaims().forEach((attribute, claim) -> {
            Object value = claims.get(claim);
            String text = null;
            if (value instanceof String || value instanceof Number || value instanceof Boolean) {
                text = value.toString();
            } else if (value instanceof Collection<?> collection) {
                text = collection.stream().filter(item -> item != null).map(Object::toString).collect(Collectors.joining(","));
            }
            if (text != null && !text.isBlank() && attribute.length() <= 255 && text.length() <= 1000) {
                values.put(attribute, text);
            }
        });
        if (!values.isEmpty()) {
            users.findByEppn(eppn).ifPresent(user -> user.getOidcAttributes().putAll(values));
        }
    }
}
