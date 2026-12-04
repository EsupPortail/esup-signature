package org.esupportail.esupsignature.service.utils.sign;

import eu.europa.esig.dss.asic.cades.ASiCWithCAdESSignatureParameters;
import eu.europa.esig.dss.asic.cades.signature.ASiCWithCAdESService;
import eu.europa.esig.dss.asic.xades.ASiCWithXAdESSignatureParameters;
import eu.europa.esig.dss.asic.xades.signature.ASiCWithXAdESService;
import eu.europa.esig.dss.enumerations.*;
import eu.europa.esig.dss.model.DSSDocument;
import eu.europa.esig.dss.model.InMemoryDocument;
import eu.europa.esig.dss.model.SignatureValue;
import eu.europa.esig.dss.model.ToBeSigned;
import eu.europa.esig.dss.model.x509.CertificateToken;
import eu.europa.esig.dss.pades.PAdESSignatureParameters;
import eu.europa.esig.dss.pades.SignatureFieldParameters;
import eu.europa.esig.dss.pades.SignatureImageParameters;
import eu.europa.esig.dss.pades.signature.PAdESService;
import eu.europa.esig.dss.signature.AbstractSignatureParameters;
import eu.europa.esig.dss.signature.DocumentSignatureService;
import eu.europa.esig.dss.signature.MultipleDocumentsSignatureService;
import eu.europa.esig.dss.spi.DSSUtils;
import eu.europa.esig.dss.token.Pkcs11SignatureToken;
import eu.europa.esig.dss.token.Pkcs12SignatureToken;
import eu.europa.esig.dss.token.SignatureTokenConnection;
import eu.europa.esig.dss.validation.reports.Reports;
import org.apache.commons.lang3.BooleanUtils;
import org.apache.pdfbox.pdmodel.interactive.form.PDSignatureField;
import org.esupportail.esupsignature.service.validation.DssSignatureValidationService;
import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.config.certificat.SealCertificatProperties;
import org.esupportail.esupsignature.config.sign.SignProperties;
import org.esupportail.esupsignature.dss.DssUtilsService;
import org.esupportail.esupsignature.dss.config.DSSProperties;
import org.esupportail.esupsignature.dss.model.AbstractSignatureForm;
import org.esupportail.esupsignature.dss.model.DssMultipartFile;
import org.esupportail.esupsignature.dss.model.SignatureDocumentForm;
import org.esupportail.esupsignature.dss.model.SignatureMultipleDocumentsForm;
import org.esupportail.esupsignature.entity.*;
import org.esupportail.esupsignature.entity.enums.SignLevel;
import org.esupportail.esupsignature.entity.enums.SignType;
import org.esupportail.esupsignature.entity.enums.SignWith;
import org.esupportail.esupsignature.exception.EsupSignatureException;
import org.esupportail.esupsignature.exception.EsupSignatureKeystoreException;
import org.esupportail.esupsignature.exception.EsupSignatureRuntimeException;
import org.esupportail.esupsignature.repository.SignRequestRepository;
import org.esupportail.esupsignature.service.CertificatService;
import org.esupportail.esupsignature.service.DocumentService;
import org.esupportail.esupsignature.service.UserKeystoreService;
import org.esupportail.esupsignature.service.UserService;
import org.esupportail.esupsignature.service.interfaces.certificat.impl.OpenXPKICertificatGenerationService;
import org.esupportail.esupsignature.service.utils.file.FileService;
import org.esupportail.esupsignature.service.utils.pdf.PdfParameters;
import org.esupportail.esupsignature.service.utils.pdf.PdfService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/**
 * Service dédié à la signature des documents.
 *
 * Cette classe contient les méthodes et services nécessaires pour signer,
 * sceller, et valider les documents dans le cadre de processus de signature électronique.
 * Elle prend en charge différents types de signatures tels que PAdES, CAdES, et XAdES.
 *
 * @author David Lemaignent
 */
@Service
@EnableConfigurationProperties(SignProperties.class)
public class SignService {

	private static final Logger logger = LoggerFactory.getLogger(SignService.class);

	private final SignProperties signProperties;
	private final PAdESService padesService;
	private final ASiCWithCAdESService asicWithCAdESService;
	private final ASiCWithXAdESService asicWithXAdESService;
	private final DocumentService documentService;
	private final FileService fileService;
	private final PdfService pdfService;
	private final UserService userService;
	private final UserKeystoreService userKeystoreService;
	private final CertificatService certificatService;
	private final DssSignatureValidationService validationService;
	private final DSSProperties dssProperties;
	private final GlobalProperties globalProperties;
	private final OpenXPKICertificatGenerationService openXPKICertificatGenerationService;
	private final DssUtilsService dssUtilsService;
    private final SignRequestRepository signRequestRepository;

    public SignService(@Autowired(required = false) OpenXPKICertificatGenerationService openXPKICertificatGenerationService, SignProperties signProperties, PAdESService padesService, ASiCWithCAdESService asicWithCAdESService, ASiCWithXAdESService asicWithXAdESService, DocumentService documentService, FileService fileService, PdfService pdfService, UserService userService, UserKeystoreService userKeystoreService, CertificatService certificatService, DssSignatureValidationService validationService, DSSProperties dssProperties, GlobalProperties globalProperties, DssUtilsService dssUtilsService, SignRequestRepository signRequestRepository) {
		this.openXPKICertificatGenerationService = openXPKICertificatGenerationService;
		this.signProperties = signProperties;
        this.padesService = padesService;
        this.asicWithCAdESService = asicWithCAdESService;
        this.asicWithXAdESService = asicWithXAdESService;
        this.documentService = documentService;
        this.fileService = fileService;
        this.pdfService = pdfService;
        this.userService = userService;
        this.userKeystoreService = userKeystoreService;
        this.certificatService = certificatService;
        this.validationService = validationService;
        this.dssProperties = dssProperties;
        this.globalProperties = globalProperties;
        this.dssUtilsService = dssUtilsService;
        this.signRequestRepository = signRequestRepository;
    }

