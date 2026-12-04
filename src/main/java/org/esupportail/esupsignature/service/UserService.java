package org.esupportail.esupsignature.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.i18n.phonenumbers.NumberParseException;
import com.google.i18n.phonenumbers.PhoneNumberUtil;
import com.google.i18n.phonenumbers.Phonenumber;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import org.apache.commons.lang3.BooleanUtils;
import org.apache.commons.validator.routines.EmailValidator;
import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.dto.ui.global.WorkflowStepUserDto;
import org.esupportail.esupsignature.dto.projection.jpa.WorkflowStepUserProjectionDto;
import org.esupportail.esupsignature.config.security.WebSecurityProperties;
import org.esupportail.esupsignature.config.security.shib.ShibProperties;
import org.esupportail.esupsignature.dto.projection.jpa.RoleManagerProjectionDto;
import org.esupportail.esupsignature.dto.projection.jpa.UserProjectionDto;
import org.esupportail.esupsignature.dto.ws.RecipientWsDto;
import org.esupportail.esupsignature.dto.ws.SignRequestParamsWsDto;
import org.esupportail.esupsignature.entity.*;
import org.esupportail.esupsignature.entity.enums.EmailAlertFrequency;
import org.esupportail.esupsignature.entity.enums.UiParams;
import org.esupportail.esupsignature.entity.enums.UserType;
import org.esupportail.esupsignature.exception.EsupSignatureRuntimeException;
import org.esupportail.esupsignature.exception.EsupSignatureUserException;
import org.esupportail.esupsignature.repository.RecipientRepository;
import org.esupportail.esupsignature.repository.SignRequestParamsRepository;
import org.esupportail.esupsignature.repository.UserRepository;
import org.esupportail.esupsignature.service.interfaces.listsearch.UserListService;
import org.esupportail.esupsignature.service.ldap.*;
import org.esupportail.esupsignature.service.ldap.entry.AliasLdap;
import org.esupportail.esupsignature.service.ldap.entry.OrganizationalUnitLdap;
import org.esupportail.esupsignature.service.ldap.entry.PersonLdap;
import org.esupportail.esupsignature.service.ldap.entry.PersonLightLdap;
import org.esupportail.esupsignature.service.security.TrustedDomainService;
import org.esupportail.esupsignature.service.utils.database.LikePatternUtils;
import org.esupportail.esupsignature.service.utils.file.FileService;
import org.hibernate.Hibernate;
import org.hibernate.LazyInitializationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.time.DayOfWeek;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Service
public class UserService {

    public static final String MISSING_INSTITUTIONAL_EMAIL_MESSAGE = "Connexion impossible : aucune boîte mail institutionnelle n’est associée à ce compte. Veuillez contacter votre établissement afin de faire créer ou renseigner votre adresse institutionnelle.";

    private static final Logger logger = LoggerFactory.getLogger(UserService.class);

    private static final String DATE_PATTERN = "yyyy-MM-dd'T'HH:mm";
    private static final int DEFAULT_PARAPHE_SIGN_IMAGE_NUMBER = 999997;
    private static final int DEFAULT_GENERATED_SIGN_IMAGE_NUMBER = 999998;

    private final GlobalProperties globalProperties;
    private final WebSecurityProperties webSecurityProperties;
    private final LdapPersonService ldapPersonService;
    private final LdapPersonLightService ldapPersonLightService;
    private final LdapAliasService ldapAliasService;
    private final LdapGroupService ldapGroupService;
    private final LdapOrganizationalUnitService ldapOrganizationalUnitService;
    private final ShibProperties shibProperties;
    private final TrustedDomainService trustedDomainService;
    private final UserRepository userRepository;
    private final FileService fileService;
    private final DocumentService documentService;
    private final UserListService userListService;
    private final ObjectMapper objectMapper;
    private final SignRequestParamsRepository signRequestParamsRepository;
    private final RecipientRepository recipientRepository;
    private final Validator validator;

    public UserService(GlobalProperties globalProperties,
                       WebSecurityProperties webSecurityProperties,
                       @Autowired(required = false) LdapPersonService ldapPersonService,
                       @Autowired(required = false) LdapPersonLightService ldapPersonLightService,
                       @Autowired(required = false) LdapAliasService ldapAliasService,
                       @Autowired(required = false) LdapGroupService ldapGroupService,
                       @Autowired(required = false) LdapOrganizationalUnitService ldapOrganizationalUnitService,
                       ShibProperties shibProperties, TrustedDomainService trustedDomainService,
                       UserRepository userRepository, FileService fileService, DocumentService documentService,
                       UserListService userListService, ObjectMapper objectMapper,
                       SignRequestParamsRepository signRequestParamsRepository,
                       RecipientRepository recipientRepository, Validator validator) {
        this.globalProperties = globalProperties;
        this.webSecurityProperties = webSecurityProperties;
        this.ldapPersonService = ldapPersonService;
        this.ldapPersonLightService = ldapPersonLightService;
        this.ldapAliasService = ldapAliasService;
        this.ldapGroupService = ldapGroupService;
        this.ldapOrganizationalUnitService = ldapOrganizationalUnitService;
        this.shibProperties = shibProperties;
        this.trustedDomainService = trustedDomainService;
        this.userRepository = userRepository;
        this.fileService = fileService;
        this.documentService = documentService;
        this.userListService = userListService;
        this.objectMapper = objectMapper;
        this.signRequestParamsRepository = signRequestParamsRepository;
        this.recipientRepository = recipientRepository;
        this.validator = validator;
    }

    public User getById(Long id) {
        return userRepository.findById(id).get();
    }

    public User getByEppn(String eppn) {
        return  userRepository.findByEppn(eppn).orElse(null);
    }

    private int normalizeDefaultSignImageNumber(User user, Integer signImageNumber) {
        if (signImageNumber == null) {
            return DEFAULT_GENERATED_SIGN_IMAGE_NUMBER;
        }
        if (signImageNumber == DEFAULT_GENERATED_SIGN_IMAGE_NUMBER || signImageNumber == DEFAULT_PARAPHE_SIGN_IMAGE_NUMBER) {
            return signImageNumber;
        }
        if (signImageNumber >= 0 && signImageNumber < user.getSignImages().size()) {
            return signImageNumber;
        }
        return DEFAULT_GENERATED_SIGN_IMAGE_NUMBER;
    }

    public User getByAccessToken(String accessToken) {
        return userRepository.findByAccessToken(accessToken).orElse(null);
    }

    @Transactional
    public User getSystemUser() {
        return createUser("system", globalProperties.getSystemUserName(), globalProperties.getSystemUserFirstName(), "system", UserType.system, false);
    }

    @Transactional
    public User getAnonymousUser() {
        return createUser("anonymous", "Anonyme", "Utilisateur", "anonymous", UserType.system, false);
    }

    @Transactional
    public User getCreatorUser() {
        return createUser("creator", "Createur de la demande", "", "creator", UserType.system, false);
    }

    @Transactional
    public User getSchedulerUser() {
        return createUser("scheduler", globalProperties.getSystemUserName(), globalProperties.getSystemUserFirstName(), globalProperties.getApplicationEmail(), UserType.system, false);
    }

    @Transactional
    public User getGenericUser() {
        return createUser("generic", "Utilisateur issue des favoris", "", "generic", UserType.system, false);
    }

    public List<UserProjectionDto> getAllUsersDto() {
        return userRepository.findAllUsersDto();
    }

    public List<User> getAllUsers() {
        List<User> list = new ArrayList<>();
        userRepository.findAll().forEach(list::add);
        return list;
    }

