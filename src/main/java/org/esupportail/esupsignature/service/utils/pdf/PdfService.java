package org.esupportail.esupsignature.service.utils.pdf;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.MultiFormatWriter;
import com.google.zxing.WriterException;
import com.google.zxing.client.j2se.MatrixToImageWriter;
import com.google.zxing.common.BitMatrix;
import eu.europa.esig.dss.model.InMemoryDocument;
import eu.europa.esig.dss.pades.SignatureFieldParameters;
import eu.europa.esig.dss.pades.exception.InvalidPasswordException;
import eu.europa.esig.dss.pades.exception.ProtectedDocumentException;
import eu.europa.esig.dss.pdf.PdfPermissionsChecker;
import eu.europa.esig.dss.pdf.pdfbox.PdfBoxDocumentReader;
import eu.europa.esig.dss.validation.reports.Reports;
import org.apache.commons.io.IOUtils;
import org.apache.commons.codec.digest.DigestUtils;
import org.apache.commons.lang3.BooleanUtils;
import org.apache.commons.lang3.SystemUtils;
import org.apache.batik.parser.AWTPathProducer;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.contentstream.operator.Operator;
import org.apache.pdfbox.pdfparser.PDFStreamParser;
import org.apache.pdfbox.cos.COSArray;
import org.apache.pdfbox.cos.COSBase;
import org.apache.pdfbox.cos.COSDictionary;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.*;
import org.apache.pdfbox.pdmodel.PDPageContentStream.AppendMode;
import org.apache.pdfbox.pdmodel.common.PDMetadata;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType0Font;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.graphics.PDXObject;
import org.apache.pdfbox.pdmodel.graphics.color.PDColor;
import org.apache.pdfbox.pdmodel.graphics.color.PDDeviceRGB;
import org.apache.pdfbox.pdmodel.graphics.form.PDFormXObject;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory;
import org.apache.pdfbox.pdmodel.graphics.optionalcontent.PDOptionalContentGroup;
import org.apache.pdfbox.pdmodel.graphics.optionalcontent.PDOptionalContentProperties;
import org.apache.pdfbox.pdmodel.interactive.action.PDActionURI;
import org.apache.pdfbox.pdmodel.interactive.annotation.*;
import org.apache.pdfbox.pdmodel.interactive.digitalsignature.PDSignature;
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.outline.PDDocumentOutline;
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem;
import org.apache.pdfbox.pdmodel.interactive.form.*;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.util.Matrix;
import org.apache.xmpbox.XMPMetadata;
import org.apache.xmpbox.schema.AdobePDFSchema;
import org.apache.xmpbox.schema.DublinCoreSchema;
import org.apache.xmpbox.schema.PDFAIdentificationSchema;
import org.apache.xmpbox.schema.XMPBasicSchema;
import org.apache.xmpbox.type.Attribute;
import org.apache.xmpbox.type.BadFieldValueException;
import org.apache.xmpbox.xml.DomXmpParser;
import org.apache.xmpbox.xml.XmpSerializer;
import org.esupportail.esupsignature.service.validation.DssSignatureValidationService;
import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.config.pdf.PdfConfig;
import org.esupportail.esupsignature.dto.validation.SimpleSignatureIdentity;
import org.esupportail.esupsignature.dto.validation.SimpleSignatureProof;
import org.esupportail.esupsignature.dss.model.DssMultipartFile;
import org.esupportail.esupsignature.entity.*;
import org.esupportail.esupsignature.entity.enums.FieldType;
import org.esupportail.esupsignature.entity.enums.SignType;
import org.esupportail.esupsignature.exception.EsupSignatureRuntimeException;
import org.esupportail.esupsignature.service.LogService;
import org.esupportail.esupsignature.service.utils.file.FileService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;
import org.verapdf.gf.foundry.VeraGreenfieldFoundryProvider;
import org.verapdf.pdfa.Foundries;
import org.verapdf.pdfa.PDFAParser;
import org.verapdf.pdfa.PDFAValidator;
import org.verapdf.pdfa.flavours.PDFAFlavour;
import org.verapdf.pdfa.results.TestAssertion;
import org.verapdf.pdfa.results.ValidationResult;

import javax.imageio.ImageIO;
import javax.xml.transform.TransformerException;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;
import java.awt.*;
import java.awt.geom.Point2D;
import java.awt.geom.AffineTransform;
import java.awt.geom.Area;
import java.awt.geom.PathIterator;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.text.DateFormat;
import java.text.MessageFormat;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.List;
import java.util.stream.Collectors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Service destiné à la gestion, manipulation et validation des fichiers PDF.
 * Il fournit différentes fonctionnalités comme l'ajout de tampons, la conversion en PDF/A,
 * la normalisation de fichiers PDF, et bien d'autres.
 *
 * Ce service utilise principalement les bibliothèques Spring, Apache PDFBox,
 * ainsi que d'autres outils pour la manipulation avancée des fichiers PDF.
 *
 * @author David Lemaignent
 */
@Service
public class PdfService {

    private static final Logger logger = LoggerFactory.getLogger(PdfService.class);
    private static final float SIGNATURE_PAGE_MARGIN = 2f;
    private static final COSName LEGACY_ESUP_SIGNATURE_PROOFS = COSName.getPDFName("ESUPSignatureProofs");
    private static final COSName ESUP_SIGNATURE_PROOFS = COSName.getPDFName("ESUP_SignatureProofs");
    private static final COSName ESUP_PROOF_VERSION = COSName.getPDFName("ProofVersion");
    private static final COSName ESUP_PROOF_ID = COSName.getPDFName("ProofId");
    private static final COSName ESUP_ISSUER = COSName.getPDFName("Issuer");
    private static final COSName ESUP_DIGEST_ALGORITHM = COSName.getPDFName("DigestAlgorithm");
    private static final COSName ESUP_DIGEST_SCOPE = COSName.getPDFName("DigestScope");
    private static final COSName ESUP_REVISION_LENGTH = COSName.getPDFName("RevisionLength");
    private static final COSName ESUP_DOCUMENT_DIGEST = COSName.getPDFName("DocumentDigest");
    private static final COSName ESUP_CREATED_AT = COSName.getPDFName("CreatedAt");
    private static final byte[] PDF_END_MARKER = "%%EOF".getBytes(StandardCharsets.US_ASCII);
    private static final int MAX_PREVIOUS_REVISIONS_TO_SCAN = 128;
    private static final ObjectMapper SIMPLE_SIGNATURE_METADATA_MAPPER = new ObjectMapper();
    private static final Map<Integer, Shape> VECTOR_ANNOTATION_PATHS = loadVectorAnnotationPaths();

    private final PdfConfig pdfConfig;
    private final FileService fileService;
    private final GlobalProperties globalProperties;
    private final LogService logService;
    private final DssSignatureValidationService validationService;

    public PdfService(PdfConfig pdfConfig, FileService fileService, GlobalProperties globalProperties, LogService logService, DssSignatureValidationService validationService) {
        this.pdfConfig = pdfConfig;
        this.fileService = fileService;
        this.globalProperties = globalProperties;
        this.logService = logService;
        this.validationService = validationService;
    }

    /**
     * Ajoute une image de type tampon à un fichier PDF spécifié.
     *
     * @param inputStream Le flux de données du fichier PDF d'entrée
     * @param signRequest La requête de signature associée
     * @param signRequestParams Les paramètres de la requête de signature
     * @param j L'indice de la page où le tampon sera appliqué
     * @param user L'utilisateur effectuant l'opération
     * @param date La date de l'opération
     * @param otp Utilisé pour les signatures OTP
     * @param endingWithCert Indique si l'opération doit se terminer par une certification
     * @return Le fichier PDF modifié en tant que tableau de bytes
     */

    public byte[] stampImage(byte[] inputStream, SignRequest signRequest, SignRequestParams signRequestParams, int j, User user, Date date, Boolean otp, Boolean endingWithCert, String ocgName) {
        return stampImages(inputStream, signRequest, Collections.singletonList(signRequestParams), j, user, date,
                otp, endingWithCert, ocgName, null, null, Map.of(), null, false);
    }

    public byte[] stampImageIncrementally(byte[] inputStream, SignRequest signRequest,
                                          SignRequestParams signRequestParams, int j, User user, Date date,
                                          Boolean otp, Boolean endingWithCert, String ocgName) {
        return stampImages(inputStream, signRequest, Collections.singletonList(signRequestParams), j, user, date,
                otp, endingWithCert, ocgName, null, null, Map.of(), null, true);
    }

    public byte[] stampImagesIncrementally(byte[] inputStream, SignRequest signRequest,
                                           List<SignRequestParams> signRequestParamses, User user, Date date,
                                           Boolean otp, String ocgName, String proofId, String issuer) {
        return stampImages(inputStream, signRequest, signRequestParamses, 1, user, date, otp, false, ocgName,
                proofId, issuer, Map.of(), null, true);
    }

    public byte[] stampImagesAndFillFormIncrementally(byte[] inputStream, SignRequest signRequest,
                                                      List<SignRequestParams> signRequestParamses, User user,
                                                      Date date, Boolean otp, String ocgName, String proofId,
                                                      String issuer, Map<String, String> formDatas, Form form) {
        return stampImages(inputStream, signRequest, signRequestParamses, 1, user, date, otp, false, ocgName,
                proofId, issuer, formDatas, form, true);
    }

