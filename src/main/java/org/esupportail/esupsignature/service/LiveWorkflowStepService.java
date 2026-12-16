package org.esupportail.esupsignature.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.esupportail.esupsignature.dto.ws.RecipientWsDto;
import org.esupportail.esupsignature.dto.ws.WorkflowStepDto;
import org.esupportail.esupsignature.entity.*;
import org.esupportail.esupsignature.entity.enums.BusinessActionType;
import org.esupportail.esupsignature.entity.enums.SignLevel;
import org.esupportail.esupsignature.entity.enums.SignType;
import org.esupportail.esupsignature.entity.enums.UserType;
import org.esupportail.esupsignature.exception.EsupSignatureException;
import org.esupportail.esupsignature.exception.EsupSignatureRuntimeException;
import org.esupportail.esupsignature.repository.LiveWorkflowStepRepository;
import org.esupportail.esupsignature.repository.SignBookRepository;
import org.esupportail.esupsignature.service.security.otp.OtpService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

@Service
public class LiveWorkflowStepService {

    private static final Logger logger = LoggerFactory.getLogger(LiveWorkflowStepService.class);

    private final LiveWorkflowStepRepository liveWorkflowStepRepository;
    private final RecipientService recipientService;
    private final UserService userService;
    private final SignRequestService signRequestService;
    private final SignBookRepository signBookRepository;
    private final ActionService actionService;
    private final OtpService otpService;
    private final LogService logService;
    private final MessageSource messageSource;

    public LiveWorkflowStepService(LiveWorkflowStepRepository liveWorkflowStepRepository, RecipientService recipientService, UserService userService, SignRequestService signRequestService, SignBookRepository signBookRepository, ActionService actionService, OtpService otpService, LogService logService, MessageSource messageSource) {
        this.liveWorkflowStepRepository = liveWorkflowStepRepository;
        this.recipientService = recipientService;
        this.userService = userService;
        this.signRequestService = signRequestService;
        this.signBookRepository = signBookRepository;
        this.actionService = actionService;
        this.otpService = otpService;
        this.logService = logService;
        this.messageSource = messageSource;
    }

    public LiveWorkflowStep getById(Long liveWorkflowStepId) {
        return liveWorkflowStepRepository.findById(liveWorkflowStepId).orElse(null);
    }

    public LiveWorkflowStep createLiveWorkflowStep(SignBook signBook, WorkflowStep workflowStep, WorkflowStepDto step) throws EsupSignatureException {
        try {
            ObjectMapper mapper = new ObjectMapper();
            String jsonString = mapper.writeValueAsString(step);
            logger.debug("create LiveWorkflowStep with : " + jsonString);
        } catch (JsonProcessingException e) {
            logger.warn(e.getMessage(), e);
        }
        LiveWorkflowStep liveWorkflowStep = new LiveWorkflowStep();
        liveWorkflowStep.setWorkflowStep(workflowStep);
        if(StringUtils.hasText(step.getDescription())) {
            liveWorkflowStep.setDescription(step.getDescription());
        }
        liveWorkflowStep.setRepeatable(Objects.requireNonNullElse(step.getRepeatable(), false));
        liveWorkflowStep.setMultiSign(Objects.requireNonNullElse(step.getMultiSign(), true));
        liveWorkflowStep.setSingleSignWithAnnotation(Objects.requireNonNullElse(step.getSingleSignWithAnnotation(), false));
        liveWorkflowStep.setAutoSign(Objects.requireNonNullElse(step.getAutoSign(), false));
        liveWorkflowStep.setAllSignToComplete(Objects.requireNonNullElse(step.getAllSignToComplete(), false));
        liveWorkflowStep.setAttachmentAlert(Objects.requireNonNullElse(step.getAttachmentAlert(), false));
        liveWorkflowStep.setAttachmentRequire(Objects.requireNonNullElse(step.getAttachmentRequire(), false));
        liveWorkflowStep.setSignType(step.getSignType());
        liveWorkflowStep.setMinSignLevel(step.getMinSignLevel());
        liveWorkflowStep.setMaxSignLevel(step.getMaxSignLevel());
        liveWorkflowStep.setSealVisa(step.getSealVisa());
        liveWorkflowStep.setConvertToPDFA(step.getConvertToPDFA());
//        if(!step.getSignRequestParams().isEmpty()) {
//            liveWorkflowStep.getSignRequestParams().clear();
//            liveWorkflowStep.getSignRequestParams().addAll()
//        }
        if(step.getSignType() == null) {
            SignLevel minLevel = SignLevel.simple;
            if(signRequestService.isSigned(signBook, null)) {
                minLevel = SignLevel.advanced;
            }
            if(liveWorkflowStep.getSignType() == null || liveWorkflowStep.getSignType().getValue() < minLevel.getValue()) {
                liveWorkflowStep.setSignType(SignType.signature);
            }
            if(workflowStep != null) {
                liveWorkflowStep.setMinSignLevel(workflowStep.getMinSignLevel());
                liveWorkflowStep.setMaxSignLevel(workflowStep.getMaxSignLevel());
            }
        }
        liveWorkflowStep.setRepeatableSignType(step.getRepeatableSignType());
        liveWorkflowStepRepository.save(liveWorkflowStep);
        addRecipientsToWorkflowStep(signBook, liveWorkflowStep, step.getRecipients());
        return liveWorkflowStep;
    }

