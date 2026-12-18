package org.esupportail.esupsignature.service.security;

import com.google.common.net.InternetDomainName;
import jakarta.annotation.PostConstruct;
import org.esupportail.esupsignature.config.security.TrustedDomainsProperties;
import org.esupportail.esupsignature.config.security.shib.ShibProperties;
import org.esupportail.esupsignature.service.utils.file.FileService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.io.IOException;
import java.io.InputStream;
import java.net.IDN;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

@Service
public class TrustedDomainService {

    private static final Logger logger = LoggerFactory.getLogger(TrustedDomainService.class);
    private static final String DEFAULT_CACHE_FILENAME = "esup-signature-trusted-domains.txt";
    private static final int DOWNLOAD_TIMEOUT_MILLISECONDS = 5000;

    private final ShibProperties shibProperties;
    private final TrustedDomainsProperties trustedDomainsProperties;
    private final FileService fileService;
    private final AtomicReference<Set<String>> trustedDomains = new AtomicReference<>(Set.of());

    public TrustedDomainService(ShibProperties shibProperties,
                                TrustedDomainsProperties trustedDomainsProperties,
                                FileService fileService) {
        this.shibProperties = shibProperties;
        this.trustedDomainsProperties = trustedDomainsProperties;
        this.fileService = fileService;
    }

    @PostConstruct
    public void initialize() {
        Set<String> cachedDomains = readCache();
        sanitizeCache(cachedDomains);
        replaceDomains(cachedDomains);
        refresh();
    }

    public boolean isRefreshConfigured() {
        return StringUtils.hasText(getDomainsWhiteListUrl());
    }

    private String getDomainsWhiteListUrl() {
        if (StringUtils.hasText(trustedDomainsProperties.getDomainsWhiteListUrl())) {
            return trustedDomainsProperties.getDomainsWhiteListUrl();
        }
        return shibProperties.getDomainsWhiteListUrl();
    }

    public synchronized boolean refresh() {
        String sourceUrl = getDomainsWhiteListUrl();
        if (!StringUtils.hasText(sourceUrl)) {
            replaceDomains(Set.of());
            return false;
        }
        try (InputStream inputStream = fileService.getFileFromUrl(sourceUrl,
                DOWNLOAD_TIMEOUT_MILLISECONDS, DOWNLOAD_TIMEOUT_MILLISECONDS)) {
            Set<String> downloadedDomains = parseDomains(inputStream);
            if (downloadedDomains.isEmpty()) {
                logger.warn("La source {} ne contient aucun nom de domaine valide, conservation du dernier cache valide",
                        sourceUrl);
                return false;
            }
            writeCache(downloadedDomains);
            replaceDomains(downloadedDomains);
            logger.debug("Liste des domaines de confiance mise à jour : {} domaines communautaires", downloadedDomains.size());
            return true;
        } catch (Exception e) {
            logger.warn("Impossible de mettre à jour la liste des domaines de confiance, conservation du dernier cache valide : {}", e.getMessage());
            return false;
        }
    }

    public boolean isTrusted(String domain) {
        String normalizedDomain = normalizeDomain(domain);
        return normalizedDomain != null && trustedDomains.get().contains(normalizedDomain);
    }

    public boolean isTrustedIssuer(URI issuer) {
        if (issuer == null || !StringUtils.hasText(issuer.getHost()) || issuer.getUserInfo() != null
                || issuer.getFragment() != null || issuer.getQuery() != null) {
            return false;
        }
        String normalizedHost = normalizeDomain(issuer.getHost());
        if (normalizedHost == null) {
            return false;
        }
        for (String trustedDomain : trustedDomains.get()) {
            if (normalizedHost.equals(trustedDomain) || normalizedHost.endsWith("." + trustedDomain)) {
                return true;
            }
        }
        return false;
    }

    public boolean isSecureIssuer(URI issuer) {
        if (issuer == null || !StringUtils.hasText(issuer.getScheme())) {
            return false;
        }
        if ("https".equalsIgnoreCase(issuer.getScheme())) {
            return true;
        }
        if (!"http".equalsIgnoreCase(issuer.getScheme())) {
            return false;
        }
        String host = issuer.getHost();
        return "localhost".equalsIgnoreCase(host) || "127.0.0.1".equals(host)
                || "::1".equals(host) || "[::1]".equals(host);
    }

