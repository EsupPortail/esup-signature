package org.esupportail.esupsignature.web.controller.user;

import org.esupportail.esupsignature.dto.page.user.signbook.MassSignPreviewDto;
import org.esupportail.esupsignature.service.SignBookService;
import org.esupportail.esupsignature.service.LiveWorkflowStepService;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

class SignBookControllerTest {

    @Test
    void manualObserverAdditionRequestsAccessMailForNewExternalUsers() throws Exception {
        SignBookService signBookService = mock(SignBookService.class);
        SignBookController signBookController = new SignBookController(null, null, null, null, null,
                signBookService, null, null, null, null, null, null, null, null);
        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(signBookController).build();
        mockMvc.perform(post("/user/signbooks/add-viewers/42")
                        .flashAttr("authUserEppn", "creator")
                        .param("viewers", "external@example.org"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/user/signbooks/42"));
        verify(signBookService).addViewers(42L, List.of("external@example.org"), true);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void stepUpdatePassesTheCompletionRuleToTheService(boolean allSignToComplete) throws Exception {
        LiveWorkflowStepService liveWorkflowStepService = mock(LiveWorkflowStepService.class);
        SignBookController signBookController = new SignBookController(null, null, liveWorkflowStepService, null, null,
                null, null, null, null, null, null, null, null, null);
        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(signBookController).build();
        MockHttpServletRequestBuilder request = post("/user/signbooks/update-recipients/7")
                .contentType(org.springframework.http.MediaType.MULTIPART_FORM_DATA)
                .flashAttr("authUserEppn", "creator")
                .param("stepNumber", "1")
                .header("Referer", "/user/signrequests/42");
        if (allSignToComplete) {
            request.param("allSignToComplete", "on");
        }
        mockMvc.perform(request).andExpect(status().is3xxRedirection());
        verify(liveWorkflowStepService).replaceRecipientsToWorkflowStep(7L, 1, List.of(), "creator", null, null, allSignToComplete);
    }

    @Test
    void massSignPreviewResolvesTheThymeleafFragmentInsteadOfReturningItsNameAsText() throws Exception {
        SignBookService signBookService = mock(SignBookService.class);
        SignBookController signBookController = new SignBookController(null, null, null, null, null,
                signBookService, null, null, null, null, null, null, null, null);
        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(signBookController).build();
        MassSignPreviewDto massSignPreviewDto = new MassSignPreviewDto();
        when(signBookService.previewMassSign("user", "authenticated", "[1,3]", "userCert"))
                .thenReturn(massSignPreviewDto);

        mockMvc.perform(post("/user/signbooks/mass-sign-preview")
                        .flashAttr("userEppn", "user")
                        .flashAttr("authUserEppn", "authenticated")
                        .header("HX-Request", "true")
                        .param("ids", "[1,3]")
                        .param("signWith", "userCert"))
                .andExpect(status().isOk())
                .andExpect(view().name("user/signbooks/mass-sign-preview :: content"))
                .andExpect(model().attribute("preview", massSignPreviewDto));

        verify(signBookService).previewMassSign("user", "authenticated", "[1,3]", "userCert");
    }
    @ParameterizedTest
    @ValueSource(strings = {
            "/user/manage/workflow/3/signbooks?statusFilter=deleted&page=2",
            "/user/signbooks?statusFilter=deleted",
            "/user/signrequests/42",
            ""
    })
    void restorationReturnsToTheOriginOrFallsBackToTheBook(String referer) throws Exception {
        SignBookService signBookService = mock(SignBookService.class);
        SignBookController signBookController = new SignBookController(null, null, null, null, null,
                signBookService, null, null, null, null, null, null, null, null);
        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(signBookController).build();
        MockHttpServletRequestBuilder request =
                post("/user/signbooks/restore/7").flashAttr("authUserEppn", "supervisor");
        String expectedUrl = "/user/signbooks/7";
        if (!referer.isEmpty()) {
            request.header("Referer", referer);
            expectedUrl = referer;
        }

        mockMvc.perform(request)
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl(expectedUrl));

        verify(signBookService).restore(7L, "supervisor");
    }

}