    public LiveWorkflowStep cloneLiveWorkflowStep(SignBook signBook, WorkflowStep workflowStep, LiveWorkflowStep step) throws EsupSignatureException {
        LiveWorkflowStep liveWorkflowStep = new LiveWorkflowStep();
        if (workflowStep == null) {
            workflowStep = step.getWorkflowStep();
        }
        liveWorkflowStep.setWorkflowStep(workflowStep);
        if(StringUtils.hasText(step.getDescription())) {
            liveWorkflowStep.setDescription(step.getDescription());
        }
        liveWorkflowStep.setRepeatable(Objects.requireNonNullElse(step.getRepeatable(), false));
        liveWorkflowStep.setMultiSign(Objects.requireNonNullElse(step.getMultiSign(), true));
        liveWorkflowStep.setSingleSignWithAnnotation(Objects.requireNonNullElse(step.getSingleSignWithAnnotation(), false));
        liveWorkflowStep.setAutoSign(Objects.requireNonNullElse(step.getAutoSign(), false));
        liveWorkflowStep.setAllSignToComplete(Objects.requireNonNullElse(step.getAllSignToComplete(), false));
        liveWorkflowStep.setAttachmentAlert(Objects.requireNonNullElse(step.getAttachmentAlert(), false));
        liveWorkflowStep.setAttachmentRequire(Objects.requireNonNullElse(step.getAttachmentRequire(), false));
        if(step.getSignType() == null) {
            SignLevel minLevel = SignLevel.simple;
            if(signRequestService.isSigned(signBook, null)) {
                minLevel = SignLevel.advanced;
            }
            if(liveWorkflowStep.getSignType() == null || liveWorkflowStep.getSignType().getValue() < minLevel.getValue()) {
                liveWorkflowStep.setSignType(SignType.signature);
            }
        } else {
            liveWorkflowStep.setSignType(step.getSignType());
            liveWorkflowStep.setMinSignLevel(step.getMinSignLevel());
            liveWorkflowStep.setMaxSignLevel(step.getMaxSignLevel());
        }
        liveWorkflowStep.setRepeatableSignType(step.getRepeatableSignType());
        List<RecipientWsDto> recipientWsDtos = new ArrayList<>();
        for(Recipient recipient : step.getRecipients()) {
            recipientWsDtos.add(recipient.getRecipientDto());
        }
        addRecipientsToWorkflowStep(signBook, liveWorkflowStep, recipientWsDtos);
        liveWorkflowStepRepository.save(liveWorkflowStep);
        return liveWorkflowStep;
    }

