package org.esupportail.esupsignature.web;

import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.dto.ui.global.SignTextpartPrefillDto;
import org.esupportail.esupsignature.service.SignTextpartPrefillService;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockServletContext;
import org.springframework.ui.ExtendedModelMap;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verifyNoInteractions;

class GlobalAttributsControllerAdviceTest {
    @ParameterizedTest
    @ValueSource(strings = {"/admin/workflows/steps/10", "/manager/workflows/steps/10", "/user/users"})
    void pagesWithoutSigningDoNotResolvePrefills(String path) {
        SignTextpartPrefillService prefills = mock(SignTextpartPrefillService.class);
        GlobalAttributsControllerAdvice advice = new GlobalAttributsControllerAdvice(
                new GlobalProperties(), null, null, new MockServletContext(), null, null, prefills, null);
        advice.init();
        MockHttpServletRequest request = new MockHttpServletRequest("GET", path);
        request.setServletPath(path);
        ExtendedModelMap model = new ExtendedModelMap();

        advice.globalAttributes(null, "admin", model, request);

        assertThat(model).doesNotContainKey("signTextpartPrefills");
        verifyNoInteractions(prefills);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/user/signrequests/10", "/user/signbooks/10", "/user/wizard/new"})
    void signingPagesKeepAuthenticatedUserPrefills(String path) {
        SignTextpartPrefillService prefills = mock(SignTextpartPrefillService.class);
        Map<String, SignTextpartPrefillDto> values = Map.of("title", new SignTextpartPrefillDto());
        when(prefills.resolve("alice")).thenReturn(values);
        GlobalAttributsControllerAdvice advice = new GlobalAttributsControllerAdvice(
                new GlobalProperties(), null, null, new MockServletContext(), null, null, prefills, null);
        advice.init();
        MockHttpServletRequest request = new MockHttpServletRequest("GET", path);
        request.setServletPath(path);
        ExtendedModelMap model = new ExtendedModelMap();

        advice.globalAttributes(null, "alice", model, request);

        assertThat(model.getAttribute("signTextpartPrefills")).isSameAs(values);
    }
}
