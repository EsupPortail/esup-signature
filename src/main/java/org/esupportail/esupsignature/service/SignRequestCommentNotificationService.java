package org.esupportail.esupsignature.service;

import org.esupportail.esupsignature.entity.Comment;
import org.esupportail.esupsignature.entity.SignRequestCommentReadState;
import org.esupportail.esupsignature.entity.SignBook;
import org.esupportail.esupsignature.entity.SignRequest;
import org.esupportail.esupsignature.entity.User;
import org.esupportail.esupsignature.entity.enums.SignRequestStatus;
import org.esupportail.esupsignature.entity.enums.UserType;
import org.esupportail.esupsignature.exception.EsupSignatureMailException;
import org.esupportail.esupsignature.repository.CommentRepository;
import org.esupportail.esupsignature.repository.SignRequestCommentReadStateRepository;
import org.esupportail.esupsignature.repository.SignRequestRepository;
import org.esupportail.esupsignature.service.mail.MailService;
import org.esupportail.esupsignature.service.security.otp.OtpService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.util.Date;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Suit les messages acquittés et les notifications en attente par demande et utilisateur.
 */
@Service
public class SignRequestCommentNotificationService {
    private static final Logger logger = LoggerFactory.getLogger(SignRequestCommentNotificationService.class);
    public static final List<SignRequestStatus> FINISHED_SIGN_BOOK_STATUSES = List.of(SignRequestStatus.completed,
            SignRequestStatus.exported, SignRequestStatus.refused, SignRequestStatus.expired,
            SignRequestStatus.deleted, SignRequestStatus.archived, SignRequestStatus.cleaned);
    private static final Duration NOTIFICATION_DELAY = Duration.ofMinutes(10);

    private final SignRequestCommentReadStateRepository signRequestCommentReadStateRepository;
    private final SignRequestRepository signRequestRepository;
    private final CommentRepository commentRepository;
    private final MailService mailService;
    private final UserService userService;
    private final OtpService otpService;

    public SignRequestCommentNotificationService(SignRequestCommentReadStateRepository signRequestCommentReadStateRepository, SignRequestRepository signRequestRepository,
                                             CommentRepository commentRepository, MailService mailService, UserService userService,
                                             OtpService otpService) {
        this.signRequestCommentReadStateRepository = signRequestCommentReadStateRepository;
        this.signRequestRepository = signRequestRepository;
        this.commentRepository = commentRepository;
        this.mailService = mailService;
        this.userService = userService;
        this.otpService = otpService;
    }

    // L’ajout du commentaire détient déjà le verrou de la demande, dans la même transaction.
    @Transactional
    public void queueNotification(SignRequest signRequest, Comment comment, String userEppn, boolean forceSend) {
        SignBook signBook = signRequest.getParentSignBook();
        if (areMailNotificationsDisabled(signBook)) {
            return;
        }
        User senderUser = userService.getByEppn(userEppn);
        for (User recipientUser : mailService.getPostitRecipients(signBook, senderUser, forceSend)) {
            SignRequestCommentReadState signRequestCommentReadState = signRequestCommentReadStateRepository.findBySignRequestIdAndUserId(signRequest.getId(), recipientUser.getId())
                    .orElseGet(() -> {
                        SignRequestCommentReadState newSignRequestCommentReadState = new SignRequestCommentReadState();
                        newSignRequestCommentReadState.setSignRequest(signRequest);
                        newSignRequestCommentReadState.setUser(recipientUser);
                        newSignRequestCommentReadState.setLastAcknowledgedCommentId(comment.getId() - 1);
                        return signRequestCommentReadStateRepository.save(newSignRequestCommentReadState);
                    });
            if (signRequestCommentReadState.getNotificationDueAt() == null) {
                signRequestCommentReadState.setNotificationDueAt(Date.from(new Date().toInstant().plus(NOTIFICATION_DELAY)));
            }
            if (forceSend) {
                try {
                    sendNotification(signRequestCommentReadState);
                } catch (EsupSignatureMailException e) {
                    // Conserver la notification en attente pour une nouvelle tentative par le scheduler.
                    logger.warn("Unable to send forced discussion notification for read state {}", signRequestCommentReadState.getId(), e);
                }
            }
        }
    }

