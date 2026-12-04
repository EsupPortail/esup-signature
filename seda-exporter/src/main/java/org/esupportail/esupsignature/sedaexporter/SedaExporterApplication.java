package org.esupportail.esupsignature.sedaexporter;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class SedaExporterApplication {

    public static void main(String[] args) {
        SpringApplication.run(SedaExporterApplication.class, args);
    }
}