    public List<Long> getUserIdsToAnonymize() {
        Integer delay = globalProperties.getDelayBeforeAnonymization();
        if (delay != null && delay > 0) {
            Calendar calendar = Calendar.getInstance();
            calendar.add(Calendar.DAY_OF_YEAR, -delay);
            return userRepository.findUserIdsToAnonymize(calendar.getTime());
        }
        return Collections.emptyList();
    }

    public List<User> getAllLdapUsers() {
        return userRepository.findAllByUserType(UserType.ldap);
    }

    @Transactional(propagation = Propagation.SUPPORTS)
    public User getUserByEmail(String email) {
        if(EmailValidator.getInstance().isValid(email) || email.equals("system") || email.equals("creator") || email.equals("scheduler") || email.equals("generic")) {
            Optional<User> optionalUser = userRepository.findByEmailIgnoreCase(email);
            return optionalUser.orElseGet(() -> createUserWithEmail(email));
        }
        return null;
    }

    public User isUserByEmailExist(String email) {
        return userRepository.findByEmailIgnoreCase(email).orElse(null);
    }

    @Transactional
    public User createGroupUserWithEmail(String email) {
        return createUser(email, email, "", email, UserType.group, false);
    }

    public User getUserByPhone(String phone) {
        return userRepository.findByPhone(phone);
    }

    @Transactional
    public User getFullUserByEppn(String eppn) {
        if (eppn.equals("scheduler")) {
            return getSchedulerUser();
        }
        if (eppn.equals("creator")) {
            return getCreatorUser();
        }
        User user = userRepository.findByEppnWithReplacement(eppn).orElse(null);
        if (user != null) {
            if(user.getKeystore() != null) {
                user.setKeystoreFileName(user.getKeystore().getFileName());
            }
            user.setSignImagesIds(user.getSignImages().stream().map(Document::getId).collect(Collectors.toList()));
            int normalizedDefaultSignImageNumber = normalizeDefaultSignImageNumber(user, user.getDefaultSignImageNumber());
            if (!Objects.equals(user.getDefaultSignImageNumber(), normalizedDefaultSignImageNumber)) {
                user.setDefaultSignImageNumber(normalizedDefaultSignImageNumber);
            }
            return user;
        }
		if(!eppn.startsWith("anonymousUser")) {
            logger.error("unable to find user : " + eppn);
		}
        return null;
    }

    public String buildEppn(String uid) {
        uid = uid.trim();
        if (uid.split("@").length == 1
                && !(uid.equalsIgnoreCase("creator") || uid.equalsIgnoreCase("system") || uid.equalsIgnoreCase("scheduler") || uid.equalsIgnoreCase("generic") )) {
            uid = uid + "@" + globalProperties.getDomain();
        }
        return uid;
    }

    @Transactional
    public User createUserWithEppn(String eppn) throws EsupSignatureUserException {
        if(eppn == null || eppn.equals("system")) {
            return getSystemUser();
        }
        User user = getByEppn(eppn);
        if (user != null && !user.getEppn().equals(getSystemUser().getEppn())) {
            return user;
        }
        if (ldapPersonService != null) {
            List<PersonLdap> personLdaps = ldapPersonService.getPersonLdapByEppn(eppn);
            if (!personLdaps.isEmpty()) {
                String name = personLdaps.get(0).getSn();
                String firstName = personLdaps.get(0).getGivenName();
                String mail = personLdaps.get(0).getMail();
                if (!StringUtils.hasText(mail)) {
                    throw new EsupSignatureUserException(MISSING_INSTITUTIONAL_EMAIL_MESSAGE);
                }
                return createUser(eppn, name, firstName, mail, UserType.ldap, false);
            } else {
                throw new EsupSignatureUserException("ldap user not found : " + eppn);
            }
        }
        logger.error("user not found with eppn : " + eppn);
        return null;
    }

    @Transactional
    public User createUserWithEmail(String mail) {
        if (ldapPersonService != null) {
            List<PersonLdap> personLdaps = ldapPersonService.getPersonLdapByMail(mail);
            if (personLdaps.size() == 1) {
                String eppn = personLdaps.get(0).getEduPersonPrincipalName();
                if (!StringUtils.hasText(eppn)) {
                    logger.debug("eppn not found for " + mail);
                    eppn = buildEppn(personLdaps.get(0).getUid());
                } else {
                    logger.debug("eppn found " + eppn);
                }
                String name = personLdaps.get(0).getDisplayName();
                String firstName = "";
                if(StringUtils.hasText(personLdaps.get(0).getSn()) && StringUtils.hasText(personLdaps.get(0).getGivenName())) {
                    name = personLdaps.get(0).getSn();
                    firstName = personLdaps.get(0).getGivenName();
                }
                return createUser(eppn, name, firstName, mail, UserType.ldap, false);
            } else {
                logger.warn(mail + " not found or more than one result in ldap when search by email");
            }
        } else {
            logger.warn("no ldap service available");
        }

        UserType userType = checkMailDomain(mail);
        if (userType.equals(UserType.external)) {
            logger.info("ldap user not found : " + mail + ". Creating temp account");
            return createUser(UUID.randomUUID().toString(), "", "", mail, UserType.external, false);
        } else if (userType.equals(UserType.shib)) {
            if(StringUtils.hasText(shibProperties.getPrincipalRequestHeader())) {
                return createUser(mail, mail, "Nouvel utilisateur fédération", mail, UserType.shib, false);
            } else {
                logger.warn("no shib service available");
                throw new EsupSignatureRuntimeException("Impossible d'ajouter un utilisateur de la fédération car le service Shibboleth n'est pas activé");
            }
        }
        logger.warn("user not found with mail : " + mail);
        return null;
    }

    public User createUserWithAuthentication(String eppn, String name, String firstName, String mail, Authentication authentication, UserType userType) {
        String authName;
        if (authentication.getName().contains("@")) {
            authName = authentication.getName().substring(0, authentication.getName().indexOf("@"));
        } else {
            authName = authentication.getName();
        }
        logger.info("user control for " + authName);
        logger.debug("authentication attributs found : " + eppn + ", " + name + ", " + firstName + ", " + mail);
        if(ldapPersonLightService != null && StringUtils.hasText(authName)) {
            List<PersonLightLdap> personLdaps = new ArrayList<>();
            if (userType.equals(UserType.ldap)) {
                personLdaps = ldapPersonLightService.getPersonLdapLight(authName);
            } else if(userType.equals(UserType.shib)) {
                personLdaps = ldapPersonLightService.getPersonLdapLightByEppn(eppn);
            }
            if (personLdaps.size() == 1) {
                eppn = personLdaps.get(0).getEduPersonPrincipalName();
                if (!StringUtils.hasText(eppn)) {
                    logger.debug("eppn not found for " + authName);
                    eppn = buildEppn(authName);
                } else {
                    logger.debug("eppn found " + eppn);
                }
                if(StringUtils.hasText(personLdaps.get(0).getMail())) {
                    mail = personLdaps.get(0).getMail();
                }
                if(StringUtils.hasText(personLdaps.get(0).getSn())) {
                    name = personLdaps.get(0).getSn();
                }
                if(StringUtils.hasText(personLdaps.get(0).getGivenName())) {
                    firstName = personLdaps.get(0).getGivenName();
                }
                logger.debug("ldap attributs found : " + eppn + ", " + name + ", " + firstName + ", " + mail);
            } else if (!StringUtils.hasText(eppn)) {
                if (personLdaps.isEmpty()) {
                    logger.debug("no result on ldap search for " + authName);
                } else {
                    logger.debug("more than one result on ldap search for " + authName);
                }
                throw new EsupSignatureUserException("user " + authName + " not found");
            }
        }
        if (!StringUtils.hasText(mail)) {
            User existingUser;
            if (StringUtils.hasText(eppn)) {
                existingUser = getByEppn(eppn);
            } else {
                existingUser = null;
            }
            if (existingUser == null) {
                throw new EsupSignatureUserException(MISSING_INSTITUTIONAL_EMAIL_MESSAGE);
            }
            mail = existingUser.getEmail();
        }
        return createUser(eppn, name, firstName, mail, userType, true);
    }

