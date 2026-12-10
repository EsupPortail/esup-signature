package org.esupportail.esupsignature.service.ui;

import eu.europa.esig.dss.validation.reports.Reports;
import org.esupportail.esupsignature.dto.ui.global.UiGlobalPropertiesDto.ExternalSignatureParamsDto;
import jakarta.servlet.http.HttpSession;
import org.apache.commons.io.FileUtils;
import org.esupportail.esupsignature.service.validation.DocumentValidationService;
import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.config.certificat.SealCertificatProperties;
import org.esupportail.esupsignature.dto.mapper.UiFetchSignRequestMapper;
import org.esupportail.esupsignature.dto.mapper.SignatureEvidenceViewMapper;
import org.esupportail.esupsignature.dto.validation.DocumentValidationResult;
import org.esupportail.esupsignature.dto.validation.ValidationSignatureViewDto;
import org.esupportail.esupsignature.dto.page.admin.AdminSignRequestShowViewDto;
import org.esupportail.esupsignature.dto.page.user.signbook.SignBookLightDto;
import org.esupportail.esupsignature.dto.page.user.signrequest.*;
import org.esupportail.esupsignature.dto.projection.jpa.AdminCommentProjectionDto;
import org.esupportail.esupsignature.dto.projection.jpa.AdminLogProjectionDto;
import org.esupportail.esupsignature.dto.projection.jpa.DocumentProjectionDto;
import org.esupportail.esupsignature.dto.ws.RecipientWsDto;
import org.esupportail.esupsignature.entity.*;
import org.esupportail.esupsignature.entity.enums.SignLevel;
import org.esupportail.esupsignature.entity.enums.SignRequestStatus;
import org.esupportail.esupsignature.entity.enums.UserType;
import org.esupportail.esupsignature.entity.enums.SignType;
import org.esupportail.esupsignature.entity.enums.SignWith;
import org.esupportail.esupsignature.exception.EsupSignatureUserException;
import org.esupportail.esupsignature.service.*;
import org.esupportail.esupsignature.service.security.PreAuthorizeService;
import org.esupportail.esupsignature.service.utils.pdf.PdfService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.io.InputStream;
import java.util.*;

@Service
public class UiFetchSignRequestService {
    private static final Logger logger = LoggerFactory.getLogger(UiFetchSignRequestService.class);
    private final DocumentValidationService documentValidationService;
    private final SignRequestService signRequestService;
    private final SignBookService signBookService;
    private final UserService userService;
    private final CommentService commentService;
    private final LogService logService;
    private final PreAuthorizeService preAuthorizeService;
    private final SignWithService signWithService;
    private final AuditTrailService auditTrailService;
    private final CertificatService certificatService;
    private final UiFetchSignRequestMapper mapper;
    private final PdfService pdfService;
    private final GlobalProperties globalProperties;
    public UiFetchSignRequestService(SignRequestService signRequestService, SignBookService signBookService, UserService userService, CommentService commentService, LogService logService, PreAuthorizeService preAuthorizeService, SignWithService signWithService, AuditTrailService auditTrailService, CertificatService certificatService, UiFetchSignRequestMapper mapper, PdfService pdfService, DocumentValidationService documentValidationService, GlobalProperties globalProperties) {
        this.signRequestService = signRequestService;
        this.signBookService = signBookService;
        this.userService = userService;
        this.commentService = commentService;
        this.logService = logService;
        this.preAuthorizeService = preAuthorizeService;
        this.signWithService = signWithService;
        this.auditTrailService = auditTrailService;
        this.certificatService = certificatService;
        this.mapper = mapper;
        this.pdfService = pdfService;
        this.documentValidationService = documentValidationService;
        this.globalProperties = globalProperties;
    }
    @Transactional(readOnly = true)
    public SignRequestMessagesDto getMessages(Long id, String userEppn, String authUserEppn) {
        SignRequest signRequest = signRequestService.getById(id);
        SignBook signBook = signRequest.getParentSignBook();
        SignRequestStatus messageStatus;
        if (signRequest.getStatus() != null && signRequest.getStatus().isRefusedOrExpired()) {
            messageStatus = signRequest.getStatus();
        } else {
            messageStatus = signBook.getStatus();
        }
        Workflow workflow = signBook.getLiveWorkflow().getWorkflow();
        User user = userService.getByEppn(userEppn);
        SignRequestMessagesDto dto = new SignRequestMessagesDto();
        dto.setSignRequestId(id);
        dto.setReadable(user != null && (!UserType.external.equals(user.getUserType())
                || workflow == null || Boolean.TRUE.equals(workflow.getExternalCanReaderAnnotations())));
        dto.setWritable(dto.isReadable() && signRequestService.isEditable(id, userEppn)
                && preAuthorizeService.signRequestRecipientAndViewers(id, userEppn));
        List<DocumentMessageViewDto> messages = new ArrayList<>();
        if (dto.isReadable()) {
            if (signBook.getDescription() != null && !signBook.getDescription().isBlank()) {
                DocumentMessageViewDto description = new DocumentMessageViewDto();
                description.setViewId("signbook-" + signBook.getId());
                description.setText(signBook.getDescription());
                description.setType("information");
                description.setContext("signbook");
                messages.add(description);
            }
            signRequest.getComments().stream()
                    .filter(comment -> Boolean.TRUE.equals(comment.getPostit()) || comment.getStepNumber() == null)
                    .sorted(Comparator.comparing(Comment::getCreateDate, Comparator.nullsFirst(Comparator.naturalOrder()))
                            .thenComparing(Comment::getId))
                    .map(comment -> {
                        DocumentMessageViewDto message = mapper.toDocumentMessage(comment, userEppn, dto.isWritable());
                        if (messageStatus != null && messageStatus.isRefusedOrExpired()
                                && (Boolean.TRUE.equals(comment.getRefuse()) || (Boolean.TRUE.equals(comment.getPostit())
                                && "#FF7EB9".equalsIgnoreCase(comment.getPostitColor())))) {
                            message.setType("refusal");
                            message.setContext("refusal");
                            if (messageStatus == SignRequestStatus.expired) {
                                message.setType("expiration");
                                message.setContext("expiration");
                            }
                            message.setEditable(false);
                            message.setDeletable(false);
                        }
                        if ("annotation".equals(message.getType())) {
                            message.setDeletable(preAuthorizeService.signRequestCommentDelete(id, comment.getId(), authUserEppn));
                        }
                        return message;
                    })
                    .forEach(messages::add);
        }
        dto.setMessages(messages);
        return dto;
    }

