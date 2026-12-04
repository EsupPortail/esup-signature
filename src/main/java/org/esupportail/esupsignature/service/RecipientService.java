package org.esupportail.esupsignature.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.esupportail.esupsignature.dto.ws.RecipientWsDto;
import org.esupportail.esupsignature.dto.ws.WorkflowStepDto;
import org.esupportail.esupsignature.entity.*;
import org.esupportail.esupsignature.entity.enums.ActionType;
import org.esupportail.esupsignature.entity.enums.ShareType;
import org.esupportail.esupsignature.entity.enums.UserType;
import org.esupportail.esupsignature.exception.EsupSignatureRuntimeException;
import org.esupportail.esupsignature.repository.RecipientRepository;
import org.esupportail.esupsignature.service.interfaces.listsearch.UserListService;
import org.esupportail.esupsignature.service.utils.WebUtilsService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.stream.Collectors;

@Service
public class RecipientService {

    private final static Logger logger = LoggerFactory.getLogger(RecipientService.class);

    @PersistenceContext
    private EntityManager entityManager;

    private final RecipientRepository recipientRepository;
    private final WebUtilsService webUtilsService;
    private final UserListService userListService;
    private final UserService userService;
    private final ObjectMapper objectMapper;
    private final UserShareService userShareService;

    public RecipientService(RecipientRepository recipientRepository, WebUtilsService webUtilsService, UserListService userListService, UserService userService, ObjectMapper objectMapper, UserShareService userShareService) {
        this.recipientRepository = recipientRepository;
        this.webUtilsService = webUtilsService;
        this.userListService = userListService;
        this.userService = userService;
        this.objectMapper = objectMapper;
        this.userShareService = userShareService;
    }

    public Recipient createRecipient(User user) {
        Recipient recipient = new Recipient();
        recipient.setUser(user);
        recipientRepository.save(recipient);
        return recipient;
    }

    /** Supprime les brouillons de tous les destinataires avant la suppression de la demande. */
    @Transactional
    public void deleteDraftsBySignRequestId(Long signRequestId) {
        List<Recipient> recipients = recipientRepository.findWithDraftsBySignRequestId(signRequestId);
        for (Recipient recipient : recipients) {
            recipient.getDraftSignRequestParams().removeIf(params -> params.getSignRequest() != null
                    && Objects.equals(params.getSignRequest().getId(), signRequestId));
            recipient.getDataDrafts().removeIf(draft -> Objects.equals(draft.getSignRequest().getId(), signRequestId));
        }
        if (!recipients.isEmpty()) {
            // Exécute la suppression des orphelins avant celle de la demande référencée.
            entityManager.flush();
        }
    }

    public Recipient getById(Long id) {
        return recipientRepository.findById(id).orElse(null);
    }

    public boolean needSign(List<Recipient> recipients, String userEppn) {
        List<Recipient> recipients1 = recipients.stream().filter(recipient -> recipient.getUser().getEppn().equals(userEppn)).toList();
        if(!recipients1.isEmpty() && !recipients1.get(0).getSigned()) {
            return true;
        }
        return false;
    }

    public boolean validateRecipient(SignRequest signRequest, String userEppn) {
        return validateRecipient(signRequest, userEppn, signRequest.getSignRequestParams());
    }

