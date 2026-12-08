package org.esupportail.esupsignature.dss.service;

import eu.europa.esig.dss.model.tsl.LOTLInfo;
import eu.europa.esig.dss.model.tsl.TLInfo;
import eu.europa.esig.dss.model.tsl.TLValidationJobSummary;
import eu.europa.esig.dss.tsl.job.TLValidationJob;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.IOException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class DSSServiceTest {

    private TLValidationJob tlValidationJob;
    private DSSService dssService;
    private LOTLInfo lotlInfo;
    private TLInfo nationalTlInfo;
    private TLInfo otherTlInfo;

    @BeforeEach
    void setUp() {
        tlValidationJob = mock(TLValidationJob.class);
        dssService = new DSSService(null, tlValidationJob, null, null);
        LOTLInfo firstLotlInfo = mock(LOTLInfo.class, RETURNS_DEEP_STUBS);
        lotlInfo = mock(LOTLInfo.class, RETURNS_DEEP_STUBS);
        nationalTlInfo = mock(TLInfo.class, RETURNS_DEEP_STUBS);
        otherTlInfo = mock(TLInfo.class, RETURNS_DEEP_STUBS);
        when(firstLotlInfo.getTLInfos()).thenReturn(List.of());
        when(lotlInfo.getTLInfos()).thenReturn(List.of(nationalTlInfo));
        for (TLInfo tlInfo : List.of(firstLotlInfo, lotlInfo, nationalTlInfo, otherTlInfo)) {
            when(tlInfo.getValidationCacheInfo().isValid()).thenReturn(true);
            when(tlInfo.getParsingCacheInfo().isSynchronized()).thenReturn(true);
            when(tlInfo.getDownloadCacheInfo().isSynchronized()).thenReturn(true);
        }
        when(tlValidationJob.getSummary()).thenReturn(new TLValidationJobSummary(
                List.of(firstLotlInfo, lotlInfo), List.of(otherTlInfo)));
    }

    @Test
    void refreshIsNotNeededWhenAllListsAreHealthy() throws IOException {
        assertFalse(dssService.refreshIsNeeded());
    }

    @Test
    void refreshIsNeededWhenSummaryIsMissing() throws IOException {
        when(tlValidationJob.getSummary()).thenReturn(null);
        assertTrue(dssService.refreshIsNeeded());
    }

    @ParameterizedTest
    @CsvSource({
            "LOTL, VALIDATION", "LOTL, PARSING", "LOTL, DOWNLOAD",
            "NATIONAL, VALIDATION", "NATIONAL, PARSING", "NATIONAL, DOWNLOAD",
            "OTHER, VALIDATION", "OTHER, PARSING", "OTHER, DOWNLOAD"
    })
    void refreshIsNeededWhenAListIsUnhealthy(String scope, String failure) throws IOException {
        TLInfo tlInfo;
        if (scope.equals("LOTL")) {
            tlInfo = lotlInfo;
        } else if (scope.equals("NATIONAL")) {
            tlInfo = nationalTlInfo;
        } else {
            tlInfo = otherTlInfo;
        }
        if (failure.equals("VALIDATION")) {
            when(tlInfo.getValidationCacheInfo().isValid()).thenReturn(false);
        } else if (failure.equals("PARSING")) {
            when(tlInfo.getParsingCacheInfo().isSynchronized()).thenReturn(false);
        } else {
            when(tlInfo.getDownloadCacheInfo().isSynchronized()).thenReturn(false);
        }
        assertTrue(dssService.refreshIsNeeded());
    }
}
