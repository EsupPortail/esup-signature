package org.esupportail.esupsignature.dssclient.service;

import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.dssclient.dto.DssClientHelloMessage;
import org.esupportail.esupsignature.entity.enums.DssClientDeviceStatus;
import org.esupportail.esupsignature.repository.DssClientDeviceRepository;
import org.esupportail.esupsignature.repository.DssClientPairingCodeRepository;
import org.esupportail.esupsignature.service.UserService;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.postgresql.ds.PGSimpleDataSource;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import javax.sql.DataSource;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.nio.file.Files;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

@EnabledIfSystemProperty(named = "dss.test.pgdata", matches = ".+")
class DssClientPostgresqlTest {
    @Configuration
    @EnableTransactionManagement
    static class TransactionConfiguration {
    }

    private AnnotationConfigApplicationContext instance(String url) {
        PGSimpleDataSource pgSimpleDataSource = new PGSimpleDataSource();
        pgSimpleDataSource.setURL(url);
        AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext();
        context.register(TransactionConfiguration.class);
        context.registerBean(DataSource.class, () -> pgSimpleDataSource);
        context.registerBean(DataSourceTransactionManager.class,
                () -> new DataSourceTransactionManager(pgSimpleDataSource));
        context.registerBean(JdbcTemplate.class, () -> new JdbcTemplate(pgSimpleDataSource));
        context.registerBean(DssClientNonceService.class);
        context.refresh();
        return context;
    }

    private DssClientDeviceService authentication(DssClientNonceService nonces) {
        DssClientDeviceRepository deviceRepository = mock(DssClientDeviceRepository.class);
        DssClientDeviceRepository.DssClientHelloProjection projection =
                mock(DssClientDeviceRepository.DssClientHelloProjection.class);
        when(projection.getDeviceId()).thenReturn("device");
        when(projection.getSecretHash()).thenReturn("test-secret");
        when(projection.getStatus()).thenReturn(DssClientDeviceStatus.ACTIVE);
        when(deviceRepository.findHelloProjectionByDeviceId("device")).thenReturn(Optional.of(projection));
        ResourceBundleMessageSource messageSource = new ResourceBundleMessageSource();
        messageSource.setBasename("i18n/messages");
        messageSource.setDefaultEncoding("UTF-8");
        return new DssClientDeviceService(deviceRepository, mock(DssClientPairingCodeRepository.class),
                mock(UserService.class), mock(GlobalProperties.class), messageSource, nonces);
    }

    private DssClientHelloMessage hello(String timestamp, String nonce) throws Exception {
        return signedRequest("hello", timestamp, nonce);
    }

    private DssClientHelloMessage signedRequest(String operation, String timestamp, String nonce) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec("test-secret".getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        DssClientHelloMessage hello = new DssClientHelloMessage();
        hello.setType(operation);
        hello.setDeviceId("device");
        hello.setTimestamp(timestamp);
        hello.setNonce(nonce);
        hello.setSignature(HexFormat.of().formatHex(mac.doFinal(
                ("dss-client:v2|" + operation + "|device|" + timestamp + "|" + nonce).getBytes(StandardCharsets.UTF_8))));
        return hello;
    }

    // A separate JVM has its own Spring context, JDBC connections and authentication service.
    public static void main(String[] args) throws Exception {
        DssClientPostgresqlTest test = new DssClientPostgresqlTest();
        boolean accepted;
        try (AnnotationConfigApplicationContext context = test.instance(args[0])) {
            accepted = test.authentication(context.getBean(DssClientNonceService.class))
                    .authenticateHello(test.hello(args[1], args[2])).isPresent();
        }
        if (accepted) {
            System.exit(0);
        }
        System.exit(2);
    }

