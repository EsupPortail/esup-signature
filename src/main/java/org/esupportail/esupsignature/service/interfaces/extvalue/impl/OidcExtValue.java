package org.esupportail.esupsignature.service.interfaces.extvalue.impl;

import org.esupportail.esupsignature.entity.SignRequest;
import org.esupportail.esupsignature.entity.User;
import org.esupportail.esupsignature.service.interfaces.extvalue.ExtValue;
import org.esupportail.esupsignature.service.security.oauth.OidcAttributeService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
@ConditionalOnProperty(prefix = "security.oidc-user", name = "attributes-enabled", havingValue = "true")
public class OidcExtValue implements ExtValue {

    private final OidcAttributeService users;

    public OidcExtValue(OidcAttributeService users) {
        this.users = users;
    }

    @Override
    public String getName() { return "oidc"; }

    @Override
    public String getValueByName(String name, User user, SignRequest signRequest) {
        Object value = initValues(user, signRequest).get(name);
        if (value != null) {
            return value.toString();
        }
        return "";
    }

    @Override
    public List<Map<String, Object>> search(String searchType, String searchString, String searchReturn) {
        return List.of();
    }

    @Override
    public Map<String, Object> initValues(User user, SignRequest signRequest) {
        if (user != null) {
            return new LinkedHashMap<>(users.getAttributes(user.getEppn()));
        }
        return Map.of();
    }
}
