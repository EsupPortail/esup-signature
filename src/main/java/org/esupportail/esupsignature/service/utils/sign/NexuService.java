package org.esupportail.esupsignature.service.utils.sign;

import eu.europa.esig.dss.model.DSSDocument;
import eu.europa.esig.dss.model.DSSException;
import eu.europa.esig.dss.model.InMemoryDocument;
import eu.europa.esig.dss.model.ToBeSigned;
import eu.europa.esig.dss.signature.AbstractSignatureParameters;
import eu.europa.esig.dss.signature.DocumentSignatureService;
import eu.europa.esig.dss.signature.MultipleDocumentsSignatureService;
import eu.europa.esig.dss.spi.DSSUtils;
import eu.europa.esig.dss.validation.reports.Reports;
import org.apache.commons.codec.digest.DigestUtils;
import org.esupportail.esupsignature.dss.DssUtilsService;
import org.esupportail.esupsignature.dss.model.*;
import org.esupportail.esupsignature.entity.*;
import org.esupportail.esupsignature.exception.EsupSignatureException;
import org.esupportail.esupsignature.exception.EsupSignatureRuntimeException;
import org.esupportail.esupsignature.repository.NexuSignatureRepository;
import org.esupportail.esupsignature.repository.SignRequestRepository;
import org.esupportail.esupsignature.service.AuditTrailService;
import org.esupportail.esupsignature.service.DocumentService;
import org.esupportail.esupsignature.service.SignRequestService;
import org.esupportail.esupsignature.service.UserService;
import org.esupportail.esupsignature.service.utils.file.FileService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

@Service
public class NexuService {

	private static final Logger logger = LoggerFactory.getLogger(NexuService.class);

	private final SignService signService;
	private final SignRequestService signRequestService;
	private final DocumentService documentService;
	private final FileService fileService;
	private final UserService userService;
	private final SignRequestRepository signRequestRepository;
	private final NexuSignatureRepository nexuSignatureRepository;
	private final DssUtilsService dssUtilsService;
	private final AuditTrailService auditTrailService;

    public NexuService(SignService signService, SignRequestService signRequestService, DocumentService documentService, FileService fileService, UserService userService, SignRequestRepository signRequestRepository, NexuSignatureRepository nexuSignatureRepository, DssUtilsService dssUtilsService, AuditTrailService auditTrailService) {
        this.signService = signService;
        this.signRequestService = signRequestService;
        this.documentService = documentService;
        this.fileService = fileService;
        this.userService = userService;
        this.signRequestRepository = signRequestRepository;
        this.nexuSignatureRepository = nexuSignatureRepository;
        this.dssUtilsService = dssUtilsService;
        this.auditTrailService = auditTrailService;
    }

    @Transactional(readOnly = true)
    public List<String> getSourceFingerprints(Long signRequestId) throws IOException {
        List<String> fingerprints = new ArrayList<>();
        for (Document document : signRequestService.getToSignDocuments(signRequestId)) {
            try (InputStream input = document.getInputStream()) {
                fingerprints.add(document.getId() + "|" + document.getFileName() + "|" + DigestUtils.sha256Hex(input));
            }
        }
        return List.copyOf(fingerprints);
    }

	@SuppressWarnings({ "rawtypes", "unchecked" })
	@Transactional
	public ToBeSigned getDataToSign(Long id, String userEppn, AbstractSignatureForm signatureDocumentForm) throws DSSException, IOException {
		SignRequest signRequest = signRequestRepository.findById(id).orElseThrow();
		DocumentSignatureService service = signService.getDocumentSignatureService(signatureDocumentForm.getSignatureForm());
		AbstractSignatureParameters parameters = signService.getSignatureParameters(signRequest, userEppn, signatureDocumentForm);
		if (signatureDocumentForm instanceof SignatureMultipleDocumentsForm multipleDocumentsForm) {
			MultipleDocumentsSignatureService multipleDocumentsService = (MultipleDocumentsSignatureService) service;
			return multipleDocumentsService.getDataToSign(dssUtilsService.toDSSDocuments(multipleDocumentsForm.getDocumentsToSign()), parameters);
		}
		SignatureDocumentForm documentForm = (SignatureDocumentForm) signatureDocumentForm;
		return service.getDataToSign(dssUtilsService.toDSSDocument(documentForm.getDocumentToSign()), parameters);
	}

