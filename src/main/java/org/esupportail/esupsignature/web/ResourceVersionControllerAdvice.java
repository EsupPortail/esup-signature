package org.esupportail.esupsignature.web;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.info.BuildProperties;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

@ControllerAdvice
public class ResourceVersionControllerAdvice {

    private final ObjectProvider<BuildProperties> buildPropertiesProvider;

    public ResourceVersionControllerAdvice(ObjectProvider<BuildProperties> buildPropertiesProvider) {
        this.buildPropertiesProvider = buildPropertiesProvider;
    }

    @ModelAttribute("resourceVersion")
    public String resourceVersion() {
        BuildProperties buildProperties = buildPropertiesProvider.getIfAvailable();
        if (buildProperties != null && buildProperties.get("resource-version") != null) {
            return buildProperties.get("resource-version");
        }
        return "dev";
    }
}