    /**
     * Signe une liste de documents avec les informations de signature spécifiées.
     *
     * @param toSignDocuments liste des documents à signer
     * @param signRequest objet contenant les détails de la demande de signature
     * @param signerUser utilisateur qui effectue la signature
     * @param password mot de passe de l'utilisateur qui signe
     * @param signWith méthode utilisée pour signer (par exemple hardware ou software)
     * @param lastSignRequestParams paramètres supplémentaires de la dernière demande de signature
     * @return le document signé
     * @throws IOException si une erreur d'entrée/sortie se produit durant le processus de signature
     */
    @Transactional
    public Document sign(List<Document> toSignDocuments, SignRequest signRequest, User signerUser, String password, String signWith, String sealCertificat, SignRequestParams lastSignRequestParams) throws IOException {
        AbstractSignatureForm signatureDocumentForm = getAbstractSignatureForm(toSignDocuments, signRequest);
        return certSign(signatureDocumentForm, signRequest, signerUser.getEppn(), password, SignWith.valueOf(signWith), sealCertificat, lastSignRequestParams);
    }

    /**
     * Scelle une demande de signature en utilisant un certificat de sceau.
     * Cette méthode récupère les documents à signer, génère le formulaire de signature,
     * utilise le service de signature pour ajouter une signature certifiée, puis
     * met à jour la liste des documents signés en supprimant les dernières entrées si nécessaire
     * et en ajoutant le document nouvellement signé.
     *
     * @param signRequestId L'identifiant unique de la demande de signature à sceller.
     * @throws IOException Si une erreur d'entrée/sortie se produit lors du processus de scellage.
     */
    @Transactional
    public void seal(Long signRequestId) throws IOException {
        SignRequest signRequest = signRequestRepository.findById(signRequestId).orElseThrow();
        AbstractSignatureForm signatureDocumentForm = getAbstractSignatureForm(getToSignDocuments(signRequest), signRequest);
        Document document = certSign(signatureDocumentForm, signRequest, "system", "", SignWith.sealCert, "default", null);
        if(signRequest.getSignedDocuments().size() > 1) {
            signRequest.getSignedDocuments().remove(signRequest.getSignedDocuments().size() - 1);
        }
        if(signRequest.getSignedDocuments().size() > 1) {
            signRequest.getSignedDocuments().remove(signRequest.getSignedDocuments().size() - 2);
        }
        signRequest.getSignedDocuments().add(document);
    }

    /**
     * Récupère la liste des documents à signer ou signés associés à une demande de signature.
     * Si des documents signés existent, retourne le dernier document signé.
     * Sinon, retourne tous les documents originaux de la demande.
     *
     * @param signRequest Demande de signature
     * @return une liste des documents à signer ou déjà signés
     */
    private List<Document> getToSignDocuments(SignRequest signRequest) {
        List<Document> documents = new ArrayList<>();
        if(signRequest.getSignedDocuments() != null && !signRequest.getSignedDocuments().isEmpty()) {
            documents.add(signRequest.getLastSignedDocument());
        } else {
            documents.addAll(signRequest.getOriginalDocuments());
        }
        return documents;
    }

