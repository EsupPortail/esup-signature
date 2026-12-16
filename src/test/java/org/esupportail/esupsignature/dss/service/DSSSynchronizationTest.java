package org.esupportail.esupsignature.dss.service;

import eu.europa.esig.dss.model.tsl.LOTLInfo;
import eu.europa.esig.dss.model.tsl.TLInfo;
import eu.europa.esig.dss.model.tsl.TLValidationJobSummary;
import eu.europa.esig.dss.tsl.job.TLValidationJob;
import org.awaitility.core.ConditionTimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DSSSynchronizationTest {

    private final TLValidationJob tlValidationJob = mock(TLValidationJob.class);
    private final DSSSynchronizationIT synchronization = new DSSSynchronizationIT(tlValidationJob);
    private final LOTLInfo lotlInfo = mock(LOTLInfo.class, RETURNS_DEEP_STUBS);
    private final TLInfo nationalTlInfo = mock(TLInfo.class, RETURNS_DEEP_STUBS);
    private final TLInfo otherTlInfo = mock(TLInfo.class, RETURNS_DEEP_STUBS);

    @BeforeEach
    void setUp() {
        when(lotlInfo.getUrl()).thenReturn("https://example.org/lotl.xml");
        when(nationalTlInfo.getUrl()).thenReturn("https://example.org/national.xml");
        when(otherTlInfo.getUrl()).thenReturn("https://example.org/other.xml");
        when(lotlInfo.getTLInfos()).thenReturn(List.of(nationalTlInfo));
        for (TLInfo tlInfo : List.of(lotlInfo, nationalTlInfo, otherTlInfo)) {
            when(tlInfo.getDownloadCacheInfo().isSynchronized()).thenReturn(true);
            when(tlInfo.getParsingCacheInfo().isSynchronized()).thenReturn(true);
            when(tlInfo.getValidationCacheInfo().isValid()).thenReturn(true);
        }
        when(tlValidationJob.getSummary()).thenReturn(new TLValidationJobSummary(List.of(lotlInfo), List.of(otherTlInfo)));
    }

    @Test
    void waitsForSynchronizationToComplete() {
        when(nationalTlInfo.getDownloadCacheInfo().isSynchronized()).thenReturn(false, true);
        synchronization.awaitSynchronization(Duration.ofSeconds(2), Duration.ofMillis(10));
        verify(nationalTlInfo.getDownloadCacheInfo(), atLeast(2)).isSynchronized();
    }

    @Test
    void waitsForSummaryToBecomeAvailable() {
        TLValidationJobSummary summary = tlValidationJob.getSummary();
        when(tlValidationJob.getSummary()).thenReturn(null, summary);
        synchronization.awaitSynchronization(Duration.ofSeconds(2), Duration.ofMillis(10));
    }

    @Test
    void missingSummaryFailsWithinTimeout() {
        when(tlValidationJob.getSummary()).thenReturn(null);
        assertThatThrownBy(() -> synchronization.awaitSynchronization(Duration.ofMillis(500), Duration.ofMillis(10)))
                .isInstanceOf(ConditionTimeoutException.class).hasMessageContaining("État DSS indisponible");
    }

    @Test
    void emptySummaryCannotPassAsSynchronized() {
        TLValidationJobSummary summary = mock(TLValidationJobSummary.class);
        when(summary.getLOTLInfos()).thenReturn(List.of());
        when(summary.getOtherTLInfos()).thenReturn(List.of());
        when(tlValidationJob.getSummary()).thenReturn(summary);
        assertThatThrownBy(() -> synchronization.awaitSynchronization(Duration.ofMillis(500), Duration.ofMillis(10)))
                .isInstanceOf(ConditionTimeoutException.class).hasMessageContaining("Aucune liste de confiance DSS chargée");
    }

    @Test
    void isolatedListFailuresDoNotBlockGlobalSynchronization() {
        TLInfo unavailableTlInfo = mock(TLInfo.class, RETURNS_DEEP_STUBS);
        when(unavailableTlInfo.getUrl()).thenReturn("https://example.org/unavailable.xml");
        when(lotlInfo.getTLInfos()).thenReturn(List.of(unavailableTlInfo, nationalTlInfo));
        when(otherTlInfo.getDownloadCacheInfo().isSynchronized()).thenReturn(false);
        synchronization.awaitSynchronization(Duration.ofSeconds(2), Duration.ofMillis(10));
    }

    @Test
    void invalidLotlCannotPassWithAHealthyNationalList() {
        when(lotlInfo.getValidationCacheInfo().isValid()).thenReturn(false);
        assertThatThrownBy(() -> synchronization.awaitSynchronization(Duration.ofMillis(500), Duration.ofMillis(10)))
                .isInstanceOf(ConditionTimeoutException.class).hasMessageContaining("https://example.org/lotl.xml");
    }

    @Test
    void noNationalListCannotPassWithAHealthyLotl() {
        when(lotlInfo.getTLInfos()).thenReturn(List.of());
        assertThatThrownBy(() -> synchronization.awaitSynchronization(Duration.ofMillis(500), Duration.ofMillis(10)))
                .isInstanceOf(ConditionTimeoutException.class).hasMessageContaining("aucune chaîne LOTL/TL");
    }

    @Test
    void invalidNationalListCannotPassWithAHealthyLotl() {
        when(nationalTlInfo.getValidationCacheInfo().isValid()).thenReturn(false);
        assertThatThrownBy(() -> synchronization.awaitSynchronization(Duration.ofMillis(500), Duration.ofMillis(10)))
                .isInstanceOf(ConditionTimeoutException.class).hasMessageContaining("https://example.org/national.xml");
    }

    @Test
    void timeoutReportsListsAndDssErrors() {
        when(nationalTlInfo.getDownloadCacheInfo().isSynchronized()).thenReturn(false);
        when(nationalTlInfo.getValidationCacheInfo().isValid()).thenReturn(false);
        when(nationalTlInfo.getDownloadCacheInfo().getStatusName()).thenReturn("ERROR");
        when(nationalTlInfo.getDownloadCacheInfo().getExceptionMessage()).thenReturn("Connection refused");
        assertThatThrownBy(() -> synchronization.awaitSynchronization(Duration.ofMillis(500), Duration.ofMillis(10)))
                .isInstanceOf(ConditionTimeoutException.class)
                .hasMessageContaining("https://example.org/lotl.xml", "https://example.org/national.xml",
                        "https://example.org/other.xml", "ERROR", "Connection refused", "valide=false");
    }

    @Test
    void timeoutHandlesMissingCacheRecords() {
        when(nationalTlInfo.getDownloadCacheInfo()).thenReturn(null);
        when(nationalTlInfo.getParsingCacheInfo()).thenReturn(null);
        when(nationalTlInfo.getValidationCacheInfo()).thenReturn(null);
        assertThatThrownBy(() -> synchronization.awaitSynchronization(Duration.ofMillis(500), Duration.ofMillis(10)))
                .isInstanceOf(ConditionTimeoutException.class).hasMessageContaining("État DSS indisponible");
    }
}
