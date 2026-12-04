package org.esupportail.esupsignature.web.template;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;

class SignSpaceBorderBrowserIT {
    @Test
    void bordersKeepTheirWidthAndContentPositionOnHover() throws Exception {
        try (Playwright playwright = Playwright.create();
             Browser browser = playwright.chromium().launch();
             Page page = browser.newPage()) {
            page.setContent("""
                    <div id="es-outside" style="height: 30px"></div>
                    <div id="es-space" class="es-sign-space" style="width: 200px; height: 100px">
                        <div id="es-space-content" class="es-sign-content"></div>
                    </div>
                    <div id="es-field" class="es-sign-field" style="width: 200px; height: 100px">
                        <div id="es-field-content" class="es-sign-content"></div>
                    </div>
                    """);
            page.addStyleTag(new Page.AddStyleTagOptions().setContent(
                    Files.readString(Path.of("src/main/resources/static/css/colors.css"))));
            page.addStyleTag(new Page.AddStyleTagOptions().setContent(
                    Files.readString(Path.of("src/main/resources/static/css/style.css"))));
            for (String id : List.of("es-space", "es-field")) {
                page.locator("#es-outside").hover();
                Locator slot = page.locator("#" + id);
                Locator content = page.locator("#" + id + "-content");
                String geometry = "element => JSON.stringify(element.getBoundingClientRect().toJSON())";
                Object initialBounds = slot.evaluate(geometry);
                Object initialContentBounds = content.evaluate(geometry);
                assertThat(slot).hasCSS("border-top-width", "2px");
                assertThat(slot).hasCSS("border-style", "dashed");
                assertThat(slot).hasCSS("box-sizing", "border-box");
                slot.hover();
                assertThat(slot).hasCSS("border-top-width", "2px");
                assertThat(slot).hasCSS("border-style", "solid");
                assertEquals(initialBounds, slot.evaluate(geometry));
                assertEquals(initialContentBounds, content.evaluate(geometry));
            }
        }
    }
}