    public Document certSign(AbstractSignatureForm signatureDocumentForm, SignRequest signRequest, String userEppn, String password, SignWith signWith, String sealCertificat, SignRequestParams signRequestParams) throws EsupSignatureRuntimeException {
		User user = userService.getByEppn(userEppn);
        boolean isAlreadyCertSign = signWith.equals(SignWith.sealCert) && hasExistingElectronicSignature(signRequest);
        String resolvedSealCertificat;
        if (signWith.equals(SignWith.sealCert)) {
            resolvedSealCertificat = resolveSealCertificat(userEppn, sealCertificat, isAlreadyCertSign);
        } else {
            resolvedSealCertificat = sealCertificat;
        }
		logger.info("start certSign for signRequest : " + signRequest.getId());
		SignatureForm signatureForm;
		SignatureTokenConnection abstractKeyStoreTokenConnection = null;
        CertificateToken certificateToken = null;
		try {
			if(signWith.equals(SignWith.userCert)) {
				abstractKeyStoreTokenConnection = userKeystoreService.getPkcs12Token(user.getKeystore().getInputStream(), password);
			} else if(signWith.equals(SignWith.autoCert)){
				Certificat certificat = signRequest.getParentSignBook().getLiveWorkflow().getCurrentStep().getWorkflowStep().getCertificat();
				abstractKeyStoreTokenConnection = userKeystoreService.getPkcs12Token(certificat.getKeystore().getInputStream(), certificatService.decryptPassword(certificat));
			} else if(signWith.equals(SignWith.groupCert)){
				Certificat certificat = certificatService.getSigningGroupCertificate(userEppn,
                        signRequest.getParentSignBook().getLiveWorkflow().getCurrentStep() != null
                                ? signRequest.getParentSignBook().getLiveWorkflow().getCurrentStep().getMinSignLevel() : SignLevel.advanced);
				abstractKeyStoreTokenConnection = userKeystoreService.getPkcs12Token(certificat.getKeystore().getInputStream(), certificatService.decryptPassword(certificat));
			} else if (signWith.equals(SignWith.sealCert)
					&& isSealSigningAllowed(userEppn, resolvedSealCertificat, isAlreadyCertSign)
			) {
				try {
                    abstractKeyStoreTokenConnection = certificatService.getSealToken(globalProperties.getSealCertificatProperties().get(resolvedSealCertificat));
                    userKeystoreService.getCertificateToken(abstractKeyStoreTokenConnection);
				} catch (Exception e) {
                    logger.warn("unable to open seal token", e);
                    // trying spares
                    for(SealCertificatProperties sealCertificatProperties : globalProperties.getSealCertificatProperties().values().stream().filter(sc -> sc.getSealSpareOf().equals(resolvedSealCertificat)).toList()) {
                        try {
                            abstractKeyStoreTokenConnection = certificatService.getSealToken(sealCertificatProperties);
                            certificateToken = userKeystoreService.getCertificateToken(abstractKeyStoreTokenConnection);
                            break;
                        } catch (Exception e1) {
                            logger.warn("unable to open seal token", e1);
                        }
                    }
                    if(certificateToken == null) {
                        throw new EsupSignatureRuntimeException("unable to open seal token", e);
                    }
				}
			} else if (signWith.equals(SignWith.openPkiCert)) {
				abstractKeyStoreTokenConnection = openXPKICertificatGenerationService.generateTokenForUser(user);
			}
			if(abstractKeyStoreTokenConnection == null) {
				throw new EsupSignatureRuntimeException("Aucun certificat disponible pour signer ou sceller le document");
			}
			certificateToken = userKeystoreService.getCertificateToken(abstractKeyStoreTokenConnection);
			CertificateToken[] certificateTokenChain = userKeystoreService.getCertificateTokenChain(abstractKeyStoreTokenConnection);
			if(!userEppn.equals("system")) {
				checkRequiredCertificateLevel(signRequest, certificateToken, signWith.equals(SignWith.sealCert));
			}
			signatureForm = signatureDocumentForm.getSignatureForm();
			signatureDocumentForm.setEncryptionAlgorithm(certificateToken.getSignatureAlgorithm().getEncryptionAlgorithm());
			signatureDocumentForm.setCertificate(certificateToken.getEncoded());
			List<byte[]> base64CertificateChain = new ArrayList<>();
			for (CertificateToken token : certificateTokenChain) {
				base64CertificateChain.add(token.getEncoded());
			}
			signatureDocumentForm.setCertificateChain(base64CertificateChain);
			AbstractSignatureParameters<?> parameters;
			if(signatureForm.equals(SignatureForm.CAdES) || signatureForm.equals(SignatureForm.XAdES)) {
                parameters = getSignatureParameters(signatureForm);
				fillCommonsParameters(parameters, signatureDocumentForm);
            } else {
				if((abstractKeyStoreTokenConnection instanceof OpenSCSignatureToken
                        || abstractKeyStoreTokenConnection instanceof Pkcs11SignatureToken
                        || abstractKeyStoreTokenConnection instanceof Pkcs12SignatureToken)
                        && signRequestParams != null && !user.getEppn().equals("system")) {
					parameters = fillVisibleParameters((SignatureDocumentForm) signatureDocumentForm, signRequestParams , user, signatureDocumentForm.getSigningDate());
				} else {
					parameters = fillVisibleParameters((SignatureDocumentForm) signatureDocumentForm, user);
				}
			}
			if(parameters instanceof PAdESSignatureParameters pAdESSignatureParameters) {
				pAdESSignatureParameters.setReason("Signé par " + user.getFirstname() + " " + user.getName() + ", " + user.getEmail());
			}
			parameters.setSigningCertificate(certificateToken);
			parameters.setCertificateChain(certificateTokenChain);
			validationService.checkRevocation(signatureDocumentForm, certificateToken, parameters);
			DSSDocument dssDocument;
			if (signatureDocumentForm instanceof SignatureMultipleDocumentsForm) {
				dssDocument = certSignDocument((SignatureMultipleDocumentsForm) signatureDocumentForm, parameters, abstractKeyStoreTokenConnection);
			} else {
				dssDocument = certSignDocument((SignatureDocumentForm) signatureDocumentForm, parameters, abstractKeyStoreTokenConnection);
			}
			abstractKeyStoreTokenConnection.close();
			Document signedDocument = documentService.addSignedFile(signRequest, dssDocument.openStream(), signRequest.getTitle() + "." + fileService.getExtension(dssDocument.getName()), Files.probeContentType(Path.of(dssDocument.getName())), user);
			logger.info("certSign ok for signRequest : " + signRequest.getId());
			return signedDocument;
		} catch (EsupSignatureKeystoreException e) {
			if(abstractKeyStoreTokenConnection != null) abstractKeyStoreTokenConnection.close();
			throw new EsupSignatureKeystoreException(e.getMessage(), e);
		} catch (Exception e) {
			if(abstractKeyStoreTokenConnection != null) abstractKeyStoreTokenConnection.close();
			throw new EsupSignatureRuntimeException(e.getMessage(), e);
		}
	}