    @Transactional
    public User createUser(String eppn, String name, String firstName, String email, UserType userType, boolean updateCurrentUserRoles) {
        User user;
        Optional<User> optionalUser = userRepository.findByEmailIgnoreCase(email);
        if (optionalUser.isPresent()) {
            user = optionalUser.get();
            Optional<User> optionalUser2 = userRepository.findByEppn(eppn);
            if (optionalUser2.isEmpty()) {
                user.setEppn(eppn);
            }
        } else {
            optionalUser = userRepository.findByEppn(eppn);
            if (optionalUser.isPresent()) {
                user = optionalUser.get();
                Optional<User> optionalUser2 = userRepository.findByEmailIgnoreCase(email);
                if (optionalUser2.isEmpty()) {
                    user.setEmail(email.toLowerCase());
                }
            } else {
                logger.info("create user with : " + eppn + ", " + name + ", " + firstName + ", " + email);
                user = new User();
                user.setKeystore(null);
                user.setEppn(eppn);
                user.setEmail(email.toLowerCase());
            }
        }
        user.setName(name);
        user.setFirstname(firstName);
        user.setUserType(userType);
        if(updateCurrentUserRoles) {
            Authentication auth = SecurityContextHolder.getContext().getAuthentication();
            if (auth != null) {
                logger.info("Mise à jour des rôles de l'utilisateur " + eppn);
                Collection<? extends GrantedAuthority> authorities = auth.getAuthorities();
                if (!authorities.isEmpty()) {
                    user.getRoles().clear();
                    for (GrantedAuthority authority : authorities) {
                        if(authority.getAuthority().startsWith("ROLE_")) {
                            user.getRoles().add(authority.getAuthority());
                        }
                    }
                }
            }
        }
        if(userType.equals(UserType.shib) && globalProperties.getShibUsersDomainWhiteList() != null && !globalProperties.getShibUsersDomainWhiteList().isEmpty() && !globalProperties.getShibUsersDomainWhiteList().contains(user.getEppn().split("@")[1])) {
            user.getRoles().remove("ROLE_USER");
            user.getRoles().add("ROLE_OTP");
        }
        validateUserForPersistence(user, "createUser:" + userType.name());
        userRepository.save(user);
        return user;
    }

    @Transactional
    public void updateUserAndSignRequestParams(String authUserEppn, String signImageBase64, Boolean saveSignRequestParams, Boolean returnToHomeAfterSign, EmailAlertFrequency emailAlertFrequency, Integer emailAlertHour, DayOfWeek emailAlertDay, MultipartFile multipartKeystore, String signRequestParamsJsonString) throws IOException {
        SignRequestParams signRequestParams = null;
        if(!Boolean.FALSE.equals(globalProperties.getEnableFavoriteSignRequestParams()) && BooleanUtils.isNotTrue(saveSignRequestParams)) {
            try {
                SignRequestParams signRequestParamsJson = objectMapper.readValue(signRequestParamsJsonString, SignRequestParams.class);
                signRequestParams = new SignRequestParams();
                signRequestParams.setSignWidth(signRequestParamsJson.getSignWidth());
                signRequestParams.setSignHeight(signRequestParamsJson.getSignHeight());
                signRequestParams.setxPos(signRequestParamsJson.getxPos());
                signRequestParams.setyPos(signRequestParamsJson.getyPos());
                signRequestParams.setSignImageNumber(signRequestParamsJson.getSignImageNumber());
                signRequestParams.setAddWatermark(signRequestParamsJson.getAddWatermark());
                signRequestParams.setAddImage(signRequestParamsJson.getAddImage());
                signRequestParams.setAddExtra(signRequestParamsJson.getAddExtra());
                signRequestParams.setIsExtraText(signRequestParamsJson.getIsExtraText());
                if(signRequestParamsJson.getIsExtraText()) {
                    signRequestParams.setExtraText(" ");
                } else {
                    signRequestParams.setExtraText("");
                }
                signRequestParams.setExtraType(signRequestParamsJson.getExtraType());
                signRequestParams.setExtraName(signRequestParamsJson.getExtraName());
                signRequestParams.setExtraDate(signRequestParamsJson.getExtraDate());
                signRequestParams.setExtraOnTop(signRequestParamsJson.getExtraOnTop());
                signRequestParams.setTextPart(signRequestParamsJson.getTextPart());
                signRequestParams.setSignScale(signRequestParamsJson.getSignScale());
                signRequestParams.setExtraText(signRequestParamsJson.getExtraText());
                signRequestParams.setRed(signRequestParamsJson.getRed());
                signRequestParams.setGreen(signRequestParamsJson.getGreen());
                signRequestParams.setBlue(signRequestParamsJson.getBlue());
                signRequestParams.setFontSize(signRequestParamsJson.getFontSize());
                signRequestParams.setStrokeWidth(signRequestParamsJson.getStrokeWidth());
            } catch (JsonProcessingException e) {
                logger.warn("no signRequestParams returned", e);
            }
        } else {
            signRequestParams = null;
        }
        updateUser(authUserEppn, null, null, signImageBase64, emailAlertFrequency, emailAlertHour, emailAlertDay, multipartKeystore, signRequestParams, returnToHomeAfterSign);
    }

    @Transactional
    public void updateUser(String authUserEppn, String name, String firstName, String signImageBase64, EmailAlertFrequency emailAlertFrequency, Integer emailAlertHour, DayOfWeek emailAlertDay, MultipartFile multipartKeystore, SignRequestParams signRequestParams, Boolean returnToHomeAfterSign) throws IOException {
        User authUser = getByEppn(authUserEppn);
        if(StringUtils.hasText(name)) {
            authUser.setName(name);
        }
        if(StringUtils.hasText(firstName)) {
            authUser.setFirstname(firstName);
        }
        if(signRequestParams != null) {
            signRequestParams.setxPos(0);
            signRequestParams.setyPos(0);
            signRequestParamsRepository.save(signRequestParams);
        }
        authUser.setFavoriteSignRequestParams(signRequestParams);
        if(multipartKeystore != null && !multipartKeystore.isEmpty() && !globalProperties.getDisableCertStorage()) {
            if(authUser.getKeystore() != null && authUser.getKeystore().getId() != null) {
                documentService.delete(authUser.getKeystore());
            }
            authUser.setKeystore(documentService.createDocument(multipartKeystore.getInputStream(), authUser, buildKeystoreFileName(authUser, multipartKeystore), multipartKeystore.getContentType()));
        }
        if(signImageBase64 != null && !signImageBase64.isEmpty()) {
            authUser.getSignImages().add(documentService.createDocument(fileService.base64Transparence(signImageBase64), authUser, authUser.getEppn() + "_sign.png", "image/png"));
            if(authUser.getSignImages().size() == 1) {
                authUser.setDefaultSignImageNumber(999998);
            }
        }
        authUser.setEmailAlertFrequency(emailAlertFrequency);
        authUser.setEmailAlertHour(emailAlertHour);
        authUser.setEmailAlertDay(emailAlertDay);
        authUser.setReturnToHomeAfterSign(returnToHomeAfterSign);
    }

