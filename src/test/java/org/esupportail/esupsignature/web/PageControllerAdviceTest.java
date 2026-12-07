package org.esupportail.esupsignature.web;

import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.service.utils.RgaaAuditService;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.stereotype.Controller;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.servlet.View;

import static org.mockito.Mockito.mock;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class PageControllerAdviceTest {
    @ParameterizedTest
    @NullSource
    @ValueSource(booleans = {false, true})
    void publicPagesReceiveConfiguredNavbarTheme(Boolean configuredDark) throws Exception {
        GlobalProperties globalProperties = new GlobalProperties();
        globalProperties.setNavbarDark(configuredDark);
        PageControllerAdvice pageControllerAdvice = new PageControllerAdvice(mock(RgaaAuditService.class), globalProperties);
        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new PublicPageController())
                .setControllerAdvice(pageControllerAdvice).setSingleView(mock(View.class)).build();
        for (String path : new String[]{"/", "/logged-out", "/rgpd", "/rgaa", "/plan-du-site"}) {
            mockMvc.perform(get(path)).andExpect(status().isOk())
                    .andExpect(model().attribute("navbarDark", Boolean.TRUE.equals(configuredDark)));
        }
    }

    @Controller
    static class PublicPageController {
        @GetMapping({"/", "/logged-out", "/rgpd", "/rgaa", "/plan-du-site"})
        String page() {
            return "logged-out";
        }
    }
}
