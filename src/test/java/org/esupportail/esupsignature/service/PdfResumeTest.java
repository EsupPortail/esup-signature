package org.esupportail.esupsignature.service;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.graphics.optionalcontent.PDOptionalContentGroup;
import org.apache.pdfbox.pdmodel.graphics.optionalcontent.PDOptionalContentProperties;
import org.apache.pdfbox.pdmodel.interactive.digitalsignature.PDSignature;
import org.apache.pdfbox.pdmodel.interactive.form.PDAcroForm;
import org.apache.pdfbox.pdmodel.interactive.form.PDSignatureField;
import org.esupportail.esupsignature.dto.validation.SimpleSignatureProof;
import org.esupportail.esupsignature.service.utils.pdf.PdfService;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.security.MessageDigest;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PdfResumeTest {
    private final PdfService pdfs = mock(PdfService.class, CALLS_REAL_METHODS);

    @Test
    void keepsEveryActionOfSelectedStepsAndRestoresBeforeAllActionsOfDiscardedStep() throws Exception {
        String alice = "layer_10_recipients_1_action_aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa";
        String bob = "layer_10_recipients_2_action_bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb";
        String next = "layer_20_recipients_3_action_cccccccc-cccc-cccc-cccc-cccccccccccc";
        byte[] first = addLayer(original(), alice);
        byte[] both = addLayer(first, bob);
        byte[] last = addLayer(both, next);
        try (PDDocument filtered = Loader.loadPDF(pdfs.removeOptionalContentAfterSteps(last, Set.of(10L)))) {
            assertTrue(filtered.getDocumentCatalog().getOCProperties().isGroupEnabled(alice));
            assertTrue(filtered.getDocumentCatalog().getOCProperties().isGroupEnabled(bob));
            assertFalse(filtered.getDocumentCatalog().getOCProperties().isGroupEnabled(next));
        }
        byte[] restored = pdfs.getRevisionBeforeLayers(last, Set.of(alice, bob), Set.of(next));
        assertNotNull(restored);
        assertEquals(Set.of(alice, bob), pdfs.getApplicationLayerNames(restored));
        assertTrue(pdfs.isLayerForStep(alice, 10L));
        assertFalse(pdfs.isLayerForStep(alice, 1L));
        assertTrue(pdfs.isLayerForStep("layer_10", 10L));
    }

    @Test
    void restoresBeforeTheTargetLayerAndPreservesEarlierProofBytes() throws Exception {
        byte[] first = addLayer(original(), "layer_10");
        SimpleSignatureProof proof = new SimpleSignatureProof();
        proof.setProofVersion(1);
        proof.setProofId("proof-1");
        proof.setIssuer("test");
        proof.setDigestAlgorithm("SHA3-256");
        proof.setDigestScope("SIGNED_REVISION");
        proof.setRevisionLength((long) first.length);
        proof.setDocumentDigest(HexFormat.of().formatHex(MessageDigest.getInstance("SHA3-256").digest(first)));
        proof.setCreatedAt(new Date());
        byte[] withProof = pdfs.appendSimpleSignatureProof(first, proof);
        byte[] second = addLayer(withProof, "layer_20");
        byte[] restored = pdfs.getRevisionBeforeLayers(second, Set.of("layer_10"), Set.of("layer_20", "layer_30"));
        assertNotNull(restored);
        assertEquals(Set.of("layer_10"), pdfs.getApplicationLayerNames(restored));
        assertArrayEquals(first, Arrays.copyOf(restored, first.length));
        assertEquals("proof-1", pdfs.readSimpleSignatureProofs(restored).get(0).getProofId());
        assertFalse(pdfs.hasCertificateSignature(restored));
        try (PDDocument document = Loader.loadPDF(withProof)) {
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            document.save(output);
            byte[] rewritten = addLayer(output.toByteArray(), "layer_20");
            assertNull(pdfs.getRevisionBeforeLayers(rewritten, Set.of("layer_10"), Set.of("layer_20")));
        }
    }

    @Test
    void canRestoreFirstStepAndCannotInventMissingRevisions() throws Exception {
        byte[] base = original();
        byte[] first = addLayer(base, "layer_10");
        byte[] restored = pdfs.getRevisionBeforeLayers(first, Set.of(), Set.of("layer_10"));
        assertNotNull(restored);
        assertTrue(pdfs.getApplicationLayerNames(restored).isEmpty());
        assertNull(pdfs.getRevisionBeforeLayers(first, Set.of("layer_99"), Set.of("layer_10")));
        // Full rewrites lose older revisions; hiding an existing layer is not a restoration.
        try (PDDocument document = Loader.loadPDF(first)) {
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            document.save(output);
            assertNull(pdfs.getRevisionBeforeLayers(output.toByteArray(), Set.of(), Set.of("layer_10")));
        }
    }

    @Test
    void canExtractAnUnsignedRevisionBeforeALaterCertificate() throws Exception {
        byte[] first = addLayer(original(), "layer_10");
        byte[] second = addLayer(first, "layer_20");
        byte[] certified = addCertificate(second);
        assertTrue(pdfs.hasCertificateSignature(certified));
        byte[] restored = pdfs.getRevisionBeforeLayers(certified, Set.of("layer_10"), Set.of("layer_20"));
        assertNotNull(restored);
        assertFalse(pdfs.hasCertificateSignature(restored));
        assertEquals(Set.of("layer_10"), pdfs.getApplicationLayerNames(restored));
    }

    static byte[] original() throws Exception {
        try (PDDocument document = new PDDocument()) {
            document.addPage(new PDPage());
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            document.save(output);
            return output.toByteArray();
        }
    }

    static byte[] addLayer(byte[] input, String name) throws Exception {
        try (PDDocument document = Loader.loadPDF(input)) {
            PDOptionalContentProperties properties = document.getDocumentCatalog().getOCProperties();
            if (properties == null) {
                properties = new PDOptionalContentProperties();
                document.getDocumentCatalog().setOCProperties(properties);
            }
            properties.addGroup(new PDOptionalContentGroup(name));
            properties.getCOSObject().setNeedToBeUpdated(true);
            document.getDocumentCatalog().getCOSObject().setNeedToBeUpdated(true);
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            document.saveIncremental(output);
            return output.toByteArray();
        }
    }

    static byte[] addCertificate(byte[] input) throws Exception {
        try (PDDocument document = Loader.loadPDF(input)) {
            PDAcroForm form = new PDAcroForm(document);
            PDSignatureField field = new PDSignatureField(form);
            field.setValue(new PDSignature());
            form.getFields().add(field);
            document.getDocumentCatalog().setAcroForm(form);
            document.getDocumentCatalog().getCOSObject().setNeedToBeUpdated(true);
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            document.saveIncremental(output);
            return output.toByteArray();
        }
    }
}
