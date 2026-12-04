package org.esupportail.esupsignature.service;

import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.dto.page.user.share.UserShareViewDto;
import org.esupportail.esupsignature.dto.projection.jpa.UserProjectionDto;
import org.esupportail.esupsignature.entity.*;
import org.esupportail.esupsignature.entity.enums.ShareType;
import org.esupportail.esupsignature.exception.EsupSignatureUserException;
import org.esupportail.esupsignature.repository.DataRepository;
import org.esupportail.esupsignature.repository.FormRepository;
import org.esupportail.esupsignature.repository.UserShareRepository;
import org.esupportail.esupsignature.repository.WorkflowRepository;
import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.*;

@Service
public class UserShareService {

    private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter
            .ofPattern("uuuu-MM-dd'T'HH:mm").withResolverStyle(ResolverStyle.STRICT);

    private final GlobalProperties globalProperties;
    private final UserShareRepository userShareRepository;
    private final FormRepository formRepository;
    private final DataRepository dataRepository;
    private final UserService userService;
    private final MessageSource messageSource;
    private final WorkflowRepository workflowRepository;

    public UserShareService(GlobalProperties globalProperties,
                            UserShareRepository userShareRepository,
                            FormRepository formRepository,
                            DataRepository dataRepository,
                            UserService userService, MessageSource messageSource, WorkflowRepository workflowRepository) {
        this.globalProperties = globalProperties;
        this.userShareRepository = userShareRepository;
        this.formRepository = formRepository;
        this.dataRepository = dataRepository;
        this.userService = userService;
        this.messageSource = messageSource;
        this.workflowRepository = workflowRepository;
    }

    private Date parseDate(String value) {
        if (!StringUtils.hasText(value)) {
            return null;
        }
        try {
            return Date.from(LocalDateTime.parse(value, DATE_FORMATTER).atZone(ZoneId.systemDefault()).toInstant());
        } catch (DateTimeParseException e) {
            throw new EsupSignatureUserException(message("usershare.error.invalidDates"));
        }
    }

    private void validateDates(Date beginDate, Date endDate) {
        if (beginDate != null && endDate != null && !beginDate.before(endDate)) {
            throw new EsupSignatureUserException(message("usershare.error.invalidDates"));
        }
    }

    private String message(String key) {
        return messageSource.getMessage(key, null, LocaleContextHolder.getLocale());
    }

    @Transactional
    public List<User> getSuUsers(String authUserEppn) {
        List<User> suUsers = new ArrayList<>();
        if(globalProperties.getShareMode() > 0) {
            for (UserShare userShare : userShareRepository.findByToUsersEppnIn(Collections.singletonList(authUserEppn))) {
                if (!suUsers.contains(userShare.getUser()) && checkUserShareDate(userShare)) {
                    User user = userShare.getUser();
                    user.setUserShareId(userShare.getId());
                    suUsers.add(user);
                }
            }
        }
        return suUsers;
    }

    public List<UserShare> getByWorkflowId(Long id) {
        return userShareRepository.findByWorkflowId(id);
    }

    public void createUserShare(Boolean signWithOwnSign, Boolean forceTransmitEmails, List<Long> formsIds, List<Long> workflowsIds, String[] types, List<User> userEmails, Date beginDate, Date endDate, User user, boolean includePreviousSignBooks) throws EsupSignatureUserException {
        validateDates(beginDate, endDate);
        UserShare userShare = new UserShare();
        userShare.setIncludePreviousSignBooks(includePreviousSignBooks);
        userShare.setUser(user);
        if(globalProperties.getShareMode() > 2) {
            userShare.setSignWithOwnSign(signWithOwnSign);
        } else if(globalProperties.getShareMode() > 1) {
            userShare.setSignWithOwnSign(false);
        } else if(globalProperties.getShareMode() > 0) {
            userShare.setSignWithOwnSign(true);
        }
        List<ShareType> shareTypes = new ArrayList<>();
        for(String type : types) {
            shareTypes.add(ShareType.valueOf(type));
        }
        userShare.getShareTypes().addAll(shareTypes);
        for(Long formId : formsIds) {
            Form form = formRepository.findById(formId).orElseThrow();
            if(new HashSet<>(form.getAuthorizedShareTypes()).containsAll(shareTypes)) {
                userShare.setForm(form);
            } else {
                throw new EsupSignatureUserException("La délégation du formulaire : " + form.getTitle() + " n'est pas autorisée");
            }
        }
        for(Long workflowId : workflowsIds) {
            Workflow workflow = workflowRepository.findById(workflowId).orElseThrow();
            if(userShareRepository.findByUserEppnAndWorkflow(user.getEppn(), workflow).isEmpty()) {
                if (new HashSet<>(workflow.getAuthorizedShareTypes()).containsAll(shareTypes)) {
                 userShare.setWorkflow(workflow);
                } else {
                 throw new EsupSignatureUserException("La délégation du circuit : " + workflow.getDescription() + " n'est pas autorisée");
                }
            } else {
                throw new EsupSignatureUserException("Une délégation pour ce circuit existe déjà, merci de la modifier");
            }
        }
        if(formsIds.isEmpty() && workflowsIds.isEmpty()) {
            userShare.setAllSignRequests(true);
        }
        userShare.setForceTransmitEmails(forceTransmitEmails);
        userShare.getToUsers().addAll(userEmails);
        userShare.setBeginDate(beginDate);
        userShare.setEndDate(endDate);
        userShareRepository.save(userShare);
    }

