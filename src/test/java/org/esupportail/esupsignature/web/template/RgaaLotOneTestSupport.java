package org.esupportail.esupsignature.web.template;

import com.microsoft.playwright.Locator;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.thymeleaf.context.Context;
import org.thymeleaf.context.IContext;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

import java.util.Locale;
import java.util.ResourceBundle;
import java.util.Set;

final class RgaaLotOneTestSupport {
    private RgaaLotOneTestSupport() {
    }

    static String translatedMessage(String key) {
        return ResourceBundle.getBundle("i18n/messages", Locale.FRENCH,
                ResourceBundle.Control.getNoFallbackControl(ResourceBundle.Control.FORMAT_DEFAULT)).getString(key);
    }

    static Document render(String template, String... selectors) {
        return render(template, new Context(Locale.FRENCH), selectors);
    }

    static Document render(String template, IContext context, String... selectors) {
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("i18n/messages");
        messages.setDefaultEncoding("UTF-8");
        messages.setFallbackToSystemLocale(false);
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.setTemplateResolver(resolver);
        engine.setTemplateEngineMessageSource(messages);
        return Jsoup.parse(engine.process(template, Set.of(selectors), context));
    }

    static void assertDialogLayout(Locator modal) {
        com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(modal).hasCSS("opacity", "1");
        com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(modal.locator(".modal-dialog"))
                .hasCSS("transform", "none");
        org.assertj.core.api.Assertions.assertThat(modal.evaluate("""
                modal => {
                    const bounds = modal.querySelector('.modal-content').getBoundingClientRect();
                    const body = modal.querySelector('.modal-body');
                    if (bounds.left < -1 || bounds.right > innerWidth + 1 || bounds.top < -1
                        || (modal.querySelector('.modal-dialog-scrollable') && bounds.bottom > innerHeight + 1)
                        || body.scrollWidth > body.clientWidth + 1) return false;
                    return [...modal.querySelectorAll('.modal-footer .btn')]
                        .filter(button => button.getBoundingClientRect().width > 0)
                        .every(button => {
                            const rect = button.getBoundingClientRect();
                            return rect.left >= bounds.left - 1 && rect.right <= bounds.right + 1;
                        });
                }
                """)).as(modal.getAttribute("id")).isEqualTo(true);
        for (Locator action : modal.locator(".modal-footer .btn:visible").all()) {
            if (action.isEnabled()) {
                action.click(new Locator.ClickOptions().setTrial(true));
            } else {
                action.scrollIntoViewIfNeeded();
                com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(action).isInViewport();
            }
        }
    }
}
