package org.esupportail.esupsignature.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.persistence.*;
import org.esupportail.esupsignature.dto.ws.RecipientWsDto;
import org.hibernate.Hibernate;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

@Entity
@JsonIgnoreProperties({"hibernateLazyInitializer", "handler"})
@Table(indexes =  {
        @Index(name = "recipient_user_id", columnList = "user_id")
})
public class Recipient {

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "hibernate_sequence")
    @SequenceGenerator(name = "hibernate_sequence", allocationSize = 1)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    private User user;

    private Boolean signed = false;

    @OneToMany(cascade = CascadeType.ALL, orphanRemoval = true)
    @JoinTable(
            name = "recipient_draft_sign_request_params",
            joinColumns = @JoinColumn(name = "recipient_id"),
            inverseJoinColumns = @JoinColumn(name = "draft_sign_request_params_id")
    )
    private List<SignRequestParams> draftSignRequestParams = new ArrayList<>();

    @JsonIgnore
    @OneToMany(mappedBy = "recipient", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<DataDraft> dataDrafts = new ArrayList<>();

    private String allowedExternalAuths;

    public String getAllowedExternalAuths() {
        return allowedExternalAuths;
    }

    public void setAllowedExternalAuths(String allowedExternalAuths) {
        this.allowedExternalAuths = allowedExternalAuths;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public User getUser() {
        return user;
    }

    public void setUser(User user) {
        this.user = user;
    }

    public Boolean getSigned() {
        return signed;
    }

    public void setSigned(Boolean signed) {
        this.signed = signed;
    }

    public List<SignRequestParams> getDraftSignRequestParams() {
        return draftSignRequestParams;
    }

    public List<DataDraft> getDataDrafts() {
        return dataDrafts;
    }

    public void setDataDrafts(List<DataDraft> dataDrafts) {
        this.dataDrafts = dataDrafts;
    }

    public void setDraftSignRequestParams(List<SignRequestParams> draftSignRequestParams) {
        this.draftSignRequestParams = draftSignRequestParams;
    }

    @JsonIgnore
    public RecipientWsDto getRecipientDto() {
        RecipientWsDto recipientWsDto = new RecipientWsDto();
        recipientWsDto.setId(id);
        recipientWsDto.setAllowedExternalAuths(allowedExternalAuths);
        if (user != null) {
            recipientWsDto.setEmail(user.getEmail());
            recipientWsDto.setPhone(user.getPhone());
            recipientWsDto.setName(user.getName());
            recipientWsDto.setFirstName(user.getFirstname());
        }
        return recipientWsDto;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (o == null || Hibernate.getClass(this) != Hibernate.getClass(o)) {
            return false;
        }
        Recipient recipient = (Recipient) o;
        return id != null && Objects.equals(id, recipient.id);
    }

    @Override
    public int hashCode() {
        return Hibernate.getClass(this).hashCode();
    }
}