    private String resolveSealCertificat(String userEppn, String sealCertificat, boolean isAlreadyCertSign) {
        if (StringUtils.hasText(sealCertificat)) {
            return sealCertificat;
        }

        List<SealCertificatProperties> authorizedSealCertificatProperties = certificatService.getAuthorizedSealCertificatProperties(userEppn, isAlreadyCertSign);
        if (authorizedSealCertificatProperties.size() == 1) {
            return authorizedSealCertificatProperties.get(0).getSealCertificatName();
        }
        if (authorizedSealCertificatProperties.isEmpty()) {
            throw new EsupSignatureRuntimeException("Aucun certificat cachet autorisé pour cet utilisateur");
        }

        throw new EsupSignatureRuntimeException("Merci de sélectionner un certificat cachet");
    }

    private boolean isSealSigningAllowed(String userEppn, String sealCertificat, boolean isAlreadyCertSign) {
        return userEppn.equals("system")
                || certificatService.isSealCertificatAuthorized(userEppn, sealCertificat, isAlreadyCertSign);
    }

    private boolean hasExistingElectronicSignature(SignRequest signRequest) {
        try {
            Reports reports = validate(signRequest.getId());
            return reports != null
                    && reports.getSimpleReport() != null
                    && !reports.getSimpleReport().getSignatureIdList().isEmpty();
        } catch (IOException e) {
            logger.warn("Impossible de contrôler les signatures existantes de la demande {}", signRequest.getId(), e);
            return false;
        }
    }

    @SuppressWarnings({ "rawtypes", "unchecked" })
    private DSSDocument certSignDocument(SignatureDocumentForm signatureDocumentForm, AbstractSignatureParameters parameters, SignatureTokenConnection signingToken) throws IOException {
        logger.debug("Start signDocument with single documents");
        DocumentSignatureService service = getDocumentSignatureService(signatureDocumentForm.getSignatureForm());
        DSSDocument toSignDocument = new InMemoryDocument(new ByteArrayInputStream(signatureDocumentForm.getDocumentToSign().getBytes()), signatureDocumentForm.getDocumentToSign().getOriginalFilename());
        ToBeSigned dataToSign = service.getDataToSign(toSignDocument, parameters);
        SignatureValue signatureValue = signingToken.sign(dataToSign, parameters.getDigestAlgorithm(), signingToken.getKeys().get(0));
        logger.debug("End signDocument with single documents");
        return service.signDocument(toSignDocument, parameters, signatureValue);
    }

    @SuppressWarnings({ "rawtypes", "unchecked" })
    private DSSDocument certSignDocument(SignatureMultipleDocumentsForm form, AbstractSignatureParameters parameters, SignatureTokenConnection signingToken) {
        logger.debug("Start signDocument with multiple documents");
        MultipleDocumentsSignatureService service = (MultipleDocumentsSignatureService<?, ?>) getDocumentSignatureService(form.getSignatureForm());
        List<DSSDocument> toSignDocuments = dssUtilsService.toDSSDocuments(form.getDocumentsToSign());
        ToBeSigned dataToSign = service.getDataToSign(toSignDocuments, parameters);
        SignatureValue signatureValue = signingToken.sign(dataToSign, parameters.getDigestAlgorithm(), signingToken.getKeys().get(0));
        DSSDocument signedDocument = service.signDocument(toSignDocuments, parameters, signatureValue);
        logger.debug("End signDocument with multiple documents");
        return signedDocument;
    }

    private PAdESSignatureParameters fillVisibleParameters(SignatureDocumentForm signatureDocumentForm, User user) {
		PAdESSignatureParameters pAdESSignatureParameters = new PAdESSignatureParameters();
		//signature size 32767 is max for PDF/A-2B
		pAdESSignatureParameters.setContentSize(32767);
		pAdESSignatureParameters.setSignaturePackaging(signatureDocumentForm.getSignaturePackaging());
		pAdESSignatureParameters.setSignerName(user.getFirstname() + " " + user.getName());
		pAdESSignatureParameters.setContactInfo(user.getEmail());
		fillCommonsParameters(pAdESSignatureParameters, signatureDocumentForm);
		return pAdESSignatureParameters;
	}

