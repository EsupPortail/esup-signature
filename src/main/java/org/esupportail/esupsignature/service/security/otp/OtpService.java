package org.esupportail.esupsignature.service.security.otp;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.bouncycastle.util.encoders.Hex;
import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.entity.Otp;
import org.esupportail.esupsignature.entity.Recipient;
import org.esupportail.esupsignature.entity.Workflow;
import org.esupportail.esupsignature.entity.enums.ExternalAuth;
import org.esupportail.esupsignature.repository.WorkflowRepository;
import org.esupportail.esupsignature.service.security.OidcOtpSecurityService;
import org.esupportail.esupsignature.entity.SignBook;
import org.esupportail.esupsignature.entity.User;
import org.esupportail.esupsignature.entity.enums.SignRequestStatus;
import org.esupportail.esupsignature.entity.enums.UserType;
import org.esupportail.esupsignature.exception.EsupSignatureMailException;
import org.esupportail.esupsignature.exception.EsupSignatureUserException;
import org.esupportail.esupsignature.repository.OtpRepository;
import org.esupportail.esupsignature.repository.SignBookRepository;
import org.esupportail.esupsignature.service.UserService;
import org.esupportail.esupsignature.service.interfaces.sms.SmsService;
import org.esupportail.esupsignature.service.interfaces.sms.impl.EmailSmsService;
import org.esupportail.esupsignature.service.mail.MailService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.lang.Nullable;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

@Service
public class OtpService {

    public static final String AUTHENTICATED_OTP_URL = "otp_authenticated_url";

    private static final Logger logger = LoggerFactory.getLogger(OtpService.class);

    private final SignBookRepository signBookRepository;
    private final OtpRepository otpRepository;
    private final MailService mailService;
    private final UserService userService;
    private final GlobalProperties globalProperties;
    private final SmsService smsService;
    private final EmailSmsService emailSmsService;
    private final MessageSource messageSource;

    private final List<OidcOtpSecurityService> oidcOtpSecurityServices;
    private final ObjectProvider<ClientRegistrationRepository> clientRegistrations;
    private final WorkflowRepository workflowRepository;

    public OtpService(SignBookRepository signBookRepository, OtpRepository otpRepository, MailService mailService, UserService userService, GlobalProperties globalProperties, @Nullable SmsService smsService, EmailSmsService emailSmsService, MessageSource messageSource,
                      List<OidcOtpSecurityService> oidcOtpSecurityServices,
                      ObjectProvider<ClientRegistrationRepository> clientRegistrations, WorkflowRepository workflowRepository) {
        this.signBookRepository = signBookRepository;
        this.otpRepository = otpRepository;
        this.mailService = mailService;
        this.userService = userService;
        this.globalProperties = globalProperties;
        this.smsService = smsService;
        this.emailSmsService = emailSmsService;
        this.messageSource = messageSource;
        this.oidcOtpSecurityServices = oidcOtpSecurityServices;
        this.clientRegistrations = clientRegistrations;
        this.workflowRepository = workflowRepository;
    }

    @Transactional
    public Otp generateOtpForSignRequest(Long id, Long extUserId, String phone, boolean signature) throws EsupSignatureMailException {
        return generateOtpForSignRequest(signBookRepository.findByIdForUpdate(id).orElseThrow(),
                extUserId, phone, signature, true, null);
    }

    @Transactional
    public void sendViewerNotifications(SignBook signBook, List<String> emails) {
        mailService.sendCCAlert(signBook, emails);
        sendExternalViewerOtps(signBook, emails);
    }

    @Transactional
    public void sendExternalViewerOtps(SignBook signBook, List<String> emails) {
        for (User viewer : signBook.getViewers()) {
            if (UserType.external.equals(viewer.getUserType())
                    && (emails == null || emails.stream().anyMatch(viewer.getEmail()::equalsIgnoreCase))) {
                generateOtpForSignRequest(signBook.getId(), viewer.getId(), null, false);
            }
        }
    }