    @Transactional(readOnly = true)
    public ShowSignRequestContextDto buildShowSignRequestContext(Long id, String userEppn, String authUserEppn, HttpSession httpSession, boolean isOtpView) throws IOException {
        SignRequest signRequest = signRequestService.getByIdWithShowContext(id);
        SignBook signBook = signRequest.getParentSignBook();
        LiveWorkflow liveWorkflow = signBook.getLiveWorkflow();
        LiveWorkflowStep currentStep = liveWorkflow.getCurrentStep();
        Workflow workflow = liveWorkflow.getWorkflow();
        boolean signable = signBookService.checkSignRequestSignable(signRequest, userEppn, authUserEppn);
        boolean editable = signRequestService.isEditable(id, userEppn);
        boolean manager = signBookService.checkUserManageRights(signBook.getId(), userEppn);
        boolean signBookManageAllowed = preAuthorizeService.signBookManage(signBook.getId(), authUserEppn);
        boolean updateAllowed = preAuthorizeService.signBookUpdate(signBook.getId(), authUserEppn);
        boolean attachmentAlert = signRequestService.isAttachmentAlert(signRequest);
        boolean attachmentRequire = signRequestService.isAttachmentRequire(signRequest);
        boolean attachmentAddAllowed = signRequestService.canAddAttachment(id, userEppn);
        SignType currentSignType = signRequest.getCurrentSignType();
        Integer currentStepNumber = liveWorkflow.getCurrentStepNumber();
        boolean currentStepMultiSign = true;
        boolean currentStepSingleSignWithAnnotation = true;
        Long currentStepId = null;
        SignLevel currentStepMinSignLevel = SignLevel.simple;
        SignLevel currentStepMaxSignLevel = SignLevel.qualified;
        Boolean stepRepeatable = null;
        SignType currentStepSignType = null;
        SignType currentStepRepeatableSignType = null;
        if (currentStep != null) {
            currentStepMinSignLevel = currentStep.getMinSignLevel();
            currentStepMaxSignLevel = currentStep.getMaxSignLevel();
            currentStepMultiSign = currentStep.allowsMultipleSignatureImages();
            currentStepSingleSignWithAnnotation = currentStep.getSingleSignWithAnnotation();
            stepRepeatable = currentStep.getRepeatable();
            currentStepSignType = currentStep.getSignType();
            currentStepRepeatableSignType = currentStep.getRepeatableSignType();
            if (currentStep.getWorkflowStep() != null) {
                currentStepId = currentStep.getWorkflowStep().getId();
            }
        }
        List<Document> toSignDocuments = signRequestService.getToSignDocuments(signRequest.getId());
        Document toSignDocument;
        if (toSignDocuments.size() == 1) {
            toSignDocument = toSignDocuments.get(0);
        } else {
            toSignDocument = null;
        }
        boolean pdf = toSignDocument != null && "application/pdf".equals(toSignDocument.getContentType());
        String toSignDocumentContentType = toSignDocument != null ? toSignDocument.getContentType() : null;
        String pdfaCheck = !toSignDocuments.isEmpty() ? toSignDocuments.get(0).getPdfaCheck() : null;
        if ((toSignDocuments.size() > 1 || toSignDocuments.stream().anyMatch(document -> !document.isPdf()))
                && currentStepMinSignLevel.getValue() < SignLevel.advanced.getValue()) {
            currentStepMinSignLevel = SignLevel.advanced;
        }
        byte[] validationBytes = null;
        if (!toSignDocuments.isEmpty()) {
            try (InputStream input = toSignDocuments.get(0).getInputStream()) {
                validationBytes = input.readAllBytes();
            }
        }
        Reports reports;
        if (validationBytes != null) {
            reports = documentValidationService.validateDssSignatures(validationBytes, null);
        } else {
            reports = null;
        }
        List<String> signatureIds = new ArrayList<>();
        boolean signatureIssue = false;
        if (reports != null) {
            signatureIds = reports.getSimpleReport().getSignatureIdList();
            for (String signatureId : signatureIds) {
                if (!reports.getSimpleReport().isValid(signatureId)) {
                    signatureIssue = true;
                    break;
                }
            }
            if (!signatureIds.isEmpty() && currentStepMinSignLevel.getValue() < 3) {
                currentStepMinSignLevel = SignLevel.advanced;
            }
        }
        List<Field> fields = signRequestService.prefillSignRequestFields(id, userEppn);
        if (pdf && (signRequest.getData() == null || signRequest.getData().getForm() == null)) {
            fields = pdfService.getAcroFormFields(validationBytes);
            Map<String, String> draftDatas = signRequestService.getDraftDatas(signRequest, userEppn);
            for (Field field : fields) {
                if (field.getEditable() && draftDatas.containsKey(field.getName())) {
                    field.setDefaultValue(draftDatas.get(field.getName()));
                }
            }
        }
        List<SignRequestParams> currentSignRequestParamses = signRequestService.getToUseSignRequestParams(id, userEppn);
        List<Comment> comments = signRequestService.getComments(id);
        List<SignRequestParams> spots = signRequestService.getSpots(id);
        List<String> signImages = new ArrayList<>();
        String signImagesWarningMessage = null;
        try {
            signImages = fetchSignImagesForRequest(id, userEppn, authUserEppn, httpSession);
        } catch (EsupSignatureUserException e) {
            signImagesWarningMessage = e.getMessage();
        }
        String action = null;
        Set<String> supervisors = null;
        if (signRequest.getData() != null
                && signRequest.getData().getForm() != null
                && signRequest.getData().getForm().getWorkflow() != null) {
            action = signRequest.getData().getForm().getAction();
            supervisors = signRequest.getData().getForm().getWorkflow().getManagers();
        }
        boolean notSigned = !signRequestService.isSigned(signRequest, reports);
        Long dataId = signRequest.getData() != null ? signRequest.getData().getId() : null;
        Long formId = signRequest.getData() != null && signRequest.getData().getForm() != null
                ? signRequest.getData().getForm().getId() : null;
        boolean hasDocumentsHistory = signRequest.getDocumentsHistory() != null;
        String exportedDocumentURI = signRequest.getExportedDocumentURI();
        Long workflowId = workflow != null ? workflow.getId() : null;
        SignRequestStatus signBookStatus = signBook.getStatus();
        boolean auditTrailChecked = signBookStatus.equals(SignRequestStatus.completed)
                || signBookStatus.equals(SignRequestStatus.exported);
        List<ShowSignRequestDto.SignBookViewerDto> signBookViewers = signBookService.getSignBookViewerDtos(signBook.getId());
        SignBookLightDto signBookLight = mapper.toSignBookLightDto(signBook, signBookViewers);
        if (workflow == null && updateAllowed) {
            signBookLight.setRequestTags(signBookService.getRequestTagSelection(signBook.getId()));
        }
        ShowSignRequestDto.SignRequestLightDto signRequestLight = mapper.toSignRequestLightDto(signRequest);
        ShowSignRequestDto.WorkflowMetaDto workflowMeta = mapper.toWorkflowMetaDto(workflow);
        workflowMeta.setDownloadAllowed(signRequestService.canDownloadDocument(signRequest));
        List<ShowSignRequestDto.StepDto> steps = signBookService.getLiveWorkflowStepDtos(signBook.getId());
        markSignedRecipients(signBook, steps);
        List<ShowSignRequestDto.TargetDto> targets = signBookService.getLiveWorkflowTargetDtos(signBook.getId());
        List<ShowSignRequestDto.SignRequestLightDto> clonedSignRequests = signRequest.getStatus().isRefusedOrExpired()
                ? signRequestService.getCloneSignRequestLightProjections(id).stream().map(mapper::toSignRequestLightDto).toList()
                : List.of();
        List<ShowSignRequestDto.AttachmentDto> attachments = signRequestService.getAttachmentProjections(id).stream().map(mapper::toAttachmentDto).toList();
        List<DocumentProjectionDto> signedDocProj = signRequestService.getSignedDocumentProjections(id);
        List<ShowSignRequestDto.DocumentDto> originalDocuments = signRequestService.getOriginalDocumentProjections(id).stream().map(mapper::toDocumentDto).toList();
        List<ShowSignRequestDto.DocumentDto> signedDocuments = signedDocProj.stream().map(mapper::toDocumentDto).toList();
        String lastSignedDocumentContentType = !signedDocProj.isEmpty()
                ? signedDocProj.get(signedDocProj.size() - 1).getContentType() : null;
        List<ShowSignRequestDto.SignRequestTabDto> signRequestTabs = signRequestService
                .getSignRequestTabProjections(signBook.getId(), userEppn).stream().map(mapper::toSignRequestTabDto).toList();
        int nbSignRequestInSignBookParent = signRequestTabs.size();
        int currentSignRequestTabIndex = findSignRequestTabListIndex(signRequestTabs, id);
        int nbPendingSignRequestInSignBookParent = signBookService.countPendingSignRequests(signBook.getId());
        boolean lastStep = !steps.isEmpty() && currentStepNumber != null && currentStepNumber >= steps.size();
        Map<Long, ShowSignRequestDto.RecipientActionDto> recipientActions = new LinkedHashMap<>();
        if (signRequest.getRecipientHasSigned() != null) {
            signRequest.getRecipientHasSigned().forEach((recipient, recipientAction) -> {
                if (recipient != null && recipient.getId() != null && recipientAction != null) {
                    ShowSignRequestDto.RecipientActionDto d = new ShowSignRequestDto.RecipientActionDto();
                    d.setActionType(recipientAction.getActionType());
                    d.setDate(recipientAction.getDate());
                    recipientActions.put(recipient.getId(), d);
                }
            });
        }
        boolean viewedByCurrentUser = signRequest.getViewedBy() != null
                && signRequest.getViewedBy().stream().anyMatch(u -> u != null && userEppn.equals(u.getEppn()));
        boolean tempUsers = !isOtpView && signBookService.isTempUsers(signBook.getId());
        boolean currentUserAsSigned = signRequestService.isCurrentUserAsSigned(signRequest, userEppn);
        boolean viewRight = true;
        AuditTrail auditTrail = null;
        String auditTrailSize = null;
        if (!signRequest.getStatus().equals(SignRequestStatus.draft)
                && !signRequest.getStatus().equals(SignRequestStatus.pending)
                && !signRequest.getStatus().isRefusedOrExpired()
                && !signRequest.getDeleted()) {
            auditTrail = auditTrailService.getAuditTrailByToken(signRequest.getToken());
            if (auditTrail != null && auditTrail.getDocumentSize() != null) {
                auditTrailSize = FileUtils.byteCountToDisplaySize(auditTrail.getDocumentSize());
            }
        }
        List<SignWith> signWiths = new ArrayList<>();
        if (reports != null) {
            signWiths = signWithService.getAuthorizedSignWiths(userEppn, signRequest, !signatureIds.isEmpty());
        } else if (signable) {
            signWiths = signWithService.getAuthorizedSignWiths(userEppn, signRequest, false);
        }
        boolean isAlreadyCertSign = !signatureIds.isEmpty();
        List<SealCertificatProperties> sealCertificatPropertieses = certificatService.getAvailableAuthorizedSealCertificatProperties(userEppn, isAlreadyCertSign);
        if(currentStepMinSignLevel.equals(SignLevel.qualified)) {
            sealCertificatPropertieses = sealCertificatPropertieses.stream().filter(sc -> sc.eIDasValidity || (sc.dssPrivateKeyEntry != null
                    && certificatService.getCertificateSignLevel(sc.dssPrivateKeyEntry.getCertificate()) == SignLevel.qualified)).toList();
        }
        boolean sealCertOK = !sealCertificatPropertieses.isEmpty();
        Long nextSignRequestId = signBookService.getNextSignRequestId(id, signBook.getId(), userEppn, authUserEppn);
        boolean hasNextSignBook = nextSignRequestId != null;
        List<RecipientWsDto> externalsRecipients = auditTrailChecked ? signRequestService.getExternalRecipients(id) : new ArrayList<>();
        List<Log> logs = logService.getFullBySignRequest(id);
        List<Comment> postits = signRequestService.getPostits(id);
        User frontUser = userService.getFullUserByEppn(userEppn);
        User frontAuthUser = userService.getByEppn(authUserEppn);
        Integer signImageNumber = frontUser != null ? frontUser.getDefaultSignImageNumber() : null;
        boolean restore = Boolean.FALSE.equals(globalProperties.getEnableFavoriteSignRequestParams()) || frontUser == null || frontUser.getFavoriteSignRequestParams() == null;
        String phone = frontUser != null ? frontUser.getPhone() : null;
        Boolean returnToHomeAfterSign = frontUser != null ? frontUser.getReturnToHomeAfterSign() : null;
        String userName = mapper.toDisplayName(frontUser);
        String authUserName = mapper.toDisplayName(frontAuthUser);
        List<FieldFrontDto> fieldFrontDtos = mapper.toFieldFrontDtos(fields, workflow);
        ShowSignRequestContextDto context = new ShowSignRequestContextDto();
        context.setUserEppn(userEppn);
        context.setAuthUserEppn(authUserEppn);
        context.setOtpView(isOtpView);
        context.setSignImagesWarningMessage(signImagesWarningMessage);
        context.setWorkflowId(workflowId);
        context.setCurrentStepSignType(currentStepSignType);
        context.setForceSignRequestParams(currentStep != null && currentStep.getWorkflowStep() != null
                ? ExternalSignatureParamsDto.fromSignRequestParams(currentStep.getWorkflowStep().getForceSignRequestParams())
                : null);
        context.setSignRequestId(id);
        context.setSignRequestStatus(signRequest.getStatus());
        context.setSignRequestDeleted(signRequest.getDeleted());
        context.setSignRequestToken(signRequest.getToken());
        context.setDataId(dataId);
        context.setFormId(formId);
        context.setHasDocumentsHistory(hasDocumentsHistory);
        context.setExportedDocumentURI(exportedDocumentURI);
        context.setPdfaCheck(pdfaCheck);
        context.setSignBookId(signBook.getId());
        context.setSignBookStatus(signBookStatus);
        context.setSignBookLight(signBookLight);
        context.setSignRequestLight(signRequestLight);
        context.setWorkflowMeta(workflowMeta);
        context.setWorkflowAvailable(workflow != null);
        context.setSignable(signable);
        context.setEditable(editable);
        context.setManager(manager);
        context.setSpotAddAllowed(manager && signRequestService.canManageSpots(signRequest));
        context.setAttachmentAlert(attachmentAlert);
        context.setAttachmentRequire(attachmentRequire);
        context.setAttachmentAddAllowed(attachmentAddAllowed);
        context.setCurrentSignType(currentSignType);
        context.setCurrentStepNumber(currentStepNumber);
        context.setCurrentStepId(currentStepId);
        context.setCurrentStepMultiSign(currentStepMultiSign);
        context.setCurrentStepSingleSignWithAnnotation(currentStepSingleSignWithAnnotation);
        context.setCurrentStepMinSignLevel(currentStepMinSignLevel);
        context.setCurrentStepMaxSignLevel(currentStepMaxSignLevel);
        context.setCurrentStepRepeatableSignType(currentStepRepeatableSignType);
        context.setStepRepeatable(stepRepeatable);
        context.setNbSignRequestInSignBookParent(nbSignRequestInSignBookParent);
        context.setNbPendingSignRequestInSignBookParent(nbPendingSignRequestInSignBookParent);
        context.setCurrentSignRequestTabIndex(currentSignRequestTabIndex);
        context.setLastStep(lastStep);
        context.setSteps(steps);
        context.setTargets(targets);
        context.setClonedSignRequests(clonedSignRequests);
        context.setAttachments(attachments);
        context.setOriginalDocuments(originalDocuments);
        context.setSignedDocuments(signedDocuments);
        context.setLastSignedDocumentContentType(lastSignedDocumentContentType);
        context.setSignRequestTabs(signRequestTabs);
        context.setRecipientActions(recipientActions);
        context.setToSignDocumentContentType(toSignDocumentContentType);
        context.setPdf(pdf);
        context.setReports(reports);
        context.setSignatureIds(signatureIds);
        context.setSignatureIssue(signatureIssue);
        context.setFieldFrontDtos(fieldFrontDtos);
        context.setCurrentSignRequestParamses(currentSignRequestParamses);
        context.setComments(comments);
        context.setSpots(spots);
        context.setSignImages(signImages);
        context.setAction(action);
        context.setSupervisors(supervisors);
        context.setNotSigned(notSigned);
        context.setViewedByCurrentUser(viewedByCurrentUser);
        context.setCanReplayNotif(!isOtpView && signRequestService.canReplayNotif(signRequest, userEppn));
        context.setReplayParticipant(signRequestService.isReplayParticipant(signBook, userEppn));
        context.setSelfReplayBlocked(signRequestService.isSelfReplayBlocked(signBook, userEppn));
        context.setInternalReplayAvailable(signRequestService.isInternalReplayAvailable(signBook));
        context.setTempUsers(tempUsers);
        context.setCurrentUserAsSigned(currentUserAsSigned);
        context.setViewRight(viewRight);
        context.setSignBookManageAllowed(signBookManageAllowed);
        context.setAuditTrailChecked(auditTrailChecked);
        context.setHasNextSignBook(hasNextSignBook);
        context.setNextSignRequestId(nextSignRequestId);
        context.setAuditTrail(auditTrail);
        context.setAuditTrailSize(auditTrailSize);
        context.setFormInProgress(signWithService.isFormInProgress(signRequest));
        context.setSignWiths(signWiths);
        context.setSignWithLevels(signWithService.getSignWithLevels(userEppn, signWiths, sealCertificatPropertieses));
        context.setExpiredSignWiths(signWithService.getExpiredSignWiths(userEppn, signWiths, sealCertificatPropertieses));
        context.setSealCertOK(sealCertOK);
        context.setSealCertificatPropertieses(sealCertificatPropertieses);
        context.setExternalsRecipients(externalsRecipients);
        context.setLogs(logs);
        context.setSignatureEvidences(SignatureEvidenceViewMapper.map(auditTrail, logs));
        context.setPostits(postits);
        context.setSignImageNumber(signImageNumber);
        context.setRestore(restore);
        context.setPhone(phone);
        context.setReturnToHomeAfterSign(returnToHomeAfterSign);
        context.setUserName(userName);
        context.setAuthUserName(authUserName);
        SignRequestFullDto common = mapper.toCommonDto(context, updateAllowed);
        if (!isOtpView && Objects.equals(userEppn, authUserEppn)) {
            common.setResumeSteps(signBookService.getResumeSteps(signBook, authUserEppn));
        }
        context.setShowSignRequest(buildShowSignRequestBackDtoInternal(context, common));
        if (toSignDocument != null) {
            DocumentValidationResult validation = documentValidationService.complete(
                    validationBytes, reports, auditTrail, toSignDocument.isPdf(), false);
            context.getShowSignRequest().setValidationSignatures(validation.getSignatures());
            context.getShowSignRequest().setValidationAvailable(validation.isValidationAvailable());
        }
        if (!hasDocumentsHistory && !steps.isEmpty()) {
            if (signRequest.getOriginalDocuments().size() == 1 && toSignDocument != null
                    && toSignDocument.getId() != null && toSignDocument.getId().equals(signRequest.getOriginalDocuments().get(0).getId())) {
                context.getShowSignRequest().setOriginalSignatures(context.getShowSignRequest().getValidationSignatures());
            } else {
                context.getShowSignRequest().setOriginalSignatures(readOriginalSignatures(signRequest, toSignDocument, reports));
            }
        }
        context.setSignUiFront(buildSignUiFrontDtoInternal(context, common));
        return context;
    }

