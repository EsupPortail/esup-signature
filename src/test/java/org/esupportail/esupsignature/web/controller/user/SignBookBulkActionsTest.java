package org.esupportail.esupsignature.web.controller.user;

import org.esupportail.esupsignature.ExpectedErrorLogsExtension;
import org.junit.jupiter.api.extension.RegisterExtension;

import org.esupportail.esupsignature.exception.EsupSignatureRuntimeException;
import org.esupportail.esupsignature.service.SignBookService;
import org.esupportail.esupsignature.service.security.PreAuthorizeService;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SignBookBulkActionsTest {

    @RegisterExtension
    final ExpectedErrorLogsExtension expectedLogs = new ExpectedErrorLogsExtension(SignBookController.class);

    @Mock private SignBookService signBookService;
    @Mock private PreAuthorizeService preAuthorizeService;
    @InjectMocks private SignBookController signBookController;

    @ParameterizedTest
    @CsvSource({"delete, false", "delete, true", "restore, false", "restore, true"})
    void reportsFailuresWithoutASuccessMessageAndStillProcessesTheRemainingSelection(String action, boolean failed) {
        RedirectAttributesModelMap redirectAttributesModelMap = new RedirectAttributesModelMap();
        ResponseEntity<Boolean> responseEntity;
        if (action.equals("restore")) {
            when(preAuthorizeService.signBookRestore(anyLong(), eq("alice"))).thenReturn(true);
            if (failed) {
                doThrow(new EsupSignatureRuntimeException("restore failed")).when(signBookService).restore(42L, "alice");
            }
            responseEntity = signBookController.restoreMultiple("alice", List.of(42L, 43L), redirectAttributesModelMap);
            verify(signBookService).restore(42L, "alice");
            verify(signBookService).restore(43L, "alice");
        } else {
            when(preAuthorizeService.signBookManage(anyLong(), eq("alice"))).thenReturn(true);
            if (failed) {
                doThrow(new EsupSignatureRuntimeException("delete failed")).when(signBookService).delete(42L, "alice");
            }
            responseEntity = signBookController.deleteMultiple("alice", List.of(42L, 43L), redirectAttributesModelMap);
            verify(signBookService).delete(42L, "alice");
            verify(signBookService).delete(43L, "alice");
        }
        if (failed) {
            assertThat(responseEntity.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
            assertThat(responseEntity.getBody()).isFalse();
            assertThat(redirectAttributesModelMap.getFlashAttributes()).doesNotContainKey("message");
        } else {
            assertThat(responseEntity.getStatusCode()).isEqualTo(HttpStatus.OK);
            assertThat(responseEntity.getBody()).isTrue();
            assertThat(redirectAttributesModelMap.getFlashAttributes()).containsKey("message");
        }
    }
}
