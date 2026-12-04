package org.esupportail.esupsignature.service.ldap;

import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.config.ldap.LdapProperties;
import org.esupportail.esupsignature.entity.Config;
import org.esupportail.esupsignature.exception.EsupSignatureRuntimeException;
import org.esupportail.esupsignature.repository.ConfigRepository;
import org.esupportail.esupsignature.service.security.GroupService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.ldap.InvalidSearchFilterException;
import org.springframework.ldap.core.ContextMapper;
import org.springframework.ldap.core.DirContextAdapter;
import org.springframework.ldap.core.LdapTemplate;
import org.springframework.ldap.query.LdapQuery;
import org.springframework.ldap.query.LdapQueryBuilder;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.text.MessageFormat;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Service
@ConditionalOnProperty({"spring.ldap.base"})
public class LdapGroupService implements GroupService {

    private static final Logger logger = LoggerFactory.getLogger(LdapGroupService.class);

    Map<String, String> ldapFiltersGroups = new HashMap<>();

    private final LdapProperties ldapProperties;
    private final GlobalProperties globalProperties;
    private final ConfigRepository configRepository;
    private final LdapTemplate ldapTemplate;

    public LdapGroupService(LdapProperties ldapProperties, GlobalProperties globalProperties, ConfigRepository configRepository,
                            LdapTemplate ldapTemplate) {
        this.ldapProperties = ldapProperties;
        this.globalProperties = globalProperties;
        this.configRepository = configRepository;
        this.ldapTemplate = ldapTemplate;
    }

    @Transactional
    @EventListener(ApplicationReadyEvent.class)
    public void loadLdapFiltersGroups() {
        ldapFiltersGroups.clear();
        for(Map.Entry<String, String> entry : ldapProperties.getMappingFiltersGroups().entrySet()) {
            if(validateGroupName(entry.getKey(), "ldap.mapping-filters-groups")) {
                ldapFiltersGroups.put(entry.getValue(), entry.getKey());
            }
        }
        Iterator<Config> configs = configRepository.findAll().iterator();
        if(configs.hasNext()) {
            for(Map.Entry<String, String> entry : configs.next().getMappingFiltersGroups().entrySet()) {
                if(validateGroupName(entry.getKey(), "config_mapping_filters_groups")) {
                    ldapFiltersGroups.put(entry.getValue(), entry.getKey());
                }
            }
        }
    }

    private boolean validateGroupName(String groupName, String source) {
        if(groupName != null && groupName.trim().endsWith(":")) {
            logger.error("Invalid group name [{}] in {}: the trailing ':' is YAML syntax and must not be part of the group name",
                    groupName, source);
            return false;
        }
        return true;
    }

    public Map<String, String> getLdapFiltersGroups() {
        return ldapFiltersGroups;
    }

    @Override
    public List<Map.Entry<String, String>> getAllGroupsStartWith(String search) {
        List<Map.Entry<String, String>> groups = new ArrayList<>();
        logger.debug("search groups by name");
        if(ldapProperties.getAllGroupsSearchFilter() != null) {
            String formattedFilter = MessageFormat.format(ldapProperties.getAllGroupsSearchFilter(), search);
            StringBuilder objectClasses = new StringBuilder();
            for(String objectClass : ldapProperties.getGroupObjectClasses()) {
                objectClasses.append("(objectClass=").append(objectClass).append(")");
            }
            if(StringUtils.hasText(objectClasses)) {
                formattedFilter = "(&(|" + objectClasses + ")(" + formattedFilter + "))";
            } else {
                logger.debug("no allGroupsSearchFilter found");
            }
            logger.debug(formattedFilter);
            if(ldapProperties.getGroupSearchBase() != null) {
            groups = ldapTemplate.search(LdapQueryBuilder.query().attributes("cn", "description").base(ldapProperties.getGroupSearchBase()).filter(formattedFilter),
                    (ContextMapper<Map.Entry<String, String>>) ctx -> {
                        DirContextAdapter searchResultContext = (DirContextAdapter) ctx;
                        return new AbstractMap.SimpleEntry<>(searchResultContext.getStringAttribute("cn"), searchResultContext.getStringAttribute("description"));
                    });
            }
        }
        return groups;
    }

