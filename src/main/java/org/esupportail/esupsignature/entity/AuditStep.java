package org.esupportail.esupsignature.entity;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectWriter;
import jakarta.persistence.*;
import org.springframework.format.annotation.DateTimeFormat;

import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

@Entity
public class AuditStep {

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "hibernate_sequence")
    @SequenceGenerator(name = "hibernate_sequence", allocationSize = 1)
    private Long id;

    private String login;

    private String name;

    private String firstname;

    private String email;

    private Integer page;

    private Integer posX;

    private Integer posY;

    @Column(columnDefinition = "TEXT")
    private String signId;

    @Column(columnDefinition = "TEXT")
    private String timeStampId;

    @Column(columnDefinition = "TEXT")
    private String signCertificat;

    @Column(columnDefinition = "TEXT")
    private String timeStampCertificat;

    @DateTimeFormat(pattern = "dd/MM/yyyy HH:mm")
    private Date timeStampDate;

    private Boolean allScrolled;

    private String eventId;

    private Integer eventVersion;

    private String eventType;

    private String signLevel;

    private String signatureQualification;

    private String validationIndication;

    private String validationSubIndication;

    private String signatureFormat;

    private String documentDigest;

    private String proofIssuer;

    private String digestAlgorithm;

    private String digestScope;

    private Long revisionLength;

    private Integer proofVersion;

    @ElementCollection
    @Column(columnDefinition = "TEXT")
    private Map<String, String> authenticationDetails;

    @ManyToOne(cascade = CascadeType.DETACH)
    private SignRequestParams signRequestParams;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getLogin() {
        return login;
    }

    public void setLogin(String login) {
        this.login = login;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getFirstname() {
        return firstname;
    }

    public void setFirstname(String firstname) {
        this.firstname = firstname;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public Integer getPage() {
        return page;
    }

    public void setPage(Integer page) {
        this.page = page;
    }

    public Integer getPosX() {
        return posX;
    }

    public void setPosX(Integer posX) {
        this.posX = posX;
    }

    public Integer getPosY() {
        return posY;
    }

    public void setPosY(Integer posY) {
        this.posY = posY;
    }

    public String getSignId() {
        return signId;
    }

    public void setSignId(String signId) {
        this.signId = signId;
    }

    public String getTimeStampId() {
        return timeStampId;
    }

    public void setTimeStampId(String timeStampId) {
        this.timeStampId = timeStampId;
    }

    public String getSignCertificat() {
        return signCertificat;
    }

    public void setSignCertificat(String signCertificat) {
        this.signCertificat = signCertificat;
    }

    public String getTimeStampCertificat() {
        return timeStampCertificat;
    }

    public void setTimeStampCertificat(String timeStampCertificat) {
        this.timeStampCertificat = timeStampCertificat;
    }

    public Date getTimeStampDate() {
        return timeStampDate;
    }

    public void setTimeStampDate(Date timeStampDate) {
        this.timeStampDate = timeStampDate;
    }

    public Boolean getAllScrolled() {
        return allScrolled;
    }

    public void setAllScrolled(Boolean allScrolled) {
        this.allScrolled = allScrolled;
    }

    public String getEventId() {
        return eventId;
    }

    public void setEventId(String eventId) {
        this.eventId = eventId;
    }

    public Integer getEventVersion() {
        return eventVersion;
    }

    public void setEventVersion(Integer eventVersion) {
        this.eventVersion = eventVersion;
    }

    public String getEventType() {
        return eventType;
    }

    public void setEventType(String eventType) {
        this.eventType = eventType;
    }

    public String getSignLevel() {
        return signLevel;
    }

    public void setSignLevel(String signLevel) {
        this.signLevel = signLevel;
    }

    public String getSignatureQualification() {
        return signatureQualification;
    }

    public void setSignatureQualification(String signatureQualification) {
        this.signatureQualification = signatureQualification;
    }

    public String getValidationIndication() {
        return validationIndication;
    }

    public void setValidationIndication(String validationIndication) {
        this.validationIndication = validationIndication;
    }

    public String getValidationSubIndication() {
        return validationSubIndication;
    }

    public void setValidationSubIndication(String validationSubIndication) {
        this.validationSubIndication = validationSubIndication;
    }

    public String getSignatureFormat() {
        return signatureFormat;
    }

    public void setSignatureFormat(String signatureFormat) {
        this.signatureFormat = signatureFormat;
    }

    public String getDocumentDigest() {
        return documentDigest;
    }

    public void setDocumentDigest(String documentDigest) {
        this.documentDigest = documentDigest;
    }

    public String getProofIssuer() {
        return proofIssuer;
    }

    public void setProofIssuer(String proofIssuer) {
        this.proofIssuer = proofIssuer;
    }

    public String getDigestAlgorithm() {
        return digestAlgorithm;
    }

    public void setDigestAlgorithm(String digestAlgorithm) {
        this.digestAlgorithm = digestAlgorithm;
    }

    public String getDigestScope() {
        return digestScope;
    }

    public void setDigestScope(String digestScope) {
        this.digestScope = digestScope;
    }

    public Long getRevisionLength() {
        return revisionLength;
    }

    public void setRevisionLength(Long revisionLength) {
        this.revisionLength = revisionLength;
    }

    public Integer getProofVersion() {
        return proofVersion;
    }

    public void setProofVersion(Integer proofVersion) {
        this.proofVersion = proofVersion;
    }

    public Map<String, String> getAuthenticationDetails() {
        if (authenticationDetails == null) {
            return null;
        }
        Map<String, String> sanitizedDetails = new LinkedHashMap<>();
        authenticationDetails.forEach((key, value) -> {
            if (!isSensitiveAuthenticationDetail(key)) {
                sanitizedDetails.put(key, value);
            }
        });
        return sanitizedDetails;
    }

    public void setAuthenticationDetails(Map<String, String> authenticationDetails) {
        this.authenticationDetails = authenticationDetails;
    }

    public String getPettyPrintAuthenticationDetails() {
        try {
            ObjectWriter prettyPrinter = new ObjectMapper().writerWithDefaultPrettyPrinter();
            return prettyPrinter.writeValueAsString(getAuthenticationDetails());
        } catch (Exception e) {
            return "{}";
        }
    }

    private boolean isSensitiveAuthenticationDetail(String key) {
        if (key == null) {
            return false;
        }
        String normalizedKey = key.toLowerCase(Locale.ROOT);
        return normalizedKey.contains("credential")
                || normalizedKey.contains("password")
                || normalizedKey.contains("secret")
                || normalizedKey.contains("token");
    }

    public SignRequestParams getSignRequestParams() {
        return signRequestParams;
    }

    public void setSignRequestParams(SignRequestParams signRequestParams) {
        this.signRequestParams = signRequestParams;
    }
}