    public List<Recipient> addRecipientsToWorkflowStep(SignBook signBook, LiveWorkflowStep liveWorkflowStep, List<RecipientWsDto> recipientWsDtos) throws EsupSignatureException {
        return addRecipientsToWorkflowStep(signBook, liveWorkflowStep, recipientWsDtos, List.of());
    }

    private List<Recipient> addRecipientsToWorkflowStep(SignBook signBook, LiveWorkflowStep liveWorkflowStep, List<RecipientWsDto> recipientWsDtos, List<Recipient> previousRecipients) throws EsupSignatureException {
        List<String> recipientsEmails = recipientService.getAllRecipientsEmails(recipientWsDtos);
        List<Recipient> recipients = new ArrayList<>();
        for (String recipientEmail : recipientsEmails) {
            User recipientUser = userService.getUserByEmail(recipientEmail);
            if (recipientUser != null && liveWorkflowStep.getRecipients().stream()
                    .anyMatch(recipient -> recipientUser.equals(recipient.getUser()))) {
                continue;
            }
            if(recipientUser != null && recipientUser.getUserType().equals(UserType.external) && recipientWsDtos != null) {
                Optional<RecipientWsDto> optionalRecipientWsDto = recipientWsDtos.stream().filter(recipientWsDto1 -> recipientWsDto1.getEmail().equals(recipientEmail)).findFirst();
                if(optionalRecipientWsDto.isPresent()) {
                    RecipientWsDto recipientWsDto = optionalRecipientWsDto.get();
                    if(recipientUser.getUserType().equals(UserType.external)) {
                        if (StringUtils.hasText(recipientWsDto.getName())) {
                            recipientUser.setName(recipientWsDto.getName());
                        }
                        if (StringUtils.hasText(recipientWsDto.getFirstName())) {
                            recipientUser.setFirstname(recipientWsDto.getFirstName());
                        }
                        if (StringUtils.hasText(recipientWsDto.getPhone())) {
                            userService.updatePhone(recipientUser.getEppn(), recipientWsDto.getPhone());
                        }
                        recipientUser.setForceSms(recipientWsDto.getForceSms() != null && recipientWsDto.getForceSms());
                        userService.validateUserForPersistence(recipientUser, "addRecipientsToWorkflowStep");
                    }
                }
            }
            if(recipientUser != null) {
                Recipient recipient = previousRecipients.stream()
                        .filter(previousRecipient -> previousRecipient.getUser().getId().equals(recipientUser.getId()))
                        .findFirst()
                        .orElseGet(() -> recipientService.createRecipient(recipientUser));
                if (UserType.external.equals(recipientUser.getUserType()) && recipientWsDtos != null) {
                    recipientWsDtos.stream()
                            .filter(dto -> recipientEmail.equals(dto.getEmail()) && dto.getAllowedExternalAuths() != null)
                            .findFirst().ifPresent(dto -> {
                                otpService.validateExternalAuths(signBook, dto.getAllowedExternalAuths());
                                recipient.setAllowedExternalAuths(dto.getAllowedExternalAuths());
                            });
                }
                addRecipient(liveWorkflowStep, recipient);
                if(signBook.getTeam().stream().noneMatch(u -> u.getId().equals(recipientUser.getId()))) {
                    signBook.getTeam().add(recipientUser);
                }
                recipients.add(recipient);
            }
        }
        if(liveWorkflowStep.getRecipients().isEmpty() && !liveWorkflowStep.getAutoSign()) {
            throw new EsupSignatureException("Les destinataires sont vides ou n'ont pas été trouvés pour le circuit " + signBook.getWorkflowName());
        }
        return recipients;
    }

    public void addRecipient(LiveWorkflowStep liveWorkflowStep, Recipient recipient) {
        if(liveWorkflowStep.getRecipients().stream().noneMatch(r -> r.getUser().getEmail().equals(recipient.getUser().getEmail()))) {
            liveWorkflowStep.getRecipients().add(recipient);
        }
    }

