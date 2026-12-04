package org.esupportail.esupsignature.service.ldap;

import org.esupportail.esupsignature.config.ldap.LdapProperties;
import org.esupportail.esupsignature.service.ldap.entry.PersonLdap;
import org.esupportail.esupsignature.service.ldap.mapper.PersonLdapAttributesMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.ldap.core.LdapTemplate;
import org.springframework.ldap.query.LdapQuery;
import org.springframework.ldap.query.LdapQueryBuilder;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.text.MessageFormat;
import java.util.Arrays;
import java.util.ArrayList;
import java.util.List;

@Service
@ConditionalOnProperty({"spring.ldap.base"})
public class LdapPersonService {

    private static final Logger logger = LoggerFactory.getLogger(LdapPersonService.class);

    private final LdapProperties ldapProperties;
    private final LdapTemplate ldapTemplate;

    public LdapPersonService(LdapProperties ldapProperties, LdapTemplate ldapTemplate) {
        this.ldapProperties = ldapProperties;
        this.ldapTemplate = ldapTemplate;
    }

    public List<PersonLdap> search(String searchString) {
        String formattedFilter = MessageFormat.format(ldapProperties.getUsersSearchFilter(), (Object[]) new String[] { searchString });
        logger.debug("search PersonLdap with : " + formattedFilter);
        return launchLdapQuery(formattedFilter);
    }

    public List<PersonLdap> getPersonLdapByEppn(String eppn) {
        return getPersonLdapByEppn(eppn, List.of());
    }

    public List<PersonLdap> getPersonLdapByEppn(String eppn, List<String> additionalAttributes) {
        String formattedFilter = MessageFormat.format(ldapProperties.getUserEppnSearchFilter(), (Object[]) new String[] { eppn });
        logger.debug("search PersonLdap by eppn : " + formattedFilter);
        return launchLdapQuery(formattedFilter, additionalAttributes);
    }

    public List<PersonLdap> getPersonLdapByMail(String mail) {
        String formattedFilter = MessageFormat.format(ldapProperties.getUserMailSearchFilter(), (Object[]) new String[] { mail });
        logger.debug("search PersonLdap by mail : " + formattedFilter);
        return launchLdapQuery(formattedFilter);
    }

    private List<PersonLdap> launchLdapQuery(String formattedFilter) {
        return launchLdapQuery(formattedFilter, List.of());
    }

    private List<PersonLdap> launchLdapQuery(String formattedFilter, List<String> additionalAttributes) {
        List<String> attributes = new ArrayList<>(ldapProperties.getCustomAttributes());
        for (String attribute : additionalAttributes) {
            if (StringUtils.hasText(attribute) && !attributes.contains(attribute)) {
                attributes.add(attribute);
            }
        }
        StringBuilder objectClasses = new StringBuilder();
        for(String objectClass : ldapProperties.getUserObjectClasses()) {
            objectClasses.append("(objectClass=").append(objectClass).append(")");
        }
        if(StringUtils.hasText(objectClasses)) {
            formattedFilter = "(&(|" + objectClasses + ")" + formattedFilter + ")";
        } else {
            logger.debug("no userObjectClasses found");
        }
        LdapQuery ldapQuery = LdapQueryBuilder.query().countLimit(20).base(ldapProperties.getSearchBase()).filter(formattedFilter);
        logQuery(ldapQuery);
        return ldapTemplate.search(ldapQuery, new PersonLdapAttributesMapper(attributes));
    }

    private void logQuery(LdapQuery ldapQuery) {
        String queryStringBuilder = "Base: " + ldapQuery.base() + ", " +
                "Filtre: " + ldapQuery.filter().encode() + ", " +
                "Attributs: " + Arrays.toString(ldapQuery.attributes()) + ", ";
        logger.debug("person : " + queryStringBuilder);
    }
}