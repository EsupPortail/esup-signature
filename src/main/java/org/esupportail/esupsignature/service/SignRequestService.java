package org.esupportail.esupsignature.service;

import org.springframework.security.access.AccessDeniedException;
import jakarta.mail.MessagingException;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.zxing.WriterException;
import eu.europa.esig.dss.validation.reports.Reports;
import jakarta.annotation.PostConstruct;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.commons.io.IOUtils;
import org.apache.commons.lang3.BooleanUtils;
import org.esupportail.esupsignature.service.validation.DssSignatureValidationService;
import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.dto.mapper.LegacyBusinessActionMapper;
import org.esupportail.esupsignature.dto.validation.SimpleSignatureProof;
import org.esupportail.esupsignature.dto.page.user.signrequest.AttachmentValidationStateDto;
import org.esupportail.esupsignature.dto.projection.jpa.AttachmentProjectionDto;
import org.esupportail.esupsignature.dto.projection.jpa.DocumentProjectionDto;
import org.esupportail.esupsignature.dto.projection.jpa.SignRequestLightProjectionDto;
import org.esupportail.esupsignature.dto.projection.jpa.SignRequestTabProjectionDto;
import org.esupportail.esupsignature.dto.projection.jpa.SignRequestWorkflowProjectionDto;
import org.esupportail.esupsignature.dto.ws.RecipientWsDto;
import org.esupportail.esupsignature.dto.ws.RecipientsActionsWsDto;
import org.esupportail.esupsignature.dto.ws.SignRequestStepsWsDto;
import org.esupportail.esupsignature.entity.*;
import org.esupportail.esupsignature.entity.enums.*;
import org.esupportail.esupsignature.exception.*;
import org.esupportail.esupsignature.repository.NexuSignatureRepository;
import org.esupportail.esupsignature.repository.SignBookRepository;
import org.esupportail.esupsignature.repository.SignRequestRepository;
import org.esupportail.esupsignature.repository.WsAccessTokenRepository;
import org.esupportail.esupsignature.service.export.AuditReportService;
import org.esupportail.esupsignature.service.interfaces.fs.FsAccessFactoryService;
import org.esupportail.esupsignature.service.interfaces.fs.FsAccessService;
import org.esupportail.esupsignature.service.interfaces.fs.FsFile;
import org.esupportail.esupsignature.service.interfaces.prefill.PreFillService;
import org.esupportail.esupsignature.service.mail.MailService;
import org.esupportail.esupsignature.service.security.otp.OtpService;
import org.esupportail.esupsignature.service.utils.StepStatus;
import org.esupportail.esupsignature.service.utils.WebUtilsService;
import org.esupportail.esupsignature.service.utils.file.FileService;
import org.esupportail.esupsignature.service.utils.metric.CustomMetricsService;
import org.esupportail.esupsignature.service.utils.pdf.PdfParameters;
import org.esupportail.esupsignature.service.utils.pdf.PdfService;
import org.esupportail.esupsignature.service.utils.sign.SignService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * Service dédié à la gestion des demandes de signature (SignRequest).
 * Fournit des méthodes permettant de récupérer, analyser, et modifier les informations
 * liées aux demandes de signature, ainsi que de vérifier les droits des utilisateurs sur celles-ci.
 *
 * @author David Lemaignent
 */
@Service
@EnableConfigurationProperties(GlobalProperties.class)
public class SignRequestService {

	private static final Logger logger = LoggerFactory.getLogger(SignRequestService.class);
	private static final String LINK_ADDED_ACTION = "Ajout d'un lien";
	private static final String LINK_REMOVED_ACTION = "Suppression d'un lien";

	private final GlobalProperties globalProperties;
	private final TargetService targetService;
	private final WebUtilsService webUtilsService;
	private final SignRequestRepository signRequestRepository;
	private final ActionService actionService;
	private final PdfService pdfService;
	private final DocumentService documentService;
	private final CustomMetricsService customMetricsService;
	private final UserService userService;
	private final DataService dataService;
	private final CommentService commentService;
	private final MailService mailService;
	private final SignRequestCommentNotificationService signRequestCommentNotificationService;
	private final AuditTrailService auditTrailService;
	private final UserShareService userShareService;
	private final RecipientService recipientService;
	private final FsAccessFactoryService fsAccessFactoryService;
	private final WsAccessTokenRepository wsAccessTokenRepository;
	private final FileService fileService;
	private final PreFillService preFillService;
	private final LogService logService;
	private final SignRequestParamsService signRequestParamsService;
	private final DssSignatureValidationService validationService;
	private final ObjectMapper objectMapper;
	private final SignBookRepository signBookRepository;
	private final NexuSignatureRepository nexuSignatureRepository;
	private final OtpService otpService;
	private final SignService signService;
	private final MessageSource messageSource;
	private final AuditReportService auditReportService;

	public SignRequestService(GlobalProperties globalProperties, TargetService targetService, WebUtilsService webUtilsService, SignRequestRepository signRequestRepository, ActionService actionService, PdfService pdfService, DocumentService documentService, CustomMetricsService customMetricsService, UserService userService, DataService dataService, CommentService commentService, MailService mailService, AuditTrailService auditTrailService, UserShareService userShareService, RecipientService recipientService, FsAccessFactoryService fsAccessFactoryService, WsAccessTokenRepository wsAccessTokenRepository, FileService fileService, PreFillService preFillService, LogService logService, SignRequestParamsService signRequestParamsService, DssSignatureValidationService validationService, ObjectMapper objectMapper, SignBookRepository signBookRepository, NexuSignatureRepository nexuSignatureRepository, OtpService otpService, SignService signService, MessageSource messageSource, AuditReportService auditReportService, SignRequestCommentNotificationService signRequestCommentNotificationService) {
		this.globalProperties = globalProperties;
		this.targetService = targetService;
		this.webUtilsService = webUtilsService;
		this.signRequestRepository = signRequestRepository;
		this.actionService = actionService;
		this.pdfService = pdfService;
		this.documentService = documentService;
		this.customMetricsService = customMetricsService;
		this.userService = userService;
		this.dataService = dataService;
		this.commentService = commentService;
		this.mailService = mailService;
		this.signRequestCommentNotificationService = signRequestCommentNotificationService;
		this.auditTrailService = auditTrailService;
		this.userShareService = userShareService;
		this.recipientService = recipientService;
		this.fsAccessFactoryService = fsAccessFactoryService;
		this.wsAccessTokenRepository = wsAccessTokenRepository;
		this.fileService = fileService;
		this.preFillService = preFillService;
		this.logService = logService;
		this.signRequestParamsService = signRequestParamsService;
		this.validationService = validationService;
		this.objectMapper = objectMapper;
		this.signBookRepository = signBookRepository;
		this.nexuSignatureRepository = nexuSignatureRepository;
		this.otpService = otpService;
		this.signService = signService;
		this.auditReportService = auditReportService;
		this.messageSource = messageSource;
	}

	@PostConstruct
	public void initSignrequestMetrics() {
		customMetricsService.registerValue("esup-signature.signrequests", "new");
		customMetricsService.registerValue("esup-signature.signrequests", "signed");
	}

    @Transactional(readOnly = true)
    public SignRequestWorkflowProjectionDto getWorkflowContext(Long id) {
        return signRequestRepository.findWorkflowContextById(id);
    }

    @Transactional
    public void changeCurrentStepSignType(Long id, SignType signType) {
        SignRequest signRequest = getById(id);
        signRequest.getParentSignBook().getLiveWorkflow().getCurrentStep().setSignType(signType);
    }

	/**
	 * Récupère une instance de SignRequest en fonction de son identifiant unique.
	 *
	 * @param id l'identifiant unique de la demande de signature à récupérer
	 * @return l'objet SignRequest correspondant à l'identifiant spécifié,
	 *         ou null si aucun objet n'est trouvé
	 */
	public SignRequest getById(long id) {
		Optional<SignRequest> signRequest = signRequestRepository.findById(id);
		if(signRequest.isPresent()) {
			Data data = dataService.getBySignBook(signRequest.get().getParentSignBook());
			if (data != null) {
				signRequest.get().setData(data);
			}
			return signRequest.get();
		}
		return null;
	}

	public SignRequest getByIdWithShowContext(long id) {
		Optional<SignRequest> signRequest = signRequestRepository.findByIdWithShowContext(id);
		if(signRequest.isPresent()) {
			Data data = dataService.getBySignBook(signRequest.get().getParentSignBook());
			if (data != null) {
				signRequest.get().setData(data);
			}
			return signRequest.get();
		}
		return null;
	}

	@Transactional(readOnly = true)
	public List<String> getLinks(Long id) {
		return signRequestRepository.findLinksById(id);
	}

	@Transactional(readOnly = true)
	public List<DocumentProjectionDto> getOriginalDocumentProjections(Long signRequestId) {
		return signRequestRepository.findOriginalDocumentProjectionsById(signRequestId);
	}

	@Transactional(readOnly = true)
	public List<DocumentProjectionDto> getSignedDocumentProjections(Long signRequestId) {
		return signRequestRepository.findSignedDocumentProjectionsById(signRequestId);
	}

	@Transactional(readOnly = true)
	public List<DocumentProjectionDto> getDocumentsHistoryProjections(Long signRequestId) {
		return signRequestRepository.findDocumentsHistoryProjectionById(signRequestId).stream().toList();
	}

	@Transactional(readOnly = true)
	public List<AttachmentProjectionDto> getAttachmentProjections(Long signRequestId) {
		return signRequestRepository.findAttachmentProjectionsById(signRequestId);
	}

	@Transactional(readOnly = true)
	public List<SignRequestTabProjectionDto> getSignRequestTabProjections(Long signBookId, String userEppn) {
		return signRequestRepository.findTabProjectionsBySignBookId(signBookId, userEppn);
	}

	@Transactional(readOnly = true)
	public int countPendingBySignBookId(Long signBookId) {
		if (signBookId == null) {
			return 0;
		}
		return signRequestRepository.countPendingBySignBookId(signBookId);
	}

	@Transactional(readOnly = true)
	public Long getNextPendingIdBySignBookId(Long signBookId, Long signRequestId) {
		if (signBookId == null || signRequestId == null) {
			return null;
		}
		return signRequestRepository.findNextPendingIdBySignBookId(signBookId, signRequestId);
	}

	@Transactional(readOnly = true)
	public Long getFirstPendingIdBySignBookId(Long signBookId) {
		if (signBookId == null) {
			return null;
		}
		return signRequestRepository.findFirstPendingIdBySignBookId(signBookId);
	}

	@Transactional(readOnly = true)
	public Integer getOrderInSignBook(Long signBookId, Long signRequestId) {
		if (signBookId == null || signRequestId == null) {
			return null;
		}
		return signRequestRepository.findOrderBySignBookIdAndSignRequestId(signBookId, signRequestId);
	}

	@Transactional(readOnly = true)
	public List<SignRequestLightProjectionDto> getCloneSignRequestLightProjections(Long signRequestId) {
		return signRequestRepository.findCloneLightProjectionsBySignRequestId(signRequestId);
	}

	@Transactional
	public List<SignRequest> getSignRequests(long id) {
		return new ArrayList<>(getById(id).getParentSignBook().getSignRequests());
	}

	/**
	 * Récupère le statut associé à l'identifiant donné.
	 *
	 * @param id l'identifiant du SignRequest ou des Logs associés
	 * @return une chaîne de caractères représentant le statut du SignRequest si trouvé,
	 *         "fully-deleted" si des Logs existent pour cet identifiant mais aucun SignRequest correspondant,
	 *         ou null si rien n'est trouvé
	 */
	public String getStatus(long id) {
		SignRequest signRequest = getById(id);
		if (signRequest != null) {
			return signRequest.getStatus().name();
		} else {
			List<Log> logs = logService.getBySignRequest(id);
			if (!logs.isEmpty()) {
				return "fully-deleted";
			}
		}
		return null;
	}

	/**
	 * Récupère une demande de signature en fonction de son token.
	 *
	 * @param token le token utilisé pour rechercher une demande de signature
	 * @return un objet Optional contenant la demande de signature si elle existe, sinon un Optional vide
	 */
	public Optional<SignRequest> getSignRequestByToken(String token) {
		return signRequestRepository.findByToken(token);
	}

	/**
	 * Détermine si une requête de signature est éditable par l'utilisateur spécifié.
	 *
	 * Une requête de signature est considérée comme éditable si elle respecte les critères suivants :
	 * 1. Elle n'est pas supprimée, a un statut "pending" (en attente), et :
	 *    - L'utilisateur n'est pas de type "externe" ou,
	 *    - Le workflow associé permet l'édition pour les utilisateurs externes ou,
	 *    - Si aucun workflow n'est défini, les propriétés globales permettent l'édition pour les utilisateurs externes.
	 * 2. L'utilisateur est impliqué dans les destinataires, ou a créé la requête, ou est un viewer du dossier de signatures.
	 * 3. Alternativement, une requête en statut "draft" (brouillon) est éditable par son créateur.
	 *
	 * @param id Identifiant unique de la requête de signature à vérifier.
	 * @param userEppn Identifiant eppn de l'utilisateur pour lequel vérifier les droits d'édition.
	 * @return true si la requête est éditable par l'utilisateur, false sinon.
	 */
	@Transactional
	public boolean isEditable(long id, String userEppn) {
		SignRequest signRequest = getById(id);
		if (signRequest.hasExpired()) return false;
		User user = userService.getByEppn(userEppn);
		SignBook signBook = signRequest.getParentSignBook();
		boolean editablePending = !signRequest.getDeleted()
				&& signRequest.getStatus().equals(SignRequestStatus.pending)
				&& (!user.getUserType().equals(UserType.external)
				|| (signBook.getLiveWorkflow().getWorkflow() != null && signBook.getLiveWorkflow().getWorkflow().getExternalCanEdit())
				|| (signBook.getLiveWorkflow().getWorkflow() == null && globalProperties.getExternalCanEdit()))
				&& (isUserInRecipients(signRequest, userEppn)
				|| signRequest.getCreateBy().getEppn().equals(userEppn)
				|| signBook.getViewers().contains(user));
		boolean editableDraft = signRequest.getStatus().equals(SignRequestStatus.draft)
				&& signRequest.getCreateBy().getEppn().equals(user.getEppn());
		return editablePending || editableDraft;
	}

    @Transactional(readOnly = true)
    public boolean canUnsubscribe(Long id, String userEppn) {
        SignRequest signRequest = getById(id);
        if (signRequest == null || userEppn == null) {
            return false;
        }
        SignBook signBook = signRequest.getParentSignBook();
        return signBook.getViewers().stream().anyMatch(user -> userEppn.equals(user.getEppn()))
                && !userEppn.equals(signBook.getCreateBy().getEppn())
                && !userEppn.equals(signBook.getInitiateBy().getEppn())
                && signBook.getSignRequests().stream().noneMatch(request ->
                    userEppn.equals(request.getCreateBy().getEppn())
                    || userEppn.equals(request.getInitiateBy().getEppn())
                    || isUserInRecipients(request, userEppn))
                && (signBook.getLiveWorkflow() == null || signBook.getLiveWorkflow().getLiveWorkflowSteps().stream()
                    .flatMap(step -> step.getRecipients().stream())
                    .noneMatch(recipient -> userEppn.equals(recipient.getUser().getEppn())));
    }

    @Transactional
    public void unsubscribe(Long id, String userEppn) {
        if (!canUnsubscribe(id, userEppn)) {
            throw new AccessDeniedException("Access denied");
        }
        SignBook signBook = getById(id).getParentSignBook();
        signBook.getViewers().removeIf(user -> userEppn.equals(user.getEppn()));
        signBook.getTeam().removeIf(user -> userEppn.equals(user.getEppn()));
    }

	/**
	 * Vérifie si un utilisateur est présent dans la liste des destinataires d'une demande de signature.
	 *
	 * @param signRequest l'objet SignRequest représentant la demande de signature
	 * @param userEppn l'identifiant EPPN de l'utilisateur à vérifier
	 * @return true si l'utilisateur est présent dans la liste des destinataires, sinon false
	 */
	public boolean isUserInRecipients(SignRequest signRequest, String userEppn) {
		boolean isInRecipients = false;
		Set<Recipient> recipients = signRequest.getRecipientHasSigned().keySet();
		for(Recipient recipient : recipients) {
			if (recipient.getUser().getEppn().equals(userEppn)) {
				isInRecipients = true;
				break;
			}
		}
		return isInRecipients;
	}

	/**
	 * Récupère la liste des documents à signer ou signés associés à une demande de signature.
	 * Si des documents signés existent, retourne le dernier document signé.
	 * Sinon, retourne tous les documents originaux de la demande.
	 *
	 * @param signRequestId l'identifiant de la demande de signature
	 * @return une liste des documents à signer ou déjà signés
	 */
	@Transactional
	public List<Document> getToSignDocuments(Long signRequestId) {
		SignRequest signRequest = signRequestRepository.findById(signRequestId).get();
		List<Document> documents = new ArrayList<>();
		if(signRequest.getSignedDocuments() != null && !signRequest.getSignedDocuments().isEmpty()) {
			documents.add(signRequest.getLastSignedDocument());
		} else {
			documents.addAll(signRequest.getOriginalDocuments());
		}
		return documents;
	}

