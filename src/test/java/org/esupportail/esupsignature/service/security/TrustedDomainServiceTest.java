package org.esupportail.esupsignature.service.security;

import org.esupportail.esupsignature.ExpectedErrorLogsExtension;
import org.junit.jupiter.api.extension.RegisterExtension;

import org.esupportail.esupsignature.config.security.TrustedDomainsProperties;
import org.esupportail.esupsignature.config.security.shib.ShibProperties;
import org.esupportail.esupsignature.service.utils.file.FileService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class TrustedDomainServiceTest {

    @RegisterExtension
    final ExpectedErrorLogsExtension expectedLogs = new ExpectedErrorLogsExtension(TrustedDomainService.class);

    @TempDir
    Path temporaryDirectory;

    @Test
    void mergesCommunityAndAdditionalDomainsAndMatchesOnlyDomainBoundaries() throws Exception {
        ShibProperties shibProperties = new ShibProperties();
        shibProperties.setDomainsWhiteListUrl("https://domains.example.org/list.txt");
        TrustedDomainsProperties properties = new TrustedDomainsProperties();
        properties.setAdditional(List.of("custom.example.net"));
        properties.setCacheFile(temporaryDirectory.resolve("domains.txt").toString());
        FileService fileService = mock(FileService.class);
        when(fileService.getFileFromUrl(shibProperties.getDomainsWhiteListUrl(), 5000, 5000))
                .thenReturn(new ByteArrayInputStream(("## idp.univ-example.fr\n192.0.2.10\n"
                        + "## cas.st-cyr.terre.defense.gouv.fr\n192.0.2.11\n"
                        + "# commentaire\n")
                        .getBytes(StandardCharsets.UTF_8)));
        TrustedDomainService service = new TrustedDomainService(shibProperties, properties, fileService);

        service.initialize();

        assertThat(service.isTrusted("univ-example.fr")).isTrue();
        assertThat(service.isTrusted("custom.example.net")).isTrue();
        assertThat(service.isTrusted("idp.univ-example.fr")).isFalse();
        assertThat(service.isTrusted("eviluniv-example.fr")).isFalse();
        assertThat(service.isTrustedIssuer(java.net.URI.create("https://signature.univ-example.fr"))).isTrue();
        assertThat(service.isTrusted("defense.gouv.fr")).isTrue();
        assertThat(service.isTrusted("gouv.fr")).isFalse();
    }

    @Test
    void keepsTheLastValidCacheWhenTheRemoteSourceIsUnavailable() throws Exception {
        ShibProperties shibProperties = new ShibProperties();
        shibProperties.setDomainsWhiteListUrl("https://domains.example.org/list.txt");
        TrustedDomainsProperties properties = new TrustedDomainsProperties();
        properties.setCacheFile(temporaryDirectory.resolve("domains.txt").toString());
        FileService onlineFileService = mock(FileService.class);
        when(onlineFileService.getFileFromUrl(shibProperties.getDomainsWhiteListUrl(), 5000, 5000))
                .thenReturn(new ByteArrayInputStream("cached-domain.org\n".getBytes(StandardCharsets.UTF_8)));
        TrustedDomainService onlineService = new TrustedDomainService(shibProperties, properties, onlineFileService);
        onlineService.initialize();
        FileService offlineFileService = mock(FileService.class);
        when(offlineFileService.getFileFromUrl(shibProperties.getDomainsWhiteListUrl(), 5000, 5000))
                .thenThrow(new IOException("offline"));
        TrustedDomainService offlineService = new TrustedDomainService(shibProperties, properties, offlineFileService);

        offlineService.initialize();

        assertThat(offlineService.isTrusted("cached-domain.org")).isTrue();
    }

    @Test
    void extractsDomainsFromDoubleHashHeadersAndCleansIpAddressesFromCache() throws Exception {
        Path cachePath = temporaryDirectory.resolve("domains.txt");
        Files.writeString(cachePath, "194.57.3.28\n2001:db8::1\n", StandardCharsets.UTF_8);
        ShibProperties shibProperties = new ShibProperties();
        shibProperties.setDomainsWhiteListUrl("https://addresses.example.org/list.txt");
        TrustedDomainsProperties properties = new TrustedDomainsProperties();
        properties.setAdditional(List.of("local.example.org"));
        properties.setCacheFile(cachePath.toString());
        FileService fileService = mock(FileService.class);
        when(fileService.getFileFromUrl(shibProperties.getDomainsWhiteListUrl(), 5000, 5000))
                .thenReturn(new ByteArrayInputStream(("## idp.univ-rouen.fr\n193.52.152.65\n")
                        .getBytes(StandardCharsets.UTF_8)));
        TrustedDomainService service = new TrustedDomainService(shibProperties, properties, fileService);

        service.initialize();

        assertThat(service.isTrusted("194.57.3.28")).isFalse();
        assertThat(service.isTrustedIssuer(java.net.URI.create("https://194.57.3.28"))).isFalse();
        assertThat(service.isTrusted("local.example.org")).isTrue();
        assertThat(service.isTrusted("univ-rouen.fr")).isTrue();
        assertThat(service.isTrustedIssuer(java.net.URI.create("https://dsi-7.univ-rouen.fr"))).isTrue();
        assertThat(Files.readString(cachePath, StandardCharsets.UTF_8)).isEqualTo("univ-rouen.fr\n");
    }
}
