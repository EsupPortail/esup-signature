package org.esupportail.esupsignature.service;

import org.esupportail.esupsignature.dto.mapper.UiAdminWorkflowMapper;
import org.esupportail.esupsignature.dto.ui.global.UiGlobalPropertiesDto.ExternalSignatureParamsDto;
import org.esupportail.esupsignature.entity.enums.SignType;
import org.esupportail.esupsignature.repository.WorkflowStepRepository;
import org.esupportail.esupsignature.entity.SignRequestParams;
import org.esupportail.esupsignature.entity.Workflow;
import org.esupportail.esupsignature.entity.WorkflowStep;
import org.esupportail.esupsignature.repository.SignRequestParamsRepository;
import org.esupportail.esupsignature.repository.WorkflowRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;


class WorkflowForcedSignatureParamsTest {
    private final WorkflowRepository workflows = mock(WorkflowRepository.class);
    private final SignRequestParamsRepository paramsRepository = mock(SignRequestParamsRepository.class);
    private final WorkflowStepRepository steps = mock(WorkflowStepRepository.class);
    private final WorkflowStepService service = new WorkflowStepService(steps, null, null, null,
            null, null, workflows, null, paramsRepository);
    private final Workflow workflow = new Workflow();
    private final WorkflowStep step = new WorkflowStep();

    @BeforeEach
    void setUp() {
        step.setId(20L);
        workflow.getWorkflowSteps().add(step);
        when(workflows.findById(10L)).thenReturn(Optional.of(workflow));
        when(steps.findById(20L)).thenReturn(Optional.of(step));
        when(steps.findByIdWithUsers(20L)).thenReturn(Optional.of(step));
        when(paramsRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
    }

    @ParameterizedTest
    @CsvSource({"false,false,false,'',false", "true,false,false,'',true", "false,true,false,'',true",
            "false,false,true,'',true", "false,false,false,Text,true", "false,false,false,'   ',false"})
    void derivesAddExtraFromTheEnabledExtras(boolean type, boolean name, boolean date, String text, boolean expected) {
        Long id = saveParams(true, true, type, name, date, text);

        SignRequestParams params = step.getForceSignRequestParams();
        assertThat(id).isEqualTo(20L);
        assertThat(params.getAddExtra()).isEqualTo(expected);
        assertThat(params.getAddWatermark()).isTrue();
        assertThat(params.getExtraType()).isEqualTo(type);
        assertThat(params.getExtraName()).isEqualTo(name);
        assertThat(params.getExtraDate()).isEqualTo(date);
        assertThat(params.getIsExtraText()).isEqualTo(text != null && !text.isBlank());
        assertThat(step.getSignRequestParams()).isEmpty();
    }

    @Test
    void updatesExistingParamsWithoutReplacingThemOrChangingTheOtherStep() {
        SignRequestParams existing = new SignRequestParams();
        existing.setId(30L);
        step.setForceSignRequestParams(existing);
        WorkflowStep other = new WorkflowStep();
        workflow.getWorkflowSteps().add(other);

        saveParams(true, false, false, true, false, "");

        assertThat(step.getForceSignRequestParams()).isSameAs(existing);
        assertThat(existing.getId()).isEqualTo(30L);
        assertThat(step.getDescription()).isEqualTo("Updated step");
        assertThat(existing.getAddWatermark()).isFalse();
        assertThat(other.getForceSignRequestParams()).isNull();
        assertThat(new UiAdminWorkflowMapper(new TagService(null)).toAdminWorkflowStepDetailDto(step, java.util.List.of())
                .getForceSignRequestParams().getExtraName()).isTrue();
    }

    @Test
    void disablingForcedAppearancePreservesSignatureSpots() {
        SignRequestParams spot = new SignRequestParams();
        step.getSignRequestParams().add(spot);
        step.setForceSignRequestParams(new SignRequestParams());

        saveParams(false, true, true, true, true, "Ignored");

        assertThat(step.getForceSignRequestParams()).isNull();
        assertThat(step.getSignRequestParams()).containsExactly(spot);
        verifyNoInteractions(paramsRepository);
    }
    private Long saveParams(boolean enabled, boolean watermark, boolean type, boolean name, boolean date, String text) {
        ExternalSignatureParamsDto appearance = new ExternalSignatureParamsDto();
        appearance.setAddWatermark(watermark);
        appearance.setExtraType(type);
        appearance.setExtraName(name);
        appearance.setExtraDate(date);
        appearance.setExtraText(text);
        return service.updateStep(10L, 0, SignType.signature, "Updated step", false, false, false, false,
                false, 1, false, false, false, null, null, null, false, enabled, appearance);
    }

}