	@Transactional
	public void saveNexuSignature(Long id, AbstractSignatureForm abstractSignatureForm, String userEppn) throws IOException {
		User user = userService.getByEppn(userEppn);
		NexuSignature nexuSignature = new NexuSignature();
		nexuSignature.setSignRequest(signRequestRepository.findById(id).orElseThrow());
		nexuSignature.setSignatureValue(abstractSignatureForm.getSignatureValue());
		nexuSignature.setSigningDate(abstractSignatureForm.getSigningDate());
		nexuSignature.setCertificate(abstractSignatureForm.getCertificate());
		nexuSignature.setCertificateChain(abstractSignatureForm.getCertificateChain());
		nexuSignature.setSignatureForm(abstractSignatureForm.getSignatureForm());
        nexuSignature.setContainerType(abstractSignatureForm.getContainerType());
		nexuSignature.setDigestAlgorithm(abstractSignatureForm.getDigestAlgorithm());
		nexuSignature.setEncryptionAlgorithm(abstractSignatureForm.getEncryptionAlgorithm());
		nexuSignature.setSignatureLevel(abstractSignatureForm.getSignatureLevel());
		List<? extends MultipartFile> documents;
		if (abstractSignatureForm instanceof SignatureMultipleDocumentsForm multipleDocumentsForm) {
			documents = multipleDocumentsForm.getDocumentsToSign();
		} else {
			documents = List.of(((SignatureDocumentForm) abstractSignatureForm).getDocumentToSign());
		}
		for (MultipartFile document : documents) {
			try (InputStream input = document.getInputStream()) {
				nexuSignature.getDocumentToSign().add(documentService.createDocument(input, user, document.getOriginalFilename(), document.getContentType()));
			}
		}
		nexuSignatureRepository.save(nexuSignature);
    }

	@Transactional
	public AbstractSignatureForm getAbstractSignatureForm(Long signRequestId) {
		NexuSignature nexuSignature = nexuSignatureRepository.findBySignRequestId(signRequestId).stream().findFirst().orElseThrow();
		return getAbstractSignatureFormFromNexuSignature(nexuSignature);
	}

	private AbstractSignatureForm getAbstractSignatureFormFromNexuSignature(NexuSignature nexuSignature) {
		AbstractSignatureForm abstractSignatureForm;
		if(nexuSignature.getDocumentToSign().size() > 1) {
			SignatureMultipleDocumentsForm multipleDocumentsForm = new SignatureMultipleDocumentsForm();
			multipleDocumentsForm.setDocumentsToSign(nexuSignature.getDocumentToSign().stream()
					.sorted(Comparator.comparing(Document::getId))
					.map(Document::getMultipartFile)
					.toList());
			abstractSignatureForm = multipleDocumentsForm;
		} else {
			abstractSignatureForm = new SignatureDocumentForm();
			((SignatureDocumentForm) abstractSignatureForm).setDocumentToSign(nexuSignature.getDocumentToSign().get(0).getMultipartFile());
		}
		abstractSignatureForm.setSigningDate(nexuSignature.getSigningDate());
		abstractSignatureForm.setSignatureValue(nexuSignature.getSignatureValue() != null ? Arrays.copyOf(nexuSignature.getSignatureValue(), nexuSignature.getSignatureValue().length) : null);
		abstractSignatureForm.setCertificate(nexuSignature.getCertificate() != null ? Arrays.copyOf(nexuSignature.getCertificate(), nexuSignature.getCertificate().length) : null);
		abstractSignatureForm.setCertificateChain(nexuSignature.getCertificateChain() != null
				? nexuSignature.getCertificateChain().stream()
				.map(certificate -> certificate != null ? Arrays.copyOf(certificate, certificate.length) : null)
				.toList()
				: null);
		abstractSignatureForm.setSignatureForm(nexuSignature.getSignatureForm());
		abstractSignatureForm.setDigestAlgorithm(nexuSignature.getDigestAlgorithm());
		abstractSignatureForm.setEncryptionAlgorithm(nexuSignature.getEncryptionAlgorithm());
		abstractSignatureForm.setSignatureLevel(nexuSignature.getSignatureLevel());
        abstractSignatureForm.setContainerType(nexuSignature.getContainerType());
		return abstractSignatureForm;
	}