    private String buildKeystoreFileName(User user, MultipartFile multipartKeystore) {
        String originalFilename = multipartKeystore.getOriginalFilename();
        String baseName = StringUtils.hasText(originalFilename) ? originalFilename : "keystore";
        int extensionIndex = baseName.lastIndexOf('.');
        if(extensionIndex > 0) {
            baseName = baseName.substring(0, extensionIndex);
        }
        return user.getEppn() + "_" + baseName + ".p12";
    }

    /**
     * Vérifie si une alerte par email peut être envoyée à l'utilisateur en fonction de
     * sa fréquence d'alerte configurée, de l'heure et de la date actuelle, ainsi que
     * de la dernière date d'envoi d'une alerte.
     *
     * @param user l'utilisateur pour lequel l'état de l'alerte doit être vérifié. Cet objet
     *             contient les informations concernant la fréquence d'alerte par email,
     *             la date de dernier envoi d'alerte, ainsi que les préférences spécifiques
     *             de l'utilisateur.
     * @return true si une alerte peut être envoyée à l'utilisateur en respectant les paramètres
     *         configurés, sinon false.
     */
    public boolean checkEmailAlert(User user) {
        if (user == null || user.getEmailAlertFrequency() == null) {
            return false;
        }
        if (EmailAlertFrequency.immediately.equals(user.getEmailAlertFrequency()) || EmailAlertFrequency.never.equals(user.getEmailAlertFrequency())) {
            return false;
        }
        Date date = new Date();
        Calendar calendar = Calendar.getInstance();
        calendar.setTime(date);
        long diffInMillies = Long.MAX_VALUE;
        if (user.getLastSendAlertDate() != null) {
            diffInMillies = Math.abs(date.getTime() - user.getLastSendAlertDate().getTime());
        }
        int hour = calendar.get(Calendar.HOUR_OF_DAY);
        long diff = TimeUnit.HOURS.convert(diffInMillies, TimeUnit.MILLISECONDS);
        return (EmailAlertFrequency.hourly.equals(user.getEmailAlertFrequency()) && diff >= 1)
                || (EmailAlertFrequency.daily.equals(user.getEmailAlertFrequency()) && diff >= 24 && user.getEmailAlertHour() != null && user.getEmailAlertHour().equals(hour))
                || (EmailAlertFrequency.weekly.equals(user.getEmailAlertFrequency()) && diff >= 168 && user.getEmailAlertDay() != null && user.getEmailAlertDay().equals(getCurrentDayOfWeek(calendar)));
    }

    private DayOfWeek getCurrentDayOfWeek(Calendar calendar) {
        return switch (calendar.get(Calendar.DAY_OF_WEEK)) {
            case Calendar.MONDAY -> DayOfWeek.MONDAY;
            case Calendar.TUESDAY -> DayOfWeek.TUESDAY;
            case Calendar.WEDNESDAY -> DayOfWeek.WEDNESDAY;
            case Calendar.THURSDAY -> DayOfWeek.THURSDAY;
            case Calendar.FRIDAY -> DayOfWeek.FRIDAY;
            case Calendar.SATURDAY -> DayOfWeek.SATURDAY;
            case Calendar.SUNDAY -> DayOfWeek.SUNDAY;
            default -> throw new IllegalArgumentException("Invalid day of week: " + calendar.get(Calendar.DAY_OF_WEEK));
        };
    }

    @Transactional
    public List<PersonLightLdap> getPersonLdapsLight(String searchString, String authUserEppn) {
        List<PersonLightLdap> personLightLdaps = new ArrayList<>();
        Set<User> users = new HashSet<>();
        if(!searchString.trim().isEmpty() && searchString.length() > 2) {
            users.addAll(userRepository.findByEppnStartingWith(LikePatternUtils.startsWithPattern(searchString)));
            users.addAll(userRepository.findByNameStartingWithIgnoreCase(LikePatternUtils.startsWithPattern(searchString.toUpperCase(Locale.ROOT))));
            users.addAll(userRepository.findByEmailStartingWith(LikePatternUtils.startsWithPattern(searchString)));
            users.removeIf(user -> user.getEppn().equals("system") || user.getEppn().equals("scheduler") || (!globalProperties.getSearchForExternalUsers() && (user.getUserType().equals(UserType.external)) || user.getEmail() == null || user.getEmail().equals(searchString)));
            Map<Long, WorkflowStepUserDto> userViews = getWorkflowUserViews(users.stream().map(User::getId).toList());
            for (User user : users) {
                personLightLdaps.add(getPersonLdapLightFromView(userViews.get(user.getId())));
            }
            if (ldapPersonLightService != null) {
                List<PersonLightLdap> ldapSearchList = ldapPersonLightService.searchLight(searchString);
                if (!ldapSearchList.isEmpty()) {
                    List<PersonLightLdap> personLdapListResult = ldapSearchList.stream().sorted(Comparator.comparing(PersonLightLdap::getCn)).toList();
                    for (PersonLightLdap personLightLdap : personLdapListResult) {
                        if (personLightLdap.getMail() != null) {
                            if (personLightLdaps.stream().noneMatch(personLdap -> personLdap != null && personLdap.getMail() != null && personLdap.getMail().equalsIgnoreCase(personLightLdap.getMail()))) {
                                if (personLightLdaps.stream().noneMatch(p -> p.getMail().equals(personLightLdap.getMail()))) {
                                    personLightLdaps.add(personLightLdap);
                                }
                            }
                        }
                    }
                }
            }
            List<PersonLightLdap> personLightLdapsToRemove = new ArrayList<>();
            List<User> personLightLdapsToAdd = new ArrayList<>();
            for(PersonLightLdap personLightLdap : personLightLdaps) {
                User user = isUserByEmailExist(personLightLdap.getMail());
                if (user != null) {
                    personLightLdap.setId(user.getId());
                }
                if(user != null && user.getReplaceByUser() != null) {
                    personLightLdapsToRemove.add(personLightLdap);
                    personLightLdapsToAdd.add(user);
                }
            }
            userViews.putAll(getWorkflowUserViews(personLightLdapsToAdd.stream().map(User::getId)
                    .filter(id -> !userViews.containsKey(id)).toList()));
            personLightLdaps.removeAll(personLightLdapsToRemove);
            personLightLdaps.removeAll(personLightLdaps.stream().filter(personLightLdap -> globalProperties.getForcedExternalsDomainList().stream().anyMatch(personLightLdap.getMail()::contains)).toList());
            for (User user : users) {
                if(user.getEppn().equals("creator")) {
                    personLightLdaps.add(getPersonLdapLightFromView(userViews.get(user.getId())));
                }
                PersonLightLdap personLightLdap = getPersonLdapLightFromView(userViews.get(user.getId()));
                if(personLightLdaps.stream().noneMatch(existingPersonLightLdap -> existingPersonLightLdap != null && existingPersonLightLdap.getMail() != null && existingPersonLightLdap.getMail().equalsIgnoreCase(personLightLdap.getMail()))) {
                    if(user.getUserType().equals(UserType.group)) {
                        personLightLdap.setDisplayName(personLightLdap.getDisplayName());
                    }
                    personLightLdaps.add(personLightLdap);
                }
            }
            for(User userToAdd : personLightLdapsToAdd) {
                if(personLightLdaps.stream().noneMatch(personLightLdap -> personLightLdap.getEduPersonPrincipalName().equals(userToAdd.getEppn()))) {
                    personLightLdaps.add(getPersonLdapLightFromView(userViews.get(userToAdd.getId())));
                }
            }
            for(Map.Entry<String,String> string : userListService.getListsNames(searchString).entrySet()) {
                if(personLightLdaps.stream().noneMatch(personLightLdap -> personLightLdap != null && personLightLdap.getMail() != null && personLightLdap.getMail().equals(string.getKey()))) {
                    PersonLightLdap personLightLdap = new PersonLightLdap();
                    personLightLdap.setMail(string.getKey());
                    if(string.getValue() != null) {
                        personLightLdap.setDisplayName(string.getValue());
                    } else {
                        personLightLdap.setDisplayName(string.getKey());
                    }
                    personLightLdaps.add(personLightLdap);
                }
            }
            if(ldapAliasService != null) {
                for (AliasLdap aliasLdap : ldapAliasService.searchByMail(searchString, false)) {
                    personLightLdaps.add(new PersonLightLdap(aliasLdap.getMail()));
                }
            }
            User user = getByEppn(authUserEppn);
            if(user.getRoles().contains("ROLE_ADMIN")) {
                return personLightLdaps.stream().toList();
            } else {
                return personLightLdaps.stream().filter(personLightLdap -> !webSecurityProperties.getExcludedEmails().contains(personLightLdap.getMail())).collect(Collectors.toList());
            }
        }
        return new ArrayList<>();
    }

