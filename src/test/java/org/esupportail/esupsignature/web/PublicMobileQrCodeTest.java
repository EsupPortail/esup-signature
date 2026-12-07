package org.esupportail.esupsignature.web;

import com.google.zxing.BinaryBitmap;
import com.google.zxing.MultiFormatReader;
import com.google.zxing.client.j2se.BufferedImageLuminanceSource;
import com.google.zxing.common.HybridBinarizer;
import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.service.utils.sign.MobileSignTokenService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.ResponseEntity;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class PublicMobileQrCodeTest {

    @ParameterizedTest
    @ValueSource(strings = {"https://sign.example.org", "https://signature.universite.example.org/esup-signature"})
    void roundedQrCodeRemainsReadableAtNativeAndReducedSizes(String rootUrl) throws Exception {
        GlobalProperties properties = new GlobalProperties();
        properties.setRootUrl(rootUrl);
        MobileSignTokenService tokens = mock(MobileSignTokenService.class);
        String token = "12345678-1234-4321-9876-123456789abc";
        when(tokens.tokenExists(token)).thenReturn(true);
        PublicController controller = new PublicController(null, properties, null, null, null, null, null, null, null, tokens);

        ResponseEntity<byte[]> response = controller.showMobileSignQrCode(token);

        assertThat(response.getHeaders().getCacheControl()).isEqualTo("no-store");
        BufferedImage image = ImageIO.read(new ByteArrayInputStream(response.getBody()));
        assertThat(image.getWidth()).isEqualTo(300);
        assertThat(image.getHeight()).isEqualTo(300);
        assertThat(image.getRGB(0, 0)).isEqualTo(Color.WHITE.getRGB());
        String expectedUrl = rootUrl + "/public/mobile-sign/" + token;
        for (int size : new int[]{300, 225}) {
            BufferedImage resized = new BufferedImage(size, size, BufferedImage.TYPE_INT_RGB);
            Graphics2D graphics = resized.createGraphics();
            try {
                graphics.drawImage(image, 0, 0, size, size, null);
            } finally {
                graphics.dispose();
            }
            BinaryBitmap bitmap = new BinaryBitmap(new HybridBinarizer(new BufferedImageLuminanceSource(resized)));
            assertThat(new MultiFormatReader().decode(bitmap).getText()).isEqualTo(expectedUrl);
        }
    }

    @Test
    void unknownTokenDoesNotGenerateAQrCode() throws Exception {
        PublicController controller = new PublicController(null, new GlobalProperties(), null, null, null, null,
                null, null, null, mock(MobileSignTokenService.class));
        assertThat(controller.showMobileSignQrCode("unknown").getStatusCode().value()).isEqualTo(404);
    }
}
