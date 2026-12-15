package org.esupportail.esupsignature.dss.service;

import eu.europa.esig.dss.model.job.InfoRecord;
import eu.europa.esig.dss.model.tsl.LOTLInfo;
import eu.europa.esig.dss.model.tsl.TLInfo;
import eu.europa.esig.dss.model.tsl.TLValidationJobSummary;
import eu.europa.esig.dss.tsl.job.TLValidationJob;
import org.esupportail.esupsignature.EsupSignatureApplication;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestConstructor;
import org.springframework.test.context.TestPropertySource;

import java.time.Duration;
import java.text.MessageFormat;
import java.util.Locale;
import java.util.ResourceBundle;

import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;

@SpringBootTest(classes = EsupSignatureApplication.class)
@TestPropertySource(properties = {"app.scheduling.enable=false"})
@TestConstructor(autowireMode = TestConstructor.AutowireMode.ALL)
class DSSSynchronizationIT {

    private static final ResourceBundle MESSAGES = ResourceBundle.getBundle("i18n.dss.messages", Locale.ROOT);
    private final DSSService dssService;
    private final TLValidationJob tlValidationJob;

    DSSSynchronizationIT(DSSService dssService, TLValidationJob tlValidationJob) {
        this.dssService = dssService;
        this.tlValidationJob = tlValidationJob;
    }

    @Test
    void trustedListsSynchronize() {
        awaitSynchronization(Duration.ofMinutes(2), Duration.ofSeconds(1));
    }

    void awaitSynchronization(Duration timeout, Duration pollInterval) {
        await().pollInSameThread().atMost(timeout).pollInterval(pollInterval).untilAsserted(() -> {
            TLValidationJobSummary summary = tlValidationJob.getSummary();
            assertNotNull(summary, message("dss.sync.missing"));
            assertFalse(summary.getLOTLInfos().isEmpty() && summary.getOtherTLInfos().isEmpty(),
                    message("dss.sync.empty"));
            assertFalse(dssService.refreshIsNeeded(), () -> diagnostic(summary));
        });
    }

    private String diagnostic(TLValidationJobSummary summary) {
        StringBuilder diagnostic = new StringBuilder(message("dss.sync.pending"));
        for (LOTLInfo lotlInfo : summary.getLOTLInfos()) {
            appendList(diagnostic, lotlInfo);
            for (TLInfo tlInfo : lotlInfo.getTLInfos()) {
                appendList(diagnostic, tlInfo);
            }
        }
        for (TLInfo tlInfo : summary.getOtherTLInfos()) {
            appendList(diagnostic, tlInfo);
        }
        return diagnostic.toString();
    }

    private void appendList(StringBuilder diagnostic, TLInfo tlInfo) {
        diagnostic.append(System.lineSeparator()).append(tlInfo.getUrl());
        appendStage(diagnostic, "dss.sync.download", tlInfo.getDownloadCacheInfo());
        appendStage(diagnostic, "dss.sync.parsing", tlInfo.getParsingCacheInfo());
        appendStage(diagnostic, "dss.sync.validation", tlInfo.getValidationCacheInfo());
        if (tlInfo.getValidationCacheInfo() != null) {
            diagnostic.append(message("dss.sync.validity", tlInfo.getValidationCacheInfo().isValid(),
                    tlInfo.getValidationCacheInfo().getIndication(), tlInfo.getValidationCacheInfo().getSubIndication()));
        }
    }

    private void appendStage(StringBuilder diagnostic, String key, InfoRecord infoRecord) {
        diagnostic.append(System.lineSeparator()).append(message(key));
        if (infoRecord == null) {
            diagnostic.append(message("dss.sync.missing"));
        } else {
            diagnostic.append(message("dss.sync.state", infoRecord.getStatusName(), infoRecord.isSynchronized(),
                    infoRecord.getExceptionMessage()));
        }
    }

    private static String message(String key, Object... arguments) {
        return new MessageFormat(MESSAGES.getString(key), Locale.ROOT).format(arguments);
    }
}
