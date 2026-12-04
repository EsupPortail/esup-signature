package org.esupportail.esupsignature.config.datasource;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.core.env.Environment;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.sql.Connection;
import java.sql.SQLException;

import javax.sql.DataSource;

@Configuration
@EnableJpaRepositories(basePackages = "org.esupportail.esupsignature.repository")
public class DataSourceConfig {

    private static final Logger logger = LoggerFactory.getLogger(DataSourceConfig.class);

    @Bean(name = "dataSource")
    @Primary
    public DataSource dataSource(
            @Value("${spring.datasource.driver-class-name}") String driverClassName,
            @Value("${spring.datasource.url}") String url,
            @Value("${spring.datasource.username}") String username,
            @Value("${spring.datasource.password}") String password,
            @Value("${spring.datasource.hikari.auto-commit}") Boolean autoCommit,
            @Value("${spring.datasource.hikari.maximum-pool-size:30}") int maxPoolSize,
            @Value("${spring.datasource.hikari.minimum-idle:10}") int minIdle,
            @Value("${spring.datasource.hikari.idle-timeout:600000}") long idleTimeout,
            @Value("${spring.datasource.hikari.connection-timeout:30000}") long connectionTimeout,
            Environment environment) {
        HikariConfig hikariConfig = new HikariConfig();
        hikariConfig.setPoolName("Main-Hikari-Pool");
        hikariConfig.setDriverClassName(driverClassName);
        hikariConfig.setJdbcUrl(url);
        hikariConfig.setUsername(username);
        hikariConfig.setPassword(password);
        hikariConfig.setAutoCommit(autoCommit);
        hikariConfig.setMaximumPoolSize(maxPoolSize);
        hikariConfig.setMinimumIdle(minIdle);
        hikariConfig.setIdleTimeout(idleTimeout);
        hikariConfig.setConnectionTimeout(connectionTimeout);
        HikariDataSource hikariDataSource = new HikariDataSource(hikariConfig);
        try (Connection connection = hikariDataSource.getConnection()) {
            MigrationPrecheck.Report report = new MigrationPrecheck().inspect(connection, environment);
            for (String warning : report.getWarnings()) {
                logger.warn("{}", warning);
            }
            report.requireCompatible();
        } catch (SQLException | RuntimeException e) {
            hikariDataSource.close();
            throw new IllegalStateException(MigrationPrecheck.message("inspection"), e);
        }
        return hikariDataSource;
    }

}