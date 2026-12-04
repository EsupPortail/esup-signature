package org.esupportail.esupsignature.service.security;

import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class HtmlSanitizerServiceTest {
    private final HtmlSanitizerService htmlSanitizerService = new HtmlSanitizerService();

    @Test
    void preservesEditorFormattingAndTrustedVideoEmbeds() {
        String html = "<p style=\"color: red; text-align: center\"><u>Message</u></p>"
                + "<iframe src=\"https://www.youtube-nocookie.com/embed/abcdefghijk\" allowfullscreen=\"true\"></iframe>"
                + "<iframe src=\"https://player.vimeo.com/video/12345\"></iframe>";
        assertThat(htmlSanitizerService.sanitize(html)).contains("color: red", "<u>Message</u>", "youtube-nocookie.com/embed/abcdefghijk", "player.vimeo.com/video/12345");
    }

    @Test
    void preservesResizedImageDimensions() {
        String html = "<p>Message</p><img src=\"data:image/png;base64,AAAA\" width=\"320\" height=\"160\">";
        String sanitized = htmlSanitizerService.sanitize(html);
        assertThat(sanitized).contains("width=\"320\"", "height=\"160\"", "data:image/png;base64,AAAA");
    }

    @Test
    void removesUntrustedFramesAndScripts() {
        String html = "<iframe src=\"https://evil.test/\"></iframe>"
                + "<iframe src=\"https://www.youtube-nocookie.com.evil.test/embed/abcdefghijk\"></iframe>"
                + "<iframe src=\"javascript:alert(1)\"></iframe><script>alert(1)</script>"
                + "<img src=\"data:image/png;base64,AAAA\" onerror=\"alert(1)\">";
        assertThat(htmlSanitizerService.sanitize(html)).doesNotContain("iframe", "script", "onerror").contains("data:image/png;base64,AAAA");
        assertThat(htmlSanitizerService.sanitize(null)).isEmpty();
        assertThat(htmlSanitizerService.sanitize("<p>First</p><p>Second</p>")).isEqualTo("<p>First</p><p>Second</p>");
    }
}