    @Transactional(noRollbackFor = EsupSignatureMailException.class)
    public boolean sendViewerNotification(SignBook signBook, User viewer, String notification) {
        SignBook current = signBookRepository.findByIdForUpdate(signBook.getId()).orElseThrow();
        if (!current.getViewers().contains(viewer) || !UserType.external.equals(viewer.getUserType())) {
            return false;
        }
        return generateOtpForSignRequest(current, viewer.getId(), null, false, true, null, notification) != null;
    }

    @Transactional
    public void sendRefusedNotifications(SignBook signBook, String comment, String userEppn) {
        if (mailService.sendRefusedMail(signBook, comment, userEppn)) {
            String notification = "refused";
            if (signBook.getStatus() == SignRequestStatus.expired) {
                notification = "expired";
            }
            for (User viewer : signBook.getViewers()) {
                if (UserType.external.equals(viewer.getUserType())) {
                    sendViewerNotification(signBook, viewer, notification);
                }
            }
        }
    }

    @Transactional
    public Otp generateOtpForReplay(Long id, Long extUserId, String phone) throws EsupSignatureMailException {
        SignBook signBook = signBookRepository.findByIdForUpdate(id).orElseThrow();
        if (signBook.hasSignedRecipient(extUserId)) {
            return null;
        }
        return generateOtpForSignRequest(signBook, extUserId, phone, true, false, null);
    }

    @Transactional
    public Otp resendOtp(Long id, Long userId, String phone, boolean signature, String selection) {
        SignBook signBook = signBookRepository.findByIdForUpdate(id).orElseThrow();
        if (selection != null) {
            validateExternalAuths(signBook, selection);
        }
        boolean eligible;
        if (signature) {
            eligible = SignRequestStatus.pending.equals(signBook.getStatus()) && signBook.getLiveWorkflow() != null
                    && signBook.getLiveWorkflow().getCurrentStep() != null
                    && !signBook.hasSignedRecipient(userId)
                    && signBook.getLiveWorkflow().getCurrentStep().getRecipients().stream()
                    .anyMatch(recipient -> !Boolean.TRUE.equals(recipient.getSigned()) && recipient.getUser() != null
                            && userId.equals(recipient.getUser().getId()));
        } else {
            eligible = signBook.getTeam().stream().anyMatch(member -> userId.equals(member.getId()));
        }
        if (!eligible) {
            return null;
        }
        return generateOtpForSignRequest(signBook, userId, phone, signature, true, selection);
    }

    @Transactional(readOnly = true)
    public boolean isRenewalBlocked(Otp otp) {
        if (otp == null || otp.getUrlId() == null) {
            return true;
        }
        Otp current = otpRepository.findByUrlId(otp.getUrlId());
        return isCurrentOtpRenewalBlocked(current);
    }

    @Transactional(readOnly = true)
    public boolean hasLostAccess(String urlId) {
        return hasLostAccess(otpRepository.findByUrlId(urlId));
    }

    private boolean hasLostAccess(Otp otp) {
        return otp != null && otp.getSignBook() != null && otp.getUser() != null
                && !otp.getSignBook().getTeam().contains(otp.getUser())
                && !otp.getSignBook().getViewers().contains(otp.getUser());
    }

    private boolean isCurrentOtpRenewalBlocked(Otp otp) {
        if (otp == null || otp.isRevoked() || hasLostAccess(otp) || otp.getSignBook() == null
                || Boolean.TRUE.equals(otp.getSignBook().getDeleted()) || otp.getUser() == null) {
            return true;
        }
        return otp.isSignature() && otp.getSignBook().hasSignedRecipient(otp.getUser().getId());
    }