	private PAdESSignatureParameters fillVisibleParameters(SignatureDocumentForm signatureDocumentForm, SignRequestParams signRequestParams, User user, Date date) throws IOException {
		InputStream toSignFile = new ByteArrayInputStream(signatureDocumentForm.getDocumentToSign().getBytes());
		PAdESSignatureParameters pAdESSignatureParameters = new PAdESSignatureParameters();
		SignatureImageParameters imageParameters = createSignatureImageParameters();
		InMemoryDocument fileDocumentImage;
    Integer signImageNumber = signRequestParams.getSignImageNumber();
    if(signImageNumber != null && signImageNumber >= 0 && (signImageNumber == 999997 || signImageNumber == 999998 || signImageNumber == 999999 || user.getSignImages().size() > signImageNumber || user.getEppn().equals("system"))) {
			InputStream inputStream;
      if(signImageNumber == 999997) {
        inputStream = fileService.getDefaultParaphe(user.getName(), user.getFirstname(), user.getEmail(), true);
      } else if(user.getSignImages().size() > signImageNumber && signRequestParams.getAddImage()) {
        inputStream = user.getSignImages().get(signImageNumber).getInputStream();
			} else {
				inputStream = fileService.getDefaultImage(user.getName(), user.getFirstname(), user.getEmail(), true);
			}
			InputStream signImage = fileService.addTextToImage(inputStream, signRequestParams, SignType.signature, user, date, userService.getRoles(user.getEppn()).contains("ROLE_OTP"));
			if(BooleanUtils.isTrue(signRequestParams.getAddWatermark())) {
				ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
				fileService.addImageWatermark(new ClassPathResource("/static/images/watermark.png").getInputStream(), signImage, outputStream, signRequestParams.getExtraOnTop());
				signImage = new ByteArrayInputStream(outputStream.toByteArray());
			}
			SignatureFieldParameters signatureFieldParameters = imageParameters.getFieldParameters();
			PdfParameters pdfParameters = pdfService.getPdfParameters(toSignFile, signRequestParams.getSignPageNumber());
			int widthAdjusted = Math.round(signRequestParams.getSignWidth() * signRequestParams.getSignScale() * globalProperties.getFixFactor());
			int heightAdjusted = Math.round(signRequestParams.getSignHeight() * signRequestParams.getSignScale() * globalProperties.getFixFactor());
			PDSignatureField pdSignatureField = pdfService.getSignatureField(signatureDocumentForm.getDocumentToSign(), signRequestParams);
			if(pdSignatureField != null && StringUtils.hasText(signRequestParams.getPdSignatureFieldName())) {
				signImage = fileService.resizeImage(signImage, pdSignatureField.getWidgets().get(0).getRectangle().getWidth() * 3, pdSignatureField.getWidgets().get(0).getRectangle().getHeight() * 3);
				signatureFieldParameters.setFieldId(signRequestParams.getPdSignatureFieldName());
			} else {
				signatureFieldParameters.setPage(signRequestParams.getSignPageNumber());
				configureSignatureFieldPosition(signatureFieldParameters, pdfParameters, signRequestParams,
						widthAdjusted, heightAdjusted, globalProperties.getFixFactor());
			}

			BufferedImage bufferedSignImage = ImageIO.read(signImage);
			ByteArrayOutputStream os = new ByteArrayOutputStream();
			ImageIO.write(bufferedSignImage, "png", os);
			fileDocumentImage = new InMemoryDocument(new ByteArrayInputStream(os.toByteArray()), "sign.png");
			fileDocumentImage.setMimeType(MimeTypeEnum.PNG);
			imageParameters.setImage(fileDocumentImage);
			imageParameters.setFieldParameters(signatureFieldParameters);
			imageParameters.setDpi(globalProperties.getSignatureImageDpi());
			imageParameters.setAlignmentHorizontal(VisualSignatureAlignmentHorizontal.LEFT);
			imageParameters.setAlignmentVertical(VisualSignatureAlignmentVertical.TOP);
			pAdESSignatureParameters.setImageParameters(imageParameters);
		}
		//signature size 32767 is max for PDF/A-2B
		pAdESSignatureParameters.setContentSize(32767);
		pAdESSignatureParameters.setSignaturePackaging(signatureDocumentForm.getSignaturePackaging());
		pAdESSignatureParameters.setSignerName(user.getFirstname() + " " + user.getName());
		pAdESSignatureParameters.setContactInfo(user.getEmail());
		fillCommonsParameters(pAdESSignatureParameters, signatureDocumentForm);
		return pAdESSignatureParameters;
	}

	SignatureImageParameters createSignatureImageParameters() {
		SignatureImageParameters imageParameters = new SignatureImageParameters();
		imageParameters.getFieldParameters().setRotation(VisualSignatureRotation.AUTOMATIC);
		imageParameters.setImageScaling(ImageScaling.ZOOM_AND_CENTER);
		return imageParameters;
	}

	void configureSignatureFieldPosition(SignatureFieldParameters fieldParameters, PdfParameters pdfParameters,
			SignRequestParams signRequestParams, int width, int height, float fixFactor) {
		int rotation = Math.floorMod(pdfParameters.getRotation(), 360);
		float x = Math.round(signRequestParams.getxPos() * fixFactor);
		float y = Math.round(signRequestParams.getyPos() * fixFactor);

		fieldParameters.setWidth(width);
		fieldParameters.setHeight(height);
		fieldParameters.setOriginX(x);
		if (rotation == 270) {
			// DSS applies the inverse page rotation to the visual appearance. Its Y origin must
			// be expressed from the opposite edge of the unrotated PDF page. The native DSS
			// drawer also translates the rotated appearance by its width, which has to be
			// compensated in the opposite direction to keep the visible image at the requested
			// top coordinate.
			fieldParameters.setOriginY(Math.max(0, pdfParameters.getWidth() - y - height - width));
		} else if (rotation == 90) {
			fieldParameters.setOriginY(Math.max(0, pdfParameters.getWidth() - y - height));
		} else if (rotation == 180) {
			fieldParameters.setOriginY(Math.max(0, pdfParameters.getHeight() - y - height));
		} else {
			fieldParameters.setOriginY(Math.max(0, y));
		}
	}