    public List<String> getAllPrefixGroups(String search) {
        if(!StringUtils.hasText(ldapProperties.getGroupSearchBase())) return new ArrayList<>();
        return ldapTemplate.search(LdapQueryBuilder.query().attributes("cn", "description").base(ldapProperties.getGroupSearchBase()).filter("cn=" + search.replace("(\\w*)", "") + "*"),
                (ContextMapper<Map.Entry<String, String>>) ctx -> {
                    DirContextAdapter searchResultContext = (DirContextAdapter) ctx;
                    return new AbstractMap.SimpleEntry<>(searchResultContext.getStringAttribute("cn"), searchResultContext.getStringAttribute("description"));
                }).stream().map(Map.Entry::getKey).collect(Collectors.toList());
    }

    @Override
    public List<String> getGroupsOfUser(String username) {
        String formattedFilter = MessageFormat.format(ldapProperties.getEppnLeftPartSearchFilter(), (Object[]) new String[] { username });
        logger.debug("search GroupLdap with : " + formattedFilter);
        List<String> dns;
        try {
            dns = ldapTemplate.search((LdapQueryBuilder.query().base(ldapProperties.getSearchBase()))
                    .attributes("dn")
                    .filter(formattedFilter),
            (ContextMapper<String>) ctx -> {
                DirContextAdapter searchResultContext = (DirContextAdapter) ctx;
                return searchResultContext.getNameInNamespace();
            });
        } catch (InvalidSearchFilterException e) {
            throw invalidLdapFilterException(
                    "ldap.eppn-left-part-search-filter",
                    ldapProperties.getEppnLeftPartSearchFilter(),
                    formattedFilter,
                    username,
                    "Ce filtre sert a retrouver le DN de l'utilisateur avant la recherche de ses groupes.",
                    e);
        }
        List<String> groups = new ArrayList<>();
        if(!dns.isEmpty()) {
            LdapQuery groupSearchQuery;
            try {
                String userDn = dns.get(0);
                String formattedGroupSearchFilter = MessageFormat.format(ldapProperties.getGroupSearchFilter(), userDn, username);
                groupSearchQuery = LdapQueryBuilder.query().attributes("cn").base(ldapProperties.getGroupSearchBase()).filter(formattedGroupSearchFilter);
                logQuery(groupSearchQuery);
                groups = ldapTemplate.search(groupSearchQuery, (ContextMapper<String>) ctx -> {
                    DirContextAdapter searchResultContext = (DirContextAdapter) ctx;
                    return searchResultContext.getStringAttribute("cn");
                });
            } catch (InvalidSearchFilterException e) {
                String userDn = dns.get(0);
                String formattedGroupSearchFilter = MessageFormat.format(ldapProperties.getGroupSearchFilter(), userDn, username);
                throw invalidLdapFilterException(
                        "ldap.group-search-filter",
                        ldapProperties.getGroupSearchFilter(),
                        formattedGroupSearchFilter,
                        username,
                        "Ce filtre sert a rechercher les groupes de l'utilisateur. Le parametre {0} vaut le DN utilisateur [" + userDn + "] et {1} vaut le login.",
                        e);
            } catch (Exception e) {
                logger.warn(e.getMessage(), e);
            }
        }
        for (String ldapFilter : ldapFiltersGroups.keySet()) {
            try {
                String hardcodedFilter = MessageFormat.format(ldapProperties.getMemberSearchFilter(), username, ldapFilter);
                List<String> filterDns = ldapTemplate.search(
                        LdapQueryBuilder.query()
                                .base(ldapProperties.getSearchBase())
                                .attributes("dn")
                                .filter(hardcodedFilter),
                        (ContextMapper<String>) ctx -> {
                            DirContextAdapter searchResultContext = (DirContextAdapter) ctx;
                            return searchResultContext.getNameInNamespace();
                        });
                if (!filterDns.isEmpty()) {
                    groups.add(ldapFiltersGroups.get(ldapFilter));
                }
            } catch (InvalidSearchFilterException e) {
                String hardcodedFilter = MessageFormat.format(ldapProperties.getMemberSearchFilter(), username, ldapFilter);
                throw invalidLdapFilterException(
                        "ldap.member-search-filter / ldap.mapping-filters-groups",
                        ldapProperties.getMemberSearchFilter(),
                        hardcodedFilter,
                        username,
                        "Le mapping concerne le groupe [" + ldapFiltersGroups.get(ldapFilter) + "] avec le filtre LDAP [" + ldapFilter + "]. "
                                + "Verifier que la valeur du mapping est bien un filtre LDAP entre parentheses, par exemple (eduPersonAffiliation=staff), "
                                + "et non un nom de groupe ou un role.",
                        e);
            } catch (Exception e) {
                logger.warn(e.getMessage(), e);
            }
        }
        return groups;
    }

