package org.esupportail.esupsignature.web.template;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.thymeleaf.context.Context;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.esupportail.esupsignature.web.template.RgaaLotOneTestSupport.render;

class AuthFeedbackBrowserIT {
    @ParameterizedTest
    @ValueSource(strings = {"denied", "error", "logged-out", "otp/error", "otp/expired", "otp/resend",
            "otp/oauth2-error", "otp/completed", "otp/transferred"})
    void feedbackPagesShareTheCenteredCardLayout(String page) throws Exception {
        Document template = Jsoup.parse(resource("templates/" + page + ".html"));
        assertThat(template.select(".es-auth-page.es-auth-feedback-page")).hasSize(1);
        assertThat(template.select(".es-auth-feedback-page > .es-auth-portal.bg-transparent.w-100.p-3")).hasSize(1);
        assertThat(template.select(".es-auth-feedback-page > .es-auth-portal > .es-auth-feedback")).hasSize(1);
    }

    @Test
    void feedbackCardMovesTowardNavbarWhenViewportHeightShrinks() throws Exception {
        try (Playwright playwright = Playwright.create(); Browser browser = playwright.chromium().launch()) {
            Page page = browser.newPage(new Browser.NewPageOptions().setViewportSize(1280, 900));
            page.setContent("""
                    <!doctype html>
                    <html><head><meta name="viewport" content="width=device-width, initial-scale=1"></head>
                    <body style="margin:0">
                        <header style="position:fixed;top:0;height:50px;width:100%"></header>
                        <main style="display:flex;flex-direction:column;height:100dvh;box-sizing:border-box;padding-top:50px">
                            <div class="es-auth-page es-auth-feedback-page">
                                <div class="es-auth-portal bg-transparent w-100 p-3">
                                    <div class="es-auth-card es-auth-feedback" style="height:180px"></div>
                                </div>
                            </div>
                        </main>
                    </body></html>
                    """);
            page.addStyleTag(new Page.AddStyleTagOptions().setContent(resource("static/css/style.css")));

            double navbarBottom = page.locator("header").boundingBox().y + page.locator("header").boundingBox().height;
            double tallViewportTop = page.locator(".es-auth-feedback").boundingBox().y;
            page.setViewportSize(1280, 200);
            double shortViewportTop = page.locator(".es-auth-feedback").boundingBox().y;

            assertThat(shortViewportTop).isLessThan(tallViewportTop);
            assertThat(shortViewportTop - navbarBottom).isEqualTo(24);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"otp/error", "otp/expired", "otp/resend", "otp/oauth2-error", "otp/completed", "otp/transferred", "logged-out", "error"})
    void feedbackPagesUseTheSharedIconAndNoLocalStyles(String page) throws Exception {
        Document template = Jsoup.parse(resource("templates/" + page + ".html"));
        assertThat(template.select(".es-auth-feedback")).hasSize(1);
        assertThat(template.select("[th:replace*=message-icon]")).hasSize(1);
        assertThat(template.select("style, .error-container, .es-auth-illustration")).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({"info, info", "success, success", "error, danger", "warning, warning"})
    void feedbackAndBootboxIconsHaveTheSamePastelCircleOnMobile(String type, String color) throws Exception {
        Context context = new Context(Locale.FRENCH, Map.of("id", "es-test-feedback-icon", "color", color, "icon", "info"));
        String icon = render("fragments/widgets/message-icon", context, "icon").body().html();
        try (Playwright playwright = Playwright.create(); Browser browser = playwright.chromium().launch()) {
            Page page = browser.newPage(new Browser.NewPageOptions().setViewportSize(320, 600));
            page.setContent("<html lang=fr><body>" + icon + "</body></html>");
            page.addStyleTag(new Page.AddStyleTagOptions().setContent(resource(
                    "static/vendor/bootstrap/dist/css/bootstrap.min.css")));
            for (String sheet : new String[]{"style.css", "overrides.css"}) {
                page.addStyleTag(new Page.AddStyleTagOptions().setContent(resource("static/css/" + sheet)));
            }
            page.addScriptTag(new Page.AddScriptTagOptions().setContent(resource(
                    "static/vendor/bootstrap/dist/js/bootstrap.bundle.min.js")));
            page.addScriptTag(new Page.AddScriptTagOptions().setContent("window.esupMessage = key => key;"));
            page.addScriptTag(new Page.AddScriptTagOptions().setContent(resource("static/js/modules/ui/ModalUi.js")));
            page.evaluate("type => { esupDialog.alert({dialogType:type, message:'Message'}); }", type);
            assertThat(page.locator(".bootbox").evaluate("""
                    modal => {
                        const feedback = document.getElementById('es-test-feedback-icon');
                        const badge = modal.querySelector('.bootbox-title-icon');
                        const first = getComputedStyle(feedback);
                        const second = getComputedStyle(badge);
                        return ['width','height','fontSize','backgroundColor','color','borderRadius']
                            .every(property => first[property] === second[property])
                            && parseFloat(first.width) >= 64 && first.borderRadius === '50%'
                            && second.backgroundColor !== 'rgba(0, 0, 0, 0)';
                    }
                    """)).isEqualTo(true);
        }
    }

    @Test
    void smallScreenNoticeReplacesContentOnlyBelow320Pixels() throws Exception {
        Document template = Jsoup.parse(resource("templates/fragments/layout/small-screen.html"));
        try (Playwright playwright = Playwright.create(); Browser browser = playwright.chromium().launch()) {
            Page page = browser.newPage(new Browser.NewPageOptions().setViewportSize(319, 600));
            page.setContent("<html><body>" + template.selectFirst("section").outerHtml()
                    + "<main id='es-test-main'><input value='preserved'></main></body></html>");
            page.addStyleTag(new Page.AddStyleTagOptions().setContent(resource(
                    "static/vendor/bootstrap/dist/css/bootstrap.min.css")));
            for (String sheet : new String[]{"style.css", "overrides.css", "medias.css"}) {
                page.addStyleTag(new Page.AddStyleTagOptions().setContent(resource("static/css/" + sheet)));
            }
            assertThat(page.locator("#es-small-screen").isVisible()).isTrue();
            assertThat(page.locator("#es-test-main").isVisible()).isFalse();
            assertThat(page.locator("#es-small-screen").evaluate(
                    "element => element.scrollWidth <= element.clientWidth")).isEqualTo(true);
            page.setViewportSize(320, 600);
            assertThat(page.locator("#es-small-screen").isVisible()).isFalse();
            assertThat(page.locator("#es-test-main").isVisible()).isTrue();
            assertThat(page.locator("input").inputValue()).isEqualTo("preserved");
        }
    }

    private String resource(String path) throws Exception {
        try (InputStream inputStream = getClass().getClassLoader().getResourceAsStream(path)) {
            if (inputStream == null) throw new IllegalStateException(path);
            return new String(inputStream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