	private void fillCommonsParameters(AbstractSignatureParameters<?> parameters, AbstractSignatureForm form) {
        parameters.setSignaturePackaging(signProperties.getSignaturePackaging());
		parameters.setSignatureLevel(form.getSignatureLevel());
		parameters.setDigestAlgorithm(form.getDigestAlgorithm());
		parameters.bLevel().setSigningDate(form.getSigningDate());
		parameters.bLevel().setClaimedSignerRoles(List.of("Manager"));
		if(StringUtils.hasText(dssProperties.getCountry())) {
			eu.europa.esig.dss.model.SignerLocation signerLocation = new eu.europa.esig.dss.model.SignerLocation();
			signerLocation.setCountry(dssProperties.getCountry());
			signerLocation.setStateOrProvince(dssProperties.getStateOrProvince());
			signerLocation.setPostalCode(dssProperties.getPostalCode());
			signerLocation.setLocality(dssProperties.getLocality());
			parameters.bLevel().setSignerLocation(signerLocation);
		}
        CertificateToken signingCertificate = DSSUtils.loadCertificate(form.getCertificate());
		parameters.setSigningCertificate(signingCertificate);
		List<CertificateToken> certificateChain = new LinkedList<>();
		for (byte[] base64Certificate : form.getCertificateChain()) {
			certificateChain.add(DSSUtils.loadCertificate(base64Certificate));
		}
		parameters.setCertificateChain(certificateChain);
	}

    /**
     * Récupère le service approprié de signature de document en fonction du type de signature spécifié.
     *
     * @param signatureForm Le type de signature souhaité (CAdES, XAdES, PAdES).
     * @return Le service de signature de document correspondant, ou null si le type de signature est inconnu.
     */
    public DocumentSignatureService<?, ?> getDocumentSignatureService(SignatureForm signatureForm) {
        DocumentSignatureService<?, ?> service = null;
        switch (signatureForm) {
            case CAdES:
                service = asicWithCAdESService;
                break;
            case XAdES:
                service = asicWithXAdESService;
                break;
            case PAdES:
                service = padesService;
                break;
            default:
                logger.error("Unknow signature form : " + signatureForm);
        }
        return service;
    }

    /**
     * Signe un document en utilisant les informations fournies et les paramètres de signature appropriés.
     *
     * @param signRequestId l'identifiant de la demande de signature.
     * @param userEppn l'identifiant EPPN (EduPersonPrincipalName) de l'utilisateur effectuant la signature.
     * @param signatureDocumentForm un objet contenant les informations nécessaires pour effectuer la signature,
     *        telles que le document à signer, les algorithmes de chiffrement et de hachage, et la valeur de la signature.
     * @return le document signé sous la forme d'un objet DSSDocument.
     * @throws IOException si une erreur liée aux entrées/sorties se produit lors de la gestion des documents.
     * @throws EsupSignatureException si une erreur spécifique survient dans le processus de signature.
     */
    @SuppressWarnings({ "rawtypes", "unchecked" })
    @Transactional
    public DSSDocument signDocument(Long signRequestId, String userEppn, AbstractSignatureForm signatureDocumentForm) throws IOException, EsupSignatureException {
        SignRequest signRequest = signRequestRepository.findById(signRequestId).orElseThrow();
        DocumentSignatureService service = getDocumentSignatureService(signatureDocumentForm.getSignatureForm());
        SignatureAlgorithm sigAlgorithm = SignatureAlgorithm.getAlgorithm(signatureDocumentForm.getEncryptionAlgorithm(), signatureDocumentForm.getDigestAlgorithm());
        SignatureValue signatureValue = new SignatureValue(sigAlgorithm, signatureDocumentForm.getSignatureValue());
        AbstractSignatureParameters parameters = getSignatureParameters(signRequest, userEppn, signatureDocumentForm);
        validationService.checkRevocation(signatureDocumentForm, DSSUtils.loadCertificate(signatureDocumentForm.getCertificate()), parameters);
        try {
            if (signatureDocumentForm instanceof SignatureMultipleDocumentsForm multipleDocumentsForm) {
                MultipleDocumentsSignatureService multipleDocumentsService = (MultipleDocumentsSignatureService) service;
                return multipleDocumentsService.signDocument(dssUtilsService.toDSSDocuments(multipleDocumentsForm.getDocumentsToSign()), parameters, signatureValue);
            }
            SignatureDocumentForm documentForm = (SignatureDocumentForm) signatureDocumentForm;
            return service.signDocument(dssUtilsService.toDSSDocument(documentForm.getDocumentToSign()), parameters, signatureValue);
        } catch (Exception e) {
            logger.warn(e.getMessage());
            throw new EsupSignatureException(e.getMessage());
        }
    }

    /**
     * Génère les paramètres de signature basés sur la requête de signature et les informations de l'utilisateur et du formulaire de signature.
     *
     * @param signRequest la requête de signature contenant des informations sur le processus de signature
     * @param userEppn l'identifiant unique de l'utilisateur (eppn) qui effectue la signature
     * @param abstractSignatureForm le formulaire de signature contenant les configurations et documents nécessaires à la signature
     * @return une instance d'AbstractSignatureParameters configurée avec les informations nécessaires pour le processus de signature
     * @throws IOException si une erreur d'entrée/sortie survient lors de la génération des documents ou des paramètres
     */
    @Transactional
    public AbstractSignatureParameters<?> getSignatureParameters(SignRequest signRequest, String userEppn, AbstractSignatureForm abstractSignatureForm) throws IOException {
        User user = userService.getByEppn(userEppn);
        checkRequiredCertificateLevel(signRequest, DSSUtils.loadCertificate(abstractSignatureForm.getCertificate()), false);
        AbstractSignatureParameters<?> parameters = null;
        if(abstractSignatureForm instanceof SignatureMultipleDocumentsForm signatureMultipleDocumentsForm) {
            List<DSSDocument> toSignDocuments = dssUtilsService.toDSSDocuments(signatureMultipleDocumentsForm.getDocumentsToSign());
            parameters = getParameters(signatureMultipleDocumentsForm, toSignDocuments);
        } else if(abstractSignatureForm instanceof SignatureDocumentForm signatureDocumentForm) {
            SignRequestParams lastSignRequestParams = findLastSignRequestParams(signRequest);
            if(abstractSignatureForm.getSignatureForm().equals(SignatureForm.PAdES)) {
                if(lastSignRequestParams != null) {
                    parameters = fillVisibleParameters(signatureDocumentForm, lastSignRequestParams, user, abstractSignatureForm.getSigningDate());
                } else {
                    parameters = fillVisibleParameters(signatureDocumentForm, user);
                }
            } else {
                parameters = getParameters(signatureDocumentForm);
                parameters.setDetachedContents(Collections.singletonList(dssUtilsService.toDSSDocument(signatureDocumentForm.getDocumentToSign())));
            }
        }
        return parameters;
    }

