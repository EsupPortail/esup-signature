package org.esupportail.esupsignature.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.entity.AuditTrail;
import org.esupportail.esupsignature.entity.Data;
import org.esupportail.esupsignature.entity.SignBook;
import org.esupportail.esupsignature.entity.SignRequest;
import org.esupportail.esupsignature.entity.enums.SignType;
import org.esupportail.esupsignature.entity.enums.SignWith;
import org.esupportail.esupsignature.repository.SignBookRepository;
import org.esupportail.esupsignature.service.utils.StepStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class SignBookSigningLockOrderTest {

    private final SignBookRepository signBookRepository = mock(SignBookRepository.class);
    private final SignRequestService signRequestService = mock(SignRequestService.class);
    private final DataService dataService = mock(DataService.class);
    private final GlobalProperties globalProperties = mock(GlobalProperties.class);
    private final UserService userService = mock(UserService.class);
    private final SignBookService signBookService = mock(SignBookService.class, CALLS_REAL_METHODS);
    private final SignBook signBook = new SignBook();
    private final Data data = new Data();

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(signBookService, "signBookRepository", signBookRepository);
        ReflectionTestUtils.setField(signBookService, "signRequestService", signRequestService);
        ReflectionTestUtils.setField(signBookService, "dataService", dataService);
        ReflectionTestUtils.setField(signBookService, "globalProperties", globalProperties);
        ReflectionTestUtils.setField(signBookService, "userService", userService);
        ReflectionTestUtils.setField(signBookService, "objectMapper", new ObjectMapper());
    }

    @Test
    void signersOfTheSameBookLockBookBeforeDataAndSigning() throws Exception {
        when(globalProperties.getAuthorizedSignTypes()).thenReturn(List.of(SignWith.imageStamp));
        when(dataService.getBySignBookForUpdate(signBook)).thenReturn(data);
        InOrder inOrder = inOrder(signBookRepository, signRequestService, dataService);

        signAndVerifyLockOrder(11L, "signer-one", inOrder);
        signAndVerifyLockOrder(12L, "signer-two", inOrder);
    }

    @Test
    void missingBookStopsBeforeLoadingOrLockingData() {
        when(signBookRepository.findBySignRequestIdForUpdate(11L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> signBookService.initSign(11L, "[]", null, "{}", "",
                "imageStamp", null, null, "signer-one", "signer-one", false))
                .isInstanceOf(NoSuchElementException.class);

        verifyNoInteractions(signRequestService, dataService);
    }

    private void signAndVerifyLockOrder(Long signRequestId, String userEppn, InOrder inOrder) throws Exception {
        SignRequest signRequest = mock(SignRequest.class);
        when(signRequest.getParentSignBook()).thenReturn(signBook);
        when(signRequest.getAuditTrail()).thenReturn(mock(AuditTrail.class));
        when(signRequest.getCurrentSignType()).thenReturn(SignType.hiddenVisa);
        when(signBookRepository.findBySignRequestIdForUpdate(signRequestId)).thenReturn(Optional.of(signBook));
        when(signRequestService.getById(signRequestId)).thenReturn(signRequest);
        when(userService.getSignRequestParamsesFromJson("[]", userEppn)).thenReturn(List.of());
        when(signRequestService.sign(signRequest, "", "imageStamp", null, data, Map.of(),
                userEppn, userEppn, null, null, false)).thenReturn(StepStatus.not_completed);

        assertThat(signBookService.initSign(signRequestId, "[]", null, "{}", "", "imageStamp",
                null, null, userEppn, userEppn, false)).isEqualTo(StepStatus.not_completed);

        inOrder.verify(signBookRepository).findBySignRequestIdForUpdate(signRequestId);
        inOrder.verify(signRequestService).getById(signRequestId);
        inOrder.verify(dataService).getBySignBookForUpdate(signBook);
        inOrder.verify(signRequestService).sign(signRequest, "", "imageStamp", null, data, Map.of(),
                userEppn, userEppn, null, null, false);
    }
}