    List<ValidationSignatureViewDto> readOriginalSignatures(SignRequest signRequest,
                                                          Document toSignDocument, Reports currentReports) {
        List<ValidationSignatureViewDto> signatures = new ArrayList<>();
        for (Document originalDocument : signRequest.getOriginalDocuments()) {
            if (!originalDocument.isPdf()) {
                continue;
            }
            try (InputStream input = originalDocument.getInputStream()) {
                byte[] bytes = input.readAllBytes();
                if (toSignDocument != null && originalDocument.getId() != null
                        && originalDocument.getId().equals(toSignDocument.getId())) {
                    signatures.addAll(documentValidationService.listEmbeddedSignatures(bytes, currentReports));
                } else {
                    signatures.addAll(documentValidationService.listEmbeddedSignatures(bytes));
                }
            } catch (IOException | RuntimeException e) {
                logger.warn("Unable to list signatures of original document {} for request {}",
                        originalDocument.getId(), signRequest.getId(), e);
            }
        }
        signatures.sort(Comparator.comparing(ValidationSignatureViewDto::getDate,
                Comparator.nullsLast(Comparator.naturalOrder())));
        return signatures;
    }

    @Transactional(readOnly = true)
    public AdminSignRequestShowViewDto buildAdminSignRequestShowView(Long id, String authUserEppn) {
        SignRequest signRequest = signRequestService.getByIdWithShowContext(id);
        if (signRequest == null) {
            return null;
        }
        SignBook signBook = signRequest.getParentSignBook();
        LiveWorkflow liveWorkflow = signBook != null ? signBook.getLiveWorkflow() : null;
        LiveWorkflowStep currentStep = liveWorkflow != null ? liveWorkflow.getCurrentStep() : null;
        Workflow workflow = liveWorkflow != null ? liveWorkflow.getWorkflow() : null;
        List<ShowSignRequestDto.DocumentDto> originalDocuments = signRequestService.getOriginalDocumentProjections(id).stream().map(mapper::toDocumentDto).toList();
        List<ShowSignRequestDto.DocumentDto> signedDocuments = signRequestService.getSignedDocumentProjections(id).stream().map(mapper::toDocumentDto).toList();
        List<ShowSignRequestDto.DocumentDto> documentsHistory = signRequestService.getDocumentsHistoryProjections(id).stream().map(mapper::toDocumentDto).toList();
        List<AdminCommentProjectionDto> comments = commentService.getAdminCommentsBySignRequest(id);
        List<AdminLogProjectionDto> logs = logService.getAdminLogsBySignRequest(signRequest.getId());
        AdminSignRequestShowViewDto dto = new AdminSignRequestShowViewDto();
        dto.setSignRequestTabs(signBook == null ? List.of() : signRequestService
                .getSignRequestTabProjections(signBook.getId(), authUserEppn).stream()
                .map(mapper::toSignRequestTabDto).toList());
        dto.setSignBookLight(mapper.toSignBookLightDto(signBook));
        dto.setSignRequestLight(mapper.toSignRequestLightDto(signRequest));
        dto.setSignRequestFull(mapper.toAdminSignRequestFullDto(signRequest, signBook, liveWorkflow, currentStep));
        dto.setWorkflow(mapper.toWorkflowMetaDto(workflow));
        dto.setOriginalDocuments(originalDocuments);
        dto.setSignedDocuments(signedDocuments);
        dto.setDocumentsHistory(documentsHistory);
        if (liveWorkflow != null) {
            List<ShowSignRequestDto.StepDto> steps = liveWorkflow.getLiveWorkflowSteps().stream().map(mapper::toStepDto).toList();
            markSignedRecipients(signBook, steps);
            dto.setSteps(steps);
        } else {
            dto.setSteps(List.of());
        }
        dto.setTargets(liveWorkflow == null ? List.of() : liveWorkflow.getTargets().stream().map(mapper::toTargetDto).toList());
        dto.setComments(comments.stream().map(mapper::toAdminCommentDto).toList());
        dto.setLogs(logs.stream().map(mapper::toAdminLogDto).toList());
        dto.setManager(true);
        return dto;
    }

