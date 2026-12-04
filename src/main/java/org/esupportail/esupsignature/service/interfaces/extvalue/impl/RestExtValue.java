package org.esupportail.esupsignature.service.interfaces.extvalue.impl;

import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.entity.SignRequest;
import org.esupportail.esupsignature.entity.User;
import org.esupportail.esupsignature.service.interfaces.extvalue.ExtValue;
import org.esupportail.esupsignature.service.utils.HttpAcceptUtils;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.DefaultResponseErrorHandler;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.DefaultUriBuilderFactory;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Component
@ConditionalOnProperty("global.rest-ext-value-url")
public class RestExtValue implements ExtValue {

	private final GlobalProperties globalProperties;

	public RestExtValue(GlobalProperties globalProperties) {
		this.globalProperties = globalProperties;
	}

	@Override
	public String getValueByName(String name, User user, SignRequest signRequest) {
		return initValues(user, signRequest).get(name).toString();
	}

	@Override
	public List<Map<String, Object>> search(String searchType, String searchString, String searchReturn) {
		return null;
	}

	@Override
	public String getName() {
		return "rest";
	}

	@Override
	public Map<String, Object> initValues(User user, SignRequest signRequest) {
		DefaultUriBuilderFactory defaultUriBuilderFactory = new DefaultUriBuilderFactory();
		defaultUriBuilderFactory.setEncodingMode(DefaultUriBuilderFactory.EncodingMode.URI_COMPONENT);
		RestClient restClient = RestClient.builder()
		        .uriBuilderFactory(defaultUriBuilderFactory)
		        .requestFactory(new SimpleClientHttpRequestFactory())
		        .defaultStatusHandler(new DefaultResponseErrorHandler())
		        .build();
		LinkedMultiValueMap<String, String> map = new LinkedMultiValueMap<>();
		map.add("eppn", user.getEppn());
		if(signRequest != null) {
			map.add("signRequestId", String.valueOf(signRequest.getId()));
		}
		return restClient.post().uri(globalProperties.getRestExtValueUrl())
		        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
		        .body(map)
		        .accept(HttpAcceptUtils.forResponseType(HashMap.class))
		        .retrieve().body(HashMap.class);
	}

}