    public void delete(LiveWorkflowStep liveWorkflowStep) {
        liveWorkflowStepRepository.delete(liveWorkflowStep);
    }

    public void delete(Long id) {
        Optional<LiveWorkflowStep> liveWorkflowStep = liveWorkflowStepRepository.findById(id);
        liveWorkflowStep.ifPresent(liveWorkflowStepRepository::delete);
    }

    public List<LiveWorkflowStep> getLiveWorkflowStepByWorkflowStep(WorkflowStep workflowStep) {
        return liveWorkflowStepRepository.findByWorkflowStep(workflowStep);
    }

    @Transactional
    public void replaceRecipientsToWorkflowStep(Long signBookId, Integer stepNumber, List<RecipientWsDto> recipientWsDtos) throws EsupSignatureException {
        replaceRecipientsToWorkflowStep(signBookId, stepNumber, recipientWsDtos, null);
    }

    @Transactional
    public void replaceRecipientsToWorkflowStep(Long signBookId, Integer stepNumber, List<RecipientWsDto> recipientWsDtos, String authUserEppn) throws EsupSignatureException {
        replaceRecipientsToWorkflowStep(signBookId, stepNumber, recipientWsDtos, authUserEppn, null, null);
    }

    @Transactional
    public void replaceRecipientsToWorkflowStep(Long signBookId, Integer stepNumber, List<RecipientWsDto> recipientWsDtos, String authUserEppn, SignLevel minSignLevel, SignLevel maxSignLevel) throws EsupSignatureException {
        replaceRecipientsToWorkflowStep(signBookId, stepNumber, recipientWsDtos, authUserEppn, minSignLevel, maxSignLevel, null);
    }