	/**
	 * Signe une requête de signature en tenant compte de divers paramètres tels que l'utilisateur,
	 * les documents à signer, et les informations de formulaire.
	 *
	 * @param signRequest L'objet représentant la requête de signature à traiter.
	 * @param password Le mot de passe de l'utilisateur nécessaire pour effectuer la signature.
	 * @param signWith Le type d'élément utilisé pour effectuer la signature (image, certificat, etc.).
	 * @param data Les données associées à la signature, incluant des informations de formulaire.
	 * @param formDataMap Une carte représentant les données des champs de formulaire à remplir ou à valider.
	 * @param userEppn L'identifiant de l'utilisateur effectuant la signature.
	 * @param authUserEppn L'identifiant de l'utilisateur authentifié utilisé pour des cas spécifiques de délégation ou de partage.
	 * @param userShareId L'identifiant d'un partage utilisateur si applicable, pour déterminer si une délégation est utilisée.
	 * @param comment Un commentaire libre que l'utilisateur peut ajouter à l'action de signature.
	 * @return Le statut de l'étape courante après la signature, incluant des informations sur l'état de la progression dans le processus.
	 * @throws EsupSignatureRuntimeException En cas d'erreur critique lors de la signature ou de la génération de métadonnées.
	 * @throws IOException En cas de problème lors de la lecture ou de l'écriture de contenu lié aux documents.
	 */
	@Transactional
	public StepStatus sign(SignRequest signRequest, String password, String signWith, String sealCertificat, Data data, Map<String, String> formDataMap, String userEppn, String authUserEppn, Long userShareId, String comment, boolean keepSignFields) throws EsupSignatureRuntimeException, IOException {
		signRequestParamsService.applyForcedSignatureParams(signRequest);
		User user = userService.getByEppn(userEppn);
		if(signRequest.getAuditTrail() == null) {
			signRequest.setAuditTrail(auditTrailService.create(signRequest.getToken(), signRequest.getBusinessLogVersion()));
		}
		boolean isViewed = signRequest.getViewedBy().contains(user);
		StepStatus stepStatus;
		Date date = new Date();
		List<Log> lastSignLogs = new ArrayList<>();
		User signerUser = user;
		if(!userEppn.equals(authUserEppn)) {
			UserShare userShare = userShareService.getSigningShare(userEppn, authUserEppn, signRequest.getParentSignBook(), userShareId);
			if (userShare.getUser().getEppn().equals(userEppn) && userShare.getSignWithOwnSign() != null && userShare.getSignWithOwnSign()) {
				signerUser = userService.getByEppn(authUserEppn);
			}
		}
		List<Document> toSignDocuments = getToSignDocuments(signRequest.getId());
		boolean singlePdf = toSignDocuments.size() == 1 && toSignDocuments.get(0).isPdf();
		SignType signType = signRequest.getCurrentSignType();
		byte[] filledInputStream;
		Form form = null;
		boolean hasAssociatedForm = data != null && data.getForm() != null;
		boolean preservePdfForm = hasAssociatedForm
				|| (signRequest.getData() != null && signRequest.getData().getForm() != null);
		if(!isNextWorkFlowStep(signRequest.getParentSignBook())) {
			if(hasAssociatedForm) {
				form = data.getForm();
				for (Field field : form.getFields()) {
					if ("default".equals(field.getExtValueServiceName()) && "system".equals(field.getExtValueType())) {
						if (field.getExtValueReturn().equals("id")) {
							data.getDatas().put(field.getName(), signRequest.getToken());
							formDataMap.put(field.getName(), signRequest.getToken());
						}
					}
				}
			}
			}
			byte[] bytes = toSignDocuments.get(0).getInputStream().readAllBytes();
			Reports reports;
			if (singlePdf) {
				reports = validationService.validatePdf(new ByteArrayInputStream(bytes));
			} else {
				reports = validationService.validate(new ByteArrayInputStream(bytes), null);
			}
			boolean hasSimpleSignatureProof = singlePdf
					&& !pdfService.readSimpleSignatureProofs(bytes).isEmpty();
			boolean fillPdfForm = formDataMap != null && !formDataMap.isEmpty()
					&& singlePdf && reports != null && reports.getSimpleReport() != null
					&& reports.getSimpleReport().getSignatureIdList().isEmpty()
					&& (!hasSimpleSignatureProof || hasAssociatedForm);
			boolean simpleImageSignature = signWith == null || SignWith.valueOf(signWith).equals(SignWith.imageStamp);
			boolean incrementalFormFill = fillPdfForm && hasAssociatedForm && simpleImageSignature;
			if (fillPdfForm && !incrementalFormFill) {
				filledInputStream = pdfService.fill(toSignDocuments.get(0).getInputStream(), formDataMap, isStepAllSignDone(signRequest.getParentSignBook()), form);
			} else {
				filledInputStream = bytes;
			}
		if(singlePdf && !isMoreWorkflowStep(signRequest.getParentSignBook()) && !keepSignFields
				&& !hasSimpleSignatureProof && !preservePdfForm) {
			filledInputStream = pdfService.normalizePDF(filledInputStream, signRequest.getSignRequestParams().stream().anyMatch(srp -> srp.getRotate().equals(0)), true);
		}
		boolean visual = true;
		if(simpleImageSignature) {
			byte[] signedInputStream = filledInputStream;
			String fileName = toSignDocuments.get(0).getFileName();
			// Convertir avant le calque et la preuve : toute réécriture ultérieure invaliderait leur empreinte.
			if (singlePdf && !hasSimpleSignatureProof && !preservePdfForm
					&& reports != null && reports.getSimpleReport() != null
					&& reports.getSimpleReport().getSignatureIdList().isEmpty()
					&& BooleanUtils.isTrue(signRequest.getParentSignBook().getLiveWorkflow().getCurrentStep().getConvertToPDFA())) {
				signedInputStream = pdfService.convertToPDFA(pdfService.writeMetadatas(signedInputStream, fileName, signRequest, lastSignLogs));
			}
			if(signType.equals(SignType.hiddenVisa)) visual = false;
			if(signRequest.getSignRequestParams().isEmpty() && visual) {
				throw new EsupSignatureRuntimeException("Il faut apposer au moins un élément visuel");
			}
			String actionId = UUID.randomUUID().toString();
			String ocgName = getCurrentActionLayerId(signRequest, userEppn, actionId);
			int nbSign = 0;
			LiveWorkflowStep currentStep = signRequest.getParentSignBook().getLiveWorkflow().getCurrentStep();
			boolean multipleSignatureImagesAllowed = currentStep.allowsMultipleSignatureImages();
			if (singlePdf && visual) {
				List<SignRequestParams> paramsToStamp = new ArrayList<>();
				List<SignRequestParams> signatureParams = new ArrayList<>();
				List<SignRequestParams> annotationParams = new ArrayList<>();
				for(SignRequestParams signRequestParams : signRequest.getSignRequestParams()) {
					if((signRequestParams.getSignImageNumber() < 0 || StringUtils.hasText(signRequestParams.getTextPart())) && (multipleSignatureImagesAllowed || currentStep.getSingleSignWithAnnotation())) {
						paramsToStamp.add(signRequestParams);
						annotationParams.add(signRequestParams);
					} else if(signRequestParams.getSignImageNumber() >= 0 && !StringUtils.hasText(signRequestParams.getTextPart()) && (multipleSignatureImagesAllowed || nbSign == 0)) {
						paramsToStamp.add(signRequestParams);
						signatureParams.add(signRequestParams);
						nbSign++;
					}
				}
				if (!paramsToStamp.isEmpty() || incrementalFormFill) {
					String proofId = null;
					if (!signatureParams.isEmpty()) {
						proofId = actionId;
					}
					String issuer = proofId != null ? getSimpleSignatureProofIssuer() : null;
					Map<String, String> actionFormDatas = incrementalFormFill ? formDataMap : Map.of();
					Form actionForm = hasAssociatedForm ? data.getForm() : null;
					byte[] signedRevision = pdfService.stampImagesAndFillFormIncrementally(signedInputStream, signRequest,
							paramsToStamp, signerUser, date, userService.getRoles(userEppn).contains("ROLE_OTP"),
							ocgName, proofId, issuer, actionFormDatas, actionForm);
					for (SignRequestParams annotationParam : annotationParams) {
						lastSignLogs.add(updateStatus(signRequest.getId(), signRequest.getStatus(),
								BusinessActionType.DOCUMENT_ANNOTATED, "Ajout d'un élément", null, "SUCCESS",
								annotationParam.getSignPageNumber(), annotationParam.getxPos(), annotationParam.getyPos(),
								signRequest.getParentSignBook().getLiveWorkflow().getCurrentStepNumber(), userEppn, authUserEppn));
						auditTrailService.addAuditStep(signRequest.getToken(), userEppn, "Ajout d'un élément",
								"Pas de timestamp", "", "", date, isViewed, annotationParam.getSignPageNumber(),
								annotationParam.getxPos(), annotationParam.getyPos());
					}
					if (!signatureParams.isEmpty()) {
						SimpleSignatureProof proof = createSimpleSignatureProof(proofId, issuer, signedRevision, date);
						signedInputStream = pdfService.appendSimpleSignatureProof(signedRevision, proof);
						SignRequestParams position = signatureParams.get(0);
						auditTrailService.createSimpleSignAuditStep(signRequest, userEppn, date, isViewed,
								position.getSignPageNumber(), position.getxPos(), position.getyPos(), proof);
					} else {
						signedInputStream = signedRevision;
					}
				}
			} else {
				auditTrailService.addAuditStep(signRequest.getToken(), userEppn, "Visa", "Pas de timestamp", "", "", date, isViewed, null, null, null);
			}

			byte[] signedBytes = signedInputStream;
			stepStatus = applyEndOfSignRules(signRequest.getId(), userEppn, authUserEppn, signType, comment);
			if (toSignDocuments.size() == 1) {
				Document lastSignedDoc = signRequest.getLastSignedDocument();
				if (lastSignedDoc != null) {
					signRequest.getSignedDocuments().remove(lastSignedDoc);
					documentService.delete(lastSignedDoc);
				}
				documentService.addSignedFile(signRequest, new ByteArrayInputStream(signedBytes), signRequest.getTitle() + "." + fileService.getExtension(toSignDocuments.get(0).getFileName()), toSignDocuments.get(0).getContentType(), user);
			}
		} else {
			SignRequestParams lastSignRequestParams = signService.findLastSignRequestParams(signRequest);
			reports = validationService.validate(getToValidateFile(signRequest.getId()), null);
			if (singlePdf
					&& (reports == null || reports.getDiagnosticData().getAllSignatures().isEmpty())) {
				filledInputStream = stampImagesOnFirstSign(signRequest, signRequest.getSignRequestParams(), userEppn, authUserEppn, filledInputStream, date, lastSignLogs, lastSignRequestParams);
			}
			if (singlePdf && lastSignRequestParams != null) {
				signRequestParamsService.copySignRequestParams(signRequest.getId(), Collections.singletonList(lastSignRequestParams));
				toSignDocuments.get(0).setTransientInputStream(new ByteArrayInputStream(filledInputStream));
			}
			Set<String> previousSignatureIds = reports != null && reports.getSimpleReport() != null
					? new LinkedHashSet<>(reports.getSimpleReport().getSignatureIdList()) : Set.of();
			Document signedDocument = signService.sign(toSignDocuments, signRequest, signerUser, password, signWith, sealCertificat, lastSignRequestParams);
			auditTrailService.createSignAuditStep(signRequest, userEppn, signedDocument, isViewed, previousSignatureIds);
			stepStatus = applyEndOfSignRules(signRequest.getId(), userEppn, authUserEppn, SignType.signature, comment);

		}
		customMetricsService.incValue("esup-signature.signrequests", "signed");
		return stepStatus;
	}


	/**
	 * Ajoute des images aux emplacements spécifiés lors de la première signature d'une demande.
	 *
	 * @param signRequest La demande de signature contenant les informations nécessaires au processus.
	 * @param signRequestParamses Liste des paramètres de signature définissant les emplacements et options des signatures.
	 * @param userEppn L'identifiant eppn de l'utilisateur effectuant la demande de signature.
	 * @param authUserEppn L'identifiant eppn de l'utilisateur authentifié actuellement.
	 * @param filledInputStream Le tableau d'octets représentant le flux PDF déjà rempli et modifiable.
	 * @param date La date actuelle pour l'horodatage du processus de signature.
	 * @param lastSignLogs Liste des journaux des opérations de signature précédentes, si disponible.
	 * @param lastSignRequestParams Le dernier paramètre de signature utilisé dans le processus, permettant d'éviter des doublons.
	 * @return Le flux PDF représenté comme un tableau d'octets, contenant les images supplémentaires insérées.
	 */
	public byte[] stampImagesOnFirstSign(SignRequest signRequest, List<SignRequestParams> signRequestParamses, String userEppn, String authUserEppn, byte[] filledInputStream, Date date, List<Log> lastSignLogs, SignRequestParams lastSignRequestParams) {
		User signerUser = userService.getByEppn(userEppn);
		boolean isViewed = signRequest.getViewedBy().contains(signerUser);
		String ocgName = getCurrentActionLayerId(signRequest, userEppn, UUID.randomUUID().toString());
		boolean preserveIncrementalHistory = !pdfService.readSimpleSignatureProofs(filledInputStream).isEmpty();
		if (preserveIncrementalHistory) {
			logger.debug("Preuve de signature simple détectée avant signature PAdES ; ajout des visuels en sauvegarde incrémentale");
		}
		if (signRequestParamses.size() > 1) {
			for (SignRequestParams signRequestParams : signRequestParamses) {
				if(signRequestParams.equals(lastSignRequestParams)) continue;
				if (preserveIncrementalHistory) {
					filledInputStream = pdfService.stampImageIncrementally(filledInputStream, signRequest,
							signRequestParams, 1, signerUser, date,
							userService.getRoles(userEppn).contains("ROLE_OTP"), true, ocgName);
				} else {
					filledInputStream = pdfService.stampImage(filledInputStream, signRequest, signRequestParams,
							1, signerUser, date, userService.getRoles(userEppn).contains("ROLE_OTP"), true, ocgName);
				}
				Log log = updateStatus(signRequest.getId(), signRequest.getStatus(), BusinessActionType.DOCUMENT_ANNOTATED, "Ajout d'un élément", null, "SUCCESS", signRequestParams.getSignPageNumber(), signRequestParams.getxPos(), signRequestParams.getyPos(), signRequest.getParentSignBook().getLiveWorkflow().getCurrentStepNumber(), userEppn, authUserEppn);
				if(lastSignLogs != null) {
					lastSignLogs.add(log);
				}
				auditTrailService.addAuditStep(signRequest.getToken(), userEppn, "Ajout d'un élément", "Pas de timestamp", "", "", date, isViewed, signRequestParams.getSignPageNumber(), signRequestParams.getxPos(), signRequestParams.getyPos());
			}
		}
		return filledInputStream;
	}

	private String getCurrentActionLayerId(SignRequest signRequest, String userEppn, String actionId) {
		LiveWorkflowStep currentStep;
		if (signRequest.getParentSignBook() != null
				&& signRequest.getParentSignBook().getLiveWorkflow() != null) {
			currentStep = signRequest.getParentSignBook().getLiveWorkflow().getCurrentStep();
		} else {
			currentStep = null;
		}
		if (currentStep == null || currentStep.getId() == null) {
			throw new EsupSignatureRuntimeException("Impossible de déterminer l'identifiant de calque pour l'étape courante");
		}
		Set<Long> recipientIds = signRequest.getSignRequestParams().stream()
		        .map(SignRequestParams::getRecipientId).filter(Objects::nonNull)
		        .collect(Collectors.toCollection(LinkedHashSet::new));
		if (recipientIds.isEmpty()) {
		    currentStep.getRecipients().stream()
		            .filter(recipient -> recipient.getUser().getEppn().equals(userEppn))
		            .map(Recipient::getId).forEach(recipientIds::add);
		}
		if (recipientIds.isEmpty() && !currentStep.getRecipients().isEmpty()) {
		    recipientIds.add(currentStep.getRecipients().get(0).getId());
		}
		String recipients = recipientIds.stream().map(String::valueOf).collect(Collectors.joining("-"));
		return "layer_" + currentStep.getId() + "_recipients_" + recipients + "_action_" + actionId;
	}

	private SimpleSignatureProof createSimpleSignatureProof(String proofId, String issuer,
														 byte[] signedRevision, Date date) throws IOException {
		SimpleSignatureProof proof = new SimpleSignatureProof();
		proof.setProofVersion(1);
		proof.setProofId(proofId);
		proof.setIssuer(issuer);
		proof.setDigestAlgorithm("SHA3-256");
		proof.setDigestScope("SIGNED_REVISION");
		proof.setRevisionLength((long) signedRevision.length);
		proof.setDocumentDigest(fileService.getFileChecksum(new ByteArrayInputStream(signedRevision)));
		proof.setCreatedAt(date);
		return proof;
	}

	private String getSimpleSignatureProofIssuer() {
		String rootUrl = globalProperties.getRootUrl();
		if (!StringUtils.hasText(rootUrl)) {
			throw new EsupSignatureRuntimeException("L'URL racine de l'instance est requise pour créer une preuve de signature simple");
		}
		return rootUrl.replaceAll("/+$", "");
	}

	/**
	 * Applique les règles de fin de signature pour une demande de signature donnée. La méthode gère les mises à jour
	 * des statuts de la requête, les commentaires, la validation des destinataires, ainsi que les étapes du flux de travail.
	 *
	 * @param signRequestId Identifiant de la requête de signature à traiter.
	 * @param userEppn EPPN (eduPersonPrincipalName) de l'utilisateur effectuant l'action.
	 * @param authUserEppn EPPN de l'utilisateur authentifié.
	 * @param signType Type de signature (Visa, Signature, etc.).
	 * @param comment Commentaire à ajouter à la requête de signature.
	 * @return Le statut final de l'étape (StepStatus) après application des règles : completed, last_end ou not_completed.
	 * @throws EsupSignatureRuntimeException Exception levée en cas d'erreur pendant le traitement.
	 */
	@Transactional
	public StepStatus applyEndOfSignRules(Long signRequestId, String userEppn, String authUserEppn, SignType signType, String comment) throws EsupSignatureRuntimeException {
		SignRequest signRequest = getById(signRequestId);
		if (signType.equals(SignType.visa) || signType.equals(SignType.hiddenVisa)) {
			if(comment != null && !comment.isEmpty()) {
				commentService.create(signRequest.getId(), comment, 0, 0, 0, null, true, null, userEppn);
			}
			updateStatus(signRequest.getId(), SignRequestStatus.checked, BusinessActionType.VISA_APPLIED, "Visa",  comment, "SUCCESS", null, null, null, signRequest.getParentSignBook().getLiveWorkflow().getCurrentStepNumber(), userEppn, authUserEppn);
		} else {
			if(comment != null && !comment.isEmpty()) {
				commentService.create(signRequest.getId(), comment, 0, 0, 0, null,true, null, userEppn);
			}
			updateStatus(signRequest.getId(), SignRequestStatus.signed, BusinessActionType.SIGNATURE_APPLIED, "Signature", comment, "SUCCESS", null, null, null, signRequest.getParentSignBook().getLiveWorkflow().getCurrentStepNumber(), userEppn, authUserEppn);
		}
		if (recipientService.validateRecipient(signRequest, userEppn)) {
			signRequest.getParentSignBook().markUpdated(new Date());
		}
		deleteDraftDatas(signRequest, userEppn);
		if (isSignRequestStepCompleted(signRequest)) {
			for (Recipient recipient : signRequest.getParentSignBook().getLiveWorkflow().getCurrentStep().getRecipients()) {
				recipient.getDataDrafts().removeIf(draft -> Objects.equals(draft.getSignRequest().getId(), signRequestId));
			}
			if (isMoreWorkflowStep(signRequest.getParentSignBook())) {
				String action = messageSource.getMessage(BusinessActionType.STEP_COMPLETED.getMessageKey(), null, LocaleContextHolder.getLocale());
				updateStatus(signRequest.getId(), SignRequestStatus.completed, BusinessActionType.STEP_COMPLETED,
						action, null, "SUCCESS", null, null, null,
						signRequest.getParentSignBook().getLiveWorkflow().getCurrentStepNumber(), userEppn, authUserEppn);
			} else {
				completeSignRequests(Collections.singletonList(signRequest), authUserEppn);
			}
			if (isCurrentStepCompleted(signRequest)) {
				for (Recipient recipient : signRequest.getRecipientHasSigned().keySet()) {
					recipient.setSigned(!signRequest.getRecipientHasSigned().get(recipient).getActionType().equals(ActionType.none));
				}
				if (nextWorkFlowStep(signRequest.getParentSignBook())) {
					return StepStatus.completed;
				} else {
					return StepStatus.last_end;
				}
			}
		} else {
			updateStatus(signRequest.getId(), SignRequestStatus.pending, BusinessActionType.STEP_CHANGED, "Demande incomplète", null, "SUCCESS", null, null, null, null,  userEppn, authUserEppn);
		}
		return StepStatus.not_completed;
	}

	/**
	 * Retourne le nombre de SignBooks suivis par un utilisateur spécifique.
	 *
	 * @param userEppn l'identifiant unique de l'utilisateur (EPPN) pour lequel le compte des SignBooks suivis est calculé.
	 * @return le nombre total de SignBooks où l'utilisateur identifié par userEppn est un spectateur.
	 */
	public Long nbFollowedByMe(String userEppn) {
		return signBookRepository.countByViewersContaining(userEppn);
	}

	/**
	 * Récupère la liste des demandes de signature à signer pour un utilisateur donné.
	 *
	 * @param userEppn l'identifiant unique (EPPN) de l'utilisateur pour lequel les demandes de signature doivent être récupérées
	 * @return une liste de SignRequest contenant toutes les demandes de signature à signer, triées par date de création dans un ordre décroissant
	 */
	@Transactional
	public List<SignRequest> getToSignRequests(String userEppn) {
		User user = userService.getByEppn(userEppn);
		List<SignRequest> signRequestsToSign = signBookRepository.findToSign(user, null, null, null, new Date(0), new Date(), Pageable.unpaged()).getContent()
				.stream().map(SignBook::getSignRequests).flatMap(Collection::stream).collect(Collectors.toList());
		signRequestsToSign = signRequestsToSign.stream().sorted(Comparator.comparing(SignRequest::getCreateDate).reversed()).collect(Collectors.toList());
		return  signRequestsToSign;
	}

	/**
	 * Crée une nouvelle requête de signature et l'associe à un SignBook.
	 *
	 * @param name le nom de la requête de signature. Peut être nul ou vide, auquel cas un nom généré automatiquement sera utilisé.
	 * @param signBook l'objet SignBook auquel la requête de signature doit être associée.
	 * @param userEppn l'identifiant unique EPPN de l'utilisateur créant la requête.
	 * @param authUserEppn l'identifiant unique EPPN de l'utilisateur authentifié.
	 * @return Une instance de SignRequest représentant la nouvelle requête de signature créée.
	 */
	@Transactional
	public SignRequest createSignRequest(String name, SignBook signBook, String userEppn, String authUserEppn) {
		String token = UUID.randomUUID().toString();
		while (signRequestRepository.findByToken(token).isPresent()) {
			token = UUID.randomUUID().toString();
		}
		User user = userService.getByEppn(userEppn);
		SignRequest signRequest = new SignRequest();
		signRequest.setBusinessLogVersion(SignRequest.CURRENT_BUSINESS_LOG_VERSION);
		if(name == null || name.isEmpty()) {
			if (signBook.getSignRequests().isEmpty()) {
				signRequest.setTitle(signBook.getSubject());
			} else {
				signRequest.setTitle(signBook.getSubject() + "_" + signBook.getSignRequests().size());
			}
		} else {
			signRequest.setTitle(name);
		}
		signRequest.setToken(token);
		signRequest.setCreateBy(user);
		signRequest.setInitiateBy(userService.getByEppn(authUserEppn));
		signRequest.setCreateDate(new Date());
		signRequest.setParentSignBook(signBook);
		signRequest.setStatus(SignRequestStatus.draft);
		signRequestRepository.save(signRequest);
		signBook.getSignRequests().add(signRequest);
		updateStatus(signRequest.getId(), SignRequestStatus.draft, BusinessActionType.REQUEST_CREATED, "Création de la demande " + signBook.getId(), null, "SUCCESS", null, null, null, null, userEppn, authUserEppn);
		return signRequest;
	}

