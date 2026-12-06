package org.esupportail.esupsignature.web.template;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

class JavaScriptImportsTest {
    private static final Path STATIC = Path.of("src/main/resources/static");
    private static final Pattern IMPORT = Pattern.compile("\\b(?:from\\s*|import\\s*\\(\\s*|import\\s*)['\"]([^'\"]+)['\"]");

    @Test
    void localModuleImportsUseOneVersionedUrlAndResolveToExistingFiles() throws Exception {
        try (Stream<Path> paths = Files.walk(STATIC.resolve("js"))) {
            for (Path path : paths.filter(file -> file.toString().endsWith(".js")).toList()) {
                Matcher imports = IMPORT.matcher(Files.readString(path));
                while (imports.find()) {
                    String url = imports.group(1);
                    if (!url.startsWith(".") && !url.startsWith("/js/")) {
                        continue;
                    }
                    assertThat(url).as(path + " imports " + url).endsWith(".js?version=@resource.version@");
                    String modulePath = url.substring(0, url.indexOf('?'));
                    Path importedFile;
                    if (modulePath.startsWith("/js/")) {
                        importedFile = STATIC.resolve(modulePath.substring(1));
                    } else {
                        importedFile = path.getParent().resolve(modulePath).normalize();
                    }
                    assertThat(importedFile).as(path + " imports " + url).isRegularFile();
                }
            }
        }
    }
}
