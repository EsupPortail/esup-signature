package org.esupportail.esupsignature.dto.mapper;

import org.esupportail.esupsignature.dto.page.admin.AdminSignRequestShowViewDto;
import org.esupportail.esupsignature.dto.projection.jpa.AdminLogProjectionDto;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class UiFetchSignRequestMapperTest {

    private final UiFetchSignRequestMapper mapper = new UiFetchSignRequestMapper();

    @Test
    void structuredLogProvidesTranslationKeyAndPreservesRawAction() {
        AdminLogProjectionDto log = mock(AdminLogProjectionDto.class);
        when(log.getEventType()).thenReturn("REQUEST_CREATED");
        when(log.getAction()).thenReturn("raw action");

        AdminSignRequestShowViewDto.LogDto dto = mapper.toAdminLogDto(log);

        assertThat(dto.getEventTypeMessageKey()).isEqualTo("businessactiontype.REQUEST_CREATED");
        assertThat(dto.getAction()).isEqualTo("raw action");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = "UNKNOWN_EVENT")
    void legacyOrUnknownEventPreservesRawActionWithoutTranslationKey(String eventType) {
        AdminLogProjectionDto log = mock(AdminLogProjectionDto.class);
        when(log.getEventType()).thenReturn(eventType);
        when(log.getAction()).thenReturn("legacy action");

        AdminSignRequestShowViewDto.LogDto dto = mapper.toAdminLogDto(log);

        assertThat(dto.getEventTypeMessageKey()).isNull();
        assertThat(dto.getAction()).isEqualTo("legacy action");
    }
    @Test
    void annotationThicknessSurvivesJsonAndUiMappingWithoutChangingLegacyDefaults() throws Exception {
        org.esupportail.esupsignature.entity.SignRequestParams params = new org.esupportail.esupsignature.entity.SignRequestParams();
        params.setSignImageNumber(-3);
        assertThat(mapper.toSignRequestParamsFrontDtos(java.util.List.of(params)).getFirst().getStrokeWidth()).isNull();
        params.setStrokeWidth(2.5f);
        com.fasterxml.jackson.databind.ObjectMapper json = new com.fasterxml.jackson.databind.ObjectMapper();
        org.esupportail.esupsignature.entity.SignRequestParams restored = json.readValue(json.writeValueAsBytes(params),
                org.esupportail.esupsignature.entity.SignRequestParams.class);
        assertThat(restored.getStrokeWidth()).isEqualTo(2.5f);
        assertThat(mapper.toSignRequestParamsFrontDtos(java.util.List.of(restored)).getFirst().getStrokeWidth()).isEqualTo(2.5f);
        restored.setStrokeWidth(Float.NaN);
        assertThat(restored.getStrokeWidth()).isNull();
    }

}