    @Transactional
    public Otp renewOtp(Otp previousOtp) {
        if (previousOtp == null || previousOtp.getUrlId() == null) {
            return null;
        }
        Otp current = otpRepository.findByUrlId(previousOtp.getUrlId());
        if (current == null || current.getSignBook() == null) {
            return null;
        }
        SignBook signBook = signBookRepository.findByIdForUpdate(current.getSignBook().getId()).orElse(null);
        if (signBook == null) {
            return null;
        }
        current = otpRepository.findByUrlIdForUpdate(previousOtp.getUrlId());
        if (isCurrentOtpRenewalBlocked(current)
                || hasNewerOtp(current, signBook)) {
            return null;
        }
        return generateOtpForSignRequest(signBook, current.getUser().getId(), current.getPhoneNumber(),
                current.isSignature(), true, current.getAllowedExternalAuths());
    }

    private boolean hasNewerOtp(Otp current, SignBook signBook) {
        boolean observer = signBook.getViewers().contains(current.getUser());
        return otpRepository.findByUserAndSignBook(current.getUser(), signBook).stream()
                .anyMatch(otp -> otp.getId() > current.getId()
                        && (!observer || otp.isSignature().equals(current.isSignature())));
    }

    @Transactional
    public Otp generateOtpForRecipient(Long id, Recipient recipient, String phone) {
        return generateOtpForSignRequest(signBookRepository.findByIdForUpdate(id).orElseThrow(),
                recipient.getUser().getId(), phone, true, true, recipient.getAllowedExternalAuths());
    }

    private Otp generateOtpForSignRequest(SignBook signBook, Long extUserId, String phone, boolean signature, boolean sendMail, String allowedExternalAuths) throws EsupSignatureMailException {
        return generateOtpForSignRequest(signBook, extUserId, phone, signature, sendMail, allowedExternalAuths, null);
    }

    private Otp generateOtpForSignRequest(SignBook signBook, Long extUserId, String phone, boolean signature,
                                          boolean sendMail, String allowedExternalAuths, String notification) {
        User extUser = userService.getById(extUserId);
        if(extUser.getUserType().equals(UserType.external)) {
            boolean observerConsultation = !signature && signBook.getViewers().contains(extUser)
                    && (signBook.getStatus() == SignRequestStatus.refused || signBook.getStatus() == SignRequestStatus.expired
                    || signBook.getStatus() == SignRequestStatus.archived || signBook.getStatus() == SignRequestStatus.cleaned);
            if (!signBook.getStatus().equals(SignRequestStatus.pending) && !signBook.getStatus().equals(SignRequestStatus.completed)
                    && !signBook.getStatus().equals(SignRequestStatus.exported) && !observerConsultation) {
                return null;
            }
            List<Otp> previousOtps = otpRepository.findByUserAndSignBook(extUser, signBook);
            if (allowedExternalAuths == null) {
                allowedExternalAuths = latestExternalAuths(previousOtps, signature);
            }
            if (allowedExternalAuths == null && signature && signBook.getLiveWorkflow() != null
                    && signBook.getLiveWorkflow().getCurrentStep() != null) {
                allowedExternalAuths = signBook.getLiveWorkflow().getCurrentStep().getRecipients().stream()
                        .filter(recipient -> extUserId.equals(recipient.getUser().getId()))
                        .map(Recipient::getAllowedExternalAuths)
                        .filter(selection -> selection != null)
                        .findFirst().orElse(null);
            }
            Otp otp = new Otp();
            otp.setAllowedExternalAuths(allowedExternalAuths);
            otp.setCreateDate(new Date());
            otp.captureAccessPolicy(globalProperties.getOtpValidity(), globalProperties.getSmsRequired(),
                    globalProperties.getUserCanChangePhone());
            if(StringUtils.hasText(phone) && !phone.matches("\\*+\\d{4}$")) {
                otp.setPhoneNumber(phone);
            } else {
                otp.setPhoneNumber(extUser.getPhone());
            }
            otp.setUser(extUser);
            otp.setSignature(signature);
            otp.setSignBook(signBook);
            otp.setForceSms(extUser.getForceSms() != null && extUser.getForceSms());
            String urlId = UUID.randomUUID().toString();
            otp.setUrlId(urlId);
            if (notification != null && !mailService.sendOtp(otp, signBook, false, notification)) {
                return null;
            }
            signBook.setLastOtp(urlId);
            for (Otp previousOtp : previousOtps) {
                if (!signBook.getViewers().contains(extUser) || previousOtp.isSignature().equals(signature)) {
                    previousOtp.setRevoked(true);
                    previousOtp.setPassword(null);
                    previousOtp.setSmsSended(false);
                    previousOtp.setTries(getMaxTries(previousOtp));
                }
            }
            if(StringUtils.hasText(phone)) {
                userService.updatePhone(extUser.getEppn(), phone);
            }
            otpRepository.save(otp);
            if (sendMail && notification == null) {
                mailService.sendOtp(otp, signBook, signature);
            }
            logger.info("new url for otp : " + urlId);
            return otp;
        } else {
            return null;
        }
    }

