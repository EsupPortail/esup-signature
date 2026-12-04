package org.esupportail.esupsignature.entity;

import jakarta.persistence.*;

import java.util.Date;

@Entity
@Table(name = "sign_request_comment_read_state", uniqueConstraints = @UniqueConstraint(name = "uc_sign_request_comment_read_state", columnNames = {"sign_request_id", "user_id"}),
        indexes = @Index(name = "idx_sign_request_comment_notification_due", columnList = "notification_due_at"))
public class SignRequestCommentReadState {
    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "hibernate_sequence")
    @SequenceGenerator(name = "hibernate_sequence", allocationSize = 1)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "sign_request_id", nullable = false)
    private SignRequest signRequest;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    // A cursor, not a foreign key: deleting a comment must not reset acknowledgement.
    @Column(nullable = false)
    private Long lastAcknowledgedCommentId = 0L;

    private Date notificationDueAt;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public SignRequest getSignRequest() {
        return signRequest;
    }

    public void setSignRequest(SignRequest signRequest) {
        this.signRequest = signRequest;
    }

    public User getUser() {
        return user;
    }

    public void setUser(User user) {
        this.user = user;
    }

    public Long getLastAcknowledgedCommentId() {
        return lastAcknowledgedCommentId;
    }

    public void setLastAcknowledgedCommentId(Long lastAcknowledgedCommentId) {
        this.lastAcknowledgedCommentId = lastAcknowledgedCommentId;
    }

    public Date getNotificationDueAt() {
        return notificationDueAt;
    }

    public void setNotificationDueAt(Date notificationDueAt) {
        this.notificationDueAt = notificationDueAt;
    }

}
