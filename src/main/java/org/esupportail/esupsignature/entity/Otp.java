package org.esupportail.esupsignature.entity;

import jakarta.persistence.*;
import java.util.List;
import org.esupportail.esupsignature.entity.enums.ExternalAuth;
import org.springframework.format.annotation.DateTimeFormat;

import java.util.Date;
import java.util.concurrent.TimeUnit;

@Entity
public class Otp {

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "hibernate_sequence")
    @SequenceGenerator(name = "hibernate_sequence", allocationSize = 1)
    private Long id;

    private Boolean signature;

    private String urlId;

    private String phoneNumber;

    @ManyToOne
    private User user;

    private String password;

    @ManyToOne(cascade = CascadeType.DETACH)
    private SignBook signBook;

    @DateTimeFormat(pattern = "dd/MM/yyyy HH:mm")
    private Date createDate;

    private Boolean smsSended = false;

    private Integer tries = 0;

    private Boolean forceSms = false;

    private Integer validityMinutes;
    private Boolean smsRequired;
    private Boolean userCanChangePhone;

    @Transient
    transient private String mailFrom;

    private String allowedExternalAuths;
    private boolean revoked;

    public boolean isRevoked() {
        return revoked;
    }

    public void setRevoked(boolean revoked) {
        this.revoked = revoked;
    }

    public String getAllowedExternalAuths() {
        return allowedExternalAuths;
    }

    public void setAllowedExternalAuths(String allowedExternalAuths) {
        this.allowedExternalAuths = allowedExternalAuths;
    }

    public boolean allowsExternalAuth(ExternalAuth externalAuth) {
        return allowedExternalAuths == null || List.of(allowedExternalAuths.split(",")).contains(externalAuth.name());
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Boolean isSignature() {
        if(signature == null) {
            return true;
        }
        return signature;
    }

    public void setSignature(boolean signature) {
        this.signature = signature;
    }

    public String getUrlId() {
        return urlId;
    }

    public void setUrlId(String urlId) {
        this.urlId = urlId;
    }

    public String getPhoneNumber() {
        return phoneNumber;
    }

    public void setPhoneNumber(String phoneNumber) {
        this.phoneNumber = phoneNumber;
    }

    public User getUser() {
        return user;
    }

    public void setUser(User user) {
        this.user = user;
    }

    public String getPassword() {
        return password;
    }

    public void setPassword(String password) {
        this.password = password;
    }

    public SignBook getSignBook() {
        return signBook;
    }

    public void setSignBook(SignBook signBook) {
        this.signBook = signBook;
    }

    public Date getCreateDate() {
        return createDate;
    }

    public void setCreateDate(Date createDate) {
        this.createDate = createDate;
    }

    public boolean getSmsSended() {
        return smsSended;
    }

    public void setSmsSended(boolean smsSended) {
        this.smsSended = smsSended;
    }

    public int getTries() {
        return tries;
    }

    public void setTries(int tries) {
        this.tries = tries;
    }

    public boolean isForceSms() {
        return forceSms;
    }

    public void setForceSms(boolean forceSms) {
        this.forceSms = forceSms;
    }

    public String getMailFrom() {
        return mailFrom;
    }

    public void setMailFrom(String mailFrom) {
        this.mailFrom = mailFrom;
    }

    public void captureAccessPolicy(Integer validityMinutes, Boolean smsRequired, Boolean userCanChangePhone) {
        this.validityMinutes = validityMinutes;
        this.smsRequired = Boolean.TRUE.equals(smsRequired);
        this.userCanChangePhone = Boolean.TRUE.equals(userCanChangePhone);
    }

    public Date expirationDate(int configuredValidityMinutes) {
        int minutes = configuredValidityMinutes;
        if(validityMinutes != null) {
            minutes = validityMinutes;
        }
        return new Date(createDate.getTime() + TimeUnit.MINUTES.toMillis(minutes));
    }

    public boolean requiresSms(Boolean configuredSmsRequired) {
        if(smsRequired != null) {
            return smsRequired || isForceSms();
        }
        return Boolean.TRUE.equals(configuredSmsRequired) || isForceSms();
    }

    public boolean allowsPhoneChange(Boolean configuredUserCanChangePhone) {
        if(userCanChangePhone != null) {
            return userCanChangePhone;
        }
        return Boolean.TRUE.equals(configuredUserCanChangePhone);
    }
}