    @Transactional
    public void replaceRecipientsToWorkflowStep(Long signBookId, Integer stepNumber, List<RecipientWsDto> recipientWsDtos, String authUserEppn, SignLevel minSignLevel, SignLevel maxSignLevel, Boolean allSignToComplete) throws EsupSignatureException {
        SignBook signBook = signBookRepository.findByIdForUpdate(signBookId).orElseThrow();
        LiveWorkflowStep liveWorkflowStep = signBook.getLiveWorkflow().getLiveWorkflowSteps().get(stepNumber - 1);
        if (signBook.getLiveWorkflow().getLiveWorkflowSteps().indexOf(liveWorkflowStep) + 1 < signBook.getLiveWorkflow().getCurrentStepNumber()) {
            throw new EsupSignatureException("Impossible de modifier les destinataires d'une étape déjà passée");
        }
        SignLevel minimum;
        if (minSignLevel != null) {
            minimum = minSignLevel;
        } else {
            minimum = liveWorkflowStep.getMinSignLevel();
        }
        SignLevel maximum;
        if (maxSignLevel != null) {
            maximum = maxSignLevel;
        } else {
            maximum = liveWorkflowStep.getMaxSignLevel();
        }
        if (minSignLevel != null || maxSignLevel != null) {
            if (minimum.getValue() > maximum.getValue()
                    || (liveWorkflowStep.getSignType() != SignType.signature
                        && (minimum != SignLevel.simple || maximum != SignLevel.simple))) {
                throw new EsupSignatureException(messageSource.getMessage("stepsCard.invalidSignLevels", null, LocaleContextHolder.getLocale()));
            }
        }
        List<Recipient> oldRecipients = new ArrayList<>(liveWorkflowStep.getRecipients());
        String oldRecipientsLabel = recipientsToLogLabel(oldRecipients);
        Set<Long> signedRecipientIds = signBook.signedRecipientIds();
        List<Recipient> signedRecipients = oldRecipients.stream()
                .filter(recipient -> Boolean.TRUE.equals(recipient.getSigned()) || signedRecipientIds.contains(recipient.getId()))
                .toList();
        liveWorkflowStep.getRecipients().retainAll(signedRecipients);
        try {
            addRecipientsToWorkflowStep(signBook, liveWorkflowStep, recipientWsDtos, oldRecipients);
        } catch (EsupSignatureException e) {
            throw new EsupSignatureRuntimeException(e.getMessage(), e);
        }
        List<Recipient> recipients = liveWorkflowStep.getRecipients();
        for(Recipient oldRecipient : oldRecipients) {
            if (signedRecipients.contains(oldRecipient)) {
                continue;
            }
            otpService.deleteOtp(signBookId, oldRecipient.getUser());
            if(!signBook.getViewers().contains(oldRecipient.getUser()) && signBook.getLiveWorkflow().getLiveWorkflowSteps().stream()
                    .noneMatch(step ->
                            step.getRecipients().stream()
                                    .anyMatch(r -> r.getUser().equals(oldRecipient.getUser()))
                    )) {
                signBook.getTeam().remove(oldRecipient.getUser());
            }
        }
        if (minSignLevel != null || maxSignLevel != null) {
            // Widen first so the entity setters accept shifting the whole range.
            liveWorkflowStep.setMaxSignLevel(SignLevel.qualified);
            liveWorkflowStep.setMinSignLevel(minimum);
            liveWorkflowStep.setMaxSignLevel(maximum);
        }
        if (allSignToComplete != null) {
            liveWorkflowStep.setAllSignToComplete(allSignToComplete);
        }
        String newRecipientsLabel = recipientsToLogLabel(recipients);
        if (signBook.getLiveWorkflow().getCurrentStep().equals(liveWorkflowStep)) {
            for (SignRequest signRequest : signBook.getSignRequests()) {
                for (Recipient recipient : oldRecipients) {
                    if (!recipients.contains(recipient)) {
                        signRequest.getRecipientHasSigned().remove(recipient);
                    }
                }
                for (Recipient recipient : recipients) {
                    if (!oldRecipients.contains(recipient)) {
                        signRequest.getRecipientHasSigned().put(recipient, actionService.getEmptyAction());
                    }
                    if (UserType.external.equals(recipient.getUser().getUserType()) && !signedRecipients.contains(recipient)) {
                        otpService.generateOtpForRecipient(signBookId, recipient, recipient.getUser().getPhone());
                    }
                }
            }
        }
        logRecipientsReplacement(signBook, stepNumber, oldRecipientsLabel, newRecipientsLabel, authUserEppn);
    }

    private void logRecipientsReplacement(SignBook signBook, Integer stepNumber, String oldRecipientsLabel, String newRecipientsLabel, String authUserEppn) {
        String action = "Modification des destinataires de l'étape " + stepNumber;
        String comment = "Anciens destinataires : " + oldRecipientsLabel + "\nNouveaux destinataires : " + newRecipientsLabel;
        String logUserEppn = StringUtils.hasText(authUserEppn) ? authUserEppn : null;
        for (SignRequest signRequest : signBook.getSignRequests()) {
            signRequestService.updateStatus(signRequest.getId(), signRequest.getStatus(), BusinessActionType.RECIPIENTS_CHANGED, action, comment, "SUCCESS", null, null, null, stepNumber, logUserEppn, logUserEppn);
        }
    }

    private String recipientsToLogLabel(List<Recipient> recipients) {
        if (recipients == null || recipients.isEmpty()) {
            return "-";
        }
        List<String> labels = new ArrayList<>();
        for (Recipient recipient : recipients) {
            User user = recipient.getUser();
            if (user == null) {
                continue;
            }
            labels.add(userDisplayName(user) + " <" + user.getEmail() + ">");
        }
        return String.join(", ", labels);
    }

    private String userDisplayName(User user) {
        String displayName = ((user.getFirstname() == null ? "" : user.getFirstname()) + " " + (user.getName() == null ? "" : user.getName())).trim();
        if (StringUtils.hasText(displayName)) {
            return displayName;
        }
        return user.getEmail();
    }

}
