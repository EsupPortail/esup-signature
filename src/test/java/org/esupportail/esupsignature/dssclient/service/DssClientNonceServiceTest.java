package org.esupportail.esupsignature.dssclient.service;

import org.junit.jupiter.api.Test;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabase;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseBuilder;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseType;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;

import static org.assertj.core.api.Assertions.assertThat;

class DssClientNonceServiceTest {
    private DssClientNonceService service(EmbeddedDatabase database) {
        ProxyFactory proxyFactory = new ProxyFactory(new DssClientNonceService(new JdbcTemplate(database)));
        proxyFactory.addAdvice(new TransactionInterceptor(new DataSourceTransactionManager(database),
                new AnnotationTransactionAttributeSource()));
        return (DssClientNonceService) proxyFactory.getProxy();
    }

    @Test
    void sharedPersistenceSerializesConsumersAndSurvivesServiceRecreation() throws Exception {
        EmbeddedDatabase database = new EmbeddedDatabaseBuilder().generateUniqueName(true)
                .setType(EmbeddedDatabaseType.HSQL).build();
        ExecutorService executorService = Executors.newFixedThreadPool(8);
        try {
            JdbcTemplate jdbcTemplate = new JdbcTemplate(database);
            jdbcTemplate.execute("create table dss_client_device (id bigint primary key, device_id varchar(64) unique)");
            jdbcTemplate.execute("insert into dss_client_device values (1, 'device')");
            new org.springframework.jdbc.datasource.init.ResourceDatabasePopulator(
                    new org.springframework.core.io.ClassPathResource(
                            "db/migration/V2.0.0.2__dss_client_nonce.sql")).execute(database);
            DssClientNonceService first = service(database);
            DssClientNonceService second = service(database);
            List<Future<Boolean>> results = new ArrayList<>();
            for (int i = 0; i < 16; i++) {
                results.add(executorService.submit(() ->
                        first.consume("device", "nonce", Instant.now().plusSeconds(240))));
                results.add(executorService.submit(() ->
                        second.consume("device", "nonce", Instant.now().plusSeconds(240))));
            }
            int successes = 0;
            for (Future<Boolean> result : results) {
                if (result.get(10, TimeUnit.SECONDS)) {
                    successes++;
                }
            }
            assertThat(successes).isEqualTo(1);
            assertThat(service(database).consume("device", "nonce", Instant.now().plusSeconds(240))).isFalse();
            for (int i = 0; i < 255; i++) {
                assertThat(first.consume("device", "nonce-" + i, Instant.now().plusSeconds(240))).isTrue();
            }
            assertThat(second.consume("device", "overflow", Instant.now().plusSeconds(240))).isFalse();
            jdbcTemplate.update("update dss_client_nonce set expires_at = ?", java.sql.Timestamp.from(Instant.now().minusSeconds(1)));
            second.cleanup();
            assertThat(first.consume("device", "nonce", Instant.now().plusSeconds(240))).isTrue();
        } finally {
            executorService.shutdownNow();
            database.shutdown();
        }
    }
}