    private String latestExternalAuths(List<Otp> previousOtps, boolean signature) {
        return previousOtps.stream()
                .filter(otp -> otp.isSignature() == signature)
                .max(Comparator.comparing(Otp::getId))
                .map(Otp::getAllowedExternalAuths)
                .orElse(null);
    }

    @Transactional(readOnly = true)
    public List<String> selectedExternalAuths(Long signBookId, Long userId, boolean signature) {
        SignBook signBook = signBookRepository.findById(signBookId).orElseThrow();
        User user = userService.getById(userId);
        String selection = latestExternalAuths(otpRepository.findByUserAndSignBook(user, signBook), signature);
        if (selection == null) {
            return List.of();
        }
        return List.of(selection.split(","));
    }

    @Transactional(readOnly = true)
    public List<ExternalAuth> externalAuthOptions(Long signBookId) {
        return availableExternalAuths(workflow(signBookRepository.findById(signBookId).orElseThrow()));
    }

    @Transactional(readOnly = true)
    public List<ExternalAuth> workflowExternalAuthOptions(Long workflowId) {
        Workflow workflow = null;
        if (workflowId != null) {
            workflow = workflowRepository.findById(workflowId).orElse(null);
        }
        return availableExternalAuths(workflow);
    }

    private Workflow workflow(SignBook signBook) {
        if (signBook.getLiveWorkflow() != null) {
            return signBook.getLiveWorkflow().getWorkflow();
        }
        return null;
    }

    private List<ExternalAuth> availableExternalAuths(Workflow workflow) {
        List<ExternalAuth> available = new ArrayList<>();
        available.add(ExternalAuth.sms);
        ClientRegistrationRepository registrations = clientRegistrations.getIfAvailable();
        if (registrations != null) {
            oidcOtpSecurityServices.stream()
                    .filter(service -> registrations.findByRegistrationId(service.getCode()) != null)
                    .map(OidcOtpSecurityService::getExternalAuth)
                    .filter(mode -> workflow == null || workflow.getExternalAuths() == null || workflow.getExternalAuths().isEmpty()
                            || workflow.getExternalAuths().contains(mode))
                    .distinct()
                    .forEach(available::add);
        }
        return available;
    }

    public void validateExternalAuths(SignBook signBook, String selection) {
        if (selection != null) {
            List<String> available = availableExternalAuths(workflow(signBook)).stream().map(Enum::name).toList();
            List<String> selected = List.of(selection.split(",", -1));
            if (selected.size() > available.size() || selected.stream().distinct().count() != selected.size()
                    || !available.containsAll(selected)) {
                throw new EsupSignatureUserException(message("otp.methods.invalid"));
            }
        }
    }

    @Transactional(readOnly = true)
    public boolean isAuthenticatedLinkAllowed(String urlId, Long signBookId, boolean signature) {
        Otp otp = otpRepository.findByUrlId(urlId);
        return otp != null && !otp.isRevoked() && !hasLostAccess(otp) && signBookId.equals(otp.getSignBook().getId())
                && (!signature || otp.isSignature());
    }

