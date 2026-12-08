package org.esupportail.esupsignature.dss.service;

import eu.europa.esig.dss.model.identifier.Identifier;
import eu.europa.esig.dss.model.tsl.LOTLInfo;
import eu.europa.esig.dss.model.tsl.TLInfo;
import eu.europa.esig.dss.model.tsl.TLParsingInfoRecord;
import eu.europa.esig.dss.model.tsl.TLValidationJobSummary;
import eu.europa.esig.dss.spi.x509.KeyStoreCertificateSource;
import eu.europa.esig.dss.tsl.job.TLValidationJob;
import eu.europa.esig.dss.utils.Utils;
import org.esupportail.esupsignature.dss.config.DSSBeanConfig;
import org.esupportail.esupsignature.dss.config.DSSProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.context.event.ContextRefreshedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.util.List;

@Service
@ConditionalOnBean(DSSBeanConfig.class)
public class DSSService {

    private static final Logger logger = LoggerFactory.getLogger(DSSService.class);

    private final DSSProperties dssProperties;

    private final TLValidationJob tlValidationJob;

    private final KeyStoreCertificateSource ojContentKeyStore;
    private final DSSBeanConfig dssBeanConfig;

public DSSService(DSSProperties dssProperties, TLValidationJob tlValidationJob, KeyStoreCertificateSource ojContentKeyStore, DSSBeanConfig dssBeanConfig) {
        this.dssProperties = dssProperties;
        this.tlValidationJob = tlValidationJob;
        this.ojContentKeyStore = ojContentKeyStore;
        this.dssBeanConfig = dssBeanConfig;
    }

    public LOTLInfo getLOTLInfoById(String lotlId) {
        TLValidationJobSummary summary = tlValidationJob.getSummary();
        List<LOTLInfo> lotlInfos = summary.getLOTLInfos();
        for (LOTLInfo lotlInfo : lotlInfos) {
            Identifier identifier = lotlInfo.getDSSId();
            String xmlId = identifier.asXmlId();
            if (xmlId.equals(lotlId)) {
                return lotlInfo;
            }
        }
        return null;
    }

    public TLInfo getTLInfoById(String tlId) {
        TLValidationJobSummary summary = tlValidationJob.getSummary();
        List<LOTLInfo> lotlInfos = summary.getLOTLInfos();
        for (LOTLInfo lotlInfo : lotlInfos) {
            TLInfo tlInfo = getTLInfoByIdFromList(tlId, lotlInfo.getTLInfos());
            if (tlInfo != null) {
                return tlInfo;
            }
        }
        List<TLInfo> otherTLInfos = summary.getOtherTLInfos();
        TLInfo tlInfo = getTLInfoByIdFromList(tlId, otherTLInfos);
        if (tlInfo != null) {
            return tlInfo;
        }
        return null;
    }

    private TLInfo getTLInfoByIdFromList(String tlId, List<TLInfo> tlInfos) {
        for (TLInfo tlInfo: tlInfos) {
            if (tlInfo.getDSSId().asXmlId().equals(tlId)) {
                return tlInfo;
            }
        }
        return null;
    }

    public String getActualOjUrl() {
        TLValidationJobSummary summary = tlValidationJob.getSummary();
        if (summary != null) {
            List<LOTLInfo> lotlInfos = summary.getLOTLInfos();
            for (LOTLInfo lotlInfo : lotlInfos) {
                if (Utils.areStringsEqual(dssProperties.getLotlUrl(), lotlInfo.getUrl())) {
                    TLParsingInfoRecord parsingCacheInfo = lotlInfo.getParsingCacheInfo();
                    if (parsingCacheInfo != null) {
                        return parsingCacheInfo.getSigningCertificateAnnouncementUrl();
                    }
                }
            }
        }
        return null;
    }
    public String getCurrentOjUrl() {
        return dssProperties.getOjUrl();
    }

    public String getOjKeystorePath() throws IOException {
        return dssBeanConfig.getOjKeystorePath();
    }

    public void initializeOj() throws IOException {
        if (ojContentKeyStore.getCertificates().isEmpty()) {
            throw new IOException("Le keystore DSS de bootstrap est vide. Fournissez un keystore.p12 contenant les certificats JO/LOTL de confiance.");
        }
        logger.info("Updating DSS OJ offline...");
        tlValidationJob.offlineRefresh();
        logger.info("Updating DSS OJ offline done.");
        if(refreshIsNeeded()) {
            refreshOj();
        }
    }

    public void refreshOj() throws IOException {
        logger.info("Updating DSS OJ online...");
        tlValidationJob.onlineRefresh();
        logger.info("Updating DSS OJ online done.");
    }

    public boolean refreshIsNeeded() throws IOException {
        TLValidationJobSummary summary = tlValidationJob.getSummary();
        if(summary == null) return true;
        boolean checkTl = false;
        for (LOTLInfo lotlInfo : summary.getLOTLInfos()) {
            if(!lotlInfo.getValidationCacheInfo().isValid()
                || !lotlInfo.getParsingCacheInfo().isSynchronized()
                || !lotlInfo.getDownloadCacheInfo().isSynchronized()) {
                checkTl = true;
            }
            for (TLInfo tlInfo : lotlInfo.getTLInfos()) {
                if (!tlInfo.getValidationCacheInfo().isValid()
                    || !tlInfo.getParsingCacheInfo().isSynchronized()
                    || !tlInfo.getDownloadCacheInfo().isSynchronized()) {
                    checkTl = true;
                }
            }
        }
        for (TLInfo tlInfo : summary.getOtherTLInfos()) {
            if(!tlInfo.getValidationCacheInfo().isValid()
                || !tlInfo.getParsingCacheInfo().isSynchronized()
                || !tlInfo.getDownloadCacheInfo().isSynchronized()) {
                checkTl = true;
            }
        }
        return checkTl;
    }

    @Async
    @EventListener(ContextRefreshedEvent.class)
    public void onApplicationEvent(ContextRefreshedEvent event) {
        try {
            initializeOj();
        } catch (IOException e) {
            logger.error("Error updating certificates", e);
        }
    }
}
