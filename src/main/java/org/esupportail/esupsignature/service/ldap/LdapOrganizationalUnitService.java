package org.esupportail.esupsignature.service.ldap;

import org.esupportail.esupsignature.config.ldap.LdapProperties;
import org.esupportail.esupsignature.service.ldap.entry.OrganizationalUnitLdap;
import org.esupportail.esupsignature.service.ldap.mapper.OrganizationalUnitLdapAttributesMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.ldap.core.LdapTemplate;
import org.springframework.ldap.query.LdapQuery;
import org.springframework.ldap.query.LdapQueryBuilder;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.text.MessageFormat;
import java.util.ArrayList;
import java.util.List;

@Service
@ConditionalOnProperty(prefix = "spring.ldap", name = "base")
public class LdapOrganizationalUnitService {

    private static final Logger logger = LoggerFactory.getLogger(LdapOrganizationalUnitService.class);

    private final LdapProperties ldapProperties;
    private final LdapTemplate ldapTemplate;

    public LdapOrganizationalUnitService(LdapProperties ldapProperties, LdapTemplate ldapTemplate) {
        this.ldapProperties = ldapProperties;
        this.ldapTemplate = ldapTemplate;
    }

    public List<OrganizationalUnitLdap> getOrganizationalUnitLdaps(String supannCodeEntite) {
        if(StringUtils.hasText(supannCodeEntite) && StringUtils.hasText(ldapProperties.getOuSearchFilter())) {
            String formattedFilter = MessageFormat.format(ldapProperties.getOuSearchFilter(), (Object[]) new String[]{supannCodeEntite});
            StringBuilder objectClasses = new StringBuilder();
            for (String objectClass : ldapProperties.getOuObjectClasses()) {
                objectClasses.append("(objectClass=").append(objectClass).append(")");
            }
            if(StringUtils.hasText(objectClasses)) {
                formattedFilter = "(&(|" + objectClasses + ")" + formattedFilter + ")";
            } else {
                logger.debug("no ouSearchFilter found");
            }
            logger.debug("search OrganizationalUnit by mail : " + formattedFilter);
            LdapQuery ldapQuery;
            if(StringUtils.hasText(ldapProperties.getOuSearchBase())) {
                ldapQuery = LdapQueryBuilder.query().base(ldapProperties.getOuSearchBase()).countLimit(20).filter(formattedFilter);
            } else {
                ldapQuery = LdapQueryBuilder.query().countLimit(20).filter(formattedFilter);
            }
            return ldapTemplate.search(ldapQuery, new OrganizationalUnitLdapAttributesMapper());
        }
        return new ArrayList<>();
    }

    public OrganizationalUnitLdap getOrganizationalUnitLdap(String supannCodeEntite) {
        List<OrganizationalUnitLdap> organizationalUnitLdap = getOrganizationalUnitLdaps(supannCodeEntite);
        if(!organizationalUnitLdap.isEmpty()) {
            return organizationalUnitLdap.get(0);
        }
        return null;
    }

}
