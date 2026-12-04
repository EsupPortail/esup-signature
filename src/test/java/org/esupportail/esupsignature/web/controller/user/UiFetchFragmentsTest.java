package org.esupportail.esupsignature.web.controller.user;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.esupportail.esupsignature.dto.ui.global.UiCurrentUserDto;
import org.esupportail.esupsignature.dto.ui.global.UiDataDto;
import org.esupportail.esupsignature.service.ui.UiFetchService;
import org.esupportail.esupsignature.web.wssecure.UiFetchController;
import org.junit.jupiter.api.Test;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.mock.web.MockServletContext;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.DefaultCsrfToken;
import org.springframework.security.web.servlet.support.csrf.CsrfRequestDataValueProcessor;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.spring6.view.ThymeleafViewResolver;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class UiFetchFragmentsTest {

    @Test
    void mvcRenderingAutomaticallyAddsCsrfToSharedAccountForm() throws Exception {
        try (AnnotationConfigWebApplicationContext context = new AnnotationConfigWebApplicationContext()) {
            context.setServletContext(new MockServletContext());
            context.register(WebConfiguration.class);
            context.refresh();
            UiCurrentUserDto.UiUserDto user = new UiCurrentUserDto.UiUserDto();
            user.setEppn("delegate@example.org");
            user.setUserType("person");
            UiDataDto data = new UiDataDto();
            data.setCurrentUser(new UiCurrentUserDto(user, user,
                    List.of(new UiCurrentUserDto.SuUserDto("owner@example.org", "Owner", "Account", 9921L)),
                    List.of(), null, Map.of(), null));
            when(context.getBean(UiFetchService.class).buildUiData(anyString(), anyString(), any()))
                    .thenReturn(data);
            MockMvc mockMvc = MockMvcBuilders.webAppContextSetup(context).build();
            CsrfToken csrfToken = new DefaultCsrfToken("X-CSRF-TOKEN", "_csrf", "fragment-token");
            String html = mockMvc.perform(get("/ws-secure/ui/ui-data-fragments")
                            .flashAttr("userEppn", user.getEppn()).flashAttr("authUserEppn", user.getEppn())
                            .requestAttr(CsrfToken.class.getName(), csrfToken).requestAttr("_csrf", csrfToken))
                    .andExpect(status().isOk())
                    .andExpect(view().name("fragments/users/ui-data"))
                    .andReturn().getResponse().getContentAsString();
            Document document = Jsoup.parse(html);
            Element form = document.selectFirst("#es-id-ui-shared-accounts-fragment form");
            assertThat(form).isNotNull();
            assertThat(form.attr("method")).isEqualTo("post");
            assertThat(form.attr("action")).contains("eppn=owner@example.org", "userShareId=9921");
            assertThat(form.select("input[name=_csrf]")).hasSize(1);
            assertThat(form.selectFirst("input[name=_csrf]").val()).isEqualTo("fragment-token");
        }
    }

    @Configuration
    @EnableWebMvc
    static class WebConfiguration {
        @Bean
        UiFetchService uiFetchService() {
            return mock(UiFetchService.class);
        }

        @Bean
        UiFetchController uiFetchController() {
            return new UiFetchController(uiFetchService(), new ObjectMapper());
        }

        @Bean
        CsrfRequestDataValueProcessor requestDataValueProcessor() {
            return new CsrfRequestDataValueProcessor();
        }

        @Bean
        ThymeleafViewResolver thymeleafViewResolver() {
            ClassLoaderTemplateResolver classLoaderTemplateResolver = new ClassLoaderTemplateResolver();
            classLoaderTemplateResolver.setPrefix("templates/");
            classLoaderTemplateResolver.setSuffix(".html");
            SpringTemplateEngine springTemplateEngine = new SpringTemplateEngine();
            springTemplateEngine.setTemplateResolver(classLoaderTemplateResolver);
            ThymeleafViewResolver thymeleafViewResolver = new ThymeleafViewResolver();
            thymeleafViewResolver.setTemplateEngine(springTemplateEngine);
            return thymeleafViewResolver;
        }
    }
}
