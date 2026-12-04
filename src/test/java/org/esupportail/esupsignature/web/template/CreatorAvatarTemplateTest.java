package org.esupportail.esupsignature.web.template;

import org.esupportail.esupsignature.dto.mapper.UiFetchSignRequestMapper;
import org.esupportail.esupsignature.dto.page.user.signrequest.ShowSignRequestDto;
import org.esupportail.esupsignature.dto.projection.jpa.SignRequestLightProjectionDto;
import org.esupportail.esupsignature.entity.SignRequest;
import org.esupportail.esupsignature.entity.User;
import org.esupportail.esupsignature.entity.enums.SignRequestStatus;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.thymeleaf.context.Context;
import org.thymeleaf.spring6.SpringTemplateEngine;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class CreatorAvatarTemplateTest {
    @ParameterizedTest
    @ValueSource(strings = {"side-sign", "side-otp"})
    void rendersCreatorFromEntityAndProjectionWithOptionalEmail(String sidebar) throws Exception {
        String template;
        try (InputStream input = getClass().getResourceAsStream("/templates/fragments/sides/" + sidebar + ".html")) {
            assertThat(input).isNotNull();
            template = new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
        int start = template.indexOf("<div class=\"rounded-circle text-dark");
        String avatar = template.substring(start, template.indexOf("</div>", start) + "</div>".length());
        UiFetchSignRequestMapper mapper = new UiFetchSignRequestMapper();
        for (String email : new String[]{"alice@example.org", null}) {
            User creator = new User();
            creator.setId(1L);
            creator.setFirstname("Alice");
            creator.setName("Example");
            creator.setEmail(email);
            SignRequest request = new SignRequest();
            request.setCreateBy(creator);
            request.setStatus(SignRequestStatus.pending);
            SignRequestLightProjectionDto projection = mock(SignRequestLightProjectionDto.class);
            when(projection.getCreateById()).thenReturn(1L);
            when(projection.getCreateByFirstname()).thenReturn("Alice");
            when(projection.getCreateByName()).thenReturn("Example");
            when(projection.getCreateByEmail()).thenReturn(email);
            String expectedHue = "0";
            if (email != null) {
                expectedHue = "320";
            }
            for (ShowSignRequestDto.SignRequestLightDto light : new ShowSignRequestDto.SignRequestLightDto[]{
                    mapper.toSignRequestLightDto(request), mapper.toSignRequestLightDto(projection)}) {
                assertThat(light.getCreateBy().getEmail()).isEqualTo(email);
                Context context = new Context();
                context.setVariable("signRequestLight", light);
                String html = new SpringTemplateEngine().process(avatar, context);
                assertThat(html).contains("background-color: hsl(" + expectedHue + ", 70%, 75%);", ">AE</div>");
            }
        }
    }
}