    private byte[] stampImages(byte[] inputStream, SignRequest signRequest,
                               List<SignRequestParams> signRequestParamses, int j, User user, Date date,
                               Boolean otp, Boolean endingWithCert, String ocgName, String proofId, String issuer,
                               Map<String, String> formDatas, Form form, boolean incremental) {
        LiveWorkflowStep liveWorkflowStep = signRequest.getParentSignBook().getLiveWorkflow().getCurrentStep();
        SignType signType = signRequest.getParentSignBook().getLiveWorkflow().getCurrentStep().getSignType();
        try (PDDocument pdDocument = Loader.loadPDF(inputStream)) {
            if (incremental && pdDocument.isEncrypted()) {
                throw new EsupSignatureRuntimeException("La sauvegarde incrémentale d'un PDF chiffré n'est pas prise en charge");
            }
            pdDocument.setAllSecurityToBeRemoved(true);
            PDOptionalContentGroup ocg = new PDOptionalContentGroup(ocgName);
            PDOptionalContentProperties ocProperties = pdDocument.getDocumentCatalog().getOCProperties();
            if (ocProperties == null) {
                ocProperties = new PDOptionalContentProperties();
                pdDocument.getDocumentCatalog().setOCProperties(ocProperties);
            }
            PDOptionalContentGroup existingOcg = ocProperties.getGroup(ocgName);
            if (existingOcg != null) {
                ocg = existingOcg;
            } else {
                ocProperties.addGroup(ocg);
            }
            Set<PDPage> updatedPages = new LinkedHashSet<>();
            fillFormFieldsIncrementally(pdDocument, formDatas, form, signRequest.getId(), ocg, updatedPages);
            for (SignRequestParams signRequestParams : signRequestParamses) {
                if(liveWorkflowStep.getRecipients().size() == 1 && !liveWorkflowStep.getRecipients().get(0).getUser().equals(user)) {
                    signRequestParams.setSignScale(.5f);
                    signRequestParams.setAddWatermark(true);
                    signRequestParams.setAddExtra(true);
                    signRequestParams.setIsExtraText(true);
                    signRequestParams.setExtraText(liveWorkflowStep.getRecipients().get(0).getUser().getFirstname() + " " + liveWorkflowStep.getRecipients().get(0).getUser().getName() + " P.O. " + user.getFirstname() + " " + user.getName());
                }
                PdfParameters pdfParameters = getPdfParameters(pdDocument, signRequestParams.getSignPageNumber());
                if(signRequestParams.getAllPages() != null && signRequestParams.getAllPages() && liveWorkflowStep.allowsMultipleSignatureImages()) {
                    int i = 1;
                    for(PDPage pdPage : pdDocument.getPages()) {
                        if(i != signRequestParams.getSignPageNumber()
                                || signRequest.getParentSignBook().getLiveWorkflow().getCurrentStep().getSignType().equals(SignType.signature)
                                || Objects.equals(signRequestParams.getSignImageNumber(), 999997)) {
                            stampImageToPage(signRequest, signRequestParams, user, signType, pdfParameters, pdDocument,
                                    pdPage, i, date, otp, endingWithCert, ocg, proofId, issuer);
                            updatedPages.add(pdPage);
                        }
                        i++;
                    }
                } else if(j > 0) {
                    PDPage pdPage = pdDocument.getPage(signRequestParams.getSignPageNumber() - 1);
                    stampImageToPage(signRequest, signRequestParams, user, signType, pdfParameters, pdDocument,
                            pdPage, signRequestParams.getSignPageNumber(), date, otp, endingWithCert, ocg,
                            proofId, issuer);
                    updatedPages.add(pdPage);
                }
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            if (incremental) {
                markIncrementalUpdate(pdDocument, ocProperties, updatedPages);
                pdDocument.saveIncremental(out);
            } else {
                pdDocument.save(out);
            }
            return out.toByteArray();
        } catch (IOException e) {
            logger.error("error to add image", e);
            throw new EsupSignatureRuntimeException("Impossible d'ajouter les éléments au PDF", e);
        }
    }

    private void fillFormFieldsIncrementally(PDDocument document, Map<String, String> formDatas, Form form,
                                             Long signRequestId, PDOptionalContentGroup ocg,
                                             Set<PDPage> updatedPages) throws IOException {
        if (formDatas == null || formDatas.isEmpty()) {
            return;
        }
        PDAcroForm acroForm = document.getDocumentCatalog().getAcroForm();
        if (acroForm == null) {
            throw new EsupSignatureRuntimeException("Le PDF ne contient pas l'AcroForm attendu");
        }
        PDResources resources = acroForm.getDefaultResources();
        if (resources == null) {
            resources = new PDResources();
            acroForm.setDefaultResources(resources);
        }
        COSName fontName = COSName.getPDFName("LiberationSans");
        PDFont fallbackFont = getReadableFormFont(resources, fontName);
        if (fallbackFont == null) {
            try (InputStream fontStream = new ClassPathResource("/static/fonts/LiberationSans-Regular.ttf").getInputStream()) {
                fallbackFont = PDType0Font.load(document, fontStream, false);
            }
            resources.put(fontName, fallbackFont);
            resources.getCOSObject().getCOSDictionary(COSName.FONT).setNeedToBeUpdated(true);
        }
        acroForm.setDefaultAppearance("/LiberationSans 10 Tf 0 g");
        acroForm.setNeedAppearances(false);
        Map<String, Integer> pageNumbersByField = getPageNumberByAnnotDict(document);
        Map<String, List<PDField>> fieldsByName = new LinkedHashMap<>();
        for (PDField field : acroForm.getFieldTree()) {
            if (!(field instanceof PDSignatureField)) {
                fieldsByName.computeIfAbsent(normalizeFormFieldName(field.getPartialName()), key -> new ArrayList<>())
                        .add(field);
            }
        }
        List<PDField> updatedFields = new ArrayList<>();
        for (Map.Entry<String, String> entry : formDatas.entrySet()) {
            List<PDField> matchingFields = fieldsByName.get(entry.getKey());
            if (matchingFields == null || matchingFields.isEmpty()) {
                Long formId = null;
                if (form != null) {
                    formId = form.getId();
                }
                logger.error("PDF form field '{}' not found: signRequestId={}, formId={}. "
                        + "Signature continues; this field value is not written to the PDF.",
                        entry.getKey(), signRequestId, formId);
                continue;
            }
            for (PDField field : matchingFields) {
                repairFormFonts(field, resources, fallbackFont);
                updateFormFieldValue(field, entry.getValue());
                updatedFields.add(field);
                for (PDAnnotationWidget widget : field.getWidgets()) {
                    PDPage page = resolveWidgetPage(document, field, widget, pageNumbersByField);
                    widget.setOptionalContent(ocg);
                    widget.setPrinted(true);
                    widget.getCOSObject().setNeedToBeUpdated(true);
                    if (page != null) {
                        updatedPages.add(page);
                    }
                }
            }
        }
        acroForm.refreshAppearances(updatedFields);
        for (PDField field : updatedFields) {
            markFormFieldForIncrementalUpdate(field);
            for (PDAnnotationWidget widget : field.getWidgets()) {
                PDAppearanceStream appearanceStream = widget.getNormalAppearanceStream();
                if (appearanceStream != null) {
                    appearanceStream.getCOSObject().setNeedToBeUpdated(true);
                }
                addFormLinkAnnotation(document, field, widget, form, ocg, updatedPages);
            }
        }
        acroForm.getCOSObject().setNeedToBeUpdated(true);
        resources.getCOSObject().setNeedToBeUpdated(true);
        document.getDocumentCatalog().getCOSObject().setNeedToBeUpdated(true);
    }

    private String normalizeFormFieldName(String fieldName) {
        return fieldName == null ? "" : fieldName.split("\\$|#|!")[0];
    }

    public Set<String> getMissingFormFieldNames(byte[] pdfBytes, Collection<String> fieldNames) throws IOException {
        Set<String> missingFields = new LinkedHashSet<>(fieldNames);
        try (PDDocument document = Loader.loadPDF(pdfBytes)) {
            PDAcroForm acroForm = document.getDocumentCatalog().getAcroForm(null);
            if (acroForm != null) {
                for (PDField field : acroForm.getFieldTree()) {
                    if (!(field instanceof PDSignatureField)) {
                        missingFields.remove(normalizeFormFieldName(field.getPartialName()));
                    }
                }
            }
        }
        return missingFields;
    }

    private PDFont getReadableFormFont(PDResources resources, COSName fontName) {
        try {
            PDFont font = resources.getFont(fontName);
            if (font != null && !font.isDamaged()) {
                return font;
            }
            return null;
        } catch (IOException | IllegalArgumentException e) {
            logger.debug("Unable to read form font {}", fontName.getName(), e);
            return null;
        }
    }

    private void repairFormFonts(PDField field, PDResources resources, PDFont fallbackFont) throws IOException {
        if (field instanceof PDVariableText variableText && variableText.getDefaultAppearance() != null) {
            PDFStreamParser parser = new PDFStreamParser(
                    variableText.getDefaultAppearance().getBytes(StandardCharsets.ISO_8859_1));
            try {
                List<Object> tokens = parser.parse();
                for (int i = 2; i < tokens.size(); i++) {
                    if (tokens.get(i) instanceof Operator operator && "Tf".equals(operator.getName())
                            && tokens.get(i - 2) instanceof COSName fontName
                            && getReadableFormFont(resources, fontName) == null) {
                        // Keep the field appearance and append the missing resource in the new revision.
                        PDFont replacementFont = fallbackFont;
                        if (Standard14Fonts.containsName(fontName.getName())
                                && !resources.getCOSObject().getCOSDictionary(COSName.FONT).containsKey(fontName)) {
                            replacementFont = new PDType1Font(Standard14Fonts.getMappedFontName(fontName.getName()));
                        }
                        resources.put(fontName, replacementFont);
                        resources.getCOSObject().getCOSDictionary(COSName.FONT).setNeedToBeUpdated(true);
                        resources.getCOSObject().setNeedToBeUpdated(true);
                    }
                }
            } finally {
                parser.close();
            }
        }
    }

    private void updateFormFieldValue(PDField field, String value) throws IOException {
        String resolvedValue;
        if (value == null) {
            resolvedValue = "";
        } else {
            resolvedValue = value;
        }
        field.setReadOnly(false);
        field.getCOSObject().removeItem(COSName.AA);
        if (field instanceof PDCheckBox checkBox) {
            if ("on".equals(resolvedValue)) {
                checkBox.check();
            } else {
                checkBox.unCheck();
            }
        } else if (field instanceof PDRadioButton radioButton) {
            radioButton.setValue(resolvedValue.isEmpty() ? "Off" : resolvedValue);
        } else {
            field.getCOSObject().removeItem(COSName.AP);
            field.setValue(resolvedValue);
        }
        field.setReadOnly(true);
    }

    private PDPage resolveWidgetPage(PDDocument document, PDField field, PDAnnotationWidget widget,
                                     Map<String, Integer> pageNumbersByField) {
        PDPage page = widget.getPage();
        if (page != null) {
            return page;
        }
        Integer pageNumber = pageNumbersByField.get(field.getPartialName());
        if (pageNumber != null && pageNumber >= 0 && pageNumber < document.getNumberOfPages()) {
            page = document.getPage(pageNumber);
            widget.setPage(page);
        }
        return page;
    }

    private void markFormFieldForIncrementalUpdate(PDField field) {
        PDField currentField = field;
        while (currentField != null) {
            currentField.getCOSObject().setNeedToBeUpdated(true);
            currentField = currentField.getParent();
        }
    }

    private void addFormLinkAnnotation(PDDocument document, PDField field, PDAnnotationWidget widget, Form form,
                                       PDOptionalContentGroup ocg, Set<PDPage> updatedPages) throws IOException {
        if (form == null || !StringUtils.hasText(field.getValueAsString())) {
            return;
        }
        Field configuredField = form.getFields().stream()
                .filter(candidate -> Objects.equals(candidate.getName(), normalizeFormFieldName(field.getPartialName())))
                .findFirst().orElse(null);
        if (configuredField == null || !FieldType.link.equals(configuredField.getType())) {
            return;
        }
        PDPage page = widget.getPage();
        if (page == null) {
            return;
        }
        PDAnnotationLink link = new PDAnnotationLink();
        link.setRectangle(widget.getRectangle());
        link.setPrinted(true);
        link.setOptionalContent(ocg);
        PDActionURI action = new PDActionURI();
        action.setURI(field.getValueAsString());
        link.setAction(action);
        page.getAnnotations().add(link);
        link.getCOSObject().setNeedToBeUpdated(true);
        updatedPages.add(page);
    }

    private void markIncrementalUpdate(PDDocument document, PDOptionalContentProperties ocProperties,
                                       Set<PDPage> updatedPages) {
        document.getDocumentCatalog().getCOSObject().setNeedToBeUpdated(true);
        ocProperties.getCOSObject().setNeedToBeUpdated(true);
        for (PDPage page : updatedPages) {
            COSDictionary dictionary = page.getCOSObject();
            while (dictionary != null) {
                dictionary.setNeedToBeUpdated(true);
                dictionary = dictionary.getCOSDictionary(COSName.PARENT);
            }
        }
    }

    public byte[] appendSimpleSignatureProof(byte[] signedRevision, SimpleSignatureProof proof) {
        try (PDDocument document = Loader.loadPDF(signedRevision)) {
            COSDictionary catalog = document.getDocumentCatalog().getCOSObject();
            COSArray proofs = new COSArray();
            Set<String> proofIds = new HashSet<>();
            copyProofDictionaries(catalog.getDictionaryObject(ESUP_SIGNATURE_PROOFS), proofs, proofIds);
            copyProofDictionaries(catalog.getDictionaryObject(LEGACY_ESUP_SIGNATURE_PROOFS), proofs, proofIds);
            COSDictionary proofDictionary = new COSDictionary();
            proofDictionary.setInt(ESUP_PROOF_VERSION, proof.getProofVersion());
            proofDictionary.setString(ESUP_PROOF_ID, proof.getProofId());
            proofDictionary.setString(ESUP_ISSUER, proof.getIssuer());
            proofDictionary.setString(ESUP_DIGEST_ALGORITHM, proof.getDigestAlgorithm());
            proofDictionary.setString(ESUP_DIGEST_SCOPE, proof.getDigestScope());
            proofDictionary.setLong(ESUP_REVISION_LENGTH, proof.getRevisionLength());
            proofDictionary.setString(ESUP_DOCUMENT_DIGEST, proof.getDocumentDigest());
            // PDF/A limite les entiers PDF à 32 bits ; conserver les millisecondes sans perte en texte.
            proofDictionary.setString(ESUP_CREATED_AT, Long.toString(proof.getCreatedAt().getTime()));
            proofs.add(proofDictionary);
            catalog.setItem(ESUP_SIGNATURE_PROOFS, proofs);
            catalog.removeItem(LEGACY_ESUP_SIGNATURE_PROOFS);
            catalog.setNeedToBeUpdated(true);
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            document.saveIncremental(output);
            return output.toByteArray();
        } catch (IOException e) {
            throw new EsupSignatureRuntimeException("Impossible d'ajouter la preuve de signature simple au PDF", e);
        }
    }

    public List<SimpleSignatureProof> readSimpleSignatureProofs(byte[] pdfBytes) {
        try (PDDocument document = Loader.loadPDF(pdfBytes)) {
            List<SimpleSignatureProof> currentProofs = readSimpleSignatureProofs(document);
            if (!currentProofs.isEmpty()) {
                logger.debug("{} preuve(s) de signature simple trouvée(s) dans le catalogue PDF courant",
                        currentProofs.size());
                return currentProofs;
            }
            logger.debug("Aucune preuve de signature simple dans le catalogue PDF courant ; recherche dans les révisions incrémentales");
        } catch (IOException e) {
            throw new EsupSignatureRuntimeException("Impossible de lire les preuves de signature simple du PDF", e);
        }
        return readSimpleSignatureProofsFromPreviousRevisions(pdfBytes);
    }

    private List<SimpleSignatureProof> readSimpleSignatureProofs(PDDocument document) {
        COSDictionary catalog = document.getDocumentCatalog().getCOSObject();
        List<SimpleSignatureProof> result = new ArrayList<>();
        Set<String> proofIds = new HashSet<>();
        readSimpleSignatureProofs(catalog.getDictionaryObject(ESUP_SIGNATURE_PROOFS), result, proofIds);
        readSimpleSignatureProofs(catalog.getDictionaryObject(LEGACY_ESUP_SIGNATURE_PROOFS), result, proofIds);
        return result;
    }

    private void readSimpleSignatureProofs(COSBase proofBase, List<SimpleSignatureProof> result,
                                           Set<String> proofIds) {
        if (!(proofBase instanceof COSArray proofs)) {
            return;
        }
        for (int index = 0; index < proofs.size(); index++) {
            COSBase item = proofs.getObject(index);
            if (!(item instanceof COSDictionary dictionary)) {
                continue;
            }
            String proofId = dictionary.getString(ESUP_PROOF_ID);
            if (proofId != null && !proofIds.add(proofId)) {
                continue;
            }
            SimpleSignatureProof proof = new SimpleSignatureProof();
            proof.setProofVersion(dictionary.getInt(ESUP_PROOF_VERSION));
            proof.setProofId(proofId);
            proof.setIssuer(dictionary.getString(ESUP_ISSUER));
            proof.setDigestAlgorithm(dictionary.getString(ESUP_DIGEST_ALGORITHM));
            proof.setDigestScope(dictionary.getString(ESUP_DIGEST_SCOPE));
            proof.setRevisionLength(dictionary.getLong(ESUP_REVISION_LENGTH));
            proof.setDocumentDigest(dictionary.getString(ESUP_DOCUMENT_DIGEST));
            String createdAt = dictionary.getString(ESUP_CREATED_AT);
            proof.setCreatedAt(new Date(createdAt != null ? Long.parseLong(createdAt) : dictionary.getLong(ESUP_CREATED_AT)));
            result.add(proof);
        }
    }

    private void copyProofDictionaries(COSBase proofBase, COSArray target, Set<String> proofIds) {
        if (!(proofBase instanceof COSArray proofs)) {
            return;
        }
        for (int index = 0; index < proofs.size(); index++) {
            COSBase item = proofs.getObject(index);
            if (!(item instanceof COSDictionary dictionary)) {
                continue;
            }
            String proofId = dictionary.getString(ESUP_PROOF_ID);
            if (proofId == null || proofIds.add(proofId)) {
                target.add(proofs.get(index));
            }
        }
    }

    private List<SimpleSignatureProof> readSimpleSignatureProofsFromPreviousRevisions(byte[] pdfBytes) {
        int searchBefore = pdfBytes.length;
        int scannedRevisions = 0;
        while (searchBefore > 0 && scannedRevisions < MAX_PREVIOUS_REVISIONS_TO_SCAN) {
            int markerStart = lastIndexOf(pdfBytes, PDF_END_MARKER, searchBefore);
            if (markerStart < 0) {
                logger.debug("Aucun marqueur de fin PDF supplémentaire trouvé avant l'offset {}", searchBefore);
                break;
            }
            int revisionLength = markerStart + PDF_END_MARKER.length;
            while (revisionLength < pdfBytes.length && isPdfWhitespace(pdfBytes[revisionLength])) {
                revisionLength++;
            }
            searchBefore = markerStart;
            scannedRevisions++;
            if (revisionLength >= pdfBytes.length) {
                logger.debug("Révision PDF courante ignorée lors de la recherche historique : longueur {}",
                        revisionLength);
                continue;
            }
            try (PDDocument revision = Loader.loadPDF(Arrays.copyOf(pdfBytes, revisionLength))) {
                List<SimpleSignatureProof> proofs = readSimpleSignatureProofs(revision);
                if (!proofs.isEmpty()) {
                    logger.info("{} preuve(s) de signature simple retrouvée(s) dans la révision PDF historique {} de longueur {}",
                            proofs.size(), scannedRevisions, revisionLength);
                    return proofs;
                }
                logger.debug("Aucune preuve de signature simple dans la révision PDF historique {} de longueur {}",
                        scannedRevisions, revisionLength);
            } catch (IOException e) {
                logger.debug("La révision PDF historique {} de longueur {} ne peut pas être lue : {}",
                        scannedRevisions, revisionLength, e.getMessage());
            }
        }
        logger.debug("Aucune preuve de signature simple trouvée après analyse de {} révision(s) PDF historique(s)",
                scannedRevisions);
        return List.of();
    }

    private int lastIndexOf(byte[] source, byte[] target, int searchBefore) {
        int start = Math.min(searchBefore - target.length, source.length - target.length);
        for (int index = start; index >= 0; index--) {
            boolean matches = true;
            for (int targetIndex = 0; targetIndex < target.length; targetIndex++) {
                if (source[index + targetIndex] != target[targetIndex]) {
                    matches = false;
                    break;
                }
            }
            if (matches) {
                return index;
            }
        }
        return -1;
    }

    private boolean isPdfWhitespace(byte value) {
        return value == 0 || value == 9 || value == 10 || value == 12 || value == 13 || value == 32;
    }

    public boolean containsSimpleSignatureToken(byte[] pdfBytes, String proofId) {
        if (!StringUtils.hasText(proofId)) {
            return false;
        }
        try (PDDocument document = Loader.loadPDF(pdfBytes)) {
            String marker = "\"proof_id\": \"" + proofId + "\"";
            for (PDPage page : document.getPages()) {
                for (PDAnnotation annotation : page.getAnnotations()) {
                    if (annotation.getContents() != null && annotation.getContents().contains(marker)) {
                        return true;
                    }
                }
            }
            return false;
        } catch (IOException e) {
            return false;
        }
    }

    public SimpleSignatureIdentity readSimpleSignatureIdentity(byte[] signedRevision, String proofId) {
        if (!StringUtils.hasText(proofId)) {
            return null;
        }
        try (PDDocument document = Loader.loadPDF(signedRevision)) {
            for (PDPage page : document.getPages()) {
                for (PDAnnotation annotation : page.getAnnotations()) {
                    String contents = annotation.getContents();
                    if (!StringUtils.hasText(contents)) {
                        continue;
                    }
                    try {
                        JsonNode metadata = SIMPLE_SIGNATURE_METADATA_MAPPER.readTree(contents);
                        if (metadata != null && proofId.equals(metadata.path("proof_id").asText())) {
                            SimpleSignatureIdentity identity = new SimpleSignatureIdentity();
                            identity.setSigner(metadata.path("person").asText(null));
                            identity.setEmail(metadata.path("email").asText(null));
                            return identity;
                        }
                    } catch (IOException ignored) {
                        // Les autres annotations PDF ne contiennent pas nécessairement du JSON.
                    }
                }
            }
        } catch (IOException e) {
            logger.warn("Impossible de lire le signataire de la preuve simple {} : {}", proofId, e.getMessage());
        }
        return null;
    }

    private void stampImageToPage(SignRequest signRequest, SignRequestParams signRequestParams, User user, SignType signType, PdfParameters pdfParameters, PDDocument pdDocument, PDPage pdPage, int pageNumber, Date newDate, Boolean otp, Boolean endingWithCert, PDOptionalContentGroup ocg, String proofId, String issuer) throws IOException {
        DateFormat dateFormat = new SimpleDateFormat("dd/MM/yyyy HH:mm:ss", Locale.FRENCH);
        InputStream signImage = null;
        Float fixFactor = globalProperties.getFixFactor();
        float maxRenderedSignWidth = signRequestParams.getSignWidth() * signRequestParams.getSignScale() * fixFactor;
        float maxRenderedSignHeight = signRequestParams.getSignHeight() * signRequestParams.getSignScale() * fixFactor;
        PDFont textFont = null;
        List<String> textLines = Collections.emptyList();
        if (StringUtils.hasText(signRequestParams.getTextPart())) {
            textFont = PDType0Font.load(pdDocument, new ClassPathResource("/static/fonts/LiberationSans-Regular.ttf").getInputStream(), true);
            double textWidth = signRequestParams.getSignWidth() * Double.parseDouble(signRequestParams.getSignScale().toString());
            textLines = TextAnnotationLayout.wrap(signRequestParams.getTextPart(), signRequestParams.getFontSize(), textWidth, textFont);
            maxRenderedSignHeight = (float) TextAnnotationLayout.height(textLines.size(), signRequestParams.getFontSize()) * fixFactor;
        }
        int signImageNumber = signRequestParams.getSignImageNumber();
        boolean vectorAnnotation = signImageNumber < 0;
        if (!vectorAnnotation) {
            boolean isParaph = Objects.equals(signRequestParams.getSignImageNumber(), 999997);
            if (((signType.equals(SignType.visa) || signType.equals(SignType.hiddenVisa) || !signRequestParams.getAddImage()) && !isParaph)
                    && (!StringUtils.hasText(signRequestParams.getTextPart()) || signRequestParams.getAddExtra()) ) {
                signImage = fileService.addTextToImage(fileService.getDefaultImage(user.getName(), user.getFirstname(), user.getEmail(), true), signRequestParams, signType, user, newDate, otp);
            } else if (signRequestParams.getAddExtra()) {
                if(signRequestParams.getSignImageNumber() == null || signRequestParams.getSignImageNumber() >= user.getSignImages().size()) {
                    if(Objects.equals(signRequestParams.getSignImageNumber(), 999997)) {
                        signImage = fileService.addTextToImage(fileService.getDefaultParaphe(user.getName(), user.getFirstname(), user.getEmail(), true), signRequestParams, signType, user, newDate, otp);
                    } else {
                        signImage = fileService.addTextToImage(fileService.getDefaultImage(user.getName(), user.getFirstname(), user.getEmail(), true), signRequestParams, signType, user, newDate, otp);
                    }
                } else {
                    signImage = fileService.addTextToImage(user.getSignImages().get(signRequestParams.getSignImageNumber()).getInputStream(), signRequestParams, signType, user, newDate, otp);
                }
            } else if (!StringUtils.hasText(signRequestParams.getTextPart())) {
                if(user.getSignImages().size() >= signRequestParams.getSignImageNumber() + 1) {
                    signImage = user.getSignImages().get(signRequestParams.getSignImageNumber()).getInputStream();
                } else {
                    if(Objects.equals(signRequestParams.getSignImageNumber(), 999997)) {
                        signImage = fileService.addTextToImage(fileService.getDefaultParaphe(user.getName(), user.getFirstname(), user.getEmail(), true), signRequestParams, signType, user, newDate, otp);
                    } else {
                        signImage = fileService.addTextToImage(fileService.getDefaultImage(user.getName(), user.getFirstname(), user.getEmail(), true), signRequestParams, signType, user, newDate, otp);
                    }
                }
            }
            if (BooleanUtils.isTrue(signRequestParams.getAddWatermark())) {
                ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
                fileService.addImageWatermark(new ClassPathResource("/static/images/watermark.png").getInputStream(), signImage, outputStream, signRequestParams.getExtraOnTop());
                signImage = new ByteArrayInputStream(outputStream.toByteArray());
            }
        }

        BufferedImage bufferedSignImage;
        if (signImage != null) {
            bufferedSignImage = ImageIO.read(signImage);
        } else {
            bufferedSignImage = null;
        }
        float tx = 0;
        float ty = 0;
        PDRectangle pageBox = pdPage.getCropBox();
        Matrix annotationTransform = null;
        if (vectorAnnotation) {
            annotationTransform = getVectorAnnotationTransform(pageBox, pdPage.getRotation());
            if (pdPage.getRotation() == 90 || pdPage.getRotation() == 270) {
                pageBox = new PDRectangle(pageBox.getHeight(), pageBox.getWidth());
            } else {
                pageBox = new PDRectangle(pageBox.getWidth(), pageBox.getHeight());
            }
        }
        if(BooleanUtils.isTrue(signRequestParams.getConstrainToSignatureField()) && StringUtils.hasText(signRequestParams.getPdSignatureFieldName())) {
            PDRectangle signatureFieldRectangle = getSignatureFieldRectangle(pdDocument, signRequestParams.getPdSignatureFieldName());
            if (signatureFieldRectangle != null) {
                maxRenderedSignWidth = signatureFieldRectangle.getWidth();
                maxRenderedSignHeight = signatureFieldRectangle.getHeight();
            }
        }
        float renderedSignWidth = maxRenderedSignWidth;
        float renderedSignHeight = maxRenderedSignHeight;
        if (vectorAnnotation && signImageNumber != -4) {
            renderedSignWidth = Math.min(maxRenderedSignWidth, maxRenderedSignHeight);
            renderedSignHeight = renderedSignWidth;
        } else if (bufferedSignImage != null && maxRenderedSignWidth > 0 && maxRenderedSignHeight > 0
                && bufferedSignImage.getWidth() > 0 && bufferedSignImage.getHeight() > 0) {
            float imageRatio = (float) bufferedSignImage.getWidth() / bufferedSignImage.getHeight();
            renderedSignWidth = maxRenderedSignWidth;
            renderedSignHeight = renderedSignWidth / imageRatio;
            if (renderedSignHeight > maxRenderedSignHeight) {
                renderedSignHeight = maxRenderedSignHeight;
                renderedSignWidth = renderedSignHeight * imageRatio;
            }
        }
        float xAdjusted = signRequestParams.getxPos() * fixFactor;
        if ((pdfParameters.getRotation() == 0 || pdfParameters.getRotation() == 180)
                && !fitsTopLeftBounds(pageBox, xAdjusted, signRequestParams.getyPos() * fixFactor, renderedSignWidth, renderedSignHeight)
                && fitsTopLeftBounds(pageBox, xAdjusted, signRequestParams.getyPos() * fixFactor, maxRenderedSignWidth, maxRenderedSignHeight)) {
            float availableWidth = pageBox.getUpperRightX() - xAdjusted;
            float availableHeight = pageBox.getHeight() - signRequestParams.getyPos() * fixFactor;
            float ratio = Math.min(availableWidth / renderedSignWidth, availableHeight / renderedSignHeight);
            if (Float.isFinite(ratio) && ratio > 0) {
                renderedSignWidth = renderedSignWidth * ratio;
                renderedSignHeight = renderedSignHeight * ratio;
            }
        }
        float yAdjusted;

        if (vectorAnnotation) {
            yAdjusted = pageBox.getHeight() - signRequestParams.getyPos() * fixFactor - renderedSignHeight;
        } else if (pdfParameters.getRotation() == 0) {
            yAdjusted = pageBox.getLowerLeftY() + pageBox.getHeight() - signRequestParams.getyPos() * fixFactor - renderedSignHeight;
            tx = 0;
            ty = 0;
        } else if (pdfParameters.getRotation() == 180) {
            yAdjusted = pageBox.getLowerLeftY() + pageBox.getHeight() - signRequestParams.getyPos() * fixFactor - renderedSignHeight;
            tx = pdfParameters.getWidth();
            ty = pdfParameters.getHeight();
        } else {
            yAdjusted = pageBox.getLowerLeftY() + pageBox.getWidth() - signRequestParams.getyPos() * fixFactor - renderedSignHeight;
            if (pdfParameters.getWidth() > pdfParameters.getHeight()) {
                ty = pdfParameters.getHeight();
            } else {
                tx = pdfParameters.getWidth();
            }
        }
        float[] clampedPosition = clampSignaturePosition(pageBox, xAdjusted, yAdjusted, renderedSignWidth, renderedSignHeight);
        if (clampedPosition[0] != xAdjusted || clampedPosition[1] != yAdjusted) {
            logger.warn(String.format(Locale.ROOT,
                    "signature position adjusted to fit page (page=%d, oldX=%.2f, oldY=%.2f, newX=%.2f, newY=%.2f, width=%.2f, height=%.2f)",
                    pageNumber, xAdjusted, yAdjusted, clampedPosition[0], clampedPosition[1], renderedSignWidth, renderedSignHeight));
            xAdjusted = clampedPosition[0];
            yAdjusted = clampedPosition[1];
        }

        Matrix rotation = null;
        PDPageContentStream contentStream = new PDPageContentStream(pdDocument, pdPage, AppendMode.APPEND, true, true);
        if (vectorAnnotation) {
            contentStream.transform(annotationTransform);
        } else if (pdfParameters.getRotation() != 0 && pdfParameters.getRotation() != 360) {
            rotation = Matrix.getRotateInstance(Math.toRadians(pdfParameters.getRotation()), tx, ty);
            contentStream.transform(rotation);
        }

        contentStream.beginMarkedContent(COSName.OC, ocg);

        if (vectorAnnotation) {
            validateSignatureBounds(pageBox, xAdjusted, yAdjusted, renderedSignWidth, renderedSignHeight, pageNumber);
            drawVectorAnnotation(contentStream, signImageNumber, xAdjusted, yAdjusted, renderedSignWidth, renderedSignHeight, fixFactor, signRequestParams.getStrokeWidth());
        } else if (bufferedSignImage != null) {
            validateSignatureBounds(pageBox, xAdjusted, yAdjusted, renderedSignWidth, renderedSignHeight, pageNumber);
            logger.info("stamp image to " + Math.round(xAdjusted) + ", " + Math.round(yAdjusted) + " on page : " + pageNumber);
            ByteArrayOutputStream signImageByteArrayOutputStream = new ByteArrayOutputStream();
            ImageIO.write(bufferedSignImage, "png", signImageByteArrayOutputStream);
            PDImageXObject pdImage = PDImageXObject.createFromByteArray(pdDocument, signImageByteArrayOutputStream.toByteArray(), "sign.png");
            contentStream.drawImage(pdImage, xAdjusted, yAdjusted, renderedSignWidth, renderedSignHeight);
        } else if (StringUtils.hasText(signRequestParams.getTextPart())) {
            float fontSize = signRequestParams.getFontSize() * fixFactor;
            float lineHeight = fontSize * 1.2f;
            float maxWidth = 0;
            for (String line : textLines) {
                float lineWidth = textFont.getStringWidth(line.replace("\t", "    ")) / 1000 * fontSize;
                maxWidth = Math.max(maxWidth, lineWidth);
            }
            yAdjusted = pageBox.getLowerLeftY() + pageBox.getHeight() - (signRequestParams.getyPos() * fixFactor + fontSize);
            float ascent = Math.max(0, textFont.getFontDescriptor().getAscent() / 1000 * fontSize);
            float descent = Math.abs(textFont.getFontDescriptor().getDescent() / 1000 * fontSize);
            float textHeight = (textLines.size() - 1) * lineHeight + ascent + descent;
            float textBottomY = yAdjusted - fixFactor - (textLines.size() - 1) * lineHeight - descent;
            validateSignatureBounds(pageBox, xAdjusted + fixFactor, textBottomY, maxWidth, textHeight, pageNumber);
            contentStream.beginText();
            contentStream.setFont(textFont, fontSize);
            contentStream.newLineAtOffset(xAdjusted + fixFactor, yAdjusted - fixFactor);
            for (String line : textLines) {
                contentStream.showText(line.replace("\t", "    "));
                contentStream.newLineAtOffset(0, -lineHeight);
            }
            contentStream.endText();
        }

        contentStream.endMarkedContent();
        contentStream.close();
        if (!StringUtils.hasText(signRequestParams.getTextPart()) && signRequestParams.getSignImageNumber() >= 0 && !endingWithCert) {
            addLinkInLayer(signRequest, renderedSignWidth, renderedSignHeight, user, fixFactor, pdDocument, pdPage, newDate, dateFormat, xAdjusted, yAdjusted, rotation, pdfParameters, ocg, proofId, issuer);
        } else {
            float signWidth = renderedSignWidth;
            float signHeight = renderedSignHeight;
            if (StringUtils.hasText(signRequestParams.getTextPart())) {
                signWidth = maxRenderedSignWidth;
                signHeight = maxRenderedSignHeight;
                xAdjusted = signRequestParams.getxPos() * fixFactor;
                yAdjusted = pageBox.getLowerLeftY() + pageBox.getHeight()
                        - signRequestParams.getyPos() * fixFactor - signHeight;
            }
            PDRectangle annotationRectangle;
            if (annotationTransform != null) {
                Point2D.Float start = annotationTransform.transformPoint(xAdjusted, yAdjusted);
                Point2D.Float end = annotationTransform.transformPoint(xAdjusted + signWidth, yAdjusted + signHeight);
                annotationRectangle = new PDRectangle(Math.min(start.x, end.x), Math.min(start.y, end.y),
                        Math.abs(end.x - start.x), Math.abs(end.y - start.y));
            } else {
                annotationRectangle = getMetadataAnnotationPosition(signWidth, signHeight, xAdjusted, yAdjusted, pdfParameters);
            }
            addMetadataAnnotation(signRequest, user, pdDocument, pdPage, newDate, dateFormat, annotationRectangle, ocg, proofId, issuer);
        }
    }

    private Matrix getVectorAnnotationTransform(PDRectangle cropBox, int rotation) {
        switch (rotation) {
            case 90:
                return new Matrix(0, 1, -1, 0, cropBox.getUpperRightX(), cropBox.getLowerLeftY());
            case 180:
                return new Matrix(-1, 0, 0, -1, cropBox.getUpperRightX(), cropBox.getUpperRightY());
            case 270:
                return new Matrix(0, -1, 1, 0, cropBox.getLowerLeftX(), cropBox.getUpperRightY());
            default:
                return Matrix.getTranslateInstance(cropBox.getLowerLeftX(), cropBox.getLowerLeftY());
        }
    }

    private static Map<Integer, Shape> loadVectorAnnotationPaths() {
        try (InputStream input = new ClassPathResource("/static/images/icons/vector-annotations.svg").getInputStream()) {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            NodeList symbols = factory.newDocumentBuilder().parse(input).getElementsByTagName("symbol");
            Map<Integer, Shape> paths = new HashMap<>();
            for (int index = 0; index < symbols.getLength(); index++) {
                Element symbol = (Element) symbols.item(index);
                Element path = (Element) symbol.getElementsByTagName("path").item(0);
                int imageNumber = Integer.parseInt(symbol.getAttribute("data-sign-image-number"));
                paths.put(imageNumber, AWTPathProducer.createShape(new StringReader(path.getAttribute("d")), PathIterator.WIND_NON_ZERO));
            }
            return Map.copyOf(paths);
        } catch (Exception exception) {
            throw new ExceptionInInitializerError(exception);
        }
    }

    private void drawVectorAnnotation(PDPageContentStream contentStream, int signImageNumber,
                                      float x, float y, float width, float height, float fixFactor, Float strokeWidth) throws IOException {
        Shape shape = VECTOR_ANNOTATION_PATHS.get(signImageNumber);
        if (shape == null) throw new IOException("Unknown annotation image number: " + signImageNumber);
        Rectangle2D bounds = shape.getBounds2D();
        double margin = 2 * fixFactor;
        double availableWidth = width - margin * 2;
        double availableHeight = height - margin * 2;
        if (availableWidth <= 0 || availableHeight <= 0) return;
        // Match the SVG limit before expanded Flaticon corners merge.
        double maximumThickness = Math.min(64 * fixFactor,
                37.5 * Math.min(availableWidth / (bounds.getWidth() + 12.5), availableHeight / (bounds.getHeight() + 12.5)));
        if (signImageNumber == -4) maximumThickness = Math.min(64 * fixFactor, Math.min(availableWidth / 2, availableHeight));
        double thickness = 2 * fixFactor;
        if (strokeWidth != null) thickness = strokeWidth * fixFactor;
        thickness = Math.max(Math.min(0.25 * fixFactor, maximumThickness), Math.min(thickness, maximumThickness));
        double scale = Math.min(availableWidth / bounds.getWidth(), availableHeight / bounds.getHeight());
        if (signImageNumber != -4 && strokeWidth != null) {
            scale = Math.min((availableWidth - thickness) / (bounds.getWidth() - 25),
                    (availableHeight - thickness) / (bounds.getHeight() - 25));
            if (scale <= 0) return;
            double stroke = thickness / scale - 25;
            if (Math.abs(stroke) > 0.000001) {
                Area area = new Area(shape);
                Area border = new Area(new BasicStroke((float) Math.abs(stroke), BasicStroke.CAP_ROUND,
                        BasicStroke.JOIN_ROUND).createStrokedShape(shape));
                if (stroke > 0) area.add(border);
                else area.subtract(border);
                shape = area;
            }
        }
        double left = x + (width - bounds.getWidth() * scale) / 2 - bounds.getX() * scale;
        double top = y + (height + bounds.getHeight() * scale) / 2 + bounds.getY() * scale;
        AffineTransform transform = new AffineTransform(scale, 0, 0, -scale, left, top);
        PathIterator iterator = shape.getPathIterator(transform);
        if (signImageNumber == -4) iterator = shape.getPathIterator(null);
        float[] coordinates = new float[6];
        float currentX = 0;
        float currentY = 0;
        float startX = 0;
        float startY = 0;
        contentStream.saveGraphicsState();
        contentStream.setNonStrokingColor(0f);
        while (!iterator.isDone()) {
            int segment = iterator.currentSegment(coordinates);
            if (signImageNumber == -4) {
                int points = 0;
                if (segment == PathIterator.SEG_MOVETO || segment == PathIterator.SEG_LINETO) points = 1;
                if (segment == PathIterator.SEG_QUADTO) points = 2;
                if (segment == PathIterator.SEG_CUBICTO) points = 3;
                for (int index = 0; index < points * 2; index += 2) {
                    coordinates[index] = stretchMinusX(coordinates[index], x + (float) margin,
                            (float) availableWidth, (float) thickness / 26);
                    coordinates[index + 1] = y + height / 2 + (13 - coordinates[index + 1]) * (float) thickness / 26;
                }
            }
            switch (segment) {
                case PathIterator.SEG_MOVETO:
                    contentStream.moveTo(coordinates[0], coordinates[1]);
                    currentX = coordinates[0];
                    currentY = coordinates[1];
                    startX = currentX;
                    startY = currentY;
                    break;
                case PathIterator.SEG_LINETO:
                    contentStream.lineTo(coordinates[0], coordinates[1]);
                    currentX = coordinates[0];
                    currentY = coordinates[1];
                    break;
                case PathIterator.SEG_QUADTO:
                    contentStream.curveTo(currentX + (coordinates[0] - currentX) * 2 / 3,
                            currentY + (coordinates[1] - currentY) * 2 / 3,
                            coordinates[2] + (coordinates[0] - coordinates[2]) * 2 / 3,
                            coordinates[3] + (coordinates[1] - coordinates[3]) * 2 / 3,
                            coordinates[2], coordinates[3]);
                    currentX = coordinates[2];
                    currentY = coordinates[3];
                    break;
                case PathIterator.SEG_CUBICTO:
                    contentStream.curveTo(coordinates[0], coordinates[1], coordinates[2], coordinates[3], coordinates[4], coordinates[5]);
                    currentX = coordinates[4];
                    currentY = coordinates[5];
                    break;
                case PathIterator.SEG_CLOSE:
                    contentStream.closePath();
                    currentX = startX;
                    currentY = startY;
                    break;
                default:
                    throw new IOException("Unknown vector path segment");
            }
            iterator.next();
        }
        contentStream.fill();
        contentStream.restoreGraphicsState();
    }

    private float stretchMinusX(float coordinate, float left, float width, float scale) {
        if (coordinate <= 13) return left + coordinate * scale;
        if (coordinate >= 288) return left + width - (300 - coordinate) * scale;
        return left + 13 * scale + (coordinate - 13) * (width - 25 * scale) / 275;
    }

    private void validateSignatureBounds(PDRectangle pageBox, float x, float y, float width, float height, int pageNumber) {
        float minX = pageBox.getLowerLeftX();
        float minY = pageBox.getLowerLeftY();
        float maxX = pageBox.getUpperRightX();
        float maxY = pageBox.getUpperRightY();
        boolean outOfBounds = width <= 0 || height <= 0 || x < minX || y < minY || x + width > maxX || y + height > maxY;
        if (outOfBounds) {
            throw new EsupSignatureRuntimeException(String.format(Locale.ROOT,
                    "La signature est hors page (page=%d, x=%.2f, y=%.2f, width=%.2f, height=%.2f, pageWidth=%.2f, pageHeight=%.2f)",
                    pageNumber, x, y, width, height, pageBox.getWidth(), pageBox.getHeight()));
        }
    }

    private boolean fitsTopLeftBounds(PDRectangle pageBox, float x, float yFromTop, float width, float height) {
        float y = pageBox.getLowerLeftY() + pageBox.getHeight() - yFromTop - height;
        return fitsBottomLeftBounds(pageBox, x, y, width, height);
    }

    private boolean fitsBottomLeftBounds(PDRectangle pageBox, float x, float y, float width, float height) {
        return width > 0
                && height > 0
                && x >= pageBox.getLowerLeftX()
                && y >= pageBox.getLowerLeftY()
                && x + width <= pageBox.getUpperRightX()
                && y + height <= pageBox.getUpperRightY();
    }

    private float getApplicableSignaturePageMargin(PDRectangle pageBox, float width, float height) {
        if (width <= 0 || height <= 0) {
            return 0f;
        }
        return width + SIGNATURE_PAGE_MARGIN * 2 <= pageBox.getWidth()
                && height + SIGNATURE_PAGE_MARGIN * 2 <= pageBox.getHeight()
                ? SIGNATURE_PAGE_MARGIN
                : 0f;
    }

    private float[] clampSignaturePosition(PDRectangle pageBox, float x, float y, float width, float height) {
        if (width <= 0 || height <= 0 || width > pageBox.getWidth() || height > pageBox.getHeight()) {
            return new float[] {x, y};
        }
        if (fitsBottomLeftBounds(pageBox, x, y, width, height)) {
            return new float[] {x, y};
        }
        float margin = getApplicableSignaturePageMargin(pageBox, width, height);
        float clampedX = Math.max(pageBox.getLowerLeftX() + margin, Math.min(x, pageBox.getUpperRightX() - width - margin));
        float clampedY = Math.max(pageBox.getLowerLeftY() + margin, Math.min(y, pageBox.getUpperRightY() - height - margin));
        return new float[] {clampedX, clampedY};
    }

    private PDRectangle getSignatureFieldRectangle(PDDocument pdDocument, String pdSignatureFieldName) {
        PDAcroForm pdAcroForm = pdDocument.getDocumentCatalog().getAcroForm();
        if(pdAcroForm == null) {
            return null;
        }
        return pdAcroForm.getFields().stream()
                .filter(PDSignatureField.class::isInstance)
                .filter(pdField -> pdSignatureFieldName.equals(pdField.getPartialName()))
                .map(pdField -> ((PDSignatureField) pdField).getWidgets())
                .filter(widgets -> widgets != null && !widgets.isEmpty())
                .map(widgets -> widgets.get(0).getRectangle())
                .filter(Objects::nonNull)
                .findFirst()
                .orElse(null);
    }

    private void addLinkInLayer(SignRequest signRequest, float signWidth, float signHeight, User user, double fixFactor, PDDocument pdDocument, PDPage pdPage, Date newDate, DateFormat dateFormat, float xAdjusted, float yAdjusted, Matrix rotation, PdfParameters pdfParameters, PDOptionalContentGroup ocg, String proofId, String issuer) throws IOException {

        String contentJson = buildSignatureMetadata(signRequest, user, newDate, dateFormat, ocg, proofId, issuer);

        PDAnnotationLink pdAnnotationLink = new PDAnnotationLink();

        float linkX, linkY, linkWidth, linkHeight;
        float pageW = pdfParameters.getWidth();
        float pageH = pdfParameters.getHeight();
        float scaleX = 1;
        float scaleY = 1;
        if(pdfParameters.getRotation() == 90 || pdfParameters.getRotation() == 270){
            scaleX = (pageW / pageH);
            scaleY = (pageH / pageW);
        }
        if(pdfParameters.getRotation() == 270) {
            linkWidth  = signWidth * scaleX;
            linkHeight = signHeight * scaleY;
            linkX = xAdjusted * scaleX;
            linkY = yAdjusted * scaleY;
        } else if(pdfParameters.getRotation() == 90) {
            linkWidth  = signWidth * scaleX;
            linkHeight = signHeight * scaleY;
            linkX = pageW - xAdjusted * scaleX - linkWidth;
            linkY = pageH - yAdjusted * scaleY - linkHeight;
        } else if(pdfParameters.getRotation() == 180) {
            linkWidth = signWidth;
            linkHeight = signHeight;
            linkX = pageW - xAdjusted - linkWidth;
            linkY = pageH - yAdjusted - linkHeight;
        } else {
            linkWidth = signWidth;
            linkHeight = signHeight;
            linkX = xAdjusted;
            linkY = yAdjusted;
        }

        PDRectangle position = new PDRectangle(linkX, linkY, linkWidth, linkHeight);

        pdAnnotationLink.setRectangle(position);
        pdAnnotationLink.setQuadPoints(new float[0]);
        PDBorderStyleDictionary pdBorderStyleDictionary = new PDBorderStyleDictionary();
        pdBorderStyleDictionary.setStyle(PDBorderStyleDictionary.STYLE_INSET);
        pdAnnotationLink.setBorderStyle(pdBorderStyleDictionary);
        Color color = new Color(255, 255, 255);
        float[] components = new float[] {
                color.getRed() / 255f, color.getGreen() / 255f, color.getBlue() / 255f };
        PDColor pdColor = new PDColor(components, PDDeviceRGB.INSTANCE);
        pdAnnotationLink.setColor(pdColor);
        PDActionURI action = new PDActionURI();
        action.setURI(globalProperties.getRootUrl() + "/public/control/" + signRequest.getToken());
        pdAnnotationLink.setAction(action);
        pdAnnotationLink.setPage(pdPage);
        pdAnnotationLink.setPrinted(true);
        pdAnnotationLink.setContents(contentJson);
        pdAnnotationLink.setOptionalContent(ocg);
        pdAnnotationLink.setAnnotationName(ocg.getName());
        pdPage.getAnnotations().add(pdAnnotationLink);

        if(pdDocument.getDocumentCatalog().getDocumentOutline() == null) {
            PDDocumentOutline outline = new PDDocumentOutline();
            pdDocument.getDocumentCatalog().setDocumentOutline(outline);
        }
        PDOutlineItem pdOutlineItem = new PDOutlineItem();
        pdOutlineItem.setDestination(pdAnnotationLink.getDestination());
        pdOutlineItem.setTitle(contentJson);
        pdDocument.getDocumentCatalog().getDocumentOutline().addLast(pdOutlineItem);
    }

    private PDRectangle getMetadataAnnotationPosition(float signWidth, float signHeight, float xAdjusted, float yAdjusted, PdfParameters pdfParameters) {
        float linkX, linkY, linkWidth, linkHeight;
        float pageW = pdfParameters.getWidth();
        float pageH = pdfParameters.getHeight();
        float scaleX = 1;
        float scaleY = 1;
        if(pdfParameters.getRotation() == 90 || pdfParameters.getRotation() == 270){
            scaleX = (pageW / pageH);
            scaleY = (pageH / pageW);
        }
        if(pdfParameters.getRotation() == 270) {
            linkWidth  = signWidth * scaleX;
            linkHeight = signHeight * scaleY;
            linkX = xAdjusted * scaleX;
            linkY = yAdjusted * scaleY;
        } else if(pdfParameters.getRotation() == 90) {
            linkWidth  = signWidth * scaleX;
            linkHeight = signHeight * scaleY;
            linkX = pageW - xAdjusted * scaleX - linkWidth;
            linkY = pageH - yAdjusted * scaleY - linkHeight;
        } else if(pdfParameters.getRotation() == 180) {
            linkWidth = signWidth;
            linkHeight = signHeight;
            linkX = pageW - xAdjusted - linkWidth;
            linkY = pageH - yAdjusted - linkHeight;
        } else {
            linkWidth = signWidth;
            linkHeight = signHeight;
            linkX = xAdjusted;
            linkY = yAdjusted;
        }

        return new PDRectangle(linkX, linkY, linkWidth, linkHeight);
    }

    private void addMetadataAnnotation(SignRequest signRequest, User user, PDDocument pdDocument, PDPage pdPage, Date newDate,
                                       DateFormat dateFormat, PDRectangle position, PDOptionalContentGroup ocg, String proofId,
                                       String issuer) throws IOException {
        String contentJson = buildSignatureMetadata(signRequest, user, newDate, dateFormat, ocg, proofId, issuer);

        PDAnnotationSquare annotation = new PDAnnotationSquare();

        annotation.setRectangle(position);

        // The stamp is already drawn in the page. Keep a blank appearance for PDF/A compliance.
        PDAppearanceStream appearanceStream = new PDAppearanceStream(pdDocument);
        appearanceStream.setBBox(new PDRectangle(position.getWidth(), position.getHeight()));
        appearanceStream.setResources(new PDResources());
        appearanceStream.getCOSObject().createOutputStream().close();
        PDAppearanceDictionary appearance = new PDAppearanceDictionary();
        appearance.setNormalAppearance(appearanceStream);
        annotation.setAppearance(appearance);

        // Border = none
        PDBorderStyleDictionary border = new PDBorderStyleDictionary();
        border.setWidth(0);
        annotation.setBorderStyle(border);

        // Métadonnées
        annotation.setContents(contentJson);
        annotation.setAnnotationName(ocg.getName());

        // Lien avec le calque
        annotation.setOptionalContent(ocg);

        // Important pour pdf.js (affichage)
        annotation.setPrinted(true);
        annotation.setNoView(false);

        pdPage.getAnnotations().add(annotation);
    }

    private String buildSignatureMetadata(SignRequest signRequest, User user, Date date, DateFormat dateFormat,
                                          PDOptionalContentGroup ocg, String proofId, String issuer) {
        StringBuilder contentJson = new StringBuilder("{\n")
                .append("  \"type\": \"Signature calligraphique\",\n")
                .append("  \"person\": \"").append(escapeJson(user.getFirstname() + " " + user.getName())).append("\",\n")
                .append("  \"email\": \"").append(escapeJson(user.getEmail())).append("\",\n")
                .append("  \"date\": \"").append(escapeJson(dateFormat.format(date))).append("\",\n")
                .append("  \"depuis\": \"").append(escapeJson(logService.getIp())).append("\",\n")
                .append("  \"control\": \"").append(escapeJson(globalProperties.getRootUrl() + "/public/control/" + signRequest.getToken())).append("\",\n")
                .append("  \"layer_id\": \"").append(escapeJson(ocg.getName())).append("\"");
        if (StringUtils.hasText(proofId)) {
            contentJson.append(",\n  \"proof_id\": \"").append(escapeJson(proofId)).append("\"");
        }
        if (StringUtils.hasText(issuer)) {
            contentJson.append(",\n  \"issuer\": \"").append(escapeJson(issuer)).append("\"");
        }
        return contentJson.append("\n}").toString();
    }

    private String escapeJson(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\r", "\\r")
                .replace("\n", "\\n");
    }

    public byte[] flattenOcg(byte[] pdfWithOcg) throws IOException {
        PDDocument doc = Loader.loadPDF(pdfWithOcg);

        PDOptionalContentProperties ocProperties = doc.getDocumentCatalog().getOCProperties();
        if (ocProperties != null) {
            COSArray groups = (COSArray) ocProperties.getCOSObject().getDictionaryObject(COSName.OCGS);
            if (groups != null) {
                for (int i = 0; i < groups.size(); i++) {
                    COSBase item = groups.get(i);
                    if (item instanceof COSDictionary groupDict) {
                        groupDict.setItem(COSName.STATE, COSName.ON);
                    }
                }
            }
        }

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        doc.save(out);
        doc.close();

        return out.toByteArray();
    }

    /**
     * Crée un QR code à partir d'une chaîne de caractères donnée.
     *
     * @param data Les données à encoder dans le QR code
     * @return Un flux de données contenant le QR code généré
     * @throws WriterException Lorsque la génération du QR code échoue
     * @throws IOException En cas d'erreur d'entrée/sortie
     */
    public ByteArrayOutputStream createQR(String data) throws WriterException, IOException {
        BitMatrix matrix = new MultiFormatWriter().encode(
                new String(data.getBytes(StandardCharsets.UTF_8), StandardCharsets.UTF_8),
                BarcodeFormat.DATA_MATRIX, 500, 500);
        ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
        MatrixToImageWriter.writeToStream(matrix, "png", outputStream);
        return outputStream;
    }

    /** Creates a visual printing copy without interactive objects or signature revisions. */
    public byte[] flattenForPrinting(byte[] pdfBytes) throws IOException {
        ResourceBundle messages = ResourceBundle.getBundle("i18n.messages", LocaleContextHolder.getLocale(),
                ResourceBundle.Control.getNoFallbackControl(ResourceBundle.Control.FORMAT_DEFAULT));
        try (PDDocument source = Loader.loadPDF(pdfBytes);
             PDDocument copy = new PDDocument();
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            PDFRenderer renderer = new PDFRenderer(source);
            for (int index = 0; index < source.getNumberOfPages(); index++) {
                BufferedImage image = renderer.renderImageWithDPI(index, 200, ImageType.RGB);
                float width = source.getPage(index).getCropBox().getWidth();
                float height = source.getPage(index).getCropBox().getHeight();
                int rotation = Math.floorMod(source.getPage(index).getRotation(), 360);
                if (rotation == 90 || rotation == 270) {
                    float previousWidth = width;
                    width = height;
                    height = previousWidth;
                }
                // A separate footer keeps the copy marking clear of the document content.
                PDPage page = new PDPage(new PDRectangle(width, height + 20));
                copy.addPage(page);
                PDImageXObject pageImage = LosslessFactory.createFromImage(copy, image);
                try (PDPageContentStream content = new PDPageContentStream(copy, page)) {
                    content.drawImage(pageImage, 0, 20, width, height);
                    content.beginText();
                    content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 8);
                    content.newLineAtOffset(8, 7);
                    content.showText(messages.getString("printCopy.marking"));
                    content.endText();
                }
                image.flush();
            }
            copy.getDocumentInformation().setTitle(messages.getString("signButtons.printCopy"));
            copy.save(output);
            return output.toByteArray();
        }
    }

