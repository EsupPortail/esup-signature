package org.esupportail.esupsignature.web.template;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import org.esupportail.esupsignature.dto.page.user.share.UserShareViewDto;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.thymeleaf.context.Context;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

import java.util.Locale;
import java.util.Set;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;

class UserShareBrowserIT {
    @Test
    void creationLeavesPreviousSignBooksDisabledAndCheckboxSubmitsExplicitChoice() {
        checkOption("list", false);
    }

    @Test
    void editingRestoresPreviousSignBooksChoice() {
        checkOption("update", true);
    }

    private void checkOption(String template, boolean included) {
        ClassLoaderTemplateResolver classLoaderTemplateResolver = new ClassLoaderTemplateResolver();
        classLoaderTemplateResolver.setPrefix("templates/");
        classLoaderTemplateResolver.setSuffix(".html");
        SpringTemplateEngine springTemplateEngine = new SpringTemplateEngine();
        springTemplateEngine.setTemplateResolver(classLoaderTemplateResolver);
        ResourceBundleMessageSource resourceBundleMessageSource = new ResourceBundleMessageSource();
        resourceBundleMessageSource.setBasename("i18n/messages");
        resourceBundleMessageSource.setFallbackToSystemLocale(false);
        resourceBundleMessageSource.setDefaultEncoding("UTF-8");
        springTemplateEngine.setTemplateEngineMessageSource(resourceBundleMessageSource);
        Context context = new Context(Locale.FRENCH);
        UserShareViewDto userShareViewDto = new UserShareViewDto();
        userShareViewDto.setIncludePreviousSignBooks(included);
        context.setVariable("userShare", userShareViewDto);
        String optionId = "es-share-previous-signbooks-option";
        String checkboxId = "es-share-include-previous-signbooks";
        if (template.equals("update")) {
            optionId = "es-share-edit-previous-signbooks-option";
            checkboxId = "es-share-edit-include-previous-signbooks";
        }
        String html = springTemplateEngine.process("user/users/shares/" + template,
                Set.of("#" + optionId), context);
        try (Playwright playwright = Playwright.create();
             Browser browser = playwright.chromium().launch(new BrowserType.LaunchOptions().setHeadless(true));
             Page page = browser.newPage()) {
            page.setContent("<form>" + html + "</form>");
            assertThat(page.locator("#" + checkboxId)).hasCount(1);
            if (included) {
                assertThat(page.locator("#" + checkboxId)).isChecked();
            } else {
                assertThat(page.locator("#" + checkboxId)).not().isChecked();
            }
            page.locator("#" + checkboxId).check();
            assertEquals("on", page.evaluate("() => new FormData(document.querySelector('form')).get('includePreviousSignBooks')"));
            page.locator("#" + checkboxId).uncheck();
            assertEquals(null, page.evaluate("() => new FormData(document.querySelector('form')).get('includePreviousSignBooks')"));
        }
    }
}
