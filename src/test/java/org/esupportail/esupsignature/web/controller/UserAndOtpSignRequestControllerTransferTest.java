package org.esupportail.esupsignature.web.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.service.CommentService;
import org.esupportail.esupsignature.service.DataService;
import org.esupportail.esupsignature.service.utils.sign.MobileSignTokenService;
import org.esupportail.esupsignature.service.SignBookService;
import org.esupportail.esupsignature.service.SignRequestCommentNotificationService;
import org.esupportail.esupsignature.service.SignRequestService;
import org.esupportail.esupsignature.service.UserService;
import org.esupportail.esupsignature.service.security.PreAuthorizeService;
import org.esupportail.esupsignature.service.ui.UiFetchSignRequestService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;
import org.thymeleaf.spring6.SpringTemplateEngine;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

class UserAndOtpSignRequestControllerTransferTest {

    @AfterEach
    void clearAuthentication() {
        SecurityContextHolder.clearContext();
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void otpTransferInvalidatesSessionAndShowsTransferredPage(boolean keepFollow) {
        GlobalProperties globalProperties = new GlobalProperties();
        globalProperties.setEnableTransfertForUsers(true);
        SignBookService signBookService = mock(SignBookService.class);
        PreAuthorizeService preAuthorizeService = mock(PreAuthorizeService.class);
        UserAndOtpSignRequestController controller = new UserAndOtpSignRequestController(
                mock(SignRequestService.class),
                mock(CommentService.class),
                mock(UserService.class),
                globalProperties,
                signBookService,
                mock(UiFetchSignRequestService.class),
                preAuthorizeService,
                mock(MobileSignTokenService.class),
                mock(DataService.class),
                mock(ObjectMapper.class),
                mock(SpringTemplateEngine.class),
                mock(SignRequestCommentNotificationService.class));

        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/otp/signrequests/transfert/42");
        request.getSession().setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY,
                SecurityContextHolder.getContext());
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                "otp-user", null, List.of(new SimpleGrantedAuthority("ROLE_OTP"))));
        RedirectAttributesModelMap redirectAttributes = new RedirectAttributesModelMap();

        String result = controller.transfer("otp-user", 42L, "new@example.org", null, null, null,
                keepFollow, request, redirectAttributes);

        assertThat(result).isEqualTo("redirect:/otp-access/transferred");
        assertThat(request.getSession(false)).isNull();
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        verify(signBookService).transfertSignRequest(42L, "otp-user", "new@example.org", null, null, null, keepFollow);
        verifyNoInteractions(preAuthorizeService);
    }
}