    public boolean validateRecipient(SignRequest signRequest, String userEppn, List<SignRequestParams> signRequestParamses) {
        User user = userService.getByEppn(userEppn);
        Set<Long> targetedRecipientIds;
        if (signRequestParamses == null) {
            targetedRecipientIds = Set.of();
        } else {
            targetedRecipientIds = signRequestParamses.stream()
                    .map(SignRequestParams::getRecipientId)
                    .filter(Objects::nonNull)
                    .collect(Collectors.toSet());
        }
        if(!targetedRecipientIds.isEmpty()) {
            List<Recipient> recipientsToValidate = signRequest.getParentSignBook().getLiveWorkflow().getCurrentStep().getRecipients().stream()
                    .filter(recipient1 -> targetedRecipientIds.contains(recipient1.getId()))
                    .toList();
            if(recipientsToValidate.isEmpty()) {
                logger.error("validateRecipient : no targeted recipient found for user " + userEppn + " in signRequest " + signRequest.getId());
                return false;
            }
            for (Recipient recipientToValidate : recipientsToValidate) {
                if(signRequest.getRecipientHasSigned().get(recipientToValidate) != null) {
                    signRequest.getRecipientHasSigned().get(recipientToValidate).setActionType(ActionType.signed);
                    signRequest.getRecipientHasSigned().get(recipientToValidate).setUserIp(webUtilsService.getClientIp());
                    signRequest.getRecipientHasSigned().get(recipientToValidate).setDate(new Date());
                }
                allSigned(signRequest, recipientToValidate);
            }
            return true;
        }

        Recipient recipient;
        Optional<Recipient> validateRecipient = signRequest.getParentSignBook().getLiveWorkflow().getCurrentStep().getRecipients().stream().filter(r -> r.getUser().getEppn().equals(userEppn)).findFirst();
        if(validateRecipient.isEmpty()) {
            if (!signRequest.getParentSignBook().getLiveWorkflow().getCurrentStep().getRecipients().isEmpty()) {
                List<UserShare> userShares = userShareService.getByUserAndToUsersInAndShareTypesContains(signRequest.getParentSignBook().getLiveWorkflow().getCurrentStep().getRecipients().get(0).getUser().getEppn(), user, ShareType.sign);
                if(!userShares.isEmpty() && userShares.get(0).getToUsers().contains(user)) {
                    recipient = createRecipient(userShares.get(0).getToUsers().get(0));
                    Recipient recipient1 =  signRequest.getParentSignBook().getLiveWorkflow().getCurrentStep().getRecipients().get(0);
                    signRequest.getRecipientHasSigned().get(recipient1).setActionType(ActionType.signed);
                    signRequest.getRecipientHasSigned().get(recipient1).setUserIp(webUtilsService.getClientIp());
                    signRequest.getRecipientHasSigned().get(recipient1).setDate(new Date());
                } else {
                    logger.error("validateRecipient : recipient not found for user " + userEppn + " in signRequest " + signRequest.getId());
                    return false;
                }
            } else {
                logger.error("validateRecipient : recipient not found for user " + userEppn + " in signRequest " + signRequest.getId());
                return false;
            }
        } else {
            recipient = validateRecipient.get();
            signRequest.getRecipientHasSigned().get(recipient).setActionType(ActionType.signed);
            signRequest.getRecipientHasSigned().get(recipient).setUserIp(webUtilsService.getClientIp());
            signRequest.getRecipientHasSigned().get(recipient).setDate(new Date());
        }
        allSigned(signRequest, recipient);
        return true;
    }

    public void allSigned(SignRequest signRequest, Recipient recipient) {
        recipient.setSigned(signRequest.getParentSignBook().getSignRequests().stream().noneMatch(signRequest1 -> signRequest1.getRecipientHasSigned().get(recipient) == null || signRequest1.getRecipientHasSigned().get(recipient).getActionType().equals(ActionType.none)));
    }

    public long recipientsContainsUser(List<Recipient> recipients, String userEppn) {
        return recipients.stream().filter(recipient -> recipient.getUser().getEppn().equals(userEppn)).count();
    }

    public void anonymze(User user, User anonymous) {
        List<Recipient> recipients = recipientRepository.findByUser(user);
        for (Recipient recipient : recipients) {
            recipient.setUser(anonymous);
        }
    }

    public List<String> getAllRecipientsEmails(List<RecipientWsDto> recipients) {
        List<User> users = new ArrayList<>();
        if (recipients != null && !recipients.isEmpty()) {
            for (RecipientWsDto recipient : recipients) {
                List<String> groupList = userListService.getUsersEmailFromList(recipient.getEmail());
                if(groupList.isEmpty()) {
                    users.add(userService.getUserByEmail(recipient.getEmail()));
                } else {
                    for(String email : groupList) {
                        users.add(userService.getUserByEmail(email));
                    }
                }
            }
        }
        return users.stream().filter(Objects::nonNull).map(User::getEmail).collect(Collectors.toList());
    }

