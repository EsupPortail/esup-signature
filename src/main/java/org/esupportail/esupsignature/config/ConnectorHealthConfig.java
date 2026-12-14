package org.esupportail.esupsignature.config;

import org.esupportail.esupsignature.service.interfaces.fs.opencmis.CmisAccessImpl;
import org.esupportail.esupsignature.service.interfaces.fs.smb.SmbAccessImpl;
import org.esupportail.esupsignature.service.interfaces.fs.vfs.VfsAccessImpl;
import org.esupportail.esupsignature.service.interfaces.listsearch.impl.SympaSoapUserList;
import org.esupportail.esupsignature.service.interfaces.listsearch.impl.SympaUserList;
import org.esupportail.esupsignature.service.interfaces.sms.impl.SMSUSmsService;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.AnyNestedCondition;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.HealthIndicator;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Conditional;
import org.springframework.context.annotation.Configuration;

import java.util.function.LongSupplier;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

@Configuration(proxyBeanMethods = false)
public class ConnectorHealthConfig {

    @Bean
    @ConditionalOnProperty(prefix = "sms", name = "enable-sms", havingValue = "true")
    @ConditionalOnProperty(prefix = "sms", name = "service-name", havingValue = "SMSU")
    @ConditionalOnProperty(prefix = "sms", name = "url")
    HealthIndicator smsuHealthIndicator(SMSUSmsService smsService) {
        return new ConnectorHealthIndicator(smsService::testSms);
    }

    @Bean
    @Conditional(SympaConfigured.class)
    HealthIndicator sympaHealthIndicator(ObjectProvider<SympaSoapUserList> sympaSoapUserList,
                                       ObjectProvider<SympaUserList> sympaUserList) {
        return new ConnectorHealthIndicator(() -> {
            SympaSoapUserList soap = sympaSoapUserList.getIfAvailable();
            SympaUserList sql = sympaUserList.getIfAvailable();
            if (soap != null && !soap.testConnection()) {
                return false;
            }
            if (sql != null) {
                return sql.testConnection();
            }
            return soap != null;
        }, TimeUnit.SECONDS.toNanos(30), System::nanoTime);
    }

    @Bean
    @ConditionalOnProperty(prefix = "fs", name = {"smb-login", "smb-test-uri"})
    HealthIndicator smbHealthIndicator(ObjectProvider<SmbAccessImpl> smbAccessImpl) {
        return new ConnectorHealthIndicator(() -> smbAccessImpl.getObject().testConnection());
    }

    @Bean
    @ConditionalOnProperty(prefix = "fs", name = "vfs-test-uri")
    HealthIndicator vfsHealthIndicator(ObjectProvider<VfsAccessImpl> vfsAccessImpl) {
        return new ConnectorHealthIndicator(() -> vfsAccessImpl.getObject().testConnection());
    }

    @Bean
    @ConditionalOnProperty(prefix = "fs", name = "cmis-test-uri")
    HealthIndicator cmisHealthIndicator(ObjectProvider<CmisAccessImpl> cmisAccessImpl) {
        return new ConnectorHealthIndicator(() -> cmisAccessImpl.getObject().testConnection());
    }

    static class SympaConfigured extends AnyNestedCondition {
        SympaConfigured() {
            super(ConfigurationPhase.REGISTER_BEAN);
        }

        @ConditionalOnProperty(prefix = "global", name = "sympa-url")
        static class SoapConfigured {
        }

        @ConditionalOnProperty(name = "extdb.datasources.userListDataSource.name", havingValue = "sympa")
        static class SqlConfigured {
        }
    }

    static class ConnectorHealthIndicator implements HealthIndicator {
        private final Callable<Boolean> check;
        private final long cacheDurationNanos;
        private final LongSupplier nanoTime;
        private FutureTask<Boolean> running;
        private long startedAt;

        ConnectorHealthIndicator(Callable<Boolean> check) {
            this(check, 0, System::nanoTime);
        }

        ConnectorHealthIndicator(Callable<Boolean> check, long cacheDurationNanos, LongSupplier nanoTime) {
            this.check = check;
            this.cacheDurationNanos = cacheDurationNanos;
            this.nanoTime = nanoTime;
        }

        @Override
        public Health health() {
            try {
                if (startCheck().get(2, TimeUnit.SECONDS)) {
                    return Health.up().build();
                }
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
            } catch (ExecutionException | TimeoutException ignored) {
                // Actuator only exposes the status, including on a transport error.
            }
            return Health.down().build();
        }

        private synchronized FutureTask<Boolean> startCheck() {
            // Reuse an in-flight check even after a caller's deadline has expired.
            if (running == null || (running.isDone() && nanoTime.getAsLong() - startedAt >= cacheDurationNanos)) {
                startedAt = nanoTime.getAsLong();
                running = new FutureTask<>(check);
                Thread.startVirtualThread(running);
            }
            return running;
        }
    }
}
