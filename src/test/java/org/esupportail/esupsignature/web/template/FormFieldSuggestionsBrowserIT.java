package org.esupportail.esupsignature.web.template;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class FormFieldSuggestionsBrowserIT {
    @Test
    void suggestionsFollowSourceAndTypeAndPreserveFreeTextAndCombinations() throws Exception {
        String source = Files.readString(Path.of("src/main/resources/static/js/modules/ui/forms/FormFieldsUi.js"))
                .replaceAll("(?m)^import .*;\\R", "").replace("export class FormFieldsUi", "window.FormFieldsUi = class FormFieldsUi");
        try (Playwright playwright = Playwright.create();
             Browser browser = playwright.chromium().launch()) {
            Page page = browser.newPage();
            page.setContent("""
                    <select id="valueServiceName_1"><option>ldap</option><option>oidc</option><option>rest</option><option>default</option></select>
                    <select id="valueType_1"><option>system</option><option selected>person</option><option>claims</option><option>organizationalUnit</option></select>
                    <input id="es-value-return-1" name="valueReturn" list="es-value-return-suggestions-1" value="legacy;custom">
                    <datalist id="es-value-return-suggestions-1"></datalist>
                    <datalist id="es-field-attribute-suggestions">
                      <option data-service="ldap:person" value="employeeCode"></option>
                      <option data-service="ldap:organizationalUnit" value="description"></option>
                      <option data-service="oidc:claims" value="titre"></option>
                      <option data-service="default:system" value="currentUser"></option>
                    </datalist>
                    """);
            page.addScriptTag(new Page.AddScriptTagOptions().setContent(source));
            page.evaluate("window.updateSuggestions = () => FormFieldsUi.prototype.updateAttributeSuggestions('1')");
            page.evaluate("updateSuggestions()");
            assertThat(page.locator("#es-value-return-1").inputValue()).isEqualTo("legacy;custom");
            assertThat(page.locator("#es-value-return-suggestions-1 option").getAttribute("value")).isEqualTo("legacy;employeeCode");
            page.locator("#valueServiceName_1").selectOption("oidc");
            page.locator("#valueType_1").selectOption("claims");
            page.locator("#es-value-return-1").fill("unlisted");
            page.evaluate("updateSuggestions()");
            assertThat(page.locator("#es-value-return-suggestions-1 option").getAttribute("value")).isEqualTo("titre");
            assertThat(page.locator("#es-value-return-1").inputValue()).isEqualTo("unlisted");
            page.locator("#valueServiceName_1").selectOption("ldap");
            page.locator("#valueType_1").selectOption("organizationalUnit");
            page.evaluate("updateSuggestions()");
            assertThat(page.locator("#es-value-return-suggestions-1 option").getAttribute("value")).isEqualTo("description");
            page.locator("#valueServiceName_1").selectOption("default");
            page.locator("#valueType_1").selectOption("system");
            page.evaluate("updateSuggestions()");
            assertThat(page.locator("#es-value-return-suggestions-1 option").getAttribute("value")).isEqualTo("currentUser");
            assertThat(page.locator("#es-value-return-1").inputValue()).isEqualTo("unlisted");
            page.locator("#valueServiceName_1").selectOption("rest");
            page.evaluate("updateSuggestions()");
            assertThat(page.locator("#es-value-return-suggestions-1 option").count()).isZero();
        }
    }
}
