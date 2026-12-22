package org.esupportail.esupsignature.service.mail;

import org.esupportail.esupsignature.service.interfaces.fs.FsFile;
import jakarta.mail.Address;
import jakarta.mail.Message;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.util.ByteArrayDataSource;
import org.apache.commons.io.IOUtils;
import org.apache.commons.lang3.BooleanUtils;
import org.apache.commons.lang3.StringUtils;
import org.eclipse.angus.mail.smtp.SMTPAddressFailedException;
import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.config.mail.MailConfig;
import org.esupportail.esupsignature.entity.*;
import org.esupportail.esupsignature.entity.enums.ActionType;
import org.esupportail.esupsignature.entity.enums.EmailAlertFrequency;
import org.esupportail.esupsignature.entity.enums.SignRequestStatus;
import org.esupportail.esupsignature.entity.enums.ShareType;
import org.esupportail.esupsignature.entity.enums.UserType;
import org.esupportail.esupsignature.exception.EsupSignatureMailException;
import org.esupportail.esupsignature.repository.SignBookRepository;
import org.esupportail.esupsignature.service.ReportService;
import org.esupportail.esupsignature.service.UserService;
import org.esupportail.esupsignature.service.UserShareService;
import org.esupportail.esupsignature.service.ldap.entry.OrganizationalUnitLdap;
import org.esupportail.esupsignature.service.ldap.entry.PersonLdap;
import org.esupportail.esupsignature.service.utils.file.NamingTemplate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.MessageSource;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.lang.Nullable;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;
import org.springframework.util.FileCopyUtils;
import org.thymeleaf.TemplateEngine;
import org.thymeleaf.context.Context;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.util.*;
import java.util.List;

import static java.nio.charset.StandardCharsets.UTF_8;

@Service
public class MailService {

    private static final Logger logger = LoggerFactory.getLogger(MailService.class);

    private final GlobalProperties globalProperties;
    private final MailConfig mailConfig;
    private final JavaMailSenderImpl mailSender;
    private final TemplateEngine templateEngine;
    private final UserService userService;
    private final MessageSource messageSource;
    private final UserShareService userShareService;
    private final ReportService reportService;
    private final SignBookRepository signBookRepository;

//    private final CertificatService certificatService;

    public MailService(GlobalProperties globalProperties, @Nullable MailConfig mailConfig, @Nullable JavaMailSenderImpl mailSender, TemplateEngine templateEngine, UserService userService, MessageSource messageSource, UserShareService userShareService, ReportService reportService, SignBookRepository signBookRepository) {
        this.globalProperties = globalProperties;
        this.mailConfig = mailConfig;
        this.mailSender = mailSender;
        this.templateEngine = templateEngine;
        this.userService = userService;
        this.messageSource = messageSource;
        this.userShareService = userShareService;
        this.reportService = reportService;
        this.signBookRepository = signBookRepository;
    }

    private MailMessages mailMessages(Context context) {
        return (MailMessages) context.getVariable("mailMessages");
    }

    private Context mailContext(User user) {
        Context context = new Context(globalProperties.getDefaultLanguage());
        setMailContextVariables(context, null, null, user);
        return context;
    }

    private void setMailContextVariables(Context context, SignBook signBook, SignRequest signRequest, User user) {
        String navbarBackground = "#ffffff";
        if (Boolean.TRUE.equals(globalProperties.getNavbarDark())) {
            navbarBackground = "#212529";
        }
        context.setVariable("navbarBackground", navbarBackground);
        NamingTemplate namingTemplate = new NamingTemplate(signBook, signRequest, user, () -> {
            if (signBook != null && signBook.getLiveWorkflow() != null) {
                return NamingTemplate.workflowOrder(signBookRepository, signBook.getLiveWorkflow().getWorkflow());
            }
            return 0;
        });
        context.setVariable("mailMessages", new MailMessages(messageSource, context.getLocale(), namingTemplate));
    }

    public void sendEmailAlerts(SignBook signBook, String userEppn, Data data, boolean forceSend) throws EsupSignatureMailException {
        for (Recipient recipient : signBook.getLiveWorkflow().getCurrentStep().getRecipients()) {
            User recipientUser = recipient.getUser();
            if (!UserType.external.equals(recipientUser.getUserType())
                    && (!recipientUser.getEppn().equals(userEppn) || forceSend)
                    && isImmediateEmailAlert(recipientUser)) {
                sendSignRequestAlert(recipientUser, signBook);
            }
            sendSignRequestAlertsShare(signBook, recipientUser, data);
        }
    }

    private boolean isImmediateEmailAlert(User user) {
        return user.getEmailAlertFrequency() == null || EmailAlertFrequency.immediately.equals(user.getEmailAlertFrequency());
    }

    public void sendSignRequestAlertsShare(SignBook signBook, User recipientUser, Data data) throws EsupSignatureMailException {
        Workflow workflow = signBook.getLiveWorkflow().getWorkflow();
        Map<String, UserShare> toShareEmails = new HashMap<>();
        Map<String, User> toShareUsers = new LinkedHashMap<>();
        for (UserShare userShare : userShareService.getUserSharesByUser(recipientUser.getEppn())) {
            if (userShareService.checkUserShareDate(userShare) && userShare.getShareTypes().contains(ShareType.sign) &&
                ((data != null && data.getForm() != null && userShare.getForm() != null && data.getForm().getId().equals(userShare.getForm().getId()))
                || (workflow != null && userShare.getWorkflow() != null &&  workflow.getId().equals(userShare.getWorkflow().getId()))
                || (userShare.getAllSignRequests() && BooleanUtils.isTrue(userShare.getForceTransmitEmails())))) {
                for (User toUser : userShare.getToUsers()) {
                    if (!UserType.external.equals(toUser.getUserType()) && isImmediateEmailAlert(toUser)) {
                        toShareEmails.put(toUser.getEmail(), userShare);
                        toShareUsers.put(toUser.getEmail(), toUser);
                    }
                }
            }
        }
        if(!toShareEmails.isEmpty()) {
            boolean sent = sendSignRequestAlertShare(new ArrayList<>(toShareEmails.keySet()), recipientUser, toShareEmails.values().stream().toList().get(0), signBook);
            if (sent) {
                toShareUsers.values().forEach(user -> markSignRequestsTransmitted(user, signBook));
            }
        }
    }