    private void markSignedRecipients(SignBook signBook, List<ShowSignRequestDto.StepDto> steps) {
        Set<Long> signedRecipientIds = signBook.signedRecipientIds();
        steps.stream().flatMap(step -> step.getRecipients().stream())
                .filter(recipient -> signedRecipientIds.contains(recipient.getId()))
                .forEach(recipient -> recipient.setSigned(true));
    }

    private ShowSignRequestDto buildShowSignRequestBackDtoInternal(ShowSignRequestContextDto context, SignRequestFullDto common) {
        ShowSignRequestDto dto = new ShowSignRequestDto();
        dto.setSignBookLight(context.getSignBookLight());
        dto.setSignRequestLight(context.getSignRequestLight());
        dto.setSignRequestFull(common);
        dto.setWorkflow(context.getWorkflowMeta());
        dto.setUrlProfil(context.isOtpView() ? "otp" : "user");
        dto.setCanReplayNotif(context.isCanReplayNotif());
        dto.setReplayParticipant(context.isReplayParticipant());
        dto.setSelfReplayBlocked(context.isSelfReplayBlocked());
        dto.setInternalReplayAvailable(context.isInternalReplayAvailable());
        dto.setTempUsers(context.isTempUsers());
        dto.setLastStep(context.isLastStep());
        dto.setCurrentUserAsSigned(context.isCurrentUserAsSigned());
        dto.setSignatureIds(context.getSignatureIds());
        dto.setSignatureIssue(context.isSignatureIssue());
        dto.setSupervisors(context.getSupervisors());
        dto.setToSignDocumentContentType(context.getToSignDocumentContentType());
        dto.setPostits(context.getPostits());
        dto.setAttachments(context.getAttachments());
        dto.setOriginalDocuments(context.getOriginalDocuments());
        dto.setSignedDocuments(context.getSignedDocuments());
        dto.setExportedDocumentURI(context.getExportedDocumentURI());
        dto.setLastSignedDocumentContentType(context.getLastSignedDocumentContentType());
        dto.setHasNextSignBook(context.isHasNextSignBook());
        dto.setNextSignRequestId(context.getNextSignRequestId());
        dto.setFormInProgress(context.isFormInProgress());
        dto.setSignWiths(context.getSignWiths());
        dto.setSignWithLevels(context.getSignWithLevels());
        dto.setExpiredSignWiths(context.getExpiredSignWiths());
        dto.setAuditTrail(context.getAuditTrail());
        dto.setSize(context.getAuditTrailSize());
        dto.setSealCertOK(context.isSealCertOK());
        dto.setSealCertificatPropertieses(context.getSealCertificatPropertieses());
        dto.setSteps(context.getSteps());
        dto.setTargets(context.getTargets());
        dto.setClonedSignRequests(context.getClonedSignRequests());
        dto.setRecipientActions(context.getRecipientActions());
        dto.setSignRequestTabs(context.getSignRequestTabs());
        dto.setSignRequestTabCount(context.getNbSignRequestInSignBookParent());
        int currentTabIndex = context.getCurrentSignRequestTabIndex();
        int currentInitialTabIndex = findSignRequestTabListIndex(context.getSignRequestTabs(), context.getSignRequestId());
        dto.setCurrentSignRequestTabIndex(currentTabIndex);
        dto.setCurrentSignRequestTab(getSignRequestTabAt(context.getSignRequestTabs(), currentInitialTabIndex));
        dto.setPreviousSignRequestTab(getSignRequestTabAt(context.getSignRequestTabs(), currentInitialTabIndex - 1));
        dto.setNextSignRequestTab(getSignRequestTabAt(context.getSignRequestTabs(), currentInitialTabIndex + 1));
        dto.setLiveWorkflowStepCount(context.getSteps() != null ? context.getSteps().size() : 0);
        dto.setViewedByCurrentUser(context.isViewedByCurrentUser());
        dto.setViewRight(context.isViewRight());
        dto.setSignBookManageAllowed(context.isSignBookManageAllowed());
        dto.setLogs(context.getLogs());
        dto.setSignatureEvidences(context.getSignatureEvidences());
        dto.setPdfaCheck(context.getPdfaCheck());
        dto.setAuditTrailChecked(context.isAuditTrailChecked());
        dto.setExternalsRecipients(context.getExternalsRecipients());
        return dto;
    }

