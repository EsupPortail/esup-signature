package org.esupportail.esupsignature.service;

import org.esupportail.esupsignature.entity.LiveWorkflow;
import org.esupportail.esupsignature.entity.SignBook;
import org.esupportail.esupsignature.entity.SignRequest;
import org.esupportail.esupsignature.entity.User;
import org.esupportail.esupsignature.entity.Workflow;
import org.esupportail.esupsignature.entity.enums.SignRequestStatus;
import org.esupportail.esupsignature.entity.enums.UserType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;
import java.util.List;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class SignRequestObserverAnnotationTest {
    @AfterEach
    void clearAuthentication() {
        SecurityContextHolder.clearContext();
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void otpObserverAnnotationRightsRespectWorkflow(boolean externalCanEdit) {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                "observer", null, List.of(new SimpleGrantedAuthority("ROLE_OTP_VIEWER"))));
        SignRequestService signRequestService = mock(SignRequestService.class, CALLS_REAL_METHODS);
        UserService userService = mock(UserService.class);
        ReflectionTestUtils.setField(signRequestService, "userService", userService);
        User user = new User();
        user.setEppn("observer");
        user.setUserType(UserType.external);
        when(userService.getByEppn("observer")).thenReturn(user);
        Workflow workflow = new Workflow();
        workflow.setExternalCanEdit(externalCanEdit);
        LiveWorkflow liveWorkflow = new LiveWorkflow();
        liveWorkflow.setWorkflow(workflow);
        SignBook signBook = new SignBook();
        signBook.setLiveWorkflow(liveWorkflow);
        signBook.getViewers().add(user);
        User creator = new User();
        creator.setEppn("creator");
        SignRequest signRequest = new SignRequest();
        signRequest.setParentSignBook(signBook);
        signRequest.setCreateBy(creator);
        signRequest.setStatus(SignRequestStatus.pending);
        signRequest.setDeleted(false);
        doReturn(signRequest).when(signRequestService).getById(42L);
        assertThat(signRequestService.isEditable(42L, "observer")).isEqualTo(externalCanEdit);
    }
}