    @Transactional(readOnly = true)
    public boolean isOidcAllowed(String urlId, ExternalAuth externalAuth) {
        Otp otp = otpRepository.findByUrlId(urlId);
        return isOtpValid(otp) && otp.allowsExternalAuth(externalAuth)
                && availableExternalAuths(workflow(otp.getSignBook())).contains(externalAuth)
                && (!otp.isSignature() || SignRequestStatus.pending.equals(otp.getSignBook().getStatus()));
    }

    @Transactional
    public Otp getAndCheckOtpFromDatabase(String urlId){
        Otp otp = otpRepository.findByUrlId(urlId);
        if (isOtpValid(otp) && otp.getSignBook() != null && !Boolean.TRUE.equals(otp.getSignBook().getDeleted())) {
            if (otp.getSignBook().getLiveWorkflow().getWorkflow() != null && StringUtils.hasText(otp.getSignBook().getLiveWorkflow().getWorkflow().getMailFrom())) {
                otp.setMailFrom(otp.getSignBook().getLiveWorkflow().getWorkflow().getMailFrom());
            } else {
                otp.setMailFrom(globalProperties.getApplicationEmail());
            }
            return otp;
        }
        return null;
    }

    public Otp getOtpFromDatabase(String urlId){
        try{
            return otpRepository.findByUrlId(urlId);
        }catch (Exception e){
            logger.warn("error on get otp : " + e.getMessage());
        }
        return null;
    }

    public boolean isSmsRequired(Otp otp) {
        return otp.requiresSms(globalProperties.getSmsRequired());
    }

    public String getDeliveryChannel(Otp otp) {
        if (!isSmsRequired(otp)) {
            return "EMAIL";
        }
        return smsService != null && !"EMAIL".equals(smsService.getName()) ? smsService.getName() : "SMS";
    }

    @Transactional
    public boolean sendOtpCode(String urlId, String phone) {
        Otp otp = otpRepository.findByUrlIdForUpdate(urlId);
        if (!isOtpValid(otp) || !otp.allowsExternalAuth(ExternalAuth.sms)) {
            throw new EsupSignatureUserException(message("otp.pin.unavailable"));
        }
        SmsService deliveryService;
        if (isSmsRequired(otp)) {
            deliveryService = smsService;
        } else {
            deliveryService = emailSmsService;
        }
        if (deliveryService == null || (isSmsRequired(otp) && "EMAIL".equals(deliveryService.getName()))) {
            throw new EsupSignatureUserException(message("otp.config.smsRequired"));
        }
        if (otp.getSmsSended() && StringUtils.hasText(otp.getPassword())) {
            return false;
        }
        String password = randomOtpPassword();
        String prefix = password.substring(0, 3);
        String code = prefix + " - " + password.substring(3);
        String deliveryMessage = code;
        if (isSmsRequired(otp)) {
            deliveryMessage = messageSource.getMessage("otp.pin.smsBody", new Object[]{code}, LocaleContextHolder.getLocale());
        }
        deliveryService.sendSms(otp.getUser().getEmail(), phone, deliveryMessage);
        otp.setPassword(prefix + ":" + hashPassword(password));
        otp.setPhoneNumber(phone);
        otp.setSmsSended(true);
        return true;
    }

    @Transactional
    public Boolean checkOtp(String urlId, String password) {
        Otp otp = otpRepository.findByUrlIdForUpdate(urlId);
        if (!isOtpValid(otp) || !otp.allowsExternalAuth(ExternalAuth.sms)) {
            return null;
        }
        if (!otp.getSmsSended() || !StringUtils.hasText(otp.getPassword())
                || (isSmsRequired(otp) && (!StringUtils.hasText(otp.getPhoneNumber())
                || smsService == null || "EMAIL".equals(smsService.getName())))) {
            return false;
        }
        String expectedHash = otp.getPassword();
        String candidate = password;
        String prefix = getPinPrefix(otp);
        if (prefix != null) {
            expectedHash = expectedHash.substring(4);
            candidate = prefix + password;
        }
        if (password != null && password.matches("[0-9]{6}")
                && MessageDigest.isEqual(expectedHash.getBytes(StandardCharsets.UTF_8),
                hashPassword(candidate).getBytes(StandardCharsets.UTF_8))) {
            otp.setPassword(null);
            otp.setSmsSended(false);
            return true;
        }
        otp.setTries(otp.getTries() + 1);
        if (otp.getTries() >= getMaxTries(otp)) {
            otp.setPassword(null);
            otp.setSmsSended(false);
            return null;
        }
        return false;
    }