    /**
     * Ajoute un QR code à un fichier PDF donné.
     *
     * @param signRequest La requête de signature associée
     * @param inputStream Le flux du fichier PDF d'entrée
     * @return Le fichier PDF modifié contenant le QR code en tant que flux
     * @throws IOException Si une erreur d'entrée/sortie survient
     * @throws WriterException Si la génération du QR code échoue
     */
    public InputStream addQrCode(SignRequest signRequest, InputStream inputStream) throws IOException, WriterException {
        PDDocument pdDocument = Loader.loadPDF(inputStream.readAllBytes());
        for(int i = 0; i < pdDocument.getNumberOfPages(); i++) {
            PDPage pdPage = pdDocument.getPage(i);
            PDFTextStripper pdfTextStripper = new PDFTextStripper();
            String signatureInfos = "Liens de contrôle : " + pdfTextStripper.getLineSeparator() +
                    globalProperties.getRootUrl() + "/public/control/" + signRequest.getToken();
            PDAnnotationLink pdAnnotationLink = new PDAnnotationLink();
            PDRectangle position = new PDRectangle(pdPage.getMediaBox().getWidth() - 80, 30, 30, 30);
            pdAnnotationLink.setRectangle(position);
            PDBorderStyleDictionary pdBorderStyleDictionary = new PDBorderStyleDictionary();
            pdBorderStyleDictionary.setStyle(PDBorderStyleDictionary.STYLE_INSET);
            pdAnnotationLink.setBorderStyle(pdBorderStyleDictionary);
            Color color = new Color(255, 255, 255);
            float[] components = new float[]{
                    color.getRed() / 255f, color.getGreen() / 255f, color.getBlue() / 255f};
            PDColor pdColor = new PDColor(components, PDDeviceRGB.INSTANCE);
            pdAnnotationLink.setColor(pdColor);
            PDActionURI action = new PDActionURI();
            String url = globalProperties.getRootUrl() + "/public/control/" + signRequest.getToken();
            action.setURI(url);
            pdAnnotationLink.setAction(action);
            pdAnnotationLink.setPage(pdPage);
            pdAnnotationLink.setQuadPoints(new float[0]);
            pdAnnotationLink.setContents(signatureInfos);
            pdPage.getAnnotations().add(pdAnnotationLink);

            if (pdDocument.getDocumentCatalog().getDocumentOutline() == null) {
                PDDocumentOutline outline = new PDDocumentOutline();
                pdDocument.getDocumentCatalog().setDocumentOutline(outline);
            }
            PDOutlineItem pdOutlineItem = new PDOutlineItem();
            pdOutlineItem.setDestination(pdAnnotationLink.getDestination());
            pdOutlineItem.setTitle(signatureInfos);
            pdDocument.getDocumentCatalog().getDocumentOutline().addLast(pdOutlineItem);
            ByteArrayOutputStream outputStream = createQR(url);
            PDImageXObject pdImage = PDImageXObject.createFromByteArray(pdDocument, outputStream.toByteArray(), "QRCode check");
            PDPageContentStream contentStream = new PDPageContentStream(pdDocument, pdPage, AppendMode.APPEND, true, true);
            contentStream.drawImage(pdImage, pdPage.getMediaBox().getWidth() - 50, 30, 30, 30);
            contentStream.close();
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        pdDocument.save(out);
        ByteArrayInputStream in = new ByteArrayInputStream(out.toByteArray());
        pdDocument.close();
        return in;
    }

    /**
     * Lit les métadonnées d'un fichier PDF.
     *
     * @param inputStream Le flux de données du fichier PDF
     * @return Une map contenant les clés et les valeurs des métadonnées
     */
    public Map<String, String> readMetadatas(InputStream inputStream) {
        Map<String, String> metadatas = new HashMap<>();
        try {
            PDDocument pdDocument = Loader.loadPDF(inputStream.readAllBytes());
            PDDocumentInformation info = pdDocument.getDocumentInformation();
            if(checkMetadataKeys(info.getMetadataKeys())) {
                for (String metaName : info.getMetadataKeys()) {
                    metadatas.put(metaName, info.getPropertyStringValue(metaName).toString());
                }
            } else {
                try {
                    PDMetadata metadata = new PDMetadata(pdDocument);
                    DomXmpParser domXmpParser = new DomXmpParser();
                    XMPMetadata xmpMetadata = domXmpParser.parse(metadata.exportXMPMetadata());
                    if(checkMetadataKeys(xmpMetadata.getDublinCoreSchema().getAllAttributes())) {
                        setMetadatasAttributes(metadatas, xmpMetadata);
                    }
                } catch (Exception e) {
                    logger.warn("error on search metadatas : " + e.getMessage());
                }
            }
        } catch (IOException e) {
            logger.error("error on write metadatas", e);
        }
        return metadatas;
    }

    private void setMetadatasAttributes(Map<String, String> metadatas, XMPMetadata xmpMetadata) {
        for(Attribute attribute : xmpMetadata.getDublinCoreSchema().getAllAttributes()) {
            metadatas.put(attribute.getName(), attribute.getValue());
        }
    }

    /**
     * Vérifie la cohérence des clés des métadonnées présentes dans le fichier PDF.
     *
     * @param keys Les clés à valider
     * @return `true` si les clés respectent la validation, `false` sinon
     */
    public boolean checkMetadataKeys(Set<String> keys) {
        for(String key : keys) {
            if(key.startsWith("sign_")) {
                return true;
            }
        }
        return false;
    }

    /**
     * Vérifie la cohérence des attributs des métadonnées avec les standards définis.
     *
     * @param attributes La liste des attributs à valider
     * @return `true` si tout est valide, `false` sinon
     */
    public boolean checkMetadataKeys(List<Attribute> attributes) {
        for(Attribute attribute : attributes) {
            if(attribute.getName().startsWith("sign_")) {
                return true;
            }
        }
        return false;
    }

    /**
     * Écrit des métadonnées personnalisées dans un fichier PDF.
     *
     * @param inputStream Le flux PDF d'entrée en tant que tableau de bytes
     * @param fileName Le nom du fichier sur lequel les métadonnées sont basées
     * @param signRequest La requête de signature associée
     * @param additionnalLogs Les logs additionnels à insérer
     * @return Le fichier PDF modifié avec les métadonnées ajoutées
     */
    public byte[] writeMetadatas(byte[] inputStream, String fileName, SignRequest signRequest, List<Log> additionnalLogs) {

        try {
            PDDocument pdDocument = Loader.loadPDF(inputStream);
            pdDocument.setAllSecurityToBeRemoved(true);
            pdDocument.setVersion(1.7f);
            COSDictionary trailer = pdDocument.getDocument().getTrailer();
            COSDictionary rootDictionary = trailer.getCOSDictionary(COSName.ROOT);
            rootDictionary.setItem(COSName.TYPE, COSName.CATALOG);
            rootDictionary.setItem(COSName.VERSION, COSName.getPDFName("1.7"));

            String producer = "esup-signature v." + globalProperties.getVersion();

            PDDocumentInformation info = pdDocument.getDocumentInformation();
            if(!StringUtils.hasText(info.getTitle())) {
                info.setTitle(signRequest.getTitle() + globalProperties.getSignedSuffix());
            }
            if(!StringUtils.hasText(info.getSubject())) {
                info.setSubject(fileName);
            }
            if(!StringUtils.hasText(info.getCreator())) {
                info.setCreator(signRequest.getCreateBy().getEppn());
            }
            if(!StringUtils.hasText(info.getProducer())) {
                info.setProducer(producer);
            }
            if (info.getCreationDate() == null) {
                info.setCreationDate(Calendar.getInstance());
            }
            if (info.getModificationDate() == null) {
                info.setModificationDate(Calendar.getInstance());
            }
            info.setTitle(sanitizeXmlText(info.getTitle()));
            info.setSubject(sanitizeXmlText(info.getSubject()));
            info.setCreator(sanitizeXmlText(info.getCreator()));
            info.setProducer(sanitizeXmlText(info.getProducer()));
            info.setKeywords(sanitizeXmlText(info.getKeywords()));

            PDDocumentCatalog cat = pdDocument.getDocumentCatalog();

            XMPMetadata xmpMetadata = XMPMetadata.createXMPMetadata();

            AdobePDFSchema pdfSchema = xmpMetadata.createAndAddAdobePDFSchema();
            pdfSchema.setProducer(info.getProducer());

            DublinCoreSchema dublinCoreSchema = xmpMetadata.createAndAddDublinCoreSchema();
            dublinCoreSchema.setTitle(info.getTitle());
            dublinCoreSchema.setDescription(info.getSubject());
            dublinCoreSchema.addCreator(info.getCreator());

            XMPBasicSchema xmpBasicSchema = xmpMetadata.createAndAddXMPBasicSchema();
            xmpBasicSchema.setCreatorTool(info.getProducer());
            xmpBasicSchema.setCreateDate(info.getCreationDate());
            xmpBasicSchema.setModifyDate(info.getModificationDate());
            xmpBasicSchema.addIdentifier(signRequest.getToken());
            xmpBasicSchema.addIdentifier(globalProperties.getRootUrl() + "/public/control/" + signRequest.getToken());

            PDFAIdentificationSchema pdfaIdentificationSchema = xmpMetadata.createAndAddPDFAIdentificationSchema();
            pdfaIdentificationSchema.setConformance("B");
            pdfaIdentificationSchema.setPart(pdfConfig.getPdfProperties().getPdfALevel());

            PDFTextStripper pdfTextStripper = new PDFTextStripper();
            DateFormat dateFormat = new SimpleDateFormat("dd/MM/yyyy HH:mm:ss", Locale.FRENCH);

            List<Log> logs = new ArrayList<>();
            logs.addAll(additionnalLogs);
            logs.addAll(logService.getSignLogs(signRequest.getId()));
            int i = 0;
            for(Log log : logs) {
                i++;
                String signatureInfos =
                        pdfTextStripper.getLineSeparator() + log.getAction() + pdfTextStripper.getLineSeparator();
                if(log.getUser() != null) {
                    signatureInfos +=
                            "De : " + log.getUser().getFirstname() + " " + log.getUser().getName() + pdfTextStripper.getLineSeparator();
                }
                signatureInfos +=
                        "Le : " + dateFormat.format(log.getLogDate()) + pdfTextStripper.getLineSeparator() +
                                "Depuis : " + log.getIp() + pdfTextStripper.getLineSeparator() +
                                "Liens de contrôle : " + pdfTextStripper.getLineSeparator() +
                                globalProperties.getRootUrl() + "/public/control/" + signRequest.getToken();
                signatureInfos = sanitizeXmlText(signatureInfos);
                info.setKeywords(info.getKeywords() + ", " + signatureInfos);
                info.setCustomMetadataValue("Signature_1" + i, signatureInfos);
                pdfaIdentificationSchema.setTextPropertyValue("Signature_" + i, signatureInfos);
                xmpBasicSchema.setTextPropertyValue("Signature_" + i, signatureInfos);
                dublinCoreSchema.setTextPropertyValue("Signature_" + i, signatureInfos);
                pdfSchema.setTextPropertyValue("Signature_" + i, signatureInfos);

            }

            if(info.getKeywords() != null) {
                pdfSchema.setKeywords(info.getKeywords());
            }

            XmpSerializer serializer = new XmpSerializer();
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            serializer.serialize(xmpMetadata, baos, true);

            PDMetadata metadata = new PDMetadata(pdDocument);
            metadata.importXMPMetadata(baos.toByteArray());
            cat.setMetadata(metadata);
            ByteArrayOutputStream out = new ByteArrayOutputStream();

            for(PDPage pdPage : pdDocument.getPages()) {
                for(PDAnnotation pdAnnotation : pdPage.getAnnotations()) {
                    pdAnnotation.setPrinted(true);
                }
            }
            pdDocument.setDocumentInformation(info);
            pdDocument.save(out);
            pdDocument.close();
            return out.toByteArray();
        } catch (IOException | BadFieldValueException | TransformerException e) {
            logger.error("error on write metadatas", e);
        }
        return inputStream;
    }

    static String sanitizeXmlText(String value) {
        if(value == null) {
            return null;
        }
        StringBuilder sanitizedValue = null;
        for(int i = 0; i < value.length();) {
            int codePoint = value.codePointAt(i);
            int charCount = Character.charCount(codePoint);
            if(isValidXmlChar(codePoint)) {
                if(sanitizedValue != null) {
                    sanitizedValue.appendCodePoint(codePoint);
                }
            } else if(sanitizedValue == null) {
                sanitizedValue = new StringBuilder(value.length());
                sanitizedValue.append(value, 0, i);
            }
            i += charCount;
        }
        return sanitizedValue == null ? value : sanitizedValue.toString();
    }

    private static boolean isValidXmlChar(int codePoint) {
        return codePoint == 0x9 ||
                codePoint == 0xA ||
                codePoint == 0xD ||
                codePoint >= 0x20 && codePoint <= 0xD7FF ||
                codePoint >= 0xE000 && codePoint <= 0xFFFD ||
                codePoint >= 0x10000 && codePoint <= 0x10FFFF;
    }

    /**
     * Convertit un fichier PDF standard en version PDF/A conforme aux normes d'archivage.
     *
     * @param originalBytes Les données du fichier PDF original
     * @return Les données du fichier PDF converti au format PDF/A
     * @throws EsupSignatureRuntimeException Si la conversion échoue
     */
    public byte[] convertToPDFA(byte[] originalBytes) throws EsupSignatureRuntimeException {
        if (!isPdfAComplient(originalBytes) && pdfConfig.getPdfProperties().isConvertToPdfA()) {
            String params = pdfConfig.getPdfProperties().getGsCommandParams();
            String cmd = pdfConfig.getPdfProperties().getPathToGS() + " -dAutoRotatePages=/None -sstdout=%stderr -dNOPAUSE -dSAFER -dBATCH -sFONTPATH=" + pdfConfig.getPdfProperties().getPathToFonts() + " " + params + " -dPDFA=" + pdfConfig.getPdfProperties().getPdfALevel() + " -sOutputFile=-";
            logger.info("GhostScript PDF/A conversion : " + cmd);
            ProcessBuilder processBuilder = new ProcessBuilder();
            if(SystemUtils.IS_OS_WINDOWS) {
                processBuilder.command("cmd", "/C", cmd
                        + " --permit-file-read=\"%ESUP_GS_ICC_PROFILE%\" \"%ESUP_GS_PDFA_DEF%\" - 2>NUL");
            } else {
                processBuilder.command("bash", "-c", cmd
                        + " --permit-file-read=\"$ESUP_GS_ICC_PROFILE\" \"$ESUP_GS_PDFA_DEF\" - 2>/dev/null");
            }
            processBuilder.environment().put("ESUP_GS_ICC_PROFILE", pdfConfig.getIccProfilePath().toString());
            processBuilder.environment().put("ESUP_GS_PDFA_DEF", pdfConfig.getPdfADefPath().toString());
            ByteArrayOutputStream convertedOutputStream = new ByteArrayOutputStream();
            byte[] result;
            Process process = null;
            try {
                process = processBuilder.start();
                IOUtils.copy(new ByteArrayInputStream(originalBytes), process.getOutputStream());
                process.getOutputStream().flush();
                process.getOutputStream().close();
                process.getInputStream().transferTo(convertedOutputStream);
                result = convertedOutputStream.toByteArray();
                int exitVal = process.waitFor();
                if (exitVal == 0 && result.length > 4 && new String(result, 0, 4, StandardCharsets.US_ASCII).equals("%PDF")) {
                    logger.info("Convert success");
                } else {
                    logger.warn("PDF/A conversion failure : document will be signed without conversion");
                    logger.warn("Convert command fail : " + cmd);
                    return originalBytes;
                }
            } catch (IOException | InterruptedException e) {
                logger.error("GhostScript error", e);
                return originalBytes;
            } finally {
                if(process != null) {
                    process.destroy();
                }
            }
            if(isPdfEmpty(result)) {
                return originalBytes;
            }
            return result;
        } else {
            return originalBytes;
        }
    }

    public String getGhostscriptVersion() {
        String gsPath = pdfConfig.getPdfProperties().getPathToGS(); // chemin vers gs
        if (!StringUtils.hasText(gsPath)) {
            return null;
        }
        ProcessBuilder processBuilder = new ProcessBuilder();
        if (SystemUtils.IS_OS_WINDOWS) {
            processBuilder.command("cmd", "/C", gsPath + " -version");
        } else {
            processBuilder.command("bash", "-c", gsPath + " -version");
        }

        try {
            Process process = processBuilder.start();
            String version = new String(process.getInputStream().readAllBytes()).trim();
            int exitVal = process.waitFor();
            if (exitVal != 0) {
                logger.warn("GhostScript command failed");
                return null;
            }
            return version;
        } catch (IOException | InterruptedException e) {
            logger.error("GhostScript error", e);
            return null;
        }
    }

    /**
     * Normalise un fichier PDF pour réduire les problèmes de compatibilité.
     *
     * @param originalBytes Les données du fichier PDF
     * @return Le fichier PDF normalisé
     * @throws IOException En cas de problème lié au traitement du fichier
     * @throws EsupSignatureRuntimeException Si la normalisation échoue
     */
    public byte[] normalizePDF(byte[] originalBytes, boolean rotate, boolean force) throws IOException, EsupSignatureRuntimeException {
        if (Boolean.TRUE.equals(globalProperties.getDisableNormalizePdf())) {
            return originalBytes;
        }
        boolean containsJpxDecodeImage;
        try (PDDocument pdDocument = Loader.loadPDF(originalBytes)) {
            boolean hasWidgets = false;
            for (PDPage page : pdDocument.getPages()) {
                if (page.getAnnotations().stream().anyMatch(a -> a instanceof PDAnnotationWidget)) {
                    hasWidgets = true;
                    break;
                }
            }
            if(hasWidgets && !force) {
                return originalBytes;
            }
            containsJpxDecodeImage = containsJpxDecodeImage(pdDocument);
        }
        Reports reports = validationService.validatePdf(new ByteArrayInputStream(originalBytes));
        if (shouldNormalizePdf(originalBytes, reports)) {
            String params = "";
            if(!rotate) {
                params += " -dAutoRotatePages=/None";
            }
            String cmd;
            if (containsJpxDecodeImage) {
                cmd = pdfConfig.getPdfProperties().getPathToGS() + " -dPDFSTOPONERROR -sstdout=%stderr -dBATCH -dNOPAUSE -dSAFER -sDEVICE=pdfwrite" + params + " -dPassThroughJPXImages=false -dAutoFilterColorImages=false -dAutoFilterGrayImages=false -dColorImageFilter=/FlateEncode -dGrayImageFilter=/FlateEncode -dDownsampleColorImages=false -dDownsampleGrayImages=false -dDownsampleMonoImages=false -sOutputFile=- - 2>/dev/null";
            } else {
                cmd = pdfConfig.getPdfProperties().getPathToGS() + " -dPDFSTOPONERROR -sstdout=%stderr -dBATCH -dNOPAUSE -dPassThroughJPEGImages=true -dSAFER -sDEVICE=pdfwrite" + params + " -d -sOutputFile=- - 2>/dev/null";
            }
            logger.info("GhostScript normalize : " + cmd);
            ProcessBuilder processBuilder = new ProcessBuilder();
            if (SystemUtils.IS_OS_WINDOWS) {
                processBuilder.command("cmd", "/C", cmd);
            } else {
                processBuilder.command("bash", "-c", cmd);
            }
            byte[] result;
            Process process = null;
            try {
                process = processBuilder.start();
                process.getOutputStream().write(originalBytes);
                process.getOutputStream().flush();
                process.getOutputStream().close();
                result = process.getInputStream().readAllBytes();
                int exitVal = process.waitFor();
                if (exitVal != 0) {
                    logger.warn("Normalize failure : document will be signed without conversion");
                    logger.warn("Convert command fail : " + cmd);
                    return originalBytes;
                }
            } catch (IOException | InterruptedException e) {
                logger.error("GhostScript error", e);
                return originalBytes;
            } finally {
                if (process != null) process.destroy();
            }

            if (isPdfEmpty(result)) {
                return originalBytes;
            }
            return result;
        } else {
            return originalBytes;
        }
    }

    private boolean shouldNormalizePdf(byte[] originalBytes, Reports reports) throws IOException {
        if (reports != null && reports.getSimpleReport() != null) {
            return reports.getSimpleReport().getSignatureIdList().isEmpty();
        }
        if (hasPdfSignature(originalBytes)) {
            logger.warn("PDF validation failed before normalization; keep original PDF because a signature is present");
            return false;
        }
        logger.warn("PDF validation failed before normalization; trying GhostScript normalization anyway");
        return true;
    }

    private boolean hasPdfSignature(byte[] pdfBytes) throws IOException {
        try (PDDocument pdDocument = Loader.loadPDF(pdfBytes)) {
            if (!pdDocument.getSignatureDictionaries().isEmpty()) {
                return true;
            }
            PDAcroForm pdAcroForm = pdDocument.getDocumentCatalog().getAcroForm();
            if (pdAcroForm == null) {
                return false;
            }
            for (PDField pdField : pdAcroForm.getFieldTree()) {
                if (pdField instanceof PDSignatureField pdSignatureField) {
                    PDSignature pdSignature = pdSignatureField.getSignature();
                    if (pdSignature != null) {
                        return true;
                    }
                }
            }
            return false;
        }
    }

    private boolean containsJpxDecodeImage(PDDocument pdDocument) throws IOException {
        Set<COSBase> visitedXObjects = Collections.newSetFromMap(new IdentityHashMap<>());
        for (PDPage page : pdDocument.getPages()) {
            if (containsJpxDecodeImage(page.getResources(), visitedXObjects)) {
                return true;
            }
        }
        return false;
    }

    private boolean containsJpxDecodeImage(PDResources resources, Set<COSBase> visitedXObjects) throws IOException {
        if (resources == null) {
            return false;
        }
        for (COSName xObjectName : resources.getXObjectNames()) {
            PDXObject xObject = resources.getXObject(xObjectName);
            if (xObject == null || !visitedXObjects.add(xObject.getCOSObject())) {
                continue;
            }
            if (xObject instanceof PDImageXObject && hasJpxDecodeFilter(xObject.getCOSObject())) {
                return true;
            }
            if (xObject instanceof PDFormXObject formXObject && containsJpxDecodeImage(formXObject.getResources(), visitedXObjects)) {
                return true;
            }
        }
        return false;
    }

    private boolean hasJpxDecodeFilter(COSDictionary xObjectDictionary) {
        COSBase filter = xObjectDictionary.getDictionaryObject(COSName.FILTER);
        if (COSName.JPX_DECODE.equals(filter)) {
            return true;
        }
        if (filter instanceof COSArray filters) {
            for (COSBase filterItem : filters) {
                if (COSName.JPX_DECODE.equals(filterItem)) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean isPdfEmpty(byte[] pdfBytes) {
        try (PDDocument doc = Loader.loadPDF(pdfBytes)) {
            if (doc.getNumberOfPages() == 0) {
                return true;
            }

            // Vérifier le texte extractible
            PDFTextStripper stripper = new PDFTextStripper();
            String text = stripper.getText(doc).trim();

            if (!text.isEmpty()) {
                return false;
            }

            for (PDPage page : doc.getPages()) {
                PDResources resources = page.getResources();
                if (resources != null) {
                    Iterable<COSName> xObjectNames = resources.getXObjectNames();
                    for (COSName name : xObjectNames) {
                        PDXObject xObject = resources.getXObject(name);
                        if (xObject instanceof PDImageXObject) {
                            return false;
                        }
                    }
                }
            }

            return true;

        } catch (IOException e) {
            logger.warn("Impossible d'analyser le PDF", e);
            return true;
        }
    }

    /**
     * Vérifie si un fichier PDF est conforme au format PDF/A.
     *
     * @param pdfFile Le fichier PDF à analyser
     * @return `true` si le fichier est conforme, sinon `false`
     * @throws EsupSignatureRuntimeException Si une erreur se produit pendant la vérification
     */
    public boolean isPdfAComplient(byte[] pdfFile) throws EsupSignatureRuntimeException {
        List<String> result = checkPDFA(pdfFile, false);
        if (!result.isEmpty() && "success".equals(result.get(0))) {
            return true;
        }
        return false;
    }

    /**
     * Valide la conformité d'un fichier PDF au format PDF/A tout en optionnellement retournant
     * les détails des erreurs éventuelles.
     *
     * @param pdfFile Le fichier PDF à analyser
     * @param fillResults Indique si les résultats des erreurs doivent être retournés
     * @return Une liste de messages décrivant les éventuelles non-conformités
     * @throws EsupSignatureRuntimeException En cas d'échec de la validation
     */
    public List<String> checkPDFA(byte[] pdfFile, boolean fillResults) throws EsupSignatureRuntimeException {
        List<String> result = new ArrayList<>();
        VeraGreenfieldFoundryProvider.initialise();
        PDFAFlavour flavour = PDFAFlavour.fromString(pdfConfig.getPdfProperties().getPdfALevel() + "b");
        try (PDFAParser parser = Foundries.defaultInstance().createParser(new ByteArrayInputStream(pdfFile),
                flavour);
             PDFAValidator validator = Foundries.defaultInstance().createValidator(parser.getFlavour(), false)) {
            ValidationResult validationResult = validator.validate(parser);
            ResourceBundle messages = ResourceBundle.getBundle("i18n.messages", LocaleContextHolder.getLocale(),
                    ResourceBundle.Control.getNoFallbackControl(ResourceBundle.Control.FORMAT_DEFAULT));
            if (validationResult.isCompliant()) {
                result.add("success");
                result.add(MessageFormat.format(messages.getString("validation.pdfa.compliant"), validationResult.getPDFAFlavour().getId()));
            } else {
                result.add("secondary");
                int failedRuleCount = validationResult.getFailedChecks().size();
                String messageKey = failedRuleCount == 1 ? "validation.pdfa.nonCompliant.single" : "validation.pdfa.nonCompliant";
                result.add(MessageFormat.format(messages.getString(messageKey), validationResult.getPDFAFlavour().getId(), failedRuleCount));
                if (fillResults) {
                    Set<String> details = new LinkedHashSet<>();
                    for (TestAssertion test : validationResult.getTestAssertions()) {
                        details.add(test.getRuleId().getClause() + " : " + test.getMessage());
                    }
                    result.addAll(details);
                }
            }
        } catch (Exception e) {
            result.clear();
            logger.warn("check error " + e.getMessage());
            logger.debug("check error", e);
        }
        return result;
    }

    /**
     * Remplit dynamiquement les champs d'un formulaire PDF à partir de données fournies.
     *
     * @param pdfFile Le flux du fichier PDF original
     * @param datas Les données à insérer dans le formulaire
     * @param isLastStep Indique si c'est la dernière étape de remplissage
     * @param form Indique si le fichier doit être traité comme un formulaire
     * @return Le fichier PDF modifié en tant que tableau de bytes
     */
    public byte[] fill(InputStream pdfFile, Map<String, String> datas, boolean isLastStep, Form form) {
        ByteArrayOutputStream interimOut = new ByteArrayOutputStream();
        try {
            PDDocument pdDocument = Loader.loadPDF(pdfFile.readAllBytes());
            PDAcroForm pdAcroForm = pdDocument.getDocumentCatalog().getAcroForm();
            if(pdAcroForm != null) {
                Map<String, Integer> pageNrByAnnotDict = getPageNumberByAnnotDict(pdDocument);
                PDType0Font pdFont = PDType0Font.load(pdDocument, new ClassPathResource("/static/fonts/LiberationSans-Regular.ttf").getInputStream(), false);
                PDResources resources = pdAcroForm.getDefaultResources();
                resources.put(COSName.getPDFName("LiberationSans"), pdFont);
                pdAcroForm.setDefaultResources(resources);
                pdAcroForm.setDefaultAppearance("/LiberationSans 10 Tf 0 g");
                List<PDField> fields = pdAcroForm.getFields();
                for(PDField pdField : fields) {
                    if(pdField instanceof PDSignatureField) {
                        for(PDAnnotationWidget pdAnnotationWidget : pdField.getWidgets()) {
//                            pdAnnotationWidget.setPage(pdDocument.getPage(0));
                        }
                        continue;
                    }
                    if(pageNrByAnnotDict.containsKey(pdField.getPartialName())) {
                        for (PDAnnotationWidget pdAnnotationWidget : pdField.getWidgets()) {
//                            pdAnnotationWidget.getCOSObject().setString(COSName.DA, "/LiberationSans 10 Tf 0 g");
                            pdAnnotationWidget.setPage(pdDocument.getPage(pageNrByAnnotDict.get(pdField.getPartialName())));
                        }
                    }
                    String filedName = pdField.getPartialName().split("\\$|#|!")[0];
                    if(datas.containsKey(filedName)) {
                        if (pdField instanceof PDCheckBox) {
                            if (datas.get(filedName) != null && datas.get(filedName).equals("on")) {
                                ((PDCheckBox) pdField).check();
                            } else {
                                ((PDCheckBox) pdField).unCheck();
                            }
                        } else if (pdField instanceof PDRadioButton pdRadioButton) {
                            try {
                                String value = datas.get(filedName);
                                if(value.isEmpty()) {
                                    value = "Off";
                                }
                                pdRadioButton.setValue(value);
                            } catch (NullPointerException | IllegalArgumentException e) {
                                logger.debug("radio value error", e);
                            }
                        } else if (pdField instanceof PDListBox pdListBox) {
                            String value = datas.get(filedName);
                            pdListBox.setValue(value);
                            if(isLastStep) {
                                PDTextField pdTextField = new PDTextField(pdAcroForm);
                                pdTextField.setPartialName(pdListBox.getPartialName());
                                PDAnnotationWidget pdAnnotationWidget = new PDAnnotationWidget();
                                PDAnnotationWidget oldWidget = pdListBox.getWidgets().get(0);
                                pdAnnotationWidget.setAppearance(oldWidget.getAppearance());
                                pdAnnotationWidget.setPage(oldWidget.getPage());
                                pdAnnotationWidget.setAppearanceCharacteristics(oldWidget.getAppearanceCharacteristics());
                                pdAnnotationWidget.setRectangle(oldWidget.getRectangle());
                                pdAnnotationWidget.setPrinted(true);
                                pdTextField.setWidgets(Collections.singletonList(pdAnnotationWidget));
                                pdTextField.getCOSObject().setNeedToBeUpdated(true);
                                pdTextField.getCOSObject().removeItem(COSName.AA);
                                pdTextField.getCOSObject().removeItem(COSName.AP);
                                pdTextField.getCOSObject().setString(COSName.DA, "/LiberationSans 10 Tf 0 g");
                                pdTextField.setValue(value);
                                pdAcroForm.getFields().add(pdTextField);
                                pdAcroForm.getFields().remove(pdListBox);
                                int countPage = 1;
                                for (PDPage pdPage : pdDocument.getPages()) {
                                    pdPage.getAnnotations().removeAll(pdListBox.getWidgets());
                                    if(pageNrByAnnotDict.containsKey(pdField.getPartialName()) && countPage == pageNrByAnnotDict.get(pdField.getPartialName())) {
                                        pdPage.getAnnotations().add(pdAnnotationWidget);
                                    }
                                    countPage++;
                                }
                            }
                        } else {
                            String value = datas.get(filedName);
                            pdField.getCOSObject().setNeedToBeUpdated(true);
                            pdField.getCOSObject().removeItem(COSName.AA);
                            pdField.getCOSObject().removeItem(COSName.AP);
                            pdField.getCOSObject().setString(COSName.DA, "/LiberationSans 10 Tf 0 g");
                            try {
                                pdField.setValue(value);
                            } catch (Exception e) {
                                logger.warn("error on set value " + filedName + ", cause : " +e.getMessage());
                            }
                            if(isLastStep && form != null && StringUtils.hasText(value)) {
                                Field formField = form.getFields().stream().filter(f -> f.getName().equals(filedName)).findFirst().orElse(null);
                                if(formField != null && formField.getType().equals(FieldType.link)) {
                                    for (PDAnnotationWidget pdAnnotationWidget : pdField.getWidgets()) {
                                        PDAnnotationLink pdAnnotationLink = new PDAnnotationLink();
                                        pdAnnotationLink.setRectangle(pdAnnotationWidget.getRectangle());
                                        PDActionURI actionURI = new PDActionURI();
                                        actionURI.setURI(value);
                                        pdAnnotationLink.setAction(actionURI);
                                        pdAnnotationLink.setPrinted(true);
                                        int pageNum = pageNrByAnnotDict.getOrDefault(pdField.getPartialName(), 0);
                                        pdDocument.getPage(pageNum).getAnnotations().add(pdAnnotationLink);
                                    }
                                }
                            }
                        }
                    }
                    if (!pdField.isReadOnly() && form != null) {
                        pdField.setReadOnly(true);
                    }
                }
            }
            pdDocument.setAllSecurityToBeRemoved(true);
            pdDocument.save(interimOut);
            pdDocument.close();

            ByteArrayInputStream interimInput = new ByteArrayInputStream(interimOut.toByteArray());
            PDDocument pdDocument2 = Loader.loadPDF(interimInput.readAllBytes());
            PDAcroForm pdAcroForm2 = pdDocument2.getDocumentCatalog().getAcroForm();
            if (isLastStep && pdAcroForm2 != null) {
                pdDocument.getDocumentCatalog().getCOSObject().setNeedToBeUpdated(true);
                pdAcroForm2.flatten();
            }
            ByteArrayOutputStream finalOut = new ByteArrayOutputStream();
            pdDocument2.setAllSecurityToBeRemoved(true);
            pdDocument2.save(finalOut);
            pdDocument2.close();
            return finalOut.toByteArray();
        } catch (IOException e) {
            logger.error("file read error", e);
        }
        return null;
    }

    public List<Field> getAcroFormFields(byte[] pdfBytes) throws IOException {
        List<Field> fields = new ArrayList<>();
        try (PDDocument document = Loader.loadPDF(pdfBytes)) {
            PDFieldTree pdfFields = getFields(document);
            if (pdfFields == null) {
                return fields;
            }
            for (PDField pdfField : pdfFields) {
                if (pdfField instanceof PDSignatureField || pdfField instanceof PDNonTerminalField) {
                    continue;
                }
                Field field = new Field();
                field.setName(pdfField.getFullyQualifiedName());
                field.setRequired(pdfField.isRequired());
                field.setReadOnly(pdfField.isReadOnly());
                field.setEditable(!pdfField.isReadOnly());
                field.setType(pdfField instanceof PDCheckBox ? FieldType.checkbox
                        : pdfField instanceof PDRadioButton ? FieldType.radio
                        : pdfField instanceof PDChoice ? FieldType.select : FieldType.text);
                field.setDefaultValue(pdfField instanceof PDCheckBox checkBox
                        ? (checkBox.isChecked() ? "on" : "off") : pdfField.getValueAsString());
                fields.add(field);
            }
        }
        return fields;
    }

    /**
     * Récupère la liste des champs d'un document PDF.
     *
     * @param pdDocument Une instance de document PDDocument
     * @return Un arbre de structure des champs PDF
     * @throws EsupSignatureRuntimeException Si un problème survient lors de l'extraction
     */
    public PDFieldTree getFields(PDDocument pdDocument) throws EsupSignatureRuntimeException {
        PDAcroForm pdAcroForm = pdDocument.getDocumentCatalog().getAcroForm();
        if(pdAcroForm != null) {
            return new PDFieldTree(pdAcroForm);
        }
        return null;
    }

    /**
     * Supprime un champ de signature d'un fichier PDF.
     *
     * @param pdfFile Le fichier PDF en tant que flux d'entrée
     * @param workflow Le workflow associé
     * @return Un flux modifié du fichier PDF sans le champ de signature
     */
    public InputStream removeSignField(InputStream pdfFile, Workflow workflow, boolean keepSignFields) {
        try {
            PDDocument pdDocument = Loader.loadPDF(pdfFile.readAllBytes());
            PDAcroForm pdAcroForm = pdDocument.getDocumentCatalog().getAcroForm();
            if(pdAcroForm != null) {
                PDFont pdFont = PDType0Font.load(pdDocument, new ClassPathResource("/static/fonts/LiberationSans-Regular.ttf").getInputStream(), true);
                PDResources resources = pdAcroForm.getDefaultResources();
                resources.put(COSName.getPDFName("LiberationSans"), pdFont);
                pdAcroForm.setDefaultResources(resources);
                List<PDField> fields = pdAcroForm.getFields();
                for(PDField pdField : fields) {
                    if(workflow != null && pdField.getClass().getPackageName().contains("org.apache.pdfbox.pdmodel.interactive.form") && StringUtils.hasText(workflow.getSignRequestParamsDetectionPattern())) {
                        String className = "org.apache.pdfbox.pdmodel.interactive.form.PD" + extractTextInBrackets(workflow.getSignRequestParamsDetectionPattern());
                        try {
                            Class<?> pdFieldClass = Class.forName(className);
                            if (pdFieldClass.isInstance(pdField)) {
                                Method getPartialNameMethod = pdFieldClass.getMethod("getPartialName");
                                String signFieldName = (String) getPartialNameMethod.invoke(pdField);
                                Pattern pattern = Pattern.compile(workflow.getSignRequestParamsDetectionPattern().split("]")[1], Pattern.CASE_INSENSITIVE);
                                if (pattern.matcher(signFieldName).find()) {
                                    removeField(pdField, pdDocument, pdAcroForm);
                                }
                            }
                        } catch (ClassNotFoundException e) {
                            logger.debug("error on remove sign field", e);
                        }
                    }
                    if(!keepSignFields && pdField instanceof PDSignatureField) {
                        removeField(pdField, pdDocument, pdAcroForm);
                    }
                }
            }
            if(workflow != null && StringUtils.hasText(workflow.getSignRequestParamsDetectionPattern()) && workflow.getSignRequestParamsDetectionPattern().contains("AnnotationLink")) {
                try {
                    PDDocumentCatalog docCatalog = pdDocument.getDocumentCatalog();
                    PDPageTree pdPages = docCatalog.getPages();
                    for (PDPage pdPage : pdPages) {
                        List<PDAnnotation> annotationsToRemove = new ArrayList<>();
                        List<PDAnnotation> pdAnnotations = pdPage.getAnnotations();
                        for (PDAnnotation pdAnnotation : pdAnnotations) {
                            if (pdAnnotation instanceof PDAnnotationLink pdAnnotationLink && pdAnnotationLink.getAction() != null) {
                                String signFieldName = ((PDActionURI) pdAnnotationLink.getAction()).getURI();
                                Pattern pattern = Pattern.compile(workflow.getSignRequestParamsDetectionPattern().split("]")[1], Pattern.CASE_INSENSITIVE);
                                if(pattern.matcher(signFieldName).find()) {
                                    annotationsToRemove.add(pdAnnotation);
                                    PDRectangle linkPosition = pdAnnotationLink.getRectangle();
                                    Rectangle2D.Float rect = new Rectangle2D.Float(
                                            linkPosition.getLowerLeftX(),
                                            linkPosition.getLowerLeftY(),
                                            linkPosition.getWidth(),
                                            linkPosition.getHeight()
                                    );
                                    try (PDPageContentStream contentStream = new PDPageContentStream(pdDocument, pdPage, AppendMode.APPEND, true, true)) {
                                        contentStream.setNonStrokingColor(1f, 1f, 1f);
                                        contentStream.addRect(rect.x-1, rect.y-1, rect.width+1, rect.height+1);
                                        contentStream.fill();
                                    }
                                }
                            }
                        }
                        pdAnnotations.removeAll(annotationsToRemove);
                    }
                } catch (IOException e) {
                    logger.warn("error on remove sign field fake link", e);
                }
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            pdDocument.setAllSecurityToBeRemoved(true);
            pdDocument.save(out);
            pdDocument.close();
            return new ByteArrayInputStream(out.toByteArray());
        } catch (Exception e) {
            logger.error("file read error", e);
        }
        return null;
    }

    private static void removeField(PDField pdField, PDDocument pdDocument, PDAcroForm pdAcroForm) throws IOException {
        List<PDAnnotationWidget> widgets = pdField.getWidgets();
        for (PDAnnotationWidget widget : widgets) {
            for(PDPage page : pdDocument.getPages()) {
                List<PDAnnotation> annotations = page.getAnnotations();
                boolean removed = false;
                for (PDAnnotation annotation : annotations) {
                    if (annotation.getCOSObject().equals(widget.getCOSObject())) {
                        removed = annotations.remove(annotation);
                        break;
                    }
                }
                if (!removed)
                    logger.warn("Inconsistent annotation definition: Page annotations do not include the target widget." + pdField.getPartialName());
            }
        }
        pdAcroForm.getFields().remove(pdField);
    }

    private String extractTextInBrackets(String input) {
        Pattern pattern = Pattern.compile("\\[(.*?)\\]");
        Matcher matcher = pattern.matcher(input);
        if (matcher.find()) {
            return matcher.group(1);
        }
        return null;
    }

    /**
     * Extrait les paramètres PDF d'une page donnée.
     *
     * @param pdfFile Le fichier PDF en tant que flux d'entrée
     * @param pageNumber Le numéro de la page à analyser
     * @return Les paramètres PDF (dimensions, typographie, etc.) de la page spécifiée
     */
    public PdfParameters getPdfParameters(InputStream pdfFile, int pageNumber) {
        PDDocument pdDocument = null;
        try {
            pdDocument = Loader.loadPDF(pdfFile.readAllBytes());
            return getPdfParameters(pdDocument, pageNumber);
        } catch (Exception e) {
            logger.error("error on get pdf parameters", e);
        } finally {
            if (pdDocument != null) {
                try {
                    pdDocument.close();
                } catch (IOException e) {
                    logger.error("unable to close document", e);
                }
            }
        }
        return null;
    }

    /**
     * Extrait les paramètres PDF d'une page donnée dans un document PDF déjà chargé.
     *
     * @param pdDocument Une instance de PDDocument
     * @param pageNumber Le numéro de la page à analyser
     * @return Les paramètres PDF (dimensions, typographie, etc.) de la page spécifiée
     */
    public PdfParameters getPdfParameters(PDDocument pdDocument, int pageNumber) {
        PDPage pdPage = pdDocument.getPage(pageNumber - 1);
        PDRectangle pageBox = pdPage.getCropBox();
        return new PdfParameters((int) pageBox.getWidth(), (int) pageBox.getHeight(), pdPage.getRotation(), pdDocument.getNumberOfPages());
    }

    /**
     * Convertit une page PDF en une image de type BufferedImage.
     *
     * @param pdfFile Le fichier PDF en tant que flux d'entrée
     * @param page Le numéro de la page à convertir
     * @return Une image BufferedImage représentant la page PDF
     */
    public BufferedImage pageAsBufferedImage(InputStream pdfFile, int page) {
        BufferedImage bufferedImage = null;
        PDDocument pdDocument = null;
        try {
            pdDocument = Loader.loadPDF(pdfFile.readAllBytes());
            PDFRenderer pdfRenderer = new PDFRenderer(pdDocument);
            bufferedImage = pdfRenderer.renderImageWithDPI(page, pdfConfig.getPdfProperties().getPdfToImageDpi(), ImageType.RGB);
        } catch (IOException e) {
            logger.error("error on convert page to image", e);
        } finally {
            if (pdDocument != null) {
                try {
                    pdDocument.close();
                } catch (IOException e) {
                    logger.error("unable to close document", e);
                }
            }
        }
        return bufferedImage;
    }

    private InputStream bufferedImageToInputStream(BufferedImage image) throws IOException {
        return fileService.bufferedImageToInputStream(image, "png");
    }

    /**
     * Récupère une page PDF comme un flux d'entrée.
     *
     * @param pdfFile Le fichier PDF en tant que flux d'entrée
     * @param page Le numéro de la page à extraire
     * @return Un flux InputStream contenant uniquement la page spécifiée
     * @throws Exception Si une erreur survient lors de l'extraction
     */
    public InputStream pageAsInputStream(InputStream pdfFile, int page) throws Exception {
        BufferedImage bufferedImage = pageAsBufferedImage(pdfFile, page);
        InputStream inputStream = bufferedImageToInputStream(bufferedImage);
        bufferedImage.flush();
        return inputStream;
    }

    /**
     * Convertit une image JPEG en un fichier PDF.
     *
     * @param inputStream L'image JPEG en tant que flux d'entrée
     * @param name Le nom du fichier PDF généré
     * @return Le fichier PDF généré en tant que flux InputStream
     * @throws IOException Si une erreur survient lors de la conversion
     */
    public InputStream jpegToPdf(InputStream inputStream, String name) throws IOException {
        PDDocument pdDocument = new PDDocument();
        byte[] imageBytes = inputStream.readAllBytes();
        BufferedImage bimg = ImageIO.read(new ByteArrayInputStream(imageBytes));
        float width = bimg.getWidth();
        float height = bimg.getHeight();
        PDPage page = new PDPage(new PDRectangle(width, height));
        pdDocument.addPage(page);
        PDImageXObject pdImage = PDImageXObject.createFromByteArray(pdDocument, imageBytes, name);
        PDPageContentStream contentStream = new PDPageContentStream(pdDocument, page);
        contentStream.drawImage(pdImage, 0, 0);
        contentStream.close();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        pdDocument.save(out);
        pdDocument.close();
        return new ByteArrayInputStream(out.toByteArray());
    }

    private int determineSafe(PDDocument document, PDAnnotationWidget widget) throws IOException {
        COSDictionary widgetObject = widget.getCOSObject();
        PDPageTree pages = document.getDocumentCatalog().getPages();
        for (int i = 0; i < pages.getCount(); i++) {
            for (PDAnnotation annotation : pages.get(i).getAnnotations()) {
                COSDictionary annotationObject = annotation.getCOSObject();
                if (annotationObject.equals(widgetObject)) {
                    return i;
                }
            }
        }
        return -1;
    }

    private int determineFast(PDDocument document, PDAnnotationWidget widget)
    {
        PDPage page = widget.getPage();
        return page != null ? document.getPages().indexOf(page) : -1;
    }

    /**
     * Récupère un dictionnaire des numéros de page par nom d'annotation dans un document PDF.
     *
     * @param pdDocument L'objet PDDocument représentant le fichier PDF
     * @return Une map contenant les noms d'annotations associés aux numéros de page
     * @throws IOException Si une erreur d'accès survient lors de la lecture du document
     */
    public Map<String, Integer> getPageNumberByAnnotDict(PDDocument pdDocument) throws IOException {
        PDAcroForm pdAcroForm = pdDocument.getDocumentCatalog().getAcroForm();
        Map<String, Integer> pageNrByAnnotDict = new HashMap<>();
        if(pdAcroForm != null) {
            for (PDField field : pdAcroForm.getFieldTree()) {
                for (PDAnnotationWidget widget : field.getWidgets()) {
                    int pageNb = determineFast(pdDocument, widget);
                    if (pageNb == -1) {
                        pageNb = determineSafe(pdDocument, widget);
                    }
                    if (pageNb > -1) {
                        pageNrByAnnotDict.put(field.getPartialName(), pageNb);
                    }
                }
            }
        }
        return pageNrByAnnotDict;
    }

    /**
     * Vérifie si un fichier PDF contient un formulaire de type AcroForm.
     *
     * @param byteArrayInputStream Le flux d'entrée du fichier PDF à analyser
     * @return `true` si le fichier contient un AcroForm, sinon `false`
     * @throws IOException Si une erreur de lecture survient
     */
    public boolean isAcroForm(ByteArrayInputStream byteArrayInputStream) throws IOException {
        try (PDDocument pdDocument = Loader.loadPDF(byteArrayInputStream.readAllBytes())) {
            PDAcroForm pdAcroForm = pdDocument.getDocumentCatalog().getAcroForm();
            return pdAcroForm != null && !pdAcroForm.getFields().isEmpty();
        }
    }

    /**
     * Détecte le chiffrement, y compris lorsque le mot de passe d'ouverture est inconnu.
     *
     * @param pdfBytes Le contenu du PDF
     * @return true si le PDF est chiffré
     * @throws IOException Si le PDF est illisible
     */
    public boolean isPdfProtected(byte[] pdfBytes) throws IOException {
        try (PDDocument document = Loader.loadPDF(pdfBytes)) {
            return document.isEncrypted();
        } catch (org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException e) {
            return true;
        }
    }

    /**
     * Supprime le chiffrement et les restrictions d'un PDF avec son mot de passe d'ouverture.
     * Un mot de passe vide suffit pour les PDF protégés uniquement contre la modification.
     * La réécriture du document invalide les éventuelles signatures certificat existantes.
     */
    public byte[] removePdfProtection(byte[] pdfBytes, String password) throws IOException {
        try (PDDocument document = Loader.loadPDF(pdfBytes, password)) {
            if (!document.isEncrypted()) {
                return pdfBytes;
            }
            if (!document.getSignatureDictionaries().isEmpty()) {
                logger.warn("Removing PDF protection invalidates existing certificate signatures");
            }
            document.setAllSecurityToBeRemoved(true);
            try (ByteArrayOutputStream output = new ByteArrayOutputStream()) {
                document.save(output);
                return output.toByteArray();
            }
        }
    }

    /**
     * Supprime automatiquement les restrictions des PDF ouvrables sans mot de passe.
     * Le fichier d'origine reste intact ; seul le résultat est transmis à l'import.
     */
    public MultipartFile removePdfProtectionIfNeeded(MultipartFile multipartFile) {
        return removePdfProtectionIfNeeded(multipartFile, "");
    }

    public MultipartFile removePdfProtectionIfNeeded(MultipartFile multipartFile, String password) {
        if (!Objects.equals(multipartFile.getContentType(), "application/pdf")) {
            return multipartFile;
        }
        ResourceBundle messages = ResourceBundle.getBundle("i18n.messages", LocaleContextHolder.getLocale(),
                ResourceBundle.Control.getNoFallbackControl(ResourceBundle.Control.FORMAT_DEFAULT));
        try {
            byte[] pdfBytes = multipartFile.getBytes();
            if (!isPdfProtected(pdfBytes)) {
                return multipartFile;
            }
            logger.info("Attempting to remove protection from uploaded PDF {}", multipartFile.getOriginalFilename());
            byte[] unlockedBytes;
            try {
                unlockedBytes = removePdfProtection(pdfBytes, "");
            } catch (org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException e) {
                if (password == null || password.isEmpty()) {
                    throw e;
                }
                unlockedBytes = removePdfProtection(pdfBytes, password);
            }
            logger.info("Removed protection from uploaded PDF {}", multipartFile.getOriginalFilename());
            return new DssMultipartFile(multipartFile.getName(), multipartFile.getOriginalFilename(),
                    multipartFile.getContentType(), unlockedBytes);
        } catch (org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException e) {
            String key = password == null || password.isEmpty()
                    ? "filepond.password.required" : "filepond.password.incorrect";
            throw new EsupSignatureRuntimeException(messages.getString(key), e);
        } catch (IOException e) {
            throw new EsupSignatureRuntimeException(messages.getString("filepond.error.removeProtection"), e);
        }
    }

    /**
     * Vérifie les permissions et les restrictions d'un fichier PDF fourni.
     *
     * @param multipartFile Le fichier PDF en tant que MultipartFile
     * @throws EsupSignatureRuntimeException Si les permissions du fichier ne sont pas correctes
     */
    public void checkPdfPermitions(MultipartFile multipartFile) throws EsupSignatureRuntimeException {
        if(!Objects.equals(multipartFile.getContentType(), "application/pdf")) {
            return;
        }
        byte[] pdfBytes;
        try {
            pdfBytes = multipartFile.getBytes();
        } catch (IOException e) {
            logger.error("unable to read uploaded PDF file {}", multipartFile.getOriginalFilename(), e);
            throw new EsupSignatureRuntimeException("Impossible de lire le fichier PDF téléversé", e);
        }
        try {
            PdfPermissionsChecker pdfPermissionsChecker = new PdfPermissionsChecker();
            PdfBoxDocumentReader pdfBoxDocumentReader = new PdfBoxDocumentReader(new InMemoryDocument(pdfBytes));
            SignatureFieldParameters signatureFieldParameters = new SignatureFieldParameters();
            pdfPermissionsChecker.checkSignatureRestrictionDictionaries(pdfBoxDocumentReader, signatureFieldParameters);
            pdfPermissionsChecker.checkDocumentPermissions(pdfBoxDocumentReader, signatureFieldParameters);
        } catch (InvalidPasswordException e) {
            ResourceBundle messages = ResourceBundle.getBundle("i18n.messages", LocaleContextHolder.getLocale(),
                    ResourceBundle.Control.getNoFallbackControl(ResourceBundle.Control.FORMAT_DEFAULT));
            throw new EsupSignatureRuntimeException(messages.getString("filepond.error.passwordProtectedPdf"));
        } catch (IOException e) {
            logger.warn("invalid PDF file {}: {}", multipartFile.getOriginalFilename(), e.getMessage());
            throw new EsupSignatureRuntimeException("Le fichier PDF est invalide, corrompu ou incomplet. Merci de vérifier le document puis de le téléverser à nouveau.", e);
        } catch (ProtectedDocumentException e) {
            logger.warn(multipartFile.getOriginalFilename() + " : " + e.getMessage());
            throw new EsupSignatureRuntimeException("La création de nouvelles signatures n'est pas autorisée dans le document actuel. Raison : Le dictionnaire des autorisations PDF n'autorise pas la modification ou la création de champs de formulaire interactifs, y compris les champs de signature, lorsque le document est ouvert avec un accès utilisateur.");
        }
    }

    /**
     * Obtient un champ de signature pour un fichier PDF à signer.
     *
     * @param documentToSign Le fichier PDF à signer
     * @param signRequestParams Les paramètres de la requête de signature
     * @return Un champ PDSignatureField correspondant
     */
    public PDSignatureField getSignatureField(MultipartFile documentToSign, SignRequestParams signRequestParams) {
        try (PDDocument pdDocument = Loader.loadPDF(documentToSign.getBytes())) {
            PDAcroForm pdAcroForm = pdDocument.getDocumentCatalog().getAcroForm();
            if (pdAcroForm != null) {
                for (PDField pdField : pdAcroForm.getFields()) {
                    if (pdField instanceof PDSignatureField) {
                        if (pdField.getPartialName().equals(signRequestParams.getPdSignatureFieldName())) {
                            return (PDSignatureField) pdField;
                        }
                    }
                }
            }
        } catch (IOException e) {
            logger.error("error on get signature field", e);
        }
        return null;
    }

    public boolean hasCertificateSignature(byte[] pdfBytes) throws IOException {
        try (PDDocument document = Loader.loadPDF(pdfBytes)) {
            return !document.getSignatureDictionaries().isEmpty();
        }
    }

    public Set<String> getApplicationLayerNames(byte[] pdfBytes) throws IOException {
        try (PDDocument document = Loader.loadPDF(pdfBytes)) {
            return document.getDocumentCatalog().getOCProperties() == null ? Set.of()
                    : new LinkedHashSet<>(getApplicationLayerNamesInOrder(document));
        }
    }

    /** Restore an existing revision, without rewriting signed bytes or merely hiding layers. */
    public byte[] getRevisionBeforeLayers(byte[] pdfBytes, Set<String> retainedLayers, Set<String> discardedLayers) throws IOException {
        int searchBefore = pdfBytes.length;
        while (searchBefore > 0) {
            int markerStart = lastIndexOf(pdfBytes, PDF_END_MARKER, searchBefore);
            if (markerStart < 0) {
                break;
            }
            searchBefore = markerStart;
            String trailer = new String(pdfBytes, Math.max(0, markerStart - 64), Math.min(64, markerStart), StandardCharsets.US_ASCII);
            if (!Pattern.compile("startxref\\s+\\d+\\s*$").matcher(trailer).find()) {
                continue;
            }
            int revisionLength = markerStart + PDF_END_MARKER.length;
            while (revisionLength < pdfBytes.length && isPdfWhitespace(pdfBytes[revisionLength])) {
                revisionLength++;
            }
            byte[] revisionBytes = Arrays.copyOf(pdfBytes, revisionLength);
            try (PDDocument document = Loader.loadPDF(revisionBytes)) {
                Set<String> layers;
                if (document.getDocumentCatalog().getOCProperties() == null) {
                    layers = Set.of();
                } else {
                    layers = new HashSet<>(getApplicationLayerNamesInOrder(document));
                }
                if (document.getSignatureDictionaries().isEmpty() && layers.containsAll(retainedLayers)
                        && Collections.disjoint(layers, discardedLayers) && hasIntactProofRevisions(document, revisionBytes)) {
                    return revisionBytes;
                }
            } catch (IOException e) {
                // A marker may occur inside a stream; only readable PDF revisions are candidates.
                logger.debug("Skipping invalid PDF revision at offset {}", revisionLength);
            }
        }
        return null;
    }

    private boolean hasIntactProofRevisions(PDDocument document, byte[] bytes) throws IOException {
        for (SimpleSignatureProof proof : readSimpleSignatureProofs(document)) {
            Long length = proof.getRevisionLength();
            if (length == null || length <= 0 || length > bytes.length || !"SHA3-256".equalsIgnoreCase(proof.getDigestAlgorithm())
                    || !"SIGNED_REVISION".equals(proof.getDigestScope())) {
                return false;
            }
            String digest = DigestUtils.sha3_256Hex(new ByteArrayInputStream(bytes, 0, length.intValue()));
            if (!digest.equalsIgnoreCase(proof.getDocumentDigest())) {
                return false;
            }
        }
        return true;
    }

    public boolean isLayerForStep(String layerName, Long stepId) {
        return layerName.equals("layer_" + stepId)
                || layerName.startsWith("layer_" + stepId + "_recipients_")
                || layerName.startsWith("sign_" + stepId + "_");
    }

    public byte[] removeOptionalContentAfterSteps(byte[] pdfWithOcg, Set<Long> stepIds) throws IOException {
        Set<String> visibleLayers = getApplicationLayerNames(pdfWithOcg).stream()
                .filter(layer -> stepIds.stream().anyMatch(stepId -> isLayerForStep(layer, stepId)))
                .collect(Collectors.toSet());
        return filterOptionalContent(pdfWithOcg, visibleLayers);
    }

    private byte[] filterOptionalContent(byte[] pdfWithOcg, Set<String> visibleLayers) throws IOException {
        try (PDDocument doc = Loader.loadPDF(pdfWithOcg)) {
            PDOptionalContentProperties ocProperties = doc.getDocumentCatalog().getOCProperties();
            if (ocProperties == null) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                doc.save(out);
                return out.toByteArray();
            }

            List<String> applicationLayerNames = getApplicationLayerNamesInOrder(doc);
            Set<String> hiddenLayerNames = new HashSet<>();
            for (int i = 0; i < applicationLayerNames.size(); i++) {
                boolean displayLayer = visibleLayers.contains(applicationLayerNames.get(i));
                ocProperties.setGroupEnabled(applicationLayerNames.get(i), displayLayer);
                if (!displayLayer) {
                    hiddenLayerNames.add(applicationLayerNames.get(i));
                }
            }

            for (PDPage page : doc.getPages()) {
                rewritePageAnnotationsWithoutHiddenLayers(page, hiddenLayerNames);
            }

            ByteArrayOutputStream out = new ByteArrayOutputStream();
            doc.save(out);
            return out.toByteArray();
        }
    }

    private List<String> getOptionalContentGroupNamesInOrder(PDDocument document) {
        List<String> groupNames = new ArrayList<>();
        COSBase ocgs = document.getDocumentCatalog().getOCProperties().getCOSObject().getDictionaryObject(COSName.OCGS);
        if (ocgs instanceof COSArray optionalContentGroups) {
            for (COSBase ocg : optionalContentGroups) {
                if (ocg instanceof COSDictionary optionalContentGroupDictionary) {
                    String name = optionalContentGroupDictionary.getString(COSName.NAME);
                    if (StringUtils.hasText(name)) {
                        groupNames.add(name.trim());
                    }
                }
            }
        }
        if (groupNames.isEmpty()) {
            groupNames.addAll(Arrays.asList(document.getDocumentCatalog().getOCProperties().getGroupNames()));
        }
        return groupNames;
    }

    private List<String> getApplicationLayerNamesInOrder(PDDocument document) {
        return getOptionalContentGroupNamesInOrder(document).stream()
                .filter(this::isApplicationLayerName)
                .toList();
    }

    private boolean isApplicationLayerName(String layerName) {
        if (!StringUtils.hasText(layerName)) {
            return false;
        }
        return layerName.matches("layer_\\d+(_recipients_[0-9-]*_action_[0-9a-f-]+)?")
                || layerName.matches("sign_\\d+_.*")
                || layerName.matches("SignStep_\\d+_.*");
    }

    private void rewritePageAnnotationsWithoutHiddenLayers(PDPage page, Set<String> hiddenLayerNames) throws IOException {
        List<PDAnnotation> keptAnnotations = new ArrayList<>();
        for (PDAnnotation annotation : page.getAnnotations()) {
            if (!isAnnotationInHiddenLayer(annotation, hiddenLayerNames)) {
                keptAnnotations.add(annotation);
            }
        }
        COSArray annotations = new COSArray();
        for (PDAnnotation keptAnnotation : keptAnnotations) {
            annotations.add(keptAnnotation.getCOSObject());
        }
        page.getCOSObject().setItem(COSName.ANNOTS, annotations);
    }

    private boolean isAnnotationInHiddenLayer(PDAnnotation annotation, Set<String> hiddenLayerNames) {
        if (hiddenLayerNames == null || hiddenLayerNames.isEmpty()) {
            return false;
        }
        Set<String> annotationLayerIds = getAnnotationLayerIds(annotation);
        return annotationLayerIds.stream().anyMatch(hiddenLayerNames::contains);
    }

    private Set<String> getAnnotationLayerIds(PDAnnotation annotation) {
        Set<String> layerIds = new HashSet<>();
        if (annotation == null) {
            return layerIds;
        }

        if (StringUtils.hasText(annotation.getAnnotationName())) {
            layerIds.add(annotation.getAnnotationName().trim());
        }

        String contents = annotation.getContents();
        if (StringUtils.hasText(contents)) {
            Matcher matcher = Pattern.compile("\"layer_id\"\\s*:\\s*\"([^\"]+)\"").matcher(contents);
            while (matcher.find()) {
                if (StringUtils.hasText(matcher.group(1))) {
                    layerIds.add(matcher.group(1).trim());
                }
            }
        }

        COSBase optionalContent = annotation.getCOSObject().getDictionaryObject(COSName.OC);
        collectOptionalContentLayerNames(optionalContent, layerIds);

        return layerIds;
    }

    private void collectOptionalContentLayerNames(COSBase optionalContent, Set<String> layerIds) {
        if (optionalContent == null || layerIds == null) {
            return;
        }

        if (optionalContent instanceof COSDictionary optionalContentDictionary) {
            String name = optionalContentDictionary.getString(COSName.NAME);
            if (StringUtils.hasText(name)) {
                layerIds.add(name.trim());
            }

            COSBase ocgs = optionalContentDictionary.getDictionaryObject(COSName.OCGS);
            if (ocgs != null && ocgs != optionalContent) {
                collectOptionalContentLayerNames(ocgs, layerIds);
            }

            COSBase ocg = optionalContentDictionary.getDictionaryObject(COSName.OCG);
            if (ocg != null && ocg != optionalContent) {
                collectOptionalContentLayerNames(ocg, layerIds);
            }

            return;
        }

        if (optionalContent instanceof COSArray optionalContentArray) {
            for (COSBase cosBase : optionalContentArray) {
                collectOptionalContentLayerNames(cosBase, layerIds);
            }
        }
    }

//    public InputStream convertDocToPDF(InputStream doc) {
//        try {
//            Docx2PDFViaDocx4jConverter docx2PDFViaDocx4jConverter = Docx2PDFViaDocx4jConverter.getInstance();
//            docx2PDFViaDocx4jConverter.toPdfSettings(Options.getFrom( "DOCX" ));
//            ByteArrayOutputStream byteArrayOutputStream = new ByteArrayOutputStream();
//            docx2PDFViaDocx4jConverter.convert(doc, byteArrayOutputStream, Options.getFrom( "DOCX" ));
//            return new ByteArrayInputStream(byteArrayOutputStream.toByteArray());
//        } catch (XDocConverterException e) {
//            logger.error(e.getMessage(), e);
//        }
//        return doc;
//    }

}
