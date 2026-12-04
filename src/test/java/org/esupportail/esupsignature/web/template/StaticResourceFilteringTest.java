package org.esupportail.esupsignature.web.template;

import org.junit.jupiter.api.Test;
import org.springdoc.core.properties.SwaggerUiConfigProperties;
import org.springdoc.webmvc.ui.SwaggerResourceResolver;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.PropertiesLoaderUtils;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.servlet.HandlerMapping;
import org.springframework.web.servlet.resource.PathResourceResolver;
import org.springframework.web.servlet.resource.ResourceHttpRequestHandler;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.xpath.XPathFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StaticResourceFilteringTest {

    @Test
    void springdocResolvesSwaggerUiFromItsWebJar() throws Exception {
        SwaggerUiConfigProperties properties = new SwaggerUiConfigProperties();
        properties.setVersion(PropertiesLoaderUtils.loadProperties(new ClassPathResource("springdoc.config.properties"))
                .getProperty("springdoc.swagger-ui.version"));
        ResourceHttpRequestHandler handler = new ResourceHttpRequestHandler();
        handler.setLocations(List.of(new ClassPathResource("META-INF/resources/webjars/")));
        handler.setResourceResolvers(List.of(new SwaggerResourceResolver(properties),
                new PathResourceResolver()));
        handler.afterPropertiesSet();
        assertFalse(properties.getVersion().isBlank());
        assertEquals("jar", new ClassPathResource("META-INF/resources/webjars/swagger-ui/"
                + properties.getVersion() + "/index.html").getURL().getProtocol());
        for (String file : List.of("index.html", "swagger-initializer.js", "swagger-ui-bundle.js", "swagger-ui.css", "oauth2-redirect.html")) {
            MockHttpServletRequest request = new MockHttpServletRequest("GET", "/swagger-ui/" + file);
            request.setAttribute(HandlerMapping.PATH_WITHIN_HANDLER_MAPPING_ATTRIBUTE, "swagger-ui/" + file);
            MockHttpServletResponse response = new MockHttpServletResponse();
            handler.handleRequest(request, response);
            assertEquals(200, response.getStatus());
            assertTrue(response.getContentAsByteArray().length > 0);
        }
    }

    @Test
    void vendorUrlsInTemplatesAndModulesResolveToPackagedResources() throws Exception {
        Path output = Path.of("target/classes/static");
        Pattern url = Pattern.compile("/vendor/[^\\s\"'`?{}<>()]+");
        try (Stream<Path> files = Files.walk(Path.of("src/main/resources"))) {
            List<Path> sources = files.filter(Files::isRegularFile)
                    .filter(path -> path.toString().endsWith(".html") || path.toString().endsWith(".js"))
                    .toList();
            for (Path source : sources) {
                Matcher matcher = url.matcher(Files.readString(source));
                while (matcher.find()) {
                    assertFalse(Pattern.compile("/\\d+\\.\\d+\\.\\d+/").matcher(matcher.group()).find(),
                            source + " -> " + matcher.group());
                    Path resource = output.resolve(matcher.group().substring(1));
                    assertTrue(Files.exists(resource),
                            source + " -> " + resource);
                }
            }
        }
        assertFalse(Files.exists(output.resolve("vendor/axe-core")));
    }

    @Test
    void vendorResourcesSupportVersionedUrlsAndConditionalRequests() throws Exception {
        ResourceHttpRequestHandler handler = new ResourceHttpRequestHandler();
        handler.setLocations(List.of(new ClassPathResource("static/")));
        handler.afterPropertiesSet();
        for (String path : List.of("vendor/bootstrap/dist/js/bootstrap.bundle.min.js", "vendor/tiptap/tiptap.js")) {
            MockHttpServletRequest request = new MockHttpServletRequest("GET", "/" + path);
            request.setQueryString("version=cache-test");
            request.setAttribute(HandlerMapping.PATH_WITHIN_HANDLER_MAPPING_ATTRIBUTE, path);
            MockHttpServletResponse response = new MockHttpServletResponse();
            handler.handleRequest(request, response);
            assertEquals(200, response.getStatus());
            assertTrue(response.getContentAsByteArray().length > 0);
            assertTrue(response.containsHeader("Last-Modified"));

            MockHttpServletRequest cachedRequest = new MockHttpServletRequest("GET", "/" + path);
            cachedRequest.setQueryString("version=cache-test");
            cachedRequest.setAttribute(HandlerMapping.PATH_WITHIN_HANDLER_MAPPING_ATTRIBUTE, path);
            cachedRequest.addHeader("If-Modified-Since", response.getHeader("Last-Modified"));
            MockHttpServletResponse cachedResponse = new MockHttpServletResponse();
            handler.handleRequest(cachedRequest, cachedResponse);
            assertEquals(304, cachedResponse.getStatus());
        }
    }

    @Test
    void tiptapUsesLockedNpmPackagesAndIncludesTheirLicenses() throws Exception {
        com.fasterxml.jackson.databind.JsonNode packages = new com.fasterxml.jackson.databind.ObjectMapper()
                .readTree(Files.readString(Path.of("package-lock.json"))).path("packages");
        List<String> tiptapPackages = new java.util.ArrayList<>();
        packages.fieldNames().forEachRemaining(name -> {
            if (name.startsWith("node_modules/@tiptap/")) {
                tiptapPackages.add(name);
            }
        });
        assertFalse(tiptapPackages.isEmpty());
        for (String name : tiptapPackages) {
            assertEquals("3.35.1", packages.path(name).path("version").asText(), name);
        }
        Path vendor = Path.of("target/classes/static/vendor/tiptap");
        assertTrue(Files.size(vendor.resolve("tiptap.js")) > 0);
        assertTrue(Files.isRegularFile(vendor.resolve("licenses/@tiptap/core/LICENSE.md")));
        assertTrue(Files.isRegularFile(vendor.resolve("licenses/prosemirror-state/LICENSE")));
    }

    @Test
    void vendorStylesKeepTheirRelativeAssets() throws Exception {
        Path vendor = Path.of("target/classes/static/vendor");
        Pattern url = Pattern.compile("url\\(([^)]+)\\)");
        try (Stream<Path> files = Files.walk(vendor)) {
            for (Path css : files.filter(path -> path.toString().endsWith(".css")).toList()) {
                Matcher matcher = url.matcher(Files.readString(css));
                while (matcher.find()) {
                    String asset = matcher.group(1).replace("\"", "").replace("'", "").trim();
                    if (!asset.startsWith("data:") && !asset.startsWith("http") && !asset.startsWith("#")) {
                        String relative = asset.split("[?#]", 2)[0];
                        assertTrue(Files.isRegularFile(css.getParent().resolve(relative)),
                                css + " -> " + relative);
                    }
                }
            }
        }
    }

    @Test
    void copiedScriptsAndStylesResolveVersionsWithoutChangingTheirContent() throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
        String version = XPathFactory.newInstance().newXPath().evaluate("/project/version",
                factory.newDocumentBuilder().parse(Path.of("pom.xml").toFile()));
        assertFalse(version.isBlank());

        Path sourceRoot = Path.of("src/main/resources/static");
        Path outputRoot = Path.of("target/classes/static");
        try (Stream<Path> files = Files.walk(sourceRoot)) {
            List<Path> resources = files.filter(Files::isRegularFile)
                    .filter(path -> path.toString().endsWith(".js") || path.toString().endsWith(".css"))
                    .toList();
            assertFalse(resources.isEmpty());
            assertAll(resources.stream().map(source -> () -> {
                Path relative = sourceRoot.relativize(source);
                String expected = Files.readString(source)
                        .replace("@version@", version)
                        .replace("__project.version__", version);
                String actual = Files.readString(outputRoot.resolve(relative));
                assertEquals(expected, actual, relative.toString());
                Matcher vendorScript = Pattern.compile("/vendor/[^\\s\"'`]+\\.(?:mjs|js)[^\"'`]*").matcher(actual);
                while (vendorScript.find()) {
                    assertTrue(vendorScript.group().endsWith("?version=" + version),
                            relative + " -> " + vendorScript.group());
                }
            }));
        }
    }
}
