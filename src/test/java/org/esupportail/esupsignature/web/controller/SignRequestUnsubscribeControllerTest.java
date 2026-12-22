package org.esupportail.esupsignature.web.controller;

import org.esupportail.esupsignature.service.SignRequestService;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.servlet.view.RedirectView;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class SignRequestUnsubscribeControllerTest {
    @Test
    void redirectsPostToLogoutAfterRemovingObserver() {
        SignRequestService signRequestService = mock(SignRequestService.class);
        UserAndOtpSignRequestController controller = mock(UserAndOtpSignRequestController.class, CALLS_REAL_METHODS);
        ReflectionTestUtils.setField(controller, "signRequestService", signRequestService);
        MockHttpServletResponse response = new MockHttpServletResponse();
        RedirectView redirectView = controller.unsubscribe("observer", "observer", 42L, response);
        verify(signRequestService).unsubscribe(42L, "observer");
        assertThat(redirectView.getUrl()).isEqualTo("/logout");
        assertThat(ReflectionTestUtils.getField(redirectView, "statusCode")).isEqualTo(org.springframework.http.HttpStatus.TEMPORARY_REDIRECT);
        assertThat(response.getHeader("Set-Cookie")).contains("logout_unsubscribed=true", "HttpOnly", "Max-Age=300");
    }

    @Test
    void cannotUnsubscribeOnBehalfOfAnotherUser() {
        SignRequestService signRequestService = mock(SignRequestService.class);
        UserAndOtpSignRequestController controller = mock(UserAndOtpSignRequestController.class, CALLS_REAL_METHODS);
        ReflectionTestUtils.setField(controller, "signRequestService", signRequestService);
        assertThatThrownBy(() -> controller.unsubscribe("other", "observer", 42L, new MockHttpServletResponse()))
                .isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(signRequestService);
    }
}
