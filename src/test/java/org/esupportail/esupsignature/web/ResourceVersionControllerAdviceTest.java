package org.esupportail.esupsignature.web;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.info.BuildProperties;

import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ResourceVersionControllerAdviceTest {

    @Test
    void resourceVersionUsesBuildIdentifierInsteadOfApplicationVersion() {
        Properties properties = new Properties();
        properties.setProperty("version", "2.0.0-SNAPSHOT");
        properties.setProperty("resource-version", "2.0.0-SNAPSHOT-20261206183000123");
        ObjectProvider<BuildProperties> buildPropertiesProvider = mock(ObjectProvider.class);
        when(buildPropertiesProvider.getIfAvailable()).thenReturn(new BuildProperties(properties));

        ResourceVersionControllerAdvice advice = new ResourceVersionControllerAdvice(buildPropertiesProvider);

        assertThat(advice.resourceVersion()).isEqualTo("2.0.0-SNAPSHOT-20261206183000123");
    }

    @Test
    void missingBuildMetadataUsesDevelopmentFallback() {
        ObjectProvider<BuildProperties> buildPropertiesProvider = mock(ObjectProvider.class);

        assertThat(new ResourceVersionControllerAdvice(buildPropertiesProvider).resourceVersion()).isEqualTo("dev");
    }
}