    public PersonLdap getPersonLdapFromUser(User user) {
        PersonLdap personLdap = new PersonLdap();
        personLdap.setUid(user.getEppn());
        personLdap.setSn(user.getName());
        personLdap.setGivenName(user.getFirstname());
        personLdap.setDisplayName(user.getFirstname() + " " + user.getName());
        personLdap.setMail(user.getEmail());
        personLdap.setEduPersonPrincipalName(user.getEppn());
        return personLdap;
    }

    @Transactional(readOnly = true)
    public void prepareSignBookUsersForExport(Collection<Long> bookIds) {
        if (!bookIds.isEmpty()) {
            userRepository.findSignBookUsersForExport(new HashSet<>(bookIds));
        }
    }

    @Transactional(readOnly = true)
    public Map<Long, WorkflowStepUserDto> getWorkflowUserViews(Collection<Long> userIds) {
        Map<Long, WorkflowStepUserDto> result = new LinkedHashMap<>();
        if (!userIds.isEmpty()) {
            for (WorkflowStepUserProjectionDto row : userRepository.findWorkflowUserViews(new HashSet<>(userIds), new Date())) {
                result.put(row.getId(), WorkflowStepUserDto.from(row));
            }
        }
        return result;
    }

    @Transactional(readOnly = true)
    public WorkflowStepUserDto getWorkflowUserView(User user) {
        if (user.getId() == null) {
            return WorkflowStepUserDto.from(user);
        }
        return getWorkflowUserViews(List.of(user.getId())).get(user.getId());
    }

    public PersonLightLdap getPersonLdapLightFromUser(User user) {
        return getPersonLdapLightFromView(getWorkflowUserView(user));
    }

    private PersonLightLdap getPersonLdapLightFromView(WorkflowStepUserDto user) {
        PersonLightLdap personLdap = new PersonLightLdap();
        WorkflowStepUserDto currentReplaceByUser = user.getCurrentReplaceByUser();
        if(currentReplaceByUser != null) {
            personLdap.setId(currentReplaceByUser.getId());
            personLdap.setUid(currentReplaceByUser.getEppn());
            personLdap.setSn(currentReplaceByUser.getName());
            personLdap.setGivenName(currentReplaceByUser.getFirstname());
            personLdap.setDisplayName(user.getFirstname() + " " + user.getName() + " remplacé par " + currentReplaceByUser.getFirstname() + " " + currentReplaceByUser.getName());
            personLdap.setMail(currentReplaceByUser.getEmail());
            personLdap.setEduPersonPrincipalName(user.getEppn());
        } else {
            personLdap.setId(user.getId());
            personLdap.setUid(user.getEppn());
            personLdap.setSn(user.getName());
            personLdap.setGivenName(user.getFirstname());
            personLdap.setDisplayName(user.getFirstname() + " " + user.getName());
            personLdap.setMail(user.getEmail());
            personLdap.setEduPersonPrincipalName(user.getEppn());
        }
        return personLdap;
    }

    @Cacheable(value = "ldapLightCache", key = "#user.id")
    public PersonLightLdap findPersonLdapLightByUser(User user) {
        PersonLightLdap personLdap = null;
        if (ldapPersonLightService != null) {
            List<PersonLightLdap> personLdaps =  ldapPersonLightService.getPersonLdapLightByEppn(user.getEppn());
            if (!personLdaps.isEmpty()) {
                personLdap = personLdaps.get(0);
            }
        } else {
            personLdap = getPersonLdapLightFromUser(user);
        }
        return personLdap;
    }

    public PersonLdap findPersonLdapByUser(User user) {
        PersonLdap personLdap = null;
        if (ldapPersonService != null) {
            List<PersonLdap> personLdaps =  ldapPersonService.getPersonLdapByEppn(user.getEppn());
            if (!personLdaps.isEmpty()) {
                personLdap = personLdaps.get(0);
            }
        } else {
            personLdap = getPersonLdapFromUser(user);
        }
        return personLdap;
    }

    public OrganizationalUnitLdap findOrganizationalUnitLdapByPersonLdap(PersonLdap personLdap) {
        if (ldapOrganizationalUnitService != null) {
            return ldapOrganizationalUnitService.getOrganizationalUnitLdap(personLdap.getSupannEntiteAffectationPrincipale());
        }
        return null;
    }

    @Transactional
    public void disableIntro(String authUserEppn, String name) {
        try {
            setUiParams(authUserEppn, UiParams.valueOf(name), "true");
        } catch (IllegalArgumentException e) {
            logger.warn("invalid UiParams name: " + name);
        }
    }

    @Transactional
    public List<Long> getFavoriteIds(String authUserEppn, UiParams uiParams) {
        User authUser = getByEppn(authUserEppn);
        if (authUser == null) {
            logger.warn("unable to load favorites: user {} not found", authUserEppn);
            return new ArrayList<>();
        }
        return List.copyOf(getFavorites(authUser, uiParams));
    }

    @Transactional
    public boolean toggleFavorite(String authUserEppn, Long id, UiParams uiParams) {
        User authUser = userRepository.findByEppnForUpdate(authUserEppn).orElseThrow();
        Set<Long> favorites = getFavorites(authUser, uiParams);
        if (favorites.remove(id)) {
            return false;
        }
        return favorites.add(id);
    }

    private Set<Long> getFavorites(User user, UiParams uiParams) {
        return switch (uiParams) {
            case favoriteWorkflows -> user.getFavoriteWorkflowIds();
            case favoriteForms -> user.getFavoriteFormIds();
            default -> throw new IllegalArgumentException(uiParams.name());
        };
    }

    public UserType checkMailDomain(String email) {
        String[] emailSplit = email.split("@");
        if (emailSplit.length > 1) {
            String domain = emailSplit[1];
            if(globalProperties.getForcedExternalsDomainList() != null && !globalProperties.getForcedExternalsDomainList().isEmpty() && globalProperties.getForcedExternalsDomainList().contains(domain)) {
                return UserType.external;
            }
            if (domain.equals(globalProperties.getDomain()) && ldapPersonService != null) {
                return UserType.ldap;
            } else if(domain.equals(globalProperties.getDomain()) && StringUtils.hasText(shibProperties.getPrincipalRequestHeader())) {
                return UserType.shib;
            } else if(StringUtils.hasText(shibProperties.getPrincipalRequestHeader())) {
                if (trustedDomainService.isTrusted(domain)) {
                    return UserType.shib;
                }
            }
        }
        return UserType.external;
    }