    public void addLdapRoles(Set<GrantedAuthority> grantedAuthorities, List<String> ldapGroups, String groupPrefixRoleName, Map<String, String> mappingGroupesRoles) {
        for(String groupName : ldapGroups) {
            if(groupName != null) {
                Matcher m = Pattern.compile(groupPrefixRoleName).matcher(groupName);
                if (mappingGroupesRoles != null && mappingGroupesRoles.containsKey(groupName)) {
                    grantedAuthorities.add(new SimpleGrantedAuthority(mappingGroupesRoles.get(groupName)));
                } else if (m.matches()) {
                    grantedAuthorities.add(new SimpleGrantedAuthority("ROLE_" + m.group(1).toUpperCase()));
                }
            }
        }
    }

    @Override
    public List<String> getMembers(String groupName) throws EsupSignatureRuntimeException {
        List<String> eppns = new ArrayList<>();
        String groupCn;
        List<Map.Entry<String, String>> group = getAllGroupsStartWith(groupName);
        if(group.size() == 1 ) {
            groupCn = group.stream().map(Map.Entry::getKey).toList().get(0);
        } else if (group.size() > 1) {
            groupCn = groupName;
        } else {
            return eppns;
        }
        logger.debug("getMembers of : " + groupCn);
        if (ldapProperties.getMembersOfGroupSearchFilter() != null) {
            String formattedFilter = MessageFormat.format(ldapProperties.getMembersOfGroupSearchFilter(), groupCn);
            logger.info("getMembers query : " + formattedFilter);
            eppns = ldapTemplate.search(ldapProperties.getSearchBase(), formattedFilter, (ContextMapper<String>) ctx -> {
                DirContextAdapter searchResultContext = (DirContextAdapter) ctx;
                String mail = searchResultContext.getStringAttribute("mail");
                if(StringUtils.hasText(mail)) {
                    return searchResultContext.getStringAttribute("mail");
                } else {
                    return searchResultContext.getStringAttribute("cn");
                }
            });
        }
        if(!group.isEmpty() && eppns.isEmpty()) {
            logger.warn("empty group " + groupCn);
            throw new EsupSignatureRuntimeException("empty group " + groupCn);
        }
        return eppns;
    }

    public String getDomain() {
        return globalProperties.getDomain();
    }

    private void logQuery(LdapQuery ldapQuery) {
        String queryStringBuilder = "Base: " + ldapQuery.base() + ", " +
                "Filtre: " + ldapQuery.filter().encode() + ", " +
                "Attributs: " + Arrays.toString(ldapQuery.attributes()) + ", ";
        logger.debug("group : " + queryStringBuilder);
    }

    private EsupSignatureRuntimeException invalidLdapFilterException(String configurationKey,
                                                                     String filterTemplate,
                                                                     String formattedFilter,
                                                                     String username,
                                                                     String context,
                                                                     InvalidSearchFilterException e) {
        return new EsupSignatureRuntimeException(
                "Configuration LDAP invalide pour [" + configurationKey + "]. "
                        + "Filtre genere [" + formattedFilter + "]. "
                        + "Template configure [" + filterTemplate + "]. "
                        + "Utilisateur [" + username + "]. "
                        + context + " "
                        + "Cause LDAP: " + e.getMessage(),
                e);
    }
}
