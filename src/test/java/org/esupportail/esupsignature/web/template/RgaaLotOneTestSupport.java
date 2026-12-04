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
import java.util.Map;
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

    static void assertDialogLayout(Locator modal, boolean message) {
        assertDialogLayout(modal, message, 450);
    }

    static void assertDialogLayout(Locator modal, boolean message, int maxWidth) {
        com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(modal).hasCSS("opacity", "1");
        com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(modal.locator(".modal-dialog"))
                .hasCSS("transform", "none");
        org.assertj.core.api.Assertions.assertThat(modal.evaluate("""
                (modal, {message, maxWidth}) => {
                    const content = modal.querySelector('.modal-content');
                    const bounds = content.getBoundingClientRect();
                    const body = modal.querySelector('.modal-body');
                    const title = modal.querySelector('.bootbox-title');
                    const header = modal.querySelector('.es-dialog-heading');
                    const footer = modal.querySelector('.modal-footer');
                    if (bounds.left < -1 || bounds.right > innerWidth + 1
                        || bounds.top < -1 || (modal.querySelector('.modal-dialog-scrollable') && bounds.bottom > innerHeight + 1)
                        || body.scrollWidth > body.clientWidth + 1) return false;
                    const actions = [...modal.querySelectorAll('.modal-footer .btn')]
                        .filter(button => button.getBoundingClientRect().width > 0);
                    if (actions.some(button => {
                        const rect = button.getBoundingClientRect();
                        return rect.left < bounds.left || rect.right > bounds.right;
                    })) return false;
                    if (message) {
                        const icon = modal.querySelector('.bootbox-title-icon');
                        const badge = icon.getBoundingClientRect();
                        const titleBounds = title.getBoundingClientRect();
                        if (bounds.width > maxWidth || Math.abs(bounds.left + bounds.width / 2 - innerWidth / 2) > 1
                            || bounds.top > innerHeight / 3
                            || getComputedStyle(body).textAlign !== 'center' || badge.width < 64 || badge.height < 64
                            || parseFloat(getComputedStyle(icon).borderRadius) < 50
                            || Math.abs(titleBounds.left + titleBounds.width / 2 - innerWidth / 2) > 1) return false;
                        if (footer && actions.length) {
                            const style = getComputedStyle(footer);
                            const width = footer.clientWidth - parseFloat(style.paddingLeft) - parseFloat(style.paddingRight);
                            return parseFloat(style.borderTopWidth) === 0
                                && actions.every(button => Math.abs(button.getBoundingClientRect().width - width) < 2);
                        }
                        return true;
                    }
                    return ['left', 'start'].includes(getComputedStyle(body).textAlign)
                        && parseFloat(getComputedStyle(header).borderBottomWidth) > 0
                        && (!footer || parseFloat(getComputedStyle(footer).borderTopWidth) > 0)
                        && bounds.top >= 0;
                }
                """, Map.of("message", message, "maxWidth", maxWidth))).isEqualTo(true);
    }

}