	/**
	 * Ajoute des documents à une demande de signature.
	 *
	 * @param signRequest La demande de signature à laquelle les documents doivent être ajoutés.
	 * @param scanSignatureFields Indique si les champs de signature doivent être scannés dans le document.
	 * @param docNumber Numéro de document pour l'indexation.
	 * @param signRequestParamses Liste des paramètres de champ de signature.
	 * @param multipartFiles Liste des fichiers à ajouter sous forme de fichiers multipart.
	 * @throws EsupSignatureIOException Si une erreur survient lors de l'ajout ou de la conversion des fichiers.
	 */
	@Transactional
	public List<Document> addDocsToSignRequest(SignRequest signRequest, boolean scanSignatureFields, boolean orderSignsByName, int docNumber, List<SignRequestParams> signRequestParamses, String signRequestParamsDetectionPattern, boolean keepSignFields, MultipartFile... multipartFiles) throws EsupSignatureIOException {
		if(signRequest.getParentSignBook().getLiveWorkflow().getWorkflow() != null && StringUtils.hasText(signRequest.getParentSignBook().getLiveWorkflow().getWorkflow().getSignRequestParamsDetectionPattern()) && !StringUtils.hasText(signRequestParamsDetectionPattern)) {
			signRequestParamsDetectionPattern = signRequest.getParentSignBook().getLiveWorkflow().getWorkflow().getSignRequestParamsDetectionPattern();
		}
		List<Document> createdDocuments = new ArrayList<>();
		for(MultipartFile multipartFile : multipartFiles) {
			try {
				byte[] bytes = multipartFile.getInputStream().readAllBytes();
				String contentType = multipartFile.getContentType();
				String pdfaCheck = null;
				InputStream inputStream = new ByteArrayInputStream(bytes);
				if (bytes.length > 0) {
					if(multipartFiles.length == 1 && "application/pdf".equals(contentType) && (scanSignatureFields || StringUtils.hasText(signRequestParamsDetectionPattern))) {
						boolean preserveIncrementalHistory = !pdfService.readSimpleSignatureProofs(bytes).isEmpty();
						if(!keepSignFields && !preserveIncrementalHistory) {
							bytes = pdfService.normalizePDF(bytes, true, false);
						}
						pdfaCheck = smallCheckPDFA(bytes);
						List<SignRequestParams> toAddSignRequestParams = new ArrayList<>();
						if(signRequestParamses.isEmpty()) {
							ByteArrayOutputStream outputStream;
							if (preserveIncrementalHistory) {
								outputStream = null;
							} else {
								outputStream = new ByteArrayOutputStream();
							}
							toAddSignRequestParams = signRequestParamsService.scanSignatureFields(new ByteArrayInputStream(bytes), outputStream, docNumber, signRequestParamsDetectionPattern, true, orderSignsByName);
							if (outputStream != null) {
								bytes = outputStream.toByteArray();
							}
							} else {
								for (SignRequestParams signRequestParams : signRequestParamses) {
									toAddSignRequestParams.add(createSignRequestParamsForDocument(signRequestParams));
								}
							}
							signRequest.getSignRequestParams().addAll(toAddSignRequestParams);
							Reports reports = validationService.validatePdf(new ByteArrayInputStream(bytes));
							if (preserveIncrementalHistory) {
								inputStream = new ByteArrayInputStream(bytes);
							} else if(reports != null && reports.getSimpleReport() != null && reports.getSimpleReport().getSignatureIdList().isEmpty()) {
								inputStream = pdfService.removeSignField(new ByteArrayInputStream(bytes), signRequest.getParentSignBook().getLiveWorkflow().getWorkflow(), keepSignFields);
							}
					} else if(multipartFiles.length == 1 && contentType != null && contentType.contains("image")){
						bytes = pdfService.jpegToPdf(multipartFile.getInputStream(), multipartFile.getName()).readAllBytes();
						contentType = "application/pdf";
						inputStream = new ByteArrayInputStream(bytes);
					}
					Document document = documentService.createDocument(inputStream, signRequest.getCreateBy(), multipartFile.getOriginalFilename(), contentType);
					document.setPdfaCheck(pdfaCheck);
					signRequest.getOriginalDocuments().add(document);
					document.setParentId(signRequest.getId());
					createdDocuments.add(document);
				} else {
					logger.warn("file size is 0");
					throw new EsupSignatureIOException("Erreur lors de l'ajout des fichiers");
				}
			} catch (IOException e) {
				logger.warn("error on adding files", e);
				throw new EsupSignatureIOException("Erreur lors de l'ajout des fichiers", e);
			} catch (EsupSignatureRuntimeException e) {
				logger.warn("error on converting files", e);
				throw new EsupSignatureIOException("Erreur lors de la conversion du document", e);
			}
		}
		return createdDocuments;
	}

	@Transactional
	public void deleteByOriginalDocument(Long documentId, String authUserEppn) {
		Document document = documentService.getById(documentId);
		deleteDefinitive(document.getParentId(), authUserEppn, false);
	}

	@Transactional
	public void deleteDraftByOriginalDocument(Long documentId, String authUserEppn) {
		Document document = documentService.getById(documentId);
		SignRequest signRequest = getById(document.getParentId());
		if (!SignRequestStatus.draft.equals(signRequest.getStatus())) {
			throw new EsupSignatureRuntimeException("Le document n'est pas un brouillon supprimable");
		}
		boolean documentBelongsToSignRequest = signRequest.getOriginalDocuments().stream()
				.anyMatch(originalDocument -> Objects.equals(originalDocument.getId(), documentId));
		if (!documentBelongsToSignRequest) {
			throw new EsupSignatureRuntimeException("Le document ne correspond pas à un document original de la demande");
		}
		deleteDefinitive(signRequest.getId(), authUserEppn, false);
	}


	/**
	 * Ajoute un document à une demande de signature à partir d'un tableau de bytes.
	 */
	@Transactional
	public void addDocToSignRequestFromBytes(SignRequest signRequest, byte[] bytes, String fileName, String contentType, boolean scanSignatureFields, boolean orderSignsByName, int docNumber, List<SignRequestParams> signRequestParamses, String signRequestParamsDetectionPattern, boolean keepSignFields) throws EsupSignatureIOException {
		if(signRequest.getParentSignBook().getLiveWorkflow().getWorkflow() != null && StringUtils.hasText(signRequest.getParentSignBook().getLiveWorkflow().getWorkflow().getSignRequestParamsDetectionPattern()) && !StringUtils.hasText(signRequestParamsDetectionPattern)) {
			signRequestParamsDetectionPattern = signRequest.getParentSignBook().getLiveWorkflow().getWorkflow().getSignRequestParamsDetectionPattern();
		}
		try {
			if(bytes != null && bytes.length > 0) {
				String pdfaCheck = null;
				InputStream inputStream = new ByteArrayInputStream(bytes);
				if (contentType != null && contentType.toLowerCase(Locale.ROOT).contains("pdf") && (scanSignatureFields || StringUtils.hasText(signRequestParamsDetectionPattern))) {
					boolean preserveIncrementalHistory = !pdfService.readSimpleSignatureProofs(bytes).isEmpty();
					if(!keepSignFields && !preserveIncrementalHistory) {
						bytes = pdfService.normalizePDF(bytes, true, false);
					}
					pdfaCheck = smallCheckPDFA(bytes);
					List<SignRequestParams> toAddSignRequestParams = new ArrayList<>();
					if(signRequestParamses == null || signRequestParamses.isEmpty()) {
						ByteArrayOutputStream outputStream;
						if (preserveIncrementalHistory) {
							outputStream = null;
						} else {
							outputStream = new ByteArrayOutputStream();
						}
						toAddSignRequestParams = signRequestParamsService.scanSignatureFields(new ByteArrayInputStream(bytes), outputStream, docNumber, signRequestParamsDetectionPattern, true, orderSignsByName);
						if (outputStream != null) {
							bytes = outputStream.toByteArray();
						}
					} else {
						for (SignRequestParams signRequestParams : signRequestParamses) {
							toAddSignRequestParams.add(createSignRequestParamsForDocument(signRequestParams));
						}
					}
					signRequest.getSignRequestParams().addAll(toAddSignRequestParams);
					Reports reports = validationService.validatePdf(new ByteArrayInputStream(bytes));
					if (preserveIncrementalHistory) {
						inputStream = new ByteArrayInputStream(bytes);
					} else if(reports != null && reports.getSimpleReport() != null && reports.getSimpleReport().getSignatureIdList().isEmpty()) {
						inputStream = pdfService.removeSignField(new ByteArrayInputStream(bytes), signRequest.getParentSignBook().getLiveWorkflow().getWorkflow(), keepSignFields);
					}
				} else if(contentType != null && contentType.contains("image")) {
					bytes = pdfService.jpegToPdf(new ByteArrayInputStream(bytes), fileName).readAllBytes();
					contentType = "application/pdf";
					inputStream = new ByteArrayInputStream(bytes);
				}
				Document document = documentService.createDocument(inputStream, signRequest.getCreateBy(), fileName, contentType);
				document.setPdfaCheck(pdfaCheck);
				signRequest.getOriginalDocuments().add(document);
				document.setParentId(signRequest.getId());
			} else {
				logger.warn("file size is 0");
				throw new EsupSignatureIOException("Erreur lors de l'ajout des fichiers");
			}
		} catch (IOException e) {
			logger.warn("error on adding files", e);
			throw new EsupSignatureIOException("Erreur lors de l'ajout des fichiers", e);
		} catch (EsupSignatureRuntimeException e) {
			logger.warn("error on converting files", e);
			throw new EsupSignatureIOException("Erreur lors de la conversion du document", e);
		}
	}

	private SignRequestParams createSignRequestParamsForDocument(SignRequestParams source) {
		SignRequestParams signRequestParams = signRequestParamsService.createSignRequestParams(source.getSignPageNumber(), source.getxPos(), source.getyPos());
		signRequestParams.setSignDocumentNumber(source.getSignDocumentNumber());
		signRequestParams.setSignWidth(source.getSignWidth());
		signRequestParams.setSignHeight(source.getSignHeight());
		signRequestParams.setSignScale(source.getSignScale());
		signRequestParams.setPdSignatureFieldName(source.getPdSignatureFieldName());
		signRequestParams.setRotate(source.getRotate());
		signRequestParams.setStrokeWidth(source.getStrokeWidth());
		return signRequestParams;
	}

