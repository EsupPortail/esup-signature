package org.esupportail.esupsignature.dto.ui.global;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.entity.SignRequestParams;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class SignatureUiConfigDtoTest {

    @Test
    void exposesForcedAppearanceWithoutPlacementOrPersistenceFields() {
        SignRequestParams params = new SignRequestParams();
        params.setId(42L);
        params.setAddWatermark(true);
        params.setAddExtra(true);
        params.setExtraName(true);
        params.setExtraText("Required");
        SignatureUiConfigDto config = SignatureUiConfigDto.fromGlobalProperties(new GlobalProperties());
        config.setForceSignRequestParams(UiGlobalPropertiesDto.ExternalSignatureParamsDto.fromSignRequestParams(params));

        JsonNode forced = new ObjectMapper().valueToTree(config).get("forceSignRequestParams");
        assertThat(forced.get("addWatermark").asBoolean()).isTrue();
        assertThat(forced.get("extraName").asBoolean()).isTrue();
        assertThat(forced.get("extraText").asText()).isEqualTo("Required");
        assertThat(forced.has("xPos")).isFalse();
        assertThat(forced.has("id")).isFalse();
        assertThat(SignatureUiConfigDto.fromGlobalProperties(new GlobalProperties()).getForceSignRequestParams()).isNull();
    }


    @Test
    void exposesOnlySupportedVisaParamsDespiteJsonIgnoreOnGlobalProperties() {
        GlobalProperties properties = new GlobalProperties();
        SignRequestParams params = new SignRequestParams();
        params.setSignImageNumber(2);
        params.setIsExtraText(true);
        params.setAddWatermark(true);
        params.setAllPages(true);
        params.setAddImage(false);
        params.setAddExtra(true);
        params.setExtraType(true);
        params.setExtraName(true);
        params.setExtraDate(true);
        params.setExtraOnTop(false);
        params.setExtraText("Viser par : ");
        params.setId(42L);
        properties.setVisaSignatureParams(params);

        ObjectMapper mapper = new ObjectMapper();
        JsonNode visa = mapper.valueToTree(SignatureUiConfigDto.fromGlobalProperties(properties)).get("visaSignatureParams");

        assertThat(visa.size()).isEqualTo(11);
        assertThat(visa.get("signImageNumber").asInt()).isEqualTo(2);
        assertThat(visa.get("isExtraText").asBoolean()).isTrue();
        assertThat(visa.get("addWatermark").asBoolean()).isTrue();
        assertThat(visa.get("allPages").asBoolean()).isTrue();
        assertThat(visa.get("addImage").asBoolean()).isFalse();
        assertThat(visa.get("addExtra").asBoolean()).isTrue();
        assertThat(visa.get("extraType").asBoolean()).isTrue();
        assertThat(visa.get("extraName").asBoolean()).isTrue();
        assertThat(visa.get("extraDate").asBoolean()).isTrue();
        assertThat(visa.get("extraOnTop").asBoolean()).isFalse();
        assertThat(visa.get("extraText").asText()).isEqualTo("Viser par : ");
        assertThat(visa.has("id")).isFalse();
        assertThat(visa.has("textPart")).isFalse();
    }

    @Test
    void bindsVisaConfigurationAndExposesItsExtraText() {
        MapConfigurationPropertySource source = new MapConfigurationPropertySource(Map.of(
                "global.visa-signature-params.add-watermark", "false",
                "global.visa-signature-params.add-extra", "true",
                "global.visa-signature-params.extra-date", "true",
                "global.visa-signature-params.is-extra-text", "true",
                "global.visa-signature-params.extra-text", "Viser par : ",
                "global.visa-signature-params.sign-image-number", "0"
        ));
        GlobalProperties properties = new Binder(source).bind("global", GlobalProperties.class).get();
        VisaSignatureParamsDto visa = SignatureUiConfigDto.fromGlobalProperties(properties).getVisaSignatureParams();

        assertThat(visa.getExtraText()).isEqualTo("Viser par : ");
        assertThat(visa.getIsExtraText()).isTrue();
        assertThat(visa.getAddWatermark()).isFalse();
        assertThat(visa.getAddExtra()).isTrue();
        assertThat(visa.getExtraDate()).isTrue();
        assertThat(visa.getSignImageNumber()).isZero();
        assertThat(properties.getVisaSignatureParams().getTextPart()).isNull();
    }

    @Test
    void absentVisaConfigurationRemainsNull() {
        assertThat(SignatureUiConfigDto.fromGlobalProperties(new GlobalProperties()).getVisaSignatureParams()).isNull();
    }
}