    public void addUserShare(User authUser, Boolean signWithOwnSign, Boolean forceTransmitEmails, Long[] form, Long[] workflow, String[] types, String[] userEmails, String beginDate, String endDate, boolean includePreviousSignBooks) throws EsupSignatureUserException {
        List<User> users = new ArrayList<>();
        for (String userEmail : userEmails) {
            users.add(userService.getUserByEmail(userEmail));
        }
        Date beginDateDate = parseDate(beginDate);
        Date endDateDate = parseDate(endDate);
        createUserShare(signWithOwnSign, forceTransmitEmails, Arrays.asList(form), Arrays.asList(workflow), types, users, beginDateDate, endDateDate, authUser, includePreviousSignBooks);
    }

    @Transactional
    public void updateUserShare(String authUserEppn, String[] types, String[] userEmails, String beginDate, String endDate, Long userShareId, Boolean signWithOwnSign, Boolean forceTransmitEmails, boolean includePreviousSignBooks) {
        User authUser = userService.getByEppn(authUserEppn);
        UserShare userShare = getById(userShareId);
        if (!userShare.getUser().equals(authUser)) {
            throw new AccessDeniedException(message("usershare.error.accessDenied"));
        }
        Date beginDateDate = parseDate(beginDate);
        Date endDateDate = parseDate(endDate);
        validateDates(beginDateDate, endDateDate);
        userShare.setIncludePreviousSignBooks(includePreviousSignBooks);
        if(globalProperties.getShareMode() > 2) {
            userShare.setSignWithOwnSign(signWithOwnSign);
        } else if(globalProperties.getShareMode() > 1) {
            userShare.setSignWithOwnSign(false);
        } else if(globalProperties.getShareMode() > 0) {
            userShare.setSignWithOwnSign(true);
        }
        userShare.setForceTransmitEmails(forceTransmitEmails);
        userShare.getToUsers().clear();
        for (String userEmail : userEmails) {
            userShare.getToUsers().add(userService.getUserByEmail(userEmail));
        }
        userShare.getShareTypes().clear();
        List<ShareType> authorizedShareTypes = new ArrayList<>();
        if(userShare.getWorkflow() != null) {
            authorizedShareTypes.addAll(userShare.getWorkflow().getAuthorizedShareTypes());
        }
        if(userShare.getForm() != null ) {
            authorizedShareTypes.addAll(userShare.getForm().getAuthorizedShareTypes());
        }
        if(userShare.getAllSignRequests()) {
            authorizedShareTypes.addAll(Arrays.asList(ShareType.values()));
        }
        for(String type : types) {
            if(authorizedShareTypes.contains(ShareType.valueOf(type))) {
                userShare.getShareTypes().add(ShareType.valueOf(type));
            }
        }
        userShare.setBeginDate(beginDateDate);
        userShare.setEndDate(endDateDate);
    }

    @Transactional
    public Boolean checkShareForSignRequest(String fromUserEppn, String toUserEppn, SignBook signbook, ShareType shareType) {
        return !getApplicableShares(fromUserEppn, toUserEppn, signbook, shareType).isEmpty();
    }

