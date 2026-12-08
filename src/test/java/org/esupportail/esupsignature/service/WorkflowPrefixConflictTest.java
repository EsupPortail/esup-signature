package org.esupportail.esupsignature.service;

import org.esupportail.esupsignature.entity.User;
import org.esupportail.esupsignature.exception.WorkflowPrefixAlreadyExistsException;
import org.esupportail.esupsignature.repository.WorkflowRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class WorkflowPrefixConflictTest {

    @Mock
    private WorkflowRepository workflowRepository;

    @Mock
    private UserService userService;

    @InjectMocks
    private WorkflowService workflowService;

    @Test
    void duplicateNormalizedPrefixIsRejectedBeforeSaving() {
        User user = new User();
        user.setEppn("owner");
        when(userService.getSystemUser()).thenReturn(new User());
        when(workflowRepository.countByNameAndCreateByEppn("ownerCircuit", "owner")).thenReturn(1L);

        assertThatThrownBy(() -> workflowService.createWorkflow("Circuit", "Circuit", user, null))
                .isInstanceOf(WorkflowPrefixAlreadyExistsException.class);
        verify(workflowRepository, never()).save(any());
    }
}