    private boolean sendSignRequestAlertShare(List<String> recipientsEmails, User recipientUser, UserShare userShare, SignBook signBook) {
        if (!checkMailSender()) {
            return false;
        }
        final Context ctx = new Context(globalProperties.getDefaultLanguage());

        PersonLdap personLdap = userService.findPersonLdapByUser(signBook.getCreateBy());
        if(personLdap != null) {
            OrganizationalUnitLdap organizationalUnitLdap = userService.findOrganizationalUnitLdapByPersonLdap(personLdap);
            ctx.setVariable("organizationalUnitLdap", organizationalUnitLdap);
        }
        ctx.setVariable("recipientUser", recipientUser);
        ctx.setVariable("userShare", userShare);
        ctx.setVariable("rootUrl", globalProperties.getRootUrl());
        setTemplate(ctx, signBook);
        try {
            MimeMessageHelper mimeMessage = new MimeMessageHelper(getMailSender().createMimeMessage(), true, "UTF-8");
            String htmlContent = renderMail("mail/email-alert-share.html", ctx, recipientsEmails);
            mimeMessage.setText(htmlContent, true);
            mimeMessage.setSubject(mailMessages(ctx).subject("email.share.subject", recipientUser.getFirstname(), recipientUser.getName()));
            mimeMessage.setTo(recipientsEmails.toArray(String[]::new));
            logger.info("send email alert for " + recipientsEmails.get(0));
            sendMail(mimeMessage, signBook.getLiveWorkflow().getWorkflow());
            signBook.setLastNotifDate(new Date());
            return true;
        } catch (Exception e) {
            logger.error("unable to send ALERT email share", e);
            throw new EsupSignatureMailException("Problème lors de l'envoi du mail delegation", e);
        }
    }

    public Set<String> sendCompletedMail(SignBook signBook, String userEppn) throws EsupSignatureMailException {
        User user = userService.getByEppn(userEppn);
        if (!checkMailSender()) {
            return null;
        }
        final Context ctx = new Context(globalProperties.getDefaultLanguage());
        setTemplate(ctx, signBook);
        ctx.setVariable("mailProgressStep", 3);
        Set<String> toEmails = new HashSet<>();
        if(!signBook.getCreateBy().getEppn().equals("system")) toEmails.add(signBook.getCreateBy().getEmail());
        toEmails.remove(user.getEmail());
        if(!toEmails.isEmpty()) {
            try {
                MimeMessageHelper mimeMessage = new MimeMessageHelper(getMailSender().createMimeMessage(), true, "UTF-8");
                String htmlContent = renderMail("mail/email-completed.html", ctx, signBook.getCreateBy());
                mimeMessage.setText(htmlContent, true);
                mimeMessage.setSubject(mailMessages(ctx).subject("email.completed.subject"));
                mimeMessage.setTo(toEmails.toArray(String[]::new));
                logger.info("send email completed to : " + StringUtils.join(toEmails.toArray(String[]::new), ";"));
                sendMail(mimeMessage, signBook.getLiveWorkflow().getWorkflow());
                return toEmails;
            } catch (MailSendException | MessagingException e) {
                logger.error("unable to send COMPLETE email", e);
                throw new EsupSignatureMailException("Problème lors de l'envoi du mail", e);
            } catch (IOException e) {
                throw new RuntimeException(e);
            }
        }
        return null;
    }

    public Set<User> getPostitRecipients(SignBook signBook, User senderUser, boolean sendToAll) {
        Set<String> toEmails = getPostitRecipientEmails(signBook, senderUser, sendToAll);
        Set<User> recipientUsers = new HashSet<>(signBook.getTeam());
        recipientUsers.add(signBook.getCreateBy());
        recipientUsers.removeIf(user -> !toEmails.contains(user.getEmail()));
        return recipientUsers;
    }

    public boolean sendDocumentMessages(SignRequest signRequest, User recipientUser, List<Comment> comments) throws EsupSignatureMailException {
        if (!checkMailSender()) {
            return false;
        }
        Context ctx = new Context(globalProperties.getDefaultLanguage());
        setTemplate(ctx, signRequest.getParentSignBook(), signRequest);
        ctx.setVariable("comments", comments);
        ctx.setVariable("signRequest", signRequest);
        ctx.setVariable("url", globalProperties.getRootUrl() + "/user/signrequests/" + signRequest.getId());
        try {
            MimeMessageHelper mimeMessage = new MimeMessageHelper(getMailSender().createMimeMessage(), true, "UTF-8");
            mimeMessage.setTo(recipientUser.getEmail());
            mimeMessage.setSubject(mailMessages(ctx).subject("documentMessages.email.subject"));
            mimeMessage.setText(renderMail("mail/email-postit.html", ctx, recipientUser), true);
            return sendMail(mimeMessage, signRequest.getParentSignBook().getLiveWorkflow().getWorkflow());
        } catch (MailSendException | MessagingException | IOException e) {
            throw new EsupSignatureMailException("Unable to send discussion notification", e);
        }
    }

