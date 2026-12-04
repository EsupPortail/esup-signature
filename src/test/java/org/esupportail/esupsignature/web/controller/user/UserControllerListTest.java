package org.esupportail.esupsignature.web.controller.user;

import org.esupportail.esupsignature.service.UserService;
import org.esupportail.esupsignature.entity.User;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.json.JsonMapper;
import org.esupportail.esupsignature.ExpectedErrorLogsExtension;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.esupportail.esupsignature.exception.EsupSignatureRuntimeException;
import org.esupportail.esupsignature.service.interfaces.listsearch.UserListService;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class UserControllerListTest {

    @RegisterExtension
    final ExpectedErrorLogsExtension expectedLogs = new ExpectedErrorLogsExtension(UserController.class);

    @Test
    void certificateCheckReturnsOnlyPublicIdentityFields() throws Exception {
        UserService userService = mock(UserService.class);
        User user = new User();
        user.setEmail("alice@example.org");
        user.setFirstname("Alice");
        user.setName("Example");
        user.setAccessToken("private-token");
        user.setEppn("private-login");
        when(userService.getUserWithoutCertificate(List.of(user.getEmail()))).thenReturn(List.of(user));
        UserController userController = new UserController(null, null, userService, null, null, null, null,
                null, null, null, null, null, null, null);
        JsonNode json = JsonMapper.builder().build()
                .valueToTree(userController.checkUserCertificate(List.of(user.getEmail())));
        assertThat(json.get(0).get("email").asText()).isEqualTo(user.getEmail());
        assertThat(json.get(0).get("firstname").asText()).isEqualTo("Alice");
        assertThat(json.get(0).get("name").asText()).isEqualTo("Example");
        assertThat(json.get(0).has("accessToken")).isFalse();
        assertThat(json.get(0).has("eppn")).isFalse();
        assertThat(json.get(0).size()).isEqualTo(5);
    }

    @Test
    void listResponseAlwaysContainsJsonAndFailuresHaveAnErrorStatus() throws Exception {
        UserListService service = mock(UserListService.class);
        UserController controller = new UserController(null, null, null, null, null, null, null,
                service, null, null, null, null, null, null);
        MockMvc mvc = MockMvcBuilders.standaloneSetup(controller).build();
        when(service.getUsersEmailFromList("team@example.org")).thenReturn(List.of("alice@example.org"));
        mvc.perform(get("/user/users/search-user-list").param("searchString", "team@example.org"))
                .andExpect(status().isOk()).andExpect(content().json("[\"alice@example.org\"]"));
        when(service.getUsersEmailFromList("person@example.org")).thenReturn(List.of());
        mvc.perform(get("/user/users/search-user-list").param("searchString", "person@example.org"))
                .andExpect(status().isOk()).andExpect(content().json("[]"));
        when(service.getUsersEmailFromList("team@example.org")).thenThrow(new EsupSignatureRuntimeException("error.sympa.soap"));
        mvc.perform(get("/user/users/search-user-list").param("searchString", "team@example.org"))
                .andExpect(status().isInternalServerError()).andExpect(content().json("[]"));
    }
}
