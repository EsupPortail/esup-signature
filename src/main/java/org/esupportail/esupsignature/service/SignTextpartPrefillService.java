package org.esupportail.esupsignature.service;

import jakarta.annotation.PostConstruct;
import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.config.SignTextpartPrefillProperties;
import org.esupportail.esupsignature.dto.ui.global.SignTextpartPrefillDto;
import org.esupportail.esupsignature.entity.User;
import org.esupportail.esupsignature.repository.UserRepository;
import org.esupportail.esupsignature.service.ldap.LdapPersonService;
import org.esupportail.esupsignature.service.ldap.entry.PersonLdap;
import org.esupportail.esupsignature.service.security.oauth.OidcAttributeService;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class SignTextpartPrefillService {
    public static final String CUSTOM_PROPERTY_PREFIX = "custom:";

    private final GlobalProperties globalProperties;
    private final UserRepository userRepository;
    private final ObjectProvider<LdapPersonService> ldapPersonServiceObjectProvider;
    private final ObjectProvider<OidcAttributeService> oidcAttributeServiceObjectProvider;
    private final MessageSource messageSource;

    public SignTextpartPrefillService(GlobalProperties globalProperties, UserRepository userRepository,
            ObjectProvider<LdapPersonService> ldapPersonServiceObjectProvider,
            ObjectProvider<OidcAttributeService> oidcAttributeServiceObjectProvider, MessageSource messageSource) {
        this.globalProperties = globalProperties;
        this.userRepository = userRepository;
        this.ldapPersonServiceObjectProvider = ldapPersonServiceObjectProvider;
        this.oidcAttributeServiceObjectProvider = oidcAttributeServiceObjectProvider;
        this.messageSource = messageSource;
    }

    @PostConstruct
    public void validateConfiguration() {
        globalProperties.getSignTextpartPrefill().forEach((key, config) -> {
            if (key.length() > 255 || !key.matches("[a-zA-Z][a-zA-Z0-9-]*") || config == null || config.getSource() == null
                    || !StringUtils.hasText(config.getLabelKey())
                    || (config.getSource() != SignTextpartPrefillProperties.Source.none
                        && !StringUtils.hasText(config.getAttribute()))
                    || (config.isProfileFallbackEnabled() && !StringUtils.hasText(config.getProfileLabelKey()))) {
                throw new IllegalArgumentException("signature.textpart.prefill.invalidConfig: " + key);
            }
            if (config.getSource() == SignTextpartPrefillProperties.Source.ldap
                    && ldapPersonServiceObjectProvider.getIfAvailable() == null) {
                throw new IllegalArgumentException(messageSource.getMessage("signature.textpart.prefill.ldap.unavailable",
                        new Object[] {key}, LocaleContextHolder.getLocale()));
            }
            if (config.getSource() == SignTextpartPrefillProperties.Source.oidc && oidcAttributeServiceObjectProvider.getIfAvailable() == null) {
                throw new IllegalArgumentException("signature.textpart.prefill.invalidOidcConfig: " + key);
            }
        });
    }

    @Transactional(readOnly = true)
    public Map<String, SignTextpartPrefillDto> resolve(String eppn) {
        Map<String, SignTextpartPrefillDto> results = new LinkedHashMap<>();
        if (!StringUtils.hasText(eppn)) {
            return results;
        }
        User user = userRepository.findByEppn(eppn).orElseThrow();
        globalProperties.getSignTextpartPrefill().forEach((key, config) -> {
            SignTextpartPrefillDto result = new SignTextpartPrefillDto();
            result.setId(key);
            String labelKey = config.getLabelKey();
            if (StringUtils.hasText(config.getProfileLabelKey())) {
                labelKey = config.getProfileLabelKey();
            }
            result.setLabel(messageSource.getMessage(labelKey, null, labelKey, LocaleContextHolder.getLocale()));
            result.setProfileFallbackEnabled(config.isProfileFallbackEnabled());
            try {
                String institutional = resolveInstitutional(eppn, config);
                result.setAvailable(true);
                result.setValue(institutional);
                result.setEditable(config.isProfileFallbackEnabled()
                        && !StringUtils.hasText(institutional));
                if (result.isEditable()) {
                    result.setValue(user.getPersonalProperties().get(key));
                }
            } catch (DataAccessException | IllegalStateException exception) {
                // An unavailable or ambiguous source must never unlock the personal fallback.
                result.setAvailable(false);
            }
            results.put(key, result);
        });
        user.getPersonalProperties().forEach((key, value) -> {
            if (key.startsWith(CUSTOM_PROPERTY_PREFIX) && StringUtils.hasText(key.substring(CUSTOM_PROPERTY_PREFIX.length()))) {
                SignTextpartPrefillDto result = new SignTextpartPrefillDto();
                result.setId("custom_" + Base64.getUrlEncoder().withoutPadding().encodeToString(key.getBytes(StandardCharsets.UTF_8)));
                result.setLabel(key.substring(CUSTOM_PROPERTY_PREFIX.length()));
                result.setValue(value);
                result.setAvailable(true);
                result.setEditable(true);
                result.setProfileFallbackEnabled(true);
                results.put(key, result);
            }
        });
        return results;
    }

    private String resolveInstitutional(String eppn, SignTextpartPrefillProperties config) {
        if (config.getSource() == SignTextpartPrefillProperties.Source.ldap) {
            LdapPersonService ldapPersonService = ldapPersonServiceObjectProvider.getIfAvailable();
            if (ldapPersonService == null) {
                throw new IllegalStateException();
            }
            List<PersonLdap> people;
            if (new PersonLdap().getAttributes().containsKey(config.getAttribute())) {
                people = ldapPersonService.getPersonLdapByEppn(eppn);
            } else {
                people = ldapPersonService.getPersonLdapByEppn(eppn, List.of(config.getAttribute()));
            }
            if (people.size() > 1) {
                throw new IllegalStateException();
            }
            if (people.isEmpty()) {
                return null;
            }
            Map<String, Object> attributes = people.getFirst().getAttributes();
            if (!attributes.containsKey(config.getAttribute())) {
                throw new IllegalStateException();
            }
            Object attributeValue = attributes.get(config.getAttribute());
            Collection<?> values = List.of();
            if (attributeValue instanceof Collection<?> collection) {
                values = collection;
            } else if (attributeValue != null) {
                values = List.of(attributeValue);
            }
            List<String> nonBlank = values.stream().filter(item -> item != null).map(Object::toString)
                    .filter(StringUtils::hasText).map(String::trim).distinct().toList();
            if (nonBlank.size() > 1 || nonBlank.stream().anyMatch(value -> value.contains("\n") || value.contains("\r"))) {
                throw new IllegalStateException();
            }
            if (!nonBlank.isEmpty()) {
                return nonBlank.getFirst();
            }
        } else if (config.getSource() == SignTextpartPrefillProperties.Source.oidc) {
            OidcAttributeService oidcAttributeService = oidcAttributeServiceObjectProvider.getIfAvailable();
            if (oidcAttributeService == null) {
                throw new IllegalStateException();
            }
            String value = oidcAttributeService.getAttributes(eppn).get(config.getAttribute());
            // Persisted OIDC collections are comma-separated; do not pick an arbitrary value.
            if (value != null && (value.contains(",") || value.contains("\n") || value.contains("\r"))) {
                throw new IllegalStateException();
            }
            if (StringUtils.hasText(value)) {
                return value.trim();
            }
        }
        return null;
    }

    @Transactional
    public void updatePersonalPropertiesTable(String eppn, Map<String, String> submittedProperties,
                                              List<String> newLabels, List<String> newValues) {
        if (newLabels.size() != newValues.size()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    messageSource.getMessage("user.properties.custom.value.required", null, LocaleContextHolder.getLocale()));
        }
        Map<String, String> changes = new LinkedHashMap<>(submittedProperties);
        for (int index = 0; index < newLabels.size(); index++) {
            String label = newLabels.get(index).trim();
            String value = newValues.get(index);
            if (!StringUtils.hasText(value)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        messageSource.getMessage("user.properties.custom.value.required", null, LocaleContextHolder.getLocale()));
            }
            changes.put(CUSTOM_PROPERTY_PREFIX + label, value);
        }
        updatePersonalProperties(eppn, changes);
    }

    @Transactional
    public void updatePersonalProperties(String eppn, Map<String, String> submittedProperties) {
        Map<String, String> changes = new LinkedHashMap<>(submittedProperties);
        if (changes.isEmpty()) {
            return;
        }
        Map<String, SignTextpartPrefillDto> resolvedProperties = resolve(eppn);
        Map<String, String> updates = new LinkedHashMap<>();
        changes.forEach((key, value) -> {
            SignTextpartPrefillDto resolved = resolvedProperties.get(key);
            if (key.startsWith(CUSTOM_PROPERTY_PREFIX)) {
                String label = key.substring(CUSTOM_PROPERTY_PREFIX.length());
                if (key.length() > 255 || !StringUtils.hasText(label) || !label.equals(label.trim())
                        || label.chars().anyMatch(Character::isISOControl)) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                            messageSource.getMessage("user.properties.custom.invalid.label", null, LocaleContextHolder.getLocale()));
                }
                if (resolved == null && !StringUtils.hasText(value)) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                            messageSource.getMessage("user.properties.custom.value.required", null, LocaleContextHolder.getLocale()));
                }
            } else if (resolved == null || !resolved.isEditable()) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                        messageSource.getMessage("signature.textpart.prefill.profile.locked", null, LocaleContextHolder.getLocale()));
            }
            if (value == null || value.length() > 255 || value.contains("\n") || value.contains("\r")) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        messageSource.getMessage("signature.textpart.prefill.invalid.value", null, LocaleContextHolder.getLocale()));
            }
            updates.put(key, value.trim());
        });
        User user = userRepository.findByEppn(eppn).orElseThrow();
        updates.forEach((key, value) -> {
            if (value.isEmpty()) {
                user.getPersonalProperties().remove(key);
            } else {
                user.getPersonalProperties().put(key, value);
            }
        });
    }
}