    private Set<String> getPostitRecipientEmails(SignBook signBook, User sender, Boolean sendToAll) {
        Set<String> toEmails = new HashSet<>();
        User creator = signBook.getCreateBy();
        if (!UserType.external.equals(creator.getUserType()) && !creator.getEppn().equals("system")) {
            toEmails.add(creator.getEmail());
        }
        if (BooleanUtils.isTrue(sendToAll)) {
            String systemAddress = "system@" + globalProperties.getDomain();
            toEmails.addAll(signBook.getTeam().stream()
                    .filter(teamUser -> !UserType.external.equals(teamUser.getUserType()) || signBook.getViewers().contains(teamUser))
                    .map(User::getEmail)
                    .filter(email -> !email.equals(systemAddress) && !email.equals("system"))
                    .toList());
        }
        toEmails.remove(sender.getEmail());
        return toEmails;
    }

    public void sendCompletedCCMail(SignBook signBook, String userEppn, Set<String> toMails) throws EsupSignatureMailException {
        if (!checkMailSender()) {
            return;
        }
        User user = signBook.getCreateBy();
        final Context ctx = new Context(globalProperties.getDefaultLanguage());
        setTemplate(ctx, signBook);
        ctx.setVariable("mailProgressStep", 3);
        try {
            MimeMessageHelper mimeMessage = new MimeMessageHelper(getMailSender().createMimeMessage(), true, "UTF-8");
            mimeMessage.setSubject(mailMessages(ctx).subject("email.completedCc.subject"));
            if (!signBook.getTeam().isEmpty()) {
                List<String> recipients = signBook.getTeam().stream()
                        .filter(userTo -> !userTo.getUserType().equals(UserType.external)
                                && (toMails == null || !toMails.contains(userTo.getEmail()))
                                && !userTo.getUserType().equals(UserType.system) && !userTo.getEppn().equals(userEppn))
                        .map(User::getEmail).toList();
                mimeMessage.setTo(recipients.toArray(String[]::new));
                mimeMessage.setText(renderMail("mail/email-completed-cc.html", ctx, recipients), true);
                logger.debug("send email completes cc for " + user.getEppn());
                sendMail(mimeMessage, signBook.getLiveWorkflow().getWorkflow());
            } else {
                logger.debug("no viewers to send mail");
            }
        } catch (MailSendException | MessagingException e) {
            logger.error("unable to send email", e);
            throw new EsupSignatureMailException("Problème lors de l'envoi du mail", e);
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    public boolean sendRefusedMail(SignBook signBook, String comment, String userEppn) throws EsupSignatureMailException {
        if (!checkMailSender() || (signBook.getLiveWorkflow().getWorkflow() != null
                && Boolean.TRUE.equals(signBook.getLiveWorkflow().getWorkflow().getDisableEmailAlerts()))) {
            return false;
        }
        final Context ctx = new Context(globalProperties.getDefaultLanguage());
        ctx.setVariable("comment", comment);
        setTemplate(ctx, signBook);
        User user = userService.getByEppn(userEppn);
        ctx.setVariable("user", user);
        Set<String> toEmails = new HashSet<>();
        if(!signBook.getCreateBy().getEppn().equals("system")) toEmails.add(signBook.getCreateBy().getEmail());
        for (LiveWorkflowStep liveWorkflowStep : signBook.getLiveWorkflow().getLiveWorkflowSteps()) {
            for(User toUser : liveWorkflowStep.getUsers()) {
                if(!user.getEppn().equals(toUser.getEppn())) {
                    toEmails.add(toUser.getEmail());
                }
            }
            if(liveWorkflowStep.equals(signBook.getLiveWorkflow().getCurrentStep())) break;
        }
        if(toEmails.isEmpty()) return false;
        Set<String> internalViewers = new LinkedHashSet<>();
        Set<String> externalViewers = new LinkedHashSet<>();
        for (User viewer : signBook.getViewers()) {
            if (UserType.external.equals(viewer.getUserType())) {
                externalViewers.add(viewer.getEmail());
            } else {
                internalViewers.add(viewer.getEmail());
            }
        }
        toEmails.removeIf(email -> externalViewers.stream().anyMatch(email::equalsIgnoreCase));
        if (toEmails.isEmpty()) {
            toEmails.addAll(internalViewers);
            internalViewers.clear();
        }
        if (toEmails.isEmpty()) {
            // External observers receive individual OTP messages from OtpService.
            return !externalViewers.isEmpty();
        }
        try {
            MimeMessageHelper mimeMessage = new MimeMessageHelper(getMailSender().createMimeMessage(), true, "UTF-8");
            Set<String> recipients = new LinkedHashSet<>(toEmails);
            recipients.addAll(internalViewers);
            String htmlContent = renderMail("mail/email-refused.html", ctx, recipients);
            mimeMessage.setText(htmlContent, true);
            mimeMessage.setSubject(mailMessages(ctx).subject("email.request." + signBook.getStatus() + ".subject"));
            mimeMessage.setTo(toEmails.toArray(String[]::new));
            mimeMessage.setCc(internalViewers.toArray(String[]::new));
            logger.info("send email refused to : " + StringUtils.join(toEmails.toArray(String[]::new), ";"));
            return sendMail(mimeMessage, signBook.getLiveWorkflow().getWorkflow());
        } catch (MessagingException e) {
            logger.error("unable to send REFUSE email", e);
            throw new EsupSignatureMailException("Problème lors de l'envoi du mail", e);
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    public void sendCancelledMail(SignBook signBook, String userEppn) throws EsupSignatureMailException {
        if (!checkMailSender() || signBook.getLiveWorkflow().getCurrentStep() == null) {
            return;
        }
        User sender = userService.getByEppn(userEppn);
        Set<String> toEmails = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for (Recipient recipient : signBook.getLiveWorkflow().getCurrentStep().getRecipients()) {
            User user;
            if (recipient != null) {
                user = recipient.getUser();
            } else {
                user = null;
            }
            if (user != null && StringUtils.isNotBlank(user.getEmail())
                    && !Objects.equals(userEppn, user.getEppn())
                    && (sender == null || !user.getEmail().equalsIgnoreCase(sender.getEmail()))) {
                toEmails.add(user.getEmail());
            }
        }
        if (toEmails.isEmpty()) {
            return;
        }
        final Context ctx = new Context(globalProperties.getDefaultLanguage());
        setTemplate(ctx, signBook);
        ctx.setVariable("sender", sender);
        ctx.setVariable("senderEppn", userEppn);
        try {
            for (String email : toEmails) {
                String htmlContent = renderMail("mail/email-cancelled.html", ctx, List.of(email));
                MimeMessageHelper mimeMessage = new MimeMessageHelper(getMailSender().createMimeMessage(), true, "UTF-8");
                mimeMessage.setText(htmlContent, true);
                mimeMessage.setSubject(mailMessages(ctx).subject("email.request.cancelled.subject"));
                mimeMessage.setTo(email);
                sendMail(mimeMessage, signBook.getLiveWorkflow().getWorkflow());
            }
        } catch (Exception e) {
            logger.error("unable to send CANCELLED email", e);
            throw new EsupSignatureMailException(e.getMessage(), e);
        }
    }

    public boolean sendSignRequestAlert(List<String> recipientsEmails, SignBook signBook) throws EsupSignatureMailException {
        if (!checkMailSender()) {
            return false;
        }
        final Context ctx = new Context(globalProperties.getDefaultLanguage());
        setTemplate(ctx, signBook);
        try {
            MimeMessageHelper mimeMessage = new MimeMessageHelper(getMailSender().createMimeMessage(), true, "UTF-8");
            String htmlContent = renderMail("mail/email-alert.html", ctx, recipientsEmails);
            mimeMessage.setText(htmlContent, true);
            mimeMessage.setSubject(mailMessages(ctx).subject("email.alert.subject"));
            mimeMessage.setTo(recipientsEmails.toArray(String[]::new));
            logger.info("send email alert for " + recipientsEmails.get(0));
            sendMail(mimeMessage, signBook.getLiveWorkflow().getWorkflow());
            signBook.setLastNotifDate(new Date());
            return true;
        } catch (Exception e) {
            logger.error("unable to send ALERT email", e);
            throw new EsupSignatureMailException("Problème lors de l'envoi du mail", e);
        }
    }

    private int getMailProgressStep(SignBook signBook) {
        SignRequestStatus status = signBook.getStatus();
        if (status == null) {
            return 0;
        }
        if (Boolean.TRUE.equals(signBook.getDeleted()) || status == SignRequestStatus.completed
                || status == SignRequestStatus.exported || status == SignRequestStatus.refused
                || status == SignRequestStatus.expired) {
            return 3;
        }
        if (status != SignRequestStatus.pending && status != SignRequestStatus.checked
                && status != SignRequestStatus.signed) {
            // The first invitation is sent before the sign book itself becomes pending.
            boolean hasStartedDocument = signBook.getSignRequests().stream()
                    .anyMatch(signRequest -> !Boolean.TRUE.equals(signRequest.getDeleted())
                            && (signRequest.getStatus() == SignRequestStatus.pending
                            || signRequest.getStatus() == SignRequestStatus.checked
                            || signRequest.getStatus() == SignRequestStatus.signed));
            if (!hasStartedDocument) {
                return 0;
            }
        }
        boolean hasSignature = signBook.getSignRequests().stream()
                .filter(signRequest -> !Boolean.TRUE.equals(signRequest.getDeleted()))
                .flatMap(signRequest -> signRequest.getRecipientHasSigned().values().stream())
                .anyMatch(action -> action.getActionType() == ActionType.signed);
        if (hasSignature) {
            return 2;
        }
        return 1;
    }

    public void sendSignRequestAlert(User recipientUser, SignBook signBook) throws EsupSignatureMailException {
        if (sendSignRequestAlert(Collections.singletonList(recipientUser.getEmail()), signBook)) {
            markSignRequestsTransmitted(recipientUser, signBook);
        }
    }

    public void sendSignRequestReplayAlert(List<String> recipientsEmails, SignRequest signRequest) throws EsupSignatureMailException {
        if (!checkMailSender()) {
            return;
        }
        SignBook signBook = signRequest.getParentSignBook();
        final Context ctx = new Context(globalProperties.getDefaultLanguage());
        setTemplate(ctx, signBook);
        ctx.setVariable("signRequest", signRequest);
        ctx.setVariable("url", globalProperties.getRootUrl() + "/user/signrequests/" + signRequest.getId());
        try {
            MimeMessageHelper mimeMessage = new MimeMessageHelper(getMailSender().createMimeMessage(), true, "UTF-8");
            String htmlContent = renderMail("mail/email-replay-alert.html", ctx, recipientsEmails);
            mimeMessage.setText(htmlContent, true);
            mimeMessage.setSubject(mailMessages(ctx).subject("email.reminder.subject"));
            mimeMessage.setTo(recipientsEmails.toArray(String[]::new));
            logger.info("send email replay alert for " + recipientsEmails.get(0));
            sendMail(mimeMessage, signBook.getLiveWorkflow().getWorkflow());
            signBook.setLastNotifDate(new Date());
        } catch (MessagingException e) {
            logger.error("unable to send ALERT email", e);
            throw new EsupSignatureMailException("Problème lors de l'envoi du mail", e);
        } catch (IOException e) {
            throw new RuntimeException(e);
        }

    }

    public void sendCCAlert(SignBook signBook, List<String> recipientsCCEmails) throws EsupSignatureMailException {
        List<String> internalEmails = signBook.getViewers().stream()
                .filter(user -> !UserType.external.equals(user.getUserType()))
                .map(User::getEmail)
                .filter(email -> recipientsCCEmails == null || recipientsCCEmails.stream().anyMatch(email::equalsIgnoreCase))
                .toList();
        if (!checkMailSender() || internalEmails.isEmpty()) {
            return;
        }
        final Context ctx = new Context(globalProperties.getDefaultLanguage());
        setTemplate(ctx, signBook);
        try {
            MimeMessageHelper mimeMessage = new MimeMessageHelper(getMailSender().createMimeMessage(), true, "UTF-8");
            String htmlContent = renderMail("mail/email-cc.html", ctx, internalEmails);
            mimeMessage.setText(htmlContent, true);
            User creator = signBook.getCreateBy();
            mimeMessage.setSubject(mailMessages(ctx).subject("email.cc.subject", creator.getFirstname(), creator.getName()));
            mimeMessage.setTo(internalEmails.toArray(String[]::new));
            logger.info("send email cc for " + String.join(";", internalEmails));
            sendMail(mimeMessage, signBook.getLiveWorkflow().getWorkflow());
        } catch (MessagingException e) {
            logger.error("unable to send CC ALERT email", e);
            throw new EsupSignatureMailException("Problème lors de l'envoi du mail", e);
        } catch (IOException e) {
            throw new RuntimeException(e);
        }

    }

    public boolean sendSignRequestSummaryAlert(List<String> recipientsEmails, List<SignRequest> signRequests) throws EsupSignatureMailException {
        if (!checkMailSender()) {
            return false;
        }
        final Context ctx = new Context(globalProperties.getDefaultLanguage());
        setTemplate(ctx, signRequests.getFirst().getParentSignBook(), signRequests.getFirst());
        ctx.setVariable("signRequests", signRequests);
        ctx.setVariable("rootUrl", globalProperties.getRootUrl());
        try {
            MimeMessageHelper mimeMessage = new MimeMessageHelper(getMailSender().createMimeMessage(), true, "UTF-8");
            String htmlContent = renderMail("mail/email-alert-summary.html", ctx, recipientsEmails);
            mimeMessage.setText(htmlContent, true);
            mimeMessage.setSubject(mailMessages(ctx).subject("email.summary.subject"));
            mimeMessage.setTo(recipientsEmails.toArray(String[]::new));
            mimeMessage.setText(htmlContent, true);
            logger.info("send email summary for " + recipientsEmails.get(0));
            sendMail(mimeMessage, null, false);
            return true;
        } catch (MessagingException e) {
            logger.error("unable to send SUMMARY email", e);
            throw new EsupSignatureMailException("Problème lors de l'envoi du mail", e);
        } catch (IOException e) {
            throw new RuntimeException(e);
        }

    }

    private void markSignRequestsTransmitted(User user, SignBook signBook) {
        if (user == null || signBook == null) {
            return;
        }
        signBook.getSignRequests().stream()
                .map(SignRequest::getId)
                .filter(Objects::nonNull)
                .forEach(user.getTransmittedSignRequestIds()::add);
    }

    public void sendOtp(Otp otp, SignBook signBook, boolean signature) throws EsupSignatureMailException {
        sendOtp(otp, signBook, signature, null);
    }

    public boolean sendOtp(Otp otp, SignBook signBook, boolean signature, String notification) throws EsupSignatureMailException {
        if (!checkMailSender()) {
            return false;
        }
        final Context ctx = new Context(globalProperties.getDefaultLanguage());
        setTemplate(ctx, signBook);
        ctx.setVariable("url", globalProperties.getRootUrl() + "/otp-access/first/" + otp.getUrlId());
        ctx.setVariable("urlControl", globalProperties.getRootUrl() + "/public/control/" + signBook.getSignRequests().get(0).getToken());
        ctx.setVariable("otpValidity", otp.expirationDate(globalProperties.getOtpValidity()));
        ctx.setVariable("otp", otp);
        String viewerKey = "email.otpViewer";
        String viewerMessageKey = "email.otpViewer.invitation";
        if (notification != null) {
            viewerKey += "." + notification;
            viewerMessageKey = viewerKey + ".body";
        } else if (signBook.getStatus() == SignRequestStatus.completed
                || signBook.getStatus() == SignRequestStatus.exported) {
            viewerKey += ".completed";
            viewerMessageKey = viewerKey + ".body";
        }
        ctx.setVariable("viewerMessageKey", viewerMessageKey);
        try {
            MimeMessageHelper mimeMessage = new MimeMessageHelper(getMailSender().createMimeMessage(), true, "UTF-8");
            String htmlContent;
            if(signature) {
                htmlContent = renderMail("mail/email-otp.html", ctx, otp.getUser());
                mimeMessage.setSubject(mailMessages(ctx).subject("email.otp.subject", mailMessages(ctx).get("application.footer")));
                logger.info("send signature email otp for " + otp.getUser().getEmail());
            } else if (UserType.external.equals(otp.getUser().getUserType()) && signBook.getViewers().contains(otp.getUser())) {
                htmlContent = renderMail("mail/email-otp-viewer.html", ctx, otp.getUser());
                mimeMessage.setSubject(mailMessages(ctx).subject(viewerKey + ".subject", mailMessages(ctx).get("application.footer")));
                logger.info("send observer email otp for " + otp.getUser().getEmail());
            } else {
                ctx.setVariable("mailProgressStep", 3);
                htmlContent = renderMail("mail/email-otp-download.html", ctx, otp.getUser());
                mimeMessage.setSubject(mailMessages(ctx).subject("email.otpDownload.subject", mailMessages(ctx).get("application.footer")));
                logger.info("send download email otp for " + otp.getUser().getEmail());
            }
            mimeMessage.setText(htmlContent, true);
            mimeMessage.setTo(otp.getUser().getEmail());
            return sendMail(mimeMessage, signBook.getLiveWorkflow().getWorkflow());
        } catch (MailSendException | MessagingException | IOException e) {
            logger.error("unable to send OTP email", e);
            throw new EsupSignatureMailException("Problème lors de l'envoi du mail", e);
        }
    }


    public void sendSignRequestReplayAlertOtp(Otp otp, SignBook signBook) throws EsupSignatureMailException {
        final Context ctx = new Context(globalProperties.getDefaultLanguage());
        setTemplate(ctx, signBook);
        ctx.setVariable("url", globalProperties.getRootUrl() + "/otp-access/first/" + otp.getUrlId());
        ctx.setVariable("urlControl", globalProperties.getRootUrl() + "/public/control/" + signBook.getSignRequests().get(0).getToken());
        ctx.setVariable("otpValidity", otp.expirationDate(globalProperties.getOtpValidity()));
        ctx.setVariable("otp", otp);
        try {
            MimeMessageHelper mimeMessage = new MimeMessageHelper(getMailSender().createMimeMessage(), true, "UTF-8");
            String htmlContent = renderMail("mail/email-replay-otp.html", ctx, otp.getUser());
            mimeMessage.setSubject(mailMessages(ctx).subject("email.otpReminder.subject", mailMessages(ctx).get("application.footer")));
            logger.info("send signature email otp for " + otp.getUser().getEmail());
            mimeMessage.setText(htmlContent, true);
            mimeMessage.setTo(otp.getUser().getEmail());
            sendMail(mimeMessage, signBook.getLiveWorkflow().getWorkflow());
            signBook.setLastNotifDate(new Date());
        } catch (MessagingException | IOException e) {
            logger.error("unable to send OTP email", e);
            throw new EsupSignatureMailException("Problème lors de l'envoi du mail", e);
        }
    }

    public void sendFile(String title, SignBook signBook, String targetUri, boolean sendDocument, boolean sendReport) throws MessagingException, IOException {
        if (!checkMailSender()) {
            return;
        }
        final Context ctx = new Context(globalProperties.getDefaultLanguage());
        setTemplate(ctx, signBook);
        MimeMessageHelper mimeMessage = new MimeMessageHelper(getMailSender().createMimeMessage(), true, "UTF-8");
        List<String> recipients = Arrays.asList(targetUri.replace("mailto:", "").split(","));
        String htmlContent = renderMail("mail/email-file.html", ctx, recipients);
        mimeMessage.setText(htmlContent, true);
        mimeMessage.setSubject(mailMessages(ctx).subject("email.file.subject", title));
        mimeMessage.setTo(recipients.toArray(String[]::new));
        for(SignRequest signRequest : signBook.getSignRequests()) {
            if(sendDocument) {
                Document toSendDocument = signRequest.getLastSignedDocument();
                mimeMessage.addAttachment(toSendDocument.getFileName(), new ByteArrayResource(IOUtils.toByteArray(toSendDocument.getInputStream())));
            }
            if(sendReport) {
                mimeMessage.addAttachment(signBook.getSubject() + "-report.zip", new ByteArrayResource(reportService.getReportBytes(signRequest)));
            }
        }
        sendMail(mimeMessage, signBook.getLiveWorkflow().getWorkflow());

    }

    public boolean transmitSignedFile(SignRequest signRequest, FsFile file, String recipient, User sender, String comment) throws MessagingException, IOException {
        InternetAddress address = new InternetAddress(recipient, true);
        address.validate();
        if (address.isGroup()) {
            return false;
        }
        if (!checkMailSender()) {
            return false;
        }
        Context context = new Context(globalProperties.getDefaultLanguage());
        setTemplate(context, signRequest.getParentSignBook(), signRequest);
        context.setVariable("forwardedFileName", file.getName());
        context.setVariable("forwardedComment", StringUtils.trimToNull(comment));
        String senderName = (StringUtils.trimToEmpty(sender.getFirstname()) + " " + StringUtils.trimToEmpty(sender.getName())).trim();
        if (senderName.isEmpty()) {
            senderName = sender.getEppn();
        }
        context.setVariable("senderName", senderName);
        context.setVariable("url", null);
        context.setVariable("urlControl", globalProperties.getRootUrl() + "/public/control/" + signRequest.getToken());
        MimeMessageHelper message = new MimeMessageHelper(getMailSender().createMimeMessage(), true, "UTF-8");
        message.setSubject(mailMessages(context).subject("email.file.subject", signRequest.getTitle()));
        message.setTo(address);
        message.setText(renderMail("mail/email-file.html", context, List.of(recipient)), true);
        try (InputStream input = file.getInputStream()) {
            message.addAttachment(file.getName(), new ByteArrayResource(input.readAllBytes()), file.getContentType());
        }
        if (!Boolean.TRUE.equals(globalProperties.getSendByEmailFromUser())) {
            return sendMail(message, null);
        }
        String senderEmail = mailConfig.getMailFrom();
        if (StringUtils.isNotBlank(sender.getEmail())) {
            senderEmail = sender.getEmail();
        }
        InternetAddress senderAddress = new InternetAddress(senderEmail, senderName, UTF_8.name());
        senderAddress.validate();
        return sendMail(message, null, true, senderAddress);
    }

    public void sendTest(List<String> recipientsEmails) throws MessagingException, IOException {
        if (!checkMailSender()) {
            return;
        }
        final Context ctx = mailContext(null);
        MimeMessageHelper mimeMessage = new MimeMessageHelper(getMailSender().createMimeMessage(), true, "UTF-8");
        mimeMessage.setSubject(mailMessages(ctx).subject("email.test.subject"));
        mimeMessage.setTo(recipientsEmails.toArray(String[]::new));
        String htmlContent = templateEngine.process("mail/email-test.html", ctx);
        mimeMessage.setText(htmlContent, true);
        logger.info("send test email for " + recipientsEmails.get(0));
        sendMail(mimeMessage, null);
    }

    private boolean sendMail(MimeMessageHelper mimeMessageHelper, Workflow workflow) throws MessagingException, IOException {
        return sendMail(mimeMessageHelper, workflow, true);
    }

    private boolean sendMail(MimeMessageHelper mimeMessageHelper, Workflow workflow, boolean addFileLogo) throws MessagingException, IOException {
        return sendMail(mimeMessageHelper, workflow, addFileLogo, null);
    }

    private boolean sendMail(MimeMessageHelper mimeMessageHelper, Workflow workflow, boolean addFileLogo, InternetAddress senderAddress) throws MessagingException, IOException {
        String logo = "/static/images/logo-alt.png";
        String universityLogo = "/static/images/logo-univ-rouen-normandie-noir.png";
        if (Boolean.TRUE.equals(globalProperties.getNavbarDark())) {
            logo = "/static/images/logo.png";
            universityLogo = "/static/images/logo-univ.png";
        }
        // The email layout displays the logos at 30 px.
        int logoImageHeight = 60;
        mimeMessageHelper.addInline("logo", resizeImage(new ClassPathResource(logo, MailService.class).getInputStream(), logoImageHeight));
        mimeMessageHelper.addInline("logo-univ", resizeImage(new ClassPathResource(universityLogo, MailService.class).getInputStream(), logoImageHeight));
        mimeMessageHelper.addInline("logo-univ-footer", resizeImage(new ClassPathResource("/static/images/logo-univ-rouen-normandie-noir.png", MailService.class).getInputStream(), logoImageHeight));
        if (addFileLogo) {
            try (InputStream inputStream = new ClassPathResource("/static/images/fa-file.png", MailService.class).getInputStream()) {
                BufferedImage fileIcon = ImageIO.read(inputStream);
                Graphics2D graphics = fileIcon.createGraphics();
                graphics.setComposite(AlphaComposite.SrcIn);
                graphics.setColor(new Color(0x052c65));
                graphics.fillRect(0, 0, fileIcon.getWidth(), fileIcon.getHeight());
                graphics.dispose();
                ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
                ImageIO.write(fileIcon, "PNG", outputStream);
                mimeMessageHelper.addInline("logo-file", new ByteArrayDataSource(outputStream.toByteArray(), "image/png"));
            }
        }
        if(workflow != null && BooleanUtils.isTrue(workflow.getDisableEmailAlerts())) {
            logger.debug("email alerts are disabled for this workflow " + workflow.getName());
            return false;
        }
        try {
            String systemAddress = "system@" + globalProperties.getDomain();
            InternetAddress[] tosArray = (InternetAddress[]) mimeMessageHelper.getMimeMessage().getRecipients(Message.RecipientType.TO);
            if (tosArray != null) {
                List<InternetAddress> tos = Arrays.stream(tosArray).filter(addr -> !"system".equalsIgnoreCase(addr.getAddress()) && !systemAddress.equalsIgnoreCase(addr.getAddress())).toList();
                logger.info("send email to : " + String.join(",", tos.stream().map(Address::toString).toList()));
                InternetAddress replyToAddress = new InternetAddress(mailConfig.getMailFrom());
                if (workflow != null && org.springframework.util.StringUtils.hasText(workflow.getMailFrom())) {
                    replyToAddress = new InternetAddress(workflow.getMailFrom());
                }
                InternetAddress fromAddress = replyToAddress;
                if (senderAddress != null) {
                    fromAddress = senderAddress;
                    mimeMessageHelper.getMimeMessage().setSender(replyToAddress);
                }
                mimeMessageHelper.getMimeMessage().setFrom(fromAddress);
                mimeMessageHelper.getMimeMessage().setReplyTo(new Address[]{fromAddress});
                if (org.springframework.util.StringUtils.hasText(globalProperties.getTestEmail())) {
                    tos = new ArrayList<>();
                    tos.add(new InternetAddress(globalProperties.getTestEmail()));
                }
                if (!tos.isEmpty()) {
                    mimeMessageHelper.setTo(tos.toArray(new InternetAddress[0]));
                    mailSender.send(mimeMessageHelper.getMimeMessage());
                    return true;
                }
            }
        } catch(MessagingException e){
            if (!(e instanceof SMTPAddressFailedException)) {
                throw new RuntimeException(e);
            }
        }
        return false;
    }

    private String renderMail(String template, Context context, Collection<String> recipients) {
        User recipientUser = null;
        if (recipients.size() == 1) {
            recipientUser = userService.isUserByEmailExist(recipients.iterator().next());
        }
        return renderMail(template, context, recipientUser);
    }

    private String renderMail(String template, Context context, User recipientUser) {
        String greeting = mailMessages(context).get("email.greeting");
        if (recipientUser != null) {
            String fullName = (StringUtils.trimToEmpty(recipientUser.getFirstname()) + " "
                    + StringUtils.trimToEmpty(recipientUser.getName())).trim();
            if (!fullName.isEmpty()) {
                greeting = mailMessages(context).get("email.greeting.named", fullName);
            }
        }
        context.setVariable("mailGreeting", greeting);
        return templateEngine.process(template, context);
    }

    private void setTemplate(Context ctx, SignBook signBook) {
        setTemplate(ctx, signBook, signBook.getSignRequests().getFirst());
    }

    private void setTemplate(Context ctx, SignBook signBook, SignRequest signRequest) {
        setMailContextVariables(ctx, signBook, signRequest, signBook.getCreateBy());
        ctx.setVariable("user", signBook.getCreateBy());
        ctx.setVariable("url", globalProperties.getRootUrl() + "/user/signbooks/"+ signBook.getId());
        ctx.setVariable("urlControl", globalProperties.getRootUrl() + "/public/control/" + signBook.getSignRequests().get(0).getToken());
        ctx.setVariable("signBook", signBook);
        ctx.setVariable("mailProgressStep", getMailProgressStep(signBook));
        ctx.setVariable("requestComment", StringUtils.trimToNull(signBook.getDescription()));
        ctx.setVariable("signRequests", signBook.getSignRequests());
        PersonLdap personLdap = userService.findPersonLdapByUser(signBook.getCreateBy());
        if(personLdap != null) {
            OrganizationalUnitLdap organizationalUnitLdap = userService.findOrganizationalUnitLdapByPersonLdap(personLdap);
            ctx.setVariable("organizationalUnitLdap", organizationalUnitLdap);
        }
        try (Reader reader = new InputStreamReader(new ClassPathResource("/static/css/bootstrap.min.css", MailService.class).getInputStream(), UTF_8)) {
            ctx.setVariable("css", FileCopyUtils.copyToString(reader));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }

    }

    public ByteArrayDataSource resizeImage(InputStream inputStream, int targetHeight) throws IOException {
        BufferedImage originalImage = ImageIO.read(inputStream);
        int originalWidth = originalImage.getWidth();
        int originalHeight = originalImage.getHeight();
        double ratio = (double) targetHeight / originalHeight;
        int targetWidth = (int) (originalWidth * ratio);
        Image scaledImage = originalImage.getScaledInstance(targetWidth, targetHeight, Image.SCALE_SMOOTH);
        BufferedImage resizedImage = new BufferedImage(targetWidth, targetHeight, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = resizedImage.createGraphics();
        g.drawImage(scaledImage, 0, 0, null);
        g.dispose();
        ByteArrayOutputStream byteArrayOutputStream = new ByteArrayOutputStream();
        ImageIO.write(resizedImage, "PNG", byteArrayOutputStream);
        ByteArrayInputStream byteArrayInputStream = new ByteArrayInputStream(byteArrayOutputStream.toByteArray());
        return new ByteArrayDataSource(byteArrayInputStream.readAllBytes(), "image/png");
    }

    private boolean checkMailSender() {
        if (mailSender == null) {
            logger.warn("message not sended : mail host not configured");
            return false;
        }
        return true;
    }

    public MailConfig getMailConfig() {
        return mailConfig;
    }

    public JavaMailSenderImpl getMailSender() {
        return mailSender;
    }

    public void sendAdminError(String subjectKey, String bodyKey, Object... args) {
        try {
            MimeMessageHelper mimeMessage = new MimeMessageHelper(getMailSender().createMimeMessage(), true, "UTF-8");
            mimeMessage.setTo(globalProperties.getApplicationEmail());
            MailMessages mailMessages = mailMessages(mailContext(null));
            mimeMessage.setSubject("[esup-signature] " + mailMessages.subject(subjectKey, args));
            mimeMessage.setText(mailMessages.get(bodyKey, args), false);
            sendMail(mimeMessage, null);
        } catch (MessagingException e) {
            logger.error("unable to send ADMIN ERROR email", e);
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    public void sendMailCode(String userEmail, String code) throws MessagingException, IOException {
        User user = userService.getUserByEmail(userEmail);
        final Context ctx = mailContext(user);
        ctx.setVariable("user", user);
        ctx.setVariable("code", code);
        ctx.setVariable("rootUrl", globalProperties.getRootUrl());
        MimeMessageHelper mimeMessage = new MimeMessageHelper(getMailSender().createMimeMessage(), true, "UTF-8");
        String htmlContent = renderMail("mail/email-code.html", ctx, user);
        mimeMessage.setText(htmlContent, true);
        mimeMessage.setSubject(mailMessages(ctx).subject("otp.pin.emailSubject"));
        mimeMessage.setTo(userEmail);
        logger.info("send email code for " + userEmail);
        sendMail(mimeMessage, null);
    }

//    public MimeMessage signMessage(MimeMessage message) {
//        try {
//            if(globalProperties.getSignEmailWithSealCertificat()) {
//                AbstractKeyStoreTokenConnection tokenConnection = certificatService.getSealToken();
//                DSSPrivateKeyEntry dssPrivateKeyEntry = tokenConnection.getKeys().get(0);
//                X509Certificate x509Certificate = dssPrivateKeyEntry.getCertificate().getCertificate();
//                PrivateKey privateKey = certificatService.getSealPrivateKey();
//                SMIMECapabilityVector capabilities = new SMIMECapabilityVector();
//                capabilities.addCapability(SMIMECapability.dES_EDE3_CBC);
//                capabilities.addCapability(SMIMECapability.rC2_CBC, 128);
//                capabilities.addCapability(SMIMECapability.dES_CBC);
//                capabilities.addCapability(SMIMECapability.aES256_CBC);
//                ASN1EncodableVector attributes = new ASN1EncodableVector();
//                attributes.add(new SMIMECapabilitiesAttribute(capabilities));
//                IssuerAndSerialNumber issAndSer = new IssuerAndSerialNumber(new X500Name(x509Certificate.getIssuerX500Principal().getName()), x509Certificate.getSerialNumber());
//                attributes.add(new SMIMEEncryptionKeyPreferenceAttribute(issAndSer));
//                SMIMESignedGenerator signer = new SMIMESignedGenerator();
//                signer.addSignerInfoGenerator(new JcaSimpleSignerInfoGeneratorBuilder()
//                        .setSignedAttributeGenerator(new AttributeTable(attributes))
//                        .build("SHA1withRSA", privateKey, x509Certificate));
//                List<X509Certificate> certList = new ArrayList<>();
//                certList.add(x509Certificate);
//                JcaCertStore jcaCertStore = new JcaCertStore(certList);
//                signer.addCertificates(jcaCertStore);
//                MimeMultipart mm = signer.generate(message);
//                message.setContent(mm, mm.getContentType());
//                message.saveChanges();
//            }
//            return message;
//        } catch (Exception e) {
//            logger.debug(e.getMessage(), e);
//        }
//        return message;
//    }

}
