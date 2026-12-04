package org.esupportail.esupsignature.service.security;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.safety.Safelist;
import org.springframework.stereotype.Service;

@Service
public class HtmlSanitizerService {

    private static final Safelist RICH_TEXT_SAFE_LIST = Safelist.relaxed()
            .addTags("span", "u", "s", "strike", "iframe")
            .addAttributes("iframe", "src", "title", "allowfullscreen")
            .addProtocols("iframe", "src", "https")
            .addAttributes(":all", "class", "style")
            .addAttributes("a", "target")
            .addAttributes("img", "alt", "height", "width")
            .addProtocols("a", "href", "http", "https", "mailto")
            .addProtocols("blockquote", "cite", "http", "https")
            .addProtocols("img", "src", "http", "https", "data")
            .addEnforcedAttribute("a", "rel", "nofollow noopener noreferrer");

    private static final Document.OutputSettings OUTPUT_SETTINGS = new Document.OutputSettings()
            .prettyPrint(false);

    public String sanitize(String html) {
        if (html == null || html.isBlank()) {
            return "";
        }
        Document document = Jsoup.parseBodyFragment(html).outputSettings(OUTPUT_SETTINGS);
        document.select("iframe").forEach(element -> {
            String src = element.attr("src");
            if (!src.matches("https://www\\.youtube-nocookie\\.com/embed/[A-Za-z0-9_-]{11}")
                    && !src.matches("https://player\\.vimeo\\.com/video/[0-9]+")) {
                element.remove();
            }
        });
        return Jsoup.clean(document.body().html(), "", RICH_TEXT_SAFE_LIST, OUTPUT_SETTINGS);
    }
}
