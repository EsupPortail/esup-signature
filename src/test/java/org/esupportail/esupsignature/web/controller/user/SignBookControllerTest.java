package org.esupportail.esupsignature.web.controller.user;

import org.esupportail.esupsignature.dto.page.user.signbook.MassSignPreviewDto;
import org.esupportail.esupsignature.service.SignBookService;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

class SignBookControllerTest {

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
}
