package org.esupportail.esupsignature.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.persistence.*;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.esupportail.esupsignature.entity.enums.EmailAlertFrequency;
import org.esupportail.esupsignature.entity.enums.UiParams;
import org.esupportail.esupsignature.entity.enums.UserType;
import org.springframework.util.StringUtils;

import java.time.DayOfWeek;
import java.util.*;

@Entity
@Table(name = "user_account", indexes = {
        @Index(name="user_eppn", columnList = "eppn", unique = true),
        @Index(name="user_email", columnList = "email", unique = true),
})
@JsonIgnoreProperties({"hibernateLazyInitializer", "handler"})
public class User {

    @ElementCollection
    @CollectionTable(name = "user_personal_properties", joinColumns = @JoinColumn(name = "user_id"))
    @MapKeyColumn(name = "property_key", length = 255)
    @Column(name = "property_value", length = 255, nullable = false)
    @JsonIgnore
    private Map<@Size(max = 255) String, @Size(max = 255) String> personalProperties = new LinkedHashMap<>();

    public Map<String, String> getPersonalProperties() {
        return personalProperties;
    }

    public void setPersonalProperties(Map<String, String> personalProperties) {
        this.personalProperties = personalProperties;
    }

	
	@Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "hibernate_sequence")
    @SequenceGenerator(name = "hibernate_sequence", allocationSize = 1)
    private Long id;

	@Size(max = 255)
	private String name;

	@Size(max = 255)
	private String firstname;
	
    @Column(unique=true)
    @NotNull
    @Size(max = 255)
    private String eppn;

    @Column(unique=true)
    @NotNull
    @Size(max = 255)
    private String email;

    @Column(unique=true)
    @Size(max = 255)
    private String phone;

    @Transient
    transient String hidedPhone;

    @ElementCollection(targetClass = String.class)
    @JsonIgnore
    private Set<String> managersRoles = new HashSet<>();

    @ElementCollection
    @CollectionTable(name = "user_ui_params", joinColumns = @JoinColumn(name = "user_id"))
    @MapKeyColumn(name = "ui_params_key")
    @Column(name = "ui_params", nullable = false)
    @JsonIgnore
    private Map<UiParams, String> uiParams = new LinkedHashMap<>();

    @ElementCollection
    @CollectionTable(name = "user_favorite_workflow", joinColumns = @JoinColumn(name = "user_id"))
    @Column(name = "workflow_id", nullable = false)
    @JsonIgnore
    private Set<Long> favoriteWorkflowIds = new HashSet<>();

    @ElementCollection
    @CollectionTable(name = "user_favorite_form", joinColumns = @JoinColumn(name = "user_id"))
    @Column(name = "form_id", nullable = false)
    @JsonIgnore
    private Set<Long> favoriteFormIds = new HashSet<>();

    @ElementCollection(fetch = FetchType.LAZY)
    @CollectionTable(name = "user_oidc_attributes", joinColumns = @JoinColumn(name = "user_id"))
    @MapKeyColumn(name = "attribute_key")
    @Column(name = "attribute_value", length = 1000)
    @JsonIgnore
    private Map<String, String> oidcAttributes = new HashMap<>();

    public Map<String, String> getOidcAttributes() {
        return oidcAttributes;
    }

    public void setOidcAttributes(Map<String, String> oidcAttributes) {
        this.oidcAttributes = oidcAttributes;
    }

    @Size(max = 255)
    private String formMessages = "";

    @Enumerated(EnumType.STRING)
    private UserType userType;

    @JsonIgnore
    @OneToMany(cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderColumn
    private List<Document> signImages = new ArrayList<>();

    private Integer defaultSignImageNumber = 0;

    @Transient
    private String ip;

    @Transient
    private String keystoreFileName;

    @Transient
    private List<Long> signImagesIds;

    @Transient
    private String signImageBase64;

    @Transient
    private Long userShareId;

    @JsonIgnore
    @OneToOne(fetch = FetchType.LAZY, cascade = CascadeType.ALL, orphanRemoval = true)
    private Document keystore = new Document();

    @Enumerated(EnumType.STRING)
    private EmailAlertFrequency emailAlertFrequency = EmailAlertFrequency.immediately;

    private Integer emailAlertHour;
    
    @Enumerated(EnumType.STRING)
    private DayOfWeek emailAlertDay;

    private Date lastSendAlertDate = new Date(0);

    @JsonIgnore
    @ElementCollection(fetch = FetchType.LAZY)
    @CollectionTable(
            name = "user_transmitted_sign_request_ids",
            joinColumns = @JoinColumn(name = "user_id"),
            indexes = {
                    @Index(name = "idx_user_transmitted_sign_request_id", columnList = "transmitted_sign_request_ids")
            }
    )
    @Column(name = "transmitted_sign_request_ids")
    private Set<Long> transmittedSignRequestIds = new HashSet<>();

    @JsonIgnore
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(
            name = "user_roles",
            joinColumns = @JoinColumn(name = "user_id"),
            indexes = {
                    @Index(name = "idx_user_roles_role", columnList = "roles")
            }
    )
    @Column(name = "roles")
    private Set<String> roles = new HashSet<>();

    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY)
    private User replaceByUser;

    private Date replaceBeginDate;

    private Date replaceEndDate;

    @OneToOne(fetch = FetchType.LAZY, cascade = CascadeType.REMOVE, orphanRemoval = true)
    private SignRequestParams favoriteSignRequestParams;

    @OneToMany(mappedBy = "user", cascade = CascadeType.ALL, orphanRemoval = true)
    private Set<Otp> otps = new HashSet<>();

    private Boolean returnToHomeAfterSign = true;

    private Boolean forceSms = false;

    @Size(max = 255)
    private String accessToken;

	public Long getId() {
        return this.id;
    }

	public void setId(Long id) {
        this.id = id;
    }

	public String getName() {
        return this.name;
    }

	public void setName(String name) {
        this.name = StringUtils.capitalize(name.toLowerCase());
    }

	public String getFirstname() {
        return this.firstname;
    }

	public void setFirstname(String firstname) {
        this.firstname = StringUtils.capitalize(firstname.toLowerCase());
    }

	public String getEppn() {
        return this.eppn;
    }

	public void setEppn(String eppn) {
        this.eppn = eppn;
    }

	public String getEmail() {
        return this.email;
    }

	public void setEmail(String email) {
        this.email = email;
    }

    public String getPhone() {
        return phone;
    }

    public void setPhone(String phone) {
        if (StringUtils.hasText(phone) && !phone.matches("\\*+\\d{4}$")) { // ignore si c'est déjà masqué
            this.phone = phone;
        }
    }

    public String getHidedPhone() {
        if(this.hidedPhone == null) {
            String p = this.phone;
            if (p != null && p.length() > 4) {
                String stars = "*".repeat(p.length() - 4);
                this.hidedPhone = stars + p.substring(p.length() - 4);
            } else {
                return "";
            }
        }
        return this.hidedPhone;
    }

    public void setHidedPhone(String hidedPhone) {
        this.hidedPhone = hidedPhone;
    }

    public Set<String> getManagersRoles() {
        return managersRoles;
    }

    public void setManagersRoles(Set<String> managersRoles) {
        this.managersRoles = managersRoles;
    }

    public Map<UiParams, String> getUiParams() {
        return uiParams;
    }

    public void setUiParams(Map<UiParams, String> uiParams) {
        this.uiParams = uiParams;
    }

    public Set<Long> getFavoriteWorkflowIds() {
        return favoriteWorkflowIds;
    }

    public Set<Long> getFavoriteFormIds() {
        return favoriteFormIds;
    }

    public String getFormMessages() {
        return formMessages;
    }

    public void setFormMessages(String formMessages) {
        this.formMessages = formMessages;
    }

    public UserType getUserType() {
        return userType;
    }

    public void setUserType(UserType userType) {
        this.userType = userType;
    }

    public List<Document> getSignImages() {
        return signImages;
    }

    public void setSignImages(List<Document> signImages) {
        this.signImages = signImages;
    }

    public String getIp() {
        return this.ip;
    }

	public void setIp(String ip) {
        this.ip = ip;
    }

    public String getKeystoreFileName() {
        return keystoreFileName;
    }

    public void setKeystoreFileName(String keystoreFileName) {
        this.keystoreFileName = keystoreFileName;
    }

    public List<Long> getSignImagesIds() {
        return signImagesIds;
    }

    public void setSignImagesIds(List<Long> signImagesIds) {
        this.signImagesIds = signImagesIds;
    }

    public String getSignImageBase64() {
        return this.signImageBase64;
    }

	public void setSignImageBase64(String signImageBase64) {
        this.signImageBase64 = signImageBase64;
    }

    public Long getUserShareId() {
        return userShareId;
    }

    public void setUserShareId(Long userShareId) {
        this.userShareId = userShareId;
    }

    public Document getKeystore() {
        return this.keystore;
    }

	public void setKeystore(Document keystore) {
        this.keystore = keystore;
    }

	public Integer getEmailAlertHour() {
        return this.emailAlertHour;
    }

	public void setEmailAlertHour(Integer emailAlertHour) {
        this.emailAlertHour = emailAlertHour;
    }

	public DayOfWeek getEmailAlertDay() {
        return this.emailAlertDay;
    }

	public void setEmailAlertDay(DayOfWeek emailAlertDay) {
        this.emailAlertDay = emailAlertDay;
    }

	public Date getLastSendAlertDate() {
        return this.lastSendAlertDate;
    }

	public void setLastSendAlertDate(Date lastSendAlertDate) {
        this.lastSendAlertDate = lastSendAlertDate;
    }

    public EmailAlertFrequency getEmailAlertFrequency() {
        return this.emailAlertFrequency;
    }

    public void setEmailAlertFrequency(EmailAlertFrequency emailAlertFrequency) {
        this.emailAlertFrequency = emailAlertFrequency;
    }

    public Set<Long> getTransmittedSignRequestIds() {
        return transmittedSignRequestIds;
    }

    public void setTransmittedSignRequestIds(Set<Long> transmittedSignRequestIds) {
        this.transmittedSignRequestIds = transmittedSignRequestIds;
    }

    public Set<String> getRoles() {
        return roles;
    }

    public void setRoles(Set<String> roles) {
        this.roles = roles;
    }

    public Integer getDefaultSignImageNumber() {
        if(defaultSignImageNumber != null) {
            return defaultSignImageNumber;
        }
        return 999998;
    }

    public void setDefaultSignImageNumber(Integer defaultSignImageNumber) {
        this.defaultSignImageNumber = defaultSignImageNumber;
    }

    public User getReplaceByUser() {
        return replaceByUser;
    }

    public void setReplaceByUser(User replaceByUser) {
        this.replaceByUser = replaceByUser;
    }

    public Date getReplaceBeginDate() {
        return replaceBeginDate;
    }

    public void setReplaceBeginDate(Date replaceBeginDate) {
        this.replaceBeginDate = replaceBeginDate;
    }

    public Date getReplaceEndDate() {
        return replaceEndDate;
    }

    public void setReplaceEndDate(Date replaceEndDate) {
        this.replaceEndDate = replaceEndDate;
    }

    public SignRequestParams getFavoriteSignRequestParams() {
        return favoriteSignRequestParams;
    }

    public void setFavoriteSignRequestParams(SignRequestParams favoriteSignRequestParams) {
        this.favoriteSignRequestParams = favoriteSignRequestParams;
    }

    @JsonIgnore
    public User getCurrentReplaceByUser() {
        Date checkDate = new Date();
        if((getReplaceBeginDate() == null
                || checkDate.after(getReplaceBeginDate()))
                && (getReplaceEndDate() == null
                || checkDate.before(getReplaceEndDate()))) {
            return replaceByUser;
        }
        return null;
    }

    public Boolean getReturnToHomeAfterSign() {
        if(returnToHomeAfterSign == null) return false;
        return returnToHomeAfterSign;
    }

    public void setReturnToHomeAfterSign(Boolean returnToHomeAfterSign) {
        this.returnToHomeAfterSign = returnToHomeAfterSign;
    }

    public Boolean getForceSms() {
        return forceSms;
    }

    public void setForceSms(Boolean forceSms) {
        this.forceSms = forceSms;
    }

    public String getAccessToken() {
        return accessToken;
    }

    public void setAccessToken(String accessToken) {
        this.accessToken = accessToken;
    }

}
