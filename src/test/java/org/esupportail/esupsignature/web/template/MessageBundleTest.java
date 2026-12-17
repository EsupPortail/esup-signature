package org.esupportail.esupsignature.web.template;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class MessageBundleTest {

    private static final Pattern MESSAGE_ARGUMENT = Pattern.compile("\\{\\d+}");

    private static final Pattern STATIC_TEMPLATE_MESSAGE = Pattern.compile("#\\{([A-Za-z0-9_.-]+)");

    @ParameterizedTest
    @ValueSource(strings = {"messages_en.properties", "messages_es.properties"})
    void translatedBundlesContainEveryDefaultKeyWithTheSameArguments(String resourceName) throws IOException {
        Properties defaultMessages = loadMessages("i18n/messages.properties");
        Properties translatedMessages = loadMessages("i18n/" + resourceName);

        Set<String> missingKeys = new TreeSet<>(defaultMessages.stringPropertyNames());
        missingKeys.removeAll(translatedMessages.stringPropertyNames());
        Set<String> unexpectedKeys = new TreeSet<>(translatedMessages.stringPropertyNames());
        unexpectedKeys.removeAll(defaultMessages.stringPropertyNames());
        assertThat(translatedMessages.stringPropertyNames())
                .withFailMessage("%s%nMissing keys: %s%nUnexpected keys: %s", resourceName, missingKeys, unexpectedKeys)
                .containsExactlyInAnyOrderElementsOf(defaultMessages.stringPropertyNames());

        for (String key : defaultMessages.stringPropertyNames()) {
            assertThat(argumentsOf(translatedMessages.getProperty(key)))
                    .as("Message arguments for key %s in %s", key, resourceName)
                    .containsExactlyInAnyOrderElementsOf(argumentsOf(defaultMessages.getProperty(key)));
        }
    }

    @Test
    void englishBundleProvidesRequiredMessages() throws IOException {
        Properties englishMessages = loadMessages("i18n/messages_en.properties");
        for (String key : List.of("businessactiontype.REQUEST_CREATED", "dssclient.error.user.cancel",
                "label.validation.results", "proofDossier.field.issuingInstance")) {
            assertThat(englishMessages.getProperty(key)).as(key).isNotBlank();
        }
    }

    @Test
    void templatesOnlyUseExistingStaticMessageKeys() throws IOException {
        Properties defaultMessages = loadMessages("i18n/messages.properties");
        Path templatesDirectory = Path.of("src/main/resources/templates");

        try (java.util.stream.Stream<Path> paths = Files.walk(templatesDirectory)) {
            List<Path> templates = paths
                    .filter(path -> path.toString().endsWith(".html"))
                    .toList();

            for (Path template : templates) {
                String content = Files.readString(template, StandardCharsets.UTF_8);
                Matcher matcher = STATIC_TEMPLATE_MESSAGE.matcher(content);
                while (matcher.find()) {
                    assertThat(defaultMessages.containsKey(matcher.group(1)))
                            .as("Message key %s used by %s", matcher.group(1), template)
                            .isTrue();
                }
            }
        }
    }

    @Test
    void everyOfficialRgaaItemHasADistinctSimpleLabel() throws IOException {
        Properties messages = loadMessages("i18n/messages.properties");
        Set<String> officialItems = new HashSet<>();
        Set<String> simpleItems = new HashSet<>();
        for (String key : messages.stringPropertyNames()) {
            if (key.startsWith("rgaa.reference.test.") || key.startsWith("rgaa.reference.criterion.")) {
                String suffix = key.substring("rgaa.reference.".length());
                officialItems.add(suffix);
                String simple = messages.getProperty("rgaa.simple." + suffix);
                assertThat(simple).as("Simple label for %s", key).isNotBlank()
                        .doesNotContain("\n").isNotEqualTo(messages.getProperty(key));
            }
            if (key.startsWith("rgaa.simple.test.") || key.startsWith("rgaa.simple.criterion.")) {
                simpleItems.add(key.substring("rgaa.simple.".length()));
            }
        }
        assertThat(officialItems).hasSize(364).containsExactlyInAnyOrderElementsOf(simpleItems);
    }

    private Properties loadMessages(String resourceName) throws IOException {
        Properties properties = new Properties();
        ClassLoader classLoader = MessageBundleTest.class.getClassLoader();
        try (InputStream inputStream = classLoader.getResourceAsStream(resourceName)) {
            assertThat(inputStream).as("Resource %s", resourceName).isNotNull();
            properties.load(new InputStreamReader(inputStream, StandardCharsets.UTF_8));
        }
        return properties;
    }

    private Set<String> argumentsOf(String message) {
        Set<String> arguments = new HashSet<>();
        Matcher matcher = MESSAGE_ARGUMENT.matcher(message);
        while (matcher.find()) {
            arguments.add(matcher.group());
        }
        return arguments;
    }
}