    private List<UserShare> getApplicableShares(String fromUserEppn, String toUserEppn, SignBook signbook, ShareType shareType) {
        List<UserShare> userShares = new ArrayList<>(userShareRepository.findByUserEppnAndToUsersEppnInAndAllSignRequestsIsTrueAndShareTypesContains(fromUserEppn, Collections.singletonList(toUserEppn), shareType));
        if (signbook.getLiveWorkflow().getWorkflow() != null) {
            userShares.addAll(userShareRepository.findByUserEppnAndToUsersEppnInAndWorkflowAndShareTypesContains(fromUserEppn, Collections.singletonList(toUserEppn), signbook.getLiveWorkflow().getWorkflow(), shareType));
            List<Form> forms = formRepository.findByWorkflowIdEquals(signbook.getLiveWorkflow().getWorkflow().getId());
            if(!forms.isEmpty() && forms.get(0) != null) {
                userShares.addAll(userShareRepository.findByUserEppnAndToUsersEppnInAndFormAndShareTypesContains(fromUserEppn, Collections.singletonList(toUserEppn), forms.get(0), shareType));
            }
        }
        Data data = dataRepository.findBySignBook(signbook);
        if(data != null && data.getForm() != null) {
            userShares.addAll(userShareRepository.findByUserEppnAndToUsersEppnInAndFormAndShareTypesContains(fromUserEppn, Collections.singletonList(toUserEppn), data.getForm(), shareType));
        }
        return userShares.stream().filter(userShare -> checkUserShareDate(userShare)
                && (userShare.getIncludePreviousSignBooks() || checkUserShareDate(userShare, signbook.getCreateDate())))
                .distinct().toList();
    }

    @Transactional(readOnly = true)
    public UserShare getSigningShare(String fromUserEppn, String toUserEppn, SignBook signBook, Long userShareId) {
        List<UserShare> userShares = getApplicableShares(fromUserEppn, toUserEppn, signBook, ShareType.sign);
        if (userShareId != null) {
            for (UserShare userShare : userShares) {
                if (userShareId.equals(userShare.getId())) {
                    return userShare;
                }
            }
        }
        // A session may refer to another scope; only applicable shares may determine the signer.
        if (!userShares.isEmpty()) {
            boolean signWithOwnSign = Boolean.TRUE.equals(userShares.get(0).getSignWithOwnSign());
            if (userShares.stream().allMatch(userShare -> Boolean.TRUE.equals(userShare.getSignWithOwnSign()) == signWithOwnSign)) {
                return userShares.get(0);
            }
        }
        throw new AccessDeniedException(message("usershare.error.signingShare"));
    }

    @Transactional(readOnly = true)
    public boolean isActiveShare(Long id, String fromUserEppn, String toUserEppn) {
        return userShareRepository.findById(id).filter(userShare -> userShare.getUser().getEppn().equals(fromUserEppn)
                && userShare.getToUsers().stream().anyMatch(user -> toUserEppn.equals(user.getEppn()))
                && checkUserShareDate(userShare)).isPresent();
    }

    public Boolean isOneShareActive(String fromUserEppn, String toUserEppn) {
        List<UserShare> userShares = userShareRepository.findByUserEppnAndToUsersEppnIn(fromUserEppn, Collections.singletonList(toUserEppn));
        for(UserShare userShare : userShares) {
            if (checkUserShareDate(userShare)) {
                return true;
            }
        }
        return false;
    }

    public Boolean checkFormShare(String fromUserEppn, String toUserEppn, ShareType shareType, Form form) {
        if(fromUserEppn.equals(toUserEppn)) {
            return true;
        }
        List<UserShare> userShares = getUserShares(fromUserEppn, Collections.singletonList(toUserEppn), shareType);
        for(UserShare userShare : userShares) {
            if(checkUserShareDate(userShare) && (Boolean.TRUE.equals(userShare.getAllSignRequests())
                    || (userShare.getForm() != null && userShare.getForm().equals(form)))) {
                return true;
            }
        }
        return false;
    }

    public Boolean checkWorkflowShare(String fromUserEppn, String toUserEppn, ShareType shareType, Workflow workflow) {
        if(fromUserEppn.equals(toUserEppn)) {
            return true;
        }
        List<UserShare> userShares = getUserShares(fromUserEppn, Collections.singletonList(toUserEppn), shareType);
        for(UserShare userShare : userShares) {
            if(checkUserShareDate(userShare) && (Boolean.TRUE.equals(userShare.getAllSignRequests())
                    || (userShare.getWorkflow() != null && userShare.getWorkflow().equals(workflow)))) {
                return true;
            }
        }
        return false;
    }

    public Boolean isOneShareByType(String fromUserEppn, String toUserEppn, ShareType shareType) {
        if(fromUserEppn.equals(toUserEppn)) {
            return true;
        }
        List<UserShare> userShares = getUserShares(fromUserEppn, Collections.singletonList(toUserEppn), shareType);
        return userShares.stream().anyMatch(this::checkUserShareDate);
    }

    public List<UserShare> getUserShares(String fromUserEppn, List<String> toUsers, ShareType shareType) {
        return userShareRepository.findByUserEppnAndToUsersEppnInAndShareTypesContains(fromUserEppn, toUsers, shareType);
    }

    public Boolean checkUserShareDate(UserShare userShare, Date checkDate) {
        if((userShare.getBeginDate() == null
                || !checkDate.before(userShare.getBeginDate()))
                && (userShare.getEndDate() == null
                || checkDate.before(userShare.getEndDate()))) {
            return true;
        }
        return false;
    }

