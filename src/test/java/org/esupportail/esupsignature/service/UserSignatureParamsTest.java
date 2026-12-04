package org.esupportail.esupsignature.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.entity.SignRequestParams;
import org.esupportail.esupsignature.entity.User;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class UserSignatureParamsTest {

    @Test
    void ignoresExistingFavoriteWhenDisabledAndRestoresItWhenEnabled() throws Exception {
        GlobalProperties properties = new GlobalProperties();
        User user = new User();
        SignRequestParams favorite = new SignRequestParams();
        favorite.setExtraText("favorite");
        user.setFavoriteSignRequestParams(favorite);
        UserService service = service(properties);
        doReturn(user).when(service).getByEppn("user");

        properties.setEnableFavoriteSignRequestParams(false);
        assertThat(service.getFavoriteSignRequestParamsJson("user")).isEqualTo("null");
        assertThat(user.getFavoriteSignRequestParams()).isSameAs(favorite);

        properties.setEnableFavoriteSignRequestParams(true);
        assertThat(new ObjectMapper().readTree(service.getFavoriteSignRequestParamsJson("user"))
                .get("extraText").asText()).isEqualTo("favorite");
    }

    @Test
    void refusesFavoriteParametersWhenDisabledEvenIfSubmitted() throws Exception {
        GlobalProperties properties = new GlobalProperties();
        properties.setEnableFavoriteSignRequestParams(false);
        UserService service = service(properties);
        doNothing().when(service).updateUser(anyString(), any(), any(), any(), any(), any(), any(), any(), any(), any());

        service.updateUserAndSignRequestParams("user", null, false, null, null, null, null, null, "invalid JSON");

        verify(service).updateUser(eq("user"), isNull(), isNull(), isNull(), isNull(), isNull(), isNull(), isNull(), isNull(), isNull());
    }

    private UserService service(GlobalProperties properties) {
        UserService service = mock(UserService.class, CALLS_REAL_METHODS);
        ReflectionTestUtils.setField(service, "globalProperties", properties);
        ReflectionTestUtils.setField(service, "objectMapper", new ObjectMapper());
        return service;
    }
}