    @Transactional
    public List<WorkflowStepDto> convertRecipientEmailsToStep(List<String> recipientEmails) {
        List<RecipientWsDto> recipientWsDtos = new ArrayList<>();
        if (recipientEmails != null && !recipientEmails.isEmpty()) {
            for (String recipientEmail : recipientEmails) {
                String[] userStrings = recipientEmail.split("\\*");
                if(userStrings.length < 2) {
                    recipientWsDtos.add(new RecipientWsDto(recipientEmail));
                    continue;
                }
                String userEmail = userStrings[1];
                for(String realUserEmail : getAllRecipientsEmails(Collections.singletonList(new RecipientWsDto(userEmail)))) {
                    RecipientWsDto recipientWsDto = new RecipientWsDto();
                    recipientWsDto.setStep(Integer.parseInt(userStrings[0]));
                    recipientWsDto.setEmail(realUserEmail);
                    User user = userService.getUserByEmail(realUserEmail);
                    if(user.getUserType().equals(UserType.external) && userStrings.length > 2) {
                        userService.updatePhone(user.getEppn(), userStrings[2]);
                    }
                    recipientWsDtos.add(recipientWsDto);
                }
            }
        }
        return getWorkflowStepDtos(recipientWsDtos);
    }

    public List<WorkflowStepDto> getWorkflowStepDtos(List<RecipientWsDto> recipientWsDtos) {
        List<WorkflowStepDto> workflowStepDtos = new ArrayList<>();
        for(RecipientWsDto recipient : recipientWsDtos) {
            if(workflowStepDtos.stream().noneMatch(w -> w.getStepNumber().equals(recipient.getStep()))) {
                WorkflowStepDto workflowStepDto = new WorkflowStepDto();
                workflowStepDto.setStepNumber(recipient.getStep());
                addRecipientInStep(workflowStepDto, recipient);
                workflowStepDtos.add(workflowStepDto);
            } else {
                addRecipientInStep(workflowStepDtos.stream().filter(w -> w.getStepNumber().equals(recipient.getStep())).findFirst().get(), recipient);
            }
        }
        return workflowStepDtos;
    }

    public List<WorkflowStepDto> convertStepsJsonStringToWorkflowStepDtos(String stepsJsonString) {
        logger.debug("received json : " + stepsJsonString);
        try {
            return Arrays.asList(objectMapper.readValue(stepsJsonString, WorkflowStepDto[].class));
        } catch (Exception e) {
            throw new EsupSignatureRuntimeException("error parsing stepsJsonString caused by " + e.getMessage() + " : " + stepsJsonString);
        }
    }

    public List<RecipientWsDto> convertRecipientEmailsToRecipientDto(List<String> recipientsEmails) {
        List<RecipientWsDto> recipientWsDtos = new ArrayList<>();
        if (recipientsEmails != null && !recipientsEmails.isEmpty()) {
            for (String recipientEmail : recipientsEmails) {
                recipientWsDtos.add(new RecipientWsDto(recipientEmail));
            }
        }
        return recipientWsDtos;
    }

    public void addRecipientInStep(WorkflowStepDto workflowStepDto, String email) {
        if(workflowStepDto.getRecipients().stream().noneMatch(r -> r.getEmail().equals(email))) {
            workflowStepDto.getRecipients().add(new RecipientWsDto(email));
        }
    }

    public void addRecipientInStep(WorkflowStepDto workflowStepDto, RecipientWsDto recipientWsDto) {
        if(workflowStepDto.getRecipients().stream().noneMatch(r -> r.getEmail().equals(recipientWsDto.getEmail()))) {
            workflowStepDto.getRecipients().add(recipientWsDto);
        }
    }
}