    private Process startInstance(String url, String timestamp, String nonce, Path log) throws Exception {
        return new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-cp", System.getProperty("surefire.test.class.path", System.getProperty("java.class.path")),
                getClass().getName(), url, timestamp, nonce)
                .redirectErrorStream(true).redirectOutput(log.toFile()).start();
    }

    private int awaitInstance(Process process, Path log) throws Exception {
        if (!process.waitFor(30, TimeUnit.SECONDS)) {
            process.destroyForcibly().waitFor();
            throw new IllegalStateException(Files.readString(log));
        }
        assertThat(process.exitValue()).withFailMessage(() -> {
            try {
                return Files.readString(log);
            } catch (java.io.IOException exception) {
                return exception.toString();
            }
        }).isIn(0, 2);
        return process.exitValue();
    }

    @Test
    void migrationAndReplayProtectionSurviveConcurrentInstancesAndPostgresqlRestart() throws Exception {
        String url = System.getProperty("migration.test.jdbc-url");
        assertThat(url).startsWith("jdbc:postgresql://127.0.0.1:");
        Path data = Path.of(System.getProperty("dss.test.pgdata")).toAbsolutePath().normalize();
        assertThat(data.startsWith(Path.of("target").toAbsolutePath().normalize())).isTrue();
        ExecutorService executorService = Executors.newFixedThreadPool(8);
        try {
            // Exercise the real upgrade from the preceding version, not a handcrafted nonce table.
            Flyway previous = Flyway.configure().dataSource(url, null, null).target("2.0.0.1").load();
            previous.migrate();
            try (AnnotationConfigApplicationContext first = instance(url);
                 AnnotationConfigApplicationContext second = instance(url)) {
                JdbcTemplate jdbcTemplate = first.getBean(JdbcTemplate.class);
                jdbcTemplate.update("insert into user_account (id, eppn, email) values (1, 'test', 'test@localhost')");
                jdbcTemplate.update("insert into dss_client_device (id, user_id, device_id, secret_hash, status) "
                        + "values (1, 1, 'device', 'test-secret', 'ACTIVE')");
                Flyway current = Flyway.configure().dataSource(url, null, null).load();
                assertThat(current.migrate().migrationsExecuted).isEqualTo(1);
                current.validate();
                assertThat(current.migrate().migrationsExecuted).isZero();
                assertThat(jdbcTemplate.queryForObject(
                        "select secret_hash from dss_client_device where device_id = 'device'", String.class))
                        .isEqualTo("test-secret");

                DssClientDeviceService firstAuthentication = authentication(first.getBean(DssClientNonceService.class));
                DssClientDeviceService secondAuthentication = authentication(second.getBean(DssClientNonceService.class));
                Instant future = Instant.now().plusSeconds(110);
                DssClientHelloMessage hello = hello(future.toString(), "concurrent");
                CountDownLatch start = new CountDownLatch(1);
                List<Future<Boolean>> results = new ArrayList<>();
                for (int i = 0; i < 16; i++) {
                    results.add(executorService.submit(() -> {
                        start.await();
                        return firstAuthentication.authenticateHello(hello).isPresent();
                    }));
                    results.add(executorService.submit(() -> {
                        start.await();
                        return secondAuthentication.authenticateHello(hello).isPresent();
                    }));
                }
                start.countDown();
                int accepted = 0;
                for (Future<Boolean> result : results) {
                    if (result.get(20, TimeUnit.SECONDS)) {
                        accepted++;
                    }
                }
                assertThat(accepted).isEqualTo(1);
                assertThat(secondAuthentication.revokeAuthenticatedDevice(
                        signedRequest("revoke", future.toString(), "concurrent"))).isEmpty();
                assertThat(jdbcTemplate.queryForObject("select count(*) from dss_client_nonce", Integer.class))
                        .isEqualTo(1);
                first.getBean(DssClientNonceService.class).cleanup();
                assertThat(jdbcTemplate.queryForObject("select expires_at from dss_client_nonce",
                        java.sql.Timestamp.class).toInstant()).isAfterOrEqualTo(future.plusSeconds(120));
                assertThat(secondAuthentication.authenticateHello(hello)).isEmpty();
                assertThat(firstAuthentication.authenticateHello(
                        hello(Long.toString(future.toEpochMilli()), "epoch"))).isPresent();

                Path firstLog = data.resolveSibling("first-instance.log");
                Path secondLog = data.resolveSibling("second-instance.log");
                Process firstProcess = startInstance(url, future.toString(), "process-race", firstLog);
                Process secondProcess = startInstance(url, future.toString(), "process-race", secondLog);
                int firstExit = awaitInstance(firstProcess, firstLog);
                int secondExit = awaitInstance(secondProcess, secondLog);
                assertThat(List.of(firstExit, secondExit)).containsExactlyInAnyOrder(0, 2);

                // Restart PostgreSQL while both independent application contexts are alive.
                Process restart = new ProcessBuilder("/usr/lib/postgresql/17/bin/pg_ctl", "-D", data.toString(),
                        "-m", "fast", "-w", "-t", "20", "restart")
                        .redirectErrorStream(true).redirectOutput(data.resolveSibling("restart.log").toFile()).start();
                assertThat(restart.waitFor(30, TimeUnit.SECONDS)).isTrue();
                assertThat(restart.exitValue()).isZero();
                Path replayLog = data.resolveSibling("recreated-instance.log");
                assertThat(awaitInstance(startInstance(url, future.toString(), "process-race", replayLog),
                        replayLog)).isEqualTo(2);
                assertThat(firstAuthentication.authenticateHello(hello)).isEmpty();
                assertThat(secondAuthentication.authenticateHello(hello)).isEmpty();
                try (AnnotationConfigApplicationContext recreated = instance(url)) {
                    assertThat(authentication(recreated.getBean(DssClientNonceService.class))
                            .authenticateHello(hello)).isEmpty();
                    assertThat(authentication(recreated.getBean(DssClientNonceService.class))
                            .authenticateHello(hello(Instant.now().toString(), "after-restart"))).isPresent();
                }

                DssClientNonceService nonces = first.getBean(DssClientNonceService.class);
                for (int i = 4; i < 256; i++) {
                    assertThat(nonces.consume("device", "fill-" + i, future.plusSeconds(120))).isTrue();
                }
                assertThat(nonces.consume("device", "overflow", future.plusSeconds(120))).isFalse();
                jdbcTemplate.update("update dss_client_nonce set expires_at = ?",
                        java.sql.Timestamp.from(Instant.now().minusSeconds(1)));
                second.getBean(DssClientNonceService.class).cleanup();
                assertThat(jdbcTemplate.queryForObject("select count(*) from dss_client_nonce", Integer.class)).isZero();
                assertThat(nonces.consume("device", "fresh", Instant.now().plusSeconds(120))).isTrue();
                jdbcTemplate.update("delete from dss_client_device where device_id = 'device'");
                assertThat(jdbcTemplate.queryForObject("select count(*) from dss_client_nonce", Integer.class)).isZero();
            }
        } finally {
            executorService.shutdownNow();
        }
    }
}