    void checkRequiredCertificateLevel(SignRequest signRequest, CertificateToken certificateToken, boolean seal) {
        LiveWorkflow liveWorkflow = signRequest.getParentSignBook().getLiveWorkflow();
        LiveWorkflowStep currentStep;
        if (liveWorkflow != null) {
            currentStep = liveWorkflow.getCurrentStep();
        } else {
            currentStep = null;
        }
        if(currentStep != null
                && currentStep.getMinSignLevel().equals(SignLevel.qualified)
                && !certificatService.isQualifiedCertificate(certificateToken, seal)) {
            throw new EsupSignatureRuntimeException(seal
                    ? "Le certificat cachet sélectionné ne permet pas de créer un cachet électronique qualifié"
                    : "Le certificat sélectionné ne permet pas de créer une signature électronique qualifiée car il ne fait pas partie de la liste de confiance de l'UE <a href=\"https://eidas.ec.europa.eu/efda/trust-services/browse/eidas/tls\" target=\"_blank\">https://eidas.ec.europa.eu/efda/trust-services/browse/eidas/tls</a>");
        }
    }

    /**
     * Recherche et retourne le dernier objet SignRequestParams dans la liste fournie
     * qui satisfait les conditions : le numéro d'image de signature est supérieur ou
     * égal à zéro et la partie textuelle est vide ou non définie.
     *
     * @param signRequest signRequest à analyser
     * @return le dernier objet SignRequestParams répondant aux critères ou null si aucun n'est trouvé
     */
    public SignRequestParams findLastSignRequestParams(SignRequest signRequest) {
        SignRequestParams lastSignRequestParams = null;
        for (SignRequestParams signRequestParams : signRequest.getSignRequestParams()) {
            if (signRequestParams.getSignImageNumber() >= 0 && !StringUtils.hasText(signRequestParams.getTextPart())) {
                if(lastSignRequestParams == null || signRequestParams.getSignPageNumber() >= lastSignRequestParams.getSignPageNumber()) {
                    lastSignRequestParams = signRequestParams;
                }
            }
        }
        return lastSignRequestParams;
    }

    private AbstractSignatureParameters<?> getParameters(SignatureMultipleDocumentsForm signatureMultipleDocumentsForm, List<DSSDocument> documentsToSign) {
        AbstractSignatureParameters<?> parameters = getSignatureParameters(signatureMultipleDocumentsForm.getSignatureForm());
        parameters.setDetachedContents(documentsToSign);
        fillCommonsParameters(parameters, signatureMultipleDocumentsForm);
        return parameters;
    }

    private AbstractSignatureParameters<?> getParameters(SignatureDocumentForm signatureDocumentForm) {
        AbstractSignatureParameters<?> parameters = getSignatureParameters(signatureDocumentForm.getSignatureForm());
        parameters.setSignaturePackaging(signatureDocumentForm.getSignaturePackaging());
        fillCommonsParameters(parameters, signatureDocumentForm);
        return parameters;
    }

    private AbstractSignatureParameters<?> getSignatureParameters(SignatureForm signatureForm) {
        AbstractSignatureParameters<?> parameters = null;
        switch (signatureForm) {
            case CAdES:
                ASiCWithCAdESSignatureParameters asicCadesParams = new ASiCWithCAdESSignatureParameters();
                asicCadesParams.aSiC().setContainerType(signProperties.getContainerType());
                asicCadesParams.setSignatureLevel(signProperties.getCadesSignatureLevel());
                parameters = asicCadesParams;
                break;
            case XAdES:
                ASiCWithXAdESSignatureParameters asicXadesParams = new ASiCWithXAdESSignatureParameters();
                asicXadesParams.aSiC().setContainerType(signProperties.getContainerType());
                asicXadesParams.setSignatureLevel(signProperties.getXadesSignatureLevel());
                parameters = asicXadesParams;
                break;
            default:
                logger.error("Unknow signature form for ASiC container: " + signatureForm);
        }
        assert parameters != null;
        parameters.setSignaturePackaging(signProperties.getSignaturePackaging());
        return parameters;
    }

