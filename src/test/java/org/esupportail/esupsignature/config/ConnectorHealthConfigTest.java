package org.esupportail.esupsignature.config;

import org.esupportail.esupsignature.service.interfaces.fs.opencmis.CmisAccessImpl;
import org.esupportail.esupsignature.service.interfaces.fs.smb.SmbAccessImpl;
import org.esupportail.esupsignature.service.interfaces.fs.vfs.VfsAccessImpl;
import org.esupportail.esupsignature.service.interfaces.listsearch.impl.SympaSoapUserList;
import org.esupportail.esupsignature.service.interfaces.listsearch.impl.SympaUserList;
import org.esupportail.esupsignature.service.interfaces.sms.impl.SMSUSmsService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.health.contributor.HealthIndicator;
import org.springframework.boot.health.contributor.Status;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.Callable;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

class ConnectorHealthConfigTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(ConnectorHealthConfig.class);

    @Test
    void unconfiguredConnectorsAreNotRegistered() {
        contextRunner.withPropertyValues("sms.enable-sms=true", "sms.service-name=OVH")
                .run(context -> assertThat(context.getBeansOfType(HealthIndicator.class)).isEmpty());
    }

    @Test
    void configuredConnectorsExposeTheirHealthWithoutFailureDetails(@TempDir Path directory) throws Exception {
        SMSUSmsService smsService = mock(SMSUSmsService.class);
        SympaSoapUserList sympaSoapUserList = mock(SympaSoapUserList.class);
        SympaUserList sympaUserList = mock(SympaUserList.class);
        SmbAccessImpl smbAccessImpl = mock(SmbAccessImpl.class);
        CmisAccessImpl cmisAccessImpl = mock(CmisAccessImpl.class);
        when(smsService.testSms()).thenReturn(true);
        when(sympaSoapUserList.testConnection()).thenReturn(true);
        when(sympaUserList.testConnection()).thenReturn(false);
        when(smbAccessImpl.testConnection()).thenThrow(new IOException("private endpoint"));
        when(cmisAccessImpl.testConnection()).thenReturn(true);

        contextRunner.withPropertyValues("sms.enable-sms=true", "sms.service-name=SMSU",
                        "sms.url=http://127.0.0.1/sms", "global.sympa-url=http://127.0.0.1/sympa",
                        "extdb.datasources.userListDataSource.name=sympa", "fs.smb-login=probe",
                        "fs.smb-test-uri=smb://127.0.0.1/share", "fs.vfs-test-uri=" + directory.toUri(),
                        "fs.cmis-test-uri=http://127.0.0.1/cmis")
                .withBean(SMSUSmsService.class, () -> smsService)
                .withBean(SympaSoapUserList.class, () -> sympaSoapUserList)
                .withBean(SympaUserList.class, () -> sympaUserList)
                .withBean(SmbAccessImpl.class, () -> smbAccessImpl)
                .withBean(VfsAccessImpl.class, () -> new VfsAccessImpl(directory.toUri().toString()))
                .withBean(CmisAccessImpl.class, () -> cmisAccessImpl)
                .run(context -> {
                    assertThat(context.getBean("smsuHealthIndicator", HealthIndicator.class).health().getStatus()).isEqualTo(Status.UP);
                    assertThat(context.getBean("sympaHealthIndicator", HealthIndicator.class).health().getStatus()).isEqualTo(Status.DOWN);
                    HealthIndicator smb = context.getBean("smbHealthIndicator", HealthIndicator.class);
                    assertThat(smb.health().getStatus()).isEqualTo(Status.DOWN);
                    assertThat(smb.health().getDetails()).isEmpty();
                    assertThat(context.getBean("vfsHealthIndicator", HealthIndicator.class).health().getStatus()).isEqualTo(Status.UP);
                    assertThat(context.getBean("cmisHealthIndicator", HealthIndicator.class).health().getStatus()).isEqualTo(Status.UP);
                });
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void sympaHealthCachesSuccessAndFailure(boolean available) {
        SympaSoapUserList sympaSoapUserList = mock(SympaSoapUserList.class);
        when(sympaSoapUserList.testConnection()).thenReturn(available);
        contextRunner.withPropertyValues("global.sympa-url=http://127.0.0.1/sympa")
                .withBean(SympaSoapUserList.class, () -> sympaSoapUserList)
                .run(context -> {
                    HealthIndicator indicator = context.getBean("sympaHealthIndicator", HealthIndicator.class);
                    Status expected = Status.DOWN;
                    if (available) {
                        expected = Status.UP;
                    }
                    assertThat(indicator.health().getStatus()).isEqualTo(expected);
                    assertThat(indicator.health().getStatus()).isEqualTo(expected);
                    verify(sympaSoapUserList).testConnection();
                });
    }

    @Test
    void cachedExceptionExpiresAndProbeCanRecover() throws Exception {
        Callable<Boolean> check = mock(Callable.class);
        when(check.call()).thenThrow(new IOException()).thenReturn(true);
        AtomicLong now = new AtomicLong();
        long cacheDuration = TimeUnit.SECONDS.toNanos(30);
        HealthIndicator indicator = new ConnectorHealthConfig.ConnectorHealthIndicator(check, cacheDuration, now::get);

        assertThat(indicator.health().getStatus()).isEqualTo(Status.DOWN);
        now.set(cacheDuration - 1);
        assertThat(indicator.health().getStatus()).isEqualTo(Status.DOWN);
        verify(check).call();
        now.set(cacheDuration);
        assertThat(indicator.health().getStatus()).isEqualTo(Status.UP);
        org.mockito.Mockito.verify(check, org.mockito.Mockito.times(2)).call();
        assertThat(indicator.health().getStatus()).isEqualTo(Status.UP);
        verifyNoMoreInteractions(check);
    }

    @Test
    void timeoutIsDownAndConsecutiveCallsDoNotDuplicateAnInFlightProbe() throws Exception {
        SMSUSmsService smsService = mock(SMSUSmsService.class);
        CountDownLatch release = new CountDownLatch(1);
        when(smsService.testSms()).thenAnswer(invocation -> {
            release.await();
            return true;
        });
        try {
            contextRunner.withPropertyValues("sms.enable-sms=true", "sms.service-name=SMSU",
                            "sms.url=http://127.0.0.1/sms")
                    .withBean(SMSUSmsService.class, () -> smsService)
                    .run(context -> {
                        HealthIndicator indicator = context.getBean("smsuHealthIndicator", HealthIndicator.class);
                        long start = System.nanoTime();
                        assertThat(indicator.health().getStatus()).isEqualTo(Status.DOWN);
                        assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(3));
                        assertThat(indicator.health().getStatus()).isEqualTo(Status.DOWN);
                        verify(smsService).testSms();
                        verifyNoMoreInteractions(smsService);
                    });
        } finally {
            release.countDown();
        }
    }
}
