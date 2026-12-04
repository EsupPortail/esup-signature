package org.esupportail.esupsignature.service.security;

import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.config.security.WebSecurityProperties;
import org.esupportail.esupsignature.entity.Config;
import org.esupportail.esupsignature.repository.ConfigRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.expression.EvaluationContext;
import org.springframework.expression.Expression;
import org.springframework.expression.ExpressionParser;
import org.springframework.expression.spel.standard.SpelExpressionParser;
import org.springframework.expression.spel.support.StandardEvaluationContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.stream.Collectors;

@Service
public class SpelGroupService implements GroupService {

    private final Map<String, String> groups4eppnSpel = new HashMap<>();
    private final GlobalProperties globalProperties;
    private final WebSecurityProperties webSecurityProperties;
    private final ConfigRepository configRepository;

	public SpelGroupService(GlobalProperties globalProperties, WebSecurityProperties webSecurityProperties, ConfigRepository configRepository) {
		this.globalProperties = globalProperties;
        this.webSecurityProperties = webSecurityProperties;
        this.configRepository = configRepository;
    }

    @Transactional
    public synchronized void initGroupMappingSpel() {
        groups4eppnSpel.clear();
        Optional.ofNullable(webSecurityProperties.getGroupMappingSpel())
                .ifPresent(groups4eppnSpel::putAll);
        Iterator<Config> config = configRepository.findAll().iterator();
        if(config.hasNext()) {
            Optional.ofNullable(config.next())
                    .map(Config::getGroupMappingSpel)
                    .ifPresent(groups4eppnSpel::putAll);
        }
    }

    public synchronized Map<String, String> getGroups4eppnSpel() {
        return new HashMap<>(groups4eppnSpel);
    }

    @Override
	public List<Map.Entry<String, String>> getAllGroupsStartWith(String search) {
		return null;
	}

	@Override
	public List<String> getGroupsOfUser(String userName) {
		String eppn;
		if(!userName.contains("@")) {
			eppn = userName + "@" + globalProperties.getDomain();
		} else {
			eppn = userName;
		}
		List<String> groups = new ArrayList<>();
		for(String groupName: groups4eppnSpel.keySet()) {
			String expression = groups4eppnSpel.get(groupName);
			ExpressionParser parser = new SpelExpressionParser();
			Expression exp = parser.parseExpression(expression);
			EvaluationContext context = new StandardEvaluationContext();
			context.setVariable("eppn", eppn);
			Boolean value = (Boolean) exp.getValue(context);
			if(Boolean.TRUE.equals(value)) {
				groups.add(groupName);
			}
		}		
		return groups.stream().sorted(Comparator.naturalOrder()).collect(Collectors.toList());
	}

	@Override
	public List<String> getMembers(String groupName) {
		return null;
	}

}