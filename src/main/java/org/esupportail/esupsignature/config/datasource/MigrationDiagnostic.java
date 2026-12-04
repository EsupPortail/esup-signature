package org.esupportail.esupsignature.config.datasource;

import org.springframework.boot.context.config.ConfigDataEnvironmentPostProcessor;
import org.springframework.core.env.SimpleCommandLinePropertySource;
import org.springframework.core.env.StandardEnvironment;

import java.sql.Connection;
import java.sql.DriverManager;
import java.util.Properties;

/** Runs without Spring, Hibernate, Flyway initialization or application schedulers. */
public final class MigrationDiagnostic {
    private MigrationDiagnostic() {
    }

    public static void main(String[] args) throws Exception {
        StandardEnvironment standardEnvironment = new StandardEnvironment();
        standardEnvironment.getPropertySources().addFirst(new SimpleCommandLinePropertySource(args));
        // Never silently fall back to a packaged developer database during a build.
        if (standardEnvironment.containsProperty("spring.config.location")) {
            ConfigDataEnvironmentPostProcessor.applyTo(standardEnvironment);
        }
        String url = connectionProperty(standardEnvironment, "ESUP_MIGRATION_JDBC_URL", "spring.datasource.url");
        if (url == null || !url.startsWith("jdbc:postgresql:")) {
            throw new IllegalArgumentException(MigrationPrecheck.message("url"));
        }
        Properties properties = new Properties();
        String user = connectionProperty(standardEnvironment, "ESUP_MIGRATION_USER", "spring.datasource.username");
        String password = connectionProperty(standardEnvironment, "ESUP_MIGRATION_PASSWORD", "spring.datasource.password");
        if (user != null) {
            properties.setProperty("user", user);
        }
        if (password != null) {
            properties.setProperty("password", password);
        }
        try (Connection connection = DriverManager.getConnection(url, properties)) {
            MigrationPrecheck.Report report = new MigrationPrecheck().inspect(connection, standardEnvironment);
            for (String warning : report.getWarnings()) {
                System.out.println(warning);
            }
            report.requireCompatible();
            System.out.println(MigrationPrecheck.message("compatible"));
        }
    }
    private static String connectionProperty(StandardEnvironment standardEnvironment, String variable, String property) {
        String value = standardEnvironment.getProperty(variable);
        if (value == null) {
            value = standardEnvironment.getProperty(property);
        }
        return value;
    }
}
