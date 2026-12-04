package org.esupportail.esupsignature.service.interfaces.extvalue;

import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class ExtValueService {

	private final List<ExtValue> extValues;

	public ExtValueService(List<ExtValue> extValues) {
		this.extValues = extValues;
	}

	public List<ExtValue> getExtValues() {
		return extValues;
	}

	public ExtValue getExtValueServiceByName(String name) {
		for(ExtValue extValue : extValues ) {
			if(extValue.getName().equals(name)) {
				return extValue;
			}
		}
		return null;
	}
	
	public ExtValue getExtValueServiceByClassName(String className) {
		for(ExtValue extValue : extValues ) {
			if(extValue.getClass().getSimpleName().equals(className)) {
				return extValue;
			}
		}
		return null;
	}
	
}