	/**
	 * Met à jour une demande de signature en la définissant comme en attente de signature.
	 * Affecte une action vide à chaque destinataire de l'étape courante.
	 * Vérifie le type de signature et ajuste si nécessaire pour inclure la signature visible.
	 * Met également à jour le statut de la demande et enregistre une métrique personnalisée.
	 * Envoie les informations d'attente pour les cibles REST, si applicable.
	 *
	 * @param signRequest Demande de signature à mettre à jour en tant qu'attente de signature.
	 * @param authUserEppn Identifiant unique de l'utilisateur authentifié exécutant l'action.
	 */
	@Transactional
	public boolean pendingSignRequest(SignRequest signRequest, String authUserEppn) {
		List<Recipient> currentStepRecipients = signRequest.getParentSignBook().getLiveWorkflow().getCurrentStep().getRecipients();
		if (isAlreadyPendingForCurrentStep(signRequest, currentStepRecipients)) {
			return false;
		}
		for (Recipient recipient : currentStepRecipients) {
			if (!signRequest.getRecipientHasSigned().containsKey(recipient)) {
				signRequest.getRecipientHasSigned().put(recipient, actionService.getEmptyAction());
			}
			if (isSigned(signRequest, null) && !signRequest.getParentSignBook().getLiveWorkflow().getCurrentStep().getSignType().equals(SignType.hiddenVisa)) {
				if(signRequest.getParentSignBook().getLiveWorkflow().getCurrentStep().getSignType().getValue() < 3) {
					signRequest.getParentSignBook().getLiveWorkflow().getCurrentStep().setSignType(SignType.signature);
				}
			}
		}
		updateStatus(signRequest.getId(), SignRequestStatus.pending, BusinessActionType.REQUEST_SENT, "Envoyé pour signature", null, "SUCCESS", null, null, null, null, authUserEppn, authUserEppn);
		customMetricsService.incValue("esup-signature.signrequests", "new");
		for (Target target : signRequest.getParentSignBook().getLiveWorkflow().getTargets().stream().filter(t -> t != null && fsAccessFactoryService.getPathIOType(t.getTargetUri()).equals(DocumentIOType.rest)).toList()) {
			targetService.sendRest(target.getTargetUri(), signRequest.getId().toString(), "pending", signRequest.getParentSignBook().getLiveWorkflow().getCurrentStepNumber().toString(), authUserEppn, "");
		}
		return true;
	}

    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.REQUIRES_NEW)
    public void sendResumeNotifications(Long signBookId, Long stepId, String authUserEppn) {
        SignBook book = signBookRepository.findByIdForUpdate(signBookId).orElseThrow();
        if (book.getStatus() != SignRequestStatus.pending || book.getLiveWorkflow().getCurrentStep() == null
                || !Objects.equals(book.getLiveWorkflow().getCurrentStep().getId(), stepId)) {
            return;
        }
        mailService.sendEmailAlerts(book, authUserEppn, dataService.getBySignBook(book), true);
        otpService.sendViewerNotifications(book, null);
        for (Recipient recipient : book.getLiveWorkflow().getCurrentStep().getRecipients()) {
            if (recipient.getUser().getUserType() == UserType.external) {
                otpService.generateOtpForRecipient(signBookId, recipient, null);
            }
        }
    }

    @Transactional
    public void lockForResume(Long id) {
        signRequestRepository.findByIdForUpdate(id).orElseThrow();
    }

    @Transactional(readOnly = true)
    public boolean hasSignatureInProgress(Long id) {
        return !nexuSignatureRepository.findBySignRequestId(id).isEmpty();
    }

	private boolean isAlreadyPendingForCurrentStep(SignRequest signRequest, List<Recipient> currentStepRecipients) {
		return SignRequestStatus.pending.equals(signRequest.getStatus())
				&& !currentStepRecipients.isEmpty()
				&& currentStepRecipients.stream().allMatch(recipient -> signRequest.getRecipientHasSigned().containsKey(recipient));
	}

	private boolean isNextWorkFlowStep(SignBook signBook) {
		return signBook.getLiveWorkflow().getLiveWorkflowSteps().size() >= signBook.getLiveWorkflow().getCurrentStepNumber() + 2;
	}

	/**
	 * Vérifie si le SignBook possède davantage d'étapes dans le workflow actuel.
	 *
	 * @param signBook l'objet SignBook contenant le workflow et ses étapes.
	 * @return vrai si le workflow du SignBook actuel contient des étapes supplémentaires à celle en cours, faux sinon.
	 */
	public boolean isMoreWorkflowStep(SignBook signBook) {
		return signBook.getLiveWorkflow().getLiveWorkflowSteps().size() >= signBook.getLiveWorkflow().getCurrentStepNumber() + 1 && signBook.getLiveWorkflow().getCurrentStepNumber() > -1;
	}

	private boolean isStepAllSignDone(SignBook signBook) {
		LiveWorkflowStep liveWorkflowStep = signBook.getLiveWorkflow().getCurrentStep();
		return (!liveWorkflowStep.getAllSignToComplete() || isWorkflowStepFullSigned(liveWorkflowStep)) && !isMoreWorkflowStep(signBook);
	}

	private boolean isWorkflowStepFullSigned(LiveWorkflowStep liveWorkflowStep) {
		for (Recipient recipient : liveWorkflowStep.getRecipients()) {
			if (!recipient.getSigned()) {
				return false;
			}
		}
		return true;
	}

	/**
	 * Avance à l'étape suivante du flux de travail pour un SignBook donné, si des étapes supplémentaires existent.
	 *
	 * @param signBook l'objet SignBook contenant le flux de travail en cours (LiveWorkflow) et ses étapes.
	 * @return true si le flux de travail a avancé vers une nouvelle étape, false si aucune étape supplémentaire n'existe.
	 */
	public boolean nextWorkFlowStep(SignBook signBook) {
		if (isMoreWorkflowStep(signBook)) {
			signBook.getLiveWorkflow().setCurrentStep(signBook.getLiveWorkflow().getLiveWorkflowSteps().get(signBook.getLiveWorkflow().getCurrentStepNumber()));
			signBook.markUpdated(new Date());
			return signBook.getLiveWorkflow().getCurrentStepNumber() > -1;
		}
		return false;
	}

	/**
	 * Vérifie si l'étape actuelle de la demande de signature est terminée.
	 *
	 * L'étape est considérée comme terminée si toutes les demandes de signature associées
	 * sont dans le statut "terminée" ou "refusée".
	 *
	 * @param signRequest une instance de SignRequest représentant la demande de signature à évaluer
	 * @return true si l'étape actuelle est terminée, false sinon
	 */
	public boolean isCurrentStepCompleted(SignRequest signRequest) {
		return signRequest.getParentSignBook().getSignRequests().stream().allMatch(sr -> sr.getStatus().equals(SignRequestStatus.completed) || sr.getStatus().isRefusedOrExpired());
	}

	private boolean isSignRequestStepCompleted(SignRequest signRequest) {
		if (signRequest.getParentSignBook().getLiveWorkflow().getCurrentStep().getAllSignToComplete()) {
			return signRequest.getRecipientHasSigned().keySet().stream().filter(r -> signRequest.getParentSignBook().getLiveWorkflow().getCurrentStep().getRecipients().contains(r)).noneMatch(recipient -> signRequest.getRecipientHasSigned().get(recipient).getActionType().equals(ActionType.none));
		} else {
			return signRequest.getRecipientHasSigned().keySet().stream().filter(r -> signRequest.getParentSignBook().getLiveWorkflow().getCurrentStep().getRecipients().contains(r)).anyMatch(recipient -> !signRequest.getRecipientHasSigned().get(recipient).getActionType().equals(ActionType.none));
		}
	}

	/**
	 * Complète les demandes de signature en attribuant le statut "Terminé" si elles ne sont pas refusées.
	 *
	 * @param signRequests liste des demandes de signature à compléter
	 * @param authUserEppn 'EPPN' de l'utilisateur authentifié effectuant cette action
	 */
	@Transactional
	public void completeSignRequests(List<SignRequest> signRequests, String authUserEppn) {
		for(SignRequest signRequest : signRequests) {
			if(!signRequest.getStatus().isRefusedOrExpired() && signRequest.getStatus() != SignRequestStatus.completed) {
				updateStatus(signRequest.getId(), SignRequestStatus.completed, BusinessActionType.REQUEST_COMPLETED, "Terminé", null,"SUCCESS", null, null, null, null, authUserEppn, authUserEppn);
			}
		}
	}

	/**
	 * Ajoute un post-it à un SignBook identifié par son identifiant.
	 *
	 * @param signBookId L'identifiant du SignBook auquel ajouter un post-it.
	 * @param comment Le commentaire à ajouter sous forme de post-it.
	 * @param userEppn L'identifiant EPPN de l'utilisateur effectuant l'action.
	 * @param authUserEppn L'identifiant EPPN de l'utilisateur authentifié.
	 */
	@Transactional
	public void addPostit(Long signBookId, String comment, String userEppn, String authUserEppn) {
		SignBook signBook = signBookRepository.findById(signBookId).orElseThrow();
		for (SignRequest signRequest : signBook.getSignRequests()) {
			checkNotExpired(signRequest);
		}
		for(SignRequest signRequest : signBook.getSignRequests()) {
			if (comment != null && !comment.isEmpty()) {
				updateStatus(signRequest.getId(), signRequest.getStatus(), BusinessActionType.COMMENT_ADDED, "comment", comment, "SUCCES", null, null, null, 0, userEppn, authUserEppn);
			}
		}
	}

	@Transactional
	protected void cleanDocuments(SignRequest signRequest, String authUserEppn) {
		Date cleanDate = getEndDate(signRequest);
		if(cleanDate != null) {
			Calendar cal = Calendar.getInstance();
			cal.setTime(cleanDate);
			cal.add(Calendar.DATE, globalProperties.getDelayBeforeCleaning());
			Date test = cal.getTime();
			Date now = new Date();
			if(signRequest.getExportedDocumentURI() != null
					&& test.getTime() < now.getTime()
					&& !signRequest.getSignedDocuments().isEmpty()) {
				clearAllDocuments(signRequest);
				updateStatus(signRequest.getId(), SignRequestStatus.exported, BusinessActionType.DOCUMENT_EXPORTED, "Fichiers nettoyés", null, "SUCCESS", null, null, null, null, authUserEppn, authUserEppn);
			} else {
				logger.debug("cleanning documents was skipped because date");
			}
		} else {
			logger.error("no end date for signrequest " + signRequest.getId());
		}
	}

	@Transactional
	public void clearAllDocuments(SignRequest signRequest) {
		if(signRequest.getExportedDocumentURI() != null && !signRequest.getExportedDocumentURI().isEmpty()) {
			logger.info("clear all documents from signRequest : " + signRequest.getId());
			List<Document> documents = new ArrayList<>();
			documents.addAll(signRequest.getOriginalDocuments());
			documents.addAll(signRequest.getSignedDocuments());
			signRequest.getOriginalDocuments().clear();
			signRequest.getSignedDocuments().clear();
			deleteNexu(signRequest.getId());
			for(Document document : documents) {
				documentService.delete(document);
			}
		}
	}

	/**
	 * Supprime les paramètres Nexu et ses signatures associées d'une demande signature.
	 *
	 * @param id L'identifiant de SignRequest à supprimer.
	 */
	@Transactional
	public void deleteNexu(Long id) {
		SignRequest signRequest = signRequestRepository.findById(id).orElseThrow();
		List<NexuSignature> nexuSignatures = nexuSignatureRepository.findBySignRequestId(id);
		for(NexuSignature nexuSignature : nexuSignatures) {
			signRequest.getSignedDocuments().removeAll(nexuSignature.getDocumentToSign());
			nexuSignatureRepository.delete(nexuSignature);
			nexuSignature.getDocumentToSign().forEach(documentService::delete);
		}
	}

	/**
	 * Récupère le dernier fichier signé dans le cadre d'une demande de signature.
	 *
	 * @param signRequest la demande de signature contenant les informations nécessaires pour identifier le fichier
	 *                    à récupérer. Elle doit inclure des informations sur le statut de la demande et l'URI
	 *                    du document exporté, le cas échéant.
	 * @return un objet FsFile représentant le dernier fichier signé. Dans le cas où la demande de signature a été
	 *         exportée et que l'URI du document exporté est valide, le fichier correspondant est retourné.
	 *         Si l'URI n'est pas valide, ou si la demande n'est pas marquée comme "exportée", le dernier document
	 *         "à signer" est utilisé pour générer un FsFile.
	 * @throws EsupSignatureFsException si une erreur survient lors de l'accès au service de fichiers ou du
	 *                                  traitement de l'URI du document exporté.
	 */
	@Transactional
	public FsFile getLastSignedFsFile(SignRequest signRequest) throws EsupSignatureFsException {
		if (!ArchiveStatus.none.equals(signRequest.getParentSignBook().getArchiveStatus())
                || (signRequest.getOriginalDocuments().isEmpty() && signRequest.getSignedDocuments().isEmpty())) {
			if (StringUtils.hasText(signRequest.getExportedDocumentURI()) && !signRequest.getExportedDocumentURI().startsWith("mail")) {
				try (FsAccessService fsAccessService = fsAccessFactoryService.getFsAccessService(signRequest.getExportedDocumentURI())) {
					return fsAccessService.getFileFromURI(signRequest.getExportedDocumentURI());
				}
			}
		}
        List<Document> documents = getToSignDocuments(signRequest.getId());
        if (documents.isEmpty()) {
            documents = signRequest.getOriginalDocuments();
        }
        if (documents.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        Document lastSignedDocument = documents.get(0);
		return new FsFile(lastSignedDocument.getInputStream(), lastSignedDocument.getFileName(), lastSignedDocument.getContentType());
	}

	/**
	 * Met à jour le statut d'une demande de signature et crée un log associé.
	 *
	 * @param signRequestId L'identifiant de la demande de signature.
	 * @param signRequestStatus Le nouveau statut de la demande de signature.
	 * @param action L'action effectuée sur la demande.
	 * @param comment Un commentaire associé à l'action.
	 * @param returnCode Le code de retour associé à l'action.
	 * @param pageNumber Le numéro de la page concernée.
	 * @param posX La position horizontale associée à l'action.
	 * @param posY La position verticale associée à l'action.
	 * @param stepNumber Le numéro de l'étape du processus.
	 * @param userEppn L'identifiant unique de l'utilisateur principal.
	 * @param authUserEppn L'identifiant unique de l'utilisateur authentifié.
	 * @return Un objet Log représentant le log créé associé à la mise à jour du statut.
	 */
	@Transactional
	public Log updateStatus(Long signRequestId, SignRequestStatus signRequestStatus, String action, String comment, String returnCode, Integer pageNumber, Integer posX, Integer posY, Integer stepNumber, String userEppn, String authUserEppn) {
		SignRequest signRequest = getById(signRequestId);
		if (!signRequest.usesStructuredBusinessLog()) {
			SignBook signBook = signRequest.getParentSignBook();
			return logService.create(signRequestId, signBook.getSubject(), signBook.getWorkflowName(),
					signRequestStatus, action, comment, returnCode, pageNumber, posX, posY, stepNumber,
					userEppn, authUserEppn);
		}
		return updateStatus(signRequestId, signRequestStatus,
				LegacyBusinessActionMapper.map(action, signRequestStatus), action, comment, returnCode,
				pageNumber, posX, posY, stepNumber, userEppn, authUserEppn);
	}

	@Transactional
	public Log updateStatus(Long signRequestId, SignRequestStatus signRequestStatus, BusinessActionType eventType,
							String action, String comment, String returnCode, Integer pageNumber, Integer posX,
							Integer posY, Integer stepNumber, String userEppn, String authUserEppn) {
		SignRequest signRequest = getById(signRequestId);
		SignBook signBook = signRequest.getParentSignBook();
		if (!signRequest.usesStructuredBusinessLog()) {
			Log log = logService.create(signRequestId, signBook.getSubject(), signBook.getWorkflowName(), signRequestStatus, action, comment, returnCode, pageNumber, posX, posY, stepNumber, userEppn, authUserEppn);
			if (log != null && eventType == BusinessActionType.STEP_COMPLETED) {
				log.setEventType(eventType.name());
			}
			return log;
		}
		SignRequestStatus initialStatus = signRequest.getStatus();
		SignRequestStatus finalStatus = signRequestStatus != null ? signRequestStatus : initialStatus;
		if (signRequestStatus != null) {
			signRequest.setStatus(signRequestStatus);
		}
		return logService.appendSignRequestAction(signRequest, eventType, initialStatus, finalStatus,
				action, comment, returnCode, pageNumber, posX, posY, stepNumber, userEppn, authUserEppn);
	}

	/**
	 * Supprime une demande de signature en fonction de son identifiant et de l'utilisateur spécifié.
	 * La suppression peut être définitive ou non, en fonction de l'état actuel de la demande.
	 *
	 * @param signRequestId L'identifiant de la demande de signature à supprimer.
	 * @param userEppn L'identifiant de l'utilisateur effectuant l'opération de suppression.
	 * @return L'identifiant de la demande parent (SignBook) si la suppression s'est effectuée correctement.
	 * @throws EsupSignatureRuntimeException Si la demande de signature ne peut pas être supprimée.
	 */
	@Transactional
	public Long delete(Long signRequestId, String userEppn) {
		return delete(signRequestId, userEppn, true);
	}

	@Transactional
	Long delete(Long signRequestId, String userEppn, boolean notifyRecipients) {
		logger.info("start delete of signrequest " + signRequestId);
		SignRequest signRequest = getById(signRequestId);
		if(!isDeletetable(signRequest, userEppn)) {
			throw new EsupSignatureRuntimeException("Interdiction de supprimer les demandes de ce circuit");
		}
		if(signRequest.getDeleted() || signRequest.getStatus().equals(SignRequestStatus.draft)) {
			return deleteDefinitive(signRequestId, userEppn);
		} else {
			boolean interrupted = SignRequestStatus.pending.equals(signRequest.getStatus())
					&& SignRequestStatus.pending.equals(signRequest.getParentSignBook().getStatus());
			signRequest.setDeleted(true);
			String documentAction = messageSource.getMessage(BusinessActionType.REQUEST_TRASHED.getMessageKey(), null, LocaleContextHolder.getLocale());
			updateStatus(signRequest.getId(), signRequest.getStatus(), BusinessActionType.REQUEST_TRASHED, documentAction, "", "SUCCESS", null, null, null, null, userEppn, userEppn);
			SignBook signBook = signRequest.getParentSignBook();
			if(!signBook.getDeleted() && signBook.getSignRequests().stream().allMatch(SignRequest::getDeleted)) {
				signBook.setDeleted(true);
				signBook.setDeleteDate(new Date());
				signBook.setUpdateBy(userEppn);
				String signBookAction = messageSource.getMessage(BusinessActionType.SIGN_BOOK_TRASHED.getMessageKey(), null, LocaleContextHolder.getLocale());
				if (signBook.getSignRequests().stream().allMatch(request -> !request.usesStructuredBusinessLog())) {
					logService.appendLegacySignBookAction(signBook, signBook.getStatus(), signBook.getStatus(), signBookAction, "", "SUCCESS", userEppn, userEppn);
				} else {
					logService.appendSignBookAction(signBook, BusinessActionType.SIGN_BOOK_TRASHED, signBook.getStatus(), signBook.getStatus(), signBookAction, "", "SUCCESS", userEppn, userEppn);
				}
			}
			for (Target target : signRequest.getParentSignBook().getLiveWorkflow().getTargets().stream().filter(t -> t != null && fsAccessFactoryService.getPathIOType(t.getTargetUri()).equals(DocumentIOType.rest)).toList()) {
				try {
					targetService.sendRest(target.getTargetUri(), signRequest.getId().toString(), "deleted", signRequest.getParentSignBook().getLiveWorkflow().getCurrentStepNumber().toString(), userEppn, "");
				} catch (Exception e) {
					logger.error("error on sending deleted on rest " + target.getTargetUri());
				}

			}
			if (notifyRecipients && interrupted) {
				try {
					mailService.sendCancelledMail(signRequest.getParentSignBook(), userEppn);
				} catch (EsupSignatureMailException e) {
					throw new EsupSignatureRuntimeException(e.getMessage());
				}
			}
			return signRequest.getParentSignBook().getId();
		}
	}

	/**
	 * Supprime définitivement une demande de signature ainsi que ses données associées, ses commentaires et ses paramètres,
	 * tout en effectuant le nettoyage approprié sur les objets liés et en notifiant éventuellement les cibles avec des
	 * informations mises à jour sur l'état de la suppression.
	 *
	 * @param signRequestId L'identifiant de la demande de signature à supprimer définitivement.
	 * @param userEppn Le nom principal de l'utilisateur (EPPN) effectuant l'opération de suppression.
	 * @return L'identifiant du livre de signatures parent si celui-ci n'est pas supprimé ou 0 si le livre de signatures
	 *         a été supprimé.
	 */
	@Transactional
	public Long deleteDefinitive(Long signRequestId, String userEppn) {
        SignRequest signRequest = getById(signRequestId);
        if (!isDeletetable(signRequest, userEppn)) {
            User user = userService.getByEppn(userEppn);
            if (!userService.getSystemUser().equals(user) && !userService.getSchedulerUser().equals(user)) {
                throw new AccessDeniedException(messageSource.getMessage("signbook.error.deleteForbidden", null, LocaleContextHolder.getLocale()));
            }
        }
		return deleteDefinitive(signRequestId, userEppn, true);
	}

	@Transactional
	Long deleteDefinitive(Long signRequestId, String userEppn, boolean deleteEmptySignBook) {
		logger.info("start definitive delete of signrequest " + signRequestId);
		SignRequest signRequest = getById(signRequestId);
		SignBook signBook = signRequest.getParentSignBook();
//		boolean testAllNone = signRequest.getRecipientHasSigned().values().stream().allMatch(a -> a.getActionType().equals(ActionType.none));
//		int step = signBookLight.getLiveWorkflow().getLiveWorkflowSteps().indexOf(signBookLight.getLiveWorkflow().getCurrentStep());
//		if(testAllNone && !signRequest.getDeleted() && step > 0) {
//			return -1L;
//		}
		recipientService.deleteDraftsBySignRequestId(signRequestId);
		deleteNexu(signRequestId);
		updateStatus(signRequestId, SignRequestStatus.deleted, BusinessActionType.REQUEST_DELETED, "Suppression définitive", null, "SUCCESS", null, null, null,null, userEppn, userEppn);
		signRequest.getRecipientHasSigned().clear();
		signRequestRepository.save(signRequest);
		if (signRequest.getData() != null) {
			Long dataId = signRequest.getData().getId();
			signRequest.setData(null);
			dataService.delete(dataId);
		}
		List<Long> commentsIds = signRequest.getComments().stream().map(Comment::getId).toList();
		for (Long commentId : commentsIds) {
			commentService.deleteComment(commentId, signRequest);
		}
		List<SignRequest> clonedSignRequests = signRequestRepository.findByClonedFromId(signRequestId);
		if(!clonedSignRequests.isEmpty()) {
			for (SignRequest clonedSignRequest : clonedSignRequests) {
				clonedSignRequest.setClonedFrom(null);
			}
			signRequestRepository.saveAll(clonedSignRequests);
		}
		signBook.getSignRequests().remove(signRequest);
		signBook.getSignRequests().removeIf(Objects::isNull);
		for(SignRequestParams signRequestParams : signRequest.getSignRequestParams()) {
			for(LiveWorkflowStep liveWorkflowStep : signBook.getLiveWorkflow().getLiveWorkflowSteps()) {
				liveWorkflowStep.getSignRequestParams().remove(signRequestParams);
			}
		}
		signRequestRepository.delete(signRequest);
		for (Target target : signRequest.getParentSignBook().getLiveWorkflow().getTargets().stream().filter(t -> t != null && fsAccessFactoryService.getPathIOType(t.getTargetUri()).equals(DocumentIOType.rest)).toList()) {
			try {
				targetService.sendRest(target.getTargetUri(), signRequest.getId().toString(), "cleaned", signRequest.getParentSignBook().getLiveWorkflow().getCurrentStepNumber().toString(), userEppn, "");
			} catch (Exception e) {
				logger.error("error on sending deleted on rest " + target.getTargetUri());
			}
		}
		long signBookId = 0;
		if(!signBook.getSignRequests().isEmpty()) {
			signBookId = signBook.getId();
		} else if(deleteEmptySignBook) {
			signBookRepository.delete(signBook);
		} else {
			signBookId = signBook.getId();
		}
		if(!signBook.getSignRequests().isEmpty() && !signBook.getDeleted() && signBook.getStatus().equals(SignRequestStatus.pending) && signBook.getSignRequests().stream().filter(Objects::nonNull).allMatch(s -> s.getStatus().equals(SignRequestStatus.signed) || s.getStatus().equals(SignRequestStatus.completed) || s.getStatus().equals(SignRequestStatus.exported) || s.getStatus().isRefusedOrExpired())) {
			boolean isNextWorkflow = nextWorkFlowStep(signBook);
			if(isNextWorkflow) {
				for(SignRequest signRequest1 : signRequest.getParentSignBook().getSignRequests()) {
					if(!signRequest1.equals(signRequest) && !signRequest1.getStatus().isRefusedOrExpired()) {
						pendingSignRequest(signRequest1, userEppn);
					}
				}
			} else {
				if(signBook.getSignRequests().stream().filter(Objects::nonNull).allMatch(s -> s.getStatus().isRefusedOrExpired())) {
					signBook.setStatus(signBook.getSignRequests().stream().anyMatch(s -> s.getStatus() == SignRequestStatus.expired)
							? SignRequestStatus.expired : SignRequestStatus.refused);
				} else {
					signBook.setStatus(SignRequestStatus.completed);
				}
			}
		}
		if(!signRequest.getParentSignBook().getSignRequests().isEmpty() && signRequest.getParentSignBook().getSignRequests().stream().filter(Objects::nonNull).allMatch(s -> s.getStatus().isRefusedOrExpired())) {
			signRequest.getParentSignBook().setStatus(signBook.getSignRequests().stream().anyMatch(s -> s.getStatus() == SignRequestStatus.expired)
					? SignRequestStatus.expired : SignRequestStatus.refused);
		}
		return signBookId;
	}

	private Date getEndDate(SignRequest signRequest) {
		List<Action> action = signRequest.getRecipientHasSigned().values().stream().filter(action1 -> !action1.getActionType().equals(ActionType.none)).sorted(Comparator.comparing(Action::getDate)).collect(Collectors.toList());
		if(!action.isEmpty()) {
			return action.get(0).getDate();
		}
		return null;
	}

    public boolean canInitiatorDelete(SignRequest signRequest, String userEppn) {
        return userEppn != null && signRequest != null && signRequest.getParentSignBook() != null
                && signRequest.getParentSignBook().getLiveWorkflow() != null
                && signRequest.getParentSignBook().getLiveWorkflow().getWorkflow() != null
                && Boolean.TRUE.equals(signRequest.getParentSignBook().getLiveWorkflow().getWorkflow().getAllowDeleteByInitiator())
                && signRequest.getInitiateBy() != null && userEppn.equals(signRequest.getInitiateBy().getEppn());
    }


	/**
	 * Vérifie si une demande de signature peut être supprimée.
	 *
	 * @param signRequest la demande de signature à évaluer.
	 * @param userEppn l'identifiant unique (eppn) de l'utilisateur effectuant l'action.
	 * @return true si la demande de signature est supprimable, false sinon.
	 */

	public boolean isDeletetable(SignRequest signRequest, String userEppn) {
		User user = userService.getByEppn(userEppn);
		return canInitiatorDelete(signRequest, userEppn) || signRequest.getParentSignBook().getLiveWorkflow().getWorkflow() == null
				||
				signRequest.getParentSignBook().getLiveWorkflow().getWorkflow().getDisableDeleteByCreator() == null
				||
				!signRequest.getParentSignBook().getLiveWorkflow().getWorkflow().getDisableDeleteByCreator()
				||
				signRequest.getParentSignBook().getLiveWorkflow().getWorkflow().getManagers().contains(user.getEmail())
				||
				user.getRoles().contains("ROLE_ADMIN");
	}

	/**
	 * Vérifie les utilisateurs temporaires associés à un SignBook basé sur son identifiant et une liste de destinataires.
	 * Si des utilisateurs temporaires sont trouvés et correspondent aux destinataires fournis, effectue des actions spécifiques
	 * comme l'envoi d'email ou la mise à jour des informations d'utilisateur. Retourne true si la vérification échoue, sinon false.
	 *
	 * @param id l'identifiant du SignBook à vérifier
	 * @param recipients la liste des destinataires (RecipientWsDto) à comparer avec les utilisateurs temporaires
	 * @throws EsupSignatureRuntimeException en cas d'erreur lors de l'opération
	 */
	@Transactional
	public void checkTempUsers(Long id, List<RecipientWsDto> recipients) throws EsupSignatureRuntimeException {
		SignBook signBook = signBookRepository.findById(id).get();
		List<User> tempUsers = userService.getTempUsers(signBook, recipients);
		if(!tempUsers.isEmpty()) {
			if (recipients != null && tempUsers.size() <= recipients.size()) {
				for (User tempUser : tempUsers) {
					if (tempUser.getUserType().equals(UserType.shib)) {
						logger.warn("TODO Envoi Mail SHIBBOLETH ");
						//TODO envoi mail spécifique
					} else if (tempUser.getUserType().equals(UserType.external)) {
						RecipientWsDto recipientWsDto = recipients.stream().filter(recipientWsDto1 -> recipientWsDto1.getEmail().toLowerCase().equals(tempUser.getEmail().toLowerCase(Locale.ROOT))).findFirst().get();
						if(StringUtils.hasText(recipientWsDto.getFirstName())) {
							tempUser.setFirstname(recipientWsDto.getFirstName());
						}
						if(StringUtils.hasText(recipientWsDto.getName())) {
							tempUser.setName(recipientWsDto.getName());
						}
						if(StringUtils.hasText(recipientWsDto.getPhone())) {
							userService.updatePhone(tempUser.getEppn(), recipientWsDto.getPhone());
						}
					}
				}
			}
		}
	}

	/**
	 * Pré-remplit les champs d'une demande de signature en fonction des données disponibles,
	 * du formulaire associé et des étapes du workflow actives.
	 * Les valeurs par défaut sont définies à partir des données existantes.
	 * Les autorisations d'édition des champs sont déterminées en fonction de l'utilisateur
	 * et de l'étape active actuelle dans le workflow.
	 *
	 * @param signRequestId l'identifiant de la demande de signature à traiter
	 * @param userEppn le nom principal (EPPN) de l'utilisateur actuel
	 * @return une liste de champs (`Field`) avec les valeurs pré-remplies et leurs statuts d'édition mis à jour
	 */
	@Transactional
	public List<Field> prefillSignRequestFields(Long signRequestId, String userEppn) {
		User user = userService.getByEppn(userEppn);
		SignRequest signRequest = getById(signRequestId);
		List<Field> prefilledFields = new ArrayList<>();
		Data data = dataService.getBySignBook(signRequest.getParentSignBook());
		if(data != null) {
			if(data.getForm() != null) {
				List<Field> fields = data.getForm().getFields();
				if (!"".equals(data.getForm().getPreFillType()) && signRequest.getParentSignBook().getLiveWorkflow() != null && signRequest.getParentSignBook().getLiveWorkflow().getCurrentStep() != null && signRequest.getParentSignBook().getLiveWorkflow().getCurrentStep().getUsers().contains(user)) {
					prefilledFields = preFillService.getPreFilledFieldsByServiceName(data.getForm().getPreFillType(), fields, user, signRequest);
					for (Field field : prefilledFields) {
						WorkflowStep currentWorkflowStep;
						if (signRequest.getParentSignBook().getLiveWorkflow().getCurrentStep() != null) {
							currentWorkflowStep = signRequest.getParentSignBook().getLiveWorkflow().getCurrentStep().getWorkflowStep();
						} else {
							currentWorkflowStep = null;
						}
						if(signRequest.getParentSignBook().getLiveWorkflow().getCurrentStep() == null
								|| !containsWorkflowStep(field.getWorkflowSteps(), currentWorkflowStep)) {
							field.setDefaultValue("");
						}
					}
				} else {
					prefilledFields = data.getForm().getFields();
				}
			}
		}
		for (Field field : prefilledFields) {
			if (field.getName() != null
					&& !data.getDatas().isEmpty()
					&& data.getDatas().get(field.getName()) != null
					&& !data.getDatas().get(field.getName()).isEmpty()) {
				field.setDefaultValue(data.getDatas().get(field.getName()));
			}
			for(WorkflowStep workflowStep : field.getWorkflowSteps()) {
				Optional<LiveWorkflowStep> liveWorkflowStep = signRequest.getParentSignBook().getLiveWorkflow().getLiveWorkflowSteps().stream().filter(l -> sameWorkflowStep(workflowStep, l.getWorkflowStep())).findFirst();
				if(liveWorkflowStep.isPresent()) {
					if(liveWorkflowStep.get().getRecipients().stream().anyMatch(recipient -> recipient.getUser().getEppn().equals(userEppn))
							&& liveWorkflowStep.get().equals(signRequest.getParentSignBook().getLiveWorkflow().getCurrentStep())) {
						field.setEditable(true);
						break;
					} else{
						field.setEditable(false);
					}
				} else {
					field.setEditable(false);
				}
			}
		}
		return prefilledFields;
	}

	private boolean containsWorkflowStep(List<WorkflowStep> workflowSteps, WorkflowStep targetWorkflowStep) {
		if (workflowSteps == null || workflowSteps.isEmpty() || targetWorkflowStep == null) {
			return false;
		}
		return workflowSteps.stream().anyMatch(workflowStep -> sameWorkflowStep(workflowStep, targetWorkflowStep));
	}

	private boolean sameWorkflowStep(WorkflowStep workflowStep1, WorkflowStep workflowStep2) {
		if (workflowStep1 == null || workflowStep2 == null) {
			return false;
		}
		if (workflowStep1.getId() != null && workflowStep2.getId() != null) {
			return workflowStep1.getId().equals(workflowStep2.getId());
		}
		return workflowStep1.equals(workflowStep2);
	}

	/**
	 * Vérifie si une demande de signature est signée en fonction des rapports et
	 * des documents associés.
	 *
	 * @param signRequest l'objet contenant les informations sur la demande de signature
	 * @param reports l'objet contenant les rapports connexes, peut être null
	 * @return true si la demande de signature est signée, false sinon
	 */
	@Transactional
	public boolean isSigned(SignRequest signRequest, Reports reports) {
		try {
			if(reports == null) {
				reports = signService.validate(signRequest.getId());
			}
			List<Document> documents = getToSignDocuments(signRequest.getId());
			if (!documents.isEmpty() && (signRequest.getParentSignBook().getLiveWorkflow() != null && signRequest.getParentSignBook().getLiveWorkflow().getCurrentStep() != null)) {
				return (reports != null && !reports.getSimpleReport().getSignatureIdList().isEmpty());
			}
		} catch (Exception e) {
			logger.error("error while checking if signRequest is signed", e);
		}
		return false;
	}

	/**
	 * Vérifie si un document dans un classeur de signatures est signé.
	 *
	 * @param signBook le classeur de signatures contenant différentes demandes de signature
	 * @param reports l'objet de rapports utilisé pour suivre les actions ou les états des signatures
	 * @return true si au moins une des demandes de signature dans le classeur est signée, sinon false
	 */
	@Transactional
	public boolean isSigned(SignBook signBook, Reports reports) {
		for (SignRequest signRequest : signBook.getSignRequests()) {
			if (isSigned(signRequest, reports)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Validation DSS d'une requête de signature en fonction de son identifiant.
	 *
	 * @param signRequestId L'identifiant de la requête de signature à valider.
	 * @return Un objet Reports contenant les informations de validation si des documents à signer existent,
	 *         sinon retourne null.
	 * @throws IOException Si une erreur d'entrée/sortie se produit lors de la lecture des documents.
	 */
	@Transactional
	public Reports validate(long signRequestId) throws IOException {
		List<Document> documents = getToSignDocuments(signRequestId);
		if(!documents.isEmpty()) {
			byte[] bytes = documents.get(0).getInputStream().readAllBytes();
			return validationService.validate(new ByteArrayInputStream(bytes), null);
		} else {
			return null;
		}
	}

	/**
	 * Ajoute des pièces jointes à une demande de signature. Les fichiers fournis sont
	 * ajoutés à la demande de signature ainsi qu'un éventuel lien fourni.
	 * Les pièces jointes sont ajoutées uniquement si elles contiennent des données.
	 *
	 * @param multipartFiles un tableau de fichiers à ajouter en tant que pièces jointes
	 *                       à la demande de signature, peut être null
	 * @param link un lien à associer à la demande de signature, peut être null ou vide
	 * @param signRequestId l'identifiant de la demande de signature à laquelle les fichiers
	 *                      et/ou le lien seront ajoutés
	 * @param authUserEppn l'identifiant de l'utilisateur authentifié effectuant l'ajout
	 * @return true si au moins une pièce jointe ou un lien a été ajouté avec succès,
	 *         false sinon
	 * @throws EsupSignatureIOException si une erreur liée à l'ajout des pièces jointes se produit
	 */
	@Transactional
	public boolean addAttachement(MultipartFile[] multipartFiles, String link, Long signRequestId, String authUserEppn) throws EsupSignatureIOException {
		boolean hasLink = link != null && !link.isEmpty();
		// Serialize changes to the ordered attachment collection, including file-only uploads.
		signRequestRepository.findByIdForUpdate(signRequestId).orElseThrow();
		SignRequest signRequest = getById(signRequestId);
		if(canAddAttachment(signRequest, authUserEppn)) {
			int nbAttachmentAdded = 0;
			if (multipartFiles != null) {
				for (MultipartFile multipartFile : multipartFiles) {
					if (multipartFile.getSize() > 0) {
						addAttachmentToSignRequest(signRequest, authUserEppn, multipartFile);
						nbAttachmentAdded++;
						updateStatus(signRequestId, null, BusinessActionType.ATTACHMENT_ADDED,
								"Ajout d'une pièce jointe", multipartFile.getOriginalFilename(), "SUCCESS",
								null, null, null, null, authUserEppn, authUserEppn);
					}
				}
			}
			if (hasLink && signRequest.getLinks().add(link)) {
				nbAttachmentAdded++;
				updateStatus(signRequestId, null, BusinessActionType.ATTACHMENT_ADDED,
						LINK_ADDED_ACTION, link, "SUCCESS", null, null, null, null,
						authUserEppn, authUserEppn);
			}
			return nbAttachmentAdded > 0;
		} else {
			return false;
		}
	}

	@Transactional(readOnly = true)
	public boolean canAddAttachment(Long signRequestId, String userEppn) {
		return canAddAttachment(getById(signRequestId), userEppn);
	}

	private boolean canAddAttachment(SignRequest signRequest, String userEppn) {
		if (signRequest == null || userEppn == null || signRequest.hasExpired()) {
			return false;
		}
		if (!isExternalAttachmentEditingAllowed(signRequest, userEppn)) {
			return false;
		}
		if (isEditable(signRequest.getId(), userEppn)) {
			return true;
		}
		SignBook signBook = signRequest.getParentSignBook();
		Workflow workflow;
		if (signBook != null && signBook.getLiveWorkflow() != null) {
			workflow = signBook.getLiveWorkflow().getWorkflow();
		} else {
			workflow = null;
		}
		if (workflow == null || Boolean.TRUE.equals(signRequest.getDeleted()) || signRequest.getStatus() != SignRequestStatus.pending) {
			return false;
		}
		User user = userService.getByEppn(userEppn);
		boolean workflowManager = user != null
				&& (workflow.getManagers().contains(user.getEmail())
				|| workflow.getDashboardRoles().stream().anyMatch(user.getRoles()::contains));
		boolean recipientCanEditAttachments = isUserInRecipients(signRequest, userEppn)
				&& workflow.getExternalCanEditAttachments();
		return workflowManager || recipientCanEditAttachments;
	}

	private boolean isExternalAttachmentEditingAllowed(SignRequest signRequest, String userEppn) {
		if (signRequest.getParentSignBook() != null
				&& signRequest.getParentSignBook().getLiveWorkflow() != null
				&& signRequest.getParentSignBook().getLiveWorkflow().getWorkflow() != null
				&& !signRequest.getParentSignBook().getLiveWorkflow().getWorkflow().getExternalCanEditAttachments()) {
			User user = userService.getByEppn(userEppn);
			return user != null && user.getUserType() != UserType.external;
		}
		return true;
	}

	private void checkExternalAttachmentEditingPermission(SignRequest signRequest, String userEppn) {
		if (!isExternalAttachmentEditingAllowed(signRequest, userEppn)) {
			throw new AccessDeniedException(messageSource.getMessage("page.denied.title", null, LocaleContextHolder.getLocale()));
		}
	}

	private void addAttachmentToSignRequest(SignRequest signRequest, String authUserEppn, MultipartFile... multipartFiles) throws EsupSignatureIOException {
		User user = userService.getByEppn(authUserEppn);
		for(MultipartFile multipartFile : multipartFiles) {
			try {
				Document document = documentService.createDocument(multipartFile.getInputStream(), user, "attachement_" + signRequest.getAttachments().size() + "_" + multipartFile.getOriginalFilename(), multipartFile.getContentType());
				signRequest.getAttachments().add(document);
				document.setParentId(signRequest.getId());
			} catch (IOException e) {
				throw new EsupSignatureIOException(e.getMessage(), e);
			}
		}
	}

	/**
	 * Supprime une pièce jointe associée à une demande de signature.
	 *
	 * @param id l'identifiant de la demande de signature
	 * @param attachementId l'identifiant de la pièce jointe à supprimer
	 */
	@Transactional
	public void removeAttachement(Long id, Long attachementId) {
		removeAttachement(id, attachementId, null);
	}

	@Transactional
	public void removeAttachement(Long id, Long attachementId, String authUserEppn) {
		signRequestRepository.findByIdForUpdate(id).orElseThrow();
		SignRequest signRequest = getById(id);
		checkNotExpired(signRequest);
		checkExternalAttachmentEditingPermission(signRequest, authUserEppn);
		Document attachement = documentService.getById(attachementId);
		if (!attachement.getParentId().equals(signRequest.getId())) {
			throw new EsupSignatureRuntimeException("Pièce jointe non trouvée ...");
		} else {
			String fileName = attachement.getFileName();
			signRequest.getAttachments().remove(attachement);
			documentService.delete(attachement);
			updateStatus(id, null, BusinessActionType.ATTACHMENT_REMOVED,
					"Suppression d'une pièce jointe", fileName, "SUCCESS", null, null, null, null,
					authUserEppn, authUserEppn);
		}
	}

	/**
	 * Supprime un lien spécifique d'une requête de signature donnée.
	 *
	 * @param id L'identifiant unique de la requête de signature à partir de laquelle le lien sera supprimé.
	 * @param linkId L'identifiant unique du lien à supprimer dans la liste des liens de la requête.
	 */
	@Transactional
	public void removeLink(Long id, Integer linkId, String userEppn, String authUserEppn) {
		SignRequest signRequest = signRequestRepository.findByIdForUpdate(id).orElseThrow();
		checkNotExpired(signRequest);
		checkExternalAttachmentEditingPermission(signRequest, userEppn);
		List<String> links = new ArrayList<>(signRequest.getLinks());
		if (linkId == null || linkId < 0 || linkId >= links.size()) {
			throw new EsupSignatureRuntimeException("Lien non trouvé ...");
		}
		String toRemove = links.get(linkId);
		String addedAction = "signRequest : " + LINK_ADDED_ACTION;
		String removedAction = "signRequest : " + LINK_REMOVED_ACTION;
		boolean creator = userEppn != null && authUserEppn != null && logService.getBySignRequest(id).stream()
				.filter(log -> toRemove.equals(log.getComment()) && "SUCCESS".equals(log.getReturnCode())
						&& (addedAction.equals(log.getAction()) || removedAction.equals(log.getAction())))
				.max(Comparator.comparing(Log::getId))
				.filter(log -> addedAction.equals(log.getAction()) && userEppn.equals(log.getEppn()))
				.isPresent();
		if (!creator) {
			throw new AccessDeniedException(messageSource.getMessage("page.denied.title", null, LocaleContextHolder.getLocale()));
		}
		signRequest.getLinks().remove(toRemove);
		updateStatus(id, null, BusinessActionType.ATTACHMENT_REMOVED,
				LINK_REMOVED_ACTION, toRemove, "SUCCESS", null, null, null, null,
				authUserEppn, authUserEppn);
	}

	@Transactional
	public Long addSpot(Long id, Integer pageNumber, Integer posX, Integer posY, Integer signWidth, Integer signHeight, Integer spotStepNumber) throws EsupSignatureException {
		return addSpot(id, pageNumber, posX, posY, signWidth, signHeight, spotStepNumber, null);
	}

	@Transactional
	public Long addSpot(Long id, Integer pageNumber, Integer posX, Integer posY, Integer signWidth, Integer signHeight, Integer spotStepNumber, Long recipientId) throws EsupSignatureException {
		SignBook signBook = signBookRepository.findBySignRequestIdForUpdate(id).orElseThrow();
		SignRequest signRequest = signBook.getSignRequests().stream()
				.filter(candidateSignRequest -> Objects.equals(candidateSignRequest.getId(), id)).findFirst().orElseThrow();
		if (!canManageSpots(signRequest)) {
			throw new AccessDeniedException(messageSource.getMessage("signSpot.error.readOnly", null, LocaleContextHolder.getLocale()));
		}
		LiveWorkflowStep liveWorkflowStep = signRequest.getParentSignBook().getLiveWorkflow().getLiveWorkflowSteps().get(spotStepNumber - 1);
		Recipient recipient = resolveSpotRecipient(liveWorkflowStep, recipientId);
		if(recipient == null && liveWorkflowStep.getRecipients().size() > 1 && Boolean.TRUE.equals(liveWorkflowStep.getAllSignToComplete())) {
			throw new EsupSignatureException("Impossible d'ajouter un champ signature générique s'il y a plusieurs participants dans l'étape ; merci de cibler un destinataire");
		}
		validateSpotBounds(signRequest, pageNumber, posX, posY, signWidth, signHeight);
		validateSpotMultiplicity(liveWorkflowStep, signRequest, recipient);
		SignRequestParams signRequestParams = signRequestParamsService.createSignRequestParams(pageNumber, posX, posY);
		if(signWidth != null && signHeight != null) {
			signRequestParams.setSignWidth(signWidth);
			signRequestParams.setSignHeight(signHeight);
		}
		int docNumber = getOrderInSignBookOrFallback(signRequest);
		signRequestParams.setSignDocumentNumber(docNumber);
		signRequestParams.setRecipient(recipient);
		liveWorkflowStep.getSignRequestParams().add(signRequestParams);
		return signRequestParams.getId();
	}

    public boolean canManageSpots(SignRequest signRequest) {
        if (signRequest == null || signRequest.hasExpired()
                || (signRequest.getStatus() != SignRequestStatus.draft && signRequest.getStatus() != SignRequestStatus.pending)
                || Boolean.TRUE.equals(signRequest.getDeleted())) {
            return false;
        }
        SignBook signBook = signRequest.getParentSignBook();
        return signBook != null && !Boolean.TRUE.equals(signBook.getDeleted())
                && (signBook.getStatus() == SignRequestStatus.uploading || signBook.getStatus() == SignRequestStatus.draft || signBook.getStatus() == SignRequestStatus.pending);
    }

    private void checkNotExpired(SignRequest signRequest) {
        if (signRequest.hasExpired()) {
            throw new AccessDeniedException(messageSource.getMessage("signRequest.error.expiredReadOnly", null, LocaleContextHolder.getLocale()));
        }
    }

	private void validateSpotMultiplicity(LiveWorkflowStep liveWorkflowStep, SignRequest signRequest, Recipient recipient) throws EsupSignatureException {
		if (liveWorkflowStep.getMultiSign()) {
			return;
		}
		int signDocumentNumber = getOrderInSignBookOrFallback(signRequest);
		boolean occupied = liveWorkflowStep.getSignRequestParams().stream()
				.filter(signRequestParams -> Objects.equals(signRequestParams.getSignDocumentNumber(), signDocumentNumber))
				.anyMatch(signRequestParams -> signRequestParams.getRecipient() == null
						|| recipient == null
						|| Objects.equals(signRequestParams.getRecipient().getId(), recipient.getId()));
		if (occupied) {
			throw new EsupSignatureException(messageSource.getMessage("signSpot.error.multiSign", null, LocaleContextHolder.getLocale()));
		}
	}

	private void validateSpotBounds(SignRequest signRequest, Integer pageNumber, Integer posX, Integer posY, Integer signWidth, Integer signHeight) throws EsupSignatureException {
		if(signRequest.getOriginalDocuments().isEmpty()) {
			return;
		}
		Document document = signRequest.getOriginalDocuments().get(0);
		if(!document.isPdf()) {
			return;
		}
		int resolvedPageNumber = pageNumber == null || pageNumber < 1 ? 1 : pageNumber;
		int resolvedX;
		if (posX == null) {
			resolvedX = 0;
		} else {
			resolvedX = posX;
		}
		int resolvedY;
		if (posY == null) {
			resolvedY = 0;
		} else {
			resolvedY = posY;
		}
		int resolvedWidth;
		if (signWidth == null) {
			resolvedWidth = 200;
		} else {
			resolvedWidth = signWidth;
		}
		int resolvedHeight;
		if (signHeight == null) {
			resolvedHeight = 100;
		} else {
			resolvedHeight = signHeight;
		}
		PdfParameters pdfParameters = pdfService.getPdfParameters(document.getInputStream(), resolvedPageNumber);
		if(pdfParameters == null) {
			return;
		}
		boolean outOfBounds = resolvedWidth <= 0
				|| resolvedHeight <= 0
				|| resolvedX < 0
				|| resolvedY < 0
				|| resolvedX + resolvedWidth > pdfParameters.getWidth()
				|| resolvedY + resolvedHeight > pdfParameters.getHeight();
		if(outOfBounds) {
			throw new EsupSignatureException("L'emplacement de signature doit etre entierement dans une page");
		}
	}

	private Recipient resolveSpotRecipient(LiveWorkflowStep liveWorkflowStep, Long recipientId) throws EsupSignatureException {
		if(recipientId == null) {
			return null;
		}
		Recipient recipient = recipientService.getById(recipientId);
		if(recipient == null || liveWorkflowStep.getRecipients().stream().noneMatch(stepRecipient -> Objects.equals(stepRecipient.getId(), recipient.getId()))) {
			throw new EsupSignatureException("Le destinataire cible n'appartient pas à l'étape sélectionnée");
		}
		return recipient;
	}

	private boolean canUseSpot(SignRequestParams signRequestParams, Set<Long> recipientIds) {
		return signRequestParams.getRecipient() == null
				|| signRequestParams.getRecipient().getId() != null && recipientIds.contains(signRequestParams.getRecipient().getId());
	}

	public List<SignRequestParams> getCurrentStepSignRequestParams(SignRequest signRequest, String userEppn) {
		LiveWorkflowStep currentStep = signRequest.getParentSignBook().getLiveWorkflow().getCurrentStep();
		if(currentStep == null) {
			return List.of();
		}
		User user = userService.getByEppn(userEppn);
		Set<Long> recipientIds = currentStep.getRecipients().stream()
				.filter(recipient -> recipient.getUser().equals(user))
				.filter(recipient -> signRequest.getRecipientHasSigned().isEmpty()
						|| signRequest.getRecipientHasSigned().get(recipient) == null
						|| signRequest.getRecipientHasSigned().get(recipient).getActionType().equals(ActionType.none))
				.map(Recipient::getId)
				.filter(Objects::nonNull)
				.collect(Collectors.toSet());
		if(recipientIds.isEmpty()) {
			return List.of();
		}
		int signOrderNumber = getOrderInSignBookOrFallback(signRequest);
		return currentStep.getSignRequestParams().stream()
				.filter(signRequestParams -> signRequestParams.getSignDocumentNumber().equals(signOrderNumber))
				.filter(signRequestParams -> canUseSpot(signRequestParams, recipientIds))
				.toList();
	}

	@Transactional(readOnly = true)
	public List<SignRequestParams> getDraftSignRequestParams(Long signRequestId, String userEppn) {
		SignRequest signRequest = getById(signRequestId);
		Recipient recipient = getCurrentRecipient(signRequest, userEppn);
		return recipient.getDraftSignRequestParams().stream()
				.filter(signRequestParams -> signRequestParams.getSignRequest() != null)
				.filter(signRequestParams -> Objects.equals(signRequestParams.getSignRequest().getId(), signRequest.getId()))
				.toList();
	}

	@Transactional(readOnly = true)
	public Map<String, String> getDraftDatas(SignRequest signRequest, String userEppn) {
		LiveWorkflowStep currentStep = signRequest.getParentSignBook().getLiveWorkflow().getCurrentStep();
		if (currentStep == null) {
			return Map.of();
		}
		return currentStep.getRecipients().stream()
				.filter(recipient -> recipient.getUser() != null && Objects.equals(recipient.getUser().getEppn(), userEppn))
				.flatMap(recipient -> recipient.getDataDrafts().stream())
				.filter(draft -> Objects.equals(draft.getSignRequest().getId(), signRequest.getId()))
				.findFirst()
				.map(draft -> new LinkedHashMap<>(draft.getDatas()))
				.orElseGet(LinkedHashMap::new);
	}

	@Transactional
	public void saveDraftDatas(Long signRequestId, Map<String, String> datas, String userEppn) throws IOException {
		signBookRepository.findBySignRequestIdForUpdate(signRequestId).orElseThrow();
		SignRequest signRequest = getById(signRequestId);
		checkNotExpired(signRequest);
		Recipient recipient = getCurrentRecipient(signRequest, userEppn);
		Action action = signRequest.getRecipientHasSigned().get(recipient);
		if (signRequest.getStatus() != SignRequestStatus.pending || Boolean.TRUE.equals(signRequest.getDeleted())
				|| (action != null && action.getActionType() != ActionType.none)) {
			throw new ResponseStatusException(HttpStatus.CONFLICT);
		}
		Data data = dataService.getBySignBook(signRequest.getParentSignBook());
		List<Document> documents = getToSignDocuments(signRequestId);
		if ((data != null && data.getForm() != null) || documents.size() != 1 || !documents.get(0).isPdf()) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
		}
		Map<String, String> editableDatas = new LinkedHashMap<>();
		try (InputStream input = documents.get(0).getInputStream()) {
			for (Field field : pdfService.getAcroFormFields(input.readAllBytes())) {
				if (field.getEditable() && datas.containsKey(field.getName()) && datas.get(field.getName()) != null) {
					editableDatas.put(field.getName(), datas.get(field.getName()));
				}
			}
		}
		DataDraft draft = recipient.getDataDrafts().stream()
				.filter(existing -> Objects.equals(existing.getSignRequest().getId(), signRequestId))
				.findFirst().orElse(null);
		if (editableDatas.isEmpty()) {
			if (draft != null) {
				recipient.getDataDrafts().remove(draft);
			}
			return;
		}
		if (draft == null) {
			draft = new DataDraft();
			draft.setRecipient(recipient);
			draft.setSignRequest(signRequest);
			recipient.getDataDrafts().add(draft);
		}
		draft.getDatas().clear();
		draft.getDatas().putAll(editableDatas);
	}

	private void deleteDraftDatas(SignRequest signRequest, String userEppn) {
		LiveWorkflowStep currentStep = signRequest.getParentSignBook().getLiveWorkflow().getCurrentStep();
		if (currentStep != null) {
			currentStep.getRecipients().stream()
					.filter(recipient -> recipient.getUser() != null && Objects.equals(recipient.getUser().getEppn(), userEppn))
					.forEach(recipient -> recipient.getDataDrafts().removeIf(draft -> Objects.equals(draft.getSignRequest().getId(), signRequest.getId())));
		}
	}

	public void checkAnnotationPermission(SignRequest signRequest, List<SignRequestParams> signRequestParams, String userEppn) {
		if (signRequestParams != null
				&& signRequestParams.stream().anyMatch(params -> params.getSignImageNumber() == null || params.getSignImageNumber() < 0)
				&& !isEditable(signRequest.getId(), userEppn)) {
			throw new AccessDeniedException(messageSource.getMessage("page.denied.title", null, LocaleContextHolder.getLocale()));
		}
	}

	@Transactional
	public void saveDraftSignRequestParams(Long signRequestId, List<SignRequestParams> draftSignRequestParams, String userEppn) {
		SignRequest signRequest = getById(signRequestId);
		checkNotExpired(signRequest);
		Recipient recipient = getCurrentRecipient(signRequest, userEppn);
		checkAnnotationPermission(signRequest, draftSignRequestParams, userEppn);
		int signDocumentNumber = getOrderInSignBookOrFallback(signRequest);
		List<SignRequestParams> existingDraftSignRequestParams = recipient.getDraftSignRequestParams().stream()
				.filter(signRequestParams -> signRequestParams.getSignRequest() != null)
				.filter(signRequestParams -> Objects.equals(signRequestParams.getSignRequest().getId(), signRequest.getId()))
				.collect(Collectors.toCollection(ArrayList::new));
		List<SignRequestParams> requestedDraftSignRequestParams;
		if (draftSignRequestParams != null) {
			requestedDraftSignRequestParams = draftSignRequestParams;
		} else {
			requestedDraftSignRequestParams = Collections.emptyList();
		}
		int commonSize = Math.min(existingDraftSignRequestParams.size(), requestedDraftSignRequestParams.size());

		for(int i = 0; i < commonSize; i++) {
			copyDraftSignRequestParams(requestedDraftSignRequestParams.get(i), existingDraftSignRequestParams.get(i));
		}
		for(int i = commonSize; i < requestedDraftSignRequestParams.size(); i++) {
			SignRequestParams signRequestParams = requestedDraftSignRequestParams.get(i);
			signRequestParams.setId(null);
			signRequestParams.setRecipient(null);
			signRequestParams.setImageBase64(null);
			signRequestParams.setSignRequest(signRequest);
			signRequestParams.setSignDocumentNumber(signDocumentNumber);
			recipient.getDraftSignRequestParams().add(signRequestParams);
		}
		for(int i = commonSize; i < existingDraftSignRequestParams.size(); i++) {
			recipient.getDraftSignRequestParams().remove(existingDraftSignRequestParams.get(i));
		}
	}

	private void copyDraftSignRequestParams(SignRequestParams source, SignRequestParams target) {
		target.setPdSignatureFieldName(source.getPdSignatureFieldName());
		target.setStepNumber(source.getStepNumber());
		target.setSignImageNumber(source.getSignImageNumber());
		target.setSignPageNumber(source.getSignPageNumber());
		target.setSignWidth(source.getSignWidth());
		target.setSignHeight(source.getSignHeight());
		target.setxPos(source.getxPos());
		target.setyPos(source.getyPos());
		target.setRotate(source.getRotate());
		target.setExtraText(source.getExtraText());
		target.setIsExtraText(source.getIsExtraText());
		target.setAddWatermark(source.getAddWatermark());
		target.setAllPages(source.getAllPages());
		target.setAddImage(source.getAddImage());
		target.setAddExtra(source.getAddExtra());
		target.setExtraType(source.getExtraType());
		target.setExtraName(source.getExtraName());
		target.setExtraDate(source.getExtraDate());
		target.setExtraOnTop(source.getExtraOnTop());
		target.setTextPart(source.getTextPart());
		target.setSignScale(source.getSignScale());
		target.setRed(source.getRed());
		target.setGreen(source.getGreen());
		target.setBlue(source.getBlue());
		target.setFontSize(source.getFontSize());
		target.setStrokeWidth(source.getStrokeWidth());
		target.setConstrainToSignatureField(source.getConstrainToSignatureField());
		target.setImageBase64(null);
	}

	@Transactional
	public void deleteDraftSignRequestParams(Long signRequestId, String userEppn) {
		SignRequest signRequest = getById(signRequestId);
		Recipient recipient = getCurrentRecipient(signRequest, userEppn);
		deleteDraftSignRequestParams(recipient, signRequest);
	}

	private void deleteDraftSignRequestParams(Recipient recipient, SignRequest signRequest) {
		recipient.getDraftSignRequestParams().removeIf(signRequestParams -> signRequestParams.getSignRequest() != null
				&& Objects.equals(signRequestParams.getSignRequest().getId(), signRequest.getId()));
	}

	private Recipient getCurrentRecipient(SignRequest signRequest, String userEppn) {
		Recipient recipient = null;
		if (signRequest != null && signRequest.getParentSignBook().getLiveWorkflow().getCurrentStep() != null) {
			recipient = signRequest.getParentSignBook().getLiveWorkflow().getCurrentStep().getRecipients().stream()
					.filter(currentRecipient -> currentRecipient.getUser() != null)
					.filter(currentRecipient -> Objects.equals(currentRecipient.getUser().getEppn(), userEppn))
					.findFirst().orElse(null);
		}
		if (recipient == null) {
			Long signRequestId = null;
			if (signRequest != null) {
				signRequestId = signRequest.getId();
			}
			logger.error(messageSource.getMessage("signRequest.error.currentRecipientConflict", null, LocaleContextHolder.getLocale()),
					signRequestId, userEppn);
			throw new ResponseStatusException(HttpStatus.CONFLICT);
		}
		return recipient;
	}

	/**
	 * Ajoute un commentaire ou un emplacement de signature à une demande de signature.
	 *
	 * @param id l'identifiant de la demande de signature
	 * @param commentText le texte du commentaire
	 * @param commentPageNumber le numéro de page où le commentaire doit être placé
	 * @param commentPosX la position horizontale du commentaire (X)
	 * @param commentPosY la position verticale du commentaire (Y)
	 * @param commentWidth la largeur du commentaire (optionnel)
	 * @param commentHeight la hauteur du commentaire (optionnel)
	 * @param postit indique si le commentaire est un post-it ("on") ou non
	 * @param spotStepNumber le numéro de l'étape du processus de signature à laquelle l'emplacement se réfère (optionnel)
	 * @param authUserEppn le eppn de l'utilisateur authentifié qui effectue l'opération
	 * @param userEppn le eppn de l'utilisateur pour lequel le post-it doit être envoyé
	 * @param forceSend indique s'il faut forcer l'envoi du post-it par email, même si la configuration globale ne l'exige pas
	 * @return l'identifiant du commentaire créé, ou null si l'opération n'est pas autorisée
	 */
	@Transactional
	public Long addComment(Long id, String commentText, Integer commentPageNumber, Integer commentPosX, Integer commentPosY, Integer commentWidth, Integer commentHeight, String postit, Integer spotStepNumber, String authUserEppn, String userEppn, boolean forceSend) throws EsupSignatureException {
		SignRequest signRequest = signRequestRepository.findByIdForUpdate(id).orElseThrow();
		checkNotExpired(signRequest);
		User user = userService.getByEppn(userEppn);
		if(signRequest.getParentSignBook().getLiveWorkflow().getWorkflow() != null && signRequest.getParentSignBook().getLiveWorkflow().getWorkflow().getExternalCanEdit() == false && user.getUserType().equals(UserType.external)) {
			return null;
		}
		Comment comment = commentService.create(id, commentText, commentPosX, commentPosY, commentPageNumber, spotStepNumber, "on".equals(postit), null, authUserEppn);
		if(commentWidth != null && commentHeight != null) {
			comment.setSignWidth(commentWidth);
			comment.setSignHeight(commentHeight);
		}
		if (!(spotStepNumber != null && spotStepNumber > 0)) {
			updateStatus(signRequest.getId(), null, BusinessActionType.COMMENT_ADDED, "Ajout d'un commentaire", commentText, "SUCCESS", commentPageNumber, commentPosX, commentPosY, null, authUserEppn, authUserEppn);
			if ((globalProperties.getSendPostitByEmail() || forceSend)) {
				signRequestCommentNotificationService.queueNotification(signRequest, comment, userEppn, forceSend);
			}
		} else {
			updateStatus(signRequest.getId(), null, BusinessActionType.DOCUMENT_ANNOTATED, "Ajout d'un emplacement de signature", commentText, "SUCCESS", commentPageNumber, commentPosX, commentPosY, null, authUserEppn, authUserEppn);
		}
		return comment.getId();
	}

	/**
	 * Retourne le nombre de demandes de signature en attente pour un utilisateur donné.
	 *
	 * @param userEppn l'identifiant EPPN de l'utilisateur
	 * @return le nombre de demandes de signature en attente
	 */
	public Long getNbPendingSignRequests(String userEppn) {
		User user = userService.getByEppn(userEppn);
		return signBookRepository.countByCreateByEppnAndStatus(user, SignRequestStatus.pending);
	}

	/**
	 * Renvoie le nombre de demandes de signature ayant le statut "brouillon" pour un utilisateur donné.
	 *
	 * @param userEppn le eppn de l'utilisateur dont les demandes de signature doivent être comptées
	 * @return le nombre de demandes de signature avec le statut "brouillon" associées à l'utilisateur donné
	 */
	public Long getNbDraftSignRequests(String userEppn) {
		return signRequestRepository.countByCreateByEppnAndStatus(userEppn, SignRequestStatus.draft);
	}

	/**
	 * Fournit le fichier original associé à une requête de signature donnée.
	 *
	 * @param signRequestId l'identifiant de la requête de signature pour laquelle le fichier original est demandé.
	 * @param httpServletResponse l'objet HttpServletResponse dans lequel le fichier sera écrit.
	 * @throws IOException si une erreur d'entrée/sortie survient pendant l'écriture du fichier dans la réponse.
	 */
	@Transactional
	public void getOriginalFileResponse(Long signRequestId, HttpServletResponse httpServletResponse) throws IOException {
		SignRequest signRequest = getById(signRequestId);
		webUtilsService.copyFileStreamToHttpResponse(signRequest.getOriginalDocuments().get(0).getFileName(), signRequest.getOriginalDocuments().get(0).getContentType(), "attachment", signRequest.getOriginalDocuments().get(0).getInputStream(), httpServletResponse);
	}

	/**
	 * Récupère une pièce jointe associée à une requête de signature et écrit son contenu dans la réponse HTTP.
	 *
	 * @param signRequestId l'identifiant de la requête de signature
	 * @param attachementId l'identifiant de la pièce jointe à récupérer
	 * @param httpServletResponse la réponse HTTP dans laquelle le contenu de la pièce jointe sera écrit
	 * @return true si la pièce jointe est trouvée et correctement copiée dans la réponse, false sinon
	 * @throws IOException si une erreur d'entrée/sortie survient lors de l'écriture du fichier dans la réponse HTTP
	 */
	@Transactional
	public boolean getAttachmentResponse(Long signRequestId, Long attachementId, HttpServletResponse httpServletResponse) throws IOException {
		SignRequest signRequest = getById(signRequestId);
		Document attachement = documentService.getById(attachementId);
		if (attachement != null && attachement.getParentId().equals(signRequest.getId())) {
			webUtilsService.copyFileStreamToHttpResponse(attachement.getFileName(), attachement.getContentType(), "attachment", attachement.getInputStream(), httpServletResponse);
			return true;
		}
		return false;
	}

	/**
	 * Récupère une pièce jointe associée à une requête de signature et écrit son contenu dans la réponse HTTP.
	 *
	 * @param signRequestId l'identifiant de la requête de signature
	 * @param attachementId l'identifiant de la pièce jointe à récupérer
	 * @param httpServletResponse la réponse HTTP dans laquelle le contenu de la pièce jointe sera écrit
	 * @return true si la pièce jointe est trouvée et correctement copiée dans la réponse, false sinon
	 * @throws IOException si une erreur d'entrée/sortie survient lors de l'écriture du fichier dans la réponse HTTP
	 */
	@Transactional
	public boolean getAttachmentInlineResponse(Long signRequestId, Long attachementId, HttpServletResponse httpServletResponse) throws IOException {
		SignRequest signRequest = getById(signRequestId);
		Document attachement = documentService.getById(attachementId);
		if (attachement != null && attachement.getParentId().equals(signRequest.getId())) {
			webUtilsService.copyFileStreamToHttpResponse(attachement.getFileName(), attachement.getContentType(), "inline", attachement.getInputStream(), httpServletResponse);
			return true;
		}
		return false;
	}

	/**
	 * Fournit un fichier à signer, en fonction de l'état de la requête de signature et des paramètres fournis.
	 *
	 * @param signRequestId L'identifiant unique de la requête de signature.
	 * @param disposition La disposition de contenu HTTP (par exemple, "inline" ou "attachment").
	 * @param httpServletResponse La réponse HTTP dans laquelle le fichier sera injecté.
	 * @param force Indique si l'action doit être forcée, même si certaines restrictions sont imposées (par exemple, le téléchargement avant la fin du circuit).
	 * @throws IOException Si une erreur d'entrée/sortie survient lors de la copie du fichier dans la réponse.
	 * @throws EsupSignatureRuntimeException Si une erreur non contrôlée spécifique à l'application survient.
	 * @throws EsupSignatureException Si une exception liée à la logique métier survient, comme une interdiction de téléchargement.
	 */
	@Transactional(readOnly = true)
	public void getToSignFileResponse(Long signRequestId, String disposition, HttpServletResponse httpServletResponse, boolean force) throws IOException, EsupSignatureRuntimeException, EsupSignatureException {
		SignRequest signRequest = getById(signRequestId);
		if (signRequest == null) {
			throw new ResponseStatusException(HttpStatus.NOT_FOUND);
		}
		if (!force && !canDownloadDocument(signRequest)) {
			throw new ResponseStatusException(HttpStatus.FORBIDDEN);
		}
        if (!ArchiveStatus.cleaned.equals(signRequest.getParentSignBook().getArchiveStatus())) {
            List<Document> documents = getToSignDocuments(signRequest.getId());
            if (documents.isEmpty()) {
                documents = signRequest.getOriginalDocuments();
            }
            if (!documents.isEmpty()) {
                Document document = documents.get(0);
                webUtilsService.copyFileStreamToHttpResponse(document.getFileName(), document.getContentType(), disposition, document.getInputStream(), httpServletResponse);
                return;
            }
        }
        FsFile fsFile = getLastSignedFsFile(signRequest);
        if (fsFile == null || fsFile.getInputStream() == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        webUtilsService.copyFileStreamToHttpResponse(fsFile.getName(), fsFile.getContentType(), disposition, fsFile.getInputStream(), httpServletResponse);
	}

	@Transactional(readOnly = true)
	public byte[] getLayeredPdfAtStep(Long signRequestId, int stepNumber) throws IOException, EsupSignatureException {
		if (stepNumber < 0) {
			throw new EsupSignatureException("Étape invalide : " + stepNumber);
		}
		SignRequest signRequest = getById(signRequestId);
		if (!canDownloadLayeredPdfAtStep(signRequest, stepNumber)) {
			throw new ResponseStatusException(HttpStatus.FORBIDDEN);
		}

		if (stepNumber == 0 && signRequest.getOriginalDocuments() != null && !signRequest.getOriginalDocuments().isEmpty()) {
			return signRequest.getOriginalDocuments().get(0).getInputStream().readAllBytes();
		}

		InputStream inputStream;
		String contentType;
		if (!signRequest.getParentSignBook().getArchiveStatus().equals(ArchiveStatus.cleaned)) {
			List<Document> documents = getToSignDocuments(signRequest.getId());
			Document document;
			if(!documents.isEmpty()) {
				document = documents.get(0);
			} else {
				document = signRequest.getOriginalDocuments().get(0);
			}
			inputStream = document.getInputStream();
			contentType = document.getContentType();
		} else {
			FsFile fsFile = getLastSignedFsFile(signRequest);
			inputStream = fsFile.getInputStream();
			contentType = fsFile.getContentType();
		}

		if (contentType == null || !contentType.toLowerCase(Locale.ROOT).contains("pdf")) {
			// Pas de gestion des calques si ce n'est pas un PDF
			return inputStream.readAllBytes();
		}

		byte[] pdfBytes = inputStream.readAllBytes();
		Set<Long> stepIds = signRequest.getParentSignBook().getLiveWorkflow().getLiveWorkflowSteps().stream()
				.limit(stepNumber).map(LiveWorkflowStep::getId).collect(Collectors.toSet());
		return pdfService.removeOptionalContentAfterSteps(pdfBytes, stepIds);
	}

	public boolean canDownloadDocument(SignRequest signRequest) {
		if (signRequest == null || signRequest.getStatus() == null) {
			return false;
		}
		if (signRequest.getStatus().equals(SignRequestStatus.completed)
				|| signRequest.getStatus().equals(SignRequestStatus.exported)
				|| signRequest.getStatus().isRefusedOrExpired()
				|| signRequest.getStatus().equals(SignRequestStatus.archived)
				|| signRequest.getStatus().equals(SignRequestStatus.cleaned)
				|| ArchiveStatus.archived.equals(signRequest.getArchiveStatus())
				|| ArchiveStatus.cleaned.equals(signRequest.getArchiveStatus())) {
			return true;
		}
		return !(signRequest.getParentSignBook() != null
				&& signRequest.getParentSignBook().getLiveWorkflow() != null
				&& signRequest.getParentSignBook().getLiveWorkflow().getWorkflow() != null
				&& BooleanUtils.isTrue(signRequest.getParentSignBook().getLiveWorkflow().getWorkflow().getForbidDownloadsBeforeEnd()));
	}

	public boolean canDownloadLayeredPdfAtStep(SignRequest signRequest, int stepNumber) {
		if (!canDownloadDocument(signRequest) || stepNumber < 0) {
			return false;
		}
		if (signRequest.getStatus().equals(SignRequestStatus.completed)
				|| signRequest.getStatus().equals(SignRequestStatus.exported)
				|| signRequest.getStatus().isRefusedOrExpired()
				|| signRequest.getArchiveStatus().equals(ArchiveStatus.archived)
				|| signRequest.getArchiveStatus().equals(ArchiveStatus.cleaned)) {
			return true;
		}
		if (stepNumber == 0) {
			return false;
		}
		if (signRequest.getParentSignBook() == null
				|| signRequest.getParentSignBook().getLiveWorkflow() == null
				|| signRequest.getParentSignBook().getLiveWorkflow().getCurrentStepNumber() == null) {
			return false;
		}
		if (signRequest.getParentSignBook().getLiveWorkflow().getLiveWorkflowSteps() != null
				&& stepNumber > signRequest.getParentSignBook().getLiveWorkflow().getLiveWorkflowSteps().size()) {
			return false;
		}
		return stepNumber < signRequest.getParentSignBook().getLiveWorkflow().getCurrentStepNumber();
	}

    @Transactional
    public boolean transmitSignedDocument(Long id, String recipient, String authUserEppn, String comment) throws MessagingException, IOException, EsupSignatureFsException {
        SignRequest request = getById(id);
        if (!Boolean.TRUE.equals(globalProperties.getEnableSendByEmail()) || request == null || !EnumSet.of(SignRequestStatus.completed, SignRequestStatus.exported,
                SignRequestStatus.archived, SignRequestStatus.cleaned).contains(request.getStatus())
                || !canDownloadDocument(request)) {
            throw new AccessDeniedException(messageSource.getMessage("signRequest.transmit.unavailable", null, LocaleContextHolder.getLocale()));
        }
        User sender = userService.getByEppn(authUserEppn);
        if (sender == null) {
            throw new AccessDeniedException(messageSource.getMessage("signRequest.transmit.unavailable", null, LocaleContextHolder.getLocale()));
        }
        FsFile file = getLastSignedFsFile(request);
        try (InputStream input = file.getInputStream()) {
            if (!mailService.transmitSignedFile(request, file, recipient, sender, comment)) {
                return false;
            }
        }
        String action = messageSource.getMessage(BusinessActionType.DOCUMENT_TRANSMITTED_BY_EMAIL.getMessageKey(), null, LocaleContextHolder.getLocale());
        String transmissionComment = messageSource.getMessage("signRequest.transmit.discussion", new Object[]{recipient}, LocaleContextHolder.getLocale());
        updateStatus(id, null, BusinessActionType.DOCUMENT_TRANSMITTED_BY_EMAIL, action, transmissionComment,
                "SUCCESS", null, null, null, null, authUserEppn, authUserEppn);
        commentService.create(id, transmissionComment, 0, 0, 0, null, false, null, authUserEppn);
        return true;
    }

	/**
	 * Génère une réponse contenant un document prêt à être signé, ou un fichier signé avec un QR code,
	 * et l'écrit dans la réponse HTTP fournie.
	 *
	 * @param signRequestId l'identifiant de la requête de signature
	 * @param httpServletResponse l'objet HttpServletResponse dans lequel le fichier sera écrit
	 * @throws IOException si une erreur d'entrée/sortie se produit
	 * @throws EsupSignatureRuntimeException si une erreur spécifique à l'application survient pendant le traitement
	 * @throws WriterException si une erreur survient lors de la génération du QR code
	 */
	@Transactional(readOnly = true)
	public void getToSignFileResponseWithCode(Long signRequestId, HttpServletResponse httpServletResponse) throws IOException, EsupSignatureRuntimeException, WriterException {
		SignRequest signRequest = getById(signRequestId);
		if (signRequest.getParentSignBook().getArchiveStatus().equals(ArchiveStatus.none)) {
			List<Document> documents = getToSignDocuments(signRequest.getId());
			Document document;
			if(!documents.isEmpty()) {
				document = documents.get(0);
			} else {
				document = signRequest.getOriginalDocuments().get(0);
			}
			InputStream inputStream = pdfService.addQrCode(signRequest, document.getInputStream());
			try (inputStream) {
				byte[] copy = pdfService.flattenForPrinting(inputStream.readAllBytes());
				webUtilsService.copyFileStreamToHttpResponse("print-copy-" + document.getFileName(), document.getContentType(), "attachment", new ByteArrayInputStream(copy), httpServletResponse);
			}
		} else {
			FsFile fsFile = getLastSignedFsFile(signRequest);
			InputStream inputStream = pdfService.addQrCode(signRequest, fsFile.getInputStream());
			try (inputStream) {
				byte[] copy = pdfService.flattenForPrinting(inputStream.readAllBytes());
				webUtilsService.copyFileStreamToHttpResponse("print-copy-" + fsFile.getName(), fsFile.getContentType(), "attachment", new ByteArrayInputStream(copy), httpServletResponse);
			}
		}
	}


	/**
	 * Fournit un fichier signé accompagné de son rapport.
	 *
	 * @param signRequestId l'identifiant de la requête de signature.
	 * @param httpServletResponse la réponse HTTP dans laquelle le fichier est transmis.
	 * @param force un indicateur permettant de forcer le téléchargement même si certaines restrictions sont en place.
	 * @throws Exception si une erreur survient durant le traitement, notamment si les restrictions de téléchargement ne sont pas respectées.
	 */
	@Transactional
	public void getSignedFileAndReportResponse(Long signRequestId, HttpServletResponse httpServletResponse, boolean force) throws Exception {
		SignRequest signRequest = getById(signRequestId);
		checkReportDownloadAllowed(signRequest, force);
		webUtilsService.copyFileStreamToHttpResponse(signRequest.getParentSignBook().getSubject() + "-avec_rapport.zip", "application/zip; charset=utf-8", "attachment", new ByteArrayInputStream(getZipWithDocAndReport(signRequest)), httpServletResponse);
	}

	@Transactional
	public void getProofDossierResponse(Long signRequestId, HttpServletResponse response, boolean force) throws Exception {
		SignRequest signRequest = getById(signRequestId);
		checkReportDownloadAllowed(signRequest, force);
		byte[] pdf = generateReport(signRequest, false);
		webUtilsService.copyFileStreamToHttpResponse(signRequest.getParentSignBook().getSubject() + "-dossier-de-preuve.pdf",
				"application/pdf", "inline", new ByteArrayInputStream(pdf), response);
	}

	private void checkReportDownloadAllowed(SignRequest signRequest, boolean force) {
		if (!force && !canDownloadDocument(signRequest)) {
			throw new ResponseStatusException(HttpStatus.FORBIDDEN);
		}
	}

	/**
	 * Génère et retourne un fichier ZIP contenant les documents et un rapport associés à une demande de signature.
	 *
	 * @param signRequest la demande de signature pour laquelle les documents et le rapport doivent être générés
	 * @return un tableau d'octets représentant le fichier ZIP généré
	 * @throws Exception si une erreur survient lors de la génération du fichier ZIP
	 */
	@Transactional
	public byte[] getZipWithDocAndReport(SignRequest signRequest) throws Exception {
        return generateReport(signRequest, true);
    }

    private byte[] generateReport(SignRequest signRequest, boolean archive) throws Exception {
        FsFile file = resolveAuditExportDocument(signRequest);
        try (InputStream input = file.getInputStream()) {
            byte[] bytes = input.readAllBytes();
            return archive
                    ? auditReportService.generateZip(signRequest, file.getName(), file.getContentType(), bytes)
                    : auditReportService.generatePdf(signRequest, file.getName(), file.getContentType(), bytes);
        }
    }

	private FsFile resolveAuditExportDocument(SignRequest signRequest) throws EsupSignatureException, EsupSignatureFsException {
		if (!signRequest.getArchiveStatus().equals(ArchiveStatus.none)) {
			return getLastSignedFsFile(signRequest);
		}
		if (signRequest.getStatus().equals(SignRequestStatus.completed)
				|| signRequest.getStatus().equals(SignRequestStatus.exported)
				|| signRequest.getStatus().isRefusedOrExpired()
				|| signRequest.getStatus().equals(SignRequestStatus.archived)
				|| signRequest.getStatus().equals(SignRequestStatus.cleaned)) {
			List<Document> documents = getToSignDocuments(signRequest.getId());
			if (documents.size() == 1) {
				Document document = documents.get(0);
				return new FsFile(document.getInputStream(), document.getFileName(), document.getContentType());
			}
		}
		throw new EsupSignatureException("Impossible de générer le zip, la demande n'est pas signée");
	}

	/**
	 * Fournit document donné via son id.
	 *
	 * @param documentId L'identifiant du document à télécharger.
	 * @param httpServletResponse L'objet HttpServletResponse dans lequel le contenu du fichier doit être écrit.
	 * @throws IOException Si une erreur d'entrée/sortie se produit lors de l'écriture dans la réponse HTTP.
	 * @throws EsupSignatureRuntimeException Si le téléchargement du fichier est interdit en fonction des règles métier (par exemple : workflow interdit les téléchargements avant sa
	 *  fin).
	 */
	@Transactional
	public void getFileResponse(Long documentId, HttpServletResponse httpServletResponse) throws IOException {
		getFileResponse(documentId, "attachment", httpServletResponse);
	}

	@Transactional
	public void getFileInlineResponse(Long documentId, HttpServletResponse httpServletResponse) throws IOException {
		getFileResponse(documentId, "inline", httpServletResponse);
	}

	private void getFileResponse(Long documentId, String disposition, HttpServletResponse httpServletResponse) throws IOException {
		Document document = documentService.getById(documentId);
		SignRequest signRequest = getById(document.getParentId());
		if(SecurityContextHolder.getContext().getAuthentication().getAuthorities()
				.stream()
				.noneMatch(grantedAuthority -> grantedAuthority.getAuthority().equals("ROLE_ADMIN"))
				&&
				!canDownloadDocument(signRequest)) {
			throw new EsupSignatureRuntimeException("Téléchargement interdit avant la fin du circuit");
		}
		webUtilsService.copyFileStreamToHttpResponse(document.getFileName(), document.getContentType(), disposition, document.getInputStream(), httpServletResponse);
	}

	/**
	 * Récupère la liste des pièces jointes associées à une demande de signature donnée.
	 *
	 * @param signRequestId l'identifiant de la demande de signature pour laquelle récupérer les pièces jointes
	 * @return une liste de documents représentant les pièces jointes associées à la demande de signature
	 */
	@Transactional
	public List<Document> getAttachments(Long signRequestId) {
		SignRequest signRequest = getById(signRequestId);
		return new ArrayList<>(signRequest.getAttachments());
	}

    @Transactional
    public void autoReplaySignBook(Long id) throws EsupSignatureMailException {
        SignBook signBook = signBookRepository.findByIdForUpdate(id).orElse(null);
        Date now = new Date();
        if (signBook != null && SignRequestStatus.pending.equals(signBook.getStatus())
                && !Boolean.TRUE.equals(signBook.getDeleted())
                && (signBook.getExpireDate() == null || signBook.getExpireDate().after(now))
                && signBook.getLiveWorkflow() != null && signBook.getLiveWorkflow().getWorkflow() != null
                && signBook.getLiveWorkflow().getWorkflow().getNbDaysBeforeAutoReplay() != null
                && signBook.getLiveWorkflow().getWorkflow().getNbDaysBeforeAutoReplay() > 0) {
            Date referenceDate = signBook.getUpdateDate();
            if (signBook.getLastNotifDate() != null
                    && (referenceDate == null || signBook.getLastNotifDate().after(referenceDate))) {
                referenceDate = signBook.getLastNotifDate();
            }
            int days = signBook.getLiveWorkflow().getWorkflow().getNbDaysBeforeAutoReplay();
            if (referenceDate != null
                    && !referenceDate.toInstant().plus(days, ChronoUnit.DAYS).isAfter(now.toInstant())) {
                for (SignRequest signRequest : signBook.getSignRequests()) {
                    if (SignRequestStatus.pending.equals(signRequest.getStatus())
                            && !Boolean.TRUE.equals(signRequest.getDeleted())) {
                        sendReplayNotifications(signRequest, getNotifiableRecipients(signBook));
                        break;
                    }
                }
            }
        }
    }

	/**
	 * Relance une notification pour une demande de signature si les conditions sont remplies.
	 *
	 * @param id l'identifiant de la demande de signature
	 * @param userEppn l'identifiant eppn de l'utilisateur demandant la relance
	 * @return un booléen indiquant si la notification a été relancée avec succès
	 * @throws EsupSignatureMailException si une erreur survient lors de l'envoi de l'email
	 */
	@Transactional
	public boolean replayNotif(Long id, String userEppn) throws EsupSignatureMailException {
		return replayNotif(id, userEppn, false);
	}

	@Transactional
	public boolean replayNotif(Long id, String userEppn, boolean internalOnly) throws EsupSignatureMailException {
		SignBook signBook = signBookRepository.findBySignRequestIdForUpdate(id).orElse(null);
		if (signBook == null || !SignRequestStatus.pending.equals(signBook.getStatus())) {
			return false;
		}
		SignRequest signRequest = this.getById(id);
		if (signRequest == null || !SignRequestStatus.pending.equals(signRequest.getStatus())
				|| !canReplayNotif(signRequest, userEppn)
				|| isSelfReplayBlocked(signBook, userEppn)) {
			return false;
		}
		List<Recipient> recipients = getReplayRecipients(signBook).stream()
				.filter(recipient -> !internalOnly || !UserType.external.equals(recipient.getUser().getUserType()))
				.toList();
		if (recipients.isEmpty()) {
			return false;
		}
		sendReplayNotifications(signRequest, recipients);
		return true;
	}

	/** Envoie les relances après vérification des droits ou restauration autorisée. */
	@Transactional
	public void sendReplayNotifications(SignRequest signRequest) throws EsupSignatureMailException {
		sendReplayNotifications(signRequest, getNotifiableRecipients(signRequest.getParentSignBook()));
	}

	private void sendReplayNotifications(SignRequest signRequest, List<Recipient> recipients) throws EsupSignatureMailException {
		logger.info("sending replay for signRequest : " + signRequest.getId());
		Set<String> notifiedEmails = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
		for (Recipient recipient : recipients) {
			if (!notifiedEmails.add(recipient.getUser().getEmail())) {
				continue;
			}
			if (UserType.external.equals(recipient.getUser().getUserType())) {
				Otp otp = otpService.generateOtpForReplay(signRequest.getParentSignBook().getId(), recipient.getUser().getId(), recipient.getUser().getPhone());
				if (otp != null) {
					mailService.sendSignRequestReplayAlertOtp(otp, signRequest.getParentSignBook());
				}
			} else {
				mailService.sendSignRequestReplayAlert(Collections.singletonList(recipient.getUser().getEmail()), signRequest);
			}
		}
	}

	/** Vérifie si une demande peut être relancée depuis les listes. */
	public boolean isDisplayNotif(SignBook signBook, String status, String creatorEppn, String userEppn, User user) {
		if (signBook == null || userEppn == null) {
			return false;
		}
		return SignRequestStatus.pending.equals(signBook.getStatus())
				&& SignRequestStatus.pending.name().equals(status)
				&& canReplayNotif(signBook, creatorEppn, userEppn, user)
				&& !isSelfReplayBlocked(signBook, userEppn)
				&& !getReplayRecipients(signBook).isEmpty();
	}

	private List<Recipient> getReplayRecipients(SignBook signBook) {
		boolean internalReplayAvailable = isInternalReplayAvailable(signBook);
		return getNotifiableRecipients(signBook).stream()
				.filter(recipient -> internalReplayAvailable || UserType.external.equals(recipient.getUser().getUserType()))
				.toList();
	}

	public boolean isInternalReplayAvailable(SignBook signBook) {
		Date referenceDate = signBook.getLastNotifDate();
		if (referenceDate == null) {
			referenceDate = signBook.getCreateDate();
		}
		return referenceDate != null
				&& Duration.between(referenceDate.toInstant(), new Date().toInstant()).toHours() >= globalProperties.getHoursBeforeRefreshNotif();
	}

	/** Charge la demande et vérifie ses droits dans la même session Hibernate. */
	@Transactional(readOnly = true)
	public boolean canReplayNotifById(Long id, String userEppn) {
		return id != null && userEppn != null && canReplayNotif(getById(id), userEppn);
	}

	@Transactional(readOnly = true)
	public boolean canReplayNotifForSignBook(Long signRequestId, Long signBookId, String userEppn) {
		if (signRequestId == null || signBookId == null) {
			return false;
		}
		SignRequest signRequest = getById(signRequestId);
		return signRequest != null && SignRequestStatus.pending.equals(signRequest.getStatus())
				&& signRequest.getParentSignBook() != null && signBookId.equals(signRequest.getParentSignBook().getId())
				&& SignRequestStatus.pending.equals(signRequest.getParentSignBook().getStatus())
				&& canReplayNotif(signRequest, userEppn)
				&& !isSelfReplayBlocked(signRequest.getParentSignBook(), userEppn);
	}

	/** Vérifie les droits de relance, indépendamment du délai et de l'état de la demande. */
	public boolean canReplayNotif(SignRequest signRequest, String userEppn) {
		if (signRequest == null || userEppn == null || signRequest.getParentSignBook() == null) {
			return false;
		}
		return canReplayNotif(signRequest.getParentSignBook(),
				signRequest.getCreateBy() != null ? signRequest.getCreateBy().getEppn() : null, userEppn, userService.getByEppn(userEppn));
	}

	private boolean canReplayNotif(SignBook signBook, String creatorEppn, String userEppn, User user) {
		Workflow workflow = signBook.getLiveWorkflow() != null ? signBook.getLiveWorkflow().getWorkflow() : null;
		boolean managerCanReplay = workflow != null && user != null
				&& (workflow.getManagers().contains(user.getEmail())
				|| !Collections.disjoint(workflow.getDashboardRoles(), user.getRoles()));
		boolean creatorCanReplay = userEppn.equals(creatorEppn)
				&& (workflow == null
				|| workflow.getCreateBy() != null && userEppn.equals(workflow.getCreateBy().getEppn())
				|| BooleanUtils.isTrue(workflow.getAuthorizeReplayByCreator()));
		return userEppn.equals("system") || creatorCanReplay || managerCanReplay;
	}

	public boolean isReplayParticipant(SignBook signBook, String userEppn) {
		if (userEppn != null && signBook.getLiveWorkflow() != null
				&& signBook.getLiveWorkflow().getCurrentStep() != null) {
			return signBook.getLiveWorkflow().getCurrentStep().getRecipients().stream()
					.anyMatch(recipient -> recipient.getUser() != null
							&& userEppn.equals(recipient.getUser().getEppn()));
		}
		return false;
	}

	public boolean isSelfReplayBlocked(SignBook signBook, String userEppn) {
		return isReplayParticipant(signBook, userEppn)
				&& signBook.getLiveWorkflow().getCurrentStep().getRecipients().stream()
				.filter(recipient -> recipient.getUser() != null).count() == 1;
	}

	private List<Recipient> getNotifiableRecipients(SignBook signBook) {
		LiveWorkflow liveWorkflow = signBook.getLiveWorkflow();
		if (liveWorkflow == null || liveWorkflow.getCurrentStep() == null) {
			return Collections.emptyList();
		}
		Set<Long> signedRecipientIds = signBook.signedRecipientIds();
		return liveWorkflow.getCurrentStep().getRecipients().stream()
				.filter(recipient -> !Boolean.TRUE.equals(recipient.getSigned()))
				.filter(recipient -> recipient.getUser() != null && recipient.getUser().getEmail() != null)
				.filter(recipient -> !UserType.external.equals(recipient.getUser().getUserType())
						|| !signedRecipientIds.contains(recipient.getId()))
				.collect(Collectors.toList());
	}

	/**
	 * Récupère une liste de demandes de signature pour lesquelles le destinataire n'est pas présent
	 * dans le système de gestion d'annuaire (LDAP) ou possède un type d'utilisateur externe ou Shibboleth.
	 *
	 * @param eppn L'identifiant unique de la personne (EPPN) ayant créé les demandes de signature.
	 * @return Une liste de demandes de signature (SignRequest) correspondant aux critères de filtrage.
	 */
	@Transactional
	public List<SignRequest> getRecipientNotPresentSignRequests(String eppn) {
		List<SignRequest> signRequests = signRequestRepository.findByCreateByEppnAndStatus(eppn, SignRequestStatus.pending);
		List<SignRequest> recipientNotPresentsignRequests = new ArrayList<>(signRequests);
		for(SignRequest signRequest : signRequests) {
			List<Recipient> recipients = signRequest.getParentSignBook().getLiveWorkflow().getCurrentStep().getRecipients();
			for(Recipient recipient : recipients) {
				User user = recipient.getUser();
				if(userService.findPersonLdapLightByUser(user) != null
						|| user.getUserType().equals(UserType.external)
						|| user.getUserType().equals(UserType.shib)) {
					recipientNotPresentsignRequests.remove(signRequest);
				}
			}
		}
		return recipientNotPresentsignRequests;
	}

	/**
	 * Retourne une liste de paramètres de demande de signature pour l'utilisateur spécifié et l'identifiant donné.
	 *
	 * @param id L'identifiant de la demande de signature.
	 * @param userEppn L'identifiant EPPN de l'utilisateur pour lequel les paramètres de signature sont à récupérer.
	 * @return Une liste de paramètres de demande de signature (SignRequestParams) que l'utilisateur peut utiliser, en se basant sur l'état actuel du flux de travail et de la demande
	 *  de signature.
	 */
	@Transactional
	public List<SignRequestParams> getToUseSignRequestParams(Long id, String userEppn) {
		User user = userService.getByEppn(userEppn);
		List<SignRequestParams> toUserSignRequestParams = new ArrayList<>();
		SignRequest signRequest = getById(id);
		if(signRequest.getParentSignBook().getLiveWorkflow().getCurrentStep() != null) {
			boolean currentUserCanUseCurrentStep = signRequest.getParentSignBook().getLiveWorkflow().getCurrentStep().getRecipients().stream()
					.filter(recipient -> recipient.getUser().equals(user))
					.anyMatch(recipient -> signRequest.getRecipientHasSigned().isEmpty()
							|| signRequest.getRecipientHasSigned().get(recipient) == null
							|| signRequest.getRecipientHasSigned().get(recipient).getActionType().equals(ActionType.none));
			if(currentUserCanUseCurrentStep) {
				toUserSignRequestParams.addAll(getCurrentStepSignRequestParams(signRequest, userEppn));
			}
		}
		return toUserSignRequestParams;
	}

	@Transactional(readOnly = true)
	public boolean isToValidateFilePdf(long id) {
		SignRequest signRequest = getById(id);
		Document document;
		if (signRequest != null) {
			document = signRequest.getLastSignedDocument();
		} else {
			document = null;
		}
		if (document == null && signRequest != null && signRequest.getOriginalDocuments().size() == 1) {
			document = signRequest.getOriginalDocuments().get(0);
		}
		return document != null && document.isPdf();
	}

	/**
	 * Récupère un fichier à valider associé à une demande de signature.
	 *
	 * @param id l'identifiant de la demande de signature (SignRequest) à traiter
	 * @return un flux d'entrée (`InputStream`) du fichier à valider, ou `null` si aucun fichier n'est disponible
	 * @throws IOException si une erreur d'entrée/sortie se produit lors de la manipulation du fichier
	 */
	@Transactional
	public InputStream getToValidateFile(long id) throws IOException {
		SignRequest signRequest = getById(id);
		if(signRequest != null) {
			Document toValideDocument = signRequest.getLastSignedDocument();
			if (toValideDocument == null && signRequest.getOriginalDocuments().size() == 1) {
				toValideDocument = signRequest.getOriginalDocuments().get(0);
			}
			if (toValideDocument != null) {
				ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
				try (InputStream input = toValideDocument.getInputStream()) {
					IOUtils.copy(input, outputStream);
				}
				return new ByteArrayInputStream(outputStream.toByteArray());
			}
		}
		return null;
	}

	/**
	 * Récupère et transforme toutes les données disponibles en format JSON en fonction de l'access token fourni.
	 *
	 * @param xApikey Le token d'accès utilisé pour déterminer les workflows accessibles ou pour récupérer l'ensemble des données.
	 * @return Une chaîne de caractères représentant les données récupérées en format JSON.
	 * @throws JsonProcessingException Si une erreur se produit lors de la conversion des données en JSON.
	 */
	@Transactional
	public String getAllToJSon(String xApikey) throws JsonProcessingException {
		WsAccessToken wsAccessToken = wsAccessTokenRepository.findByToken(xApikey);
		if(wsAccessToken == null || wsAccessToken.getWorkflows().isEmpty()) {
			return objectMapper.writeValueAsString(signRequestRepository.findAllForWs());
		}
		return objectMapper.writeValueAsString(signRequestRepository.findAllByToken(wsAccessToken));
	}

	/**
	 * Vérifie si une alerte de pièce jointe doit être déclenchée pour une demande de signature donnée.
	 *
	 * Cette méthode évalue si la demande de signature possède des alertes de pièce jointe actives dans
	 * l'étape actuelle de son workflow, tout en n'ayant aucune pièce jointe associée.
	 *
	 * @param signRequest l'objet SignRequest pour lequel l'alerte de pièce jointe doit être vérifiée
	 * @return true si une alerte de pièce jointe doit être déclenchée, false sinon
	 */
	public boolean isAttachmentAlert(SignRequest signRequest) {
		boolean attachmentAlert = false;
		if (signRequest.getParentSignBook().getLiveWorkflow().getCurrentStep() != null
				&& (
				(signRequest.getParentSignBook().getLiveWorkflow().getCurrentStep().getWorkflowStep() != null
						&& signRequest.getParentSignBook().getLiveWorkflow().getCurrentStep().getWorkflowStep().getAttachmentAlert() != null
						&& signRequest.getParentSignBook().getLiveWorkflow().getCurrentStep().getWorkflowStep().getAttachmentAlert())
						||
						(signRequest.getParentSignBook().getLiveWorkflow().getCurrentStep().getAttachmentAlert() != null
								&& signRequest.getParentSignBook().getLiveWorkflow().getCurrentStep().getAttachmentAlert())
		)
				&& signRequest.getAttachments().isEmpty()) {
			attachmentAlert = true;
		}
		return attachmentAlert;
	}

	/**
	 * Vérifie si une pièce jointe est requise pour une demande de signature donnée.
	 *
	 * Cette méthode détermine si une pièce jointe est requise en fonction des paramètres du flux de travail associé
	 * et de l'étape actuelle du processus. Une pièce jointe est considérée comme requise si elle est nécessaire
	 * soit au niveau de l'étape de workflow, soit au niveau de l'étape actuelle de traitement,
	 * et si aucune pièce jointe n'est actuellement associée à cette demande de signature.
	 *
	 * @param signRequest La demande de signature pour laquelle la vérification est effectuée
	 * @return true si une pièce jointe est requise ; false sinon
	 */
	public boolean isAttachmentRequire(SignRequest signRequest) {
		boolean attachmentRequire = false;
		if (signRequest.getParentSignBook().getLiveWorkflow().getCurrentStep() != null
				&& (
				(signRequest.getParentSignBook().getLiveWorkflow().getCurrentStep().getWorkflowStep() != null
						&& signRequest.getParentSignBook().getLiveWorkflow().getCurrentStep().getWorkflowStep().getAttachmentRequire() != null
						&& signRequest.getParentSignBook().getLiveWorkflow().getCurrentStep().getWorkflowStep().getAttachmentRequire())
						||
						(signRequest.getParentSignBook().getLiveWorkflow().getCurrentStep().getAttachmentRequire() != null
								&& signRequest.getParentSignBook().getLiveWorkflow().getCurrentStep().getAttachmentRequire())
		)
				&& signRequest.getAttachments().isEmpty() && signRequest.getLinks().isEmpty()) {
			attachmentRequire = true;
		}
		return attachmentRequire;
	}

	@Transactional(readOnly = true)
	public AttachmentValidationStateDto getAttachmentValidationState(Long signRequestId) {
		SignRequest signRequest = getById(signRequestId);
		return new AttachmentValidationStateDto(
				isAttachmentRequire(signRequest),
				isAttachmentAlert(signRequest)
		);
	}

	/**
	 * Marque les avertissements de requêtes de signature comme lus pour un utilisateur authentifié.
	 *
	 * @param authUserEppn l'identifiant EPPN de l'utilisateur authentifié
	 */
	@Transactional
	public void warningReaded(String authUserEppn) {
		User authUser = userService.getByEppn(authUserEppn);
		List<SignRequest> oldSignRequests = signRequestRepository.findByCreateByEppnAndOlderPending(authUser.getId(), globalProperties.getNbDaysBeforeWarning());
		for (SignRequest signRequest : oldSignRequests) {
			signRequest.setWarningReaded(true);
		}
	}

	/**
	 * Anonymise les demandes de signature créées par un utilisateur en remplaçant
	 * l'utilisateur d'origine par un utilisateur anonyme.
	 *
	 * @param userEppn le eppn de l'utilisateur dont les données doivent être anonymisées
	 * @param anonymous l'utilisateur anonyme utilisé pour remplacer l'utilisateur d'origine
	 */
	@Transactional
	public void anonymize(String userEppn, User anonymous) {
		for(SignRequest signRequest : signRequestRepository.findByCreateByEppn(userEppn)) {
			signRequest.setCreateBy(anonymous);
		}
		for(SignRequest signRequest : signRequestRepository.findByViewedByEppn(userEppn)) {
			signRequest.getViewedBy().removeIf(user -> userEppn.equals(user.getEppn()));
		}
	}

	/**
	 * Récupère une liste de commentaires de type Post-it pour un SignRequest donné.
	 *
	 * @param id l'identifiant du SignRequest à partir duquel les commentaires de type Post-it seront récupérés
	 * @return une liste de commentaires de type Post-it associés au SignRequest spécifié
	 */
	@Transactional
	public List<Comment> getPostits(Long id) {
		SignRequest signRequest = getById(id);
		return signRequest.getComments().stream().filter(Comment::getPostit).collect(Collectors.toList());
	}

	/**
	 * Récupère la liste des commentaires associés à une demande de signature,
	 * en excluant les commentaires type "post-it" et ceux ayant un numéro d'étape.
	 *
	 * @param id l'identifiant de la demande de signature associée
	 * @return une liste de commentaires filtrée, excluant les commentaires "post-it"
	 * et ceux ayant un numéro d'étape
	 */
	@Transactional
	public List<Comment> getComments(Long id) {
		SignRequest signRequest = getById(id);
		return signRequest.getComments().stream().filter(comment -> !comment.getPostit() && comment.getStepNumber() == null).collect(Collectors.toList());
	}

	/**
	 * Récupère une liste d'emplacements associés à l'identifiant spécifié,
	 * en filtrant ceux qui possèdent un numéro d'étape défini.
	 *
	 * @param id l'identifiant de la demande de signature dont les commentaires doivent être récupérés
	 * @return une liste de commentaires contenant uniquement ceux avec un numéro d'étape défini
	 */
	@Transactional
	public List<SignRequestParams> getSpots(Long id) {
		SignRequest signRequest = getById(id);
		List<SignRequestParams> result = new ArrayList<>();
		List<LiveWorkflowStep> steps = signRequest.getParentSignBook().getLiveWorkflow().getLiveWorkflowSteps();
		int signOrderNumber = getOrderInSignBookOrFallback(signRequest);
		for (int i = 0; i < steps.size(); i++) {
			List<SignRequestParams> params = steps.get(i).getSignRequestParams().stream().filter(srp -> srp.getSignDocumentNumber().equals(signOrderNumber)).toList();
			int finalI = i;
			params.forEach(param -> param.setStepNumber(finalI + 1));
			result.addAll(params);
		}
		return result;
	}

	@Transactional
	public void deleteSpot(Long id, Long spotId) {
		SignRequest signRequest = getById(id);
		SignRequestParams signRequestParams = signRequestParamsService.getById(spotId);
		LiveWorkflowStep liveWorkflowStep = signRequest.getParentSignBook().getLiveWorkflow().getLiveWorkflowSteps().stream().filter(lws -> lws.getSignRequestParams().contains(signRequestParams)).findFirst().get();
		liveWorkflowStep.getSignRequestParams().remove(signRequestParams);
		signRequest.getSignRequestParams().remove(signRequestParams);
	}

	/**
	 * Récupère une représentation JSON d'une entité SignRequest à partir de son identifiant.
	 *
	 * @param id l'identifiant unique de l'entité SignRequest
	 * @return une chaîne de caractères représentant l'objet SignRequest sous forme de JSON
	 * @throws JsonProcessingException si une erreur survient lors de la conversion de l'objet en JSON
	 */
	@Transactional
	public String getJson(Long id) throws JsonProcessingException {
		SignRequest signRequest = getById(id);
        signRequestRepository.findWorkflowStepsForJson(id);
        userService.prepareSignBookUsersForExport(List.of(signRequest.getParentSignBook().getId()));
		return objectMapper.writeValueAsString(signRequest);
	}

	/**
	 * Récupère l'identifiant du parent d'une requête de signature si elle est unique dans son SignBook parent.
	 *
	 * @param id l'identifiant de la requête de signature pour laquelle on veut récupérer l'identifiant du parent
	 * @return l'identifiant du parent si la requête de signature est la seule dans son livre de signatures parent,
	 *         sinon retourne null
	 */
	@Transactional
	public Long getParentIdIfSignRequestUnique(Long id) {
		SignRequest signRequest = getById(id);
		if(signRequest.getParentSignBook().getSignRequests().size() == 1) {
			return signRequest.getParentSignBook().getId();
		} else {
			return null;
		}
	}

	private int getOrderInSignBookOrFallback(SignRequest signRequest) {
		if (signRequest == null || signRequest.getId() == null || signRequest.getParentSignBook() == null) {
			return 0;
		}
		Integer order = getOrderInSignBook(signRequest.getParentSignBook().getId(), signRequest.getId());
		if (order != null) {
			return order;
		}
		return signRequest.getParentSignBook().getSignRequests().indexOf(signRequest);
	}

	/**
	 * Récupère le dossier de preuve sous forme de chaîne JSON pour une demande de signature donnée.
	 *
	 * @param id l'identifiant de la demande de signature dont on souhaite récupérer l'audit trail
	 * @return une chaîne JSON représentant l'audit trail de la demande de signature si elle existe,
	 *         sinon une chaîne vide
	 * @throws JsonProcessingException si une erreur survient lors de la conversion en JSON
	 */
	@Transactional
	public String getAuditTrailJson(Long id) throws JsonProcessingException {
		SignRequest signRequest = getById(id);
		if(signRequest != null) {
			return objectMapper.writeValueAsString(signRequest.getAuditTrail());
		} else {
			logger.warn("audit trail not found for " + id);
			return "";
		}
	}

	/**
	 * Récupère une liste de demandes de signature associées à un ID spécifique et un destinataire donné.
	 *
	 * @param id L'identifiant unique de la demande de signature à rechercher.
	 * @param userEppn Le nom principal utilisateur (userEppn) du destinataire associé à la demande.
	 * @return Une liste d'objets SignRequest correspondant aux critères de recherche, ou une liste vide si aucun résultat n'est trouvé.
	 */
	public List<SignRequest> getByIdAndRecipient(Long id, String userEppn) {
		return signRequestRepository.findByIdAndRecipient(id, userEppn);
	}

	/**
	 * Marque une demande de signature comme "vue" par un utilisateur spécifique.
	 *
	 * @param signRequestId l'identifiant unique de la demande de signature à marquer comme vue
	 * @param userEppn l'identifiant ePPN (eduPersonPrincipalName) de l'utilisateur qui a vu la demande de signature
	 */
	@Transactional
	public void viewedBy(Long signRequestId, String userEppn) {
		User user = userService.getByEppn(userEppn);
		SignRequest signRequest = getById(signRequestId);
		signRequest.getViewedBy().add(user);
	}

	private String smallCheckPDFA(byte[] bytes) {
		List<String> results = pdfService.checkPDFA(bytes, true);
		StringBuilder pdfaCheck = new StringBuilder();
		for(String result : results) {
			if(result != null && result.length() >= 5 && result.startsWith("6") && !pdfaCheck.toString().contains(result.substring(0, 5))) {
				pdfaCheck.append(result, 0, 5).append(",");
			}
		}
		return pdfaCheck.toString();
	}

	/**
	 * Récupère les destinataires externes associés à une requête de signature.
	 *
	 * @param signRequestId L'identifiant de la requête de signature pour laquelle
	 *                      les destinataires externes doivent être récupérés.
	 * @return Une liste d'objets RecipientWsDto contenant des informations sur les
	 *         destinataires externes, notamment leur identifiant et leur email.
	 */
	@Transactional
	public List<RecipientWsDto> getExternalRecipients(Long signRequestId) {
		SignRequest signRequest = getById(signRequestId);
		return signRequest.getParentSignBook().getTeam().stream().filter(user -> user.getUserType().equals(UserType.external)).map(user -> new RecipientWsDto(user.getId(), user.getEmail(), user.getPhone())).collect(Collectors.toList());
	}

	/**
	 * Récupère une liste des étapes d'une demande de signature sous forme d'objets SignRequestStepsDto.
	 *
	 * @param id L'identifiant unique de la demande de signature (SignRequest).
	 * @return Une liste de {@code SignRequestStepsDto} qui représentent les étapes de la demande de signature,
	 *         avec les informations sur les actions des destinataires et les métadonnées associées.
	 */
	@Transactional
	public List<SignRequestStepsWsDto> getStepsDto(Long id) {
		List<SignRequestStepsWsDto> signRequestStepsWsDtos = new ArrayList<>();
		SignRequest signRequest = getById(id);
		if (signRequest == null) {
			throw new ResponseStatusException(HttpStatus.NOT_FOUND);
		}
		int i = 1;
		for(LiveWorkflowStep liveWorkflowStep : signRequest.getParentSignBook().getLiveWorkflow().getLiveWorkflowSteps()) {
			SignRequestStepsWsDto signRequestStepsWsDto = new SignRequestStepsWsDto();
			signRequestStepsWsDto.setStepNumber(i);
			signRequestStepsWsDto.setSignType(liveWorkflowStep.getSignType().name());
			signRequestStepsWsDto.setAllSignToComplete(liveWorkflowStep.getAllSignToComplete());
			for(Recipient recipient : liveWorkflowStep.getRecipients()) {
				RecipientsActionsWsDto recipientsActionsDto = new RecipientsActionsWsDto();
				recipientsActionsDto.setStepNumber(i);
				Action action = signRequest.getRecipientHasSigned().get(recipient);
				if(action != null) {
					recipientsActionsDto.setActionDate(action.getDate());
					recipientsActionsDto.setActionType(action.getActionType().name());
					if (action.getActionType().equals(ActionType.refused)) {
						Optional<Log> refuseLog = logService.getRefuseLogs(signRequest.getParentSignBook().getId()).stream().filter(l -> l.getComment() != null).findAny();
						refuseLog.ifPresent(l -> recipientsActionsDto.setRefuseComment(l.getComment()));
					}
				}
				User user = recipient.getUser();
				recipientsActionsDto.setUserEppn(user.getEppn());
				recipientsActionsDto.setUserName(user.getName());
				recipientsActionsDto.setUserFirstname(user.getFirstname());
				recipientsActionsDto.setUserEmail(user.getEmail());
				AuditTrail auditTrail = auditTrailService.getAuditTrailByToken(signRequest.getToken());
				if(auditTrail != null && auditTrail.getAuditSteps().size() >= i) {
					AuditStep auditStep = auditTrailService.getAuditTrailByToken(signRequest.getToken()).getAuditSteps().get(i - 1);
					recipientsActionsDto.setSignPageNumber(auditStep.getPage());
					recipientsActionsDto.setSignPosX(auditStep.getPosX());
					recipientsActionsDto.setSignPosY(auditStep.getPosY());
				}
				signRequestStepsWsDto.getRecipientsActions().add(recipientsActionsDto);
			}
			signRequestStepsWsDtos.add(signRequestStepsWsDto);
			i++;
		}
		return signRequestStepsWsDtos;
	}

	/**
	 * Nettoie les paramètres de requêtes de signature associés à un identifiant donné.
	 *
	 * Cette méthode supprime les paramètres de requêtes de signature si les conditions
	 * définies sont remplies. Elle vérifie si la liste des identifiants de signature
	 * dans le rapport simple est vide et si le workflow associé est nul,
	 * avant de vider les listes correspondantes de paramètres.
	 *
	 * @param id l'identifiant unique de la requête de signature à traiter
	 * @throws IOException si une erreur d'entrée/sortie survient durant le traitement
	 */
	@Transactional
	public void cleanSignRequestParams(Long id) throws IOException {
		SignRequest signRequest = getById(id);
		Reports reports = signService.validate(signRequest.getId());
		if ((reports == null || reports.getSimpleReport().getSignatureIdList().isEmpty())
				&& signRequest.getParentSignBook().getLiveWorkflow().getWorkflow() == null) {
			signRequest.getSignRequestParams().clear();
			signRequest.getParentSignBook().getLiveWorkflow().getCurrentStep().getSignRequestParams().clear();
		}
	}

	/**
	 * Vérifie si l'utilisateur actuel a signé la demande de signature.
	 *
	 * @param signRequest la demande de signature à vérifier
	 * @param userEppn l'identifiant EPPN de l'utilisateur pour vérifier l'état de signature
	 * @return true si l'utilisateur identifié par le EPPN a signé la demande, false sinon
	 */
	public boolean isCurrentUserAsSigned(SignRequest signRequest, String userEppn) {
		User user = userService.getByEppn(userEppn);
		return signRequest.getRecipientHasSigned().entrySet().stream().anyMatch(rhs -> rhs.getValue().getActionType().equals(ActionType.signed) && rhs.getKey().getUser().getEppn().equals(user.getEppn()));
	}

	@Transactional
	public void cleanSignRequestDocumentsHistory(Long signRequestId) throws IOException {
		SignRequest signRequest = getById(signRequestId);
		logger.info("try cleaning documents history : " + signRequestId);
		if(signRequest.getParentSignBook().getEndDate() != null && signRequest.getParentSignBook().getEndDate()
				.before(Date.from(Instant.now().minus(globalProperties.getDocumentsHistoryDelay(), ChronoUnit.DAYS)))
		) {
			signRequest.getOriginalDocuments().clear();
			Document lastSignedDocument = signRequest.getLastSignedDocument();
			if(signRequest.getSignedDocuments().size() > 1) {
				byte[] archive = createArchiveWithDiffs(
						signRequest.getSignedDocuments().get(0),
						signRequest.getSignedDocuments()
				);
				Document documentsHistory = documentService.createDocument(
						new ByteArrayInputStream(archive),
						userService.getSystemUser(),
						signRequest.getId() + "_" + lastSignedDocument.getFileName() + ".zip",
						"application/zip"
				);
				documentsHistory.setParentId(signRequest.getParentSignBook().getId());
				signRequest.setDocumentsHistory(documentsHistory);
				signRequest.getSignedDocuments().clear();
				signRequest.getSignedDocuments().add(lastSignedDocument);
			}
			signRequest.setCleanDocumentsHistoryDate(new Date());
			logger.info("cleaning documents history ok : " + signRequestId);
		}
	}

	private byte[] createArchiveWithDiffs(Document original, List<Document> allVersions) throws IOException {
		ByteArrayOutputStream zipOutput = new ByteArrayOutputStream();

		try (ZipOutputStream zos = new ZipOutputStream(zipOutput)) {
			zos.putNextEntry(new ZipEntry("original.pdf"));
			zos.write(original.getInputStream().readAllBytes());
			zos.closeEntry();
			byte[] previousContent = original.getInputStream().readAllBytes();
			for (int i = 1; i < allVersions.size(); i++) {
				Document currentDoc = allVersions.get(i);
				byte[] currentContent = currentDoc.getInputStream().readAllBytes();
				byte[] delta = createDelta(previousContent, currentContent);
				zos.putNextEntry(new ZipEntry("delta_v" + i + ".xdelta"));
				zos.write(delta);
				zos.closeEntry();
				previousContent = currentContent;
			}
		} catch (InterruptedException e) {
			throw new RuntimeException(e);
		}

		return zipOutput.toByteArray();
	}

	private byte[] createDelta(byte[] oldContent, byte[] newContent) throws IOException, InterruptedException {
		File oldFile = File.createTempFile("old_", ".pdf");
		File newFile = File.createTempFile("new_", ".pdf");
		File deltaFile = File.createTempFile("delta_", ".xdelta");

		try {
			Files.write(oldFile.toPath(), oldContent);
			Files.write(newFile.toPath(), newContent);
			ProcessBuilder pb = new ProcessBuilder(
					"xdelta3", "-f", "-e", "-S", "djw",
					"-s", oldFile.getAbsolutePath(),
					newFile.getAbsolutePath(),
					deltaFile.getAbsolutePath()
			);
			Process process = pb.start();
			String errorOutput = new String(process.getErrorStream().readAllBytes());
			int exitCode = process.waitFor();
			if (exitCode != 0) {
				logger.error("xdelta3 error: {}", errorOutput);
				throw new IOException("xdelta3 failed with exit code: " + exitCode + ", error: " + errorOutput);
			}
			return Files.readAllBytes(deltaFile.toPath());
		} finally {
			oldFile.delete();
			newFile.delete();
			deltaFile.delete();
		}
	}

	@Transactional
	public byte[] getDocumentFromArchive(Long signRequestId, int versionIndex) throws IOException, InterruptedException {
		SignRequest signRequest = getById(signRequestId);
		if (!canDownloadDocument(signRequest)) {
			throw new ResponseStatusException(HttpStatus.FORBIDDEN);
		}
		byte[] archive = signRequest.getDocumentsHistory().getInputStream().readAllBytes();

		if (archive == null) {
			throw new IllegalStateException("No archive found");
		}

		try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(archive))) {
			byte[] current = null;
			ZipEntry entry;

			while ((entry = zis.getNextEntry()) != null) {
				if (entry.getName().equals("original.pdf")) {
					current = zis.readAllBytes();
					if (versionIndex == 0) return current;
				} else if (entry.getName().equals("delta_v" + versionIndex + ".xdelta")) {
					byte[] delta = zis.readAllBytes();
					return applyDelta(current, delta);
				}
			}
		}

		throw new IllegalArgumentException("Version not found: " + versionIndex);
	}

	private byte[] applyDelta(byte[] oldContent, byte[] delta) throws IOException, InterruptedException {
		File oldFile = File.createTempFile("old_", ".pdf");
		File deltaFile = File.createTempFile("delta_", ".xdelta");
		File newFile = File.createTempFile("new_", ".pdf");

		try {
			Files.write(oldFile.toPath(), oldContent);
			Files.write(deltaFile.toPath(), delta);
			ProcessBuilder pb = new ProcessBuilder(
					"xdelta3", "-f", "-d", "-S", "djw",
					"-s", oldFile.getAbsolutePath(),
					deltaFile.getAbsolutePath(),
					newFile.getAbsolutePath()
			);
			Process process = pb.start();
			process.waitFor();
			return Files.readAllBytes(newFile.toPath());
		} finally {
			oldFile.delete();
			deltaFile.delete();
			newFile.delete();
		}
	}

}
