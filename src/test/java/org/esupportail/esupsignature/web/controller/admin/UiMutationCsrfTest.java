package org.esupportail.esupsignature.web.controller.admin;

import org.esupportail.esupsignature.service.WorkflowService;
import org.esupportail.esupsignature.service.WsAccessTokenService;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.web.csrf.CsrfFilter;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.HttpSessionCsrfTokenRepository;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class UiMutationCsrfTest {
    @Test
    void tokenGenerationRequiresPostAndCsrf() throws Exception {
        WsAccessTokenService service = mock(WsAccessTokenService.class);
        WsAccessTokenController controller = new WsAccessTokenController(service, mock(WorkflowService.class));
        HttpSessionCsrfTokenRepository repository = new HttpSessionCsrfTokenRepository();
        CsrfFilter filter = new CsrfFilter(repository);
        MockMvc mvc = MockMvcBuilders.standaloneSetup(controller)
                .addFilters(filter).build();
        when(service.createDefaultWsAccessToken()).thenReturn(true);
        mvc.perform(get("/admin/ws-access-token/reset"))
                .andExpect(status().isMethodNotAllowed());
        mvc.perform(post("/admin/ws-access-token/reset"))
                .andExpect(status().isForbidden());
        verifyNoInteractions(service);
        MockHttpSession session = new MockHttpSession();
        CsrfToken token = (CsrfToken) mvc.perform(get("/admin/ws-access-token/reset").session(session))
                .andReturn().getRequest().getAttribute("_csrf");
        String csrfValue = token.getToken();
        mvc.perform(post("/admin/ws-access-token/reset").session(session)
                        .header(token.getHeaderName(), csrfValue))
                .andExpect(redirectedUrl("/admin/ws-access-token"));
        verify(service).createDefaultWsAccessToken();
    }
}