    @Transactional
    public List<User> checkTempUsers(List<RecipientWsDto> recipients) {
        if (recipients!= null && !recipients.isEmpty()) {
            try {
                List<User> users = getTempUsersFromRecipientList(recipients);
                if (!users.isEmpty()) {
                    return users;
                }
            } catch (EsupSignatureRuntimeException e) {
                logger.error(e.getMessage(), e);
                return null;
            }
        }
        return new ArrayList<>();
    }

    @Transactional
    public List<User> getTempUsersFromRecipientList(List<RecipientWsDto> recipients) {
        List<User> tempUsers = new ArrayList<>();
        for (RecipientWsDto recipient : recipients) {
            if(recipient != null) {
                Optional<User> optionalUser = userRepository.findByEmailIgnoreCase(recipient.getEmail());
                if(optionalUser.isPresent() && (optionalUser.get().getUserType().equals(UserType.external) || globalProperties.getForcedExternalsDomainList().stream().anyMatch(optionalUser.get().getEmail()::contains))) {
                    optionalUser.get().setUserType(UserType.external);
                    tempUsers.add(optionalUser.get());
                } else if (!recipient.getEmail().contains(globalProperties.getDomain()) || globalProperties.getForcedExternalsDomainList().stream().anyMatch(recipient.getEmail()::contains)) {
                    List<String> groupUsers = userListService.getUsersEmailFromList(recipient.getEmail());
                    if (groupUsers.isEmpty()) {
                        User recipientUser = getUserByEmail(recipient.getEmail());
                        if (recipientUser != null && (recipientUser.getUserType().equals(UserType.external) || globalProperties.getForcedExternalsDomainList().stream().anyMatch(recipient.getEmail()::contains))) {
                            recipientUser.setUserType(UserType.external);
                            tempUsers.add(recipientUser);
                        }
                    }
                }
            }
        }
        return tempUsers;
    }

    @Transactional
    public List<User> getTempUsers(SignBook signBook, List<RecipientWsDto> recipients) throws EsupSignatureRuntimeException {
        Set<User> users = new HashSet<>(getTempUsers(signBook));
        if(recipients != null) {
            users.addAll(getTempUsersFromRecipientList(recipients));
        }
        return new ArrayList<>(users);
    }

    @Transactional
    public List<User> getTempUsers(SignBook signBook) {
        Set<User> users = new HashSet<>();
        if(!signBook.getLiveWorkflow().getLiveWorkflowSteps().isEmpty()) {
            for (LiveWorkflowStep liveWorkflowStep : signBook.getLiveWorkflow().getLiveWorkflowSteps()) {
                for (Recipient recipient : liveWorkflowStep.getRecipients()) {
                    if (recipient.getUser().getUserType().equals(UserType.external) || (recipient.getUser().getEppn().equals(recipient.getUser().getEmail()) && !recipient.getUser().getUserType().equals(UserType.group) && !recipient.getUser().getUserType().equals(UserType.shib) && recipient.getUser().getEppn().equals(recipient.getUser().getName()))) {
                        users.add(recipient.getUser());
                    }
                }
            }
        } else if(signBook.getLiveWorkflow().getWorkflow() != null) {
            users.addAll(userRepository.findTemporaryWorkflowUsers(signBook.getLiveWorkflow().getWorkflow().getId(), UserType.external, UserType.group));
        }
        return new ArrayList<>(users);
    }