    /**
     * Génère et retourne un formulaire de signature DSS pour des documents donnés, en prenant en compte
     * les paramètres de signature et d'inclusion des documents.
     *
     * @param documents une liste d'objets Document représentant les fichiers à signer.
     * @param signRequest un objet SignRequest contenant les informations de la demande de signature.
     * @param includeDocuments un booléen indiquant si les documents doivent être inclus dans le processus de signature.
     * @return une instance de SignatureDocumentForm correspondant au formulaire de signature généré.
     * @throws IOException si une erreur d'entrée/sortie se produit lors du traitement des fichiers.
     * @throws EsupSignatureRuntimeException si une erreur spécifique à EsupSignature survient.
     */
    @Transactional
    public AbstractSignatureForm getAbstractSignatureForm(List<Document> documents, SignRequest signRequest) throws IOException, EsupSignatureRuntimeException {
        SignatureForm signatureForm;
        AbstractSignatureForm abstractSignatureForm;
        if(documents.size() > 1) {
            signatureForm = signProperties.getDefaultSignatureForm();
            SignatureMultipleDocumentsForm multipleDocumentsForm = new SignatureMultipleDocumentsForm();
            List<DssMultipartFile> multipartFiles = new ArrayList<>();
            for (Document toSignFile : documents) {
                multipartFiles.add(toSignFile.getMultipartFile());
            }
            multipleDocumentsForm.setDocumentsToSign(multipartFiles);
            multipleDocumentsForm.setContainerType(signProperties.getContainerType());
            abstractSignatureForm = multipleDocumentsForm;
        } else {
            InputStream inputStream;
            byte[] bytes;
            Document toSignFile = documents.get(0);
            if(toSignFile.isPdf()) {
                signatureForm = SignatureForm.PAdES;
                inputStream = toSignFile.getTransientInputStream();
                bytes = inputStream.readAllBytes();
                boolean hasSimpleSignatureProof = !pdfService.readSimpleSignatureProofs(bytes).isEmpty();
                if (hasSimpleSignatureProof) {
                    logger.info("Preuve de signature simple détectée avant signature PAdES ; conversion PDF/A ignorée pour préserver l'historique incrémental");
                }
                boolean hasAssociatedForm = signRequest.getData() != null && signRequest.getData().getForm() != null;
                if(!hasAssociatedForm && !hasSimpleSignatureProof && !isSigned(signRequest, null) && !pdfService.isPdfAComplient(bytes)) {
                    bytes = pdfService.convertToPDFA(pdfService.writeMetadatas(bytes, toSignFile.getFileName(), signRequest, new ArrayList<>()));
                }
            } else {
                signatureForm = signProperties.getDefaultSignatureForm();
                bytes = toSignFile.getTransientInputStream().readAllBytes();
            }
            SignatureDocumentForm documentForm = new SignatureDocumentForm();
            documentForm.setSignaturePackaging(signProperties.getSignaturePackaging());
            documentForm.setDocumentToSign(new DssMultipartFile(toSignFile.getFileName(), toSignFile.getFileName(), toSignFile.getContentType(), bytes));
            if(!signatureForm.equals(SignatureForm.PAdES)) {
                documentForm.setContainerType(signProperties.getContainerType());
            }
            abstractSignatureForm = documentForm;
        }
        abstractSignatureForm.setSignatureForm(signatureForm);
        if(signatureForm.equals(SignatureForm.PAdES)) {
            abstractSignatureForm.setSignatureLevel(signProperties.getPadesSignatureLevel());
            abstractSignatureForm.setDigestAlgorithm(signProperties.getPadesDigestAlgorithm());
        } else if(signatureForm.equals(SignatureForm.CAdES)) {
            abstractSignatureForm.setSignatureLevel(signProperties.getCadesSignatureLevel());
            abstractSignatureForm.setDigestAlgorithm(signProperties.getCadesDigestAlgorithm());
        } else if(signatureForm.equals(SignatureForm.XAdES)) {
            abstractSignatureForm.setSignatureLevel(signProperties.getXadesSignatureLevel());
            abstractSignatureForm.setDigestAlgorithm(signProperties.getXadesDigestAlgorithm());
        }
        abstractSignatureForm.setSigningDate(new Date());
        return abstractSignatureForm;
    }

    @Transactional
    protected boolean isSigned(SignRequest signRequest, Reports reports) {
        try {
            if(reports == null) {
                reports = validate(signRequest.getId());
            }
            List<Document> documents = getToSignDocuments(signRequest);
            if (!documents.isEmpty() && (signRequest.getParentSignBook().getLiveWorkflow() != null && signRequest.getParentSignBook().getLiveWorkflow().getCurrentStep() != null)) {
                return (reports != null && !reports.getSimpleReport().getSignatureIdList().isEmpty());
            }
        } catch (Exception e) {
            logger.error("error while checking if signRequest is signed", e);
        }
        return false;
    }

    /**
     * Validation DSS d'une requête de signature en fonction de son identifiant.
     *
     * @param signRequestId ID de demande de signature.
     * @return Un objet Reports contenant les informations de validation si des documents à signer existent,
     *         sinon retourne null.
     * @throws IOException Si une erreur d'entrée/sortie se produit lors de la lecture des documents.
     */
    @Transactional
    public Reports validate(Long signRequestId) throws IOException {
        SignRequest signRequest = signRequestRepository.findById(signRequestId).orElseThrow();
        List<Document> documents = getToSignDocuments(signRequest);
        if(!documents.isEmpty()) {
            byte[] bytes = documents.get(0).getInputStream().readAllBytes();
            return validationService.validate(new ByteArrayInputStream(bytes), null);
        } else {
            return null;
        }
    }
}