    private void replaceDomains(Collection<String> remoteDomains) {
        Set<String> mergedDomains = new LinkedHashSet<>();
        addNormalizedDomains(mergedDomains, remoteDomains);
        addNormalizedDomains(mergedDomains, trustedDomainsProperties.getAdditional());
        trustedDomains.set(Collections.unmodifiableSet(mergedDomains));
    }

    private void addNormalizedDomains(Set<String> target, Collection<String> domains) {
        if (domains == null) {
            return;
        }
        for (String domain : domains) {
            String normalizedDomain = normalizeDomain(domain);
            if (normalizedDomain != null) {
                target.add(normalizedDomain);
            }
        }
    }

    private Set<String> parseDomains(InputStream inputStream) throws IOException {
        if (inputStream == null) {
            return Set.of();
        }
        Set<String> result = new LinkedHashSet<>();
        String content = new String(inputStream.readAllBytes(), StandardCharsets.UTF_8);
        for (String line : content.lines().toList()) {
            String domainLine = extractDomainLine(line);
            for (String token : domainLine.split("[\\s,;]+")) {
                String normalizedDomain = extractRegistrableDomain(token);
                if (normalizedDomain != null) {
                    result.add(normalizedDomain);
                }
            }
        }
        return result;
    }

    private String extractDomainLine(String line) {
        String strippedLine = line.strip();
        if (strippedLine.startsWith("##")) {
            return strippedLine.substring(2).strip();
        }
        if (strippedLine.startsWith("#")) {
            return "";
        }
        int commentIndex = strippedLine.indexOf('#');
        return commentIndex >= 0 ? strippedLine.substring(0, commentIndex) : strippedLine;
    }

    private String extractRegistrableDomain(String domain) {
        String normalizedDomain = normalizeDomain(domain);
        if (normalizedDomain == null) {
            return null;
        }
        try {
            InternetDomainName internetDomainName = InternetDomainName.from(normalizedDomain);
            if (internetDomainName.isUnderPublicSuffix()) {
                return internetDomainName.topPrivateDomain().toString();
            }
        } catch (IllegalArgumentException e) {
            return null;
        }
        return normalizedDomain;
    }

    private String normalizeDomain(String domain) {
        if (!StringUtils.hasText(domain)) {
            return null;
        }
        String candidate = domain.strip().toLowerCase(Locale.ROOT);
        while (candidate.endsWith(".")) {
            candidate = candidate.substring(0, candidate.length() - 1);
        }
        if (candidate.startsWith("*.")) {
            candidate = candidate.substring(2);
        }
        if (candidate.matches("[0-9.]+") || candidate.contains(":")) {
            return null;
        }
        try {
            String asciiDomain = IDN.toASCII(candidate, IDN.USE_STD3_ASCII_RULES);
            if (asciiDomain.isEmpty() || asciiDomain.length() > 253 || !asciiDomain.contains(".")) {
                return null;
            }
            return asciiDomain;
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private Set<String> readCache() {
        Path cachePath = getCachePath();
        if (!Files.isRegularFile(cachePath)) {
            return Set.of();
        }
        try (InputStream inputStream = Files.newInputStream(cachePath)) {
            return parseDomains(inputStream);
        } catch (IOException e) {
            logger.warn("Impossible de lire le cache des domaines de confiance : {}", e.getMessage());
            return Set.of();
        }
    }

    private void writeCache(Set<String> domains) throws IOException {
        Path cachePath = getCachePath();
        Path parent = cachePath.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Path temporaryPath = Files.createTempFile(parent, cachePath.getFileName().toString(), ".tmp");
        try {
            String content = domains.isEmpty()
                    ? ""
                    : String.join(System.lineSeparator(), domains) + System.lineSeparator();
            Files.writeString(temporaryPath, content,
                    StandardCharsets.UTF_8);
            try {
                Files.move(temporaryPath, cachePath, StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temporaryPath, cachePath, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temporaryPath);
        }
    }

    private void sanitizeCache(Set<String> cachedDomains) {
        Path cachePath = getCachePath();
        if (!Files.isRegularFile(cachePath)) {
            return;
        }
        try {
            writeCache(cachedDomains);
        } catch (IOException e) {
            logger.warn("Impossible de nettoyer le cache des domaines de confiance : {}", e.getMessage());
        }
    }

    private Path getCachePath() {
        if (StringUtils.hasText(trustedDomainsProperties.getCacheFile())) {
            return Path.of(trustedDomainsProperties.getCacheFile()).toAbsolutePath().normalize();
        }
        return Path.of(System.getProperty("java.io.tmpdir"), DEFAULT_CACHE_FILENAME).toAbsolutePath().normalize();
    }
}
