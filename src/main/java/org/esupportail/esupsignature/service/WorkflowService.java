package org.esupportail.esupsignature.service;

import org.esupportail.esupsignature.dto.projection.jpa.WorkflowDto;
import org.esupportail.esupsignature.dto.page.user.wiz.PersonalWorkflowUpdateDto;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PostConstruct;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.apache.commons.lang3.BooleanUtils;
import org.esupportail.esupsignature.dto.ws.RecipientWsDto;
import org.esupportail.esupsignature.dto.ws.WorkflowStepDto;
import org.esupportail.esupsignature.dto.ws.ComputedWorkflowDto;
import org.esupportail.esupsignature.dto.ui.global.WorkflowStepUserDto;
import org.esupportail.esupsignature.entity.*;
import org.esupportail.esupsignature.entity.enums.*;
import org.esupportail.esupsignature.exception.EsupSignatureException;
import org.esupportail.esupsignature.exception.EsupSignatureFsException;
import org.esupportail.esupsignature.exception.EsupSignatureRuntimeException;
import org.esupportail.esupsignature.exception.WorkflowPrefixAlreadyExistsException;
import org.esupportail.esupsignature.exception.EsupSignatureUserException;
import org.esupportail.esupsignature.repository.FormRepository;
import org.esupportail.esupsignature.repository.SignBookRepository;
import org.esupportail.esupsignature.repository.WorkflowRepository;
import org.esupportail.esupsignature.service.interfaces.fs.FsAccessFactoryService;
import org.esupportail.esupsignature.service.interfaces.listsearch.UserListService;
import org.esupportail.esupsignature.service.interfaces.workflow.ClassWorkflow;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.ContextRefreshedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class WorkflowService {

    private static final Logger logger = LoggerFactory.getLogger(WorkflowService.class);
    private final TagService tagService;
    private final CertificatService certificatService;

    @PersistenceContext
    private EntityManager entityManager;

    private final  List<Workflow> workflows;
    private final  WorkflowRepository workflowRepository;
    private final  WorkflowStepService workflowStepService;
    private final  LiveWorkflowService liveWorkflowService;
    private final  LiveWorkflowStepService liveWorkflowStepService;
    private final  FsAccessFactoryService fsAccessFactoryService;
    private final  UserService userService;
    private final  UserShareService userShareService;
    private final  UserPropertieService userPropertieService;
    private final  TargetService targetService;
    private final  FieldService fieldService;
    private final  SignBookRepository signBookRepository;
    private final  UserListService userListService;
    private final  FormRepository formRepository;
    private final  ObjectMapper objectMapper;
    private final  RecipientService recipientService;

    public WorkflowService(List<Workflow> workflows, WorkflowRepository workflowRepository, WorkflowStepService workflowStepService, LiveWorkflowService liveWorkflowService, LiveWorkflowStepService liveWorkflowStepService, FsAccessFactoryService fsAccessFactoryService, UserService userService, UserShareService userShareService, UserPropertieService userPropertieService, TargetService targetService, FieldService fieldService, SignBookRepository signBookRepository, UserListService userListService, FormRepository formRepository, ObjectMapper objectMapper, RecipientService recipientService, TagService tagService, CertificatService certificatService) {
        this.workflows = workflows;
        this.workflowRepository = workflowRepository;
        this.workflowStepService = workflowStepService;
        this.liveWorkflowService = liveWorkflowService;
        this.liveWorkflowStepService = liveWorkflowStepService;
        this.fsAccessFactoryService = fsAccessFactoryService;
        this.userService = userService;
        this.userShareService = userShareService;
        this.userPropertieService = userPropertieService;
        this.targetService = targetService;
        this.fieldService = fieldService;
        this.signBookRepository = signBookRepository;
        this.userListService = userListService;
        this.formRepository = formRepository;
        this.objectMapper = objectMapper;
        this.recipientService = recipientService;
        this.tagService = tagService;
        this.certificatService = certificatService;
    }

    @PostConstruct
    public void initCreatorWorkflow() {
        User creator= userService.getByEppn("creator");
        if (creator == null) {
            creator = userService.createUser("creator", "Createur de la demande", "", "creator", UserType.system, false);
        }
        if (workflowRepository.countByName("Ma signature") == 0) {
            Workflow workflow = new Workflow();
            workflow.setName("Ma signature");
            workflow.setDescription("Signature du créateur de la demande");
            workflow.setCreateDate(new Date());
            workflow.setCreateBy(userService.getSystemUser());
            WorkflowStep workflowStep = null;
            try {
                workflowStep = workflowStepService.createWorkflowStep("Ma signature", false, null, false, Collections.singletonList(new RecipientWsDto(creator.getEmail())).toArray(RecipientWsDto[]::new));
            } catch (EsupSignatureRuntimeException e) {
                logger.warn(e.getMessage());
            }
            workflow.getWorkflowSteps().add(workflowStep);
            workflowRepository.save(workflow);
        }
    }

    @Transactional
    public boolean checkWorkflowManageRights(Long id, String userEppn) {
        Workflow workflow = getById(id);
        User user = userService.getByEppn(userEppn);
        return workflow.getManagers().contains(user.getEmail()) || user.getRoles().stream().anyMatch(role -> workflow.getDashboardRoles().contains(role));
    }

    @Transactional
    public void copyClassWorkflowsIntoDatabase() throws EsupSignatureRuntimeException {
        logger.info("Checking Workflow classes...");
        for (Workflow classWorkflow : getClassesWorkflows()) {
            logger.debug("workflow class found : " + classWorkflow.getName());
            if (!isWorkflowExist(classWorkflow.getName(), "system")) {
                logger.info("create " + classWorkflow.getName() + " on database : ");
                Workflow newWorkflow = createWorkflow(classWorkflow.getName(), classWorkflow.getDescription(), userService.getSystemUser(), classWorkflow.getManagerRole());
                newWorkflow.setFromCode(true);
            } else {
                logger.debug("update " + classWorkflow.getName() + " on database");
                Workflow toUpdateWorkflow = workflowRepository.findByName(classWorkflow.getName());
                toUpdateWorkflow.setToken(generateToken(classWorkflow.getName(), toUpdateWorkflow));
                toUpdateWorkflow.setDescription(classWorkflow.getDescription());
                toUpdateWorkflow.setFromCode(true);
                classWorkflow.setId(toUpdateWorkflow.getId());
            }
        }
        List<Workflow> toRemoveWorkflows = new ArrayList<>();
        for (Workflow workflow : workflowRepository.findByFromCodeIsTrue()) {
            workflowRepository.findStepsWithUsersForExport(Set.of(workflow.getId()));
            try {
                ClassWorkflow classWorkflow = (ClassWorkflow) getWorkflowByClassName(workflow.getName());
                if (classWorkflow != null) {
                    List<WorkflowStep> generatedWorkflowSteps = classWorkflow.getWorkflowSteps();
                    int i = 0;
                    for (WorkflowStep generatedWorkflowStep : generatedWorkflowSteps) {
                        if (workflow.getWorkflowSteps().size() > i) {
                            WorkflowStep toUdateWorkflowStep = workflow.getWorkflowSteps().get(i);
                            toUdateWorkflowStep.setDescription(generatedWorkflowStep.getDescription());
                            toUdateWorkflowStep.getUsers().clear();
                            toUdateWorkflowStep.getUsers().addAll(generatedWorkflowStep.getUsers());
                            toUdateWorkflowStep.setSignType(generatedWorkflowStep.getSignType());
                        } else {
                            WorkflowStep newWorkflowStep = workflowStepService.createWorkflowStep(generatedWorkflowStep.getName(), generatedWorkflowStep.getAllSignToComplete(), generatedWorkflowStep.getSignType(), generatedWorkflowStep.getChangeable());
                            for (User user : generatedWorkflowStep.getUsers()) {
                                userService.save(user);
                                newWorkflowStep.getUsers().add(user);
                            }
                            newWorkflowStep.setDescription(generatedWorkflowStep.getDescription());
                            workflow.getWorkflowSteps().add(newWorkflowStep);
                            workflowRepository.save(workflow);
                        }
                        i++;
                    }
                } else {
                    formRepository.findByWorkflowIdEquals(workflow.getId()).forEach(form -> {
                        form.setWorkflow(null);
                        form.setPublicUsage(false);
                        form.getRoles().clear();
                    });
                    toRemoveWorkflows.add(workflow);
                }
            } catch(EsupSignatureUserException e){
                logger.warn("already exist");
            }
        }
        workflowRepository.deleteAll(toRemoveWorkflows);
        logger.info("Checking Workflow classes done");
    }

    public boolean isWorkflowExist(String name, String userEppn) {
        return workflowRepository.countByNameAndCreateByEppn(name, userEppn) > 0;
    }

    public Workflow createWorkflow(User user) {
        Workflow workflow;
        workflow = new Workflow();
        workflow.setName("Circuit de " + user.getFirstname() + " " + user.getName());
        workflow.setDescription("Circuit de " + user.getFirstname() + " " + user.getName());
        workflow.setCreateDate(new Date());
        workflow.setCreateBy(user);
        workflowRepository.save(workflow);
        return workflow;
    }

    @Transactional
    public boolean removeWizardStep(Long workflowId, Long stepId, String userEppn) {
        Workflow workflow = getById(workflowId);
        if (workflow != null && workflow.getCreateBy() != null && workflow.getCreateBy().getEppn().equals(userEppn)) {
            WorkflowStep workflowStep = workflow.getWorkflowSteps().stream()
                    .filter(step -> step.getId().equals(stepId))
                    .findFirst()
                    .orElse(null);
            if (workflowStep != null) {
                workflow.getWorkflowSteps().remove(workflowStep);
                workflowStepService.delete(workflowStep);
            }
            return true;
        }
        return false;
    }

    @Transactional
    public Workflow addStepToWorkflow(Long id, WorkflowStepDto step, String userEppn) {
        User user = userService.getByEppn(userEppn);
        Workflow workflow;
        if (id != null && id != -1) {
            workflow = getById(id);
        } else {
            workflow = createWorkflow(user);
        }
        if(workflow.getCreateBy().getEppn().equals(user.getEppn())) {
            logger.info("add new workflow step to Workflow " + workflow.getId());
            WorkflowStep workflowStep = workflowStepService.createWorkflowStep("", step.getAllSignToComplete(), step.getSignType(), step.getChangeable(), step.getRecipients().toArray(RecipientWsDto[]::new));
            if(step.getMultiSign() != null) {
                workflowStep.setMultiSign(step.getMultiSign());
            }
            if(step.getSingleSignWithAnnotation() != null) {
                workflowStep.setSingleSignWithAnnotation(step.getSingleSignWithAnnotation());
            }
            workflowStep.setSealVisa(step.getSealVisa());
            workflowStep.setMinSignLevel(step.getMinSignLevel());
            workflowStep.setMaxSignLevel(step.getMaxSignLevel());
            workflowStep.setSignType(step.getSignType());
            workflow.getWorkflowSteps().add(workflowStep);
            userPropertieService.createUserPropertieFromMails(user, Collections.singletonList(step));
        }
        return workflow;
    }

    @Transactional
    public Workflow createManagedWorkflow(String title, String description, String authUserEppn, String managerRole) throws EsupSignatureRuntimeException {
        User user = userService.getByEppn(authUserEppn);
        boolean admin = user.getRoles().contains("ROLE_ADMIN");
        if(!admin && !userService.canManageRole(authUserEppn, managerRole)) {
            throw new AccessDeniedException("managerRole");
        }
        User creator;
        if (admin) {
            creator = userService.getSystemUser();
        } else {
            creator = user;
        }
        return createWorkflow(title, description, creator, managerRole);
    }

    public Workflow createWorkflow(String title, String description, User user, String manageRole) throws EsupSignatureRuntimeException {
        String name = user.getEppn() + description;
        if(StringUtils.hasText(title)) {
            if (userService.getSystemUser().equals(user)) {
                name = title;
            } else {
                name = user.getEppn() + title.substring(0, 1).toUpperCase() + title.toLowerCase().substring(1);
                name = name.replaceAll("[^a-zA-Z0-9]", "");
            }
        }
        if (!isWorkflowExist(name, user.getEppn())) {
            Workflow workflow = new Workflow();
            workflow.setName(name);
            workflow.setDescription(description);
            workflow.setToken(generateToken(title, workflow));
            workflow.setCreateBy(user);
            workflow.setCreateDate(new Date());
            workflow.getManagers().removeAll(Collections.singleton(""));
            if(manageRole != null) {
                workflow.setManagerRole(manageRole);
            }
            workflowRepository.save(workflow);
            return workflow;
        } else {
            throw new WorkflowPrefixAlreadyExistsException();
        }
    }

    @Transactional
    public Set<Workflow> getWorkflowsByUser(String userEppn, String authUserEppn) {
        User authUser = userService.getByEppn(authUserEppn);
        Set<Long> authorizedWorkflowIds = new HashSet<>(workflowRepository.findAuthorizedIdsByRoles(authUser.getRoles()));
        Set<Long> workflowIds = new HashSet<>();
        if (userEppn.equals(authUserEppn)) {
            workflowIds.addAll(workflowRepository.findUnmanagedIdsByCreator(userEppn));
            workflowIds.addAll(authorizedWorkflowIds);
        } else {
            for (UserShare userShare : userShareService.getByUserAndToUsersInAndShareTypesContains(userEppn, authUser, ShareType.create)) {
                Workflow sharedWorkflow = userShare.getWorkflow();
                if (sharedWorkflow != null && authorizedWorkflowIds.contains(sharedWorkflow.getId())) {
                    workflowIds.add(sharedWorkflow.getId());
                }
            }
        }
        workflowIds.addAll(workflowRepository.findIdsBySharedToUser(authUser));
        if (workflowIds.isEmpty()) {
            return new LinkedHashSet<>();
        }
        return workflowRepository.findByIdInWithTags(workflowIds).stream()
                .sorted(Comparator.comparing(Workflow::getCreateDate))
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    @Transactional
    public Boolean isWorkflowAuthorized(String userEppn, String authUserEppn, Long id) {
        Workflow workflow = getById(id);
        return getWorkflowsByUser(userEppn, authUserEppn).contains(workflow)
                && userShareService.checkWorkflowShare(userEppn, authUserEppn, ShareType.create, workflow);
    }

    public List<Workflow> getClassesWorkflows() {
        return this.workflows;
    }

    public Set<Workflow> getWorkflowsBySystemUser() {
        User systemUser = userService.getSystemUser();
        return getWorkflowsByUser(systemUser.getEppn(), systemUser.getEppn());

    }

    public List<Workflow> getSystemWorkflows() {
        List<Workflow> workflowTypes = new ArrayList<>(workflowRepository.findNotInForm());
        return workflowTypes;
    }

    public List<Workflow> getAuthorizedToShareWorkflows() {
        List<Workflow> workflows = workflowRepository.findDistinctByAuthorizedShareTypesIsNotNull();
        workflows = workflows.stream().filter(workflow -> !workflow.getAuthorizedShareTypes().isEmpty()).collect(Collectors.toList());
        return workflows;
    }

    @Transactional
    public List<Workflow> getAllWorkflows(List<Tag> selectedTags) {
        List<Workflow> worflows = workflowRepository.findAll();
        if(selectedTags != null && !selectedTags.isEmpty()) {
            List<Long> selectedTagIds = selectedTags.stream().map(Tag::getId).toList();
            return worflows.stream().filter(w -> TagService.matchesTags(w.getTags(), selectedTagIds)).toList();
        }
        return worflows;
    }

    @Transactional
    public String getAllWorkflowsJson() throws JsonProcessingException {
        List<WorkflowDto> views = workflowRepository.findAllJson();
        Set<Long> ids = views.stream().map(WorkflowDto::getId).collect(Collectors.toSet());
        if (!ids.isEmpty()) {
            workflowRepository.findStepsWithUsersForExport(ids);
            workflowRepository.findUsersForExport(ids);
        }
        return objectMapper.writeValueAsString(views);
    }

    public Workflow getWorkflowByName(String className) {
        return workflowRepository.findByName(className);
    }

    public Workflow getWorkflowByClassName(String className) {
        for (Workflow workflow : this.workflows) {
            if (className.equals(workflow.getName())) {
//                workflow.setFromCode(true);
                return workflow;
            }
        }
        return null;
    }

    @Transactional
    public Workflow getById(Long id) {
        return workflowRepository.findById(id).orElse(null);
    }

    @Transactional
    public Workflow getByIdOrToken(String idStr) {
        Long idLong = null;
        try {
            idLong = Long.valueOf(idStr);
        } catch (NumberFormatException ignored) {}
        return workflowRepository.findByIdOrToken(idLong, idStr);
    }

    @Transactional(readOnly = true)
    public Long getIdByIdOrToken(String idStr) {
        Long idLong = null;
        try {
            idLong = Long.valueOf(idStr);
        } catch (NumberFormatException ignored) {}
        return workflowRepository.findIdByIdOrToken(idLong, idStr);
    }

    @Transactional
    public void updateWorkflow(String userEppn, Long id, String name, List<String> recipientsCCEmails) {
        User user = userService.getByEppn(userEppn);
        Workflow workflow = getById(id);
        if(workflow.getCreateBy().equals(user)) {
            workflow.setName(name);
            workflow.setDescription(name);
            workflow.setToken(generateToken(name, workflow));
            addViewers(id, recipientsCCEmails);
            userService.toggleFavorite(userEppn, id, UiParams.favoriteWorkflows);
        } else {
            throw new EsupSignatureRuntimeException("You are not authorized to update this workflow");
        }
    }


    @Transactional
    public void computeWorkflow(List<WorkflowStepDto> steps, SignBook signBook) throws EsupSignatureException {
        for (WorkflowStepDto step : steps) {
            LiveWorkflowStep newWorkflowStep = liveWorkflowStepService.createLiveWorkflowStep(signBook, null, step);
            signBook.getLiveWorkflow().getLiveWorkflowSteps().add(newWorkflowStep);
        }
        signBook.getLiveWorkflow().setCurrentStep(signBook.getLiveWorkflow().getLiveWorkflowSteps().get(0));
    }

    @Transactional
    public ComputedWorkflowDto computeWorkflow(Workflow workflow, List<WorkflowStepDto> steps, String userEppn, boolean computeForDisplay) throws EsupSignatureRuntimeException {
        try {
            Workflow model = workflow;
            if (workflow.getId() != null) {
                model = getById(workflow.getId());
            }
            List<WorkflowStep> sources = model.getWorkflowSteps();
            if (Boolean.TRUE.equals(model.getFromCode())) {
                sources = ((ClassWorkflow) getWorkflowByClassName(model.getName())).generateWorkflowSteps(userEppn, steps);
            }
            ComputedWorkflowDto result = snapshotWorkflow(model.getId(), sources);
            int number = 1;
            for (ComputedWorkflowDto.StepDto calculated : result.getWorkflowSteps()) {
                replaceStepSystemUsers(userEppn, calculated);
                if (!computeForDisplay) {
                    int stepNumber = number;
                    Optional<WorkflowStepDto> submitted = steps.stream().filter(step -> step.getStepNumber() == stepNumber).findFirst();
                    if (submitted.isPresent()) {
                        WorkflowStepDto choice = submitted.get();
                        if (Boolean.TRUE.equals(calculated.getChangeable()) && !choice.getRecipients().isEmpty()) {
                            calculated.setUsers(getFavoriteRecipientEmail(number, choice.getRecipients()).stream().map(WorkflowStepUserDto::from).toList());
                        }
                        if (choice.getAllSignToComplete() != null) calculated.setAllSignToComplete(choice.getAllSignToComplete());
                        if (choice.getSignType() != null) calculated.setSignType(choice.getSignType());
                        if (choice.getChangeable() != null) calculated.setChangeable(choice.getChangeable());
                        if (choice.getRepeatable() != null) calculated.setRepeatable(choice.getRepeatable());
                        if (choice.getMultiSign() != null) calculated.setMultiSign(choice.getMultiSign());
                        if (choice.getSingleSignWithAnnotation() != null) calculated.setSingleSignWithAnnotation(choice.getSingleSignWithAnnotation());
                        if (choice.getAttachmentAlert() != null) calculated.setAttachmentAlert(choice.getAttachmentAlert());
                        if (choice.getAttachmentRequire() != null) calculated.setAttachmentRequire(choice.getAttachmentRequire());
                    }
                }
                number++;
            }
            return result;
        } catch (Exception exception) {
            logger.warn(exception.getMessage(), exception);
            throw new EsupSignatureRuntimeException("compute workflow error", exception);
        }
    }

    @Transactional
    public ComputedWorkflowDto.StepDto createComputedStep(WorkflowStepDto submitted) {
        WorkflowStep source = workflowStepService.createWorkflowStep(submitted);
        return snapshotWorkflow(null, List.of(source)).getWorkflowSteps().get(0);
    }

    @Transactional(readOnly = true)
    public Map<WorkflowStep, List<WorkflowStepUserDto>> getStepUsers(Collection<WorkflowStep> steps) {
        Map<Long, List<WorkflowStepUserDto>> persisted = workflowStepService.getUserViews(
                steps.stream().map(WorkflowStep::getId).filter(Objects::nonNull).toList());
        List<User> prototypeUsers = steps.stream().filter(step -> step.getId() == null)
                .flatMap(step -> step.getUsers().stream()).toList();
        Map<Long, WorkflowStepUserDto> prototypeViews = userService.getWorkflowUserViews(
                prototypeUsers.stream().map(User::getId).filter(Objects::nonNull).toList());
        Map<WorkflowStep, List<WorkflowStepUserDto>> result = new LinkedHashMap<>();
        for (WorkflowStep step : steps) {
            if (step.getId() == null) {
                List<WorkflowStepUserDto> views = new ArrayList<>();
                for (User user : step.getUsers()) {
                    if (user.getId() == null) {
                        views.add(WorkflowStepUserDto.from(user));
                    } else if (prototypeViews.containsKey(user.getId())) {
                        views.add(prototypeViews.get(user.getId()));
                    }
                }
                result.put(step, views);
            } else {
                result.put(step, persisted.getOrDefault(step.getId(), List.of()));
            }
        }
        return result;
    }

    private ComputedWorkflowDto snapshotWorkflow(Long workflowId, List<WorkflowStep> sources) {
        Map<WorkflowStep, List<WorkflowStepUserDto>> users = getStepUsers(sources);
        List<ComputedWorkflowDto.StepDto> calculated = new ArrayList<>();
        for (WorkflowStep source : sources) {
            ComputedWorkflowDto.StepDto step = new ComputedWorkflowDto.StepDto();
            step.setId(source.getId());
            step.setStepNumber(calculated.size() + 1);
            step.setSealCertificatName(source.getSealCertificatName());
            step.setDescription(source.getDescription());
            step.setMaxRecipients(source.getMaxRecipients());
            step.setSignType(source.getSignType());
            step.setChangeable(source.getChangeable());
            step.setRepeatable(source.getRepeatable());
            step.setRepeatableSignType(source.getRepeatableSignType());
            step.setMultiSign(source.getMultiSign());
            step.setSingleSignWithAnnotation(source.getSingleSignWithAnnotation());
            step.setAutoSign(source.getAutoSign());
            step.setSealVisa(source.getSealVisa());
            step.setAllSignToComplete(source.getAllSignToComplete());
            step.setAttachmentAlert(source.getAttachmentAlert());
            step.setAttachmentRequire(source.getAttachmentRequire());
            step.setMinSignLevel(source.getMinSignLevel());
            step.setMaxSignLevel(source.getMaxSignLevel());
            if (source.getCertificat() != null) step.setCertificatId(source.getCertificat().getId());
            step.setUsers(WorkflowStepUserDto.forStep(source, users));
            calculated.add(step);
        }
        ComputedWorkflowDto result = new ComputedWorkflowDto();
        result.setId(workflowId);
        result.setWorkflowSteps(calculated);
        return result;
    }

    public List<User> getFavoriteRecipientEmail(int stepNumber, List<RecipientWsDto> recipients) {
        List<User> users = new ArrayList<>();
        if (recipients != null && !recipients.isEmpty()) {
            recipients = recipients.stream().filter(r -> r.getStep().equals(stepNumber)).collect(Collectors.toList());
            for (RecipientWsDto recipient : recipients) {
                String userEmail = recipient.getEmail();
                for(String realUserEmail : recipientService.getAllRecipientsEmails(Collections.singletonList(new RecipientWsDto(userEmail)))) {
                    User user = userService.getUserByEmail(realUserEmail);
                    if(user.getUserType().equals(UserType.external)) {
                        if (StringUtils.hasText(recipient.getPhone())) {
                            userService.updatePhone(user.getEppn(), recipient.getPhone());
                        }
                        if (StringUtils.hasText(recipient.getName())) {
                            user.setName(recipient.getName());
                        }
                        if (StringUtils.hasText(recipient.getFirstName())) {
                            user.setFirstname(recipient.getFirstName());
                        }
                        userService.validateUserForPersistence(user, "getFavoriteRecipientEmail");
                    }
                    users.add(user);
                }
            }
        }
        return users;
    }

    private void replaceStepSystemUsers(String userEppn, ComputedWorkflowDto.StepDto step) {
        Map<Long, WorkflowStepUserDto> result = new LinkedHashMap<>();
        WorkflowStepUserDto creator = null;
        for (WorkflowStepUserDto user : step.getUsers()) {
            result.put(user.getId(), user);
        }
        for (WorkflowStepUserDto user : step.getUsers()) {
            if ("creator".equals(user.getEppn())) {
                result.remove(user.getId());
                if (creator == null) creator = userService.getWorkflowUserView(userService.getByEppn(userEppn));
                result.put(creator.getId(), creator);
            }
            if ("generic".equals(user.getEppn())) result.remove(user.getId());
            if (UserType.group.equals(user.getUserType())) {
                result.remove(user.getId());
                List<User> members = new ArrayList<>();
                for (String email : userListService.getUsersEmailFromList(user.getEmail())) {
                    members.add(userService.getUserByEmail(email));
                }
                Map<Long, WorkflowStepUserDto> memberViews = userService.getWorkflowUserViews(members.stream().map(User::getId).toList());
                for (User member : members) {
                    result.put(member.getId(), memberViews.get(member.getId()));
                }
            }
            if (user.getCurrentReplaceByUser() != null) {
                result.remove(user.getId());
                WorkflowStepUserDto replacement = user.getCurrentReplaceByUser();
                result.put(replacement.getId(), replacement);
            }
        }
        step.setUsers(new ArrayList<>(result.values()));
    }

    @Transactional
    public void delete(Long workflowId) throws EsupSignatureRuntimeException {
        Workflow workflow = getById(workflowId);
        List<SignBook> signBooks = signBookRepository.findByLiveWorkflowWorkflow(workflow);
        List<Form> forms = formRepository.findByWorkflowIdEquals(workflow.getId());
        if(forms.isEmpty()) {
            if (signBooks.stream().allMatch(signBook -> signBook.getStatus().equals(SignRequestStatus.uploading) || signBook.getStatus().equals(SignRequestStatus.draft) || signBook.getDeleted())) {
                List<LiveWorkflow> liveWorkflows = liveWorkflowService.getByWorkflow(workflow);
                for (LiveWorkflow liveWorkflow : liveWorkflows) {
                    liveWorkflow.setWorkflow(null);
                    liveWorkflow.getLiveWorkflowSteps().forEach(lws -> lws.setWorkflowStep(null));
                }
                for (WorkflowStep workflowStep : workflow.getWorkflowSteps()) {
                    List<Field> fields = fieldService.getFieldsByWorkflowStep(workflowStep);
                    for (Field field : fields) {
                        field.getWorkflowSteps().remove(workflowStep);
                    }
                }
                for(UserShare userShare : userShareService.getByWorkflowId(workflow.getId())) {
                    userShareService.delete(userShare);
                }
                workflowRepository.delete(workflow);
            } else {
                throw new EsupSignatureRuntimeException("Le circuit ne peut pas être supprimé car il est associé à des demandes");
            }
        } else {
            throw new EsupSignatureRuntimeException("Le circuit ne peut pas être supprimé car il associé au formulaire " + forms.get(0).getTitle());
        }
    }

    @Transactional
    public List<Workflow> getWorkflowsByDisplayWorkflowTypeAndSelectedTags(DisplayWorkflowType displayWorkflowType, List<Tag> selectedTags) {
        if (displayWorkflowType == null) {
            displayWorkflowType = DisplayWorkflowType.system;
        }
        List<Workflow> workflows = new ArrayList<>();
        if(DisplayWorkflowType.system.equals(displayWorkflowType)) {
            workflows.addAll(getWorkflowsBySystemUser().stream().filter(workflow -> workflow.getFromCode() == null || !workflow.getFromCode()).toList());
        } else if(DisplayWorkflowType.classes.equals(displayWorkflowType)) {
            workflows.addAll(getClassesWorkflows());
        } else if(DisplayWorkflowType.all.equals(displayWorkflowType)) {
            workflows.addAll(getAllWorkflows(null));
        } else if(DisplayWorkflowType.users.equals(displayWorkflowType)) {
            workflows.addAll(getAllWorkflows(null));
            workflows.removeAll(getClassesWorkflows());
            workflows.removeAll(getWorkflowsBySystemUser());
        }
        if(selectedTags == null || selectedTags.isEmpty()) {
            return workflows.stream()
                    .sorted(Comparator.comparing(
                            w -> Optional.ofNullable(w.getDescription()).orElse("").toLowerCase(),
                            Comparator.naturalOrder()))
                    .collect(Collectors.toList());
        } else {
            List<Long> selectedTagIds = selectedTags.stream().map(Tag::getId).toList();
            return workflows.stream().filter(w -> TagService.matchesTags(w.getTags(), selectedTagIds))
                    .sorted(Comparator.comparing(
                            w -> Optional.ofNullable(w.getDescription()).orElse("").toLowerCase(),
                            Comparator.naturalOrder()))
                    .collect(Collectors.toList());
        }
    }

    @Transactional
    public Workflow update(Workflow workflow, User user, String[] types, Set<String> managers, String authUserEppn) {
        return update(workflow, user, types, managers, authUserEppn, null, false, null, false);
    }

    @Transactional
    public Workflow update(Workflow workflow, User user, String[] types, Set<String> managers, String authUserEppn, Set<String> missingRoles, boolean removeMissingRoles, Set<String> missingDashboardRoles, boolean removeMissingDashboardRoles) {
        Workflow workflowToUpdate = getById(workflow.getId());
        if(managers != null && !managers.isEmpty()) {
            workflowToUpdate.getManagers().clear();
            for(String manager : managers) {
                User managerUser = userService.getUserByEmail(manager);
                if(!workflowToUpdate.getManagers().contains(managerUser.getEmail())) {
                    workflowToUpdate.getManagers().add(managerUser.getEmail());
                }
            }
        } else {
            workflowToUpdate.getManagers().clear();
        }
        workflowToUpdate.getAuthorizedShareTypes().clear();
        List<ShareType> shareTypes = new ArrayList<>();
        if(types != null) {
            for (String type : types) {
                ShareType shareType = ShareType.valueOf(type);
                workflowToUpdate.getAuthorizedShareTypes().add(shareType);
                shareTypes.add(shareType);
            }
        }
        List<UserShare> userShares = userShareService.getByWorkflowId(workflowToUpdate.getId());
        for(UserShare userShare : userShares) {
            userShare.getShareTypes().removeIf(shareType -> !shareTypes.contains(shareType));
        }
        workflowToUpdate.getTargets().addAll(workflow.getTargets());
        if (StringUtils.hasText(workflow.getToken())) {
          workflowToUpdate.setToken(generateToken(workflow.getToken(), workflow));
        }
        workflowToUpdate.setDocumentsSourceUri(workflow.getDocumentsSourceUri());
        workflowToUpdate.setUnzip(workflow.getUnzip());
        workflowToUpdate.setDescription(workflow.getDescription());
        workflowToUpdate.setNamingTemplate(workflow.getNamingTemplate());
        workflowToUpdate.setTargetNamingTemplate(workflow.getTargetNamingTemplate());
        workflowToUpdate.setSealAtEnd(workflow.getSealAtEnd());
        workflowToUpdate.setOwnerSystem(workflow.getOwnerSystem());
        workflowToUpdate.setDisableDeleteByCreator(workflow.getDisableDeleteByCreator());
        workflowToUpdate.setAllowDeleteByInitiator(workflow.getAllowDeleteByInitiator());
        workflowToUpdate.setDisableUpdateByCreator(workflow.getDisableUpdateByCreator());
        workflowToUpdate.setAuthorizeReplayByCreator(workflow.getAuthorizeReplayByCreator());
        workflowToUpdate.setForbidDownloadsBeforeEnd(workflow.getForbidDownloadsBeforeEnd());
        workflowToUpdate.setNbDaysBeforeExpire(workflow.getNbDaysBeforeExpire());
        workflowToUpdate.setNbDaysBeforeAutoReplay(workflow.getNbDaysBeforeAutoReplay());
        workflowToUpdate.setScanPdfMetadatas(workflow.getScanPdfMetadatas());
        workflowToUpdate.setSendAlertToAllRecipients(workflow.getSendAlertToAllRecipients());
        workflowToUpdate.setExternalCanReaderAnnotations(workflow.getExternalCanReaderAnnotations());
        if(!BooleanUtils.isTrue(workflow.getExternalCanReaderAnnotations())) {
            workflowToUpdate.setExternalCanEdit(false);
        } else {
            workflowToUpdate.setExternalCanEdit(workflow.getExternalCanEdit());
        }
        workflowToUpdate.setExternalCanReaderAttachments(workflow.getExternalCanReaderAttachments());
        if(!BooleanUtils.isTrue(workflow.getExternalCanReaderAttachments())) {
            workflowToUpdate.setExternalCanEditAttachments(false);
        } else {
            workflowToUpdate.setExternalCanEditAttachments(workflow.getExternalCanEditAttachments());
        }
        workflowToUpdate.setDisableSidebarForExternal(workflow.getDisableSidebarForExternal());
        workflowToUpdate.setAuthorizeClone(workflow.getAuthorizeClone());
        workflowToUpdate.setIsFeatured(workflow.getIsFeatured());
        Set<String> finalRoles = mergeSubmittedRoles(workflow.getRoles(), missingRoles, removeMissingRoles);
        Set<String> finalDashboardRoles = mergeSubmittedRoles(workflow.getDashboardRoles(), missingDashboardRoles, removeMissingDashboardRoles);
        User manager = userService.getByEppn(authUserEppn);
        if(!manager.getRoles().contains("ROLE_ADMIN") && workflowToUpdate.getManagerRole() != null && manager.getManagersRoles().contains(workflowToUpdate.getManagerRole())) {
            workflowToUpdate.setPublicUsage(false);
            workflowToUpdate.getRoles().clear();
            workflowToUpdate.getRoles().addAll(finalRoles.stream().filter(workflowToUpdate.getManagerRole()::equals).collect(Collectors.toSet()));
        } else {
            workflowToUpdate.setPublicUsage(workflow.getPublicUsage());
            workflowToUpdate.getRoles().clear();
            workflowToUpdate.getRoles().addAll(finalRoles);
        }
        workflowToUpdate.getDashboardRoles().clear();
        workflowToUpdate.getDashboardRoles().addAll(finalDashboardRoles);
        workflowToUpdate.setUpdateBy(user.getEppn());
        workflowToUpdate.setUpdateDate(new Date());
        workflowToUpdate.setMessage(workflow.getMessage());
        workflowToUpdate.setDefaultCommentMessage(workflow.getDefaultCommentMessage());
        workflowToUpdate.setMailFrom(workflow.getMailFrom());
        workflowToUpdate.setDisableEmailAlerts(workflow.getDisableEmailAlerts());
        workflowToUpdate.setSignRequestParamsDetectionPattern(workflow.getSignRequestParamsDetectionPattern());
        workflowToUpdate.setStartArchiveDate(workflow.getStartArchiveDate());
        workflowToUpdate.setArchiveTarget(workflow.getArchiveTarget());
        workflowToUpdate.getExternalAuths().clear();
        workflowToUpdate.setExternalAuths(workflow.getExternalAuths());
        tagService.validateWorkflowTags(workflow.getTags(), workflowToUpdate.getTags());
        workflowToUpdate.getTags().clear();
        for(Tag tag : workflow.getTags()) {
            Tag checkTag;
            try {
                checkTag = tagService.getById(tag.getId());
            } catch (Exception e) {
                checkTag = tagService.createTag(tag.getName(), tag.getColor());
            }
            workflowToUpdate.getTags().add(checkTag);
        }
        workflowRepository.save(workflowToUpdate);
        return workflowToUpdate;
    }

    private Set<String> mergeSubmittedRoles(Set<String> submittedRoles, Set<String> missingRoles, boolean removeMissingRoles) {
        Set<String> finalRoles = new HashSet<>();
        if(submittedRoles != null) {
            finalRoles.addAll(submittedRoles.stream().filter(StringUtils::hasText).collect(Collectors.toSet()));
        }
        if(!removeMissingRoles && missingRoles != null) {
            finalRoles.addAll(missingRoles.stream().filter(StringUtils::hasText).collect(Collectors.toSet()));
        }
        return finalRoles;
    }

    private String generateToken(String token, Workflow workflow) {
        token = token.replaceAll("[\\\\/:*?\"<>|]", "_").replace(" ", "_");
        String baseToken = token.replaceAll("_\\d+$", "");

        List<Workflow> workflows = workflowRepository.findByTokenStartingWith(baseToken);
        workflows.removeIf(w -> w.getId().equals(workflow.getId()));
        Set<String> usedTokens = workflows.stream().map(Workflow::getToken).collect(Collectors.toSet());
        if (!usedTokens.contains(token)) {
            return token;
        }
        int suffix = 1;
        while (usedTokens.contains(baseToken + "_" + suffix)) {
            suffix++;
        }
        return baseToken + "_" + suffix;
    }

    @Transactional
    public boolean addTarget(Long id, String documentsTargetUri, Boolean sendDocument, Boolean sendRepport, Boolean sendAttachment, Boolean sendZip, Boolean cascade) throws EsupSignatureFsException {
        Workflow workflow = getById(id);
        Target target;
        if(documentsTargetUri.equals("mailto:")) {
            target = targetService.createTarget("mailto:", sendDocument, sendRepport, sendAttachment, sendZip);
            workflow.getTargets().add(target);
        } else {
            DocumentIOType targetType = fsAccessFactoryService.getPathIOType(documentsTargetUri);
            if (!targetType.equals("mail") || workflow.getTargets().stream().map(Target::getTargetUri).noneMatch(tt -> tt.contains("mailto"))) {
                target = targetService.createTarget(documentsTargetUri, sendDocument, sendRepport, sendAttachment, sendZip);
                workflow.getTargets().add(target);
            } else {
                return false;
            }
        }
        if(cascade) {
            List<SignBook> signBooks = signBookRepository.findByLiveWorkflowWorkflow(workflow);
            for (SignBook signBook : signBooks) {
                if (signBook.getArchiveStatus().equals(ArchiveStatus.none)) {
                    signBook.getLiveWorkflow().getTargets().add(targetService.createTarget(documentsTargetUri, sendDocument, sendRepport, sendAttachment, sendZip));
                }
            }
        }
        return true;

    }

    @Transactional
    public void deleteTarget(Long id, Long targetId, Boolean cascade) {
        Workflow workflow = getById(id);
        Target target = targetService.getWorkflowTarget(id, targetId);
        workflow.getTargets().remove(target);
        targetService.delete(target);
        if(cascade) {
            List<SignBook> signBooks = signBookRepository.findByLiveWorkflowWorkflow(workflow);
            for (SignBook signBook : signBooks) {
                if (signBook.getArchiveStatus().equals(ArchiveStatus.none)) {
                    LiveWorkflow liveWorkflow = signBook.getLiveWorkflow();
                    if (liveWorkflow.getTargets() != null && !liveWorkflow.getTargets().isEmpty()) {
                        List<Target> targets = liveWorkflow.getTargets().stream().filter(t -> t.getTargetUri().equalsIgnoreCase(target.getTargetUri())).toList();
                        for(Target target1 : targets) {
                            liveWorkflow.getTargets().remove(target1);
                            targetService.delete(target1);
                        }
                    }
                }
            }
        }
    }

    public List<Workflow> getManagerWorkflows(String userEppn) {
        User manager = userService.getByEppn(userEppn);
        Set<Workflow> workflowsManaged = new HashSet<>();
        for (String role : manager.getManagersRoles()) {
            workflowsManaged.addAll(workflowRepository.findByManagerRole(role));
        }
        return new ArrayList<>(workflowsManaged);
    }

    @Transactional
    public List<Workflow> getWorkflowByManagersContains(String eppn) {
        User user = userService.getByEppn(eppn);
        return workflowRepository.findWorkflowByManagersIn(user.getEmail(), user.getRoles());
    }

    @Transactional(readOnly = true)
    public List<Workflow> getWorkflowsForManagement(String eppn, Set<Long> formWorkflowIds) {
        User user = userService.getByEppn(eppn);
        Set<Long> managedIds = new HashSet<>(workflowRepository.findIdsByManagersIn(user.getEmail(), user.getRoles()));
        if (managedIds.isEmpty()) {
            return List.of();
        }
        List<Workflow> managedWorkflows = workflowRepository.findByIdInWithTags(managedIds);
        Set<Long> managedFormIds = new HashSet<>(formWorkflowIds);
        managedFormIds.retainAll(managedIds);
        if (!managedFormIds.isEmpty()) {
            workflowRepository.findByIdInWithStepsAndUsers(managedFormIds);
            workflowRepository.findByIdInWithTargets(managedFormIds);
        }
        return managedWorkflows;
    }

    @Transactional
    public InputStream getJsonWorkflowSetup(Long id) throws IOException {
        Workflow workflow = getById(id);
        workflowRepository.findStepsWithUsersForExport(Set.of(id));
        workflowRepository.findUsersForExport(Set.of(id));
        ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
        objectMapper.writer().writeValue(outputStream, workflow);
        return new ByteArrayInputStream(outputStream.toByteArray());
    }

    @Transactional
    public void setWorkflowSetupFromJson(Long id, InputStream inputStream, String authUserEppn) throws IOException, EsupSignatureRuntimeException {
        Workflow workflow = getById(id);
        String savedName = workflow.getName();
        String savedDescription = workflow.getDescription();
        Workflow workflowSetup = objectMapper.readValue(inputStream.readAllBytes(), Workflow.class);
        workflowSetup.setId(id);
        workflow.getWorkflowSteps().clear();
        for (WorkflowStep workflowStepSetup : workflowSetup.getWorkflowSteps()) {
            RecipientWsDto[] recipients = workflowStepSetup.getUsers().stream()
                    .map(user -> new RecipientWsDto(user.getEmail())).toArray(RecipientWsDto[]::new);
            WorkflowStep newWorkflowStep = workflowStepService.createWorkflowStep(workflowStepSetup.getName(), workflowStepSetup.getAllSignToComplete(), workflowStepSetup.getSignType(), workflowStepSetup.getChangeable(), recipients);
            newWorkflowStep.setDescription(workflowStepSetup.getDescription());
            newWorkflowStep.setMaxRecipients(workflowStepSetup.getMaxRecipients());
            newWorkflowStep.setRepeatable(workflowStepSetup.getRepeatable());
            newWorkflowStep.setRepeatableSignType(workflowStepSetup.getRepeatableSignType());
            newWorkflowStep.setAttachmentAlert(workflowStepSetup.getAttachmentAlert());
            newWorkflowStep.setAttachmentRequire(workflowStepSetup.getAttachmentRequire());
            newWorkflowStep.setMultiSign(workflowStepSetup.getMultiSign());
            newWorkflowStep.setSingleSignWithAnnotation(workflowStepSetup.getSingleSignWithAnnotation());
            newWorkflowStep.setAutoSign(workflowStepSetup.getAutoSign());
            newWorkflowStep.setSealVisa(workflowStepSetup.getSealVisa());
            newWorkflowStep.setMaxSignLevel(workflowStepSetup.getMaxSignLevel());
            newWorkflowStep.setMinSignLevel(workflowStepSetup.getMinSignLevel());
            if (newWorkflowStep.getAutoSign()) {
                newWorkflowStep.getUsers().clear();
                String certificatSelection = null;
                if (workflowStepSetup.getCertificat() != null) {
                    certificatSelection = "cert:" + workflowStepSetup.getCertificat().getId();
                } else if (StringUtils.hasText(workflowStepSetup.getSealCertificatName())) {
                    certificatSelection = "seal:" + workflowStepSetup.getSealCertificatName();
                }
                certificatService.applyWorkflowStepCertificateSelection(newWorkflowStep, certificatSelection);
            }
            SignRequestParams forcedParams = workflowStepSetup.getForceSignRequestParams();
            if (forcedParams != null) {
                forcedParams.setId(null);
                forcedParams.setRecipient(null);
                forcedParams.setSignRequest(null);
                entityManager.persist(forcedParams);
                newWorkflowStep.setForceSignRequestParams(forcedParams);
            }
            for (SignRequestParams params : workflowStepSetup.getSignRequestParams()) {
                params.setId(null);
                params.setRecipient(null);
                params.setSignRequest(null);
                entityManager.persist(params);
                newWorkflowStep.getSignRequestParams().add(params);
            }
            workflow.getWorkflowSteps().add(newWorkflowStep);
        }
        workflow.getTargets().clear();
        List<Target> importedTargets = new ArrayList<>(workflowSetup.getTargets());
        workflowSetup.getTargets().clear();
        workflowSetup.setToken(null);
        if (workflowSetup.getExternalAuths() == null) {
            workflowSetup.setExternalAuths(new HashSet<>());
        }
        if (workflow.getExternalAuths() == null) {
            workflow.setExternalAuths(new HashSet<>());
        }
        User updateUser = userService.getByEppn(authUserEppn);
        if (updateUser == null) {
          updateUser = workflow.getCreateBy();
        }
        if (updateUser == null) {
          updateUser = userService.getSystemUser();
        }
        String[] shareTypes = workflowSetup.getAuthorizedShareTypes().stream().map(Enum::name).toArray(String[]::new);
        update(workflowSetup, updateUser, shareTypes, workflowSetup.getManagers(), authUserEppn);
        addViewers(id, workflowSetup.getViewers().stream().map(User::getEmail).toList());
        addShareToUsers(id, workflowSetup.getSharedToUsers().stream().map(User::getEmail).toList());
        for (Target target : importedTargets) {
            Target newTarget = targetService.createTarget(target.getTargetUri(), target.getSendDocument(), target.getSendReport(), target.getSendAttachment(), target.getSendZip());
            workflow.getTargets().add(newTarget);
        }
        workflow.setName(savedName);
        workflow.setDescription(savedDescription);
    }

    @Transactional
    public void savePersonalWorkflow(Long id, PersonalWorkflowUpdateDto personalWorkflowUpdateDto) {
        Workflow workflow = getById(id);
        Map<Long, Integer> stepPositions = new HashMap<>();
        for (int index = 0; index < workflow.getWorkflowSteps().size(); index++) {
            stepPositions.put(workflow.getWorkflowSteps().get(index).getId(), index);
        }
        Set<Long> updatedStepIds = new HashSet<>();
        for (PersonalWorkflowUpdateDto.StepUpdateDto stepUpdateDto : personalWorkflowUpdateDto.getSteps()) {
            if (stepUpdateDto == null || !stepPositions.containsKey(stepUpdateDto.getId())
                    || !updatedStepIds.add(stepUpdateDto.getId()) || stepUpdateDto.getSignType() == null
                    || stepUpdateDto.getDescription() == null || stepUpdateDto.getAppearance() == null) {
                throw new EsupSignatureRuntimeException("workflow.save.error");
            }
        }
        if (personalWorkflowUpdateDto.getSelectedStepId() != null
                && !stepPositions.containsKey(personalWorkflowUpdateDto.getSelectedStepId())) {
            throw new EsupSignatureRuntimeException("workflow.save.error");
        }
        if (personalWorkflowUpdateDto.isGeneralChanged()) {
            if (!StringUtils.hasText(personalWorkflowUpdateDto.getName())) {
                throw new EsupSignatureRuntimeException("workflow.save.error");
            }
            rename(id, personalWorkflowUpdateDto.getName());
            addViewers(id, personalWorkflowUpdateDto.getViewers());
            addShareToUsers(id, personalWorkflowUpdateDto.getSharedToUsers());
            updateSendAlertToAllRecipients(id, personalWorkflowUpdateDto.getSendAlertToAllRecipients());
        }
        for (PersonalWorkflowUpdateDto.StepUpdateDto stepUpdateDto : personalWorkflowUpdateDto.getSteps()) {
            workflowStepService.updateStep(id, stepPositions.get(stepUpdateDto.getId()), stepUpdateDto.getSignType(),
                    stepUpdateDto.getDescription(), stepUpdateDto.getChangeable(), stepUpdateDto.getRepeatable(),
                    stepUpdateDto.getMultiSign(), stepUpdateDto.getSingleSignWithAnnotation(), stepUpdateDto.getAllSignToComplete(),
                    stepUpdateDto.getMaxRecipients(), stepUpdateDto.getAttachmentAlert(), stepUpdateDto.getAttachmentRequire(),
                    false, null, stepUpdateDto.getMinSignLevel(), stepUpdateDto.getMaxSignLevel(), stepUpdateDto.getSealVisa(),
                    stepUpdateDto.isForceSignatureParamsEnabled(), stepUpdateDto.getAppearance());
        }
    }

    @Transactional
    public void rename(Long id, String name) {
        Workflow workflow = getById(id);
        workflow.setDescription(name);
    }

    @Transactional
    public void addViewers(Long id, List<String> recipientsCCEmails) {
        Workflow workflow = getById(id);
        if(recipientsCCEmails != null && !recipientsCCEmails.isEmpty()) {
            workflow.getViewers().clear();
            for (String recipientsEmail : recipientsCCEmails) {
                User user = userService.getUserByEmail(recipientsEmail);
                workflow.getViewers().add(user);
            }
        } else {
            workflow.getViewers().clear();
        }
    }

    @Transactional
    public void addShareToUsers(Long id, List<String> sharedToUsers) {
        Workflow workflow = getById(id);
        if(sharedToUsers != null && !sharedToUsers.isEmpty()) {
            workflow.getSharedToUsers().clear();
            for (String sharedToUser : sharedToUsers) {
                User user = userService.getUserByEmail(sharedToUser);
                workflow.getSharedToUsers().add(user);
            }
        } else {
            workflow.getSharedToUsers().clear();
        }
    }

    @Transactional
    public void anonymize(String userEppn, User anonymous) {
        User user = userService.getByEppn(userEppn);
        List<Workflow> workflows = workflowRepository.findForAnonymization(user);
        for(Workflow workflow : workflows) {
            if(user.equals(workflow.getCreateBy())) {
                workflow.setCreateBy(anonymous);
            }
            workflow.getViewers().removeIf(user1 -> user1.equals(user));
        }
    }

    @Transactional
    public String getByIdJson(String idStr) throws JsonProcessingException {
        Long idLong = null;
        try {
            idLong = Long.valueOf(idStr);
        } catch (NumberFormatException ignored) {}
        WorkflowDto view = workflowRepository.getByIdJson(idLong, idStr);
        if (view != null) {
            workflowRepository.findStepsWithUsersForExport(Set.of(view.getId()));
            workflowRepository.findUsersForExport(Set.of(view.getId()));
        }
        return objectMapper.writeValueAsString(view);
    }

    @Transactional
    public String getSignRequestById(String idStr) throws JsonProcessingException {
        Long idLong = null;
        try {
            idLong = Long.valueOf(idStr);
        } catch (NumberFormatException ignored) {}
        List<SignBook> signBooks = signBookRepository.findByWorkflowIdOrToken(idLong, idStr);
        Set<Long> ids = signBooks.stream().map(book -> book.getLiveWorkflow().getWorkflow().getId()).collect(Collectors.toSet());
        if (!ids.isEmpty()) {
            workflowRepository.findStepsWithUsersForExport(ids);
            workflowRepository.findLiveSourceStepsWithUsersForExport(ids);
            workflowRepository.findUsersForExport(ids);
        }
        userService.prepareSignBookUsersForExport(signBooks.stream().map(SignBook::getId).toList());
        return objectMapper.writeValueAsString(signBooks.stream().map(SignBook::getSignRequests).collect(Collectors.toList()));
    }

    @Transactional
    public String getHelpMessage(String userEppn, Workflow workflow) {
        User user = userService.getByEppn(userEppn);
        String messsage = null;
        boolean sendMessage = true;
        if(user.getFormMessages() != null) {
            String[] formMessages = user.getFormMessages().split(" ");
            if(Arrays.asList(formMessages).contains(workflow.getId().toString())) {
                sendMessage = false;
            }
        }
        if(sendMessage && StringUtils.hasText(workflow.getMessage())) {
            messsage = workflow.getMessage();
        }
        return messsage;
    }

    @Async
    @EventListener(ContextRefreshedEvent.class)
    @Transactional
    public void onApplicationEvent(ContextRefreshedEvent event) {
        copyClassWorkflowsIntoDatabase();
    }

    @Transactional
    public void importWorkflow(SignBook signBook, Workflow workflow, List<WorkflowStepDto> steps, String userEppn) throws EsupSignatureException {
        importWorkflow(signBook, snapshotWorkflow(workflow.getId(), workflow.getWorkflowSteps()), steps, userEppn);
    }

    @Transactional
    public void importWorkflow(SignBook signBook, ComputedWorkflowDto computed, List<WorkflowStepDto> steps, String userEppn) throws EsupSignatureException {
        Workflow dataBaseWorkflow = getById(computed.getId());
        List<ComputedWorkflowDto.StepDto> workflowSteps = computed.getWorkflowSteps();
        if (Boolean.TRUE.equals(dataBaseWorkflow.getFromCode())) {
            List<WorkflowStep> generated = ((ClassWorkflow) getWorkflowByClassName(dataBaseWorkflow.getName())).generateWorkflowSteps(userEppn, steps);
            workflowSteps = snapshotWorkflow(dataBaseWorkflow.getId(), generated).getWorkflowSteps();
        }
        int i = 0;
        for (ComputedWorkflowDto.StepDto workflowStep : workflowSteps) {
            WorkflowStepDto step = new WorkflowStepDto();
            int finalI = i + 1;
            Optional<WorkflowStepDto> optionalStep = steps.stream().filter(s -> s.getStepNumber() == finalI).findFirst();
            if(optionalStep.isPresent()) step = optionalStep.get();
            step.getRecipients().removeIf(r -> r.getEmail().equals("creator"));
            for (WorkflowStepUserDto user : workflowStep.getUsers()) {
                if (user.getEppn().equals("creator")) {
                    user = userService.getWorkflowUserView(signBook.getCreateBy());
                }
                recipientService.addRecipientInStep(step, user.getEmail());
            }
            step.setRepeatable(workflowStep.getRepeatable());
            step.setRepeatableSignType(workflowStep.getRepeatableSignType());
            step.setMultiSign(workflowStep.getMultiSign());
            step.setSingleSignWithAnnotation(workflowStep.getSingleSignWithAnnotation());
            step.setAutoSign(workflowStep.getAutoSign());
            step.setAllSignToComplete(workflowStep.getAllSignToComplete());
            step.setSignType(workflowStep.getSignType());
            step.setAttachmentAlert(workflowStep.getAttachmentAlert());
            step.setAttachmentRequire(workflowStep.getAttachmentRequire());
            step.setMinSignLevel(workflowStep.getMinSignLevel());
            step.setMaxSignLevel(workflowStep.getMaxSignLevel());
            step.setSealVisa(workflowStep.getSealVisa());
            WorkflowStep workflowStep1;
            if(dataBaseWorkflow.getWorkflowSteps().size() > i) {
                workflowStep1 = dataBaseWorkflow.getWorkflowSteps().get(i);
            } else if (workflowStep.getId() != null) {
                workflowStep1 = entityManager.getReference(WorkflowStep.class, workflowStep.getId());
            } else {
                throw new IllegalStateException();
            }
            LiveWorkflowStep newLiveWorkflowStep = liveWorkflowStepService.createLiveWorkflowStep(signBook, workflowStep1, step);
            signBook.getLiveWorkflow().getLiveWorkflowSteps().add(newLiveWorkflowStep);
            i++;
        }
        signBook.getLiveWorkflow().setWorkflow(dataBaseWorkflow);
    }

    @Transactional
    public void updateSendAlertToAllRecipients(Long id, Boolean sendAlertToAllRecipients) {
        Workflow workflow = getById(id);
        workflow.setSendAlertToAllRecipients(sendAlertToAllRecipients);
    }

    @Transactional
    public void restartTargets(Long id) {
        Workflow workflow = getById(id);
        List<LiveWorkflow> liveWorkflows = liveWorkflowService.getByWorkflow(workflow);
        for(LiveWorkflow liveWorkflow : liveWorkflows) {
            for(Target target : liveWorkflow.getTargets()) {
                target.setNbRetry(0);
            }
        }
    }

}
