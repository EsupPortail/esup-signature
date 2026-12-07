package org.esupportail.esupsignature.service;

import org.esupportail.esupsignature.service.utils.sign.MobileSignTokenService;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MobileSignTokenServiceTest {

    @Test
    void photoPreviewCanBeConsumedAfterCropping() {
        MobileSignTokenService service = new MobileSignTokenService();
        String token = service.createToken("user@example.org");

        assertTrue(service.saveSignaturePreview(token, "data:image/jpeg;base64,photo", MobileSignTokenService.SIGNATURE_SOURCE_PHOTO));
        assertEquals(MobileSignTokenService.SIGNATURE_SOURCE_PHOTO, service.getPendingSignaturePreviewSource(token));
        assertTrue(service.consumePendingSignaturePreview(token, "user@example.org", "data:image/png;base64,cropped"));
    }

    @Test
    void drawnPreviewStillRequiresTheOriginalPayload() {
        MobileSignTokenService service = new MobileSignTokenService();
        String token = service.createToken("user@example.org");

        assertTrue(service.saveSignaturePreview(token, "data:image/png;base64,drawn", MobileSignTokenService.SIGNATURE_SOURCE_DRAW));
        assertFalse(service.consumePendingSignaturePreview(token, "user@example.org", "data:image/png;base64,changed"));
        assertTrue(service.consumePendingSignaturePreview(token, "user@example.org", "data:image/png;base64,drawn"));
    }

    @Test
    void eachNewDrawingReplacesThePreviewAndGetsANewRevision() {
        MobileSignTokenService service = new MobileSignTokenService();
        String token = service.createToken("user@example.org");

        assertTrue(service.saveSignaturePreview(token, "data:image/png;base64,first", MobileSignTokenService.SIGNATURE_SOURCE_DRAW));
        Long firstRevision = service.getPendingSignaturePreviewTimestamp(token);

        assertTrue(service.saveSignaturePreview(token, "data:image/png;base64,second", MobileSignTokenService.SIGNATURE_SOURCE_DRAW));

        assertEquals("data:image/png;base64,second", service.getPendingSignaturePreview(token));
        assertTrue(service.getPendingSignaturePreviewTimestamp(token) > firstRevision);
    }
}
