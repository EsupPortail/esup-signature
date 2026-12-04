package org.esupportail.esupsignature.config;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class MessageBundlesTest {

    private static final Path BUNDLES = Path.of("src/main/resources/i18n");
    private static final List<String> BUNDLE_NAMES = List.of(
            "messages.properties", "messages_en.properties", "messages_es.properties");
    private static final List<String> REMOVED_KEYS = List.of(
            "signButtons.signatures",
            "signButtons.printDatamatrix",
            "signRequestTools.hiddenVisaUnavailable",
            "adminForm.noTemplate",
            "adminWorkflow.general",
            "adminWorkflow.featured",
            "adminWorkflow.allowedDelegations",
            "adminWorkflow.options",
            "adminWorkflow.communication",
            "adminWorkflow.welcomeMessage",
            "adminWorkflow.importConfiguration",
            "adminWorkflow.importWorkflow",
            "adminForm.deleteFormConfirm",
            "client.signature.draw",
            "accessibility.contrast.short",
            "adminForm.trash.available");
    private static final Set<String> SOURCE_EXTENSIONS = Set.of("java", "html", "js", "json", "xml");
    private static final Pattern ARGUMENT = Pattern.compile("\\{(\\d+)(?:[,}])");
    private static final Pattern QUOTED_PREFIX = Pattern.compile("[\"']([\\w]+(?:\\.[\\w]+)*\\.)[\"']");

    @Test
    void bundlesHaveUniqueKeysInTheSameOrderAndTheSameArgumentsAsFrench() throws IOException {
        Map<String, String> french = loadBundle("messages.properties");
        for (String name : BUNDLE_NAMES) {
            Map<String, String> translated = loadBundle(name);
            assertThat(new ArrayList<>(translated.keySet())).as(name)
                    .containsExactlyElementsOf(french.keySet());
            for (String key : french.keySet()) {
                assertThat(arguments(translated.get(key))).as("%s: %s", name, key)
                        .isEqualTo(arguments(french.get(key)));
            }
            assertThat(translated.get("rgaa.title")).isNotBlank();
            assertThat(translated.keySet()).doesNotContainAnyElementsOf(REMOVED_KEYS);
        }
        assertThat(french.get("rgaa.title")).isEqualTo("Accessibilité");
        assertThat(loadBundle("messages_en.properties").get("rgaa.title")).isEqualTo("Accessibility");
        assertThat(loadBundle("messages_es.properties").get("rgaa.title")).isEqualTo("Accesibilidad");
    }

    @Test
    void removedKeysHaveNoDirectReferencesOrMatchingDynamicPrefixesInApplicationSources() throws IOException {
        // This audited list is deliberately conservative: unreferenced keys in dynamic families stay.
        // External templates and configuration cannot be proved unused by a source-level test.
        Pattern removedReference = Pattern.compile("(?<![\\w.])(?:"
                + String.join("|", REMOVED_KEYS.stream().map(Pattern::quote).toList()) + ")(?![\\w.])");
        try (Stream<Path> paths = Files.walk(Path.of("src/main"))) {
            List<Path> sources = paths.filter(Files::isRegularFile).filter(this::isApplicationSource).toList();
            for (Path source : sources) {
                String content = Files.readString(source, StandardCharsets.UTF_8);
                assertThat(removedReference.matcher(content).find()).as("Reference in %s", source).isFalse();
                Matcher prefixes = QUOTED_PREFIX.matcher(content);
                while (prefixes.find()) {
                    String prefix = prefixes.group(1);
                    assertThat(REMOVED_KEYS).as("Dynamic prefix %s in %s", prefix, source)
                            .noneMatch(key -> key.startsWith(prefix));
                }
            }
        }
    }

    @Test
    void userHelpIsTranslatedAndOfficialFrenchReferencesArePreserved() throws IOException {
        Map<String, String> french = loadBundle("messages.properties");
        for (String name : List.of("messages_en.properties", "messages_es.properties")) {
            Map<String, String> translated = loadBundle(name);
            for (String key : french.keySet()) {
                if (key.startsWith("client.help.")) {
                    assertThat(translated.get(key)).as("%s: %s", name, key)
                            .isNotBlank().isNotEqualTo(french.get(key));
                }
                if (key.startsWith("rgaa.reference.") || key.startsWith("rgaa.simple.criterion.")
                        || key.startsWith("rgaa.simple.test.")) {
                    assertThat(translated.get(key)).as("French reference %s: %s", name, key)
                            .isEqualTo(french.get(key));
                }
            }
        }
    }

    private Map<String, String> loadBundle(String name) throws IOException {
        Map<String, String> entries = new LinkedHashMap<>();
        Properties properties = new Properties() {
            @Override
            public synchronized Object put(Object key, Object value) {
                assertThat(entries).as("Duplicate in %s: %s", name, key).doesNotContainKey((String) key);
                entries.put((String) key, (String) value);
                return super.put(key, value);
            }
        };
        try (Reader reader = Files.newBufferedReader(BUNDLES.resolve(name), StandardCharsets.UTF_8)) {
            properties.load(reader);
        }
        return entries;
    }

    private Set<String> arguments(String message) {
        Set<String> arguments = new LinkedHashSet<>();
        Matcher matcher = ARGUMENT.matcher(message);
        while (matcher.find()) {
            arguments.add(matcher.group(1));
        }
        return arguments;
    }

    private boolean isApplicationSource(Path path) {
        String name = path.getFileName().toString();
        int separator = name.lastIndexOf('.');
        if (separator >= 0) {
            return SOURCE_EXTENSIONS.contains(name.substring(separator + 1));
        }
        return false;
    }
}