    public Boolean checkUserShareDate(UserShare userShare) {
        Date checkDate = new Date();
        return checkUserShareDate(userShare, checkDate);
    }

    public List<UserShare> getUserSharesByUser(String authUserEppn) {
        return userShareRepository.findByUserEppn(authUserEppn);
    }

    @Transactional(readOnly = true)
    public List<UserShareViewDto> getUserShareViewsByUser(String authUserEppn) {
        return userShareRepository.findViewByUserEppn(authUserEppn).stream()
                .map(this::toViewDto)
                .toList();
    }

    @Transactional(readOnly = true)
    public Optional<UserShareViewDto> getUserShareViewByIdAndUser(Long id, String authUserEppn) {
        return userShareRepository.findViewByIdAndUserEppn(id, authUserEppn)
                .map(this::toViewDto);
    }

    public UserShare getById(Long id) {
        return userShareRepository.findById(id).orElseThrow();
    }

    private UserShareViewDto toViewDto(UserShare userShare) {
        UserShareViewDto dto = new UserShareViewDto();
        dto.setId(userShare.getId());
        dto.setUserEppn(userShare.getUser().getEppn());
        dto.setSignWithOwnSign(userShare.getSignWithOwnSign());
        dto.setForceTransmitEmails(userShare.getForceTransmitEmails());
        dto.setIncludePreviousSignBooks(userShare.getIncludePreviousSignBooks());
        dto.setForm(toFormRefDto(userShare.getForm()));
        dto.setWorkflow(toWorkflowRefDto(userShare.getWorkflow()));
        dto.setAllSignRequests(userShare.getAllSignRequests());
        dto.setBeginDate(userShare.getBeginDate());
        dto.setEndDate(userShare.getEndDate());
        dto.setCreateDate(userShare.getCreateDate());
        dto.setShareTypes(new HashSet<>(userShare.getShareTypes()));
        dto.setToUsers(toDelegatedUsers(userShare.getToUsers()));
        return dto;
    }

    private UserShareViewDto.FormRefDto toFormRefDto(Form form) {
        if (form == null) {
            return null;
        }
        return new UserShareViewDto.FormRefDto(
                form.getTitle(),
                new HashSet<>(form.getAuthorizedShareTypes())
        );
    }

    private UserShareViewDto.WorkflowRefDto toWorkflowRefDto(Workflow workflow) {
        if (workflow == null) {
            return null;
        }
        return new UserShareViewDto.WorkflowRefDto(
                workflow.getTitle(),
                workflow.getDescription(),
                new HashSet<>(workflow.getAuthorizedShareTypes())
        );
    }

    private List<UserProjectionDto> toDelegatedUsers(List<User> toUsers) {
        Map<String, UserProjectionDto> usersByKey = new LinkedHashMap<>();
        for (User toUser : toUsers) {
            if (toUser == null) {
                continue;
            }
            String key = StringUtils.hasText(toUser.getEmail()) ? toUser.getEmail() : toUser.getEppn();
            usersByKey.putIfAbsent(key, new UserShareViewDto.DelegatedUserDto(
                    toUser.getName(),
                    toUser.getFirstname(),
                    toUser.getEppn(),
                    toUser.getEmail()
            ));
        }
        return new ArrayList<>(usersByKey.values());
    }

    @Transactional
    public void delete(Long userShareId, String authUserEppn) {
        User authUser = userService.getByEppn(authUserEppn);
        UserShare userShare = getById(userShareId);
        if (userShare.getUser().equals(authUser)) {
            delete(userShare);
        }
    }

    public void deleteAll(String authUserEppn) {
        List<UserShare> userShares = userShareRepository.findByUserEppn(authUserEppn);
        userShareRepository.deleteAll(userShares);
    }

    public void delete(UserShare userShare) {
        userShareRepository.delete(userShare);
    }

    public List<UserShare> getUserSharesByForm(Form form) {
        return userShareRepository.findByFormId(form.getId());
    }


    public List<UserShare> getByUserAndToUsersInAndShareTypesContains(String userEppn, User authUser, ShareType shareType) {
        return userShareRepository.findByUserEppnAndToUsersEppnInAndShareTypesContains(userEppn, Collections.singletonList(authUser.getEppn()), shareType);
    }

    public List<UserShare> getUserSharesToUser(String eppn) {
        return userShareRepository.findByToUsersEppnIn(Collections.singletonList(eppn));
    }

    public List<UserShare> getByToUsersEppnInAndShareTypesContains(List<String> eppns, ShareType shareType) {
        return userShareRepository.findByToUsersEppnInAndShareTypesContains(eppns, shareType);
    }
}