    private int findSignRequestTabListIndex(List<ShowSignRequestDto.SignRequestTabDto> signRequestTabs, Long signRequestId) {
        if (signRequestTabs == null || signRequestId == null) {
            return -1;
        }
        for (int i = 0; i < signRequestTabs.size(); i++) {
            ShowSignRequestDto.SignRequestTabDto tab = signRequestTabs.get(i);
            if (tab != null && signRequestId.equals(tab.getId())) {
                return i;
            }
        }
        return -1;
    }

    private ShowSignRequestDto.SignRequestTabDto getSignRequestTabAt(List<ShowSignRequestDto.SignRequestTabDto> signRequestTabs, int index) {
        if (signRequestTabs == null || index < 0 || index >= signRequestTabs.size()) {
            return null;
        }
        return signRequestTabs.get(index);
    }

    private SignUiFrontDto buildSignUiFrontDtoInternal(ShowSignRequestContextDto context, SignRequestFullDto common) {
        SignUiFrontDto dto = new SignUiFrontDto();
        dto.setSignRequestId(common.getSignRequestId());
        dto.setDataId(common.getDataId());
        dto.setFormId(common.getFormId());
        dto.setSteps(context.getSteps() != null ? context.getSteps() : List.of());
        dto.setCurrentSignRequestParamses(mapper.toSignRequestParamsFrontDtos(common.getSignRequestParams()));
        dto.setSignImageNumber(context.getSignImageNumber());
        dto.setCurrentSignType(common.getCurrentSignType());
        dto.setSignable(common.getSignable());
        dto.setEditable(common.getEditable());
        dto.setComments(mapper.toCommentFrontDtos(common.getComments(), context));
        dto.setSpots(mapper.toSignRequestParamsFrontDtos(common.getSpots()));
        dto.setPdf(common.getPdf());
        dto.setCurrentStepNumber(common.getCurrentStepNumber());
        dto.setCurrentStepMultiSign(common.getCurrentStepMultiSign());
        dto.setCurrentStepSingleSignWithAnnotation(common.getCurrentStepSingleSignWithAnnotation());
        dto.setCurrentStepMinSignLevel(common.getCurrentStepMinSignLevel());
        dto.setWorkflowAvailable(context.isWorkflowAvailable());
        dto.setSignImages(common.getSignImages());
        dto.setUserName(context.getUserName());
        dto.setAuthUserName(context.getAuthUserName());
        dto.setFields(context.getFieldFrontDtos());
        dto.setStepRepeatable(common.getStepRepeatable());
        dto.setStatus(common.getStatus());
        dto.setAction(common.getAction());
        dto.setNbSignRequests(common.getNbSignRequests());
        dto.setNbPendingSignRequests(common.getNbPendingSignRequests());
        dto.setNotSigned(common.getNotSigned());
        dto.setAttachmentAlert(common.getAttachmentAlert());
        dto.setAttachmentRequire(common.getAttachmentRequire());
        dto.setOtp(context.isOtpView());
        dto.setRestore(context.isRestore());
        dto.setPhone(context.getPhone());
        dto.setReturnToHomeAfterSign(context.getReturnToHomeAfterSign());
        dto.setManager(common.getManager());
        dto.setSpotAddAllowed(common.getSpotAddAllowed());
        return dto;
    }
    private List<String> fetchSignImagesForRequest(Long signRequestId, String userEppn, String authUserEppn, HttpSession httpSession)
            throws IOException, EsupSignatureUserException {
        Long userShareId = getUserShareId(httpSession);
        return signBookService.getSignImagesForSignRequest(signRequestId, userEppn, authUserEppn, userShareId);
    }
    private Long getUserShareId(HttpSession httpSession) {
        if (httpSession == null) {
            return null;
        }
        Object userShareString = httpSession.getAttribute("userShareId");
        if (userShareString == null) {
            return null;
        }
        return Long.valueOf(userShareString.toString());
    }
}