	@Transactional
	public AbstractSignatureForm getSignatureForm(Long signRequestId, String userEppn, Date date) throws IOException, EsupSignatureRuntimeException {
		SignRequest signRequest = signRequestRepository.findById(signRequestId).orElseThrow();
		List<Document> documentsToSign = signRequestService.getToSignDocuments(signRequest.getId());
		if (documentsToSign.size() == 1 && documentsToSign.get(0).isPdf() && signRequest.getSignRequestParams().size() > 1) {
			Reports reports = signService.validate(signRequest.getId());
			if (reports == null || reports.getDiagnosticData().getAllSignatures().isEmpty()) {
				Document document = documentsToSign.get(0);
				SignRequestParams lastSignRequestParams = signService.findLastSignRequestParams(signRequest);
				try (InputStream input = document.getInputStream()) {
					byte[] bytes = signRequestService.stampImagesOnFirstSign(signRequest, signRequest.getSignRequestParams(), userEppn, userEppn, input.readAllBytes(), date, null, lastSignRequestParams);
					document.setTransientInputStream(new ByteArrayInputStream(bytes));
				}
			}
		}
		AbstractSignatureForm signatureForm = signService.getAbstractSignatureForm(documentsToSign, signRequest);
		signatureForm.setSigningDate(date);
		return signatureForm;
	}

	@Transactional
	public SignDocumentResponse getSignDocumentResponse(Long signRequestId, SignResponse signResponse, AbstractSignatureForm abstractSignatureForm, String userEppn) throws EsupSignatureRuntimeException, EsupSignatureException {
		User user = userService.getByEppn(userEppn);
		SignRequest signRequest = signRequestRepository.findById(signRequestId).get();
		if(signRequest.getAuditTrail() == null) {
			signRequest.setAuditTrail(auditTrailService.create(signRequest.getToken(), signRequest.getBusinessLogVersion()));
		}
		SignDocumentResponse signedDocumentResponse;
		abstractSignatureForm.setSignatureValue(signResponse.getSignatureValue());
		try {
			Reports previousReports = signService.validate(signRequestId);
			Set<String> previousSignatureIds = previousReports != null && previousReports.getSimpleReport() != null
					? new LinkedHashSet<>(previousReports.getSimpleReport().getSignatureIdList()) : Set.of();
			Document signedFile = nexuSign(signRequest, userEppn, abstractSignatureForm);
			if(signedFile != null) {
				auditTrailService.createSignAuditStep(signRequest, userEppn, signedFile, signRequest.getViewedBy().contains(user), previousSignatureIds);
				auditTrailService.closeAuditTrail(signRequest.getToken(), signedFile, signedFile.getInputStream());
				signedDocumentResponse = new SignDocumentResponse();
				signedDocumentResponse.setUrlToDownload("download");
				return signedDocumentResponse;
			}
		} catch (IOException e) {
			throw new EsupSignatureRuntimeException("unable to sign" , e);
		}
		return null;
	}

	@Transactional
	public Document nexuSign(SignRequest signRequest, String userEppn, AbstractSignatureForm signatureDocumentForm) throws IOException, EsupSignatureException {
		logger.info(userEppn + " launch nexu signature for signRequest : " + signRequest.getId());
		DSSDocument dssDocument = signService.signDocument(signRequest.getId(), userEppn, signatureDocumentForm);
		InMemoryDocument signedDocument = new InMemoryDocument(DSSUtils.toByteArray(dssDocument), dssDocument.getName(), dssDocument.getMimeType());
		return documentService.addSignedFile(signRequest, signedDocument.openStream(), fileService.getNameOnly(signRequest.getTitle()) + "." + fileService.getExtension(signedDocument.getName()), Files.probeContentType(Path.of(dssDocument.getName())), userService.getByEppn(userEppn));
	}

}
