package org.esupportail.esupsignature.security;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TemplateCspSafetyTest {

    @ParameterizedTest
    @ValueSource(strings = {
            "user/wizard/wiz-self-sign", "user/wizard/wiz-fast-sign",
            "user/wizard/wiz-workflow-sign", "user/wizard/wiz-new-workflow-step",
            "user/signbooks/includes/list-elem"
    })
    void htmxFragmentsMustNotDependOnInlineJavascript(String template) throws IOException {
        String html = Files.readString(Path.of("src/main/resources/templates/" + template + ".html"));
        assertFalse(Pattern.compile("(?i)\\b(?:th:)?on[a-z]+\\s*=").matcher(html).find(), template);
        assertFalse(Pattern.compile("(?is)<script(?![^>]*\\bsrc=)[^>]*>\\s*\\S+").matcher(html).find(), template);
    }

    private static final Pattern INLINE_CONFIRM_HANDLER = Pattern.compile(
            "(?is)(?:th:)?on[a-z]+\\s*=\\s*(?:\"[^\"]*\\bconfirm\\s*\\(|'[^']*\\bconfirm\\s*\\()"
    );

    @Test
    void confirmationsShouldNotUseInlineEventHandlers() throws IOException {
        Path templatesDirectory = Path.of("src/main/resources/templates");
        List<String> violations = new ArrayList<>();

        try(Stream<Path> paths = Files.walk(templatesDirectory)) {
            paths.filter(path -> path.toString().endsWith(".html"))
                    .forEach(path -> findInlineConfirmHandler(path, violations));
        }

        assertTrue(violations.isEmpty(),
                "Les confirmations inline sont bloquées par la CSP et laissent le formulaire partir sans confirmation : "
                        + String.join(", ", violations));
    }

    @Test
    void adminFormSignsShouldUseAnExternalBootstrapScript() throws IOException {
        String template = Files.readString(Path.of("src/main/resources/templates/admin/forms/signs.html"));

        assertTrue(template.contains("AdminFormSignsBootstrap.js"));
        assertTrue(Pattern.compile("(?is)<script(?![^>]*\\bsrc=)[^>]*>\\s*\\S+").matcher(template).results().findAny().isEmpty(),
                "Le JavaScript inline de la vue des signatures est bloqué par la CSP");
    }

    @Test
    void adminFormFieldsShouldUseAnExternalBootstrapScript() throws IOException {
        String template = Files.readString(Path.of("src/main/resources/templates/admin/forms/fields.html"));

        assertTrue(template.contains("AdminFormFieldsBootstrap.js"));
        assertTrue(Pattern.compile("(?is)<script(?![^>]*\\bsrc=)[^>]*>\\s*\\S+").matcher(template).results().findAny().isEmpty(),
                "Le JavaScript inline de la vue des champs est bloqué par la CSP");
    }

    @Test
    void highlightJsInitializationShouldNotBeInline() throws IOException {
        List<Path> templates = List.of(
                Path.of("src/main/resources/templates/user/validation/result.html"),
                Path.of("src/main/resources/templates/public/control.html")
        );

        for(Path templatePath : templates) {
            String template = Files.readString(templatePath);
            assertTrue(!template.contains("hljs.highlightAll();"),
                    "L'initialisation de Highlight.js doit être chargée depuis un script externe : " + templatePath);
            assertTrue(template.contains("ValidationResultBootstrap.js"),
                    "Le bootstrap externe du résultat de validation est absent : " + templatePath);
            assertTrue(Pattern.compile("(?is)<script(?![^>]*\\bsrc=)[^>]*>\\s*\\S+").matcher(template).results().findAny().isEmpty(),
                    "Le JavaScript inline est bloqué par la CSP : " + templatePath);
        }
    }

    @Test
    void detailedReportControlsShouldBeHandledByTheExternalScript() throws IOException {
        String template = Files.readString(Path.of("src/main/resources/templates/user/validation/result.html"));
        String bootstrapScript = Files.readString(Path.of(
                "src/main/resources/static/js/modules/bootstrap/ValidationResultBootstrap.js"));

        assertFalse(template.contains("switch-annotations"),
                "Les annotations du rapport détaillé doivent être affichées directement");
        assertFalse(template.contains("onclick=\"window.print();\""),
                "L'impression inline est bloquée par la CSP");
        assertTrue(bootstrapScript.contains("event.preventDefault();")
                        && bootstrapScript.contains("displayDetailedReportTarget"),
                "Les liens internes DSS doivent être interceptés pour ne pas être résolus depuis <base href=\"/\">");
    }

    @Test
    void captchaShouldNotDependOnAThirdPartyScript() throws IOException {
        String head = Files.readString(Path.of("src/main/resources/templates/fragments/layout/head.html"));
        String fullHead = Files.readString(Path.of("src/main/resources/templates/fragments/layout/head-full.html"));
        String signin = Files.readString(Path.of("src/main/resources/templates/signin.html"));
        String signinScript = Files.readString(Path.of(
                "src/main/resources/static/js/modules/bootstrap/SigninBootstrap.js"));

        assertFalse(head.contains("js-captcha") || fullHead.contains("js-captcha"),
                "Le CAPTCHA ne doit pas charger un script tiers bloqué par la CSP");
        assertTrue(signin.contains("id=\"es-id-captcha-input\"")
                        && signin.contains("id=\"es-id-captcha-challenge\"")
                        && signin.contains("SigninBootstrap.js"),
                "La vue de connexion doit déclarer les éléments utilisés par le CAPTCHA local");
        assertFalse(signinScript.contains("window.jCaptcha"),
                "Le CAPTCHA local ne doit plus dépendre de l'ancienne bibliothèque js-captcha");
    }

    private void findInlineConfirmHandler(Path path, List<String> violations) {
        try {
            String template = Files.readString(path);
            if(INLINE_CONFIRM_HANDLER.matcher(template).find()) {
                violations.add(path.toString());
            }
        } catch(IOException e) {
            throw new IllegalStateException("Impossible de lire le template " + path, e);
        }
    }
}