    private boolean isOtpValid(Otp otp) {
        if (otp == null || otp.isRevoked() || hasLostAccess(otp) || otp.getCreateDate() == null || otp.getTries() >= getMaxTries(otp)) {
            return false;
        }
        return otp.expirationDate(globalProperties.getOtpValidity()).after(new Date());
    }

    private int getMaxTries(Otp otp) {
        return otp.isSignature() ? globalProperties.getNbSignOtpTries() : globalProperties.getNbViewOtpTries();
    }

    private String message(String key) {
        return messageSource.getMessage(key, null, LocaleContextHolder.getLocale());
    }

    public String getPinPrefix(Otp otp) {
        if (otp.getSmsSended() && otp.getPassword() != null && otp.getPassword().matches("[0-9]{3}:[0-9a-f]{64}")) {
            return otp.getPassword().substring(0, 3);
        }
        return null;
    }

    private String randomOtpPassword() {
        SecureRandom random = new SecureRandom();
        int otp = random.nextInt(1_000_000_000);
        return String.format(Locale.ROOT, "%09d", otp);
    }

    private String hashPassword(String password) {
        MessageDigest digest = null;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            logger.error(e.getMessage());
        }
        byte[] hash = digest.digest(password.getBytes(StandardCharsets.UTF_8));
        return new String(Hex.encode(hash));
    }

    /**
     * Nettoie les OTP (One-Time Passwords) terminés, expirés ou associés à des demandes supprimées, refusées ou exportées.
     *
     * Cette méthode effectue les opérations suivantes :
     * - Récupère tous les OTP associés à des demandes avec un état "SignRequestStatus.deleted", "SignRequestStatus.refused" ou "SignRequestStatus.exported".
     * - Ajoute les OTP associés à des demandes terminées si la date de fin de leur demande est antérieure à 30 jours par rapport à la date actuelle.
     * - Supprime ces OTP des données persistantes via le référentiel `otpRepository`.
     */
    @Transactional
    public void cleanEndedOtp(){
        List<Otp> toCleanOtps = otpRepository.findBySignBookDeleted(true);
        toCleanOtps.addAll(otpRepository.findBySignBookStatus(SignRequestStatus.refused));
        toCleanOtps.addAll(otpRepository.findBySignBookStatus(SignRequestStatus.expired));
        toCleanOtps.addAll(otpRepository.findBySignBookStatus(SignRequestStatus.exported));
        List<Otp> completedOtps = otpRepository.findBySignBookStatus(SignRequestStatus.completed);
        for(Otp completedOtp : completedOtps) {
            if(completedOtp.getSignBook().getEndDate() != null && completedOtp.getSignBook().getEndDate().before(new Date(System.currentTimeMillis() - 30L * 24 * 60 * 60 * 1000))) {
                toCleanOtps.add(completedOtp);
            }
        }
        logger.debug(toCleanOtps.size() + " otps to clean");
        for(Otp otp : toCleanOtps) {
            otpRepository.delete(otp);
        }
    }

    @Transactional
    public void deleteOtp(Long signbookId, User user) {
        SignBook signBook = signBookRepository.findById(signbookId).get();
        List<Otp> toCleanOtps = otpRepository.findByUserAndSignBook(user, signBook);
        for(Otp otp : toCleanOtps) {
            otpRepository.delete(otp);
        }
    }

}
