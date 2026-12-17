package org.esupportail.esupsignature.web.template;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

class AuthFeedbackBrowserIT {
    @Test
    void feedbackCardMovesTowardNavbarWhenViewportHeightShrinks() throws Exception {
        try (Playwright playwright = Playwright.create(); Browser browser = playwright.chromium().launch()) {
            Page page = browser.newPage(new Browser.NewPageOptions().setViewportSize(1280, 900));
            page.setContent("""
                    <html><body style="margin:0">
                        <header style="position:fixed;top:0;height:50px;width:100%"></header>
                        <main style="display:flex;flex-direction:column;min-height:100dvh;padding-top:50px">
                            <div class="es-auth-page es-auth-feedback-page">
                                <div class="es-auth-portal bg-transparent w-100 p-3">
                                    <div id="es-test-feedback" class="es-auth-card es-auth-feedback">
                                        <input id="es-test-feedback-input" autocomplete="off">
                                    </div>
                                </div>
                            </div>
                        </main>
                    </body></html>
                    """);
            page.addStyleTag(new Page.AddStyleTagOptions().setContent(resource("static/css/style.css")));
            for (int height : new int[]{900, 200}) {
                page.setViewportSize(1280, height);
                page.locator("#es-test-feedback-input").fill("test");
                assertThat(page.locator("#es-test-feedback-input").inputValue()).isEqualTo("test");
                assertThat(page.locator("#es-test-feedback").boundingBox().y)
                        .isGreaterThanOrEqualTo(page.locator("header").boundingBox().height);
            }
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
