package org.esupportail.esupsignature.web;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.ui.ExtendedModelMap;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class UnsubscribedLogoutTest {
    private final IndexController indexController = mock(IndexController.class, CALLS_REAL_METHODS);

    @Test
    void showsConfirmationAfterLogoutAndConsumesCookie() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setCookies(new Cookie("logout_unsubscribed", "true"));
        MockHttpServletResponse response = new MockHttpServletResponse();
        ExtendedModelMap model = new ExtendedModelMap();
        assertThat(indexController.loggedOut(request, response, model)).isEqualTo("logged-out");
        assertThat(model.get("unsubscribed")).isEqualTo(true);
        assertThat(response.getCookie("logout_unsubscribed").getMaxAge()).isZero();
    }

    @Test
    void preservesConfirmationAcrossOtpAndOidcRedirect() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("state", "expected");
        request.setCookies(new Cookie("logout_state", "expected"), new Cookie("logout_user_type", "otp"),
                new Cookie("logout_unsubscribed", "true"));
        assertThat(indexController.loggedOut(request, new MockHttpServletResponse(), new ExtendedModelMap()))
                .isEqualTo("redirect:/logged-out?otp=true&unsubscribed=true");
        MockHttpServletRequest confirmation = new MockHttpServletRequest();
        confirmation.setParameter("otp", "true");
        confirmation.setParameter("unsubscribed", "true");
        ExtendedModelMap model = new ExtendedModelMap();
        assertThat(indexController.loggedOut(confirmation, new MockHttpServletResponse(), model)).isEqualTo("logged-out");
        assertThat(model).containsEntry("unsubscribed", true).containsEntry("otpLoggedOut", true);
    }

    @Test
    void ordinaryLogoutKeepsItsMessage() {
        ExtendedModelMap model = new ExtendedModelMap();
        indexController.loggedOut(new MockHttpServletRequest(), new MockHttpServletResponse(), model);
        assertThat(model.get("unsubscribed")).isEqualTo(false);
    }
}
