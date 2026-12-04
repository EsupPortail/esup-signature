package org.esupportail.esupsignature.sedaexporter;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("seda-exporter")
public record SedaExporterProperties(
        String apiKey
) {
}
