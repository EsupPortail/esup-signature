package org.esupportail.esupsignature.service.utils.file;

import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.entity.SignRequestParams;
import org.esupportail.esupsignature.entity.User;
import org.esupportail.esupsignature.entity.enums.SignType;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class SignatureExtraAlignmentTest {
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void fixedLinesAndFreeTextShareTheSameLeftOriginAtEverySignatureScale(boolean extraOnTop) throws Exception {
        for (int dpi : new int[]{100, 300}) {
            for (float scale : new float[]{0.5f, 1f, 1.5f}) {
                GlobalProperties properties = new GlobalProperties();
                properties.setSignatureImageDpi(dpi);
                properties.setDefaultFontSize(12);
                properties.setSignatureExtraLineHeightFactor(1.5f);
                FileService service = new FileService(properties);
                SignRequestParams params = new SignRequestParams();
                params.setAddExtra(true);
                params.setExtraOnTop(extraOnTop);
                params.setExtraType(true);
                params.setExtraName(true);
                params.setExtraText("Signature");
                params.setSignScale(scale);
                User user = new User();
                user.setFirstname("Signature");
                user.setName("");
                BufferedImage blank = new BufferedImage(200, 100, BufferedImage.TYPE_INT_ARGB);
                ByteArrayOutputStream source = new ByteArrayOutputStream();
                ImageIO.write(blank, "png", source);
                try (InputStream rendered = service.addTextToImage(new ByteArrayInputStream(source.toByteArray()),
                        params, SignType.signature, user, new Date(), false)) {
                    BufferedImage image = ImageIO.read(rendered);
                    List<Integer> lineOrigins = new ArrayList<>();
                    int lineLeft = image.getWidth();
                    boolean insideLine = false;
                    for (int y = 0; y < image.getHeight(); y++) {
                        int rowLeft = image.getWidth();
                        for (int x = 0; x < image.getWidth(); x++) {
                            int pixel = image.getRGB(x, y);
                            if ((pixel >>> 24) > 127 && (pixel & 0x00ffffff) < 0x808080) rowLeft = Math.min(rowLeft, x);
                        }
                        if (rowLeft < image.getWidth()) {
                            insideLine = true;
                            lineLeft = Math.min(lineLeft, rowLeft);
                        } else if (insideLine) {
                            lineOrigins.add(lineLeft);
                            lineLeft = image.getWidth();
                            insideLine = false;
                        }
                    }
                    assertThat(lineOrigins).as("top=%s, DPI=%s, scale=%s", extraOnTop, dpi, scale).hasSize(3);
                    assertThat(lineOrigins).containsOnly(lineOrigins.getFirst());
                    int textOrigin = 0;
                    if (!extraOnTop) textOrigin = Math.round(200 * scale * (dpi / 100));
                    assertThat(lineOrigins.getFirst()).isBetween(textOrigin, textOrigin + Math.round(2 * scale * (dpi / 100)));
                }
            }
        }
    }
}