    @Transactional(readOnly = true)
    public Map<String, Object> getKeystoreByUser(String authUserEppn) throws IOException {
        User authUser = getByEppn(authUserEppn);
        Map<String, Object> keystore = new HashMap<>();
        keystore.put("bytes", authUser.getKeystore().getInputStream().readAllBytes());
        keystore.put("fileName", authUser.getKeystore().getFileName());
        keystore.put("contentType", authUser.getKeystore().getContentType());
        return keystore;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> getSignatureByUserAndId(String authUserEppn, Long id) throws IOException {
        Map<String, Object> signature = new HashMap<>();
        User authUser = getByEppn(authUserEppn);
        Optional<Document> signImage = authUser.getSignImages().stream().filter(document -> document.getId().equals(id)).findFirst();
        if(signImage.isPresent()) {
            signature.put("bytes", signImage.get().getInputStream().readAllBytes());
            signature.put("fileName", "sign_" + signImage.get().getFileName());
            signature.put("contentType", signImage.get().getContentType());
            return signature;
        } else {
            return null;
        }
    }

    @Transactional
    public void deleteSign(String authUserEppn, long id) {
        User authUser = getByEppn(authUserEppn);
        Document signDocument = documentService.getById(id);
        int test = authUser.getSignImages().indexOf(signDocument);
        int defaultSignImageNumber = normalizeDefaultSignImageNumber(authUser, authUser.getDefaultSignImageNumber());
        if (defaultSignImageNumber == test) {
            authUser.setDefaultSignImageNumber(DEFAULT_GENERATED_SIGN_IMAGE_NUMBER);
        } else if (defaultSignImageNumber >= 0 && defaultSignImageNumber < authUser.getSignImages().size() && test < defaultSignImageNumber) {
            authUser.setDefaultSignImageNumber(defaultSignImageNumber - 1);
        } else if (!Objects.equals(authUser.getDefaultSignImageNumber(), defaultSignImageNumber)) {
            authUser.setDefaultSignImageNumber(defaultSignImageNumber);
        }
        authUser.getSignImages().remove(signDocument);
    }

    @Transactional
    public void setFormMessage(String authUserEppn, long formId) {
        User authUser = getByEppn(authUserEppn);
        authUser.setFormMessages(authUser.getFormMessages() + " " + formId);
        validateUserForPersistence(authUser, "setFormMessage");
    }

    @Transactional
    public void save(User user) {
        validateUserForPersistence(user, "save");
        userRepository.save(user);
    }

    @Transactional
    public List<User> getUserWithoutCertificate(List<String> userEmails) {
        List<User> users = new ArrayList<>();
        if(!StringUtils.hasText(globalProperties.getSealCertificatPin()) && globalProperties.getSealCertificatPin().isEmpty()) {
            userEmails.forEach(ue -> users.add(this.getUserByEmail(ue)));
            return users.stream().filter(u -> u.getKeystoreFileName() == null).collect(Collectors.toList());
        } else {
            return users;
        }
    }

    @Transactional
    public Map<UiParams, String> getUiParams(String authUserEppn) {
        User user = getByEppn(authUserEppn);
        return new HashMap<>(user.getUiParams()); //new HashMap to force lazy loading
    }

    @Transactional
    public void setUiParams(String authUserEppn, UiParams key, String value) {
        User user = getByEppn(authUserEppn);
        user.getUiParams().put(key, value);
        validateUserForPersistence(user, "setUiParams:" + key.name());
    }

    @Transactional
    public void setDefaultSignImage(String authUserEppn, int signImageNumber) {
        User user = getByEppn(authUserEppn);
        user.setDefaultSignImageNumber(normalizeDefaultSignImageNumber(user, signImageNumber));
    }

    @Transactional
    public void updateRoles(String userEppn, List<String> roles) {
        User user = getByEppn(userEppn);
        user.getRoles().clear();
        user.getRoles().addAll(roles);
    }

    @Transactional
    public void updatePhone(String userEppn, String phone) {
        User user = getByEppn(userEppn);
        if(globalProperties.getFrenchPhoneNumberOnly()) {
            try {
                Phonenumber.PhoneNumber phoneNumber = PhoneNumberUtil.getInstance().parse(phone, "FR");
                if(phoneNumber.getCountryCode() != 33) {
                    throw new EsupSignatureRuntimeException("Le numéro de téléphone doit être un numéro français");
                }
            } catch (NumberParseException e) {
                throw new RuntimeException(e);
            }
        }
        String phoneNormalized = PhoneNumberUtil.normalizeDiallableCharsOnly(phone);
        User checkUser = getUserByPhone(phoneNormalized);
        if(checkUser == null) {
            PhoneNumberUtil phoneUtil = PhoneNumberUtil.getInstance();
            try {
                Phonenumber.PhoneNumber number = phoneUtil.parse(phoneNormalized, "FR");
                String national = phoneUtil.format(number, PhoneNumberUtil.PhoneNumberFormat.NATIONAL);
                String digitsOnly = national.replaceAll("\\s+", "");
                checkUser = getUserByPhone(digitsOnly);
            } catch (NumberParseException e) {
                throw new EsupSignatureRuntimeException(e.getMessage());
            }
        }
        if(checkUser != null && !user.equals(checkUser)) {
            throw new EsupSignatureRuntimeException("Le numéro de téléphone est déjà présent dans la base");
        } else {
            user.setPhone(phoneNormalized);
            validateUserForPersistence(user, "updatePhone");
        }
    }

    public void validateUserForPersistence(User user, String context) {
        User userToValidate;
        if (user == null) {
            userToValidate = null;
        } else {
            userToValidate = (User) Hibernate.unproxy(user);
        }
        if (userToValidate != null && UserType.system.equals(userToValidate.getUserType())) {
            return;
        }
        Set<ConstraintViolation<User>> violations = validator.validate(userToValidate);
        if (violations.isEmpty()) {
            return;
        }
        violations.stream()
                .sorted(Comparator.comparing(v -> v.getPropertyPath().toString()))
                .forEach(violation -> logger.error(
                        "Validation utilisateur en échec avant persistence [context={}, field={}, message={}, length={}, max={}]",
                        context,
                        violation.getPropertyPath(),
                        violation.getMessage(),
                        getInvalidValueLength(violation),
                        violation.getConstraintDescriptor().getAttributes().get("max")
                ));
        ConstraintViolation<User> violation = violations.iterator().next();
        throw new EsupSignatureRuntimeException("Champ utilisateur invalide : " + violation.getPropertyPath() + " - " + violation.getMessage());
    }

    private Integer getInvalidValueLength(ConstraintViolation<User> violation) {
        Object invalidValue = violation.getInvalidValue();
        if (invalidValue instanceof String value) {
            return value.length();
        }
        return null;
    }

    public List<String> getAllRoles() {
        List<String> roles = new ArrayList<>(userRepository.getAllRoles());
        for(String role : webSecurityProperties.getMappingGroupsRoles().values()){
            if(!roles.contains(role)) {
                roles.add(role);
            }
        }
        if(ldapGroupService != null && StringUtils.hasText(webSecurityProperties.getGroupToRoleFilterPattern())) {
            List<String> groupsNames = ldapGroupService.getAllPrefixGroups(webSecurityProperties.getGroupToRoleFilterPattern());
            for (String groupName : groupsNames) {
                Pattern pattern = Pattern.compile(webSecurityProperties.getGroupToRoleFilterPattern());
                Matcher matcher = pattern.matcher(groupName);
                if(matcher.find()) {
                    String roleName = "ROLE_" + matcher.group(1).toUpperCase();
                    if (!roles.contains(roleName)) {
                        roles.add(roleName);
                    }
                }
            }
        }
        return roles.stream().sorted(Comparator.naturalOrder()).collect(Collectors.toList());
    }

    public List<User> getByManagersRoles(String role) {
        return userRepository.findByManagersRolesIn(Collections.singletonList(role));
    }

    public List<User> getByManagersRolesUsers() {
        return userRepository.findByManagersRolesNotNull();
    }

    @Transactional(readOnly = true)
    public Map<String, List<User>> getRoleManagersMap() {
        return groupRoleManagers(userRepository.findAllRoleManagers());
    }

    @Transactional(readOnly = true)
    public Map<String, List<User>> getRoleManagersMap(List<String> roles) {
        if (roles == null || roles.isEmpty()) {
            return new LinkedHashMap<>();
        }
        return groupRoleManagers(userRepository.findRoleManagersByRoles(roles));
    }

    private Map<String, List<User>> groupRoleManagers(List<RoleManagerProjectionDto> roleManagers) {
        return roleManagers.stream()
                .sorted(Comparator.comparing(RoleManagerProjectionDto::role)
                        .thenComparing(dto -> dto.user().getEmail(), Comparator.nullsLast(String::compareToIgnoreCase)))
                .collect(Collectors.groupingBy(
                RoleManagerProjectionDto::role,
                LinkedHashMap::new,
                Collectors.mapping(RoleManagerProjectionDto::user, Collectors.toList())
        ));
    }

    @Transactional
    public void updateReplaceUserBy(String eppn, String[] byEmail, String beginDate, String endDate) {
        User user = getByEppn(eppn);
        if(user != null ) {
            if(byEmail != null) {
                User byUser = getUserByEmail(byEmail[0]);
                Date beginDateDate = null;
                Date endDateDate = null;
                if (beginDate != null && endDate != null) {
                    try {
                        beginDateDate = new SimpleDateFormat(DATE_PATTERN).parse(beginDate);
                        endDateDate = new SimpleDateFormat(DATE_PATTERN).parse(endDate);
                    } catch (ParseException e) {
                        logger.error("error on parsing dates");
                    }
                }
                user.setReplaceByUser(byUser);
                user.setReplaceBeginDate(beginDateDate);
                user.setReplaceEndDate(endDateDate);
            } else {
                user.setReplaceByUser(null);
                user.setReplaceBeginDate(null);
                user.setReplaceEndDate(null);
            }
        }
    }

    @Transactional
    public String tryGetEppnFromLdap(Authentication auth) {
        String eppn = null;
        if(ldapPersonLightService != null) {
            List<PersonLightLdap> personLdaps = ldapPersonLightService.getPersonLdapLight(auth.getName());
            if(personLdaps.size() == 1) {
                eppn = personLdaps.get(0).getEduPersonPrincipalName();
            } else {
                if (personLdaps.size() == 0) {
                    logger.debug("no result on ldap search for " + auth.getName());
                } else {
                    logger.debug("more than one result on ldap search for " + auth.getName());
                }
            }
        }
        if (!StringUtils.hasText(eppn)) {
            User user = getByEppn(auth.getName());
            if(user != null) {
                eppn = user.getEppn();
            } else {
                logger.debug("eppn not found for " + auth.getName());
                eppn = buildEppn(auth.getName());
            }
        } else {
            logger.debug("eppn found " + eppn);
        }
        return eppn;
    }

    @Transactional(readOnly = true)
    public String getFavoriteSignRequestParamsJson(String userEppn) throws JsonProcessingException {
        User user = getByEppn(userEppn);
        if (Boolean.FALSE.equals(globalProperties.getEnableFavoriteSignRequestParams())) {
            return objectMapper.writer().writeValueAsString(null);
        }
        return objectMapper.writer().writeValueAsString(user.getFavoriteSignRequestParams());
    }

    @Transactional
    public InputStream getDefaultImage(String eppn) throws IOException {
        User user = getByEppn(eppn);
        return fileService.getDefaultImage(user.getName(), user.getFirstname(), user.getEmail(), false);
    }

    @Transactional
    public InputStream getFavoriteImage(String eppn) throws IOException {
        User user = getByEppn(eppn);
        int defaultSignImageNumber = normalizeDefaultSignImageNumber(user, user.getDefaultSignImageNumber());
        if(defaultSignImageNumber == DEFAULT_GENERATED_SIGN_IMAGE_NUMBER) {
            return getDefaultImage(eppn);
        } else if (defaultSignImageNumber == DEFAULT_PARAPHE_SIGN_IMAGE_NUMBER) {
            return getDefaultParaphe(eppn);
        }
        return user.getSignImages().get(defaultSignImageNumber).getInputStream();
    }

    @Transactional
    public String getDefaultImage64(String eppn) throws IOException {
        return fileService.getBase64Image(getDefaultImage(eppn), "default");
    }

    @Transactional
    public String getFavoriteImage64(String eppn) throws IOException {
        return fileService.getBase64Image(getFavoriteImage(eppn), "default");
    }

    @Transactional
    public InputStream getDefaultParaphe(String eppn) throws IOException {
        User user = getByEppn(eppn);
        return fileService.getDefaultParaphe(user.getName(), user.getFirstname(), user.getEmail(), false);
    }

    @Transactional
    public List<String> getManagersRoles(String authUserEppn) {
        return userRepository.findManagersRolesByEppn(authUserEppn).stream()
                .sorted(Comparator.naturalOrder())
                .toList();
    }

    @Transactional(readOnly = true)
    public boolean canManageRole(String userEppn, String managerRole) {
        return StringUtils.hasText(userEppn)
                && StringUtils.hasText(managerRole)
                && userRepository.findManagersRolesByEppn(userEppn).contains(managerRole);
    }

    @Transactional
    public void anonymize(Long id) {
        User user = userRepository.findById(id).orElseThrow();
        List<User> users = userRepository.findByReplaceByUser(user);
        for(User user1 : users) {
            user1.setReplaceByUser(user.getCurrentReplaceByUser());
        }
        user.setEppn("");
        user.setName("");
        user.setFirstname("");
        user.setEmail("");
        user.getSignImages().clear();
        user.setKeystore(null);
        user.setPhone("");
        user.getTransmittedSignRequestIds().clear();
        user.getRoles().clear();
    }

    @Transactional
    public void parseRoles(String userEppn, GlobalProperties myGlobalProperties) {
        User user = getByEppn(userEppn);
        try {
            Set<String> roles = user.getRoles();
            if(!Collections.disjoint(roles, globalProperties.getHideSendSignExceptRoles()))
                myGlobalProperties.setHideSendSignRequest(!Boolean.TRUE.equals(globalProperties.getHideSendSignRequest()));
            if(!Collections.disjoint(roles, globalProperties.getHideWizardExceptRoles()))
                myGlobalProperties.setHideWizard(!Boolean.TRUE.equals(globalProperties.getHideWizard()));
            if(!Collections.disjoint(roles, globalProperties.getHideAutoSignExceptRoles()))
                myGlobalProperties.setHideAutoSign(!Boolean.TRUE.equals(globalProperties.getHideAutoSign()));

            if(roles.contains("ROLE_CREATE_SIGNREQUEST")) {
                myGlobalProperties.setHideSendSignRequest(false);
            }
            if(roles.contains("ROLE_CREATE_WIZARD")) {
                myGlobalProperties.setHideWizard(false);
            }
            if(roles.contains("ROLE_CREATE_AUTOSIGN")) {
                myGlobalProperties.setHideAutoSign(false);
            }
            if(roles.contains("ROLE_NO_CREATE_SIGNREQUEST")) {
                myGlobalProperties.setHideSendSignRequest(true);
            }
            if(roles.contains("ROLE_NO_CREATE_WIZARD")) {
                myGlobalProperties.setHideWizard(true);
            }
            if(roles.contains("ROLE_NO_CREATE_AUTOSIGN")) {
                myGlobalProperties.setHideAutoSign(true);
            }
        } catch(LazyInitializationException e) {
            logger.error("enable to find roles", e);
        }
    }

    @Transactional
    public void delete(Long id) {
        User user = userRepository.findById(id).orElseThrow();
        userRepository.delete(user);
    }

    @Transactional(readOnly = true)
    public Set<String> getRoles(String userEppn) {
        return userRepository.findRolesByEppn(userEppn);
    }

    @Transactional
    public void removeKeystore(String authUserEppn) {
        User authUser = getByEppn(authUserEppn);
        authUser.setKeystore(null);
    }

    @Transactional
    public void createRole(String role, List<String> rolesManagers) {
        if(rolesManagers != null) {
            for (String mail : rolesManagers) {
                User user = getUserByEmail(mail);
                user.getManagersRoles().add(role);
            }
        } else {
            for (User user : getByManagersRoles(role)) {
                user.getManagersRoles().remove(role);
            }
        }
    }

    @Transactional
    public void updateRole(String role, List<String> rolesManagers, String authUserEppn) {
        if(rolesManagers != null) {
            for (User user : getByManagersRoles(role)) {
                if (!rolesManagers.contains(user.getEmail()) && !user.getEppn().equals(authUserEppn)) {
                    user.getManagersRoles().remove(role);
                }
            }
            for (String mail : rolesManagers) {
                User user = getUserByEmail(mail);
                user.getManagersRoles().add(role);
            }
        }
    }

    @Transactional
    public void deleteRole(String role) {
        for (User user : getByManagersRoles(role)) {
            user.getManagersRoles().remove(role);
        }
    }

    @Transactional
    public void renewToken(String userEppn) {
        User user = getByEppn(userEppn);
        user.setAccessToken(UUID.randomUUID().toString());
        validateUserForPersistence(user, "renewToken");
    }

    @Transactional
    public List<SignRequestParams> getSignRequestParamsesFromJson(String signRequestParamsJsonString, String userEppn) {
        User user = getByEppn(userEppn);
        List<SignRequestParams> signRequestParamses = new ArrayList<>();
        try {
            signRequestParamses = new LinkedList<>(
                    Arrays.asList(objectMapper.readValue(signRequestParamsJsonString, SignRequestParams[].class))
            );
            for (SignRequestParams signRequestParams : signRequestParamses) {
                if(signRequestParams.getRecipient() == null && signRequestParams.getRecipientId() != null) {
                    signRequestParams.setRecipient(recipientRepository.findById(signRequestParams.getRecipientId()).orElse(null));
                }
                if(signRequestParams.getImageBase64() != null) {
                    try {
                        user.getSignImages().add(documentService.createDocument(fileService.base64Transparence(signRequestParams.getImageBase64()), user, user.getEppn() + "_sign.png", "image/png"));
                        signRequestParams.setSignImageNumber(user.getSignImages().size() - 1);
                    } catch (IOException e) {
                        logger.error("error on create sign image", e);
                    }
                }
            }
        } catch (JsonProcessingException e) {
            logger.warn("no signRequestParams returned", e);
        }
        return signRequestParamses;
    }

    @Transactional
    public List<SignRequestParamsWsDto> getSignRequestParamsWsDtosFromJson(String signRequestParamsJsonString, String userEppn) {
        User user = getByEppn(userEppn);
        List<SignRequestParamsWsDto> signRequestParamseWsDtos = new ArrayList<>();
        try {
            signRequestParamseWsDtos = Arrays.asList(objectMapper.readValue(signRequestParamsJsonString, SignRequestParamsWsDto[].class));
            for (SignRequestParamsWsDto signRequestParamsWsDto : signRequestParamseWsDtos) {
                if(signRequestParamsWsDto.getImageBase64() != null) {
                    try {
                        user.getSignImages().add(documentService.createDocument(fileService.base64Transparence(signRequestParamsWsDto.getImageBase64()), user, user.getEppn() + "_sign.png", "image/png"));
                        signRequestParamsWsDto.setSignImageNumber(user.getSignImages().size() - 1);
                    } catch (IOException e) {
                        logger.error("error on create sign image", e);
                    }
                }
            }
        } catch (JsonProcessingException e) {
            logger.warn("no signRequestParams returned", e);
        }
        return signRequestParamseWsDtos;
    }

}
