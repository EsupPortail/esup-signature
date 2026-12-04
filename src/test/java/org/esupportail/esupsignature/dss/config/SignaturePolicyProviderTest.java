package org.esupportail.esupsignature.dss.config;

import com.sun.net.httpserver.HttpServer;
import eu.europa.esig.dss.model.DSSDocument;
import eu.europa.esig.dss.model.InMemoryDocument;
import eu.europa.esig.dss.spi.policy.SignaturePolicyProvider;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

class SignaturePolicyProviderTest {

    private final DSSBeanConfig configuration = new DSSBeanConfig(new DSSProperties(), null, null);

    @Test
    void shouldNotDownloadPoliciesReferencedBySignatures() throws Exception {
        AtomicInteger requests = new AtomicInteger();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/policy", exchange -> {
            requests.incrementAndGet();
            exchange.sendResponseHeaders(200, -1);
            exchange.close();
        });
        server.start();
        try {
            SignaturePolicyProvider provider = configuration.signaturePolicyProvider();
            String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/policy";

            assertNull(provider.getSignaturePolicyByUrl(url));
            assertNull(provider.getSignaturePolicy("urn:untrusted:policy", url));
            assertEquals(0, requests.get());
        } finally {
            server.stop(0);
        }
    }

    @Test
    void shouldStillResolveExplicitlyRegisteredPolicies() {
        SignaturePolicyProvider provider = configuration.signaturePolicyProvider();
        DSSDocument policy = new InMemoryDocument(new byte[] {1, 2, 3});
        provider.setSignaturePoliciesById(Map.of("urn:trusted:policy", policy));
        provider.setSignaturePoliciesByUrl(Map.of("https://trusted.example/policy", policy));

        assertSame(policy, provider.getSignaturePolicy("urn:trusted:policy", "https://untrusted.example/policy"));
        assertSame(policy, provider.getSignaturePolicyByUrl("https://trusted.example/policy"));
    }
}
