package org.esupportail.esupsignature.dto.mapper;

import org.esupportail.esupsignature.dto.page.admin.AdminFormDetailViewDto;
import org.esupportail.esupsignature.entity.WorkflowStep;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.expression.spel.standard.SpelExpressionParser;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class UiAdminFormMapperTest {

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"Approval by manager"})
    void exposesStepDescriptionToTemplateExpressions(String description) {
        WorkflowStep workflowStep = new WorkflowStep();
        workflowStep.setName("step-name");
        workflowStep.setDescription(description);
        UiAdminFormMapper uiAdminFormMapper = new UiAdminFormMapper(null);

        AdminFormDetailViewDto.WorkflowStepDto workflowStepDto =
                uiAdminFormMapper.toAdminFormWorkflowStepDto(workflowStep, List.of());

        assertThat(workflowStepDto.getName()).isEqualTo("step-name");
        assertThat(workflowStepDto.getDescription()).isEqualTo(description);
        assertThat(new SpelExpressionParser().parseExpression("description")
                .getValue(workflowStepDto, String.class)).isEqualTo(description);
    }
}