    @Transactional
    public void acknowledgeMessages(Long signRequestId, String userEppn, Long commentId) {
        signRequestRepository.findByIdForUpdate(signRequestId).orElseThrow();
        if (!commentRepository.isConversationComment(signRequestId, commentId)) {
            throw new IllegalArgumentException("Comment does not belong to the document discussion");
        }
        User user = userService.getByEppn(userEppn);
        Optional<SignRequestCommentReadState> signRequestCommentReadStateOptional = signRequestCommentReadStateRepository.findBySignRequestIdAndUserId(signRequestId, user.getId());
        if (signRequestCommentReadStateOptional.isEmpty()) {
            return;
        }
        SignRequestCommentReadState signRequestCommentReadState = signRequestCommentReadStateOptional.get();
        if (commentId > signRequestCommentReadState.getLastAcknowledgedCommentId()) {
            signRequestCommentReadState.setLastAcknowledgedCommentId(commentId);
        }
        if (getUnacknowledgedComments(signRequestCommentReadState).isEmpty()) {
            signRequestCommentReadState.setNotificationDueAt(null);
        }
    }

    // Une transaction par élément, appelée par le scheduler sans transaction englobante.
    @Transactional
    public void processNotification(Long signRequestCommentReadStateId, Date processingDate) throws EsupSignatureMailException {
        Optional<Long> signRequestIdOptional = signRequestCommentReadStateRepository.findSignRequestId(signRequestCommentReadStateId);
        if (signRequestIdOptional.isEmpty() || signRequestRepository.findByIdForUpdate(signRequestIdOptional.get()).isEmpty()) {
            return;
        }
        Optional<SignRequestCommentReadState> signRequestCommentReadStateOptional = signRequestCommentReadStateRepository.findById(signRequestCommentReadStateId);
        if (signRequestCommentReadStateOptional.isEmpty()) {
            return;
        }
        SignRequestCommentReadState signRequestCommentReadState = signRequestCommentReadStateOptional.get();
        SignBook signBook = signRequestCommentReadState.getSignRequest().getParentSignBook();
        if (!canReceiveNotification(signBook, signRequestCommentReadState.getUser()) || areMailNotificationsDisabled(signBook)) {
            signRequestCommentReadStateRepository.delete(signRequestCommentReadState);
            return;
        }
        if (signRequestCommentReadState.getNotificationDueAt() != null && !signRequestCommentReadState.getNotificationDueAt().after(processingDate)) {
            sendNotification(signRequestCommentReadState);
        }
        if (signRequestCommentReadState.getNotificationDueAt() == null && FINISHED_SIGN_BOOK_STATUSES.contains(signBook.getStatus())) {
            signRequestCommentReadStateRepository.delete(signRequestCommentReadState);
        }
    }

    private void sendNotification(SignRequestCommentReadState signRequestCommentReadState) throws EsupSignatureMailException {
        List<Comment> unacknowledgedComments = getUnacknowledgedComments(signRequestCommentReadState);
        if (unacknowledgedComments.isEmpty()) {
            signRequestCommentReadState.setNotificationDueAt(null);
        } else {
            boolean sent;
            if (UserType.external.equals(signRequestCommentReadState.getUser().getUserType())) {
                sent = otpService.sendViewerNotification(signRequestCommentReadState.getSignRequest().getParentSignBook(),
                        signRequestCommentReadState.getUser(), "discussion");
            } else {
                sent = mailService.sendDocumentMessages(signRequestCommentReadState.getSignRequest(),
                        signRequestCommentReadState.getUser(), unacknowledgedComments);
            }
            if (sent) {
                signRequestCommentReadState.setLastAcknowledgedCommentId(unacknowledgedComments.getLast().getId());
                signRequestCommentReadState.setNotificationDueAt(null);
            }
        }
    }

    private List<Comment> getUnacknowledgedComments(SignRequestCommentReadState signRequestCommentReadState) {
        return commentRepository.findConversationAfter(signRequestCommentReadState.getSignRequest().getId(), signRequestCommentReadState.getLastAcknowledgedCommentId()).stream()
                .filter(comment -> comment.getCreateBy() == null
                        || !Objects.equals(comment.getCreateBy().getId(), signRequestCommentReadState.getUser().getId()))
                .toList();
    }

    private boolean areMailNotificationsDisabled(SignBook signBook) {
        return signBook.getLiveWorkflow() != null && signBook.getLiveWorkflow().getWorkflow() != null
                && Boolean.TRUE.equals(signBook.getLiveWorkflow().getWorkflow().getDisableEmailAlerts());
    }

    private boolean canReceiveNotification(SignBook signBook, User user) {
        return (!UserType.external.equals(user.getUserType()) || signBook.getViewers().contains(user))
                && !UserType.system.equals(user.getUserType())
                && (Objects.equals(signBook.getCreateBy().getId(), user.getId())
                    || signBook.getTeam().stream().anyMatch(member -> Objects.equals(member.getId(), user.getId())));
    }
}
