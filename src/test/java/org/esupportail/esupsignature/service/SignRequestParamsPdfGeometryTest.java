package org.esupportail.esupsignature.service;

import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.entity.SignRequestParams;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class SignRequestParamsPdfGeometryTest {

    @ParameterizedTest
    @CsvSource({"150,75,1", "300,150,1", "200,50,1", "150,75,0.75"})
    void detectedDimensionsRenderAtThePdfFieldSize(float width, float height, float fixFactor) {
        GlobalProperties properties = new GlobalProperties();
        properties.setFixFactor(fixFactor);
        SignRequestParamsService service = new SignRequestParamsService(null, null, properties, null);
        PDPage page = new PDPage(PDRectangle.A4);
        PDRectangle field = new PDRectangle(30, 100, width, height);

        SignRequestParams params = service.createFromPdf("signature", field, 1, page, true);

        assertThat(params.getSignWidth() * params.getSignScale() * fixFactor).isCloseTo(width, within(0.5f));
        assertThat(params.getSignHeight() * params.getSignScale() * fixFactor).isCloseTo(height, within(0.5f));
        assertThat(params.getxPos() * fixFactor).isCloseTo(30f, within(0.5f));
        assertThat(params.getyPos() * fixFactor).isCloseTo(page.getCropBox().getHeight() - 100 - height, within(0.5f));
    }
}
