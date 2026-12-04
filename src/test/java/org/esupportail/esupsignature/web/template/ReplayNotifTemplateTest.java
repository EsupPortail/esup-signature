package org.esupportail.esupsignature.web.template;

import org.esupportail.esupsignature.dto.page.user.signbook.SignBookFullDto;
import org.junit.jupiter.api.Test;
import org.springframework.security.web.csrf.DefaultCsrfToken;
import org.thymeleaf.context.Context;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class ReplayNotifTemplateTest {
    @Test
    void noEligibleRequestHidesBothActionAndSelector() {
        assertThat(render("action", request(1L, false))).doesNotContain("<form", "<button");
        assertThat(render("selector", request(1L, false))).doesNotContain("modal-dialog");
    }

    @Test
    void singleEligibleRequestPostsToItsIdEvenWhenFirstRequestIsCompleted() {
        String action = render("action", request(1L, false), request(2L, true));
        assertThat(action).contains("action=\"/user/signrequests/replay-notif/2\"")
                .doesNotContain("replay-notif/1", "data-bs-toggle=\"modal\"");
        assertThat(render("selector", request(1L, false), request(2L, true))).doesNotContain("modal-dialog");
    }

    @Test
    void multipleEligibleRequestsOpenSelectorWithOnlyEligibleChoices() {
        SignBookFullDto.SignRequestDocumentDto[] requests = new SignBookFullDto.SignRequestDocumentDto[]{request(1L, false), request(2L, true), request(3L, true)};
        assertThat(render("action", requests)).contains("data-bs-target=\"#replay-notif-7\"").doesNotContain("<form");
        assertThat(render("selector", requests)).contains("id=\"replay-notif-7\"", "replay-notif/2", "replay-notif/3")
                .doesNotContain("replay-notif/1");
    }

    private SignBookFullDto.SignRequestDocumentDto request(Long id, boolean eligible) {
        SignBookFullDto.SignRequestDocumentDto request = new SignBookFullDto.SignRequestDocumentDto();
        request.setId(id);
        request.setTitle("Demande " + id);
        request.setDisplayNotif(eligible);
        return request;
    }

    private String render(String fragment, SignBookFullDto.SignRequestDocumentDto... requests) {
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.setTemplateResolver(resolver);
        SignBookFullDto book = new SignBookFullDto();
        book.setId(7L);
        book.setSignRequests(List.of(requests));
        Context context = new Context();
        context.setVariable("signBook", book);
        context.setVariable("_csrf", new DefaultCsrfToken("X-CSRF-TOKEN", "_csrf", "test"));
        return engine.process("user/signbooks/includes/replay-notif", Set.of(fragment), context);
    }
}
